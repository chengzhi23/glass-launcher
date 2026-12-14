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

// Timing from the design canvas ("Phân nhịp mở khóa").
private const val ENTRANCE_MS = 900f
private const val WALL_MS = 520f
private const val ICON_MS = 560f
private const val ICON_START_MS = 60f
private const val ICON_STAGGER_MS = 45f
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
        alpha = (l * 1.6f).coerceIn(0f, 1f)
    }

/** iOS-style wiggle while editing. Each item gets its own phase so they don't move in step. */
private fun Modifier.jiggle(editing: Boolean, time: MutableFloatState, phase: Float) =
    graphicsLayer {
        rotationZ = if (editing) sin(time.floatValue / 0.3f * 2f * PI.toFloat() + phase) * 2.2f else 0f
    }

private enum class Slot { GRID, DOCK }

private data class DropTarget(val slot: Slot, val index: Int)

private data class Drag(val app: AppEntry, val pointer: Offset, val target: DropTarget)

/** Geometry the drag maths needs, refreshed on every layout. Plain fields: no recomposition. */
private class Geometry {
    var cols = 4
    var rows = 4
    var cellW = 1f
    var cellH0 = 1f
    var cellH = 1f
    var gridOrigins = HashMap<Int, Offset>()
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
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    // ---- State ----
    var editing by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var askApp by remember { mutableStateOf<AppEntry?>(null) }
    var askWidget by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<ToastMessage?>(null) }
    var drag by remember { mutableStateOf<Drag?>(null) }
    var searchOpen by remember { mutableStateOf(false) }
    /** An app is being carried from the search screen or the app library to the home screen. */
    var dragFromOverlay by remember { mutableStateOf(false) }
    val search = remember { Animatable(0f) }
    /** The "Tìm kiếm" button above the dock, which the search bar grows out of; null while hidden. */
    val searchPill = remember { mutableStateOf<Rect?>(null) }
    val geometry = remember { Geometry() }
    val jiggleTime = remember { mutableFloatStateOf(0f) }

    val anim = remember { Animatable(1f) }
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
    val arrangement = remember(apps, defaultDock, layout.order.value, layout.dock.value, layout.hidden.value, settings.dock) {
        arrange(apps, defaultDock, layout.order.value, layout.dock.value, layout.hidden.value, settings.dock)
    }
    val (shownGrid, shownDock) = place(arrangement, drag)
    // Save apps installed since the last save at the end of the order, so that removing an app later
    // leaves an empty slot instead of moving the rest.
    LaunchedEffect(arrangement.slots) {
        if (apps.isNotEmpty() && arrangement.slots != layout.order.value) {
            layout.setOrder(arrangement.slots)
        }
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
        val origin = g.gridOrigins[page] ?: return drag?.target ?: DropTarget(Slot.GRID, 0)
        val ch = if (page == 0) g.cellH0 else g.cellH
        val col = floor((p.x - origin.x) / g.cellW).toInt().coerceIn(0, g.cols - 1)
        val row = floor((p.y - origin.y) / ch).toInt().coerceIn(0, g.rows - 1)
        // Any cell, also empty ones after the last app: the grid is padded with empty slots to reach it.
        return DropTarget(Slot.GRID, page * g.cols * g.rows + row * g.cols + col)
    }

    fun commitDrag() {
        val dd = drag ?: return
        drag = null
        // Computed here from the final drop target, not from the last composition.
        val (grid, dock) = place(arrangement, dd)
        val hidden = layout.hidden.value
        // Dragged in from search: a hidden app comes back to the home screen where it was dropped.
        if (dd.app.key in layout.hidden.value) layout.unhide(dd.app.key)
        val gridKeys = grid.map { it?.key ?: HOLE }.let { keys -> keys + layout.order.value.filter { it in hidden && it !in keys } }
        val dockKeys = if (settings.dock) dock.map { it.key } else (layout.dock.value ?: defaultDock)
        layout.setArrangement(gridKeys, dockKeys)
        if (dd.target.slot == Slot.DOCK && dd.app.key in dockKeys) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    // The gesture handler below is created once; it reaches the current values through this.
    val current = rememberUpdatedState(GestureFns(byKey, ::targetFor, ::commitDrag))

    // ---- Back and Home ----
    BackHandler(enabled = searchOpen || settingsOpen || editing || askApp != null || askWidget) {
        when {
            askApp != null -> askApp = null
            askWidget -> askWidget = false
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
        val preview by animateFloatAsState(if (settingsOpen) PREVIEW_SCALE else 1f, tween(360), label = "preview")

        val pagerPageCount = remember { mutableStateOf(1) }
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
        val newsAllowed = rememberUpdatedState(!editing && drag == null && !searchOpen && !settingsOpen)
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
            askWidget = false
            settingsOpen = false
            if (searchOpen) closeSearch()
            editing = false
            if (newsP.floatValue > 0f) newsSettle(-1000f)
            // Back from an app: stay on the page that holds its icon, like One UI. Home again: page 1.
            if (homeIntent.alreadyHome) pager.animateScrollToPage(0)
        }

        val gestureState = rememberUpdatedState(
            GestureInputs(editing, settingsOpen || searchOpen || askApp != null || askWidget, pager.currentPage)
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
                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Initial)
                                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!g.editing) c.consume() // after a long press, the release must not open the app
                                if (!c.pressed) break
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
                            if (started) current.value.commit()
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
                        val widgetH = if (settings.widget != WidgetStyle.NONE) {
                            LauncherSettings.WIDGET_HEIGHTS[settings.widgetSize - 1].dp
                        } else 0.dp
                        val prefH = settings.iconSize.dp + (if (settings.showLabels) 34.dp else 16.dp) + 8.dp
                        val gridH0 = pageH - widgetH - if (widgetH > 0.dp) WIDGET_GAP else 0.dp
                        val rows = if (settings.rows == 0) max(1, floor(gridH0 / prefH).toInt()) else settings.rows
                        val cols = settings.columns
                        val perPage = rows * cols
                        val cellW = pageW / cols
                        val cellH0 = gridH0 / rows
                        val cellH = pageH / rows

                        // Pages with no app left (apps removed or hidden) go away, like iOS; not while
                        // arranging, so a page does not vanish under the finger. They are skipped right
                        // here when drawn, and taken out of the saved order below.
                        val settled = drag == null && !editing && apps.isNotEmpty()
                        val pages = shownGrid.chunked(perPage)
                            .let { all -> if (settled) all.filterIndexed { i, pg -> i == 0 || pg.any { it != null } } else all }
                            .ifEmpty { listOf(emptyList()) }
                        LaunchedEffect(settled, perPage, arrangement.slots) {
                            if (!settled) return@LaunchedEffect
                            val hidden = layout.hidden.value
                            val inDock = if (settings.dock) arrangement.dock.map { it.key }.toSet() else emptySet()
                            withoutEmptyPages(
                                arrangement.slots,
                                perPage,
                                inGrid = { it !in inDock },
                                visible = { it in byKey && it !in hidden },
                                hidden = hidden,
                            )?.let { layout.setOrder(it) }
                        }
                        // While dragging, an empty page after the last lets you start a new one.
                        // Past the last page: the app library (not while editing), or while dragging, an empty page.
                        val withLibrary = drag == null && !editing
                        pagerPageCount.value = pages.size + if (drag != null || withLibrary) 1 else 0
                        libraryPage.intValue = if (withLibrary) pages.size else -1

                        SideEffect {
                            geometry.cols = cols
                            geometry.rows = rows
                            geometry.cellW = with(density) { cellW.toPx() }
                            geometry.cellH0 = with(density) { cellH0.toPx() }
                            geometry.cellH = with(density) { cellH.toPx() }
                            geometry.width = with(density) { maxWidth.toPx() }
                        }
                        AutoRows.value = if (settings.rows == 0) rows else max(1, floor(gridH0 / prefH).toInt())

                        // Near a screen edge while dragging: turn the page.
                        val edge = drag?.let {
                            val m = with(density) { 24.dp.toPx() }
                            when {
                                it.pointer.x < m -> -1
                                it.pointer.x > geometry.width - m -> 1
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
                            HorizontalPager(state = pager, modifier = Modifier.weight(1f).nestedScroll(newsScroll), userScrollEnabled = drag == null) { page ->
                                Column(Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = GRID_TOP, bottom = GRID_BOTTOM)) {
                                    val ch = if (page == 0) cellH0 else cellH
                                    if (page == 0 && widgetH > 0.dp) {
                                        Box(Modifier.fillMaxWidth().padding(bottom = WIDGET_GAP).height(widgetH).padding(8.dp)) {
                                            ClockWidget(
                                                style = settings.widget,
                                                compact = settings.widgetSize == 1,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .entrance(clock, (cols - 1) / 2f, -1f, (cols - 1) / 2f, (rows - 1) / 2f)
                                                    .jiggle(editing, jiggleTime, 0.4f),
                                            )
                                            if (editing) {
                                                RemoveBadge("Xóa widget", Modifier.align(Alignment.TopStart).offset((-8).dp, (-8).dp)) {
                                                    askWidget = true
                                                }
                                            }
                                        }
                                    }
                                    val labels = settings.showLabels && ch - 38.dp >= 28.dp
                                    val labelH = if (labels) 34.dp else 16.dp
                                    val icon = maxOf(28.dp, minOf(settings.iconSize.dp, ch - labelH - 4.dp, cellW - 8.dp))
                                    AppGrid(
                                        apps = pages.getOrElse(page) { emptyList() },
                                        cols = cols,
                                        cellW = cellW,
                                        cellH = ch,
                                        modifier = Modifier.onGloballyPositioned { geometry.gridOrigins[page] = it.positionInRoot() },
                                    ) { i, app ->
                                        AppIcon(
                                            app = app,
                                            iconSize = icon,
                                            showLabel = labels,
                                            labelSize = if (cols >= 5) 11.sp else 12.sp,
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
                        FlatButton("Tùy chỉnh", icon = Glyph.GEAR) { settingsOpen = true }
                    }
                }

                // The icon under the finger while dragging (above the search screen when it came from there).
                if (!dragFromOverlay) drag?.let { FloatingIcon(it, settings.iconSize.dp) }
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
                    onDrop = {
                        if (dragFromOverlay) {
                            commitDrag()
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
                    onDrop = {
                        if (dragFromOverlay) {
                            commitDrag()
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

            if (askWidget) {
                GlassDialog(
                    title = "Xóa widget?",
                    message = "Các app sẽ dồn lên chỗ trống. Thêm lại bất cứ lúc nào trong Tùy chỉnh › Widget.",
                    actions = listOf(
                        DialogAction("Xóa widget", color = Color(0xFFFF6B6B), bold = true, onClick = {
                            askWidget = false
                            val before = settings.widget
                            onSettings(settings.copy(widget = WidgetStyle.NONE))
                            toast = ToastMessage("Đã xóa widget.") { onSettings(settings.copy(widget = before)) }
                        }),
                        DialogAction("Hủy", onClick = { askWidget = false }),
                    ),
                )
            }
        }
    }
}

private class GestureFns(
    val byKey: Map<String, AppEntry>,
    val target: (Offset, AppEntry, Int) -> DropTarget,
    val commit: () -> Unit,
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
private fun FlatButton(text: String, icon: String? = null, bold: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .height(28.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.18f))
            .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)
            .clickable(role = Role.Button, onClickLabel = text, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) StrokeIcon(icon, 15.dp, width = 2f)
        BasicText(text, style = TextStyle(Color.White, 13.sp, if (bold) FontWeight.Bold else FontWeight.SemiBold))
    }
}

/** How long the page dots stay after a swipe ends, before the search button returns. */
private const val DOTS_LINGER_MS = 1500L

@Composable
private fun ClockWidget(style: WidgetStyle, compact: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    val locale = Locale.getDefault()
    val weekday = now.format(DateTimeFormatter.ofPattern("EEEE", locale)).replaceFirstChar { it.titlecase(locale) }
    val dayMonth = now.format(DateTimeFormatter.ofPattern("d MMMM", locale))
    val monthYear = now.format(DateTimeFormatter.ofPattern("MMMM, yyyy", locale))
    val time = now.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", locale))
    val showClock = style != WidgetStyle.DATE
    val showDate = style != WidgetStyle.CLOCK
    val soft = Color.White.copy(alpha = 0.85f)

    Glass(shape = RoundedCornerShape(28.dp), modifier = modifier) {
        if (compact) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    BasicText(weekday, style = TextStyle(soft, 13.sp, FontWeight.SemiBold))
                    if (showDate) BasicText(dayMonth, style = TextStyle(Color.White, 18.sp, FontWeight.Medium))
                }
                if (showClock) BasicText(time, style = TextStyle(Color.White, 34.sp, FontWeight.Medium, fontFeatureSettings = "tnum"))
            }
            return@Glass
        }
        when (style) {
            WidgetStyle.CLOCK -> Column(
                Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText("$weekday, $dayMonth", style = TextStyle(soft, 14.sp, FontWeight.SemiBold))
                BasicText(time, style = TextStyle(Color.White, 64.sp, FontWeight.Normal, fontFeatureSettings = "tnum"))
            }
            else -> Row(
                Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    BasicText(weekday, style = TextStyle(soft, 14.sp, FontWeight.SemiBold))
                    BasicText(now.dayOfMonth.toString(), style = TextStyle(Color.White, 52.sp, FontWeight.Light))
                    BasicText(monthYear, style = TextStyle(soft, 13.sp))
                }
                if (showClock) {
                    Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.End) {
                        BasicText(time, style = TextStyle(Color.White, 44.sp, FontWeight.Medium, fontFeatureSettings = "tnum"))
                    }
                }
            }
        }
    }
}

/** A Home press. [alreadyHome] is false when it brings the launcher back from an app. */
data class HomeIntent(val id: Int, val alreadyHome: Boolean)

// Spacing of the app area, from the Home artboard on the design canvas.
/** Below the status bar, above the widget (or the first row). */
private val GRID_TOP = 32.dp
/** Below the last row, above the search button. */
private val GRID_BOTTOM = 32.dp
/** Extra space between the widget and the first row (the widget box already has 8 dp inside). */
private val WIDGET_GAP = 20.dp
/** The row with the search button or page dots, between the pages and the dock. */
private val INDICATOR_H = 44.dp
