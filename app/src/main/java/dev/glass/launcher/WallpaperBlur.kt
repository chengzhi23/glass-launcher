package dev.glass.launcher

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The wallpaper blurred once, at low resolution, like iOS does its materials.
 *
 * Everything behind a glass panel is the wallpaper, a still image, so the blur does not need to
 * be redone per frame: panels and a steady wallpaper blur draw this small image stretched over
 * the same rectangle as the sharp one (bilinear scaling hides the low resolution, since the
 * blur removes that detail anyway). Moving with the tilt then costs one image draw, no blur.
 * It is made again only when the wallpaper, the screen size or the radius changes.
 * Being plain pixels, it also gives real frosted glass on phones older than Android 12.
 */
@Composable
fun rememberBlurredWallpaper(source: ImageBitmap?, screen: IntSize, radiusPx: Float): State<ImageBitmap?> =
    produceState<ImageBitmap?>(null, source, screen, radiusPx) {
        value = if (source == null || radiusPx < 0.5f || screen.width == 0) null
        else withContext(Dispatchers.Default) { blurWallpaper(source, screen, radiusPx) }
    }

private fun blurWallpaper(source: ImageBitmap, screen: IntSize, radiusPx: Float): ImageBitmap {
    var src = source.asAndroidBitmap()
    if (src.config == Bitmap.Config.HARDWARE) src = src.copy(Bitmap.Config.ARGB_8888, false)

    // Same sigma as the GPU blur (RenderEffect) for this radius, so the look does not change.
    val sigma = 0.57735f * radiusPx + 0.5f
    // Work at a fraction of the size it is drawn at; keep at least ~3 px of blur in the small image.
    val drawnScale = max(screen.width.toFloat() / src.width, screen.height.toFloat() / src.height) * BASE_SCALE
    val factor = (sigma / 3f).coerceIn(1f, 8f)
    val w = max(1, (src.width * drawnScale / factor).roundToInt())
    val h = max(1, (src.height * drawnScale / factor).roundToInt())
    val small = Bitmap.createScaledBitmap(src, w, h, true)

    val px = IntArray(w * h)
    small.getPixels(px, 0, w, 0, 0, w, h)
    // Three box blurs in a row approximate a Gaussian with sigma ≈ box radius.
    val r = max(1, (sigma / factor).roundToInt())
    val tmp = IntArray(px.size)
    repeat(3) {
        boxPass(px, tmp, w, h, r, horizontal = true)
        boxPass(tmp, px, w, h, r, horizontal = false)
    }
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** One box blur along rows or columns, edges clamped, with a running sum per channel. */
private fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
    val lines = if (horizontal) h else w
    val len = if (horizontal) w else h
    val step = if (horizontal) 1 else w
    val div = 2 * r + 1
    for (line in 0 until lines) {
        val base = if (horizontal) line * w else line
        fun at(i: Int) = src[base + i.coerceIn(0, len - 1) * step]
        var a = 0; var red = 0; var g = 0; var b = 0
        for (i in -r..r) {
            val c = at(i)
            a += c ushr 24; red += (c shr 16) and 0xff; g += (c shr 8) and 0xff; b += c and 0xff
        }
        for (i in 0 until len) {
            dst[base + i * step] = ((a / div) shl 24) or ((red / div) shl 16) or ((g / div) shl 8) or (b / div)
            val add = at(i + r + 1)
            val sub = at(i - r)
            a += (add ushr 24) - (sub ushr 24)
            red += ((add shr 16) and 0xff) - ((sub shr 16) and 0xff)
            g += ((add shr 8) and 0xff) - ((sub shr 8) and 0xff)
            b += (add and 0xff) - (sub and 0xff)
        }
    }
}
