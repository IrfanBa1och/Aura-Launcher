package com.aura.launcher.ui.home

import android.content.ComponentName
import android.content.Context
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.aura.launcher.data.AppRepository
import com.aura.launcher.data.PreferencesManager
import com.aura.launcher.model.AppEntry
import com.aura.launcher.model.WeatherConditionCategory
import com.aura.launcher.model.WeatherSnapshot
import com.aura.launcher.ui.wallpaper.DynamicWeatherWallpaperView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class HomeWorkspaceController(
    private val context: Context,
    private val prefs: PreferencesManager,
    private val appRepository: AppRepository,
    private val wallpaperView: DynamicWeatherWallpaperView,
    private val dateTextView: TextView,
    private val weatherSummaryTextView: TextView,
    private val weatherDetailTextView: TextView,
    private val dockContainer: LinearLayout,
    private val allHomeSlots: List<ImageView> // 0..3 = dock, 4..11 = 8-app home grid
) {

    private var latestWeather: WeatherSnapshot? = null
    var openDrawerCallback: ((targetSlot: Int?) -> Unit)? = null

    fun renderImmediateState() {
        updateDateText()
        bindAllAppSlots()
        applyVisuals(latestWeather)
    }

    fun seedDefaultAppsIfEmpty(installedApps: List<AppEntry>) {
        if (installedApps.isEmpty()) return
        val hasAnySaved = allHomeSlots.indices.any { prefs.getDockComponent(it) != null }
        if (hasAnySaved) return

        val priorityKeywords = listOf(
            "dialer", "phone", "messaging", "mms", "message", "camera", "chrome", "browser",
            "whatsapp", "gallery", "photos", "maps", "youtube", "music", "files", "clock", "calculator"
        )
        val picked = mutableListOf<AppEntry>()

        for (keyword in priorityKeywords) {
            if (picked.size >= allHomeSlots.size) break
            val match = installedApps.firstOrNull { app ->
                picked.none { it.packageName == app.packageName } &&
                    (app.packageName.lowercase().contains(keyword) || app.label.lowercase().contains(keyword))
            }
            if (match != null) picked.add(match)
        }

        for (app in installedApps) {
            if (picked.size >= allHomeSlots.size) break
            if (picked.none { it.packageName == app.packageName }) {
                picked.add(app)
            }
        }

        picked.forEachIndexed { index, entry ->
            prefs.setDockComponent(index, entry.componentName)
        }
        bindAllAppSlots()
    }

    fun updateWeather(snapshot: WeatherSnapshot?) {
        latestWeather = snapshot
        applyVisuals(snapshot)
    }

    fun refreshClockAndDate() {
        updateDateText()
        wallpaperView.invalidate()
    }

    private fun updateDateText() {
        val formatter = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault())
        dateTextView.text = formatter.format(Date())
    }

    private fun applyVisuals(weather: WeatherSnapshot?) {
        val style = prefs.launcherStyle
        dockContainer.alpha = 0.90f

        if (weather != null) {
            val tempRounded = weather.temperatureC.roundToInt()
            val label = shortConditionLabel(weather.category)
            weatherSummaryTextView.text = "$tempRounded° $label"
            weatherDetailTextView.text = "${weather.locationLabel} · Wind ${weather.windSpeedKmh.toInt()} km/h"
        } else {
            weatherSummaryTextView.text = "24° Clear"
            weatherDetailTextView.text = prefs.manualCity
        }

        wallpaperView.applyState(
            style = style,
            weather = weather,
            windEnabled = prefs.windEffectsEnabled,
            intensityPercent = prefs.animationIntensity,
            use24Hour = prefs.use24HourFormat
        )
        wallpaperView.setActive(true)
    }

    private fun shortConditionLabel(category: WeatherConditionCategory): String = when (category) {
        WeatherConditionCategory.CLEAR -> "Clear"
        WeatherConditionCategory.PARTLY_CLOUDY -> "Cloudy"
        WeatherConditionCategory.CLOUDY -> "Cloudy"
        WeatherConditionCategory.OVERCAST -> "Overcast"
        WeatherConditionCategory.FOG_MIST -> "Haze"
        WeatherConditionCategory.RAIN_LIGHT,
        WeatherConditionCategory.RAIN_MODERATE,
        WeatherConditionCategory.RAIN_HEAVY -> "Rain"
        WeatherConditionCategory.SNOW -> "Snow"
        WeatherConditionCategory.THUNDERSTORM -> "Storm"
    }

    private fun bindAllAppSlots() {
        allHomeSlots.forEachIndexed { index, imageView ->
            val savedComponent: ComponentName? = prefs.getDockComponent(index)
            if (savedComponent != null) {
                val drawable = appRepository.getIcon(savedComponent)
                if (drawable != null) {
                    imageView.setImageDrawable(drawable)
                    imageView.alpha = 1f
                    imageView.setOnClickListener {
                        appRepository.launchApp(savedComponent)
                    }
                    imageView.setOnLongClickListener {
                        openDrawerCallback?.invoke(index)
                        true
                    }
                    return@forEachIndexed
                }
            }
            imageView.setImageResource(android.R.drawable.ic_menu_add)
            imageView.alpha = 0.45f
            imageView.setOnClickListener {
                openDrawerCallback?.invoke(index)
            }
            imageView.setOnLongClickListener(null)
        }
    }
}
