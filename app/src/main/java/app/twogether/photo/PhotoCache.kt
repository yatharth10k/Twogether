package app.twogether.photo

import android.content.Context
import java.io.File

/**
 * The ONLY place decrypted photos are written: the app's private, no-backup
 * folder. Other apps can't read it, it isn't backed up, and Android encrypts
 * it on disk while the phone is locked.
 *
 * Layout: photos/{day}/{sent|received}/{sentAtMillis}_{id}.jpg
 * Every day is kept as your "memories" until you unpair or sign out
 * ([clearAll]). The server copy is deleted daily (phase 6); this is the only
 * copy afterwards. The widget (phase 5) shows today's folder only.
 */
class PhotoCache(context: Context) {
    enum class Kind { SENT, RECEIVED }

    class Entry(val id: String, val sentAtMillis: Long, val file: File)

    private val root = File(context.applicationContext.noBackupFilesDir, "photos")

    private fun dir(day: String, kind: Kind) = File(root, "$day/${kind.name.lowercase()}")

    fun save(day: String, kind: Kind, id: String, sentAtMillis: Long, jpeg: ByteArray): Entry {
        val dir = dir(day, kind).apply { mkdirs() }
        val file = File(dir, "${sentAtMillis}_$id.jpg")
        // Write to a temp file, then rename, so a half-written photo is never read.
        val tmp = File(dir, "${file.name}.tmp")
        tmp.writeBytes(jpeg)
        tmp.renameTo(file)
        return Entry(id, sentAtMillis, file)
    }

    fun find(day: String, kind: Kind, id: String): Entry? =
        list(day, kind).firstOrNull { it.id == id }

    /** Newest first. */
    fun list(day: String, kind: Kind): List<Entry> =
        dir(day, kind).listFiles { f -> f.name.endsWith(".jpg") }
            ?.mapNotNull { f ->
                val name = f.name.removeSuffix(".jpg")
                val millis = name.substringBefore('_').toLongOrNull() ?: return@mapNotNull null
                Entry(name.substringAfter('_'), millis, f)
            }
            ?.sortedByDescending { it.sentAtMillis }
            .orEmpty()

    /** All days that have photos, newest first ("20261221", "20261220", …). */
    fun days(): List<String> =
        root.listFiles { f -> f.isDirectory && f.name.matches(DAY) }
            ?.map { it.name }
            ?.sortedDescending()
            .orEmpty()

    /** Used when unpairing or signing out. */
    fun clearAll() {
        root.deleteRecursively()
    }

    private companion object {
        val DAY = Regex("\\d{8}")
    }
}
