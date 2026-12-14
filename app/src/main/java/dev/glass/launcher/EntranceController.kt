package dev.glass.launcher

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat

/**
 * The "safe way" unlock: the real (Samsung) lock screen does authentication and its own
 * dismiss animation. The launcher only:
 *  - goes to its waiting pose (p = 0) when the screen turns off, and
 *  - plays its entrance once the system reports the device is unlocked.
 */
sealed interface Entrance {
    data object Idle : Entrance
    data object Armed : Entrance
    data class Playing(val id: Int) : Entrance
}

class EntranceController(private val context: Context) {
    val state = mutableStateOf<Entrance>(Entrance.Idle)
    private var plays = 0

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> state.value = Entrance.Armed
                Intent.ACTION_USER_PRESENT -> play()
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        // Both actions are protected broadcasts (only the system can send them), so exporting is safe.
        // NOT_EXPORTED would, before Android 13, add a permission that SystemUI (sender of
        // USER_PRESENT) doesn't hold, and the unlock signal would never arrive.
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    /** Covers a missed USER_PRESENT, e.g. when the launcher was not running at unlock. */
    fun onResume() {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        if (state.value == Entrance.Armed && keyguard?.isKeyguardLocked == false) play()
    }

    private fun play() {
        if (state.value != Entrance.Armed) return
        plays++
        state.value = Entrance.Playing(plays)
    }

    fun release() {
        context.unregisterReceiver(receiver)
    }
}
