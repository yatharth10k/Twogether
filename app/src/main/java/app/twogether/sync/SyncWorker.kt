package app.twogether.sync

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.twogether.crypto.DeviceKeys
import app.twogether.pair.PairSession
import app.twogether.pair.PairStore
import app.twogether.photo.PhotoCache
import app.twogether.photo.PhotoRepository
import app.twogether.widget.WidgetUpdater
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

/**
 * Background sync, even with the app closed:
 *  - downloads + decrypts any new photos from her into the private cache,
 *  - deletes earlier days' photos from Firebase once saved (cleanup),
 *  - redraws the widget.
 *
 * Runs about every 15 minutes (Android's minimum; it may stretch this when the
 * phone is idle to save battery). Phase 7 also runs it right away when a push
 * says "new photo". Uses only keys PINNED on this phone, so it does nothing
 * until you've paired and confirmed the safety code.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        syncNow(applicationContext)
        Result.success()
    } catch (e: Exception) {
        // Network hiccup etc.: WorkManager tries again later (with backoff).
        if (runAttemptCount < 5) Result.retry() else Result.success()
    }

    companion object {
        /**
         * One sync: download + decrypt new photos from her, clean up old ones,
         * redraw the widget. Does nothing unless paired and verified.
         * [todayOnly] = the quick version for a ping (Android gives it seconds).
         */
        suspend fun syncNow(context: Context, todayOnly: Boolean = false) {
            val app = context.applicationContext
            val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
            val pinned = PairStore(app).get(uid)?.takeIf { it.verified } ?: return
            // Still the same pairing? (Unpaired, or unpaired and paired again, while
            // the app was closed.) If not, do nothing: the app sorts it out when opened.
            val pairDoc = FirebaseFirestore.getInstance().collection("pairs").document(pinned.pairId)
                .get(Source.SERVER).await()
            val code = pairDoc.getString("code")
            if (!pairDoc.exists() || pairDoc.getBoolean("closing") == true ||
                (pinned.pairing != null && code != null && code != pinned.pairing)
            ) {
                return
            }
            val keys = DeviceKeys.load(app)
            val session = PairSession(pinned.pairId, uid, pinned.partnerUid, pinned.partnerName, pinned.partnerKeys)
            val repo = PhotoRepository(FirebaseFirestore.getInstance(), keys.crypto, session, PhotoCache(app))
            repo.syncToday(onSaved = { WidgetUpdater.refreshNow(app) })
            WidgetUpdater.refreshNow(app)
            if (!todayOnly) repo.syncEarlierDays()
        }

        private const val PERIODIC = "twogether-sync"
        private const val NOW = "twogether-sync-now"

        private val needsNetwork = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        /** Every ~15 minutes. Safe to call on every app start (keeps the existing schedule). */
        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(needsNetwork)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** As soon as possible (phase 7: when a "new photo" push arrives). */
        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(needsNetwork)
                .apply {
                    // "Expedited" = run now, not whenever the phone feels like it.
                    // (Before Android 12 this would need a visible notification.)
                    if (Build.VERSION.SDK_INT >= 31) setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                }
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
