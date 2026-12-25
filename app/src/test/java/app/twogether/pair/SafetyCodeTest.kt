package app.twogether.pair

import app.twogether.crypto.PhotoCrypto
import app.twogether.crypto.PublicKeys
import com.google.crypto.tink.KeysetHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test

class SafetyCodeTest {
    companion object {
        @JvmStatic
        @BeforeClass
        fun setUp() = PhotoCrypto.registerTink()

        fun newKeys(): PublicKeys = PhotoCrypto(
            KeysetHandle.generateNew(PhotoCrypto.ENCRYPTION_PARAMS),
            KeysetHandle.generateNew(PhotoCrypto.SIGNING_PARAMS),
        ).publicKeys
    }

    private val me = newKeys()
    private val her = newKeys()

    @Test
    fun bothPhonesShowTheSameCode() {
        assertEquals(SafetyCode.compute(me, her), SafetyCode.compute(her, me))
    }

    @Test
    fun formatIsFourLinesOfTenDigits() {
        val code = SafetyCode.compute(me, her)
        val lines = code.split("  ")
        assertEquals(4, lines.size)
        assertTrue(code, lines.all { it.matches(Regex("""\d{5} \d{5}""")) })
    }

    @Test
    fun movingTextBetweenTheTwoKeysChangesTheCode() {
        val shifted = PublicKeys(her.encryption + her.signing.take(1), her.signing.drop(1))
        assertNotEquals(SafetyCode.fingerprint(her), SafetyCode.fingerprint(shifted))
    }

    @Test
    fun swappedPartnerKeyChangesTheCode() {
        val attacker = newKeys()
        // I received the attacker's key instead of hers: my code differs from hers.
        assertNotEquals(SafetyCode.compute(me, her), SafetyCode.compute(me, attacker))
    }

    @Test
    fun swappingOnlyTheSigningKeyChangesTheCode() {
        val forged = her.copy(signing = newKeys().signing)
        assertNotEquals(SafetyCode.compute(me, her), SafetyCode.compute(me, forged))
    }

    @Test
    fun fingerprintIsStable() {
        assertEquals(SafetyCode.fingerprint(me), SafetyCode.fingerprint(me.copy()))
    }
}
