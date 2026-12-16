package dev.glass.launcher

import android.appwidget.AppWidgetProviderInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SheetEase = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private val Muted = Color(0xFFEBEBF5).copy(alpha = 0.6f)
private val Field = Color(0xFF767680).copy(alpha = 0.28f)
private val AddBlue = Color(0xFF0A84FF)

/** One of the launcher's own widgets, as listed in the gallery. */
private class GlassSource(val kind: WidgetKind, val name: String, val desc: String, val color: Color, val icon: String, val variants: List<Pair<WidgetSize, String>>)

private val GlassSources = listOf(
    GlassSource(
        WidgetKind.CLOCK, "Đồng hồ", "Giờ, ngày và giờ ở các thành phố khác.", Color(0xFF20242E),
        "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18M12 7v5l3 2",
        listOf(WidgetSize.S to "Nhỏ · mặt kim", WidgetSize.M to "Vừa · giờ và ngày", WidgetSize.L to "Lớn · thêm thành phố"),
    ),
    GlassSource(
        WidgetKind.WEATHER, "Thời tiết", "Nhiệt độ bây giờ, theo giờ và 5 ngày tới, nơi bạn đang ở.", Color(0xFF2C6FD6),
        "M7 18a4 4 0 0 1 0-8a5 5 0 0 1 9.6-1.5A4 4 0 1 1 17 18z",
        listOf(WidgetSize.S to "Nhỏ · bây giờ", WidgetSize.M to "Vừa · theo giờ", WidgetSize.L to "Lớn · 5 ngày tới"),
    ),
    GlassSource(
        WidgetKind.PHOTO, "Ảnh", "Những ảnh bạn chọn, mỗi giờ một ảnh.", Color(0xFFE0794A),
        "M4 5h16v14H4zM4 15l5-5 4 4 3-3 4 4",
        listOf(WidgetSize.S to "Nhỏ", WidgetSize.M to "Vừa", WidgetSize.L to "Lớn"),
    ),
)

/** What the detail page shows: one of ours, or an app's widgets. */
private sealed interface Source {
    class Ours(val s: GlassSource) : Source
    class App(val app: WidgetApp) : Source
}

/**
 * The widget gallery, like iOS: a sheet with a search field, featured widgets (tap to add), then
 * every source; a source opens its sizes (or the app's widgets) to swipe through and add.
 */
@Composable
fun WidgetGallery(
    env: WidgetEnv,
    appWidgets: AppWidgets,
    onAdd: (WidgetKind, WidgetSize, AppWidgetProviderInfo?) -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val shown = remember { Animatable(0f) }
    var dragY by remember { mutableStateOf(0f) }
    var detail by remember { mutableStateOf<Source?>(null) }
    var query by remember { mutableStateOf("") }
    val apps by produceState<List<WidgetApp>?>(null) { value = withContext(Dispatchers.IO) { appWidgets.apps() } }

    LaunchedEffect(Unit) { shown.animateTo(1f, tween(420, easing = SheetEase)) }
    fun close(then: () -> Unit = onClose) {
        scope.launch {
            shown.animateTo(0f, tween(260))
            then()
        }
    }
    fun add(kind: WidgetKind, size: WidgetSize, info: AppWidgetProviderInfo?) = close { onAdd(kind, size, info) }

    BackHandler {
        if (detail != null) detail = null else close()
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sheetH = maxHeight
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = shown.value }
                .background(Color.Black.copy(alpha = 0.4f))
                .clickable(interactionSource = null, indication = null) { close() }
        )
        Glass(
            shape = RoundedCornerShape(topStart = 38.dp, topEnd = 38.dp),
            tint = Color(0xFF1A1E2C).copy(alpha = 0.82f),
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 12.dp)
                .graphicsLayer { translationY = (1f - shown.value) * sheetH.toPx() + dragY }
                // Swallow taps so they don't reach the dim layer and close the sheet.
                .clickable(interactionSource = null, indication = null) {},
        ) {
            Column(Modifier.fillMaxSize()) {
                // Grabber: drag the sheet down to close it.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (dragY > 120.dp.toPx()) close() else dragY = 0f
                                },
                                onDragCancel = { dragY = 0f },
                            ) { change, dy ->
                                change.consume()
                                dragY = (dragY + dy).coerceAtLeast(0f)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(36.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.35f)))
                }
                val d = detail
                if (d == null) {
                    GalleryList(env, apps, query, onQuery = { query = it }, onClose = { close() }, onOpen = { detail = it }, onAdd = ::add)
                } else {
                    Detail(d, env, appWidgets, onBack = { detail = null }, onClose = { close() }, onAdd = ::add)
                }
            }
        }
    }
}

@Composable
private fun GalleryList(
    env: WidgetEnv,
    apps: List<WidgetApp>?,
    query: String,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    onOpen: (Source) -> Unit,
    onAdd: (WidgetKind, WidgetSize, AppWidgetProviderInfo?) -> Unit,
) {
    val q = fold(query.trim())
    val ours = GlassSources.filter { q.isEmpty() || fold(it.name).contains(q) || fold(it.desc).contains(q) }
    val theirs = apps.orEmpty().filter { q.isEmpty() || fold(it.label).contains(q) }

    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp)).background(Field).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StrokeIcon(Glyph.SEARCH, 18.dp, Muted, 2.2f)
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) BasicText("Tìm kiếm widget", style = TextStyle(Muted, 16.sp))
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = TextStyle(Color.White, 16.sp),
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Tìm kiếm widget" },
                )
            }
        }
        RoundIcon("M6 6l12 12M18 6 6 18", "Đóng", onClose)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = maxWidth - 40.dp
        val small = (w - 16.dp) / 2
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 32.dp),
        ) {
            if (q.isEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Featured(GlassSources[0], WidgetSize.S, small, small, env, onAdd)
                    Featured(GlassSources[1], WidgetSize.S, small, small, env, onAdd)
                }
                Spacer(Modifier.height(18.dp))
                Featured(GlassSources[2], WidgetSize.M, w, small, env, onAdd)
                BasicText(
                    "Chạm một widget để thêm vào trang đang xem.",
                    modifier = Modifier.padding(top = 16.dp),
                    style = TextStyle(Muted, 13.sp),
                )
            }
            if (ours.isNotEmpty()) {
                SectionTitle("Widget của Glass")
                Group {
                    ours.forEach { s -> SourceRow(s.name, "3 cỡ", null, s.color, s.icon) { onOpen(Source.Ours(s)) } }
                }
            }
            if (theirs.isNotEmpty() || (q.isEmpty() && apps == null)) {
                SectionTitle("Ứng dụng trên máy")
                BasicText(
                    "Widget Android do chính app vẽ; launcher chỉ bo góc và đặt vào lưới.",
                    modifier = Modifier.padding(bottom = 8.dp),
                    style = TextStyle(Muted, 13.sp, lineHeight = 18.sp),
                )
                if (apps == null) {
                    BasicText("Đang tìm widget…", modifier = Modifier.padding(vertical = 12.dp), style = TextStyle(Muted, 15.sp))
                } else {
                    Group {
                        theirs.forEach { a ->
                            SourceRow(a.label, "${a.providers.size} widget", a.icon, Color(0xFF3A3F4B), null) { onOpen(Source.App(a)) }
                        }
                    }
                }
            }
            if (q.isNotEmpty() && ours.isEmpty() && theirs.isEmpty()) {
                BasicText(
                    "Không có widget nào cho “${query.trim()}”.",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 60.dp),
                    style = TextStyle(Color.White.copy(alpha = 0.7f), 15.sp, textAlign = TextAlign.Center),
                )
            }
        }
    }
}

@Composable
private fun Featured(
    s: GlassSource,
    size: WidgetSize,
    width: Dp,
    height: Dp,
    env: WidgetEnv,
    onAdd: (WidgetKind, WidgetSize, AppWidgetProviderInfo?) -> Unit,
) {
    Column(
        Modifier
            .width(width)
            .clickable(role = Role.Button, onClickLabel = "Thêm widget ${s.name}") { onAdd(s.kind, size, null) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WidgetFace(HomeWidget(0, s.kind, size, 0), env, Modifier.size(width, height), sample = true)
        BasicText(s.name, style = TextStyle(Color.White, 14.sp, FontWeight.SemiBold))
    }
}

@Composable
private fun SectionTitle(text: String) {
    BasicText(text, modifier = Modifier.padding(top = 26.dp, bottom = 8.dp), style = TextStyle(Color.White, 20.sp, FontWeight.Bold))
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.08f))) { content() }
}

@Composable
private fun SourceRow(name: String, sub: String, icon: ImageBitmap?, color: Color, glyph: String?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClickLabel = name, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) {
            Image(icon, contentDescription = null, modifier = Modifier.size(36.dp))
        } else {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(color), contentAlignment = Alignment.Center) {
                if (glyph != null) StrokeIcon(glyph, 20.dp)
            }
        }
        Column(Modifier.weight(1f)) {
            BasicText(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(Color.White, 16.sp, FontWeight.Medium))
            BasicText(sub, style = TextStyle(Muted, 13.sp))
        }
        StrokeIcon(Glyph.CHEVRON, 14.dp, Color(0xFFEBEBF5).copy(alpha = 0.45f), 2.6f)
    }
    Box(Modifier.fillMaxWidth().padding(start = 62.dp).height(1.dp).background(Color.White.copy(alpha = 0.08f)))
}

@Composable
private fun RoundIcon(path: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Field)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        StrokeIcon(path, 16.dp, Color.White, 2.6f)
    }
}

/** One page of the detail pager. */
private class Variant(val size: WidgetSize, val title: String, val info: AppWidgetProviderInfo?)

@Composable
private fun Detail(
    source: Source,
    env: WidgetEnv,
    appWidgets: AppWidgets,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onAdd: (WidgetKind, WidgetSize, AppWidgetProviderInfo?) -> Unit,
) {
    val variants = remember(source) {
        when (source) {
            is Source.Ours -> source.s.variants.map { (size, title) -> Variant(size, title, null) }
            is Source.App -> source.app.providers.map { info ->
                val size = appWidgets.sizeFor(info)
                Variant(size, appWidgets.label(info).ifBlank { size.label }, info)
            }
        }
    }
    val pager = rememberPagerState { variants.size }
    val scope = rememberCoroutineScope()

    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        RoundIcon(Glyph.BACK, "Quay lại danh sách widget", onBack)
        Spacer(Modifier.weight(1f))
        RoundIcon("M6 6l12 12M18 6 6 18", "Đóng", onClose)
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when (source) {
            is Source.Ours -> Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(source.s.color), contentAlignment = Alignment.Center) {
                StrokeIcon(source.s.icon, 26.dp)
            }
            is Source.App -> source.app.icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(48.dp)) }
        }
        val name = when (source) {
            is Source.Ours -> source.s.name
            is Source.App -> source.app.label
        }
        BasicText(name, style = TextStyle(Color.White, 22.sp, FontWeight.Bold, textAlign = TextAlign.Center))
        BasicText(
            when (source) {
                is Source.Ours -> source.s.desc
                is Source.App -> "Widget của app ${source.app.label}. Vuốt ngang để xem từng widget."
            },
            style = TextStyle(Color(0xFFEBEBF5).copy(alpha = 0.7f), 14.sp, textAlign = TextAlign.Center, lineHeight = 19.sp),
        )
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 20.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val w = maxWidth - 40.dp
            val small = (w - 16.dp) / 2
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                val v = variants[page]
                val (pw, ph) = when (v.size) {
                    WidgetSize.S -> small to small
                    WidgetSize.M -> w to small
                    WidgetSize.L -> w to (small * 2 + 16.dp)
                }
                // Shrink to fit short screens, keeping the shape.
                val k = minOf(1f, (maxHeight - 24.dp) / ph)
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val m = Modifier.size(pw * k, ph * k)
                    when (source) {
                        is Source.Ours -> WidgetFace(HomeWidget(0, source.s.kind, v.size, 0), env, m, sample = true)
                        is Source.App -> AppPreview(appWidgets, v.info!!, m)
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val current = variants.getOrNull(pager.currentPage)
            BasicText(current?.title ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp), style = TextStyle(Color.White, 16.sp, FontWeight.SemiBold))
            if (variants.size > 1) {
                Row(Modifier.padding(top = 2.dp)) {
                    variants.indices.forEach { i ->
                        Box(
                            Modifier
                                .size(24.dp, 28.dp)
                                .clickable(role = Role.Button, onClickLabel = variants[i].title) { scope.launch { pager.animateScrollToPage(i) } },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(if (i == pager.currentPage) Color.White else Color.White.copy(alpha = 0.3f)))
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier
                    .padding(horizontal = 40.dp)
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(CircleShape)
                    .background(AddBlue)
                    .clickable(role = Role.Button) {
                        val v = variants.getOrNull(pager.currentPage) ?: return@clickable
                        when (source) {
                            is Source.Ours -> onAdd(source.s.kind, v.size, null)
                            is Source.App -> onAdd(WidgetKind.APP, v.size, v.info)
                        }
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StrokeIcon("M12 5v14M5 12h14", 18.dp, Color.White, 2.6f)
                Spacer(Modifier.width(8.dp))
                BasicText("Thêm widget", style = TextStyle(Color.White, 17.sp, FontWeight.SemiBold))
            }
        }
    }
}

/** An app widget's own preview picture, or its icon and name when it has none. */
@Composable
private fun AppPreview(appWidgets: AppWidgets, info: AppWidgetProviderInfo, modifier: Modifier) {
    val picture by produceState<ImageBitmap?>(null, info) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                appWidgets.preview(info)?.let { d ->
                    val iw = d.intrinsicWidth.takeIf { it > 0 } ?: 512
                    val ih = d.intrinsicHeight.takeIf { it > 0 } ?: 512
                    val k = minOf(1f, 900f / maxOf(iw, ih))
                    d.toBitmap((iw * k).toInt().coerceAtLeast(1), (ih * k).toInt().coerceAtLeast(1)).asImageBitmap()
                }
            }.getOrNull()
        }
    }
    Box(modifier.clip(WidgetShape).background(Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
        val p = picture
        if (p != null) {
            Image(p, contentDescription = appWidgets.label(info), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(8.dp))
        } else {
            BasicText(appWidgets.label(info), modifier = Modifier.padding(16.dp), style = TextStyle(Color.White, 15.sp, FontWeight.Medium, textAlign = TextAlign.Center))
        }
    }
}
