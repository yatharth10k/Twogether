package app.twogether.photo

import app.twogether.AppConfig
import app.twogether.crypto.PhotoCrypto
import app.twogether.crypto.SealedPhoto
import app.twogether.pair.PairSession
import app.twogether.time.Day
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class SendLimitReachedException : Exception()

/**
 * Photos live at pairs/{pairId}/photos/{day}_{senderUid}_{slot}
 * (e.g. 20261221_abc123_3), with fields:
 *   sender, day, slot (1-8), ciphertext, signature, createdAt (server time)
 *
 * The slot in the ID is what will cap you at 8 per day (enforced by the
 * security rules in phase 6): there are only 8 possible IDs per person per day.
 */
class PhotoRepository(
    db: FirebaseFirestore,
    private val crypto: PhotoCrypto,
    private val session: PairSession,
    private val cache: PhotoCache,
) {
    private val photos = db.collection("pairs").document(session.pairId).collection("photos")

    /** Encrypts for the partner's PINNED keys and uploads into the next free slot. */
    suspend fun send(jpeg: ByteArray) {
        val day = Day.today()
        val mineToday = photos
            .whereEqualTo("sender", session.myUid)
            .whereEqualTo("day", day)
            .get(Source.SERVER)
            .await()
        val used = mineToday.documents.mapNotNull { it.getLong("slot")?.toInt() }.toSet()
        val slot = (1..AppConfig.DAILY_PHOTO_LIMIT).firstOrNull { it !in used }
            ?: throw SendLimitReachedException()

        val doc = photos.document("${day}_${session.myUid}_$slot")
        val sealed = withContext(Dispatchers.Default) {
            crypto.seal(jpeg, recipient = session.partnerKeys, context = PhotoCrypto.contextFor(doc.path))
        }
        doc.set(
            mapOf(
                "sender" to session.myUid,
                "day" to day,
                "slot" to slot,
                "ciphertext" to Blob.fromBytes(sealed.ciphertext),
                "signature" to Blob.fromBytes(sealed.signature),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()

        // We encrypted to HER key, so we can't decrypt our own upload later.
        // Keep the plaintext we sent in the private cache to show "You sent today".
        withContext(Dispatchers.IO) {
            cache.save(day, PhotoCache.Kind.SENT, doc.id, System.currentTimeMillis(), jpeg)
        }
    }

    /**
     * Live: whenever the partner's photos change on the server, verifies and
     * decrypts any new ones into the private cache, filed under the day they
     * were sent. Emits how many photos failed the security check.
     */
    fun archivePartnerPhotos(): Flow<Int> =
        callbackFlow {
            val registration = photos
                .whereEqualTo("sender", session.partnerUid)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }
                    if (snapshot != null) trySend(snapshot.documents)
                }
            awaitClose { registration.remove() }
        }
            .map { docs -> archive(docs) }
            .flowOn(Dispatchers.Default)

    /**
     * For the background sync: saves her new photos from today, downloading only
     * the ones this phone doesn't have. [onSaved] runs after each one.
     */
    suspend fun syncToday(onSaved: () -> Unit) {
        val day = Day.today()
        fun id(slot: Int) = "${day}_${session.partnerUid}_$slot"
        val have = cache.list(day, PhotoCache.Kind.RECEIVED).map { it.id }.toSet()
        fetchNewSlots(
            slots = 1..AppConfig.DAILY_PHOTO_LIMIT,
            alreadyHave = { id(it) in have },
            fetch = { slot -> photos.document(id(slot)).get(Source.SERVER).await().takeIf { it.exists() } },
            store = { doc ->
                withContext(Dispatchers.Default) { archive(listOf(doc)) }
                onSaved()
            },
        )
    }

    /**
     * For the background sync: photos from the last few days that this phone
     * missed. Saves them into Memories and removes them from Firebase, so
     * there is normally nothing here. (Older ones are handled when the app opens.)
     */
    suspend fun syncEarlierDays() {
        for (day in Day.previous(3)) {
            val docs = photos
                .whereEqualTo("sender", session.partnerUid)
                .whereEqualTo("day", day)
                .get(Source.SERVER).await().documents
            withContext(Dispatchers.Default) { archive(docs) }
        }
    }

    /**
     * Live count of photos I've sent [day], straight from the server, which is
     * what the 8-per-day rule counts too. Used for "X of 8 left today".
     */
    fun observeSentCount(day: String): Flow<Int> = callbackFlow {
        val registration = photos
            .whereEqualTo("sender", session.myUid)
            .whereEqualTo("day", day)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                if (snapshot != null) trySend(snapshot.size())
            }
        awaitClose { registration.remove() }
    }

    private fun archive(docs: List<DocumentSnapshot>): Int {
        val today = Day.today()
        var unreadable = 0
        for (doc in docs) {
            val day = doc.getString("day")?.takeIf { it.matches(Regex("\\d{8}")) } ?: continue
            archiveOne(doc, day).also { if (!it) unreadable++ }
            // Cleanup: a photo from an earlier day is now saved in Memories on
            // this phone (or failed its check), so remove it from Firebase.
            // Only the RECEIVING phone does this, and only after saving it.
            // If the delete fails (e.g. offline), the next sync tries again.
            if (day < today) doc.reference.delete()
        }
        return unreadable
    }

    /** Verify, decrypt and save one photo into Memories/today. False if it failed its check. */
    private fun archiveOne(doc: DocumentSnapshot, day: String): Boolean {
        if (cache.find(day, PhotoCache.Kind.RECEIVED, doc.id) != null) return true
        return try {
            val ciphertext = doc.getBlob("ciphertext")?.toBytes() ?: error("missing ciphertext")
            val signature = doc.getBlob("signature")?.toBytes() ?: error("missing signature")
            val jpeg = crypto.open(
                SealedPhoto(ciphertext, signature),
                sender = session.partnerKeys, // pinned key: proves SHE sent it
                context = PhotoCrypto.contextFor(doc.reference.path),
            )
            val sentAt = doc.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis()
            cache.save(day, PhotoCache.Kind.RECEIVED, doc.id, sentAt, jpeg)
            true
        } catch (e: Exception) {
            false // tampered, forged, or encrypted to an old key: never shown
        }
    }
}
