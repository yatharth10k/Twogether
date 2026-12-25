package app.twogether.pair

import app.twogether.crypto.PublicKeys
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.Date

/** A pairing as stored at pairs/{creatorUid}_{joinerUid}. */
data class PairDoc(
    val id: String,
    val members: List<String>,
    val publicKeys: Map<String, PublicKeys>,
    val names: Map<String, String>,
    val createdAt: Date?,
    // The 6-digit code used to pair. Tells this pairing apart from an earlier one
    // between the same two people (which had the same id).
    val code: String?,
)

/** A message meant for the user, e.g. "That code has expired". */
class PairingException(message: String) : Exception(message)

/**
 * Pairing through Firestore, in three steps:
 *
 *  1. Phone A creates pairingCodes/{6 digits} holding A's uid, first name and
 *     PUBLIC keys. The server stamps the time; the code is valid for 10 minutes.
 *  2. Phone B types the code, reads that document, and creates
 *     pairs/{A}_{B} with both phones' public keys, deleting the code in the
 *     same atomic write. The security rules re-check every detail (code exists,
 *     not expired, A's keys copied exactly) so a modified app can't cheat.
 *  3. Phone A is listening for pairs containing its uid, and sees it appear.
 *
 * Only public keys travel. The safety code then proves nobody swapped them.
 */
class PairRepository(private val db: FirebaseFirestore) {
    private val codes = db.collection("pairingCodes")
    private val pairs = db.collection("pairs")
    private val random = SecureRandom()

    /** Emits my current pair (or null) now and whenever it changes. */
    fun observePair(uid: String): Flow<PairDoc?> = callbackFlow {
        val registration = pairs.whereArrayContains("members", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val newest = snapshot?.documents
                    ?.mapNotNull(::parsePair)
                    ?.maxByOrNull { it.createdAt?.time ?: Long.MAX_VALUE } // pending write = newest
                trySend(newest)
            }
        awaitClose { registration.remove() }
    }

    /** Step 1. Returns the 6-digit code to show. */
    suspend fun createCode(myUid: String, myName: String, myKeys: PublicKeys): String {
        repeat(5) {
            val code = "%06d".format(random.nextInt(1_000_000))
            val doc = codes.document(code)
            if (doc.get(Source.SERVER).await().exists()) return@repeat // taken, try another
            doc.set(
                mapOf(
                    "creatorUid" to myUid,
                    "creatorName" to myName,
                    "publicKeys" to myKeys.toMap(),
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            return code
        }
        throw PairingException("Couldn't make a code just now. Try again.")
    }

    suspend fun deleteCode(code: String) {
        codes.document(code).delete().await()
    }

    /** Step 2, on the other phone. */
    suspend fun join(code: String, myUid: String, myName: String, myKeys: PublicKeys) {
        val codeDoc = codes.document(code).get(Source.SERVER).await()
        if (!codeDoc.exists()) throw PairingException("No such code. Check the digits?")

        val creatorUid = codeDoc.getString("creatorUid")
            ?: throw PairingException("That code looks damaged. Make a new one.")
        if (creatorUid == myUid) {
            throw PairingException("That's your own code. Type it on the other phone.")
        }
        val createdAt = codeDoc.getTimestamp("createdAt")?.toDate()
        if (createdAt != null && System.currentTimeMillis() > createdAt.time + CODE_LIFETIME_MS) {
            throw PairingException("That code has expired. Make a new one.")
        }
        val creatorKeys = parseKeys(codeDoc.get("publicKeys"))
            ?: throw PairingException("That code looks damaged. Make a new one.")

        // Leave any older pairing first (e.g. re-pairing after a reinstall),
        // erasing its photos too.
        val old = pairs.whereArrayContains("members", myUid).get(Source.SERVER).await()
        old.documents.forEach { deletePair(it.id) }

        db.batch().apply {
            set(
                pairs.document("${creatorUid}_$myUid"),
                mapOf(
                    "members" to listOf(creatorUid, myUid),
                    "publicKeys" to mapOf(
                        creatorUid to creatorKeys.toMap(),
                        myUid to myKeys.toMap(),
                    ),
                    "names" to mapOf(
                        creatorUid to (codeDoc.getString("creatorName") ?: ""),
                        myUid to myName,
                    ),
                    "code" to code,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            delete(codeDoc.reference) // one-time use
        }.commit().await()
    }

    /**
     * Unpair and erase everything the server holds for this pair:
     *  1. mark the pair "closing" (rules then allow deleting photos, and forbid new ones),
     *  2. delete every photo in it,
     *  3. delete the pair.
     * Without step 2, pairing again (same pair ID) brought the old photos back.
     */
    suspend fun deletePair(pairId: String) {
        val pair = pairs.document(pairId)
        pair.update("closing", true).await()
        val contents = pair.collection("photos").get(Source.SERVER).await().documents +
            pair.collection("devices").get(Source.SERVER).await().documents + // push addresses too
            // Moods too. Best effort: with older rules this read is refused, and
            // that must never stop an unpair.
            runCatching { pair.collection("moods").get(Source.SERVER).await().documents }.getOrDefault(emptyList())
        contents.chunked(400).forEach { chunk ->
            db.batch().apply { chunk.forEach { delete(it.reference) } }.commit().await()
        }
        pair.delete().await()
    }

    companion object {
        const val CODE_LIFETIME_MS = 10 * 60 * 1000L

        private fun PublicKeys.toMap() = mapOf("encryption" to encryption, "signing" to signing)

        private fun parseKeys(raw: Any?): PublicKeys? {
            val map = raw as? Map<*, *> ?: return null
            val encryption = map["encryption"] as? String ?: return null
            val signing = map["signing"] as? String ?: return null
            return PublicKeys(encryption, signing)
        }

        private fun parsePair(doc: DocumentSnapshot): PairDoc? {
            // A pair being unpaired counts as gone.
            if (doc.getBoolean("closing") == true) return null
            val members = (doc.get("members") as? List<*>)?.filterIsInstance<String>() ?: return null
            val keys = (doc.get("publicKeys") as? Map<*, *>)
                ?.mapNotNull { (uid, value) -> (uid as? String)?.let { u -> parseKeys(value)?.let { u to it } } }
                ?.toMap() ?: return null
            val names = (doc.get("names") as? Map<*, *>)
                ?.mapNotNull { (uid, value) -> (uid as? String)?.let { u -> (value as? String)?.let { u to it } } }
                ?.toMap().orEmpty()
            return PairDoc(doc.id, members, keys, names, doc.getTimestamp("createdAt")?.toDate(), doc.getString("code"))
        }
    }
}
