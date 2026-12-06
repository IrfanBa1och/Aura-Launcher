package com.irfan.aura

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

object WeatherRepository {

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private const val THIRTY_MINUTES_MS = 30L * 60L * 1000L

    data class WeatherData(
        val chipText: String,
        val sunriseHour: Float,
        val sunsetHour: Float
    )

    fun getCachedWeather(context: Context): WeatherData {
        val prefs = context.getSharedPreferences(AuraApplication.PREFS_NAME, Context.MODE_PRIVATE)
        val chip = prefs.getString("weather_chip", "24° Clear") ?: "24° Clear"
        val sunrise = prefs.getFloat("sunrise_hour", 6.0f)
        val sunset = prefs.getFloat("sunset_hour", 18.0f)
        return WeatherData(chip, sunrise, sunset)
    }

    fun fetchIfNeeded(context: Context, force: Boolean = false, onUpdated: (WeatherData) -> Unit) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(AuraApplication.PREFS_NAME, Context.MODE_PRIVATE)
        val lastFetch = prefs.getLong("weather_last_fetch", 0L)
        val now = System.currentTimeMillis()

        if (!force && (now - lastFetch) < THIRTY_MINUTES_MS) {
            onUpdated(getCachedWeather(appContext))
            return
        }

        val lat = prefs.getFloat("weather_lat", 31.5204f)
        val lon = prefs.getFloat("weather_lon", 74.3587f)

        executor.execute {
            try {
                val urlStr = String.format(
                    Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code&daily=sunrise,sunset&timezone=auto&forecast_days=1",
                    lat,
                    lon
                )
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                }

                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_OK) {
                    val response = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                    val root = JSONObject(response)
                    val current = root.getJSONObject("current")
                    val temp = current.getDouble("temperature_2m").roundToInt()
                    val wmoCode = current.getInt("weather_code")
                    val condition = mapWeatherCode(wmoCode)

                    val daily = root.getJSONObject("daily")
                    val sunriseStr = daily.getJSONArray("sunrise").optString(0, "")
                    val sunsetStr = daily.getJSONArray("sunset").optString(0, "")

                    val sunriseHour = parseIsoTimeToHour(sunriseStr, 6.0f)
                    val sunsetHour = parseIsoTimeToHour(sunsetStr, 18.0f)
                    val chipText = "${temp}° $condition"

                    prefs.edit()
                        .putString("weather_chip", chipText)
                        .putFloat("sunrise_hour", sunriseHour)
                        .putFloat("sunset_hour", sunsetHour)
                        .putLong("weather_last_fetch", System.currentTimeMillis())
                        .apply()

                    val data = WeatherData(chipText, sunriseHour, sunsetHour)
                    mainHandler.post { onUpdated(data) }
                } else {
                    mainHandler.post { onUpdated(getCachedWeather(appContext)) }
                }
                conn.disconnect()
            } catch (_: Exception) {
                mainHandler.post { onUpdated(getCachedWeather(appContext)) }
            }
        }
    }

    private fun parseIsoTimeToHour(iso: String, fallback: Float): Float {
        // Expected format: "2026-12-06T06:48"
        val tIndex = iso.indexOf('T')
        if (tIndex == -1 || tIndex + 5 > iso.length) return fallback
        return try {
            val timePart = iso.substring(tIndex + 1)
            val parts = timePart.split(":")
            val h = parts[0].toInt()
            val m = parts[1].toInt()
            h + (m / 60f)
        } catch (_: Exception) {
            fallback
        }
    }

    private fun mapWeatherCode(code: Int): String {
        return when (code) {
            0 -> "Clear"
            1, 2 -> "Fair"
            3 -> "Cloudy"
            45, 48 -> "Haze"
            51, 53, 55, 56, 57 -> "Drizzle"
            61, 63, 65, 66, 67, 80, 81, 82 -> "Rain"
            71, 73, 75, 77, 85, 86 -> "Snow"
            95, 96, 99 -> "Storm"
            else -> "Clear"
        }
    }
}
