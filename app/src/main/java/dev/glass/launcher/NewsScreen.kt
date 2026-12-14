package dev.glass.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Muted = Color.White.copy(alpha = 0.72f)
private val CardShape = RoundedCornerShape(22.dp)
private val Serif = FontFamily.Serif
/** The digest's blackletter masthead (SIL OFL, see licenses/). It has no "ả": that letter falls back to the system font, as on the web page. */
private val Masthead = FontFamily(Font(R.font.unifraktur_maguntia))
private const val STAR = "M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1-4.4-4.3 6.1-.9z"
private const val SPARK = "M12 2l2.2 6.8L21 11l-6.8 2.2L12 20l-2.2-6.8L3 11l6.8-2.2z"
private val HUES = floatArrayOf(32f, 190f, 262f, 150f, 210f, 12f, 300f, 175f)

/** Shown while a picture loads or when there is none to load: a colour of the section. */
private fun artBrush(hue: Float, i: Int) = Brush.linearGradient(
    listOf(Color.hsl(hue, 0.55f, 0.45f), Color.hsl((hue + 40f) % 360f, 0.6f, 0.28f)),
    start = Offset(if (i % 2 == 0) 0f else Float.POSITIVE_INFINITY, 0f),
    end = Offset(if (i % 2 == 0) Float.POSITIVE_INFINITY else 0f, Float.POSITIVE_INFINITY),
)

/**
 * The daily digest, left of the first home page like the iOS Today view. [progress] 0..1 is how
 * far it has slid in from the left; swiping on it is handed back through [onSwipe] / [onSwipeEnd].
 */
@Composable
fun NewsScreen(
    progress: () -> Float,
    repo: NewsRepository,
    onOpen: (String) -> Unit,
    onClose: () -> Unit,
    onSwipe: (Float) -> Unit,
    onSwipeEnd: (Float) -> Unit,
) {
    val layer = LocalWallpaper.current
    val glass = LocalGlassStyle.current
    val edition = repo.edition.value
    var tab by remember { mutableStateOf("all") }
    val expanded = remember { mutableStateOf(setOf<String>()) }
    val list = rememberLazyListState()
    LaunchedEffect(tab) { list.scrollToItem(0) }
    BackHandler { onClose() }

    val swipe = rememberDraggableState { onSwipe(it) }
    Box(
        Modifier
            .fillMaxSize()
            .draggable(swipe, Orientation.Horizontal, onDragStopped = { v -> onSwipeEnd(v) })
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress().coerceIn(0f, 1f) }
                .drawBehind {
                    if (layer != null) drawWallpaper(layer, Offset.Zero, glass.blurred ?: layer.bitmap)
                    drawRect(Color(0xFF080C1C).copy(alpha = if (glass.blurred != null) 0.38f else 0.6f))
                }
        )
        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = -size.width * (1f - progress().coerceIn(0f, 1f)) }
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            // Fixed head: the masthead, the date line and the sections; only the articles scroll.
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)) {
                BasicText(
                    "Bản Tin",
                    style = TextStyle(
                        Color.White, 48.sp, fontFamily = Masthead,
                        shadow = Shadow(Color.Black.copy(alpha = 0.3f), Offset(0f, 2f), 10f),
                    ),
                )
                Row(
                    Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth()
                        .drawBehind {
                            // Double rule on top, single below, like the paper's date line.
                            val w = size.width
                            val c = Color.White.copy(alpha = 0.55f)
                            drawLine(c, Offset(0f, 0.5f), Offset(w, 0.5f), 1f)
                            drawLine(c, Offset(0f, 3.5f), Offset(w, 3.5f), 1f)
                            drawLine(Color.White.copy(alpha = 0.4f), Offset(0f, size.height - 0.5f), Offset(w, size.height - 0.5f), 1f)
                        }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(edition?.date.orEmpty(), style = TextStyle(Color.White.copy(alpha = 0.85f), 12.sp))
                    BasicText(
                        edition?.let { e -> listOf("${e.total} bài mới", e.time).filter { it.isNotBlank() }.joinToString(" · ") }.orEmpty(),
                        style = TextStyle(Color.White.copy(alpha = 0.85f), 12.sp),
                    )
                }
            }
            if (edition != null) {
                val chips = buildList {
                    add("all" to "Tất cả")
                    add("saved" to "Đã lưu (${repo.saved.value.size})")
                    edition.sections.forEach { add(it.id to "${it.name} ${it.items.size}") }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(chips, key = { it.first }) { (id, label) ->
                        val on = tab == id
                        Box(
                            Modifier
                                .heightIn(min = 36.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (on) Color.White else Color.White.copy(alpha = 0.16f))
                                .border(1.dp, if (on) Color.White else Color.White.copy(alpha = 0.28f), RoundedCornerShape(50))
                                .clickable(role = Role.Tab) { tab = id }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(label, style = TextStyle(if (on) Color(0xFF0B1226) else Color.White, 13.sp, FontWeight.SemiBold))
                        }
                    }
                }
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // Articles fade out at the top edge instead of being cut by a line.
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = 18.dp.toPx()),
                            blendMode = BlendMode.DstIn,
                        )
                    }
            ) {
                when {
                    edition == null -> Message(
                        if (repo.loading.value || !repo.failed.value) "Đang tải bản tin…" else "Không tải được bản tin. Kiểm tra kết nối mạng.",
                    )
                    tab == "saved" && repo.saved.value.isEmpty() -> Message("Chưa lưu bài nào. Bấm ngôi sao ở một bài để đọc lại sau.")
                    else -> LazyColumn(
                        state = list,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 48.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (tab == "saved") {
                            item(key = "saved") {
                                RowsCard(repo.saved.value, 0f, repo, onOpen)
                            }
                        } else {
                            val shown = if (tab == "all") edition.sections else edition.sections.filter { it.id == tab }
                            shown.forEachIndexed { si, s ->
                                val hue = HUES[edition.sections.indexOf(s).coerceAtLeast(0) % HUES.size]
                                val all = tab != "all"
                                val arts = if (all) s.items else s.items.take(3)
                                item(key = "h-${s.id}") {
                                    Row(
                                        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = if (si == 0) 0.dp else 16.dp),
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        BasicText(
                                            s.name.uppercase(),
                                            modifier = Modifier.weight(1f),
                                            style = TextStyle(Color.White, 13.sp, FontWeight.Bold, letterSpacing = 1.5.sp),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        BasicText("${s.items.size} bài", style = TextStyle(Muted, 12.sp))
                                    }
                                }
                                if (s.summary.isNotBlank()) item(key = "s-${s.id}") {
                                    val open = all || s.id in expanded.value
                                    Summary(s.summary, open, showToggle = !all) {
                                        expanded.value = if (s.id in expanded.value) expanded.value - s.id else expanded.value + s.id
                                    }
                                }
                                item(key = "l-${s.id}") { LeadCard(arts.first(), hue, repo, onOpen) }
                                if (arts.size > 1) item(key = "r-${s.id}") { RowsCard(arts.drop(1), hue, repo, onOpen) }
                                if (!all && s.items.size > arts.size) item(key = "a-${s.id}") {
                                    Box(
                                        Modifier
                                            .heightIn(min = 44.dp)
                                            .clickable(role = Role.Button) { tab = s.id }
                                            .padding(horizontal = 4.dp),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        BasicText("Xem cả ${s.items.size} bài ›", style = TextStyle(Color.White, 14.sp, FontWeight.SemiBold))
                                    }
                                }
                            }
                        }
                        item(key = "nav") { Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Message(text: String) {
    BasicText(
        text,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        style = TextStyle(Color.White.copy(alpha = 0.8f), 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center),
    )
}

@Composable
private fun Summary(text: String, open: Boolean, showToggle: Boolean, onToggle: () -> Unit) {
    Glass(CardShape, Modifier.fillMaxWidth().clickable(enabled = showToggle, role = Role.Button, onClick = onToggle)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledIcon(SPARK, 13.dp, Color(0xFFA9CDF2))
                BasicText(
                    "BIÊN TẬP VIÊN AI TÓM TẮT",
                    style = TextStyle(Color(0xFFA9CDF2), 11.sp, FontWeight.Bold, letterSpacing = 0.9.sp),
                )
            }
            BasicText(
                text,
                modifier = Modifier.padding(top = 8.dp),
                style = TextStyle(Color.White.copy(alpha = 0.92f), 14.sp, lineHeight = 21.sp),
                maxLines = if (open) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (showToggle) {
                BasicText(
                    if (open) "Thu gọn" else "Đọc thêm",
                    modifier = Modifier.padding(top = 6.dp),
                    style = TextStyle(Muted, 12.sp, FontWeight.SemiBold),
                )
            }
        }
    }
}

@Composable
private fun LeadCard(a: NewsItem, hue: Float, repo: NewsRepository, onOpen: (String) -> Unit) {
    val widthPx = with(LocalDensity.current) { 360.dp.roundToPx() }
    Glass(CardShape, Modifier.fillMaxWidth()) {
        Column {
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = a.title) { onOpen(a.url) }) {
                if (a.image != null) {
                    NetImage(a.image, widthPx, artBrush(hue, 0), Modifier.fillMaxWidth().height(170.dp))
                }
                BasicText(
                    a.title,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                    style = TextStyle(Color.White, 18.sp, FontWeight.SemiBold, fontFamily = Serif, lineHeight = 23.sp),
                )
                if (a.snippet.isNotBlank()) {
                    BasicText(
                        a.snippet,
                        modifier = Modifier.padding(horizontal = 16.dp),
                        style = TextStyle(Color.White.copy(alpha = 0.8f), 13.sp, lineHeight = 19.sp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(meta(a), modifier = Modifier.weight(1f), style = TextStyle(Muted, 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                StarButton(a, repo)
            }
        }
    }
}

@Composable
private fun RowsCard(items: List<NewsItem>, hue: Float, repo: NewsRepository, onOpen: (String) -> Unit) {
    val thumbPx = with(LocalDensity.current) { 64.dp.roundToPx() }
    Glass(CardShape, Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 6.dp)) {
            items.forEachIndexed { i, a ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.14f)))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier
                            .weight(1f)
                            .clickable(role = Role.Button, onClickLabel = a.title) { onOpen(a.url) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            BasicText(
                                a.title,
                                style = TextStyle(Color.White, 15.sp, FontWeight.SemiBold, fontFamily = Serif, lineHeight = 20.sp),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            BasicText(
                                meta(a),
                                modifier = Modifier.padding(top = 4.dp),
                                style = TextStyle(Muted, 12.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (a.image != null) {
                            NetImage(a.image, thumbPx * 2, artBrush(hue, i + 1), Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)))
                        }
                    }
                    StarButton(a, repo)
                }
            }
        }
    }
}

private fun meta(a: NewsItem) = listOf(a.source, a.time).filter { it.isNotBlank() }.joinToString(" · ")

@Composable
private fun StarButton(a: NewsItem, repo: NewsRepository) {
    val on = repo.saved.value.any { it.url == a.url }
    Box(
        Modifier
            .size(44.dp)
            .clickable(role = Role.Button, onClickLabel = if (on) "Bỏ lưu bài này" else "Lưu bài này") { repo.toggleSaved(a) },
        contentAlignment = Alignment.Center,
    ) {
        if (on) FilledIcon(STAR, 18.dp, Color(0xFFFFD34D)) else StrokeIcon(STAR, 18.dp)
    }
}

@Composable
private fun FilledIcon(path: String, size: androidx.compose.ui.unit.Dp, color: Color) {
    val vector = remember(path, color) {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(color))
            .build()
    }
    Image(vector, contentDescription = null, modifier = Modifier.size(size).width(size))
}
