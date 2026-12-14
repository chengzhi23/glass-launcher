package dev.glass.launcher

import android.annotation.SuppressLint
import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope

class MainActivity : ComponentActivity() {
    private lateinit var apps: AppRepository
    private lateinit var wallpaper: WallpaperStore
    private lateinit var settings: SettingsStore
    private lateinit var layout: LayoutStore
    private lateinit var tilt: TiltSensor
    private lateinit var entrance: EntranceController
    private val homeIntent = mutableStateOf(HomeIntent(0, alreadyHome = false))
    private var resumed = false

    private val pickWallpaper =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) wallpaper.setFrom(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        apps = AppRepository(this, lifecycleScope)
        wallpaper = WallpaperStore(this, lifecycleScope)
        settings = SettingsStore(this)
        layout = LayoutStore(this)
        tilt = TiltSensor(this)
        entrance = EntranceController(this)

        // Lowest priority: the home screen handles back itself (closing search, settings, edit mode).
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })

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
            )
        }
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

    override fun onResume() {
        super.onResume()
        resumed = true
        if (settings.state.value.parallax) tilt.start()
        entrance.onResume()
    }

    override fun onPause() {
        resumed = false
        tilt.stop()
        super.onPause()
    }

    override fun onDestroy() {
        entrance.release()
        apps.release()
        super.onDestroy()
    }
}
