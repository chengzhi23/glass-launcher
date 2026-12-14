package dev.glass.launcher

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs

/**
 * Parallax: the wallpaper shifts a little as the phone tilts away from how you usually hold it.
 * Runs only while the home screen is resumed, at the UI sensor rate (about 15 Hz).
 *
 * [offset] only changes when the wallpaper would move by about a pixel or more: every change
 * redraws the wallpaper and re-blurs every glass panel, so sensor noise and the slow settling
 * while the phone lies still must not reach it.
 */
class TiltSensor(context: Context) : SensorEventListener {
    /** -1..1 on each axis. */
    val offset = mutableStateOf(Offset.Zero)

    private val manager = context.getSystemService(SensorManager::class.java)
    private val sensor = manager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var neutralX = Float.NaN
    private var neutralY = Float.NaN
    private var x = 0f
    private var y = 0f

    fun start() {
        sensor?.let { manager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    fun stop() {
        manager?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val gx = event.values[0] / SensorManager.GRAVITY_EARTH
        val gy = event.values[1] / SensorManager.GRAVITY_EARTH
        if (neutralX.isNaN()) {
            neutralX = gx
            neutralY = gy
        }
        // The neutral pose drifts slowly toward how the phone is held now.
        neutralX += (gx - neutralX) * 0.02f
        neutralY += (gy - neutralY) * 0.02f
        val tx = ((neutralX - gx) * 3f).coerceIn(-1f, 1f)
        val ty = ((gy - neutralY) * 3f).coerceIn(-1f, 1f)
        x += (tx - x) * 0.15f
        y += (ty - y) * 0.15f
        val shown = offset.value
        if (abs(x - shown.x) < STEP && abs(y - shown.y) < STEP) return
        offset.value = Offset(x, y)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        /** Full tilt (1) moves the wallpaper 14 dp, about 40 px: 0.025 is about one pixel. */
        const val STEP = 0.025f
    }
}
