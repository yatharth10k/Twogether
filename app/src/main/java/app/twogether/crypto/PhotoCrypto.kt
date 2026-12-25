package app.twogether.crypto

import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.PublicKeySign
import com.google.crypto.tink.PublicKeyVerify
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.TinkJsonProtoKeysetFormat
import com.google.crypto.tink.hybrid.HpkeParameters
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.signature.Ed25519Parameters
import com.google.crypto.tink.signature.PredefinedSignatureParameters
import com.google.crypto.tink.signature.SignatureConfig
import java.security.GeneralSecurityException

/**
 * The public half of a device's keys. Safe to upload: it lets others encrypt
 * TO this device and check signatures FROM this device, but not decrypt.
 * Both strings are Tink keysets in JSON form (without any secret material).
 */
data class PublicKeys(val encryption: String, val signing: String)

/** What actually leaves the phone for one photo. */
class SealedPhoto(val ciphertext: ByteArray, val signature: ByteArray)

/** Thrown when a photo was tampered with, swapped, or not signed by the expected sender. */
class PhotoIntegrityException(message: String, cause: Throwable? = null) :
    GeneralSecurityException(message, cause)

/**
 * All the photo cryptography, with no Android dependencies (so it is unit-tested
 * on the computer; see PhotoCryptoTest).
 *
 * - Encryption: HPKE (RFC 9180) with X25519 + HKDF-SHA256 + AES-256-GCM.
 *   Anyone with the recipient's PUBLIC key can encrypt; only the recipient's
 *   PRIVATE key can decrypt.
 * - Signature: Ed25519 over (context || ciphertext), so the receiver knows the
 *   photo really came from their partner's phone and wasn't moved to another
 *   slot. Without this, anyone who can write to the database (e.g. the
 *   project admin) could encrypt a fake photo to your public key.
 *
 * [context] binds a ciphertext to where it is stored (its Firestore path). It
 * is not secret, but decryption fails if a ciphertext is moved elsewhere.
 */
class PhotoCrypto(
    encryptionPrivateKeyset: KeysetHandle,
    signingPrivateKeyset: KeysetHandle,
) {
    val publicKeys: PublicKeys = PublicKeys(
        encryption = TinkJsonProtoKeysetFormat.serializeKeysetWithoutSecret(
            encryptionPrivateKeyset.publicKeysetHandle,
        ),
        signing = TinkJsonProtoKeysetFormat.serializeKeysetWithoutSecret(
            signingPrivateKeyset.publicKeysetHandle,
        ),
    )

    private val decrypter: HybridDecrypt =
        encryptionPrivateKeyset.getPrimitive(RegistryConfiguration.get(), HybridDecrypt::class.java)
    private val signer: PublicKeySign =
        signingPrivateKeyset.getPrimitive(RegistryConfiguration.get(), PublicKeySign::class.java)

    /** Encrypt [plaintext] for [recipient] and sign it as this device. */
    fun seal(plaintext: ByteArray, recipient: PublicKeys, context: ByteArray): SealedPhoto {
        val encrypter = parsePublic(recipient.encryption)
            .getPrimitive(RegistryConfiguration.get(), HybridEncrypt::class.java)
        val ciphertext = encrypter.encrypt(plaintext, context)
        val signature = signer.sign(context + ciphertext)
        return SealedPhoto(ciphertext, signature)
    }

    /** Check [sender]'s signature, then decrypt with this device's private key. */
    fun open(sealed: SealedPhoto, sender: PublicKeys, context: ByteArray): ByteArray {
        val verifier = parsePublic(sender.signing)
            .getPrimitive(RegistryConfiguration.get(), PublicKeyVerify::class.java)
        try {
            verifier.verify(sealed.signature, context + sealed.ciphertext)
        } catch (e: GeneralSecurityException) {
            throw PhotoIntegrityException("Signature check failed", e)
        }
        return try {
            decrypter.decrypt(sealed.ciphertext, context)
        } catch (e: GeneralSecurityException) {
            throw PhotoIntegrityException("Decryption failed", e)
        }
    }

    companion object {
        /** HPKE: X25519 key agreement, HKDF-SHA256, AES-256-GCM. */
        val ENCRYPTION_PARAMS: HpkeParameters = HpkeParameters.builder()
            .setKemId(HpkeParameters.KemId.DHKEM_X25519_HKDF_SHA256)
            .setKdfId(HpkeParameters.KdfId.HKDF_SHA256)
            .setAeadId(HpkeParameters.AeadId.AES_256_GCM)
            .setVariant(HpkeParameters.Variant.TINK)
            .build()

        val SIGNING_PARAMS: Ed25519Parameters = PredefinedSignatureParameters.ED25519

        /** Tell Tink which algorithms we use. Safe to call more than once. */
        fun registerTink() {
            HybridConfig.register()
            SignatureConfig.register()
        }

        /** Where a photo lives, as bytes, for [seal]/[open]. */
        fun contextFor(firestorePath: String): ByteArray =
            "twogether/photo/v1/$firestorePath".toByteArray(Charsets.UTF_8)

        /** Same idea for a shared mood (a different label, so the two can never be swapped). */
        fun moodContextFor(firestorePath: String): ByteArray =
            "twogether/mood/v1/$firestorePath".toByteArray(Charsets.UTF_8)

        private fun parsePublic(json: String): KeysetHandle =
            TinkJsonProtoKeysetFormat.parseKeysetWithoutSecret(json)
    }
}
