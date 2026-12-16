package dev.glass.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.Normalizer
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity

/**
 * Vietnamese-friendly folding: "may anh" matches "Máy ảnh", "dong ho" matches "Đồng hồ".
 * One char in, one char out, so a match position maps straight back to the original label.
 */
fun fold(s: String): String = buildString(s.length) {
    for (ch in s) {
        append(
            when (ch) {
                'đ', 'Đ' -> 'd'
                else -> Normalizer.normalize(ch.toString(), Normalizer.Form.NFD).firstOrNull() ?: ch
            }.lowercaseChar()
        )
    }
}

private class Hit(val app: AppEntry, val start: Int, val length: Int, val rank: Int)

private fun search(apps: List<AppEntry>, query: String): List<Hit> {
    val q = fold(query.trim())
    if (q.isEmpty()) return emptyList()
    return apps.mapNotNull { app ->
        val name = fold(app.label)
        val at = name.indexOf(q)
        if (at < 0) return@mapNotNull null
        // Name start, then word start, then anywhere.
        val rank = when {
            at == 0 -> 0
            !name[at - 1].isLetterOrDigit() -> 1
            else -> 2
        }
        Hit(app, at, q.length, rank)
    }.sortedWith(compareBy<Hit> { it.rank }.thenBy { it.app.label.lowercase() })
}

private fun highlighted(hit: Hit): AnnotatedString = buildAnnotatedString {
    val label = hit.app.label
    val end = (hit.start + hit.length).coerceAtMost(label.length)
    append(label.substring(0, hit.start))
    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(label.substring(hit.start, end)) }
    append(label.substring(end))
}

private val Muted = Color.White.copy(alpha = 0.7f)

/**
 * Spotlight-style search. [progress] 0..1 follows the finger while pulling down; content shows
 * once [open]. The blur of the home screen behind is applied by the caller.
 */
@Composable
fun SearchOverlay(
    progress: () -> Float,
    open: Boolean,
    apps: List<AppEntry>,
    suggestions: List<AppEntry>,
    onLaunch: (AppEntry) -> Unit,
    onWebSearch: (String) -> Unit,
    onClose: () -> Unit,
    onPull: (Float) -> Unit,
    onRelease: () -> Unit,
    /** Where the home screen's "Tìm kiếm" button is (root coordinates), or null when it isn't shown. */
    morphFrom: () -> Rect? = { null },
    /** Long press on an app, then drag: carry it to the home screen. Positions in root coordinates. */
    onPickUp: (AppEntry, Offset) -> Unit = { _, _ -> },
    onDragMove: (Offset) -> Unit = {},
    /** The app was let go; cancelled: the gesture was interrupted, nothing moves. */
    onDrop: (cancelled: Boolean) -> Unit = {},
) {
    var query by remember { mutableStateOf("") }
    val barSlot = remember { mutableStateOf<Rect?>(null) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(open) {
        if (open) {
            focus.requestFocus()
            keyboard?.show()
        } else {
            query = ""
            keyboard?.hide()
        }
    }

    val hits = remember(query, apps) { search(apps, query) }

    // Swipe up to go home. On the bar and empty space a plain drag does it; over the results the
    // list scrolls first, and only the swipe left over at its end (or while already closing) closes.
    val pull by rememberUpdatedState(onPull)
    val release by rememberUpdatedState(onRelease)
    val closing = { progress() < 1f }
    fun pullBy(dy: Float) {
        if (dy < 0f && !closing()) keyboard?.hide()
        pull(dy)
    }
    val nested = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || !closing()) return Offset.Zero
                pullBy(available.y)
                return Offset(0f, available.y)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
                pullBy(available.y)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!closing()) return Velocity.Zero
                release()
                return available
            }
        }
    }
    val dragState = rememberDraggableState { pullBy(it) }
    fun launch(app: AppEntry) {
        keyboard?.hide()
        onLaunch(app)
    }

    // Long press an app, then drag it out: the search screen fades away and the home screen takes
    // the icon. The gesture stays here (this overlay stays composed until the drop), so the finger
    // is tracked from where it went down by adding up the moves.
    val pickUp by rememberUpdatedState(onPickUp)
    val dragMove by rememberUpdatedState(onDragMove)
    val drop by rememberUpdatedState(onDrop)
    @Composable
    fun Modifier.carry(app: AppEntry): Modifier {
        val origin = remember { mutableStateOf(Offset.Zero) }
        return this
            .onGloballyPositioned { origin.value = it.positionInRoot() }
            .pointerInput(app.key) {
                var at = Offset.Zero
                detectDragGesturesAfterLongPress(
                    onDragStart = { p ->
                        keyboard?.hide()
                        at = origin.value + p
                        pickUp(app, at)
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        at += amount
                        dragMove(at)
                    },
                    onDragEnd = { drop(false) },
                    onDragCancel = { drop(true) },
                )
            }
    }

    Box(
        Modifier
            .fillMaxSize()
            // Read in the draw phase: no recomposition per frame while pulling.
            .nestedScroll(nested)
            .draggable(dragState, Orientation.Vertical, enabled = open, onDragStopped = { release() })
            .drawBehind { drawRect(Color(0xFF080C1C).copy(alpha = 0.42f * progress().coerceIn(0f, 1f))) }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                // Keyboard up: the bar sits on it. Keyboard down: above the navigation bar.
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
        ) {
            if (open) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .graphicsLayer {
                            val p = progress().coerceIn(0f, 1f)
                            alpha = p
                            translationY = -60.dp.toPx() * (1f - p)
                        }
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(top = 20.dp, bottom = 12.dp),
                ) {
                    if (query.isBlank()) {
                        SectionLabel("GỢI Ý")
                        suggestions.chunked(4).forEach { row ->
                            Row(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                                row.forEach { app ->
                                    Column(
                                        Modifier
                                            .weight(1f)
                                            .carry(app)
                                            .clickable(role = Role.Button, onClickLabel = app.label) { launch(app) },
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Image(app.icon, contentDescription = null, modifier = Modifier.size(56.dp))
                                        Spacer(Modifier.height(7.dp))
                                        BasicText(
                                            app.label,
                                            style = TextStyle(Color.White, 12.sp, FontWeight.Medium),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    } else {
                        val top = hits.firstOrNull()
                        if (top != null) {
                            SectionLabel("KẾT QUẢ HÀNG ĐẦU")
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(20.dp))
                                    .carry(top.app)
                                    .clickable(role = Role.Button) { launch(top.app) }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Image(top.app.icon, contentDescription = null, modifier = Modifier.size(56.dp))
                                Column(Modifier.weight(1f)) {
                                    BasicText(highlighted(top), style = TextStyle(Color.White, 18.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    BasicText("Ứng dụng · Enter để mở", style = TextStyle(Color.White.copy(alpha = 0.65f), 13.sp))
                                }
                                Box(
                                    Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.2f)).padding(horizontal = 16.dp, vertical = 8.dp)
                                ) { BasicText("Mở", style = TextStyle(Color.White, 14.sp, FontWeight.SemiBold)) }
                            }
                        }
                        if (hits.size > 1) {
                            SectionLabel("ỨNG DỤNG", Modifier.padding(top = 20.dp))
                            hits.drop(1).take(12).forEach { hit ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .carry(hit.app)
                                        .clickable(role = Role.Button) { launch(hit.app) },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    Image(hit.app.icon, contentDescription = null, modifier = Modifier.size(40.dp))
                                    BasicText(highlighted(hit), style = TextStyle(Color.White, 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
                            }
                        }
                        if (hits.isEmpty()) {
                            BasicText(
                                "Không có app nào khớp “${query.trim()}”.",
                                modifier = Modifier.padding(vertical = 8.dp),
                                style = TextStyle(Color.White.copy(alpha = 0.75f), 15.sp),
                            )
                        }
                        Row(
                            Modifier
                                .padding(top = 12.dp)
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = 0.10f))
                                .clickable(role = Role.Button) { keyboard?.hide(); onWebSearch(query.trim()) }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            StrokeIcon(Glyph.GLOBE, 22.dp, width = 1.7f)
                            BasicText("Tìm “${query.trim()}” trên web", style = TextStyle(Color.White, 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            // Like iOS: the bar sits at the bottom, right on top of the keyboard. It grows out of the
            // home screen's "Tìm kiếm" button and shrinks back into it on close; with no button to
            // grow from (page dots showing), it rises and fades in instead.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
                    .graphicsLayer {
                        if (morphFrom() == null) {
                            val p = progress().coerceIn(0f, 1f)
                            alpha = p
                            translationY = 36.dp.toPx() * (1f - p)
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .onGloballyPositioned { barSlot.value = it.boundsInRoot() }
                ) {
                    Box(
                        Modifier
                            // Read in the layout phase: no recomposition per frame.
                            .layout { measurable, constraints ->
                                val w = constraints.maxWidth
                                val h = constraints.maxHeight
                                val from = morphFrom()
                                val to = barSlot.value
                                val placeable: androidx.compose.ui.layout.Placeable
                                var x = 0
                                var y = 0
                                if (from == null || to == null) {
                                    placeable = measurable.measure(Constraints.fixed(w, h))
                                } else {
                                    val p = morphEase(progress().coerceIn(0f, 1f))
                                    val mw = mix(from.width, w.toFloat(), p).toInt().coerceAtLeast(1)
                                    val mh = mix(from.height, h.toFloat(), p).toInt().coerceAtLeast(1)
                                    x = mix(from.left - to.left, 0f, p).toInt()
                                    y = mix(from.top - to.top, 0f, p).toInt()
                                    placeable = measurable.measure(Constraints.fixed(mw, mh))
                                }
                                layout(w, h) { placeable.place(x, y) }
                            }
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.16f))
                            .border(1.dp, Color.White.copy(alpha = 0.26f), RoundedCornerShape(50)),
                    ) {
                        // The button's own label, fading out as it grows.
                        Row(
                            Modifier
                                .align(Alignment.Center)
                                .graphicsLayer {
                                    alpha = if (morphFrom() == null) 0f else (1f - 2.5f * progress()).coerceIn(0f, 1f)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            StrokeIcon(Glyph.SEARCH, 14.dp, width = 2.4f)
                            BasicText("Tìm kiếm", style = TextStyle(Color.White, 13.sp, FontWeight.SemiBold), maxLines = 1, softWrap = false)
                        }
                Row(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                        .graphicsLayer {
                            alpha = if (morphFrom() == null) 1f else ((progress() - 0.35f) / 0.65f).coerceIn(0f, 1f)
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StrokeIcon(Glyph.SEARCH, 20.dp, Muted, 2f)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) BasicText("Tìm kiếm", style = TextStyle(Color.White.copy(alpha = 0.6f), 17.sp))
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            enabled = open,
                            textStyle = TextStyle(Color.White, 17.sp),
                            cursorBrush = SolidColor(Color.White),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                val top = hits.firstOrNull()
                                if (top != null) launch(top.app) else if (query.isNotBlank()) onWebSearch(query.trim())
                            }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focus)
                                .semantics { contentDescription = "Tìm app" },
                        )
                    }
                }
                    }
                }
                Box(
                    Modifier
                        .heightIn(min = 48.dp)
                        .graphicsLayer { alpha = progress().coerceIn(0f, 1f) }
                        .clickable(enabled = open, role = Role.Button, onClick = onClose)
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("Hủy", style = TextStyle(Color.White, 16.sp, FontWeight.Medium))
                }
            }
        }
    }
}

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Ease-out with a touch of settle, so the button-to-bar growth feels springy like iOS. */
private val morphEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private fun morphEase(t: Float) = morphEasing.transform(t)

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    BasicText(
        text,
        modifier = modifier.padding(bottom = 12.dp),
        style = TextStyle(Muted, 13.sp, FontWeight.SemiBold, letterSpacing = 0.6.sp),
    )
}
