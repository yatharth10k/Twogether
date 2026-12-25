package app.twogether.crypto

import android.content.Context
import com.google.crypto.tink.KeyTemplate
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * This phone's own key pairs, created on first use and kept forever after.
 *
 * Where the private keys live: Android Keystore can't hold X25519/Ed25519 keys
 * directly, so Tink stores them in the app's private preferences ENCRYPTED with
 * an AES key that lives inside the Keystore (hardware-backed on most phones).
 * That AES key can't be exported, so the private keys are useless off this phone.
 * Backups are disabled in the manifest, so the file isn't copied anywhere either.
 *
 * Note: uninstalling the app or clearing its data deletes the keys. You'd then
 * pair again (photos already sent to the old key can't be opened, by design).
 */
object DeviceKeys {
    private const val PREF_FILE = "twogether_device_keys"
    private const val MASTER_KEY_URI = "android-keystore://twogether_master_key"

    private val mutex = Mutex()
    @Volatile private var cached: Loaded? = null

    class Loaded(val crypto: PhotoCrypto, val keystoreProtected: Boolean)

    /** Loads (or on first launch, generates) the keys. Slow the first time: runs off the main thread. */
    suspend fun load(context: Context): Loaded {
        cached?.let { return it }
        return mutex.withLock {
            cached ?: withContext(Dispatchers.IO) {
                PhotoCrypto.registerTink()
                val app = context.applicationContext
                val encryption = manager(
                    app,
                    "encryption_keyset",
                    KeyTemplate.createFrom(PhotoCrypto.ENCRYPTION_PARAMS),
                )
                val signing = manager(
                    app,
                    "signing_keyset",
                    KeyTemplate.createFrom(PhotoCrypto.SIGNING_PARAMS),
                )
                Loaded(
                    crypto = PhotoCrypto(encryption.keysetHandle, signing.keysetHandle),
                    keystoreProtected = encryption.isUsingKeystore && signing.isUsingKeystore,
                ).also { cached = it }
            }
        }
    }

    private fun manager(context: Context, name: String, template: KeyTemplate) =
        AndroidKeysetManager.Builder()
            .withSharedPref(context, name, PREF_FILE)
            .withKeyTemplate(template)
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
}
