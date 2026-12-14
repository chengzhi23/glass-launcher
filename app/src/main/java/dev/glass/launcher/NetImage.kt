package dev.glass.launcher

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * A small image loader for article pictures: downloads at most a few at a time, decodes them
 * scaled down to about the size they are shown at, and keeps them in memory while the launcher
 * runs. Nothing is written to disk.
 */
private object NetImages {
    private const val MAX_BYTES = 6 * 1024 * 1024
    private val memory = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    private val failed = HashSet<String>()
    private val gate = Semaphore(4)

    fun cached(url: String): ImageBitmap? = memory.get(url)

    suspend fun load(url: String, widthPx: Int): ImageBitmap? {
        memory.get(url)?.let { return it }
        if (synchronized(failed) { url in failed }) return null
        return gate.withPermit {
            withContext(Dispatchers.IO) {
                runCatching { fetch(url, widthPx) }.getOrNull()
            }
        }.also { bmp ->
            if (bmp != null) memory.put(url, bmp) else synchronized(failed) { failed += url }
        }
    }

    private fun fetch(url: String, widthPx: Int): ImageBitmap? {
        val c = URL(url).openConnection() as HttpURLConnection
        val bytes = try {
            c.connectTimeout = 8_000
            c.readTimeout = 12_000
            c.setRequestProperty("User-Agent", "GlassLauncher")
            if (c.responseCode != 200) return null
            c.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) return null
                }
                out.toByteArray()
            }
        } finally {
            c.disconnect()
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= widthPx) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
    }
}

/** An image from the web, cropped to fill; [placeholder] shows until it loads, or if it fails. */
@Composable
fun NetImage(url: String?, widthPx: Int, placeholder: Brush, modifier: Modifier) {
    val bitmap by produceState(url?.let(NetImages::cached), url) {
        if (url != null && value == null) value = NetImages.load(url, widthPx)
    }
    Box(modifier.background(placeholder)) {
        bitmap?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        }
    }
}
