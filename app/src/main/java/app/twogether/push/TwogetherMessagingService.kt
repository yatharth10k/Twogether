package app.twogether.push

import app.twogether.sync.SyncWorker
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Receives pushes, even when the app is closed. Android wakes the app briefly
 * for a high-priority message and runs onMessageReceived on a background thread.
 */
class TwogetherMessagingService : FirebaseMessagingService() {

    /** "New photo": fetch it and update the widget right now. */
    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["type"] != "new_photo") return
        // Android gives us about 10 seconds here. Try to finish in 8; if it
        // doesn't (slow network), hand the job to WorkManager to complete.
        val done = runBlocking {
            withTimeoutOrNull(8_000) {
                runCatching { SyncWorker.syncNow(applicationContext, todayOnly = true) }.isSuccess
            }
        }
        if (done != true) SyncWorker.runNow(applicationContext)
    }

    /** This phone's push address changed (rare): save the new one in the pair. */
    override fun onNewToken(token: String) {
        runBlocking {
            withTimeoutOrNull(8_000) { runCatching { DeviceTokens.registerIfPaired(applicationContext, token) } }
        }
    }
}
