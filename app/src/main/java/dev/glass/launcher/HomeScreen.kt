package dev.glass.launcher

import android.graphics.Rect as AndroidRect
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.Job
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// Unlock timing: the design canvas ("Phân nhịp mở khóa") said 900 ms, which felt slow on the phone.
private const val ENTRANCE_MS = 560f
private const val WALL_MS = 380f
private const val ICON_MS = 400f
private const val ICON_START_MS = 0f
private const val ICON_STAGGER_MS = 28f
/** The loading screen gives up waiting after this and shows the home screen as it is. */
private const val BOOT_TIMEOUT_MS = 8000L
private val WallEase = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private val IconEase = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1.08f)

private const val PREVIEW_SCALE = 0.42f
private const val DOCK_MAX = 4

/** Everything the home screen asks the activity to do. */
class HomeActions(
    val launch: (AppEntry, AndroidRect) -> Unit,
    val uninstall: (AppEntry) -> Unit,
    val webSearch: (String) -> Unit,
    val expandNotifications: () -> Unit,
    val pickWallpaper: () -> Unit,
    val resetWallpaper: () -> Unit,
    val openUrl: (String) -> Unit,
    /** Opens the phone's clock app (alarms), from the clock widget. */
    val openClock: () -> Unit,
    /** Binds an app widget (Android may ask first), runs its setup screen, then puts it on [page]. */
    val addAppWidget: (android.appwidget.AppWidgetProviderInfo, WidgetSize, Int) -> Unit,
    /** Lets the user pick photos, then puts a photo widget on [page]. */
    val addPhotoWidget: (WidgetSize, Int) -> Unit,
    /** Picks new photos for a photo widget. */
    val repickPhotos: (HomeWidget) -> Unit,
    /** Asks for the approximate location, for the weather widget. */
    val requestLocation: () -> Unit,
)

/** One clock (0..1 over ENTRANCE_MS) that every element reads its own progress from. */
private class EntranceClock(private val anim: Animatable<Float, AnimationVector1D>) {
    val wall: Float
        get() = WallEase.transform((anim.value * ENTRANCE_MS / WALL_MS).coerceIn(0f, 1f))

    fun local(delayMs: Float): Float =
        IconEase.transform(((anim.value * ENTRANCE_MS - delayMs) / ICON_MS).coerceIn(0f, 1f))
}

/** Icons start 128% big, pushed outward and transparent, then settle, centre first. */
private fun Modifier.entrance(clock: EntranceClock, col: Float, row: Float, cx: Float, cy: Float) =
    graphicsLayer {
        val l = clock.local(ICON_START_MS + hypot(col - cx, row - cy) * ICON_STAGGER_MS)
        val s = 1.28f - 0.28f * l
        scaleX = s
        scaleY = s
        val step = 46.dp.toPx()
        translationX = (col - cx) * step * (1f - l)
        translationY = (row - cy) * step * (1f - l)
        alpha = (l * 2.5f).coerceIn(0f, 1f)
    }

/** iOS-style wiggle while editing. Each item gets its own phase so they don't move in step. */
private fun Modifier.jiggle(editing: Boolean, time: MutableFloatState, phase: Float) =
    graphicsLayer {
        rotationZ = if (editing) sin(time.floatValue / 0.3f * 2f * PI.toFloat() + phase) * 2.2f else 0f
    }

private enum class Slot { GRID, DOCK }

private data class DropTarget(val slot: Slot, val index: Int)

private data class Drag(val app: AppEntry, val pointer: Offset, val target: DropTarget)

/** Where a dragged widget would land: its top left cell, and the same-size widget it swaps with. */
private data class WidgetSpot(val page: Int, val col: Int, val row: Int, val swap: Long?)

/**
 * A widget under the finger. [grab] is the finger's offset in the widget, [face] its size in px;
 * [target] null: no place for it there (over the dock, or on a widget of another size).
 */
private data class WidgetDrag(val id: Long, val pointer: Offset, val grab: Offset, val face: Size, val target: WidgetSpot?)

/** Geometry the drag maths needs, refreshed on every layout. Plain fields: no recomposition. */
private class Geometry {
    var cols = 4
    var rows = 4
    var cellW = 1f
    var cellH = 1f
    /** Per pager page: index of its first grid slot, and how many rows of apps it has. */
    var pageStarts: List<Int> = listOf(0)
    var pageRows: List<Int> = listOf(4)
    var gridOrigins = HashMap<Int, Offset>()
    /** The saved-layout page each pager page shows. */
    var origPages: List<Int> = listOf(0)
    /** Widget faces on screen, by widget id. */
    val widgets = HashMap<Long, Rect>()
    var dock: Rect? = null
    var width = 1f
    val icons = HashMap<String, Rect>()
}

@Composable
fun HomeScreen(
    apps: List<AppEntry>,
    defaultDock: List<String>,
    layout: LayoutStore,
    settings: LauncherSettings,
    onSettings: (LauncherSettings) -> Unit,
    wallpaper: ImageBitmap?,
    tilt: State<Offset>,
    entrance: Entrance,
    homeIntent: HomeIntent,
    actions: HomeActions,
    widgets: WidgetStore,
    appWidgets: AppWidgets,
    weather: WeatherRepository,
    /** Just installed or updated: cover the screen with [LoadingOverlay] until everything is ready. */
    loading: Boolean,
    appsLoaded: Boolean,
    /** Everything was ready once: the loading screen isn't needed again for this install. */
    onLoaded: () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()

    // ---- State ----
    var editing by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var askApp by remember { mutableStateOf<AppEntry?>(null) }
    var galleryOpen by remember { mutableStateOf(false) }
    var askHideAll by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<ToastMessage?>(null) }
    var drag by remember { mutableStateOf<Drag?>(null) }
    var wdrag by remember { mutableStateOf<WidgetDrag?>(null) }
    /** The app grid of a page as last laid out; the widgets and the drag maths need it. */
    var gridCols by remember { mutableIntStateOf(settings.columns) }
    var gridRows by remember { mutableIntStateOf(4) }
    var searchOpen by remember { mutableStateOf(false) }
    /** An app is being carried from the search screen or the app library to the home screen. */
    var dragFromOverlay by remember { mutableStateOf(false) }
    val search = remember { Animatable(0f) }
    /** The "Tìm kiếm" button above the dock, which the search bar grows out of; null while hidden. */
    val searchPill = remember { mutableStateOf<Rect?>(null) }
    val geometry = remember { Geometry() }
    val jiggleTime = remember { mutableFloatStateOf(0f) }

    var booting by remember { mutableStateOf(loading) }
    // While booting the home screen waits in the entrance start pose, then plays it when ready.
    val anim = remember { Animatable(if (loading) 0f else 1f) }
    val clock = remember(anim) { EntranceClock(anim) }
    LaunchedEffect(entrance, settings.entrance) {
        if (!settings.entrance) {
            anim.snapTo(1f)
            return@LaunchedEffect
        }
        when (entrance) {
            Entrance.Armed -> anim.snapTo(0f) // screen off: wait in the start pose
            is Entrance.Playing -> anim.animateTo(1f, tween(ENTRANCE_MS.toInt(), easing = LinearEasing))
            Entrance.Idle -> Unit
        }
    }

    LaunchedEffect(editing) {
        if (!editing) {
            jiggleTime.floatValue = 0f
            return@LaunchedEffect
        }
        val start = withFrameNanos { it }
        while (isActive) withFrameNanos { jiggleTime.floatValue = (it - start) / 1e9f }
    }

    LaunchedEffect(toast) {
        val t = toast ?: return@LaunchedEffect
        delay(4000)
        if (toast?.id == t.id) toast = null
    }

    fun closeSearch() {
        searchOpen = false
        scope.launch { search.animateTo(0f, tween(260)) }
    }

    // ---- Arrangement (saved layout + live drag) ----
    val raw = remember(apps, defaultDock, layout.order.value, layout.dock.value, layout.hidden.value, settings.dock) {
        arrange(apps, defaultDock, layout.order.value, layout.dock.value, layout.hidden.value, settings.dock)
    }
    val savedWidgets = remember(widgets.widgets.value) { placeLegacy(widgets.widgets.value) }
    // Grid index = page × cells + row × cols + col. Apps never sit under a widget: those are pushed
    // along (and that is saved as soon as nothing is being arranged, below).
    val arrangement = remember(raw, savedWidgets, gridCols, gridRows) {
        raw.copy(grid = settle(raw.grid, savedWidgets, gridCols, gridRows))
    }

    /**
     * The widgets with [d]'s widget at its drop target. Like the apps, only a preview: built from the
     * saved widgets every time, so taking it back where it was undoes every push on the way.
     */
    fun movedWidgets(d: WidgetDrag?): List<HomeWidget> {
        val t = d?.target ?: return savedWidgets
        val me = savedWidgets.firstOrNull { it.id == d.id } ?: return savedWidgets
        return savedWidgets.map {
            when (it.id) {
                me.id -> it.copy(page = t.page, col = t.col, row = t.row)
                t.swap -> it.copy(page = me.page, col = me.col, row = me.row)
                else -> it
            }
        }
    }
    val shownWidgets = movedWidgets(wdrag)
    val (placedGrid, shownDock) = place(arrangement, drag)
    val shownGrid = if (wdrag == null && drag == null) placedGrid else settle(placedGrid, shownWidgets, gridCols, gridRows)
    val dragging = drag != null || wdrag != null
    val widgetEnv = WidgetEnv(weather.data.value, weather.allowed.value, appWidgets)
    // Save apps installed since the last save at the end of the order, so that removing an app later
    // leaves an empty slot instead of moving the rest.
    LaunchedEffect(raw.slots) {
        if (apps.isNotEmpty() && raw.slots != layout.order.value) {
            layout.setOrder(raw.slots)
        }
    }

    /** Saves [grid] (null: an empty cell) as the order. Hidden apps keep their keys, at the end. */
    fun saveGrid(grid: List<AppEntry?>, dock: List<String>? = null) {
        val hidden = layout.hidden.value
        val keys = grid.map { it?.key ?: HOLE }.let { k -> k + layout.order.value.filter { it in hidden && it !in k } }
        if (dock == null) layout.setOrder(keys) else layout.setArrangement(keys, dock)
    }
    val byKey = remember(apps) { apps.associateBy { it.key } }
    val hiddenApps = remember(apps, layout.hidden.value) { apps.filter { it.key in layout.hidden.value } }

    fun targetFor(p: Offset, app: AppEntry, page: Int): DropTarget {
        val g = geometry
        val dockRect = g.dock
        val dockOthers = arrangement.dock.count { it.key != app.key }
        if (settings.dock && dockRect != null && p.y >= dockRect.top - with(density) { 10.dp.toPx() } && dockOthers < DOCK_MAX) {
            val slotW = dockRect.width / (dockOthers + 1)
            return DropTarget(Slot.DOCK, floor((p.x - dockRect.left) / slotW).toInt().coerceIn(0, dockOthers))
        }
        val start = g.pageStarts.getOrElse(page) { (g.pageStarts.lastOrNull() ?: 0) + g.cols * g.rows }
        val rowsHere = g.pageRows.getOrElse(page) { g.rows }
        // A page full of widgets: the app goes to the first slot after it.
        if (rowsHere <= 0) return DropTarget(Slot.GRID, start)
        val origin = g.gridOrigins[page] ?: return drag?.target ?: DropTarget(Slot.GRID, start)
        val col = floor((p.x - origin.x) / g.cellW).toInt().coerceIn(0, g.cols - 1)
        val row = floor((p.y - origin.y) / g.cellH).toInt().coerceIn(0, rowsHere - 1)
        // Any cell, also empty ones after the last app: the grid is padded with empty slots to reach it.
        return DropTarget(Slot.GRID, start + row * g.cols + col)
    }

    /**
     * Ends a drag. The apps that made way were only a preview (see [place]): nothing is saved
     * until a real drop, so a cancelled drag, or one let go where it started, changes nothing.
     */
    fun commitDrag(cancelled: Boolean = false) {
        val dd = drag ?: return
        drag = null
        if (cancelled) return
        val home = arrangement.grid.indexOfFirst { it?.key == dd.app.key }
        val inDock = arrangement.dock.indexOfFirst { it.key == dd.app.key }
        val unmoved = (dd.target.slot == Slot.GRID && home >= 0 && dd.target.index == home) ||
            (dd.target.slot == Slot.DOCK && inDock >= 0 && dd.target.index.coerceIn(0, arrangement.dock.size - 1) == inDock)
        if (unmoved) return
        // Computed here from the final drop target, not from the last composition.
        val (placed, dock) = place(arrangement, dd)
        // Dropped on a widget: it goes to the first free cell after it.
        val grid = settle(placed, savedWidgets, gridCols, gridRows)
        // Dragged in from search: a hidden app comes back to the home screen where it was dropped.
        if (dd.app.key in layout.hidden.value) layout.unhide(dd.app.key)
        val dockKeys = if (settings.dock) dock.map { it.key } else (layout.dock.value ?: defaultDock)
        saveGrid(grid, dockKeys)
        if (dd.target.slot == Slot.DOCK && dd.app.key in dockKeys) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun widgetAt(p: Offset): HomeWidget? {
        val id = geometry.widgets.entries.firstOrNull { it.value.contains(p) }?.key ?: return null
        return savedWidgets.firstOrNull { it.id == id }
    }

    fun widgetTarget(p: Offset, d: WidgetDrag, page: Int): WidgetSpot? {
        val g = geometry
        val dockRect = g.dock
        if (dockRect != null && p.y >= dockRect.top) return null
        val me = savedWidgets.firstOrNull { it.id == d.id } ?: return null
        val origin = g.gridOrigins[page] ?: return d.target
        val orig = g.origPages.getOrElse(page) { (g.origPages.lastOrNull() ?: 0) + 1 }
        val sx = me.size.spanX(g.cols)
        val sy = me.size.spanY(g.rows)
        // The block whose middle is nearest the middle of the widget under the finger.
        val mid = p - d.grab + Offset(d.face.width / 2, d.face.height / 2)
        val col = (((mid.x - origin.x) / g.cellW) - sx / 2f).roundToInt().coerceIn(0, g.cols - sx)
        val row = (((mid.y - origin.y) / g.cellH) - sy / 2f).roundToInt().coerceIn(0, g.rows - sy)
        val trial = me.copy(page = orig, col = col, row = row)
        val hits = savedWidgets.filter { it.id != me.id && it.overlaps(trial, g.cols, g.rows) }
        return when {
            hits.isEmpty() -> WidgetSpot(orig, col, row, null)
            hits.size == 1 && hits[0].size == me.size -> WidgetSpot(orig, hits[0].col, hits[0].row, hits[0].id)
            else -> null
        }
    }

    fun widgetStart(w: HomeWidget, p: Offset) {
        val r = geometry.widgets[w.id] ?: return
        val d = WidgetDrag(w.id, p, p - r.topLeft, r.size, WidgetSpot(w.page, w.col, w.row, null))
        wdrag = d
    }

    fun widgetMove(p: Offset, page: Int) {
        val d = wdrag ?: return
        wdrag = d.copy(pointer = p, target = widgetTarget(p, d, page))
    }

    /** Ends a widget drag. Saved only when dropped somewhere new; otherwise nothing has moved. */
    fun widgetEnd(drop: Boolean) {
        val d = wdrag ?: return
        wdrag = null
        val t = d.target ?: return
        if (!drop) return
        val me = savedWidgets.firstOrNull { it.id == d.id } ?: return
        if (t.page == me.page && t.col == me.col && t.row == me.row) return
        val moved = movedWidgets(d)
        widgets.setAll(moved)
        saveGrid(settle(arrangement.grid, moved, gridCols, gridRows))
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    // The gesture handler below is created once; it reaches the current values through this.
    val current = rememberUpdatedState(
        GestureFns(
            byKey, ::targetFor, { commitDrag() }, { commitDrag(cancelled = true) },
            ::widgetAt, ::widgetStart, ::widgetMove, ::widgetEnd,
        )
    )

    // ---- Back and Home ----
    BackHandler(enabled = searchOpen || settingsOpen || editing || askApp != null || askHideAll) {
        when {
            askApp != null -> askApp = null
            askHideAll -> askHideAll = false
            settingsOpen -> settingsOpen = false
            searchOpen -> closeSearch()
            editing -> editing = false
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0B1226))) {
        val screen = IntSize(constraints.maxWidth, constraints.maxHeight)
        val screenH = maxHeight
        val layer = remember(wallpaper, screen) {
            wallpaper?.let { WallpaperLayer(it, screen, tilt) { 1.15f - 0.15f * clock.wall } }
        }
        val glassBlurred by rememberBlurredWallpaper(wallpaper, screen, with(density) { settings.blur.dp.toPx() })
        val wallBlurPx = with(density) { settings.wallBlur.dp.toPx() }
        val wallBlurred by rememberBlurredWallpaper(wallpaper, screen, wallBlurPx)
        val glassStyle = GlassStyle(settings.blur.dp, settings.glassOpacity / 100f, settings.dim / 100f, glassBlurred)

        // ---- Loading screen (first start after install or update) ----
        val bootFade = remember { Animatable(if (loading) 1f else 0f) }
        var bootTimedOut by remember { mutableStateOf(false) }
        val glassBlurPx = with(density) { settings.blur.dp.toPx() }
        val ready = bootTimedOut || (appsLoaded && wallpaper != null &&
            (glassBlurred != null || glassBlurPx < 0.5f) && (wallBlurred != null || wallBlurPx < 0.5f))
        if (booting) LaunchedEffect(Unit) {
            // Never stay stuck behind the loading screen.
            delay(BOOT_TIMEOUT_MS)
            bootTimedOut = true
        }
        LaunchedEffect(ready) {
            if (!booting || !ready) return@LaunchedEffect
            onLoaded()
            launch {
                bootFade.animateTo(0f, tween(220))
                booting = false
            }
            if (settings.entrance) anim.animateTo(1f, tween(ENTRANCE_MS.toInt(), easing = LinearEasing))
            else anim.snapTo(1f)
        }
        val preview by animateFloatAsState(if (settingsOpen) PREVIEW_SCALE else 1f, tween(360), label = "preview")

        val pagerPageCount = remember { mutableStateOf(1) }
        /** The saved-layout page in view (the last home page while on the app library); not state. */
        val currentHomePage = remember { IntArray(1) }
        val pager = rememberPagerState { pagerPageCount.value }
        /** The app library's page, one past the last home page; -1 while editing or dragging. */
        val libraryPage = remember { mutableIntStateOf(-1) }
        /** 0..1: how far the app library has slid in, straight from the pager's position. */
        val libraryProgress = {
            val lp = libraryPage.intValue
            if (lp < 1) 0f else (pager.currentPage + pager.currentPageOffsetFraction - (lp - 1)).coerceIn(0f, 1f)
        }
        val libraryShown by remember { derivedStateOf { libraryProgress() > 0f } }

        // ---- The news, left of the first page (like the iOS Today view) ----
        // Not a pager page: page 0 stays the first home page. Pulling right past page 0 reaches it
        // through the pager's leftover scroll; once open, the news screen takes the swipes itself.
        val appContext = LocalContext.current.applicationContext
        val news = remember { NewsRepository(appContext) }
        val newsP = remember { mutableFloatStateOf(0f) }
        val newsW = screen.width.toFloat().coerceAtLeast(1f)
        val newsJob = remember { arrayOfNulls<Job>(1) }
        val newsAllowed = rememberUpdatedState(!editing && !dragging && !searchOpen && !settingsOpen && !galleryOpen)
        fun newsDrag(dx: Float) {
            newsJob[0]?.cancel()
            newsP.floatValue = (newsP.floatValue + dx / newsW).coerceIn(0f, 1f)
        }
        fun newsSettle(velocity: Float) {
            val p = newsP.floatValue
            val open = velocity > 600f || (velocity > -600f && p > 0.4f)
            newsJob[0]?.cancel()
            newsJob[0] = scope.launch {
                animate(p, if (open) 1f else 0f, velocity / newsW, spring(dampingRatio = 0.9f, stiffness = 380f)) { v, _ ->
                    newsP.floatValue = v.coerceIn(0f, 1f)
                }
            }
        }
        val newsShown by remember { derivedStateOf { newsP.floatValue > 0f } }
        LaunchedEffect(newsShown) { if (newsShown) news.refresh() }
        // Fetch the day's edition after 07:30 (Vietnam) while the launcher runs, so it is ready when
        // swiped to. refresh() does nothing until a new edition is due, so these checks cost nothing.
        LaunchedEffect(Unit) {
            while (isActive) {
                news.refresh()
                delay(news.untilNextCheck())
            }
        }
        // Keep the weather fresh (every 30 minutes) while a weather widget is on the home screen.
        val hasWeather = widgets.widgets.value.any { it.kind == WidgetKind.WEATHER }
        LaunchedEffect(hasWeather, weather.allowed.value) {
            while (hasWeather && isActive) {
                weather.refresh()
                delay(weather.untilStale())
            }
        }
        val newsScroll = remember {
            object : NestedScrollConnection {
                // Open a little and dragging back: close it before the pager moves.
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (newsP.floatValue <= 0f || available.x >= 0f) return Offset.Zero
                    val before = newsP.floatValue
                    newsDrag(available.x)
                    return Offset((newsP.floatValue - before) * newsW, 0f)
                }

                // On the first page, a pull right the pager cannot use opens the news.
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (source != NestedScrollSource.UserInput || available.x <= 0f) return Offset.Zero
                    if (!newsAllowed.value || pager.currentPage != 0) return Offset.Zero
                    newsDrag(available.x)
                    return Offset(available.x, 0f)
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (newsP.floatValue <= 0f) return Velocity.Zero
                    newsSettle(available.x)
                    return available
                }
            }
        }

        LaunchedEffect(homeIntent) {
            if (homeIntent.id == 0) return@LaunchedEffect
            askApp = null
            galleryOpen = false
            settingsOpen = false
            if (searchOpen) closeSearch()
            editing = false
            if (newsP.floatValue > 0f) newsSettle(-1000f)
            // Back from an app: stay on the page that holds its icon, like One UI. Home again: page 1.
            if (homeIntent.alreadyHome) pager.animateScrollToPage(0)
        }

        val gestureState = rememberUpdatedState(
            GestureInputs(editing, settingsOpen || searchOpen || askApp != null || galleryOpen, pager.currentPage)
        )

        CompositionLocalProvider(LocalWallpaper provides layer, LocalGlassStyle provides glassStyle) {
            // Behind the scaled preview while settings are open.
            if (preview < 0.999f && layer != null) {
                CompositionLocalProvider(LocalGlassStyle provides glassStyle.copy(dim = 0.35f)) {
                    WallpaperView(layer) { with(density) { 24.dp.toPx() } }
                }
            }

            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = preview
                        scaleY = preview
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        translationY = 40.dp.toPx() * (1f - preview) / (1f - PREVIEW_SCALE)
                        if (preview < 0.999f) {
                            clip = true
                            shape = RoundedCornerShape(56.dp)
                        }
                    }
                    // Swipe down anywhere: search (follows the finger) or the notification shade.
                    .pointerInput(settings.swipeDown) {
                        var total = 0f
                        var fired = false
                        val full = 140.dp.toPx()
                        detectVerticalDragGestures(
                            onDragStart = { total = 0f; fired = false },
                            onDragEnd = {
                                if (settings.swipeDown == SwipeDown.SEARCH && !gestureState.value.blocked) {
                                    scope.launch {
                                        if (search.value > 0.5f) {
                                            searchOpen = true
                                            search.animateTo(1f, tween(260))
                                        } else {
                                            search.animateTo(0f, tween(200))
                                        }
                                    }
                                }
                            },
                            onDragCancel = { scope.launch { if (!searchOpen) search.animateTo(0f) } },
                            onVerticalDrag = { change, dy ->
                                val g = gestureState.value
                                if (g.editing || g.blocked) return@detectVerticalDragGestures
                                total += dy
                                when (settings.swipeDown) {
                                    SwipeDown.SEARCH -> {
                                        change.consume()
                                        scope.launch { search.snapTo((total / full).coerceIn(0f, 1f)) }
                                    }
                                    SwipeDown.NOTIFICATIONS -> if (!fired && total > 60.dp.toPx()) {
                                        fired = true
                                        actions.expandNotifications()
                                    }
                                }
                            },
                        )
                    }
                    // Long press: edit mode (and pick up the icon under the finger). Drag in edit mode.
                    .pointerInput(Unit) {
                        val slop = viewConfiguration.touchSlop
                        val longPress = viewConfiguration.longPressTimeoutMillis
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            val g = gestureState.value
                            if (g.blocked) return@awaitEachGesture
                            val hitKey = geometry.icons.entries.firstOrNull { it.value.contains(down.position) }?.key
                            val hit = hitKey?.let { current.value.byKey[it] }
                            val hitWidget = if (hit == null) current.value.widgetAt(down.position) else null

                            if (!g.editing) {
                                // Wait for a long press; give up on movement or release.
                                val gaveUp = withTimeoutOrNull(longPress) {
                                    var stop = false
                                    while (!stop) {
                                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                                        val c = ev.changes.firstOrNull { it.id == down.id }
                                        if (c == null || !c.pressed || c.isConsumed || (c.position - down.position).getDistance() > slop) stop = true
                                    }
                                    true
                                }
                                if (gaveUp != null) return@awaitEachGesture
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                editing = true
                            }

                            if (hitWidget != null) {
                                // A widget: carried like an app, after a long press or straight away while editing.
                                var started = false
                                var released = false
                                try {
                                    while (true) {
                                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                                        val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!g.editing) c.consume()
                                        if (!c.pressed) { released = true; break }
                                        if (!started && (c.position - down.position).getDistance() > slop) {
                                            started = true
                                            current.value.widgetStart(hitWidget, down.position)
                                        }
                                        if (started) {
                                            c.consume()
                                            current.value.widgetMove(c.position, gestureState.value.page)
                                        }
                                    }
                                } finally {
                                    if (started && !released) current.value.widgetEnd(false)
                                }
                                if (started && released) current.value.widgetEnd(true)
                                return@awaitEachGesture
                            }

                            if (hit == null) {
                                // Long press on empty space: just edit mode. Swallow the rest.
                                if (!g.editing) {
                                    while (true) {
                                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                                        ev.changes.forEach { it.consume() }
                                        if (ev.changes.none { it.pressed }) break
                                    }
                                }
                                return@awaitEachGesture
                            }

                            var started = false
                            var released = false
                            try {
                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Initial)
                                // The finger's pointer gone without a release: an interrupted gesture.
                                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!g.editing) c.consume() // after a long press, the release must not open the app
                                if (!c.pressed) { released = true; break }
                                if (!started && (c.position - down.position).getDistance() > slop) {
                                    started = true
                                    val page = gestureState.value.page
                                    drag = Drag(hit, c.position, current.value.target(c.position, hit, page))
                                }
                                if (started) {
                                    c.consume()
                                    val page = gestureState.value.page
                                    drag = drag?.copy(pointer = c.position, target = current.value.target(c.position, hit, page))
                                }
                            }
                            } finally {
                                // Cancelled (a second finger took over, the screen went away): put everything back.
                                if (started && !released) current.value.cancel()
                            }
                            if (started && released) current.value.commit()
                        }
                    }
            ) {
                if (layer != null) {
                    // Behind search only the wallpaper stays, blurred.
                    WallpaperView(layer, steady = wallBlurred, steadyPx = wallBlurPx, blurPx = {
                        with(density) {
                            // The user's own wallpaper blur, unless the entrance or search blurs it more.
                            maxOf(wallBlurPx, 22.dp.toPx() * (1f - clock.wall), 26.dp.toPx() * search.value)
                        }
                    })
                }

                Column(
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.systemBars)
                        // Pulling search: icons, widget and dock sink back and fade out completely.
                        .graphicsLayer {
                            val p = search.value
                            val s = 1f - 0.05f * p
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(0.5f, 0.3f)
                            alpha = (1f - 1.4f * p).coerceIn(0f, 1f)
                        }
                ) {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        // The search button / page dots row sits below the pager in this same box.
                        val pageH = maxHeight - INDICATOR_H - GRID_TOP - GRID_BOTTOM
                        val pageW = maxWidth - 28.dp
                        val prefH = settings.iconSize.dp + (if (settings.showLabels) 34.dp else 16.dp) + 8.dp
                        val rows = if (settings.rows == 0) max(1, floor(pageH / prefH).toInt()) else settings.rows
                        val cols = settings.columns
                        val cellW = pageW / cols
                        val cellH = pageH / rows
                        // A page is a grid of rows × cols cells. Widgets take blocks of cells anywhere on it,
                        // like iOS; apps take the cells left, each its own.
                        val per = rows * cols
                        val lastWidgetPage = (savedWidgets + shownWidgets).maxOfOrNull { it.page } ?: -1
                        val split = splitPages(shownGrid) { per }
                        // Every page up to the last one with widgets exists, with or without apps.
                        val allPages = List(max(max(split.size, lastWidgetPage + 1), 1)) { split.getOrElse(it) { emptyList() } }

                        // Pages with no app and no widget left (apps removed or hidden) go away, like iOS;
                        // not while arranging, so a page does not vanish under the finger. They are skipped
                        // right here when drawn, and taken out of the saved order below.
                        val settled = !dragging && !editing && apps.isNotEmpty()
                        val shownPages = allPages.indices.filter { i ->
                            !settled || i == 0 || allPages[i].any { it != null } || savedWidgets.any { it.page == i }
                        }
                        LaunchedEffect(apps.isNotEmpty(), settled, rows, cols, gridRows, gridCols, raw, widgets.widgets.value) {
                            if (apps.isEmpty() || rows != gridRows || cols != gridCols) return@LaunchedEffect
                            val stored = widgets.widgets.value
                            if (stored.any { !it.placed }) {
                                // Saved before widgets could go anywhere: they sat at the top of their page,
                                // the apps in the rows below. Same picture, now in cells.
                                fun bandRows(p: Int) = min(rows, rowsOf(stored.filter { it.page == p }))
                                val old = splitPages(raw.grid) { p -> (rows - bandRows(p)) * cols }
                                val pageCount = max(old.size, (stored.maxOfOrNull { it.page } ?: -1) + 1)
                                val grid = ArrayList<AppEntry?>()
                                for (p in 0 until pageCount) {
                                    repeat(bandRows(p) * cols) { grid.add(null) }
                                    grid.addAll(old.getOrElse(p) { emptyList() })
                                    while (grid.size < (p + 1) * per) grid.add(null)
                                }
                                widgets.setAll(placeLegacy(stored))
                                saveGrid(grid.dropLastWhile { it == null })
                                return@LaunchedEffect
                            }
                            if (!settled) return@LaunchedEffect
                            // Apps under a widget (a widget just added, fewer rows): save where they went.
                            if (arrangement.grid != raw.grid) {
                                saveGrid(arrangement.grid)
                                return@LaunchedEffect
                            }
                            val hidden = layout.hidden.value
                            val inDock = if (settings.dock) arrangement.dock.map { it.key }.toSet() else emptySet()
                            withoutEmptyPages(
                                raw.slots,
                                capacity = { per },
                                hasWidgets = { p -> savedWidgets.any { it.page == p } },
                                inGrid = { it !in inDock },
                                visible = { it in byKey && it !in hidden },
                                hidden = hidden,
                            )?.let { (order, dropped) ->
                                layout.setOrder(order)
                                widgets.pagesDropped(dropped)
                            }
                        }
                        // While dragging, an empty page after the last lets you start a new one.
                        // Past the last page: the app library (not while editing), or while dragging, an empty page.
                        val withLibrary = !dragging && !editing
                        pagerPageCount.value = shownPages.size + if (dragging || withLibrary) 1 else 0
                        libraryPage.intValue = if (withLibrary) shownPages.size else -1
                        /** The page of the saved layout a pager page shows; past the end, a new empty one. */
                        fun origPage(page: Int) = shownPages.getOrElse(page) { allPages.size + page - shownPages.size }
                        currentHomePage[0] = origPage(min(pager.currentPage, shownPages.size - 1))

                        SideEffect {
                            geometry.cols = cols
                            geometry.rows = rows
                            geometry.cellW = with(density) { cellW.toPx() }
                            geometry.cellH = with(density) { cellH.toPx() }
                            geometry.width = with(density) { maxWidth.toPx() }
                            geometry.origPages = (0..shownPages.size).map(::origPage)
                            geometry.pageStarts = geometry.origPages.map { it * per }
                            geometry.pageRows = geometry.origPages.map { rows }
                            widgets.rows = rows
                            widgets.cols = cols
                            widgets.pageCount = allPages.size
                            gridRows = rows
                            gridCols = cols
                        }
                        AutoRows.value = if (settings.rows == 0) rows else max(1, floor(pageH / prefH).toInt())

                        // Near a screen edge while dragging: turn the page.
                        val edge = (drag?.pointer ?: wdrag?.pointer)?.let { pointer ->
                            val m = with(density) { 24.dp.toPx() }
                            when {
                                pointer.x < m -> -1
                                pointer.x > geometry.width - m -> 1
                                else -> 0
                            }
                        } ?: 0
                        LaunchedEffect(edge) {
                            while (edge != 0 && isActive) {
                                delay(650)
                                val next = (pager.currentPage + edge).coerceIn(0, pager.pageCount - 1)
                                if (next == pager.currentPage) break
                                pager.animateScrollToPage(next)
                            }
                        }

                        Column(Modifier.fillMaxSize()) {
                            HorizontalPager(state = pager, modifier = Modifier.weight(1f).nestedScroll(newsScroll), userScrollEnabled = !dragging) { page ->
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .padding(start = 14.dp, end = 14.dp, top = GRID_TOP, bottom = GRID_BOTTOM)
                                        .onGloballyPositioned { geometry.gridOrigins[page] = it.positionInRoot() }
                                ) {
                                    val orig = origPage(page)
                                    val ch = cellH
                                    val labels = settings.showLabels && ch - 38.dp >= 28.dp
                                    val labelH = if (labels) 34.dp else 16.dp
                                    val icon = maxOf(28.dp, minOf(settings.iconSize.dp, ch - labelH - 4.dp, cellW - 8.dp))
                                    val labelSize = if (cols >= 5) 11.sp else 12.sp
                                    // What an app takes in its cell (icon, and name below): widgets line up with it.
                                    val textH = with(density) { textMeasurer.measure("Ag", LabelStyle.copy(fontSize = labelSize)).size.height.toDp() }
                                    val appH = icon + if (labels) 6.dp + textH else 0.dp
                                    val inset = DpSize(((cellW - icon) / 2).coerceAtLeast(0.dp), ((ch - appH) / 2).coerceAtLeast(0.dp))
                                    AppGrid(
                                        apps = allPages.getOrElse(orig) { emptyList() },
                                        cols = cols,
                                        cellW = cellW,
                                        cellH = ch,
                                        modifier = Modifier,
                                    ) { i, app ->
                                        AppIcon(
                                            app = app,
                                            iconSize = icon,
                                            showLabel = labels,
                                            labelSize = labelSize,
                                            editing = editing,
                                            ghost = drag?.app?.key == app.key,
                                            geometry = geometry,
                                            modifier = Modifier
                                                .entrance(clock, (i % cols).toFloat(), (i / cols).toFloat(), (cols - 1) / 2f, (rows - 1) / 2f)
                                                .jiggle(editing, jiggleTime, i * 2.3f),
                                            onLaunch = actions.launch,
                                            onRemove = { askApp = it },
                                        )
                                    }
                                    val carried = wdrag?.let { d -> savedWidgets.firstOrNull { it.id == d.id } }
                                    PageWidgets(
                                        // The one being carried stays at its saved spot, unseen (an app widget's view
                                        // cannot be in two places); its new spot is outlined.
                                        widgets = shownWidgets.filter { it.page == orig && it.id != carried?.id } +
                                            listOfNotNull(carried?.takeIf { it.page == orig }),
                                        cols = cols,
                                        rows = rows,
                                        cellW = cellW,
                                        cellH = cellH,
                                        inset = inset,
                                        env = widgetEnv,
                                        editing = editing,
                                        pager = pager,
                                        geometry = geometry,
                                        carried = carried?.id,
                                        slot = wdrag?.target?.takeIf { it.page == orig }?.let { t -> carried?.copy(page = t.page, col = t.col, row = t.row) },
                                        itemModifier = { i ->
                                            Modifier
                                                .entrance(clock, (cols - 1) / 2f, -1f, (cols - 1) / 2f, (rows - 1) / 2f)
                                                .jiggle(editing, jiggleTime, 0.4f + i * 1.7f)
                                        },
                                        onTap = { w ->
                                            when (w.kind) {
                                                WidgetKind.CLOCK -> if (!editing) actions.openClock()
                                                WidgetKind.WEATHER -> if (!weather.allowed.value) actions.requestLocation()
                                                WidgetKind.PHOTO -> if (editing || w.photos.isEmpty()) actions.repickPhotos(w)
                                                WidgetKind.APP -> Unit
                                            }
                                        },
                                        onRemove = { w ->
                                            // Its cells stay empty: no app moves.
                                            val at = widgets.remove(w.id)
                                            toast = ToastMessage("Đã xóa widget.") { widgets.restore(w, at) }
                                        },
                                    )
                                }
                            }
                            SearchOrDots(
                                count = pagerPageCount.value - if (libraryPage.intValue >= 0) 1 else 0,
                                pager = pager,
                                forceDots = editing,
                                hidden = { search.value > 0f },
                                onBounds = { searchPill.value = it },
                                onSearch = {
                                    searchOpen = true
                                    scope.launch { search.animateTo(1f, tween(260)) }
                                },
                            )
                        }
                    }

                    if (settings.dock) {
                        Glass(
                            shape = RoundedCornerShape(34.dp),
                            modifier = Modifier
                                .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                                .fillMaxWidth()
                                .height(92.dp)
                                .onGloballyPositioned { geometry.dock = it.boundsInRoot() }
                                .entrance(clock, 1.5f, 7f, 1.5f, 2.5f),
                        ) {
                            Row(
                                Modifier.fillMaxSize().padding(horizontal = 8.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                shownDock.forEachIndexed { i, app ->
                                    key(app.key) {
                                        AppIcon(
                                            app = app,
                                            iconSize = minOf(settings.iconSize.dp, 64.dp),
                                            showLabel = false,
                                            labelSize = 12.sp,
                                            editing = editing,
                                            ghost = drag?.app?.key == app.key,
                                            geometry = geometry,
                                            modifier = Modifier.animatePlacement().jiggle(editing, jiggleTime, 7f + i * 2.3f),
                                            onLaunch = actions.launch,
                                            onRemove = { askApp = it },
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        SideEffect { geometry.dock = null }
                    }
                }

                // Edit mode bar: Done on the left, settings on the right. Flat capsules that fit in the
                // space above the first row (GRID_TOP), so they never cover an app.
                if (editing && !settingsOpen) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(start = 16.dp, end = 16.dp, top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FlatButton("Xong", bold = true) { editing = false }
                        Spacer(Modifier.weight(1f))
                        FlatButton("Widget", icon = PLUS, label = "Thêm widget") { galleryOpen = true }
                        Spacer(Modifier.width(8.dp))
                        FlatButton("Tùy chỉnh", icon = Glyph.GEAR) { settingsOpen = true }
                    }
                }

                // The icon under the finger while dragging (above the search screen when it came from there).
                if (!dragFromOverlay) drag?.let { FloatingIcon(it, settings.iconSize.dp) }
                wdrag?.let { d -> savedWidgets.firstOrNull { it.id == d.id }?.let { FloatingWidget(it, d, widgetEnv) } }
            }

            if (newsShown) {
                NewsScreen(
                    progress = { newsP.floatValue },
                    repo = news,
                    onOpen = actions.openUrl,
                    onClose = { newsSettle(-1000f) },
                    onSwipe = ::newsDrag,
                    onSwipeEnd = ::newsSettle,
                )
            }

            BackHandler(enabled = libraryShown && !dragFromOverlay) {
                val lp = libraryPage.intValue
                if (lp >= 1) scope.launch { pager.animateScrollToPage(lp - 1) }
            }
            if (libraryShown || dragFromOverlay) {
                AppLibrary(
                    progress = libraryProgress,
                    apps = apps,
                    launches = layout.launches.value,
                    onLaunch = { app -> actions.launch(app, AndroidRect()) },
                    // Swiping on the library drives the pager, so it slides back to the home pages.
                    onSwipe = { d -> pager.dispatchRawDelta(-d) },
                    onSwipeEnd = { v ->
                        val lp = libraryPage.intValue
                        if (lp >= 1) scope.launch {
                            val back = v > 800f || (v > -800f && libraryProgress() < 0.5f)
                            pager.animateScrollToPage(if (back) lp - 1 else lp)
                        }
                    },
                    onPickUp = { app, p ->
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        val last = (libraryPage.intValue - 1).coerceAtLeast(0)
                        dragFromOverlay = true
                        editing = true
                        drag = Drag(app, p, targetFor(p, app, last))
                        // The library slides away; the gesture stays with it until the drop.
                        scope.launch { pager.animateScrollToPage(last) }
                    },
                    onDragMove = { p ->
                        drag = drag?.let { it.copy(pointer = p, target = targetFor(p, it.app, pager.currentPage)) }
                    },
                    onDrop = { cancelled ->
                        if (dragFromOverlay) {
                            commitDrag(cancelled)
                            dragFromOverlay = false
                        }
                    },
                )
            }

            if (search.value > 0f || searchOpen) {
                SearchOverlay(
                    progress = { search.value },
                    open = searchOpen,
                    apps = apps,
                    suggestions = remember(apps, layout.launches.value, arrangement) {
                        val counts = layout.launches.value
                        val used = apps.filter { (counts[it.key] ?: 0) > 0 }.sortedByDescending { counts[it.key] ?: 0 }
                        (used + arrangement.dock + arrangement.grid.filterNotNull()).distinctBy { it.key }.take(8)
                    },
                    onLaunch = { app ->
                        val c = geometry.icons[app.key]
                        val r = c?.let { AndroidRect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) } ?: AndroidRect()
                        actions.launch(app, r)
                        closeSearch()
                    },
                    onWebSearch = { q ->
                        actions.webSearch(q)
                        closeSearch()
                    },
                    onClose = { closeSearch() },
                    // Swipe up on the search screen: follows the finger, closes past halfway (~70dp).
                    onPull = { dy ->
                        val full = with(density) { 140.dp.toPx() }
                        scope.launch { search.snapTo((search.value + dy / full).coerceIn(0f, 1f)) }
                    },
                    onRelease = {
                        if (search.value < 0.5f) closeSearch()
                        else scope.launch { search.animateTo(1f, tween(220)) }
                    },
                    morphFrom = { searchPill.value },
                    onPickUp = { app, p ->
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        dragFromOverlay = true
                        editing = true
                        drag = Drag(app, p, targetFor(p, app, pager.currentPage))
                        // Search fades out but stays open (and composed) until the drop: the gesture lives there.
                        scope.launch { search.animateTo(0f, tween(240)) }
                    },
                    onDragMove = { p ->
                        drag = drag?.let { it.copy(pointer = p, target = targetFor(p, it.app, pager.currentPage)) }
                    },
                    onDrop = { cancelled ->
                        if (dragFromOverlay) {
                            commitDrag(cancelled)
                            dragFromOverlay = false
                            closeSearch()
                        }
                    },
                )
            }
            if (dragFromOverlay) drag?.let { FloatingIcon(it, settings.iconSize.dp) }

            toast?.let { t ->
                GlassToast(
                    toast = t,
                    onUndo = { t.undo?.invoke(); toast = null },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 16.dp, end = 16.dp, bottom = 124.dp)
                        .fillMaxWidth(),
                )
            }

            if (preview < 0.999f) {
                SettingsSheet(
                    settings = settings,
                    autoRows = AutoRows.value,
                    hiddenApps = hiddenApps,
                    onChange = onSettings,
                    onUnhide = { layout.unhide(it.key) },
                    onPickWallpaper = actions.pickWallpaper,
                    onResetWallpaper = actions.resetWallpaper,
                    onAddWidget = {
                        settingsOpen = false
                        galleryOpen = true
                    },
                    onHideAll = { askHideAll = true },
                    shownApps = arrangement.grid.count { it != null },
                    onClose = { settingsOpen = false },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(screenH - 40.dp - screenH * PREVIEW_SCALE - 36.dp)
                        .graphicsLayer {
                            val t = (1f - preview) / (1f - PREVIEW_SCALE)
                            translationY = size.height * (1f - t)
                        },
                )
            }

            askApp?.let { app ->
                GlassDialog(
                    title = "Xóa “${app.label}”?",
                    message = "Ẩn khỏi màn hình chính thì app vẫn còn trên máy, hiện lại trong Tùy chỉnh › App đã ẩn.",
                    actions = listOf(
                        DialogAction("Xóa khỏi màn hình chính", bold = true, onClick = {
                            askApp = null
                            layout.hide(app.key)
                            toast = ToastMessage("Đã ẩn ${app.label} khỏi màn hình chính.") { layout.unhide(app.key) }
                        }),
                        DialogAction(
                            if (app.system) "Gỡ cài đặt (app hệ thống)" else "Gỡ cài đặt app",
                            color = Color(0xFFFF6B6B),
                            enabled = !app.system,
                            onClick = {
                                askApp = null
                                actions.uninstall(app)
                            },
                        ),
                        DialogAction("Hủy", onClick = { askApp = null }),
                    ),
                )
            }

            if (askHideAll) {
                val keys = arrangement.grid.mapNotNull { it?.key }
                GlassDialog(
                    title = "Ẩn tất cả app?",
                    message = "${keys.size} app sẽ rời màn hình chính, dock giữ nguyên. App vẫn còn trên máy, hiện lại trong Tùy chỉnh › App đã ẩn.",
                    actions = listOf(
                        DialogAction("Ẩn tất cả", bold = true, onClick = {
                            askHideAll = false
                            // Close the settings so the emptied home screen, and the undo, are in view.
                            settingsOpen = false
                            layout.hideAll(keys)
                            toast = ToastMessage("Đã ẩn ${keys.size} app.") { layout.unhideAll(keys) }
                        }),
                        DialogAction("Hủy", onClick = { askHideAll = false }),
                    ),
                )
            }

            if (galleryOpen) {
                WidgetGallery(
                    env = WidgetEnv(weather.data.value, weather.allowed.value, appWidgets),
                    appWidgets = appWidgets,
                    onAdd = { kind, size, info ->
                        galleryOpen = false
                        editing = true
                        val page = currentHomePage[0]
                        when (kind) {
                            WidgetKind.APP -> if (info != null) actions.addAppWidget(info, size, page)
                            WidgetKind.PHOTO -> actions.addPhotoWidget(size, page)
                            else -> {
                                widgets.addOnPage(HomeWidget(widgets.newId(), kind, size, page), page)
                                if (kind == WidgetKind.WEATHER && !weather.allowed.value) actions.requestLocation()
                            }
                        }
                    },
                    onClose = { galleryOpen = false },
                )
            }

            if (booting) LoadingOverlay(fade = { bootFade.value })
        }
    }
}

private class GestureFns(
    val byKey: Map<String, AppEntry>,
    val target: (Offset, AppEntry, Int) -> DropTarget,
    val commit: () -> Unit,
    val cancel: () -> Unit,
    val widgetAt: (Offset) -> HomeWidget?,
    val widgetStart: (HomeWidget, Offset) -> Unit,
    val widgetMove: (Offset, Int) -> Unit,
    val widgetEnd: (drop: Boolean) -> Unit,
)

/** Grid and dock with the dragged app moved to its drop target. */
/**
 * The grid and dock with [d]'s app moved to its drop target. Free placement, like One UI:
 * the app's old cell is left empty (nothing closes up behind it), an empty target cell just takes
 * it, and an occupied one pushes the apps from there along only as far as the next empty cell.
 */
private fun place(a: dev.glass.launcher.Arrangement, d: Drag?): Pair<List<AppEntry?>, List<AppEntry>> {
    if (d == null) return a.grid to a.dock
    val grid = a.grid.map { if (it?.key == d.app.key) null else it }.toMutableList()
    val dock = a.dock.filter { it.key != d.app.key }.toMutableList()
    if (d.target.slot == Slot.GRID) {
        val at = d.target.index.coerceAtLeast(0)
        while (grid.size <= at) grid.add(null)
        if (grid[at] == null) {
            grid[at] = d.app
        } else {
            val hole = (at + 1 until grid.size).firstOrNull { grid[it] == null }
            if (hole != null) {
                for (i in hole downTo at + 1) grid[i] = grid[i - 1]
                grid[at] = d.app
            } else {
                grid.add(at, d.app)
            }
        }
    } else {
        dock.add(d.target.index.coerceIn(0, dock.size), d.app)
    }
    return grid.dropLastWhile { it == null } to dock
}

/** The icon under the finger while dragging. */
@Composable
private fun FloatingIcon(dd: Drag, iconSize: Dp) {
    val size = with(LocalDensity.current) { (iconSize * 1.1f).toPx() }
    Image(
        dd.app.icon,
        contentDescription = null,
        modifier = Modifier
            .offset { IntOffset((dd.pointer.x - size / 2).roundToInt(), (dd.pointer.y - size / 2).roundToInt()) }
            .size(iconSize * 1.1f)
            .graphicsLayer {
                shadowElevation = 16.dp.toPx()
                shape = RoundedCornerShape(iconSize * 0.25f)
                alpha = 0.96f
            },
    )
}

private data class GestureInputs(val editing: Boolean, val blocked: Boolean, val page: Int)

/** Rows the "auto" setting currently resolves to, shown in the settings sheet. */
private val AutoRows = mutableStateOf(4)

/** Fixed-cell grid. One parent for all items, so key() keeps each icon across reorders. */
@Composable
private fun AppGrid(
    /** One entry per slot; null is an empty slot. */
    apps: List<AppEntry?>,
    cols: Int,
    cellW: Dp,
    cellH: Dp,
    modifier: Modifier,
    item: @Composable (Int, AppEntry) -> Unit,
) {
    val slots = apps.indices.filter { apps[it] != null }
    Layout(
        modifier = modifier,
        content = {
            slots.forEach { i ->
                val app = apps[i]!!
                key(app.key) {
                    Box(Modifier.animatePlacement(), contentAlignment = Alignment.Center) { item(i, app) }
                }
            }
        },
    ) { measurables, constraints ->
        val w = cellW.roundToPx()
        val h = cellH.roundToPx()
        val placeables = measurables.map { it.measure(Constraints.fixed(w, h)) }
        val rows = (apps.size + cols - 1) / cols
        layout(constraints.maxWidth, rows * h) {
            placeables.forEachIndexed { n, p ->
                val i = slots[n]
                p.place((i % cols) * w, (i / cols) * h)
            }
        }
    }
}

@Composable
private fun AppIcon(
    app: AppEntry,
    iconSize: Dp,
    showLabel: Boolean,
    labelSize: androidx.compose.ui.unit.TextUnit,
    editing: Boolean,
    ghost: Boolean,
    geometry: Geometry,
    modifier: Modifier,
    onLaunch: (AppEntry, AndroidRect) -> Unit,
    onRemove: (AppEntry) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val bounds = remember { AndroidRect() }
    DisposableEffect(app.key) { onDispose { geometry.icons.remove(app.key) } }

    Column(
        modifier
            .graphicsLayer { if (ghost) alpha = 0f }
            .onGloballyPositioned {
                val b = it.boundsInRoot()
                geometry.icons[app.key] = b
                bounds.set(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
            }
            .clickable(enabled = !editing, interactionSource = source, indication = null, onClickLabel = app.label) {
                onLaunch(app, AndroidRect(bounds))
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Image(
                bitmap = app.icon,
                contentDescription = if (showLabel) null else app.label,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer { alpha = if (pressed) 0.6f else 1f },
            )
            if (editing) {
                RemoveBadge("Xóa ${app.label}", Modifier.align(Alignment.TopStart).offset((-7).dp, (-7).dp)) { onRemove(app) }
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = app.label,
                style = LabelStyle.copy(fontSize = labelSize),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
private fun RemoveBadge(description: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(Color(0xB8282C3A))
            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        BasicText("−", style = TextStyle(Color.White, 18.sp, FontWeight.SemiBold))
    }
}

private val LabelStyle = TextStyle(
    color = Color.White,
    fontSize = 12.sp,
    fontWeight = FontWeight.Medium,
    textAlign = TextAlign.Center,
    shadow = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 1f), 3f),
)

/**
 * Above the dock, like iOS: a small glass "Tìm kiếm" button. While the pages are being swiped,
 * the page dots take its place for a moment, then the button comes back.
 */
@Composable
private fun SearchOrDots(
    count: Int,
    pager: PagerState,
    forceDots: Boolean,
    /** True while the search screen is up: the bar has taken the button's place. */
    hidden: () -> Boolean,
    onBounds: (Rect?) -> Unit,
    onSearch: () -> Unit,
) {
    var swiping by remember { mutableStateOf(false) }
    LaunchedEffect(pager) {
        snapshotFlow { pager.isScrollInProgress to pager.currentPage }.collectLatest { (scrolling, _) ->
            if (scrolling) swiping = true
            else if (swiping) {
                delay(DOTS_LINGER_MS)
                swiping = false
            }
        }
    }
    val dots = count >= 2 && (swiping || forceDots)
    val t by animateFloatAsState(if (dots) 1f else 0f, tween(220), label = "dots")
    val showsButton = t < 0.5f
    LaunchedEffect(showsButton) { if (!showsButton) onBounds(null) }

    Box(Modifier.fillMaxWidth().height(INDICATOR_H), contentAlignment = Alignment.Center) {
        if (t < 1f) {
            Glass(
                shape = RoundedCornerShape(15.dp),
                modifier = Modifier
                    .graphicsLayer {
                        alpha = if (hidden()) 0f else 1f - t
                        val s = 1f - 0.08f * t
                        scaleX = s
                        scaleY = s
                    }
                    .height(44.dp)
                    .padding(vertical = 7.dp)
                    // The visible capsule, which the search bar grows out of.
                    .onGloballyPositioned { if (showsButton) onBounds(it.boundsInRoot()) }
                    .clip(RoundedCornerShape(15.dp))
                    .clickable(enabled = !dots, role = Role.Button, onClickLabel = "Tìm kiếm", onClick = onSearch),
            ) {
                Row(
                    Modifier.fillMaxHeight().padding(start = 12.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StrokeIcon(Glyph.SEARCH, 14.dp, width = 2.4f)
                    BasicText("Tìm kiếm", style = LabelStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
                }
            }
        }
        if (t > 0f) {
            Row(
                Modifier.graphicsLayer { alpha = t },
                horizontalArrangement = Arrangement.Center,
            ) {
                repeat(count) { i ->
                    Box(
                        Modifier
                            .padding(horizontal = 4.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (i == pager.currentPage) Color.White else Color.White.copy(alpha = 0.4f))
                    )
                }
            }
        }
    }
}

/** A low glass capsule for the edit mode bar: 28 dp tall, so it fits above the first row of apps. */
@Composable
private fun FlatButton(text: String, icon: String? = null, bold: Boolean = false, label: String = text, onClick: () -> Unit) {
    Row(
        Modifier
            .height(28.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.18f))
            .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) StrokeIcon(icon, 15.dp, width = 2f)
        BasicText(text, style = TextStyle(Color.White, 13.sp, if (bold) FontWeight.Bold else FontWeight.SemiBold))
    }
}

private const val PLUS = "M12 5v14M5 12h14"

/** How long the page dots stay after a swipe ends, before the search button returns. */
private const val DOTS_LINGER_MS = 1500L

/** A Home press. [alreadyHome] is false when it brings the launcher back from an app. */
data class HomeIntent(val id: Int, val alreadyHome: Boolean)

// Spacing of the app area, from the Home artboard on the design canvas.
/** Below the status bar, above the widgets (or the first row). */
private val GRID_TOP = 32.dp
/** Below the last row, above the search button. */
private val GRID_BOTTOM = 32.dp
/** The row with the search button or page dots, between the pages and the dock. */
private val INDICATOR_H = 44.dp

/**
 * The widgets at the top of one home page, in bands of whole grid rows: a full-width widget, or two
 * small ones side by side. Bands that don't fit in [rows] are left out.
 */
/**
 * A widget face's size in its block of cells, as on iOS: as wide as the icons of the columns it
 * takes, from the top of the first row's icons to the bottom of the last row's names. [inset] is
 * the space around an app in its cell.
 */
private fun faceSize(size: WidgetSize, cols: Int, rows: Int, cellW: Dp, cellH: Dp, inset: DpSize): Pair<Dp, Dp> {
    val w = cellW * size.spanX(cols) - inset.width * 2
    val h = cellH * size.spanY(rows) - inset.height * 2
    return w.coerceAtLeast(40.dp) to h.coerceAtLeast(40.dp)
}

/** The widgets of one page, each in its block of cells, over the app grid. */
@Composable
private fun PageWidgets(
    widgets: List<HomeWidget>,
    cols: Int,
    rows: Int,
    cellW: Dp,
    cellH: Dp,
    inset: DpSize,
    env: WidgetEnv,
    editing: Boolean,
    pager: PagerState,
    geometry: Geometry,
    /** Being carried: kept (unseen) where it was. */
    carried: Long?,
    /** The carried widget where it would land on this page: drawn as an outline. */
    slot: HomeWidget?,
    itemModifier: (Int) -> Modifier,
    onTap: (HomeWidget) -> Unit,
    onRemove: (HomeWidget) -> Unit,
) {
    if (widgets.isEmpty() && slot == null) return
    val scope = rememberCoroutineScope()
    fun cellOf(w: HomeWidget) = IntOffset(
        w.col.coerceIn(0, maxOf(0, cols - w.size.spanX(cols))),
        w.row.coerceIn(0, maxOf(0, rows - w.size.spanY(rows))),
    )
    Layout(
        content = {
            if (slot != null) {
                val (fw, fh) = faceSize(slot.size, cols, rows, cellW, cellH, inset)
                Box(Modifier.animatePlacement(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(fw, fh).drawBehind {
                            val r = 22.dp.toPx()
                            drawRoundRect(Color.White.copy(alpha = 0.14f), cornerRadius = CornerRadius(r))
                            drawRoundRect(
                                Color.White.copy(alpha = 0.55f),
                                cornerRadius = CornerRadius(r),
                                style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))),
                            )
                        }
                    )
                }
            }
            widgets.forEachIndexed { i, w ->
                key(w.id) {
                    val (fw, fh) = faceSize(w.size, cols, rows, cellW, cellH, inset)
                    DisposableEffect(w.id) { onDispose { geometry.widgets.remove(w.id) } }
                    Box(Modifier.animatePlacement(), contentAlignment = Alignment.Center) {
                        Box(
                            itemModifier(i)
                                .size(fw, fh)
                                .graphicsLayer { if (w.id == carried) alpha = 0f }
                                .onGloballyPositioned { geometry.widgets[w.id] = it.boundsInRoot() }
                        ) {
                            WidgetFace(
                                w,
                                env,
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        shadowElevation = 8.dp.toPx()
                                        shape = WidgetShape
                                    }
                                    .then(if (w.kind == WidgetKind.APP && !editing) Modifier.swipePagesOver(pager, scope) else Modifier),
                            )
                            // Our own widgets take taps here. While editing, this also keeps touches
                            // away from app widgets.
                            if (editing || w.kind != WidgetKind.APP) {
                                Box(
                                    Modifier
                                        .matchParentSize()
                                        .clip(WidgetShape)
                                        .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = widgetName(w)) { onTap(w) }
                                )
                            }
                            if (editing && w.id != carried) {
                                RemoveBadge("Xóa widget ${widgetName(w)}", Modifier.align(Alignment.TopStart).offset((-8).dp, (-8).dp)) { onRemove(w) }
                            }
                        }
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val cw = cellW.toPx()
        val chPx = cellH.toPx()
        val items = (listOfNotNull(slot) + widgets)
        val placeables = measurables.mapIndexed { n, m ->
            val w = items[n]
            m.measure(Constraints.fixed((cw * w.size.spanX(cols)).roundToInt(), (chPx * w.size.spanY(rows)).roundToInt()))
        }
        layout(constraints.maxWidth, (chPx * rows).roundToInt()) {
            placeables.forEachIndexed { n, p ->
                val c = cellOf(items[n])
                p.place((c.x * cw).roundToInt(), (c.y * chPx).roundToInt())
            }
        }
    }
}

/** The widget under the finger. An app widget's view stays on its page: a plain card stands in. */
@Composable
private fun FloatingWidget(w: HomeWidget, d: WidgetDrag, env: WidgetEnv) {
    val density = LocalDensity.current
    val (fw, fh) = with(density) { d.face.width.toDp() to d.face.height.toDp() }
    Box(
        Modifier
            .offset { IntOffset((d.pointer.x - d.grab.x).roundToInt(), (d.pointer.y - d.grab.y).roundToInt()) }
            .size(fw, fh)
            .graphicsLayer {
                scaleX = 1.05f
                scaleY = 1.05f
                alpha = 0.96f
                shadowElevation = 20.dp.toPx()
                shape = WidgetShape
                clip = true
            }
    ) {
        if (w.kind == WidgetKind.APP) {
            Box(Modifier.fillMaxSize().background(Color(0xFF2C2C2E)), contentAlignment = Alignment.Center) {
                BasicText("Widget", style = TextStyle(Color.White.copy(alpha = 0.7f), 15.sp, FontWeight.Medium))
            }
        } else {
            WidgetFace(w, env, Modifier.fillMaxSize())
        }
    }
}

private fun widgetName(w: HomeWidget) = when (w.kind) {
    WidgetKind.CLOCK -> "Đồng hồ"
    WidgetKind.WEATHER -> "Thời tiết"
    WidgetKind.PHOTO -> "Ảnh"
    WidgetKind.APP -> "của app"
}

/**
 * An app widget is an Android view, which keeps every touch that starts on it. A sideways swipe
 * that starts there is taken back before the view sees the move, and turns the pages itself.
 */
private fun Modifier.swipePagesOver(pager: PagerState, scope: kotlinx.coroutines.CoroutineScope) = pointerInput(pager) {
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
        tracker.addPosition(down.uptimeMillis, down.position)
        var sideways = false
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
            tracker.addPosition(c.uptimeMillis, c.position)
            if (!c.pressed) break
            val d = c.position - down.position
            if (!sideways) {
                if (kotlin.math.abs(d.y) > slop && kotlin.math.abs(d.y) > kotlin.math.abs(d.x)) return@awaitEachGesture // the widget's own scroll
                if (kotlin.math.abs(d.x) > slop) sideways = true
            }
            if (sideways) {
                pager.dispatchRawDelta(-(c.position.x - c.previousPosition.x))
                c.consume()
            }
        }
        if (sideways) {
            val v = tracker.calculateVelocity().x
            val pos = pager.currentPage + pager.currentPageOffsetFraction
            val target = when {
                v < -600f -> floor(pos).toInt() + 1
                v > 600f -> kotlin.math.ceil(pos).toInt() - 1
                else -> kotlin.math.round(pos).toInt()
            }.coerceIn(0, pager.pageCount - 1)
            scope.launch { pager.animateScrollToPage(target) }
        }
    }
}
