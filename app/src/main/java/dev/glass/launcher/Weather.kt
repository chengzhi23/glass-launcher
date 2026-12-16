package dev.glass.launcher

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Icon families for weather codes. */
enum class Sky { CLEAR, PART, CLOUD, FOG, RAIN, SNOW, STORM }

class HourWeather(val hour: Int, val temp: Int, val sky: Sky, val day: Boolean)
class DayWeather(val date: LocalDate, val min: Int, val max: Int, val sky: Sky)

class WeatherData(
    val place: String,
    val temp: Int,
    val sky: Sky,
    val day: Boolean,
    val min: Int,
    val max: Int,
    val hours: List<HourWeather>,
    val days: List<DayWeather>,
    val fetchedAt: Long,
)

/** Vietnamese words for the conditions, from WMO weather codes as Open-Meteo returns them. */
fun skyText(sky: Sky, day: Boolean): String = when (sky) {
    Sky.CLEAR -> if (day) "Trời nắng" else "Trời quang"
    Sky.PART -> "Ít mây"
    Sky.CLOUD -> "Nhiều mây"
    Sky.FOG -> "Sương mù"
    Sky.RAIN -> "Mưa"
    Sky.SNOW -> "Tuyết"
    Sky.STORM -> "Dông"
}

private fun skyOf(code: Int): Sky = when (code) {
    0 -> Sky.CLEAR
    1, 2 -> Sky.PART
    3 -> Sky.CLOUD
    45, 48 -> Sky.FOG
    in 51..67, in 80..82 -> Sky.RAIN
    in 71..77, 85, 86 -> Sky.SNOW
    95, 96, 99 -> Sky.STORM
    else -> Sky.CLOUD
}

/**
 * The weather where the phone is, from Open-Meteo (free, no key). Uses the approximate location
 * (network) the user allows; refreshed at most every 30 minutes, cached for when there is no network.
 */
class WeatherRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences("weather", Context.MODE_PRIVATE)
    val data = mutableStateOf(prefs.getString("json", null)?.let { runCatching { parse(JSONObject(it), prefs.getString("place", "") ?: "", prefs.getLong("at", 0L)) }.getOrNull() })
    /** False until the user allows the location. */
    val allowed = mutableStateOf(hasPermission())
    private var busy = false

    fun hasPermission() =
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Milliseconds until the cached weather is 30 minutes old. */
    fun untilStale(): Long = (prefs.getLong("at", 0L) + STALE_MS - System.currentTimeMillis()).coerceIn(60_000L, STALE_MS)

    suspend fun refresh(force: Boolean = false) {
        allowed.value = hasPermission()
        if (!allowed.value || busy) return
        if (!force && System.currentTimeMillis() - prefs.getLong("at", 0L) < STALE_MS) return
        busy = true
        try {
            val loc = location() ?: return
            val json = withContext(Dispatchers.IO) {
                runCatching { download(forecastUrl(loc.latitude, loc.longitude)) }.getOrNull()
            } ?: return
            val place = withContext(Dispatchers.IO) { placeName(loc) } ?: prefs.getString("place", null) ?: "Vị trí của bạn"
            val now = System.currentTimeMillis()
            val parsed = withContext(Dispatchers.Default) { runCatching { parse(JSONObject(json), place, now) }.getOrNull() } ?: return
            data.value = parsed
            prefs.edit().putString("json", json).putString("place", place).putLong("at", now).apply()
        } finally {
            busy = false
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun location(): Location? {
        if (!hasPermission()) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val last = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
            .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }
        // A fix from the last 3 hours is close enough for the weather.
        if (last != null && System.currentTimeMillis() - last.time < 3 * 3600_000L) return last
        if (Build.VERSION.SDK_INT >= 30 && runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
            val fresh = withTimeoutOrNull(15_000L) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val cancel = android.os.CancellationSignal()
                    cont.invokeOnCancellation { cancel.cancel() }
                    lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, cancel, context.mainExecutor) { cont.resume(it) }
                }
            }
            if (fresh != null) return fresh
        }
        return last
    }

    @Suppress("DEPRECATION")
    private fun placeName(loc: Location): String? = runCatching {
        if (!Geocoder.isPresent()) return null
        val a = Geocoder(context, Locale("vi")).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull() ?: return null
        listOf(a.locality, a.subAdminArea, a.adminArea).firstOrNull { !it.isNullOrBlank() }
            ?.removePrefix("Thành phố ")?.removePrefix("Tỉnh ")
    }.getOrNull()

    private fun parse(o: JSONObject, place: String, at: Long): WeatherData {
        val cur = o.getJSONObject("current")
        val hourly = o.getJSONObject("hourly")
        val daily = o.getJSONObject("daily")
        val hTimes = hourly.getJSONArray("time")
        val hTemps = hourly.getJSONArray("temperature_2m")
        val hCodes = hourly.getJSONArray("weather_code")
        val hDay = hourly.getJSONArray("is_day")
        // Hours from the current one on (times are local to the place: timezone=auto).
        val nowHour = LocalDateTime.parse(cur.getString("time")).withMinute(0)
        val hours = (0 until hTimes.length())
            .filter { !LocalDateTime.parse(hTimes.getString(it)).isBefore(nowHour) }
            .take(6)
            .map { i ->
                HourWeather(LocalDateTime.parse(hTimes.getString(i)).hour, hTemps.getDouble(i).roundToInt(), skyOf(hCodes.getInt(i)), hDay.getInt(i) == 1)
            }
        val dTimes = daily.getJSONArray("time")
        val days = (0 until dTimes.length()).map { i ->
            DayWeather(
                LocalDate.parse(dTimes.getString(i)),
                daily.getJSONArray("temperature_2m_min").getDouble(i).roundToInt(),
                daily.getJSONArray("temperature_2m_max").getDouble(i).roundToInt(),
                skyOf(daily.getJSONArray("weather_code").getInt(i)),
            )
        }
        return WeatherData(
            place = place,
            temp = cur.getDouble("temperature_2m").roundToInt(),
            sky = skyOf(cur.getInt("weather_code")),
            day = cur.optInt("is_day", 1) == 1,
            min = days.firstOrNull()?.min ?: 0,
            max = days.firstOrNull()?.max ?: 0,
            hours = hours,
            days = days.take(5),
            fetchedAt = at,
        )
    }

    private fun forecastUrl(lat: Double, lon: Double) =
        "https://api.open-meteo.com/v1/forecast?latitude=%.3f&longitude=%.3f".format(Locale.US, lat, lon) +
            "&current=temperature_2m,weather_code,is_day" +
            "&hourly=temperature_2m,weather_code,is_day" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min" +
            "&timezone=auto&forecast_days=6"

    private fun download(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        try {
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    companion object {
        private const val STALE_MS = 30 * 60_000L
    }
}
