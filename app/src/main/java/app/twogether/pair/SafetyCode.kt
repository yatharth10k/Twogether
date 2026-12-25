package app.twogether.pair

import app.twogether.crypto.PublicKeys
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * The "safety code" you compare in person after pairing.
 *
 * Each phone computes it from ITS OWN public keys (straight from the phone) and
 * the PARTNER's public keys (as received through Firebase). If anyone swapped a
 * key in transit, the two phones show different numbers.
 *
 * Built like Signal's safety numbers: a separate fingerprint per person. To fool
 * you, someone who controls the Firebase project would have to make a fake key
 * whose 20 digits match a real one. Each guess costs [ROUNDS] hashes, so that is
 * about 2^76 hashes: far out of reach. (The first version had 12 digits and one
 * hash per guess, about 2^40, which a fast graphics card can do in minutes.)
 *
 * Shown as 40 digits, in four lines of "48210 93755".
 * Both phones sort the two halves the same way, so they show identical text.
 */
object SafetyCode {
    private const val ROUNDS = 1000
    private val TWENTY_DIGITS = BigInteger.TEN.pow(20)

    /** Lines are separated by two spaces, the groups in a line by one. */
    fun compute(mine: PublicKeys, partner: PublicKeys): String =
        listOf(fingerprint(mine), fingerprint(partner))
            .sorted()
            .joinToString("  ")

    /** 20 digits identifying one person's public keys. */
    fun fingerprint(keys: PublicKeys): String {
        val encryption = keys.encryption.toByteArray(Charsets.UTF_8)
        val signing = keys.signing.toByteArray(Charsets.UTF_8)
        // The length in front makes it clear where one key ends and the other starts.
        val input = "twogether/safety/v2\n".toByteArray(Charsets.UTF_8) +
            ByteBuffer.allocate(4).putInt(encryption.size).array() + encryption + signing

        val sha256 = MessageDigest.getInstance("SHA-256")
        var digest = sha256.digest(input)
        repeat(ROUNDS - 1) {
            sha256.update(digest)
            digest = sha256.digest(input)
        }
        return BigInteger(1, digest).mod(TWENTY_DIGITS).toString()
            .padStart(20, '0')
            .chunked(5)
            .chunked(2)
            .joinToString("  ") { it.joinToString(" ") }
    }
}
