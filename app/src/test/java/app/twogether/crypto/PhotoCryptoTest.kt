package app.twogether.crypto

import com.google.crypto.tink.KeysetHandle
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.BeforeClass
import org.junit.Test

/** Runs on the computer (no phone): `gradle :app:testDebugUnitTest`. */
class PhotoCryptoTest {

    companion object {
        @JvmStatic
        @BeforeClass
        fun setUp() = PhotoCrypto.registerTink()

        fun newDevice() = PhotoCrypto(
            KeysetHandle.generateNew(PhotoCrypto.ENCRYPTION_PARAMS),
            KeysetHandle.generateNew(PhotoCrypto.SIGNING_PARAMS),
        )
    }

    private val photo = ByteArray(300_000) { (it * 31).toByte() }
    private val ctx = PhotoCrypto.contextFor("pairs/p1/photos/20261221_uidA_1")

    @Test
    fun partnerCanOpenWhatISeal() {
        val me = newDevice()
        val partner = newDevice()
        val sealed = me.seal(photo, recipient = partner.publicKeys, context = ctx)
        assertArrayEquals(photo, partner.open(sealed, sender = me.publicKeys, context = ctx))
    }

    @Test
    fun ciphertextDoesNotContainThePhoto() {
        val sealed = newDevice().seal(photo, newDevice().publicKeys, ctx)
        assertFalse(sealed.ciphertext.asList().windowed(64, 4096).any { window ->
            photo.asList().windowed(64, 4096).contains(window)
        })
    }

    @Test
    fun aThirdDeviceCannotOpen() {
        val me = newDevice()
        val partner = newDevice()
        val stranger = newDevice()
        val sealed = me.seal(photo, partner.publicKeys, ctx)
        assertThrows(PhotoIntegrityException::class.java) {
            stranger.open(sealed, me.publicKeys, ctx)
        }
    }

    @Test
    fun forgedSenderIsRejected() {
        // An attacker knows the partner's public key and encrypts a fake photo,
        // but can't sign it with my private key.
        val me = newDevice()
        val partner = newDevice()
        val attacker = newDevice()
        val fake = attacker.seal(photo, partner.publicKeys, ctx)
        assertThrows(PhotoIntegrityException::class.java) {
            partner.open(fake, sender = me.publicKeys, context = ctx)
        }
    }

    @Test
    fun movedToAnotherSlotIsRejected() {
        val me = newDevice()
        val partner = newDevice()
        val sealed = me.seal(photo, partner.publicKeys, ctx)
        val otherSlot = PhotoCrypto.contextFor("pairs/p1/photos/20261221_uidA_2")
        assertThrows(PhotoIntegrityException::class.java) {
            partner.open(sealed, me.publicKeys, otherSlot)
        }
    }

    @Test
    fun tamperedCiphertextIsRejected() {
        val me = newDevice()
        val partner = newDevice()
        val sealed = me.seal(photo, partner.publicKeys, ctx)
        sealed.ciphertext[sealed.ciphertext.size / 2] =
            (sealed.ciphertext[sealed.ciphertext.size / 2].toInt() xor 1).toByte()
        assertThrows(PhotoIntegrityException::class.java) {
            partner.open(sealed, me.publicKeys, ctx)
        }
    }
}
