package dev.glass.launcher

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.ceil
import kotlin.math.max

/** One app that offers widgets, for the widget gallery. */
class WidgetApp(val packageName: String, val label: String, val icon: ImageBitmap?, val providers: List<AppWidgetProviderInfo>)

/**
 * Hosts Android app widgets on the home screen (AppWidgetHost). Ids are allocated here, bound to a
 * provider (Android may ask the user first), and kept in [WidgetStore] as [HomeWidget.appWidgetId].
 */
class AppWidgets(private val context: Context) {
    val manager: AppWidgetManager = AppWidgetManager.getInstance(context)
    val host = AppWidgetHost(context, HOST_ID)
    private val views = HashMap<Int, AppWidgetHostView>()

    fun startListening() = runCatching { host.startListening() }
    fun stopListening() = runCatching { host.stopListening() }

    /** Every app with widgets, by name; the launcher's own package left out. */
    fun apps(): List<WidgetApp> {
        val pm = context.packageManager
        return manager.installedProviders
            .filter { it.provider.packageName != context.packageName }
            .groupBy { it.provider.packageName }
            .map { (pkg, list) ->
                val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                val icon = runCatching { pm.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()
                WidgetApp(pkg, label, icon, list)
            }
            .sortedWith(compareBy(java.text.Collator.getInstance()) { it.label })
    }

    fun label(info: AppWidgetProviderInfo): String = runCatching { info.loadLabel(context.packageManager) }.getOrNull() ?: ""

    fun preview(info: AppWidgetProviderInfo): Drawable? =
        runCatching { info.loadPreviewImage(context, context.resources.displayMetrics.densityDpi) }.getOrNull()
            ?: runCatching { info.loadIcon(context, context.resources.displayMetrics.densityDpi) }.getOrNull()

    /** Cells the app asks for, rounded into the launcher's sizes: up to 2×2 small, 2 rows medium, else large. */
    fun sizeFor(info: AppWidgetProviderInfo): WidgetSize {
        val dm = context.resources.displayMetrics
        fun cells(px: Int) = max(1, ceil((px / dm.density + 30f) / 70f).toInt())
        val w = if (Build.VERSION.SDK_INT >= 31 && info.targetCellWidth > 0) info.targetCellWidth else cells(info.minWidth)
        val h = if (Build.VERSION.SDK_INT >= 31 && info.targetCellHeight > 0) info.targetCellHeight else cells(info.minHeight)
        return when {
            h >= 3 -> WidgetSize.L
            w <= 2 -> WidgetSize.S
            else -> WidgetSize.M
        }
    }

    fun info(id: Int): AppWidgetProviderInfo? = runCatching { manager.getAppWidgetInfo(id) }.getOrNull()

    fun allocate(): Int = host.allocateAppWidgetId()

    fun bindIfAllowed(id: Int, info: AppWidgetProviderInfo): Boolean =
        runCatching { manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) }.getOrDefault(false)

    fun delete(id: Int) {
        views.remove(id)
        runCatching { host.deleteAppWidgetId(id) }
    }

    /** Ids this host still holds that no widget on the home screen uses (removed, or an add given up). */
    fun deleteUnused(used: Set<Int>) {
        if (Build.VERSION.SDK_INT < 26) return
        runCatching { host.appWidgetIds }.getOrNull()?.forEach { if (it !in used) delete(it) }
    }

    /** The live view of a bound widget, reused across recompositions. */
    fun view(id: Int): View? {
        views[id]?.let { return it }
        val info = info(id) ?: return null
        val v = runCatching { host.createView(context.applicationContext, id, info) }.getOrNull() ?: return null
        v.setPadding(0, 0, 0, 0)
        views[id] = v
        return v
    }

    /** Tells the app the size it is shown at, in dp, so it can pick its layout. */
    fun resize(id: Int, widthDp: Float, heightDp: Float) {
        val v = views[id] ?: return
        if (Build.VERSION.SDK_INT >= 31) {
            v.updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp, heightDp)))
        } else {
            @Suppress("DEPRECATION")
            v.updateAppWidgetSize(null, widthDp.toInt(), heightDp.toInt(), widthDp.toInt(), heightDp.toInt())
        }
    }

    companion object {
        const val HOST_ID = 0x61a5
    }
}
