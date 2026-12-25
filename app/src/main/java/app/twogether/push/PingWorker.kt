package app.twogether.push

import android.content.Context
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.twogether.pair.PairStore
import com.google.firebase.auth.FirebaseAuth
import java.util.concurrent.TimeUnit

/**
 * Sends the "new photo" ping to her phone after a photo is uploaded.
 *
 * This is a WorkManager job, not part of a screen, on purpose: a ping takes a
 * second or two, and if you closed the app right after "Sent ♥" a ping tied to
 * the screen was cancelled and never sent. A job survives that, and tries again
 * if the network drops.
 */
class PingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!PushSender.isConfigured) return Result.success()
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return Result.success()
        val pinned = PairStore(applicationContext).get(uid)?.takeIf { it.verified } ?: return Result.success()
        return try {
            DeviceTokens.partnerToken(pinned.pairId, pinned.partnerUid)?.let { PushSender.sendNewPhotoSignal(it) }
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 4) Result.retry() else Result.failure()
        }
    }

    companion object {
        /** One waiting ping is enough: it makes her phone fetch every new photo. */
        fun send(context: Context) {
            val request = OneTimeWorkRequestBuilder<PingWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
                .apply {
                    // "Expedited" = run now. Before Android 12 it would need a
                    // visible notification, so older phones use a normal job.
                    if (Build.VERSION.SDK_INT >= 31) setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                }
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork("twogether-ping", ExistingWorkPolicy.REPLACE, request)
        }
    }
}
