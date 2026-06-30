package dotahelper.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

private object ImageMemoryCache {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()

    suspend fun load(url: String): ImageBitmap? {
        if (url.isBlank()) return null
        cache[url]?.let { return it }

        return runCatching {
            withContext(Dispatchers.IO) {
                val bytes = URI.create(url).toURL().openStream().use { it.readBytes() }
                Image.makeFromEncoded(bytes).toComposeImageBitmap()
            }
        }.getOrNull()?.also { cache[url] = it }
    }
}

@Composable
fun rememberUrlImage(url: String): State<ImageBitmap?> =
    produceState<ImageBitmap?>(initialValue = null, key1 = url) {
        value = ImageMemoryCache.load(url)
    }

