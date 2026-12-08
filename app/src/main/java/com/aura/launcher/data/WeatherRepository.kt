package com.aura.launcher.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.aura.launcher.model.WeatherConditionCategory
import com.aura.launcher.model.WeatherSnapshot
import com.aura.launcher.model.WindStrength
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class WeatherRepository(
    private val context: Context,
    private val preferencesManager: PreferencesManager
) {

    fun hasLocationPermission(): Boolean {
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return coarse || fine
    }

    fun getCachedWeather(): WeatherSnapshot? = preferencesManager.getCachedWeatherSnapshot()

    suspend fun getWeather(forceRefresh: Boolean = false): WeatherSnapshot? =
        withContext(Dispatchers.IO) {
            val cached = preferencesManager.getCachedWeatherSnapshot()
            val now = System.currentTimeMillis()
            val minIntervalMs = 30L * 60L * 1000L

            if (!forceRefresh && cached != null && (now - cached.fetchedAtEpochMs) < minIntervalMs) {
                return@withContext cached.copy(isFromCache = true)
            }

            val locationDenied = !hasLocationPermission()
            val coords = resolveCoordinates(locationDenied)

            if (coords == null) {
                return@withContext cached?.copy(
                    isFromCache = true,
                    isLocationDenied = locationDenied
                )
            }

            val fetched = fetchOpenMeteo(
                lat = coords.first,
                lon = coords.second,
                locationLabel = coords.third,
                isLocationDenied = locationDenied
            )

            if (fetched != null) {
                preferencesManager.saveWeatherSnapshot(fetched)
                fetched.copy(isFromCache = false, isLocationDenied = locationDenied)
            } else {
                cached?.copy(isFromCache = true, isLocationDenied = locationDenied)
            }
        }

    private fun resolveCoordinates(locationDenied: Boolean): Triple<Double, Double, String>? {
        if (!locationDenied) {
            val deviceLocation = getBestLastKnownLocation()
            if (deviceLocation != null) {
                return Triple(
                    deviceLocation.latitude,
                    deviceLocation.longitude,
                    "Local Area"
                )
            }
        }

        val manualLat = preferencesManager.manualLatitude
        val manualLon = preferencesManager.manualLongitude
        val city = preferencesManager.manualCity.ifBlank { "Lahore" }

        if (manualLat != null && manualLon != null) {
            return Triple(manualLat, manualLon, city)
        }

        val geocoded = geocodeCity(city)
        if (geocoded != null) {
            preferencesManager.manualLatitude = geocoded.first
            preferencesManager.manualLongitude = geocoded.second
            return Triple(geocoded.first, geocoded.second, geocoded.third)
        }

        return null
    }

    private fun getBestLastKnownLocation(): Location? {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val providers = listOf(
                LocationManager.NETWORK_PROVIDER,
                LocationManager.GPS_PROVIDER
            )
            var best: Location? = null
            for (provider in providers) {
                if (lm.isProviderEnabled(provider)) {
                    val loc = lm.getLastKnownLocation(provider) ?: continue
                    if (best == null || loc.time > best.time) {
                        best = loc
                    }
                }
            }
            best
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun updateManualCityAndFetch(cityName: String): WeatherSnapshot? =
        withContext(Dispatchers.IO) {
            val trimmed = cityName.trim()
            if (trimmed.isEmpty()) return@withContext getWeather(forceRefresh = false)
            preferencesManager.manualCity = trimmed
            val geocoded = geocodeCity(trimmed)
            if (geocoded != null) {
                preferencesManager.manualLatitude = geocoded.first
                preferencesManager.manualLongitude = geocoded.second
                val snapshot = fetchOpenMeteo(
                    lat = geocoded.first,
                    lon = geocoded.second,
                    locationLabel = geocoded.third,
                    isLocationDenied = !hasLocationPermission()
                )
                if (snapshot != null) {
                    preferencesManager.saveWeatherSnapshot(snapshot)
                    return@withContext snapshot
                }
            }
            getCachedWeather()
        }

    private fun geocodeCity(cityName: String): Triple<Double, Double, String>? {
        val encoded = URLEncoder.encode(cityName, "UTF-8")
        val urlString = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json"
        val body = httpGet(urlString) ?: return null
        return try {
            val root = JSONObject(body)
            val results = root.optJSONArray("results") ?: return null
            if (results.length() == 0) return null
            val first = results.getJSONObject(0)
            val lat = first.getDouble("latitude")
            val lon = first.getDouble("longitude")
            val name = first.optString("name", cityName)
            Triple(lat, lon, name)
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchOpenMeteo(
        lat: Double,
        lon: Double,
        locationLabel: String,
        isLocationDenied: Boolean
    ): WeatherSnapshot? {
        val urlString =
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,weather_code,is_day,wind_speed_10m,wind_direction_10m" +
                "&wind_speed_unit=kmh&timezone=auto"
        val body = httpGet(urlString) ?: return null
        return try {
            val root = JSONObject(body)
            val current = root.optJSONObject("current") ?: return null
            val temp = current.optDouble("temperature_2m", Double.NaN)
            if (temp.isNaN()) return null
            val code = current.optInt("weather_code", 0)
            val isDay = current.optInt("is_day", 1) == 1
            val windSpeed = current.optDouble("wind_speed_10m", 0.0).coerceAtLeast(0.0)
            val windDir = current.optDouble("wind_direction_10m", 0.0)

            WeatherSnapshot(
                temperatureC = temp,
                weatherCode = code,
                category = mapWeatherCode(code),
                windSpeedKmh = windSpeed,
                windDirectionDeg = windDir,
                windStrength = mapWindStrength(windSpeed),
                isDay = isDay,
                locationLabel = locationLabel,
                fetchedAtEpochMs = System.currentTimeMillis(),
                isFromCache = false,
                isLocationDenied = isLocationDenied
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun httpGet(urlString: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", "AuraLauncher/1.0")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            BufferedReader(InputStreamReader(connection.inputStream)).use { reader ->
                val sb = StringBuilder()
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    sb.append(line)
                }
                sb.toString()
            }
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        fun mapWeatherCode(code: Int): WeatherConditionCategory = when (code) {
            0 -> WeatherConditionCategory.CLEAR
            1, 2 -> WeatherConditionCategory.PARTLY_CLOUDY
            3 -> WeatherConditionCategory.OVERCAST
            45, 48 -> WeatherConditionCategory.FOG_MIST
            51, 53, 61, 80 -> WeatherConditionCategory.RAIN_LIGHT
            55, 56, 57, 63, 66, 81 -> WeatherConditionCategory.RAIN_MODERATE
            65, 67, 82 -> WeatherConditionCategory.RAIN_HEAVY
            71, 73, 75, 77, 85, 86 -> WeatherConditionCategory.SNOW
            95, 96, 99 -> WeatherConditionCategory.THUNDERSTORM
            else -> if (code in 50..69 || code in 80..82) {
                WeatherConditionCategory.RAIN_MODERATE
            } else if (code in 70..79 || code in 85..86) {
                WeatherConditionCategory.SNOW
            } else {
                WeatherConditionCategory.CLOUDY
            }
        }

        fun mapWindStrength(speedKmh: Double): WindStrength = when {
            speedKmh < 5.0 -> WindStrength.CALM
            speedKmh < 20.0 -> WindStrength.LIGHT
            speedKmh < 38.0 -> WindStrength.MODERATE
            speedKmh < 55.0 -> WindStrength.STRONG
            else -> WindStrength.STORM
        }
    }
}
