package dev.glass.launcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.lifecycleScope

class MainActivity : ComponentActivity() {
    private lateinit var apps: AppRepository
    private lateinit var wallpaper: WallpaperStore
    private lateinit var tilt: TiltSensor
    private lateinit var entrance: EntranceController
    private val homePresses = mutableIntStateOf(0)

    private val pickWallpaper =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) wallpaper.setFrom(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        apps = AppRepository(this, lifecycleScope)
        wallpaper = WallpaperStore(this, lifecycleScope)
        tilt = TiltSensor(this)
        entrance = EntranceController(this)

        // A launcher has nowhere to go back to.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })

        setContent {
            HomeScreen(
                apps = apps.grid.value,
                dock = apps.dock.value,
                wallpaper = wallpaper.bitmap.value,
                tilt = tilt.offset,
                entrance = entrance.state.value,
                homePresses = homePresses.intValue,
                onLaunch = { app, bounds -> apps.launch(this, app, bounds) },
                onPickWallpaper = {
                    pickWallpaper.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        homePresses.intValue++
    }

    override fun onResume() {
        super.onResume()
        tilt.start()
        entrance.onResume()
    }

    override fun onPause() {
        tilt.stop()
        super.onPause()
    }

    override fun onDestroy() {
        entrance.release()
        apps.release()
        super.onDestroy()
    }
}
