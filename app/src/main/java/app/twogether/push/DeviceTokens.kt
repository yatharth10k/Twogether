package app.twogether.push

import android.content.Context
import app.twogether.pair.PairStore
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await

/**
 * Each phone has an FCM "device token": its push address. We store it at
 * pairs/{pairId}/devices/{uid}, readable only by the two of you (see the
 * rules), so her phone knows where to send the "new photo" ping.
 */
object DeviceTokens {
    private fun devices(pairId: String) =
        FirebaseFirestore.getInstance().collection("pairs").document(pairId).collection("devices")

    /**
     * Save this phone's push address in the pair, if it's not saved there yet.
     * [token] = a fresh token from onNewToken, or null to ask Firebase for it.
     */
    suspend fun register(pairId: String, myUid: String, token: String? = null) {
        val current = token ?: FirebaseMessaging.getInstance().token.await()
        // Ask the server what it has, so a missing or old address fixes itself
        // the next time the app is opened.
        val mine = devices(pairId).document(myUid)
        if (mine.get(Source.SERVER).await().getString("token") == current) return
        mine.set(mapOf("token" to current, "updatedAt" to FieldValue.serverTimestamp())).await()
    }

    /** For onNewToken (app may be closed): register only if paired + verified. */
    suspend fun registerIfPaired(context: Context, token: String) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val pinned = PairStore(context).get(uid)?.takeIf { it.verified } ?: return
        register(pinned.pairId, uid, token)
    }

    /** Her phone's push address, or null if her app hasn't registered one yet. */
    suspend fun partnerToken(pairId: String, partnerUid: String): String? =
        devices(pairId).document(partnerUid).get(Source.SERVER).await().getString("token")
}
