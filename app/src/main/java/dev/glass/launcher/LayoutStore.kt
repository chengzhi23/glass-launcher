package dev.glass.launcher

import android.content.Context
import androidx.compose.runtime.mutableStateOf

/**
 * Where each app sits: grid order, dock, hidden apps, and how often each app is opened
 * (for search suggestions). Keys are flattened component names.
 */
class LayoutStore(context: Context) {
    private val prefs = context.getSharedPreferences("layout", Context.MODE_PRIVATE)

    val order = mutableStateOf(list("order"))
    /** null until the user changes the dock: then the default dock apps are used. */
    val dock = mutableStateOf(if (prefs.contains("dock")) list("dock") else null)
    val hidden = mutableStateOf(list("hidden").toSet())
    val launches = mutableStateOf(
        list("launches").mapNotNull { line ->
            val i = line.lastIndexOf('|')
            if (i <= 0) null else line.substring(0, i) to (line.substring(i + 1).toIntOrNull() ?: 0)
        }.toMap()
    )

    private fun list(key: String): List<String> =
        prefs.getString(key, null)?.split('\n')?.filter { it.isNotEmpty() } ?: emptyList()

    private fun put(key: String, values: Collection<String>) {
        prefs.edit().putString(key, values.joinToString("\n")).apply()
    }

    fun setArrangement(grid: List<String>, dock: List<String>) {
        order.value = grid
        this.dock.value = dock
        put("order", grid)
        put("dock", dock)
    }

    fun setOrder(grid: List<String>) {
        order.value = grid
        put("order", grid)
    }

    fun hide(key: String) {
        hidden.value = hidden.value + key
        put("hidden", hidden.value)
    }

    fun hideAll(keys: Collection<String>) {
        hidden.value = hidden.value + keys
        put("hidden", hidden.value)
    }

    fun unhideAll(keys: Collection<String>) {
        hidden.value = hidden.value - keys.toSet()
        put("hidden", hidden.value)
    }

    fun unhide(key: String) {
        hidden.value = hidden.value - key
        put("hidden", hidden.value)
    }

    fun recordLaunch(key: String) {
        val next = launches.value + (key to ((launches.value[key] ?: 0) + 1))
        launches.value = next
        put("launches", next.map { (k, v) -> "$k|$v" })
    }
}

/** An empty grid slot in the saved order. */
const val HOLE = "_"

/**
 * The grid and dock as shown, from all installed apps plus the saved layout.
 * [grid] has null for an empty slot: removing or hiding an app leaves its place empty, like One UI,
 * instead of shifting every app after it. [slots] is the order to save: saved order plus new apps.
 */
data class Arrangement(val grid: List<AppEntry?>, val dock: List<AppEntry>, val slots: List<String>)

fun arrange(
    all: List<AppEntry>,
    defaultDock: List<String>,
    order: List<String>,
    savedDock: List<String>?,
    hidden: Set<String>,
    dockEnabled: Boolean,
): Arrangement {
    val byKey = all.associateBy { it.key }
    val dockKeys = (savedDock ?: defaultDock).filter { it in byKey && it !in hidden }.take(4)
    // Saved order first (keys of apps since removed stay as empty slots), then apps installed since.
    val saved = order.toSet()
    val slots = order + all.map { it.key }.filter { it !in saved }
    val grid = slots
        .filter { !dockEnabled || it !in dockKeys }
        .map { key -> byKey[key]?.takeIf { key !in hidden } }
        .dropLastWhile { it == null }
    return Arrangement(
        grid = grid,
        dock = if (dockEnabled) dockKeys.mapNotNull { byKey[it] } else emptyList(),
        slots = slots,
    )
}

/**
 * The grid slots split into home pages: page p holds [capacity] (p) slots (fewer rows where widgets
 * sit at the top). The last page may be short.
 */
fun <T> splitPages(slots: List<T>, capacity: (Int) -> Int): List<List<T>> {
    val pages = ArrayList<List<T>>()
    var i = 0
    var p = 0
    while (i < slots.size && p < 1000) {
        val cap = capacity(p).coerceAtLeast(0)
        pages += slots.subList(i, minOf(i + cap, slots.size))
        i += cap
        p++
    }
    return pages
}

/**
 * The saved order with every home page that shows no app and no widget taken out, like iOS.
 * Removed apps leave empty slots so the others stay put, but a page made only of such slots (or of
 * hidden apps) is still a page. Hidden apps on a dropped page keep their place in the order after
 * the kept pages. Returns the new order and the indices of the dropped pages, or null when no page
 * is empty. [inGrid] is false for keys shown in the dock instead of the grid.
 */
fun withoutEmptyPages(
    slots: List<String>,
    capacity: (Int) -> Int,
    hasWidgets: (Int) -> Boolean,
    inGrid: (String) -> Boolean,
    visible: (String) -> Boolean,
    hidden: Set<String>,
): Pair<List<String>, List<Int>>? {
    val pages = splitPages(slots.filter(inGrid), capacity)
    val dropped = pages.indices.filter { i -> !hasWidgets(i) && pages[i].none(visible) }
    if (dropped.isEmpty()) return null
    val kept = pages.filterIndexed { i, _ -> i !in dropped }
    val order = kept.flatten() + dropped.flatMap { pages[it] }.filter { it in hidden } + slots.filterNot(inGrid)
    return order to dropped
}
