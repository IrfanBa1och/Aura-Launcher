package com.aura.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import com.aura.launcher.model.ClockPosition
import com.aura.launcher.model.ClockStyle
import com.aura.launcher.model.LauncherStyle
import com.aura.launcher.model.WeatherConditionCategory
import com.aura.launcher.model.WeatherSnapshot
import com.aura.launcher.model.WindStrength

class PreferencesManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("aura_launcher_prefs", Context.MODE_PRIVATE)

    var launcherStyle: LauncherStyle
        get() = LauncherStyle.fromId(prefs.getString(KEY_STYLE, LauncherStyle.PREMIUM_DARK.id))
        set(value) = prefs.edit().putString(KEY_STYLE, value.id).apply()

    var clockStyle: ClockStyle
        get() = ClockStyle.fromId(prefs.getString(KEY_CLOCK_STYLE, ClockStyle.DIGITAL_CLEAN.id))
        set(value) = prefs.edit().putString(KEY_CLOCK_STYLE, value.id).apply()

    var clockPosition: ClockPosition
        get() = ClockPosition.fromId(prefs.getString(KEY_CLOCK_POS, ClockPosition.TOP_LEFT.id))
        set(value) = prefs.edit().putString(KEY_CLOCK_POS, value.id).apply()

    var use24HourFormat: Boolean
        get() = prefs.getBoolean(KEY_24H, false)
        set(value) = prefs.edit().putBoolean(KEY_24H, value).apply()

    var weatherEffectsEnabled: Boolean
        get() = prefs.getBoolean(KEY_WEATHER_EFFECTS, true)
        set(value) = prefs.edit().putBoolean(KEY_WEATHER_EFFECTS, value).apply()

    var windEffectsEnabled: Boolean
        get() = prefs.getBoolean(KEY_WIND_EFFECTS, true)
        set(value) = prefs.edit().putBoolean(KEY_WIND_EFFECTS, value).apply()

    var animationIntensity: Int
        get() = prefs.getInt(KEY_ANIM_INTENSITY, 70).coerceIn(0, 100)
        set(value) = prefs.edit().putInt(KEY_ANIM_INTENSITY, value.coerceIn(0, 100)).apply()

    var manualCity: String
        get() = prefs.getString(KEY_MANUAL_CITY, "Lahore") ?: "Lahore"
        set(value) = prefs.edit().putString(KEY_MANUAL_CITY, value.trim()).apply()

    var manualLatitude: Double?
        get() = if (prefs.contains(KEY_MANUAL_LAT)) {
            java.lang.Double.longBitsToDouble(prefs.getLong(KEY_MANUAL_LAT, 0L))
        } else {
            31.5204
        }
        set(value) {
            if (value == null) {
                prefs.edit().remove(KEY_MANUAL_LAT).apply()
            } else {
                prefs.edit().putLong(KEY_MANUAL_LAT, java.lang.Double.doubleToRawLongBits(value)).apply()
            }
        }

    var manualLongitude: Double?
        get() = if (prefs.contains(KEY_MANUAL_LON)) {
            java.lang.Double.longBitsToDouble(prefs.getLong(KEY_MANUAL_LON, 0L))
        } else {
            74.3587
        }
        set(value) {
            if (value == null) {
                prefs.edit().remove(KEY_MANUAL_LON).apply()
            } else {
                prefs.edit().putLong(KEY_MANUAL_LON, java.lang.Double.doubleToRawLongBits(value)).apply()
            }
        }

    var showDrawerSearch: Boolean
        get() = prefs.getBoolean(KEY_DRAWER_SEARCH, true)
        set(value) = prefs.edit().putBoolean(KEY_DRAWER_SEARCH, value).apply()

    var swipeDrawerGestureEnabled: Boolean
        get() = prefs.getBoolean(KEY_SWIPE_DRAWER, true)
        set(value) = prefs.edit().putBoolean(KEY_SWIPE_DRAWER, value).apply()

    var hiddenPackages: Set<String>
        get() = prefs.getStringSet(KEY_HIDDEN_PACKAGES, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_HIDDEN_PACKAGES, value.toSet()).apply()

    fun hidePackage(packageName: String) {
        val updated = hiddenPackages.toMutableSet().apply { add(packageName) }
        hiddenPackages = updated
    }

    fun clearHiddenPackages() {
        hiddenPackages = emptySet()
    }

    fun getDockComponent(slot: Int): ComponentName? {
        val flattened = prefs.getString("$KEY_DOCK_PREFIX$slot", null) ?: return null
        return ComponentName.unflattenFromString(flattened)
    }

    fun setDockComponent(slot: Int, componentName: ComponentName?) {
        val editor = prefs.edit()
        if (componentName == null) {
            editor.remove("$KEY_DOCK_PREFIX$slot")
        } else {
            editor.putString("$KEY_DOCK_PREFIX$slot", componentName.flattenToString())
        }
        editor.apply()
    }

    fun saveWeatherSnapshot(snapshot: WeatherSnapshot) {
        prefs.edit()
            .putString(KEY_CACHED_WEATHER_JSON, encodeWeather(snapshot))
            .apply()
    }

    fun getCachedWeatherSnapshot(): WeatherSnapshot? {
        val raw = prefs.getString(KEY_CACHED_WEATHER_JSON, null) ?: return null
        return decodeWeather(raw)
    }

    private fun encodeWeather(w: WeatherSnapshot): String {
        return listOf(
            w.temperatureC.toString(),
            w.weatherCode.toString(),
            w.category.name,
            w.windSpeedKmh.toString(),
            w.windDirectionDeg.toString(),
            w.windStrength.name,
            w.isDay.toString(),
            w.locationLabel.replace("|", "/"),
            w.fetchedAtEpochMs.toString()
        ).joinToString("|")
    }

    private fun decodeWeather(raw: String): WeatherSnapshot? {
        val parts = raw.split("|")
        if (parts.size < 9) return null
        return try {
            WeatherSnapshot(
                temperatureC = parts[0].toDouble(),
                weatherCode = parts[1].toInt(),
                category = WeatherConditionCategory.valueOf(parts[2]),
                windSpeedKmh = parts[3].toDouble(),
                windDirectionDeg = parts[4].toDouble(),
                windStrength = WindStrength.valueOf(parts[5]),
                isDay = parts[6].toBoolean(),
                locationLabel = parts[7],
                fetchedAtEpochMs = parts[8].toLong(),
                isFromCache = true,
                isLocationDenied = false
            )
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val KEY_STYLE = "launcher_style"
        private const val KEY_CLOCK_STYLE = "clock_style"
        private const val KEY_CLOCK_POS = "clock_position"
        private const val KEY_24H = "use_24h"
        private const val KEY_WEATHER_EFFECTS = "weather_effects"
        private const val KEY_WIND_EFFECTS = "wind_effects"
        private const val KEY_ANIM_INTENSITY = "anim_intensity"
        private const val KEY_MANUAL_CITY = "manual_city"
        private const val KEY_MANUAL_LAT = "manual_lat"
        private const val KEY_MANUAL_LON = "manual_lon"
        private const val KEY_DRAWER_SEARCH = "drawer_search"
        private const val KEY_SWIPE_DRAWER = "swipe_drawer"
        private const val KEY_HIDDEN_PACKAGES = "hidden_packages"
        private const val KEY_DOCK_PREFIX = "dock_slot_"
        private const val KEY_CACHED_WEATHER_JSON = "cached_weather_v1"
    }
}
