package dev.glass.launcher

import android.graphics.Rect
import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max

// Timing from the design canvas ("Phân nhịp mở khóa").
private const val ENTRANCE_MS = 900f
private const val WALL_MS = 520f
private const val ICON_MS = 560f
private const val ICON_START_MS = 60f
private const val ICON_STAGGER_MS = 45f
private val WallEase = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private val IconEase = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1.08f)

private val Cell = 96.dp
private const val COLUMNS = 4
private const val WIDGET_ROWS = 2

/** One clock (0..1 over ENTRANCE_MS) that every element reads its own progress from. */
private class EntranceClock(private val anim: Animatable<Float, AnimationVector1D>) {
    val wall: Float
        get() = WallEase.transform((anim.value * ENTRANCE_MS / WALL_MS).coerceIn(0f, 1f))

    fun local(delayMs: Float): Float =
        IconEase.transform(((anim.value * ENTRANCE_MS - delayMs) / ICON_MS).coerceIn(0f, 1f))
}

/**
 * Icons start 128% big, pushed outward and transparent, then settle. Elements farther from the
 * centre start later, so it spreads like a wave. Read in the layer block: no recomposition per frame.
 */
private fun Modifier.entrance(clock: EntranceClock, col: Float, row: Float, cx: Float, cy: Float) =
    graphicsLayer {
        val l = clock.local(ICON_START_MS + hypot(col - cx, row - cy) * ICON_STAGGER_MS)
        val s = 1.28f - 0.28f * l
        scaleX = s
        scaleY = s
        val step = 46.dp.toPx()
        translationX = (col - cx) * step * (1f - l)
        translationY = (row - cy) * step * (1f - l)
        alpha = (l * 1.6f).coerceIn(0f, 1f)
    }

@Composable
fun HomeScreen(
    apps: List<AppEntry>,
    dock: List<AppEntry>,
    wallpaper: ImageBitmap?,
    tilt: State<Offset>,
    entrance: Entrance,
    homePresses: Int,
    onLaunch: (AppEntry, Rect) -> Unit,
    onPickWallpaper: () -> Unit,
) {
    val anim = remember { Animatable(1f) }
    val clock = remember(anim) { EntranceClock(anim) }
    val density = LocalDensity.current

    LaunchedEffect(entrance) {
        when (entrance) {
            Entrance.Armed -> anim.snapTo(0f) // screen off: wait in the start pose
            is Entrance.Playing -> anim.animateTo(1f, tween(ENTRANCE_MS.toInt(), easing = LinearEasing))
            Entrance.Idle -> Unit
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0B1226))) {
        val screen = IntSize(constraints.maxWidth, constraints.maxHeight)
        val layer = remember(wallpaper, screen) {
            wallpaper?.let { WallpaperLayer(it, screen, tilt) { 1.15f - 0.15f * clock.wall } }
        }
        CompositionLocalProvider(LocalWallpaper provides layer) {
            if (layer != null) {
                WallpaperView(layer) { with(density) { 22.dp.toPx() } * (1f - clock.wall) }
            }
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
                BoxWithConstraints(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pointerInput(Unit) { detectTapGestures(onLongPress = { onPickWallpaper() }) }
                ) {
                    val rows = max(WIDGET_ROWS + 1, floor((maxHeight - 32.dp) / Cell).toInt())
                    val cy = (rows - 1) / 2f
                    val pages = remember(apps, rows) {
                        paginate(apps, (rows - WIDGET_ROWS) * COLUMNS, rows * COLUMNS)
                    }
                    val pager = rememberPagerState { pages.size }
                    LaunchedEffect(homePresses) {
                        if (homePresses > 0) pager.animateScrollToPage(0)
                    }

                    Column(Modifier.fillMaxSize()) {
                        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { page ->
                            Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp)) {
                                val firstRow = if (page == 0) WIDGET_ROWS else 0
                                if (page == 0) {
                                    Box(Modifier.fillMaxWidth().height(Cell * WIDGET_ROWS).padding(8.dp)) {
                                        ClockWidget(
                                            Modifier.fillMaxSize()
                                                .entrance(clock, 1.5f, 0.5f, 1.5f, cy)
                                        )
                                    }
                                }
                                pages.getOrElse(page) { emptyList() }.chunked(COLUMNS).forEachIndexed { r, rowApps ->
                                    Row(Modifier.fillMaxWidth().height(Cell)) {
                                        for (c in 0 until COLUMNS) {
                                            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                                rowApps.getOrNull(c)?.let { app ->
                                                    AppIcon(
                                                        app = app,
                                                        showLabel = true,
                                                        modifier = Modifier.entrance(clock, c.toFloat(), (firstRow + r).toFloat(), 1.5f, cy),
                                                        onLaunch = onLaunch,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        PageDots(count = pages.size, current = pager.currentPage)
                    }
                }

                if (dock.isNotEmpty()) {
                    Glass(
                        shape = RoundedCornerShape(34.dp),
                        modifier = Modifier
                            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                            .fillMaxWidth()
                            .height(92.dp)
                            .entrance(clock, 1.5f, 7f, 1.5f, 2.5f),
                    ) {
                        Row(
                            Modifier.fillMaxSize().padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            dock.forEach { AppIcon(it, showLabel = false, modifier = Modifier, onLaunch = onLaunch) }
                        }
                    }
                }
            }
        }
    }
}

private fun paginate(apps: List<AppEntry>, firstPage: Int, perPage: Int): List<List<AppEntry>> {
    val pages = mutableListOf(apps.take(firstPage))
    pages += apps.drop(firstPage).chunked(perPage)
    return pages
}

@Composable
private fun AppIcon(
    app: AppEntry,
    showLabel: Boolean,
    modifier: Modifier,
    onLaunch: (AppEntry, Rect) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val bounds = remember { Rect() }
    Column(
        modifier
            .width(76.dp)
            .onGloballyPositioned {
                val b = it.boundsInWindow()
                bounds.set(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
            }
            .clickable(interactionSource = source, indication = null) { onLaunch(app, Rect(bounds)) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            bitmap = app.icon,
            contentDescription = if (showLabel) null else app.label,
            modifier = Modifier
                .size(60.dp)
                .graphicsLayer { alpha = if (pressed) 0.6f else 1f },
        )
        if (showLabel) {
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = app.label,
                style = LabelStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val LabelStyle = TextStyle(
    color = Color.White,
    fontSize = 12.sp,
    fontWeight = FontWeight.Medium,
    textAlign = TextAlign.Center,
    shadow = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 1f), 3f),
)

@Composable
private fun PageDots(count: Int, current: Int) {
    if (count < 2) return
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        repeat(count) { i ->
            Box(
                Modifier
                    .padding(horizontal = 4.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (i == current) Color.White else Color.White.copy(alpha = 0.4f))
            )
        }
    }
}

@Composable
private fun ClockWidget(modifier: Modifier) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    val locale = Locale.getDefault()
    val weekday = now.format(DateTimeFormatter.ofPattern("EEEE", locale))
        .replaceFirstChar { it.titlecase(locale) }
    val month = now.format(DateTimeFormatter.ofPattern("MMMM, yyyy", locale))
    val timePattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
    val time = now.format(DateTimeFormatter.ofPattern(timePattern, locale))

    Glass(shape = RoundedCornerShape(28.dp), modifier = modifier) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                BasicText(weekday, style = TextStyle(Color.White.copy(alpha = 0.85f), 14.sp, FontWeight.SemiBold))
                BasicText(now.dayOfMonth.toString(), style = TextStyle(Color.White, 52.sp, FontWeight.Light))
                BasicText(month, style = TextStyle(Color.White.copy(alpha = 0.85f), 13.sp))
            }
            Column(
                Modifier.fillMaxHeight(),
                verticalArrangement = Arrangement.Bottom,
                horizontalAlignment = Alignment.End,
            ) {
                BasicText(
                    time,
                    style = TextStyle(Color.White, 44.sp, FontWeight.Medium, fontFeatureSettings = "tnum"),
                )
            }
        }
    }
}
