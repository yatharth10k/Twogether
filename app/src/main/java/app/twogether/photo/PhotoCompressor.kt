package app.twogether.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Shrinks photos to about 1080px on the long edge and JPEG ~80%.
 *
 * Why: a phone photo is 3-10 MB; this makes it ~150-400 KB, which keeps
 * uploads fast and keeps each one under Firestore's 1 MB document limit.
 * Bonus for privacy: re-encoding drops all EXIF metadata, including GPS location.
 *
 * Blocking work: call from a background thread (Dispatchers.Default / IO).
 */
object PhotoCompressor {
    const val LONG_EDGE = 1080
    private const val START_QUALITY = 80
    private const val MIN_QUALITY = 40

    /** Encrypted photo must fit in a Firestore doc (1 MiB) with room to spare. */
    const val MAX_BYTES = 900_000

    /** From the photo picker. Decodes at reduced size so a 50 MP image doesn't run out of memory. */
    fun fromUri(context: Context, uri: Uri): ByteArray {
        val resolver = context.contentResolver

        // Read only the size first. With inJustDecodeBounds, decodeStream always
        // returns null by design and fills in outWidth/outHeight instead.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val stream = resolver.openInputStream(uri) ?: throw IOException("Couldn't open the photo")
        stream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Not a readable image")

        // Largest power-of-two step down that still keeps the long edge >= LONG_EDGE.
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= LONG_EDGE) sample *= 2

        val bitmap = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IOException("Couldn't decode the photo")

        // Gallery JPEGs store "rotate me 90°" in EXIF instead of rotating pixels.
        val rotation = resolver.openInputStream(uri)?.use {
            ExifInterface(it).rotationDegrees
        } ?: 0

        return fromBitmap(bitmap, rotation)
    }

    /**
     * From the camera (or after decoding). [source] is recycled.
     * [mirror]: flip left-right after rotating, so a selfie looks like the preview did.
     */
    fun fromBitmap(source: Bitmap, rotationDegrees: Int, mirror: Boolean = false): ByteArray {
        val longEdge = max(source.width, source.height)
        val scale = if (longEdge > LONG_EDGE) LONG_EDGE.toFloat() / longEdge else 1f

        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(rotationDegrees.toFloat())
            if (mirror) postScale(-1f, 1f)
        }
        val scaled = if (scale == 1f && rotationDegrees % 360 == 0 && !mirror) {
            source
        } else {
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
                .also { if (it !== source) source.recycle() }
        }

        try {
            var quality = START_QUALITY
            while (true) {
                val bytes = ByteArrayOutputStream().use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    out.toByteArray()
                }
                if (bytes.size <= MAX_BYTES || quality <= MIN_QUALITY) return bytes
                quality = (quality - 10).coerceAtLeast(MIN_QUALITY)
            }
        } finally {
            scaled.recycle()
        }
    }

    /** Pixel size of a JPEG, for showing "1080 × 810". */
    fun sizeOf(jpeg: ByteArray): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, o)
        return o.outWidth to o.outHeight
    }

    fun kb(bytes: Int): Int = (bytes / 1024f).roundToInt()
}
