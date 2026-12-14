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

    fun hide(key: String) {
        hidden.value = hidden.value + key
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

/** The grid and dock as shown, from all installed apps plus the saved layout. */
data class Arrangement(val grid: List<AppEntry>, val dock: List<AppEntry>)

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
    // Saved order first, then apps installed since, in name order.
    val known = order.filter { it in byKey }
    val fresh = all.map { it.key }.filter { it !in known }
    val gridKeys = (known + fresh).filter { it !in hidden && (!dockEnabled || it !in dockKeys) }
    return Arrangement(
        grid = gridKeys.mapNotNull { byKey[it] },
        dock = if (dockEnabled) dockKeys.mapNotNull { byKey[it] } else emptyList(),
    )
}
