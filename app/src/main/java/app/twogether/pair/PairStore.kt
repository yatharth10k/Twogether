package app.twogether.pair

import android.content.Context
import app.twogether.crypto.PublicKeys
import org.json.JSONObject

/**
 * Remembers, ON THIS PHONE, which partner keys you verified with the safety code
 * ("pinning"). Later phases encrypt only to these pinned keys. If the keys in
 * Firebase ever differ from the pinned ones, the app stops and asks you to
 * compare safety codes again, instead of silently trusting the server.
 */
class PairStore(context: Context) {
    data class Pinned(
        val pairId: String,
        val partnerUid: String,
        val partnerName: String,
        val partnerKeys: PublicKeys,
        val verified: Boolean,
        /** The pairing's 6-digit code (null if saved by an older version of the app). */
        val pairing: String? = null,
    )

    private val prefs = context.applicationContext
        .getSharedPreferences("twogether_pair", Context.MODE_PRIVATE)

    fun get(myUid: String): Pinned? {
        val json = prefs.getString(myUid, null) ?: return null
        return runCatching {
            val o = JSONObject(json)
            Pinned(
                pairId = o.getString("pairId"),
                partnerUid = o.getString("partnerUid"),
                partnerName = o.getString("partnerName"),
                partnerKeys = PublicKeys(o.getString("encryption"), o.getString("signing")),
                verified = o.getBoolean("verified"),
                pairing = o.optString("pairing").ifEmpty { null },
            )
        }.getOrNull()
    }

    fun save(myUid: String, pinned: Pinned) {
        val o = JSONObject()
            .put("pairId", pinned.pairId)
            .put("partnerUid", pinned.partnerUid)
            .put("partnerName", pinned.partnerName)
            .put("encryption", pinned.partnerKeys.encryption)
            .put("signing", pinned.partnerKeys.signing)
            .put("verified", pinned.verified)
            .put("pairing", pinned.pairing ?: "")
        prefs.edit().putString(myUid, o.toString()).apply()
    }

    fun clear(myUid: String) {
        prefs.edit().remove(myUid).apply()
    }
}
