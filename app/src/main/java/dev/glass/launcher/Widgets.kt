package dev.glass.launcher

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject

/** What draws a widget: one of the launcher's own, or an Android app widget. */
enum class WidgetKind { CLOCK, WEATHER, PHOTO, APP }

/**
 * Widget sizes as on iOS, in app cells: small 2×2, medium 4×2 and large 4×4. On a grid with fewer
 * columns or rows than that, a widget takes what there is.
 */
enum class WidgetSize(val cols: Int, val rows: Int, val half: Boolean, val label: String) {
    S(2, 2, true, "Nhỏ"),
    M(4, 2, false, "Vừa"),
    L(4, 4, false, "Lớn");

    fun spanX(gridCols: Int) = minOf(cols, gridCols)
    fun spanY(gridRows: Int) = minOf(rows, gridRows)
}

data class HomeWidget(
    val id: Long,
    val kind: WidgetKind,
    val size: WidgetSize,
    /** Home page it sits on. */
    val page: Int,
    /** The AppWidgetHost id of an [WidgetKind.APP] widget; -1 otherwise. */
    val appWidgetId: Int = -1,
    /** Photo widget: content:// pictures picked by the user, shown in turn. */
    val photos: List<String> = emptyList(),
    /** Top left cell on its page; -1 for a widget saved before widgets could go anywhere (see [placeLegacy]). */
    val col: Int = -1,
    val row: Int = -1,
) {
    val placed get() = col >= 0 && row >= 0

    /** Whether this widget covers cell ([c], [r]) of its page on a [cols] × [rows] grid. */
    fun covers(c: Int, r: Int, cols: Int, rows: Int): Boolean {
        val x = col.coerceIn(0, maxOf(0, cols - size.spanX(cols)))
        val y = row.coerceIn(0, maxOf(0, rows - size.spanY(rows)))
        return c >= x && c < x + size.spanX(cols) && r >= y && r < y + size.spanY(rows)
    }

    fun overlaps(o: HomeWidget, cols: Int, rows: Int): Boolean =
        page == o.page &&
            col < o.col + o.size.spanX(cols) && o.col < col + size.spanX(cols) &&
            row < o.row + o.size.spanY(rows) && o.row < row + size.spanY(rows)
}

/**
 * Widgets saved before they could go anywhere sat at the top of their page in bands: give them
 * the cells they had. Placed widgets are left as they are.
 */
fun placeLegacy(widgets: List<HomeWidget>): List<HomeWidget> {
    if (widgets.all { it.placed }) return widgets
    val out = widgets.toMutableList()
    for (page in widgets.map { it.page }.distinct()) {
        var row = 0
        for (band in bandsOf(widgets.filter { it.page == page && !it.placed })) {
            band.items.forEachIndexed { i, w ->
                val at = out.indexOfFirst { it.id == w.id }
                out[at] = w.copy(col = i * 2, row = row)
            }
            row += band.rows
        }
    }
    return out
}

/**
 * The grid with no app under a widget, on pages of [cols] × [rows] cells ([grid] index =
 * page × cells + row × cols + col). An app under a widget is pushed along to the next free cell,
 * and the apps on the way with it, as far as the first empty cell: the reading order stays.
 */
fun <T : Any> settle(grid: List<T?>, widgets: List<HomeWidget>, cols: Int, rows: Int): List<T?> {
    if (widgets.isEmpty()) return grid
    val per = cols * rows
    val byPage = widgets.groupBy { it.page }
    fun covered(i: Int): Boolean {
        val here = byPage[i / per] ?: return false
        val local = i % per
        return here.any { it.covers(local % cols, local / cols, cols, rows) }
    }
    val out = ArrayList<T?>(grid.size)
    val carried = ArrayDeque<T>()
    var i = 0
    while (i < grid.size || carried.isNotEmpty()) {
        val app = grid.getOrNull(i)
        if (covered(i)) {
            if (app != null) carried.addLast(app)
            out.add(null)
        } else if (carried.isEmpty()) {
            out.add(app)
        } else {
            if (app != null) carried.addLast(app)
            out.add(carried.removeFirst())
        }
        i++
        if (i > grid.size + per * 200) break // cannot happen: every page has a free cell after its widgets
    }
    return out.dropLastWhile { it == null }
}

/** A horizontal strip of widgets: one full-width widget, or up to two small ones side by side. */
class WidgetBand(val rows: Int, val items: List<HomeWidget>)

/** Lays out the widgets of one page in order: two small ones in a row share a band. */
fun bandsOf(widgets: List<HomeWidget>): List<WidgetBand> {
    val bands = ArrayList<WidgetBand>()
    var pendingSmall: HomeWidget? = null
    for (w in widgets) {
        if (w.size.half) {
            val first = pendingSmall
            if (first == null) {
                pendingSmall = w
            } else {
                bands += WidgetBand(w.size.rows, listOf(first, w))
                pendingSmall = null
            }
        } else {
            pendingSmall?.let { bands += WidgetBand(it.size.rows, listOf(it)); pendingSmall = null }
            bands += WidgetBand(w.size.rows, listOf(w))
        }
    }
    pendingSmall?.let { bands += WidgetBand(it.size.rows, listOf(it)) }
    return bands
}

fun rowsOf(widgets: List<HomeWidget>): Int = bandsOf(widgets).sumOf { it.rows }

/** The widgets on the home pages, saved as JSON in SharedPreferences. */
class WidgetStore(context: Context) {
    private val prefs = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)
    val widgets = mutableStateOf(load(context))
    /** The app grid of a page, and the number of home pages; kept up to date by the home screen. */
    var rows = 4
    var cols = 4
    var pageCount = 1

    fun onPage(page: Int): List<HomeWidget> = widgets.value.filter { it.page == page }

    /**
     * Puts [w] in the first spot of [page] (reading order) that no other widget takes; apps there
     * make way. A page without room: the next one, or past the last, a new page. Uses the grid
     * last laid out ([rows] × [cols]).
     */
    fun addOnPage(w: HomeWidget, page: Int): HomeWidget {
        val list = widgets.value
        var p = page.coerceAtLeast(0)
        while (p < 1000) {
            for (r in 0..rows - w.size.spanY(rows)) for (c in 0..cols - w.size.spanX(cols)) {
                val trial = w.copy(page = p, col = c, row = r)
                if (list.none { it.overlaps(trial, cols, rows) }) {
                    save(list + trial)
                    return trial
                }
            }
            p++
        }
        return w
    }

    fun setAll(list: List<HomeWidget>) = save(list)

    fun remove(id: Long): Int {
        val i = widgets.value.indexOfFirst { it.id == id }
        if (i >= 0) save(widgets.value.filterIndexed { n, _ -> n != i })
        return i
    }

    fun restore(w: HomeWidget, index: Int) {
        val list = widgets.value.filter { it.id != w.id }
        save(list.take(index.coerceIn(0, list.size)) + w + list.drop(index.coerceIn(0, list.size)))
    }

    fun update(w: HomeWidget) = save(widgets.value.map { if (it.id == w.id) w else it })

    /** Home pages [dropped] (old indices) went away: widgets on later pages move up with their page. */
    fun pagesDropped(dropped: List<Int>) {
        if (dropped.isEmpty()) return
        save(widgets.value.map { w -> w.copy(page = w.page - dropped.count { it < w.page }) })
    }

    fun newId(): Long = System.currentTimeMillis()

    private fun save(list: List<HomeWidget>) {
        widgets.value = list
        persist(list)
    }

    private fun persist(list: List<HomeWidget>) {
        val arr = JSONArray()
        list.forEach { w ->
            arr.put(
                JSONObject()
                    .put("id", w.id)
                    .put("kind", w.kind.name)
                    .put("size", w.size.name)
                    .put("page", w.page)
                    .put("appWidgetId", w.appWidgetId)
                    .put("photos", JSONArray(w.photos))
                    .put("col", w.col)
                    .put("row", w.row)
            )
        }
        prefs.edit().putString("list", arr.toString()).apply()
    }

    private fun load(context: Context): List<HomeWidget> {
        val raw = prefs.getString("list", null) ?: return migrate(context)
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val kind = WidgetKind.entries.firstOrNull { it.name == o.optString("kind") } ?: return@mapNotNull null
                val size = WidgetSize.entries.firstOrNull { it.name == o.optString("size") } ?: WidgetSize.M
                val photos = o.optJSONArray("photos")?.let { p -> (0 until p.length()).map { p.getString(it) } } ?: emptyList()
                HomeWidget(
                    o.getLong("id"), kind, size, o.optInt("page", 0), o.optInt("appWidgetId", -1), photos,
                    col = o.optInt("col", -1), row = o.optInt("row", -1),
                )
            }
        }.getOrDefault(emptyList())
    }

    /** Before widgets could be added, there was one clock widget, set in Tùy chỉnh › Widget. */
    private fun migrate(context: Context): List<HomeWidget> {
        val old = context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("widget", "CLOCK_DATE")
        val list = if (old == "NONE") emptyList() else listOf(HomeWidget(1L, WidgetKind.CLOCK, WidgetSize.M, 0))
        persist(list)
        return list
    }
}
