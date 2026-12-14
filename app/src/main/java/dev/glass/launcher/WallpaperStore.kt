package dev.glass.launcher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * The launcher draws its own wallpaper so the glass panels can blur exactly what is behind them.
 * (Third-party apps can't read the system wallpaper on recent Android without broad permissions.)
 * A picked photo is kept in app storage and also set as the real system wallpaper, home and lock
 * screen, so the Samsung lock screen matches.
 */
class WallpaperStore(private val context: Context, private val scope: CoroutineScope) {
    val bitmap = mutableStateOf<ImageBitmap?>(null)

    private val file get() = File(context.filesDir, "wallpaper.jpg")

    init {
        scope.launch {
            bitmap.value = withContext(Dispatchers.IO) { loadSaved() ?: makeDefault() }.asImageBitmap()
        }
    }

    fun setFrom(uri: Uri) {
        scope.launch {
            val decoded = withContext(Dispatchers.IO) {
                runCatching { decode(uri).also(::save) }.getOrNull()
            }
            if (decoded != null) {
                bitmap.value = decoded.asImageBitmap()
                withContext(Dispatchers.IO) { setSystemWallpaper(decoded) }
            }
        }
    }

    /** Back to the built-in look, for the launcher and the system wallpaper alike. */
    fun reset() {
        scope.launch {
            val def = withContext(Dispatchers.IO) {
                file.delete()
                makeDefault().also(::setSystemWallpaper)
            }
            bitmap.value = def.asImageBitmap()
        }
    }

    private fun setSystemWallpaper(b: Bitmap) {
        runCatching {
            WallpaperManager.getInstance(context)
                .setBitmap(b, null, true, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
        }
    }

    private fun screen(): Pair<Int, Int> {
        val m = context.resources.displayMetrics
        val w = max(1, min(m.widthPixels, m.heightPixels))
        val h = max(1, max(m.widthPixels, m.heightPixels))
        return w to h
    }

    private fun loadSaved(): Bitmap? =
        if (file.exists()) BitmapFactory.decodeFile(file.path) else null

    private fun save(b: Bitmap) {
        file.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    }

    private fun decode(uri: Uri): Bitmap {
        val (w, h) = screen()
        if (Build.VERSION.SDK_INT >= 28) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSampleSize(max(1, min(info.size.width / w, info.size.height / h)))
            }
        }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        opts.inSampleSize = max(1, min(opts.outWidth / w, opts.outHeight / h))
        opts.inJustDecodeBounds = false
        return context.contentResolver.openInputStream(uri)!!.use {
            BitmapFactory.decodeStream(it, null, opts)!!
        }
    }

    /** Soft colour blobs on deep navy, the same look as the design canvas. Half resolution: it is soft anyway. */
    private fun makeDefault(): Bitmap {
        val (w, h) = screen()
        val bw = w / 2
        val bh = h / 2
        val b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(0xFF0B1226.toInt())
        fun blob(x: Float, y: Float, r: Float, color: Int) {
            val cx = x * bw
            val cy = y * bh
            val radius = r * bw
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(cx, cy, radius, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
            }
            c.drawCircle(cx, cy, radius, paint)
        }
        blob(0.15f, 0.15f, 0.95f, 0xCC1F8A9E.toInt())
        blob(1.00f, 0.50f, 0.85f, 0xCC6B4FD8.toInt())
        blob(0.25f, 0.85f, 0.75f, 0xCCE0794A.toInt())
        blob(0.95f, 1.00f, 0.55f, 0xCC2C5BD6.toInt())
        return b
    }
}
