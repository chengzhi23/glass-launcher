package dev.glass.launcher

import android.app.Activity
import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.provider.MediaStore
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator

class AppEntry(
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    val icon: ImageBitmap,
    /** System apps can be hidden but not uninstalled. */
    val system: Boolean,
    /** ApplicationInfo.category (CATEGORY_GAME, CATEGORY_SOCIAL, …), or CATEGORY_UNDEFINED. */
    val category: Int = ApplicationInfo.CATEGORY_UNDEFINED,
    /** When the app was first installed (ms), for "Mới thêm" in the app library. */
    val installed: Long = 0L,
) {
    val key: String = component.flattenToString()
    val packageName: String get() = component.packageName
}

class AppRepository(private val context: Context, private val scope: CoroutineScope) {
    /** Every launchable app, sorted by name. */
    val all = mutableStateOf<List<AppEntry>>(emptyList())
    /** Default phone / messages / browser / camera, used until the user arranges the dock. */
    val defaultDock = mutableStateOf<List<String>>(emptyList())
    /** The first list has arrived (an empty [all] before that means "not yet", not "no apps"). */
    val loaded = mutableStateOf(false)

    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private var job: Job? = null

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = reload()
        override fun onPackageAdded(packageName: String, user: UserHandle) = reload()
        override fun onPackageChanged(packageName: String, user: UserHandle) = reload()
        override fun onPackagesAvailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = reload()
        override fun onPackagesUnavailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = reload()
    }

    init {
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        reload()
    }

    fun reload() {
        job?.cancel()
        job = scope.launch {
            val (apps, dock) = withContext(Dispatchers.Default) { query() }
            all.value = apps
            defaultDock.value = dock
            loaded.value = true
        }
    }

    private fun query(): Pair<List<AppEntry>, List<String>> {
        val metrics = context.resources.displayMetrics
        val iconPx = (metrics.density * 60).toInt()
        val collator = Collator.getInstance()

        val all = launcherApps.getActivityList(null, Process.myUserHandle())
            .filter { it.componentName.packageName != context.packageName }
            .map { info ->
                AppEntry(
                    label = info.label.toString(),
                    component = info.componentName,
                    user = info.user,
                    icon = IconShaper.shape(info.getIcon(metrics.densityDpi), iconPx),
                    system = info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                    category = info.applicationInfo.category,
                    installed = info.firstInstallTime,
                )
            }
            .sortedWith(compareBy(collator) { it.label })

        val dock = dockPackages()
            .mapNotNull { pkg -> all.firstOrNull { it.packageName == pkg }?.key }
            .distinct()
            .take(4)
        return all to dock
    }

    /** Default phone, messages, browser and camera apps, like the iOS dock. */
    private fun dockPackages(): List<String> {
        val pm = context.packageManager
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, Uri.parse("http://www.example.com"))
                .addCategory(Intent.CATEGORY_BROWSABLE),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
        )
        return intents.mapNotNull { intent ->
            @Suppress("DEPRECATION")
            val default = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
            // "android" is the chooser: no default set, take the first match.
            if (default != null && default != "android") {
                default
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0).firstOrNull()?.activityInfo?.packageName
            }
        }
    }

    /** System uninstall dialog; the package callback refreshes the list afterwards. */
    fun uninstall(activity: Activity, app: AppEntry) {
        try {
            activity.startActivity(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.packageName, null)))
        } catch (e: Exception) {
            // No uninstaller available.
        }
    }

    fun launch(activity: Activity, app: AppEntry, bounds: Rect) {
        // The app window grows out of the icon.
        val options = ActivityOptions.makeScaleUpAnimation(
            activity.window.decorView, bounds.left, bounds.top, bounds.width(), bounds.height()
        ).toBundle()
        try {
            launcherApps.startMainActivity(app.component, app.user, bounds, options)
        } catch (e: Exception) {
            // Uninstalled or disabled since the list was built.
            reload()
        }
    }

    fun release() {
        launcherApps.unregisterCallback(callback)
    }
}
