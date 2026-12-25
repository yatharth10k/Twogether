package app.twogether.pair

import app.twogether.crypto.PublicKeys

/**
 * Everything the photo features need about the current, VERIFIED pairing.
 * [partnerKeys] are the keys pinned on this phone when you confirmed the safety
 * code, never keys freshly read from the server.
 */
data class PairSession(
    val pairId: String,
    val myUid: String,
    val partnerUid: String,
    val partnerName: String,
    val partnerKeys: PublicKeys,
)
