package dev.glass.launcher

import android.content.pm.ApplicationInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.util.lerp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One tile in the app library: a name and its apps, most used first. */
private class AppGroup(val name: String, val apps: List<AppEntry>)

/**
 * Groups like the iOS App Library: "Gợi ý" (most opened) and "Mới thêm" (newest installs) on top,
 * then the category each app declares to Android. System apps that declare none are tools
 * (clock, calculator, settings…), so they go to "Tiện ích"; other apps without one go to "Khác".
 */
private fun groupApps(apps: List<AppEntry>, launches: Map<String, Int>): List<AppGroup> {
    val byUse = compareByDescending<AppEntry> { launches[it.key] ?: 0 }
    val out = mutableListOf<AppGroup>()
    val used = apps.filter { (launches[it.key] ?: 0) > 0 }.sortedWith(byUse).take(4)
    if (used.isNotEmpty()) out += AppGroup("Gợi ý", used)
    val fresh = apps.filter { !it.system && it.installed > 0 }.sortedByDescending { it.installed }.take(4)
    if (fresh.isNotEmpty()) out += AppGroup("Mới thêm", fresh)

    fun groupOf(a: AppEntry): String = when (a.category) {
        ApplicationInfo.CATEGORY_SOCIAL -> "Mạng xã hội"
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Năng suất"
        ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO -> "Giải trí"
        ApplicationInfo.CATEGORY_IMAGE -> "Ảnh & Video"
        ApplicationInfo.CATEGORY_NEWS -> "Tin tức & Đọc"
        ApplicationInfo.CATEGORY_MAPS -> "Bản đồ & Du lịch"
        ApplicationInfo.CATEGORY_GAME -> "Trò chơi"
        ApplicationInfo.CATEGORY_ACCESSIBILITY -> "Tiện ích"
        else -> if (a.system) "Tiện ích" else "Khác"
    }
    val order = listOf(
        "Mạng xã hội", "Tiện ích", "Năng suất", "Giải trí", "Ảnh & Video",
        "Tin tức & Đọc", "Bản đồ & Du lịch", "Trò chơi", "Khác",
    )
    val grouped = apps.groupBy(::groupOf)
    order.forEach { name ->
        grouped[name]?.takeIf { it.isNotEmpty() }?.let { out += AppGroup(name, it.sortedWith(byUse)) }
    }
    return out
}

/**
 * Long press an app, then drag it out to the home screen. The gesture stays with this element,
 * so the finger is tracked from where it went down by adding up the moves (root coordinates).
 */
@Composable
fun Modifier.carryApp(
    app: AppEntry,
    onPickUp: (AppEntry, Offset) -> Unit,
    onMove: (Offset) -> Unit,
    onDrop: (cancelled: Boolean) -> Unit,
): Modifier {
    // Only the coordinates are kept: the root position is worked out when a drag starts,
    // not on every frame the library slides or scrolls.
    val coords = remember { Coords() }
    val pickUp by rememberUpdatedState(onPickUp)
    val move by rememberUpdatedState(onMove)
    val drop by rememberUpdatedState(onDrop)
    return this
        .onPlaced { coords.c = it }
        .pointerInput(app.key) {
            var at = Offset.Zero
            detectDragGesturesAfterLongPress(
                onDragStart = { p -> at = coords.root() + p; pickUp(app, at) },
                onDrag = { change, amount -> change.consume(); at += amount; move(at) },
                onDragEnd = { drop(false) },
                onDragCancel = { drop(true) },
            )
        }
}

/** Where a composable sits, kept without state: read only when needed (a drag, an opening group). */
private class Coords(var c: LayoutCoordinates? = null) {
    fun root(): Offset = c?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero
    fun bounds(): Rect? = c?.takeIf { it.isAttached }?.boundsInRoot()
}

private val Soft = Color.White.copy(alpha = 0.75f)
private val LabelText = TextStyle(Color.White, 13.sp, FontWeight.Medium)

/**
 * The App Library, past the last home page. [progress] 0..1 is how far it has slid in: the content
 * comes from the right, the blurred backdrop fades in. Swiping right hands the drag back to the
 * pager through [onSwipe] / [onSwipeEnd].
 */
@Composable
fun AppLibrary(
    progress: () -> Float,
    apps: List<AppEntry>,
    launches: Map<String, Int>,
    onLaunch: (AppEntry) -> Unit,
    onSwipe: (Float) -> Unit,
    onSwipeEnd: (Float) -> Unit,
    onPickUp: (AppEntry, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDrop: (cancelled: Boolean) -> Unit,
) {
    val groups = remember(apps, launches) { groupApps(apps, launches) }
    val launchNow by rememberUpdatedState(onLaunch)
    val pickUpNow by rememberUpdatedState(onPickUp)
    val moveNow by rememberUpdatedState(onDragMove)
    val dropNow by rememberUpdatedState(onDrop)
    var expanded by remember { mutableStateOf<AppGroup?>(null) }
    // Opening a group zooms its sheet out of the tile (and back in on close), like iOS.
    val tiles = remember { mutableMapOf<String, Coords>() }
    val zoom = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    fun expand(g: AppGroup) {
        expanded = g
        scope.launch { zoom.snapTo(0f); zoom.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 420f)) }
    }
    fun collapse() {
        scope.launch {
            zoom.animateTo(0f, tween(260))
            expanded = null
        }
    }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val field = remember { FocusRequester() }
    // The A–Z list opens with the keyboard up, however it was opened (tap or swipe down), like search.
    LaunchedEffect(searching) {
        if (searching) {
            field.requestFocus()
            keyboard?.show()
        }
    }
    val layer = LocalWallpaper.current
    val glass = LocalGlassStyle.current

    fun stopSearch() {
        searching = false
        query = ""
        focus.clearFocus()
        keyboard?.hide()
    }
    // Picking an app up must not remove what holds the gesture (the sheet, the list): the library
    // just slides away (progress drops to 0) and is reset when it leaves after the drop.
    val pickUp: (AppEntry, Offset) -> Unit = remember { { app, p -> keyboard?.hide(); pickUpNow(app, p) } }
    val launch: (AppEntry) -> Unit = remember { { launchNow(it) } }
    val dragMove: (Offset) -> Unit = remember { { moveNow(it) } }
    val drop: (Boolean) -> Unit = remember { { c -> dropNow(c) } }
    val expandFn: (AppGroup) -> Unit = remember { { expand(it) } }
    val onTile: (String, LayoutCoordinates) -> Unit = remember { { key, c -> tiles.getOrPut(key) { Coords() }.c = c } }
    val pullOpen: () -> Unit = remember { { searching = true } }

    BackHandler(enabled = expanded != null || searching) {
        if (expanded != null) collapse() else stopSearch()
    }

    val swipe = rememberDraggableState { onSwipe(it) }
    Box(
        Modifier
            .fillMaxSize()
            .draggable(swipe, Orientation.Horizontal, onDragStopped = { v -> onSwipeEnd(v) })
    ) {
        // Backdrop: the pre-blurred wallpaper, fading in (it does not slide).
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress().coerceIn(0f, 1f) }
                .drawBehind {
                    if (layer != null) drawWallpaper(layer, Offset.Zero, glass.blurred ?: layer.bitmap)
                    drawRect(Color(0xFF080C1C).copy(alpha = if (glass.blurred != null) 0.30f else 0.55f))
                }
        )

        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = size.width * (1f - progress().coerceIn(0f, 1f)) }
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            // The search bar: tap it (or swipe down on the groups) for every app, A to Z.
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 10.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                        .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(50))
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StrokeIcon(Glyph.SEARCH, 18.dp, Soft, 2.2f)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) BasicText("Thư viện ứng dụng", style = TextStyle(Soft, 16.sp))
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(Color.White, 16.sp),
                            cursorBrush = SolidColor(Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(field)
                                .onFocusChanged { if (it.isFocused) { searching = true; expanded = null } }
                                .semantics { contentDescription = "Tìm trong Thư viện ứng dụng" },
                        )
                    }
                }
                if (searching) {
                    Box(
                        Modifier
                            .heightIn(min = 44.dp)
                            .clickable(role = Role.Button) { stopSearch() }
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) { BasicText("Hủy", style = TextStyle(Color.White, 16.sp, FontWeight.Medium)) }
                }
            }

            if (searching) {
                AllApps(apps, query, onLaunch = { keyboard?.hide(); launch(it) }, pickUp, dragMove, drop)
            } else {
                Groups(
                    groups,
                    onLaunch = launch,
                    onExpand = expandFn,
                    onTile = onTile,
                    openName = expanded?.name,
                    onPullOpen = pullOpen,
                    pickUp = pickUp,
                    onDragMove = dragMove,
                    onDrop = drop,
                )
            }
        }

        expanded?.let { g ->
            ExpandedGroup(g, tiles, { zoom.value }, progress, onClose = ::collapse, onLaunch = launch, pickUp, dragMove, drop)
        }
    }
}

@Composable
private fun Groups(
    groups: List<AppGroup>,
    onLaunch: (AppEntry) -> Unit,
    onExpand: (AppGroup) -> Unit,
    onTile: (String, LayoutCoordinates) -> Unit,
    openName: String?,
    onPullOpen: () -> Unit,
    pickUp: (AppEntry, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDrop: (cancelled: Boolean) -> Unit,
) {
    // Swipe down while at the top: the groups follow the finger, past ~70 dp the A–Z list opens.
    val pull = remember { mutableFloatStateOf(0f) }
    val open by rememberUpdatedState(onPullOpen)
    val nested = remember {
        object : NestedScrollConnection {
            // Pulled down and now going back up: undo the pull before the groups scroll.
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y >= 0f || pull.floatValue <= 0f) return Offset.Zero
                val used = maxOf(available.y, -pull.floatValue)
                pull.floatValue += used
                return Offset(0f, used)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (available.y > 0f || pull.floatValue > 0f) {
                    pull.floatValue = (pull.floatValue + available.y).coerceAtLeast(0f)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val trigger = pull.floatValue
                pull.floatValue = 0f
                return if (trigger > 0f) {
                    if (trigger > PULL_OPEN_PX) open()
                    available
                } else Velocity.Zero
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tileW = (maxWidth - 40.dp - 20.dp) / 2
        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = pull.floatValue
                    translationY = p * 0.5f
                    alpha = 1f - (p / (PULL_OPEN_PX * 2f)).coerceIn(0f, 0.5f)
                }
                .nestedScroll(nested)
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            groups.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    row.forEach { g -> GroupTile(g, tileW, g.name == openName, onLaunch, onExpand, onTile, pickUp, onDragMove, onDrop) }
                }
            }
        }
    }
}

/** Past this pull (px) the A–Z list opens. */
private const val PULL_OPEN_PX = 180f

@Composable
private fun GroupTile(
    g: AppGroup,
    tileW: Dp,
    /** This group is open: its icons have flown out, so the tile shows none. */
    hidden: Boolean,
    onLaunch: (AppEntry) -> Unit,
    onExpand: (AppGroup) -> Unit,
    onTile: (String, LayoutCoordinates) -> Unit,
    pickUp: (AppEntry, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDrop: (cancelled: Boolean) -> Unit,
) {
    val pad = 14.dp
    val gap = 11.dp
    val big = (tileW - pad * 2 - gap) / 2
    val smallGap = 6.dp
    val small = (big - smallGap) / 2
    // Four apps or fewer: four big icons. More: three big, the fourth corner shows the rest small.
    val more = g.apps.size > 4
    val bigApps = if (more) g.apps.take(3) else g.apps.take(4)

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Glass(RoundedCornerShape(34.dp), Modifier.size(tileW)) {
            Column(
                Modifier.graphicsLayer { alpha = if (hidden) 0f else 1f }.padding(pad),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                (0 until 2).forEach { r ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        (0 until 2).forEach { c ->
                            val i = r * 2 + c
                            val app = bigApps.getOrNull(i)
                            when {
                                app != null -> Image(
                                    app.icon,
                                    contentDescription = app.label,
                                    modifier = Modifier
                                        .size(big)
                                        .onPlaced { onTile("${g.name}#$i", it) }
                                        .carryApp(app, pickUp, onDragMove, onDrop)
                                        .clickable(role = Role.Button) { onLaunch(app) },
                                )
                                i == 3 && more -> Column(
                                    Modifier
                                        .size(big)
                                        .clickable(role = Role.Button, onClickLabel = g.name) { onExpand(g) },
                                    verticalArrangement = Arrangement.spacedBy(smallGap),
                                ) {
                                    (0 until 4).chunked(2).forEach { pair ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(smallGap)) {
                                            pair.forEach { k ->
                                                val app = g.apps.getOrNull(3 + k) ?: return@forEach
                                                Image(
                                                    app.icon,
                                                    contentDescription = null,
                                                    modifier = Modifier
                                                        .size(small)
                                                        .onPlaced { onTile("${g.name}#${3 + k}", it) },
                                                )
                                            }
                                        }
                                    }
                                }
                                else -> Spacer(Modifier.size(big))
                            }
                        }
                    }
                }
            }
        }
        BasicText(
            g.name,
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
            ) { onExpand(g) },
            style = LabelText.copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.4f), Offset(0f, 1f), 3f)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Every app A to Z with letter headings, filtered by the query (accents ignored). */
@Composable
private fun AllApps(
    apps: List<AppEntry>,
    query: String,
    onLaunch: (AppEntry) -> Unit,
    pickUp: (AppEntry, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDrop: (cancelled: Boolean) -> Unit,
) {
    val folded = remember(apps) { apps.associate { it.key to fold(it.label) } }
    val q = fold(query.trim())
    val shown = remember(apps, q) { apps.filter { q.isEmpty() || folded[it.key].orEmpty().contains(q) } }
    LazyColumn(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .padding(horizontal = 20.dp),
    ) {
        if (shown.isEmpty()) {
            item {
                BasicText(
                    "Không có app nào khớp “${query.trim()}”.",
                    modifier = Modifier.padding(vertical = 16.dp),
                    style = TextStyle(Soft, 15.sp),
                )
            }
        }
        items(shown.size, key = { shown[it].key }) { i ->
            val app = shown[i]
            val letter = folded[app.key]?.firstOrNull()?.uppercaseChar() ?: '#'
            val prev = shown.getOrNull(i - 1)?.let { folded[it.key]?.firstOrNull()?.uppercaseChar() }
            Column {
                if (letter != prev) {
                    BasicText(
                        letter.toString(),
                        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
                        style = TextStyle(Soft, 13.sp, FontWeight.Bold),
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .carryApp(app, pickUp, onDragMove, onDrop)
                        .clickable(role = Role.Button) { onLaunch(app) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Image(app.icon, contentDescription = null, modifier = Modifier.size(40.dp))
                    BasicText(app.label, style = TextStyle(Color.White, 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
            }
        }
    }
}

/**
 * A group opened up, like iOS: no panel, just its apps over a deeper blur with the name above.
 * Each app flies out of where it sat in the tile ([sources], root coordinates, keyed "group#index")
 * and back into it on close; apps the tile had no room for grow out of its corner.
 * Tap any empty spot, or Back, to close.
 */
@Composable
private fun ExpandedGroup(
    g: AppGroup,
    sources: Map<String, Coords>,
    zoom: () -> Float,
    progress: () -> Float,
    onClose: () -> Unit,
    onLaunch: (AppEntry) -> Unit,
    pickUp: (AppEntry, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDrop: (cancelled: Boolean) -> Unit,
) {
    val layer = LocalWallpaper.current
    val glass = LocalGlassStyle.current
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = progress().coerceIn(0f, 1f) }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)
    ) {
        // The deeper blur fades in over the library.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = zoom().coerceIn(0f, 1f) }
                .drawBehind {
                    if (layer != null) drawWallpaper(layer, Offset.Zero, glass.blurred ?: layer.bitmap)
                    drawRect(Color(0xFF080C1C).copy(alpha = if (glass.blurred != null) 0.25f else 0.55f))
                }
        )
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.navigationBars)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 24.dp),
            ) {
                BasicText(
                    g.name,
                    modifier = Modifier
                        .padding(start = 10.dp, bottom = 22.dp)
                        .graphicsLayer { alpha = zoom().coerceIn(0f, 1f) },
                    style = TextStyle(Color.White, 32.sp, FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    g.apps.chunked(4).forEachIndexed { r, row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEachIndexed { c, app ->
                                FlyingApp(
                                    app,
                                    source = sources["${g.name}#${r * 4 + c}"],
                                    corner = sources["${g.name}#6"] ?: sources["${g.name}#3"],
                                    zoom = zoom,
                                    modifier = Modifier
                                        .weight(1f)
                                        .carryApp(app, pickUp, onDragMove, onDrop)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.Button,
                                            onClickLabel = app.label,
                                        ) { onLaunch(app) },
                                )
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

/** One app in an opened group, flying between its spot in the tile ([source]) and the grid. */
@Composable
private fun FlyingApp(app: AppEntry, source: Coords?, corner: Coords?, zoom: () -> Float, modifier: Modifier) {
    val target = remember { mutableStateOf<Rect?>(null) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Image(
            app.icon,
            contentDescription = null,
            modifier = Modifier
                // Measured before the layer below, so this is where the icon rests, not where it flies.
                .onGloballyPositioned { target.value = it.boundsInRoot() }
                .graphicsLayer {
                    val p = zoom()
                    val to = target.value
                    // Only read while flying (zoom is animating), so this runs during the animation alone.
                    val from = if (p < 1f) (source ?: corner)?.bounds() else null
                    if (to != null && from != null && to.width > 0f) {
                        val sc = lerp(from.width / to.width, 1f, p)
                        scaleX = sc
                        scaleY = sc
                        translationX = (from.center.x - to.center.x) * (1f - p)
                        translationY = (from.center.y - to.center.y) * (1f - p)
                    }
                    // Apps the tile showed are already on screen; the rest fade in.
                    alpha = if (source != null) 1f else p.coerceIn(0f, 1f)
                }
                .size(62.dp),
        )
        Spacer(Modifier.height(7.dp))
        BasicText(
            app.label,
            modifier = Modifier
                .width(80.dp)
                .graphicsLayer { alpha = ((zoom() - 0.4f) / 0.6f).coerceIn(0f, 1f) },
            style = TextStyle(Color.White, 12.sp, FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
