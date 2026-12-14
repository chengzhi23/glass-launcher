package dev.glass.launcher

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Real GPU blur (RenderEffect) exists from Android 12. Older phones get a frosted tint instead. */
val CanBlur = Build.VERSION.SDK_INT >= 31

/** Everything needed to draw the wallpaper at the same place from anywhere on screen. */
class WallpaperLayer(
    val bitmap: ImageBitmap,
    val screen: IntSize,
    val tilt: State<Offset>,
    val zoom: () -> Float,
)

val LocalWallpaper = staticCompositionLocalOf<WallpaperLayer?> { null }

/** Tunable look of every glass panel, from the settings. */
data class GlassStyle(
    val blur: Dp = 28.dp,
    val opacity: Float = 0.14f,
    val dim: Float = 0.12f,
    /** The wallpaper blurred once at [blur] (see WallpaperBlur.kt); null until ready. */
    val blurred: ImageBitmap? = null,
)

val LocalGlassStyle = staticCompositionLocalOf { GlassStyle() }

/** Extra scale so the parallax shift never shows an edge. */
internal const val BASE_SCALE = 1.08f

/**
 * Draws the wallpaper as it appears on screen, shifted so that [origin] (this element's
 * position in the root) lines up. A glass panel uses this to blur exactly what is behind it.
 */
fun DrawScope.drawWallpaper(layer: WallpaperLayer, origin: Offset, image: ImageBitmap = layer.bitmap) {
    val sw = layer.screen.width.toFloat()
    val sh = layer.screen.height.toFloat()
    val bw = layer.bitmap.width
    val bh = layer.bitmap.height
    val scale = max(sw / bw, sh / bh) * BASE_SCALE * layer.zoom()
    val dw = bw * scale
    val dh = bh * scale
    val shift = 14.dp.toPx()
    val t = layer.tilt.value
    val left = (sw - dw) / 2f + t.x * shift - origin.x
    val top = (sh - dh) / 2f + t.y * shift - origin.y
    // [image] may be a smaller (pre-blurred) copy: it is stretched over the same rectangle.
    drawImage(
        image = image,
        srcSize = IntSize(image.width, image.height),
        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
        dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
        filterQuality = FilterQuality.Low,
    )
}

/** Full-screen wallpaper with an optional (animated) blur and a light dim for icon legibility. */
@Composable
fun WallpaperView(
    layer: WallpaperLayer,
    /** The wallpaper blurred once at [steadyPx]: used instead of a live blur when the blur is at that radius. */
    steady: ImageBitmap? = null,
    steadyPx: Float = 0f,
    blurPx: () -> Float,
) {
    val dim = LocalGlassStyle.current.dim
    fun useSteady(r: Float) = steady != null && steadyPx >= 0.5f && abs(r - steadyPx) < 0.5f
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                if (CanBlur) {
                    val r = blurPx()
                    renderEffect = if (r > 0.5f && !useSteady(r)) BlurEffect(r, r, TileMode.Clamp) else null
                }
            }
            .drawBehind {
                drawWallpaper(layer, Offset.Zero, if (useSteady(blurPx())) steady!! else layer.bitmap)
                if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
            }
    )
}

/** A frosted-glass panel: blurred wallpaper behind, white tint, hairline border. */
@Composable
fun Glass(
    shape: Shape,
    modifier: Modifier = Modifier,
    /** Overrides the white tint, e.g. a darker sheet for readable settings text. */
    tint: Color? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val layer = LocalWallpaper.current
    val style = LocalGlassStyle.current
    val origin = remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .onGloballyPositioned { origin.value = it.positionInRoot() }
            .clip(shape)
    ) {
        if (layer != null) {
            val blurred = style.blurred
            Box(
                Modifier
                    .matchParentSize()
                    .then(
                        // The pre-blurred wallpaper needs no live blur; until it's ready, blur on the GPU.
                        if (blurred == null && CanBlur && style.blur > 0.dp) Modifier.blur(style.blur, BlurredEdgeTreatment.Rectangle)
                        else Modifier
                    )
                    .drawBehind { drawWallpaper(layer, origin.value, blurred ?: layer.bitmap) }
            )
        }
        Box(
            Modifier
                .matchParentSize()
                .background(tint ?: Color.White.copy(alpha = if (CanBlur || style.blurred != null) style.opacity else (style.opacity + 0.10f).coerceAtMost(0.5f)))
                .border(1.dp, Color.White.copy(alpha = 0.28f), shape)
        )
        content()
    }
}
