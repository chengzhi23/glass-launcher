package dev.glass.launcher

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.SearchManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.Settings as SystemSettings
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var apps: AppRepository
    private lateinit var wallpaper: WallpaperStore
    private lateinit var settings: SettingsStore
    private lateinit var layout: LayoutStore
    private lateinit var tilt: TiltSensor
    private lateinit var entrance: EntranceController
    private lateinit var widgets: WidgetStore
    private lateinit var appWidgets: AppWidgets
    private lateinit var weather: WeatherRepository

    /** An app widget between "Thêm widget" and landing on the home screen (permission, setup screen). */
    private class PendingWidget(val id: Int, val info: AppWidgetProviderInfo, val size: WidgetSize, val page: Int)
    private var pendingWidget: PendingWidget? = null

    /** Photos being picked: for a new widget (size and page), or for one already on the home screen. */
    private var pendingPhotos: Pair<WidgetSize, Int>? = null
    private var repickFor: HomeWidget? = null
    private val homeIntent = mutableStateOf(HomeIntent(0, alreadyHome = false))
    private var resumed = false
    /** This copy only handed over to the home screen and closed: nothing was set up. */
    private var redirected = false

    private val pickWallpaper =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) wallpaper.setFrom(uri)
        }

    private val bindWidget =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val p = pendingWidget ?: return@registerForActivityResult
            if (result.resultCode == Activity.RESULT_OK) configureOrPlace(p) else giveUp(p)
        }

    private val pickPhotos =
        registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PHOTOS)) { uris ->
            val forNew = pendingPhotos
            val forOld = repickFor
            pendingPhotos = null
            repickFor = null
            if (uris.isEmpty()) return@registerForActivityResult
            // Keep reading them after a restart.
            uris.forEach { runCatching { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
            val photos = uris.map { it.toString() }
            when {
                forOld != null -> widgets.update(forOld.copy(photos = photos))
                forNew != null -> widgets.addOnPage(
                    HomeWidget(widgets.newId(), WidgetKind.PHOTO, forNew.first, forNew.second, photos = photos),
                    forNew.second,
                )
            }
        }

    private val askLocation =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            weather.allowed.value = granted
            if (granted) lifecycleScope.launch { weather.refresh(force = true) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (redirectToHome()) return

        apps = AppRepository(this, lifecycleScope)
        wallpaper = WallpaperStore(this, lifecycleScope)
        settings = SettingsStore(this)
        layout = LayoutStore(this)
        tilt = TiltSensor(this)
        entrance = EntranceController(this)
        widgets = WidgetStore(this)
        appWidgets = AppWidgets(this)
        weather = WeatherRepository(this)
        // Ids left from removed widgets, or from an add that was given up.
        appWidgets.deleteUnused(widgets.widgets.value.filter { it.kind == WidgetKind.APP }.map { it.appWidgetId }.toSet())

        // Lowest priority: the home screen handles back itself (closing search, settings, edit mode).
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })

        // The loading screen shows once per install or update: lastUpdateTime changes with each.
        val installStamp = packageManager.getPackageInfo(packageName, 0).lastUpdateTime
        val bootPrefs = getSharedPreferences("boot", MODE_PRIVATE)
        val showLoading = bootPrefs.getLong("readyFor", -1L) != installStamp

        val actions = HomeActions(
            launch = { app, bounds ->
                layout.recordLaunch(app.key)
                apps.launch(this, app, bounds)
            },
            uninstall = { apps.uninstall(this, it) },
            webSearch = ::webSearch,
            expandNotifications = ::expandNotifications,
            pickWallpaper = {
                pickWallpaper.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            resetWallpaper = { wallpaper.reset() },
            openUrl = { url ->
                runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
            openClock = { runCatching { startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS)) } },
            addAppWidget = ::addAppWidget,
            addPhotoWidget = { size, page ->
                pendingPhotos = size to page
                repickFor = null
                pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            repickPhotos = { w ->
                repickFor = w
                pendingPhotos = null
                pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            requestLocation = ::requestLocation,
        )

        setContent {
            HomeScreen(
                apps = apps.all.value,
                defaultDock = apps.defaultDock.value,
                layout = layout,
                settings = settings.state.value,
                onSettings = ::updateSettings,
                wallpaper = wallpaper.bitmap.value,
                tilt = tilt.offset,
                entrance = entrance.state.value,
                homeIntent = homeIntent.value,
                actions = actions,
                widgets = widgets,
                appWidgets = appWidgets,
                weather = weather,
                loading = showLoading,
                appsLoaded = apps.loaded.value,
                onLoaded = { bootPrefs.edit().putLong("readyFor", installStamp).apply() },
            )
        }
    }

    /** Like Launcher3: bind (Android asks the user unless allowed before), then the widget's setup screen. */
    private fun addAppWidget(info: AppWidgetProviderInfo, size: WidgetSize, page: Int) {
        val id = runCatching { appWidgets.allocate() }.getOrNull() ?: return
        val p = PendingWidget(id, info, size, page)
        pendingWidget = p
        if (appWidgets.bindIfAllowed(id, info)) {
            configureOrPlace(p)
        } else {
            val ask = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
            runCatching { bindWidget.launch(ask) }.onFailure { giveUp(p) }
        }
    }

    private fun configureOrPlace(p: PendingWidget) {
        val optional = Build.VERSION.SDK_INT >= 31 &&
            p.info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (p.info.configure != null && !optional) {
            val started = runCatching {
                appWidgets.host.startAppWidgetConfigureActivityForResult(this, p.id, 0, REQUEST_CONFIGURE, null)
            }.isSuccess
            if (started) return
        }
        place(p)
    }

    private fun place(p: PendingWidget) {
        pendingWidget = null
        widgets.addOnPage(
            HomeWidget(widgets.newId(), WidgetKind.APP, p.size, p.page, appWidgetId = p.id),
            p.page,
        )
    }

    private fun giveUp(p: PendingWidget) {
        pendingWidget = null
        appWidgets.delete(p.id)
    }

    @Deprecated("The widget setup screen is started by AppWidgetHost, which only reports here.")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_CONFIGURE) return
        val p = pendingWidget ?: return
        if (resultCode == Activity.RESULT_OK) place(p) else giveUp(p)
    }

    /** Asks for the approximate location; after "don't ask again", opens the launcher's app settings. */
    private fun requestLocation() {
        val prefs = getSharedPreferences("weather", MODE_PRIVATE)
        val askedBefore = prefs.getBoolean("asked", false)
        if (askedBefore && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            runCatching {
                startActivity(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            }
            return
        }
        prefs.edit().putBoolean("asked", true).apply()
        askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    private fun updateSettings(s: LauncherSettings) {
        settings.update(s)
        if (!s.parallax) tilt.stop() else if (resumed) tilt.start()
    }

    private fun webSearch(query: String) {
        val search = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query)
        try {
            startActivity(search)
        } catch (e: Exception) {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))))
            }
        }
    }

    /** Opens the notification shade. Not a public API, so it may do nothing on some phones. */
    @SuppressLint("WrongConstant")
    private fun expandNotifications() {
        runCatching {
            val service = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(service)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Same test as Launcher3: Home while the home screen is already in front (not coming back from an app).
        val broughtToFront = intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT != 0
        val alreadyHome = hasWindowFocus() && !broughtToFront
        homeIntent.value = HomeIntent(homeIntent.value.id + 1, alreadyHome)
    }

    override fun onStart() {
        super.onStart()
        appWidgets.startListening()
    }

    override fun onStop() {
        appWidgets.stopListening()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // Back from the system settings with the location allowed.
        if (!weather.allowed.value && weather.hasPermission()) {
            weather.allowed.value = true
            lifecycleScope.launch { weather.refresh(force = true) }
        }
        resumed = true
        if (settings.state.value.parallax) tilt.start()
        entrance.onResume()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) entrance.onWindowFocus()
    }

    override fun onPause() {
        resumed = false
        tilt.stop()
        super.onPause()
    }

    companion object {
        private const val REQUEST_CONFIGURE = 41
        private const val MAX_PHOTOS = 20
    }

    override fun onDestroy() {
        if (!redirected) {
            entrance.release()
            apps.release()
        }
        super.onDestroy()
    }

    /**
     * Opened as an ordinary app (the installer's "Open", an app icon) while Glass is the default
     * home: Android 10+ keeps home in its own task, so this copy would sit beside the real home
     * screen, and swiping up would show Glass a second time. Hand over to the home screen and close.
     * Not the default home yet: stay open as an app, as before.
     */
    private fun redirectToHome(): Boolean {
        if (intent?.hasCategory(Intent.CATEGORY_HOME) == true) return false
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        val defaultHome = packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
        if (defaultHome != packageName) return false
        redirected = true
        startActivity(home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        return true
    }
}
