package app.twogether.mood

import app.twogether.crypto.PhotoCrypto
import app.twogether.crypto.SealedPhoto
import app.twogether.pair.PairSession
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** Her latest mood as this phone sees it. */
sealed interface PartnerMood {
    /** She hasn't shared one yet in this pairing. */
    data object None : PartnerMood

    /** [updatedAtMillis] is Firebase's clock, so "2h ago" is right even if a phone clock is off. */
    data class Shared(val mood: Mood, val updatedAtMillis: Long) : PartnerMood

    /** It failed the signature/decryption check: never shown. */
    data object Unreadable : PartnerMood
}

/**
 * Moods live at pairs/{pairId}/moods/{uid}: one document per person,
 * overwritten each time. Fields: ciphertext, signature, updatedAt.
 *
 * Exactly like photos, the mood (point, "what would help" and note) is
 * encrypted to her pinned key and signed by this phone, so Firebase only ever
 * holds unreadable bytes. Only her phone can open it.
 */
class MoodRepository(
    db: FirebaseFirestore,
    private val crypto: PhotoCrypto,
    private val session: PairSession,
) {
    private val moods = db.collection("pairs").document(session.pairId).collection("moods")

    suspend fun share(mood: Mood) {
        val doc = moods.document(session.myUid)
        val sealed = withContext(Dispatchers.Default) {
            crypto.seal(mood.toBytes(), session.partnerKeys, PhotoCrypto.moodContextFor(doc.path))
        }
        doc.set(
            mapOf(
                "ciphertext" to Blob.fromBytes(sealed.ciphertext),
                "signature" to Blob.fromBytes(sealed.signature),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
    }

    /** Live: her mood, decrypted, every time she changes it. */
    fun observePartner(): Flow<PartnerMood> =
        callbackFlow {
            val registration = moods.document(session.partnerUid).addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                if (snapshot != null) trySend(snapshot)
            }
            awaitClose { registration.remove() }
        }
            .map { open(it) }
            .flowOn(Dispatchers.Default)

    private fun open(doc: DocumentSnapshot): PartnerMood {
        if (!doc.exists()) return PartnerMood.None
        return try {
            val ciphertext = doc.getBlob("ciphertext")?.toBytes() ?: error("missing ciphertext")
            val signature = doc.getBlob("signature")?.toBytes() ?: error("missing signature")
            val bytes = crypto.open(
                SealedPhoto(ciphertext, signature),
                sender = session.partnerKeys, // pinned: proves SHE set it
                context = PhotoCrypto.moodContextFor(doc.reference.path),
            )
            val updatedAt = doc.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis()
            PartnerMood.Shared(Mood.fromBytes(bytes), updatedAt)
        } catch (e: Exception) {
            PartnerMood.Unreadable
        }
    }
}
