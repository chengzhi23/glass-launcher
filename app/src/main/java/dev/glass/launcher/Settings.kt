package dev.glass.launcher

import android.content.Context
import androidx.compose.runtime.mutableStateOf

enum class WidgetStyle { CLOCK_DATE, CLOCK, DATE, NONE }

enum class SwipeDown { SEARCH, NOTIFICATIONS }

/** Everything the user can tune. Ranges live here so the UI and the loader agree. */
data class LauncherSettings(
    val columns: Int = 4,
    /** App rows only (the widget has its own size). 0 = as many as fit. */
    val rows: Int = 0,
    val iconSize: Int = 60,
    val showLabels: Boolean = true,
    val widget: WidgetStyle = WidgetStyle.CLOCK_DATE,
    /** 1 = small, 2 = medium, 3 = large. */
    val widgetSize: Int = 2,
    val dock: Boolean = true,
    val blur: Int = 28,
    val glassOpacity: Int = 14,
    val dim: Int = 12,
    /** Blur of the wallpaper itself on the home screen, in dp. 0 = sharp. */
    val wallBlur: Int = 0,
    val swipeDown: SwipeDown = SwipeDown.SEARCH,
    val entrance: Boolean = true,
    val parallax: Boolean = true,
) {
    companion object {
        val COLUMNS = 3..6
        val ROWS = 3..8
        val ICON_SIZE = 44..72
        val WIDGET_SIZE = 1..3
        val BLUR = 0..48
        val GLASS_OPACITY = 5..40
        val DIM = 0..40
        val WALL_BLUR = 0..40

        /** Widget heights in dp for small / medium / large. */
        val WIDGET_HEIGHTS = intArrayOf(96, 176, 256)
    }
}

/** SharedPreferences: tiny and dependency-free. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val state = mutableStateOf(load())

    private fun load(): LauncherSettings {
        val d = LauncherSettings()
        fun int(key: String, def: Int, range: IntRange) = prefs.getInt(key, def).coerceIn(range)
        return LauncherSettings(
            columns = int("columns", d.columns, LauncherSettings.COLUMNS),
            rows = prefs.getInt("rows", d.rows).let { if (it == 0) 0 else it.coerceIn(LauncherSettings.ROWS) },
            iconSize = int("iconSize", d.iconSize, LauncherSettings.ICON_SIZE),
            showLabels = prefs.getBoolean("showLabels", d.showLabels),
            widget = enumOr(prefs.getString("widget", null), d.widget),
            widgetSize = int("widgetSize", d.widgetSize, LauncherSettings.WIDGET_SIZE),
            dock = prefs.getBoolean("dock", d.dock),
            blur = int("blur", d.blur, LauncherSettings.BLUR),
            glassOpacity = int("glassOpacity", d.glassOpacity, LauncherSettings.GLASS_OPACITY),
            dim = int("dim", d.dim, LauncherSettings.DIM),
            wallBlur = int("wallBlur", d.wallBlur, LauncherSettings.WALL_BLUR),
            swipeDown = enumOr(prefs.getString("swipeDown", null), d.swipeDown),
            entrance = prefs.getBoolean("entrance", d.entrance),
            parallax = prefs.getBoolean("parallax", d.parallax),
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, def: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: def

    fun update(s: LauncherSettings) {
        state.value = s
        prefs.edit()
            .putInt("columns", s.columns)
            .putInt("rows", s.rows)
            .putInt("iconSize", s.iconSize)
            .putBoolean("showLabels", s.showLabels)
            .putString("widget", s.widget.name)
            .putInt("widgetSize", s.widgetSize)
            .putBoolean("dock", s.dock)
            .putInt("blur", s.blur)
            .putInt("glassOpacity", s.glassOpacity)
            .putInt("dim", s.dim)
            .putInt("wallBlur", s.wallBlur)
            .putString("swipeDown", s.swipeDown.name)
            .putBoolean("entrance", s.entrance)
            .putBoolean("parallax", s.parallax)
            .apply()
    }
}
