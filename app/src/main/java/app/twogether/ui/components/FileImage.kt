package app.twogether.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Decoded images kept in memory (up to 1/8 of the app's memory), so scrolling
 * back to a photo doesn't decode it again. Memory only: nothing touches disk.
 */
object ImageMemory {
    private val cache = object : LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt(),
    ) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024
    }

    fun get(file: File, sample: Int): ImageBitmap? = cache.get(key(file, sample))

    suspend fun load(file: File, sample: Int): ImageBitmap? {
        get(file, sample)?.let { return it }
        return withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?.asImageBitmap()
                ?.also { cache.put(key(file, sample), it) }
        }
    }

    private fun key(file: File, sample: Int) = "${file.path}@$sample"
}

/** Loads a photo from the private cache off the main thread. [sample] 2 = half size (for thumbnails). */
@Composable
fun rememberFileImage(file: File, sample: Int): ImageBitmap? {
    val image by produceState(ImageMemory.get(file, sample), file, sample) {
        if (value == null) value = ImageMemory.load(file, sample)
    }
    return image
}

@Composable
fun FileImage(
    file: File,
    modifier: Modifier = Modifier,
    sample: Int = 1,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val image = rememberFileImage(file, sample)
    if (image != null) {
        Image(bitmap = image, contentDescription = null, contentScale = contentScale, modifier = modifier)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh))
    }
}
