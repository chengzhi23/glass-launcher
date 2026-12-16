package dev.glass.launcher

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.text.format.DateFormat
import android.view.ViewGroup
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JTextStyle
import java.util.Locale
import kotlin.math.abs

val WidgetShape = RoundedCornerShape(22.dp)

/** What a widget face needs besides the widget itself. */
class WidgetEnv(
    val weather: WeatherData?,
    val weatherAllowed: Boolean,
    val appWidgets: AppWidgets?,
)

/**
 * One widget's face, iOS-style: solid backgrounds, no glass. [sample] draws placeholder content
 * for the widget gallery (a drawn picture instead of the user's photos, sample weather until real).
 */
@Composable
fun WidgetFace(w: HomeWidget, env: WidgetEnv, modifier: Modifier = Modifier, sample: Boolean = false) {
    Box(modifier.clip(WidgetShape)) {
        when (w.kind) {
            WidgetKind.CLOCK -> ClockFace(w.size)
            WidgetKind.WEATHER -> WeatherFace(w.size, env.weather ?: if (sample || env.weatherAllowed) SampleWeather else null, loading = !sample && env.weatherAllowed && env.weather == null)
            WidgetKind.PHOTO -> PhotoFace(w, sample)
            WidgetKind.APP -> if (env.appWidgets != null && w.appWidgetId >= 0) AppWidgetFace(w.appWidgetId, env.appWidgets) else Box(Modifier.fillMaxSize().background(Color(0xFF2C2C2E)))
        }
    }
}

// ---------------------------------------------------------------- Clock

private val ClockBg = Color(0xFF1C1C1E)
private val ClockOrange = Color(0xFFFF9F0A)

@Composable
private fun rememberNow(): ZonedDateTime {
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = ZonedDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    return now
}

@Composable
private fun ClockFace(size: WidgetSize) {
    val context = LocalContext.current
    val now = rememberNow()
    val locale = Locale.getDefault()
    val time = now.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", locale))
    val weekday = now.format(DateTimeFormatter.ofPattern("EEEE", locale)).replaceFirstChar { it.titlecase(locale) }
    val monthYear = now.format(DateTimeFormatter.ofPattern("MMMM, yyyy", locale))
    val soft = Color.White.copy(alpha = 0.72f)
    Box(Modifier.fillMaxSize().background(ClockBg)) {
        when (size) {
            WidgetSize.S -> AnalogClock(now, Modifier.fillMaxSize().padding(12.dp))
            WidgetSize.M -> Row(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    BasicText(weekday, style = TextStyle(ClockOrange, 14.sp, FontWeight.SemiBold))
                    BasicText(now.dayOfMonth.toString(), style = TextStyle(Color.White, 52.sp, FontWeight.Light))
                    BasicText(monthYear, style = TextStyle(soft, 13.sp))
                }
                Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.End) {
                    BasicText(time, style = TextStyle(Color.White, 44.sp, FontWeight.Medium, fontFeatureSettings = "tnum"))
                }
            }
            WidgetSize.L -> Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnalogClock(now, Modifier.size(140.dp))
                    Spacer(Modifier.width(18.dp))
                    Column {
                        BasicText(time, style = TextStyle(Color.White, 42.sp, FontWeight.Medium, fontFeatureSettings = "tnum"))
                        BasicText("$weekday, ${now.dayOfMonth} $monthYear", style = TextStyle(soft, 14.sp, lineHeight = 19.sp))
                    }
                }
                Spacer(Modifier.weight(1f))
                WorldCities.forEach { (name, zone) ->
                    val there = now.withZoneSameInstant(ZoneId.of(zone))
                    val diffH = (there.offset.totalSeconds - now.offset.totalSeconds) / 3600
                    val day = when (there.toLocalDate().compareTo(now.toLocalDate()).coerceIn(-1, 1)) {
                        1 -> "Ngày mai"
                        -1 -> "Hôm qua"
                        else -> "Hôm nay"
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.14f)))
                    Row(Modifier.fillMaxWidth().height(46.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            BasicText(name, style = TextStyle(Color.White, 15.sp, FontWeight.SemiBold))
                            BasicText("$day, ${if (diffH >= 0) "+" else "−"}${abs(diffH)} giờ", style = TextStyle(soft, 12.sp))
                        }
                        BasicText(
                            there.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", locale)),
                            style = TextStyle(Color.White, 24.sp, fontFeatureSettings = "tnum"),
                        )
                    }
                }
            }
        }
    }
}

private val WorldCities = listOf("Tokyo" to "Asia/Tokyo", "Paris" to "Europe/Paris", "New York" to "America/New_York")

/** White face, dark hands, orange centre, like the iOS clock widget. */
@Composable
private fun AnalogClock(now: ZonedDateTime, modifier: Modifier) {
    Canvas(modifier) {
        val r = size.minDimension / 2f
        val c = center
        drawCircle(Color.White, r, c)
        for (i in 0 until 12) {
            rotate(i * 30f, c) {
                val major = i % 3 == 0
                drawLine(
                    if (major) ClockBg else ClockBg.copy(alpha = 0.45f),
                    Offset(c.x, c.y - r * 0.9f),
                    Offset(c.x, c.y - r * (if (major) 0.76f else 0.82f)),
                    strokeWidth = r * (if (major) 0.045f else 0.025f),
                    cap = StrokeCap.Round,
                )
            }
        }
        val h = (now.hour % 12) * 30f + now.minute * 0.5f
        val m = now.minute * 6f
        rotate(h, c) { drawLine(ClockBg, Offset(c.x, c.y + r * 0.06f), Offset(c.x, c.y - r * 0.5f), r * 0.085f, StrokeCap.Round) }
        rotate(m, c) { drawLine(ClockBg, Offset(c.x, c.y + r * 0.1f), Offset(c.x, c.y - r * 0.78f), r * 0.05f, StrokeCap.Round) }
        drawCircle(ClockOrange, r * 0.065f, c)
    }
}

// ---------------------------------------------------------------- Weather

private val SampleWeather = WeatherData(
    place = "Hà Nội", temp = 18, sky = Sky.PART, day = true, min = 15, max = 21,
    hours = listOf(
        HourWeather(9, 18, Sky.PART, true), HourWeather(10, 19, Sky.PART, true), HourWeather(11, 20, Sky.CLEAR, true),
        HourWeather(12, 21, Sky.CLEAR, true), HourWeather(13, 21, Sky.CLOUD, true), HourWeather(14, 20, Sky.CLOUD, true),
    ),
    days = listOf(
        DayWeather(LocalDate.now(), 15, 21, Sky.PART), DayWeather(LocalDate.now().plusDays(1), 14, 20, Sky.CLOUD),
        DayWeather(LocalDate.now().plusDays(2), 13, 17, Sky.RAIN), DayWeather(LocalDate.now().plusDays(3), 12, 18, Sky.PART),
        DayWeather(LocalDate.now().plusDays(4), 14, 22, Sky.CLEAR),
    ),
    fetchedAt = 0L,
)

private fun skyBrush(sky: Sky, day: Boolean): Brush = Brush.verticalGradient(
    when {
        !day -> listOf(Color(0xFF0E1A3A), Color(0xFF2A3D6C))
        sky == Sky.CLEAR || sky == Sky.PART -> listOf(Color(0xFF3F78C4), Color(0xFF78A6DB))
        sky == Sky.CLOUD || sky == Sky.FOG -> listOf(Color(0xFF5A6F86), Color(0xFF8C9FB3))
        else -> listOf(Color(0xFF465566), Color(0xFF718090))
    }
)

@Composable
private fun WeatherFace(size: WidgetSize, data: WeatherData?, loading: Boolean) {
    val d = data
    Box(Modifier.fillMaxSize().background(skyBrush(d?.sky ?: Sky.PART, d?.day ?: true))) {
        if (d == null || loading) {
            BasicText(
                if (loading) "Đang lấy thời tiết…" else "Chạm để cho phép vị trí và xem thời tiết nơi bạn ở",
                modifier = Modifier.align(Alignment.Center).padding(16.dp),
                style = TextStyle(Color.White, 14.sp, FontWeight.Medium, textAlign = TextAlign.Center, lineHeight = 19.sp),
            )
            return@Box
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth().then(if (size == WidgetSize.L) Modifier.height(132.dp) else Modifier.weight(1f))) {
                Column((if (size == WidgetSize.S) Modifier.weight(1f) else Modifier.width(112.dp)).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        BasicText(d.place, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(Color.White, 15.sp, FontWeight.SemiBold))
                        BasicText("${d.temp}°", style = TextStyle(Color.White, 42.sp, FontWeight.Light))
                    }
                    Column {
                        SkyIcon(d.sky, d.day, Modifier.size(24.dp))
                        BasicText(skyText(d.sky, d.day), maxLines = 1, style = TextStyle(Color.White, 13.sp, FontWeight.Medium))
                        BasicText("C:${d.max}° T:${d.min}°", maxLines = 1, style = TextStyle(Color.White.copy(alpha = 0.85f), 13.sp))
                    }
                }
                if (size != WidgetSize.S) {
                    Row(Modifier.weight(1f).fillMaxHeight(), verticalAlignment = Alignment.Bottom) {
                        d.hours.take(5).forEachIndexed { i, h ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                BasicText(if (i == 0) "Nay" else "${h.hour}h", style = TextStyle(Color.White.copy(alpha = 0.85f), 12.sp))
                                SkyIcon(h.sky, h.day, Modifier.size(22.dp))
                                BasicText("${h.temp}°", style = TextStyle(Color.White, 15.sp, FontWeight.Medium))
                            }
                        }
                    }
                }
            }
            if (size == WidgetSize.L) {
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.22f)))
                val lo = d.days.minOfOrNull { it.min } ?: 0
                val hi = (d.days.maxOfOrNull { it.max } ?: 1).coerceAtLeast(lo + 1)
                val locale = Locale.getDefault()
                Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.SpaceEvenly) {
                    d.days.forEachIndexed { i, day ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            BasicText(
                                if (i == 0) "Hôm nay" else day.date.dayOfWeek.getDisplayName(JTextStyle.FULL, locale).replaceFirstChar { it.titlecase(locale) },
                                modifier = Modifier.width(78.dp),
                                maxLines = 1,
                                style = TextStyle(Color.White, 14.sp, FontWeight.Medium),
                            )
                            SkyIcon(day.sky, true, Modifier.size(22.dp))
                            BasicText("${day.min}°", modifier = Modifier.width(38.dp), style = TextStyle(Color.White.copy(alpha = 0.75f), 14.sp, textAlign = TextAlign.End))
                            Canvas(Modifier.weight(1f).height(5.dp).padding(horizontal = 8.dp)) {
                                drawRoundRect(Color.White.copy(alpha = 0.2f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(this.size.height / 2))
                                val x0 = this.size.width * (day.min - lo) / (hi - lo)
                                val x1 = this.size.width * (day.max - lo) / (hi - lo)
                                drawRoundRect(
                                    Brush.horizontalGradient(listOf(Color(0xFF8FD3FF), Color(0xFFFFCF5A))),
                                    topLeft = Offset(x0, 0f),
                                    size = Size((x1 - x0).coerceAtLeast(this.size.height), this.size.height),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(this.size.height / 2),
                                )
                            }
                            BasicText("${day.max}°", modifier = Modifier.width(32.dp), style = TextStyle(Color.White, 14.sp, textAlign = TextAlign.End))
                        }
                    }
                }
            }
        }
    }
}

private val SunYellow = Color(0xFFFFD35A)
private val RainBlue = Color(0xFFE3F1FF)

/** Weather symbols drawn in a 24-unit box. */
@Composable
fun SkyIcon(sky: Sky, day: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        scale(size.minDimension / 24f, pivot = Offset.Zero) { drawSky(sky, day) }
    }
}

private fun DrawScope.cloud(dy: Float = 0f, color: Color = Color.White.copy(alpha = 0.95f)) {
    val p = Path().apply {
        moveTo(8f, 20f + dy)
        cubicTo(3.5f, 20f + dy, 2.5f, 13f + dy, 7.4f, 11f + dy)
        cubicTo(8.5f, 5f + dy, 17f, 4.5f + dy, 18.8f, 11.6f + dy)
        cubicTo(23f, 12f + dy, 22.5f, 20f + dy, 18.5f, 20f + dy)
        close()
    }
    drawPath(p, color)
}

private fun DrawScope.drawSky(sky: Sky, day: Boolean) {
    when (sky) {
        Sky.CLEAR -> if (day) {
            drawCircle(SunYellow, 5f, Offset(12f, 12f))
            for (i in 0 until 8) rotate(i * 45f, Offset(12f, 12f)) {
                drawLine(SunYellow, Offset(12f, 2.5f), Offset(12f, 4.5f), 1.8f, StrokeCap.Round)
            }
        } else {
            val moon = Path().apply {
                moveTo(15f, 4f)
                cubicTo(9f, 4.5f, 6.5f, 12f, 10f, 16.5f)
                cubicTo(13f, 20.5f, 19f, 20f, 21f, 15.5f)
                cubicTo(15.5f, 17f, 11f, 10.5f, 15f, 4f)
                close()
            }
            drawPath(moon, Color(0xFFF2F0D8))
        }
        Sky.PART -> {
            if (day) drawCircle(SunYellow, 4.5f, Offset(9f, 8f)) else drawCircle(Color(0xFFF2F0D8), 4f, Offset(9f, 8f))
            cloud()
        }
        Sky.CLOUD -> cloud()
        Sky.FOG -> {
            cloud(-3f)
            drawLine(Color.White, Offset(4f, 20f), Offset(20f, 20f), 1.6f, StrokeCap.Round)
            drawLine(Color.White, Offset(6f, 23f), Offset(18f, 23f), 1.6f, StrokeCap.Round)
        }
        Sky.RAIN, Sky.STORM -> {
            cloud(-5f)
            if (sky == Sky.STORM) {
                val bolt = Path().apply { moveTo(13f, 15f); lineTo(9.5f, 20f); lineTo(12f, 20f); lineTo(10.5f, 24f); lineTo(15f, 18.5f); lineTo(12.5f, 18.5f); close() }
                drawPath(bolt, SunYellow)
            } else {
                listOf(8f, 12f, 16f).forEach { x -> drawLine(RainBlue, Offset(x + 1f, 18f), Offset(x, 21.5f), 1.8f, StrokeCap.Round) }
            }
        }
        Sky.SNOW -> {
            cloud(-5f)
            listOf(8f to 19f, 12f to 21.5f, 16f to 19f).forEach { (x, y) -> drawCircle(Color.White, 1.3f, Offset(x, y)) }
        }
    }
}

// ---------------------------------------------------------------- Photo

@Composable
private fun PhotoFace(w: HomeWidget, sample: Boolean) {
    if (sample) {
        PaintedPhoto(Modifier.fillMaxSize())
        return
    }
    if (w.photos.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color(0xFF2C2C2E)), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StrokeIcon("M4 5h16v14H4zM4 15l5-5 4 4 3-3 4 4", 30.dp)
                BasicText("Chạm để chọn ảnh", style = TextStyle(Color.White, 14.sp, FontWeight.Medium))
            }
        }
        return
    }
    val context = LocalContext.current
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val px = with(density) { maxOf(maxWidth, maxHeight).roundToPx() }
        // A different picture each hour.
        val hour = rememberNow().let { it.toEpochSecond() / 3600 }
        val uri = w.photos[(hour % w.photos.size).toInt()]
        val bitmap by produceState<ImageBitmap?>(null, uri, px) { value = withContext(Dispatchers.IO) { decodeSized(context, uri, px) } }
        val b = bitmap
        if (b != null) {
            Image(b, contentDescription = "Ảnh", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize().background(Color(0xFF2C2C2E)))
        }
    }
}

/** Loads a picked picture at about [px] on its short side, so a 12 MP photo doesn't fill the memory. */
private fun decodeSized(context: Context, uri: String, px: Int): ImageBitmap? = runCatching {
    val u = Uri.parse(uri)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    context.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, opts) }?.asImageBitmap()
}.getOrNull()

/** The gallery's stand-in picture: a sunset over hills and sea. */
@Composable
private fun PaintedPhoto(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFF4B46B8), Color(0xFFE3727A), Color(0xFFF7B867)), endY = h * 0.68f))
        drawCircle(Color(0xFFFFE2A8), h * 0.1f, Offset(w * 0.66f, h * 0.56f))
        val far = Path().apply {
            moveTo(0f, h * 0.6f); lineTo(w * 0.17f, h * 0.43f); lineTo(w * 0.3f, h * 0.53f); lineTo(w * 0.46f, h * 0.34f)
            lineTo(w * 0.64f, h * 0.57f); lineTo(w * 0.77f, h * 0.49f); lineTo(w, h * 0.61f); lineTo(w, h * 0.69f); lineTo(0f, h * 0.69f); close()
        }
        drawPath(far, Color(0xFF7A4F8F).copy(alpha = 0.8f))
        val near = Path().apply {
            moveTo(0f, h * 0.66f); lineTo(w * 0.13f, h * 0.57f); lineTo(w * 0.26f, h * 0.63f); lineTo(w * 0.43f, h * 0.51f)
            lineTo(w * 0.6f, h * 0.65f); lineTo(w * 0.86f, h * 0.56f); lineTo(w, h * 0.65f); lineTo(w, h * 0.7f); lineTo(0f, h * 0.7f); close()
        }
        drawPath(near, Color(0xFF4C3A78))
        drawRect(Brush.verticalGradient(listOf(Color(0xFFE9897A), Color(0xFF2A3F86)), startY = h * 0.69f, endY = h), Offset(0f, h * 0.69f), Size(w, h * 0.31f))
        listOf(0.72f to 0.17f, 0.76f to 0.24f, 0.81f to 0.14f).forEach { (y, half) ->
            drawLine(Color(0xFFFFE2A8).copy(alpha = 0.7f), Offset(w * (0.66f - half), h * y), Offset(w * (0.66f + half), h * y), h * 0.009f, StrokeCap.Round)
        }
    }
}

// ---------------------------------------------------------------- Android app widgets

@Composable
private fun AppWidgetFace(id: Int, host: AppWidgets) {
    val density = LocalDensity.current
    AndroidView(
        factory = { ctx ->
            // The app may be gone: then an empty view. A view from an earlier page is moved here.
            val v = host.view(id) ?: android.widget.FrameLayout(ctx)
            (v.parent as? ViewGroup)?.removeView(v)
            v
        },
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { s -> with(density) { host.resize(id, s.width.toDp().value, s.height.toDp().value) } },
    )
}
