package com.aura.launcher.ui.home

import android.content.ComponentName
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.aura.launcher.R
import com.aura.launcher.data.AppRepository
import com.aura.launcher.data.PreferencesManager
import com.aura.launcher.model.AppEntry
import com.aura.launcher.model.ClockPosition
import com.aura.launcher.model.WeatherConditionCategory
import com.aura.launcher.model.WeatherSnapshot
import com.aura.launcher.ui.wallpaper.DynamicWeatherWallpaperView
import com.aura.launcher.ui.wallpaper.WeatherVisualMapper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeWorkspaceController(
    private val context: Context,
    private val prefs: PreferencesManager,
    private val appRepository: AppRepository,
    private val homeRootLayout: View,
    private val wallpaperView: DynamicWeatherWallpaperView,
    private val clockWeatherHeader: LinearLayout,
    private val clockView: ClockView,
    private val dateTextView: TextView,
    private val weatherSummaryTextView: TextView,
    private val weatherDetailTextView: TextView,
    private val dockContainer: LinearLayout,
    private val dockSlots: List<ImageView>
) {

    private var latestWeather: WeatherSnapshot? = null
    var openDrawerCallback: ((targetDockSlot: Int?) -> Unit)? = null

    fun renderImmediateState() {
        updateDateText()
        bindDockSlots()
        applyVisuals(latestWeather)
    }

    fun seedDefaultDockIfEmpty(installedApps: List<AppEntry>) {
        if (installedApps.isEmpty()) return
        val hasAnySaved = (0 until dockSlots.size).any { prefs.getDockComponent(it) != null }
        if (hasAnySaved) return

        val priorityKeywords = listOf("dialer", "phone", "contacts", "messaging", "mms", "message", "camera", "chrome", "browser", "whatsapp")
        val picked = mutableListOf<AppEntry>()

        for (keyword in priorityKeywords) {
            if (picked.size >= dockSlots.size) break
            val match = installedApps.firstOrNull { app ->
                picked.none { it.packageName == app.packageName } &&
                    (app.packageName.lowercase().contains(keyword) || app.label.lowercase().contains(keyword))
            }
            if (match != null) picked.add(match)
        }

        for (app in installedApps) {
            if (picked.size >= dockSlots.size) break
            if (picked.none { it.packageName == app.packageName }) {
                picked.add(app)
            }
        }

        picked.forEachIndexed { index, entry ->
            prefs.setDockComponent(index, entry.componentName)
        }
        bindDockSlots()
    }

    fun updateWeather(snapshot: WeatherSnapshot?) {
        latestWeather = snapshot
        applyVisuals(snapshot)
    }

    fun refreshClockAndDate() {
        clockView.refreshTime()
        updateDateText()
    }

    private fun updateDateText() {
        val formatter = SimpleDateFormat("EEEE, MMM d", Locale.getDefault())
        dateTextView.text = formatter.format(Date())
    }

    private fun applyVisuals(weather: WeatherSnapshot?) {
        val style = prefs.launcherStyle
        val resolved = WeatherVisualMapper.resolveStyle(
            style = style,
            weather = weather,
            weatherEffectsEnabled = prefs.weatherEffectsEnabled
        )

        homeRootLayout.setBackgroundColor(resolved.baseBackgroundColor)

        val gravity = when (prefs.clockPosition) {
            ClockPosition.TOP_LEFT -> Gravity.START or Gravity.TOP
            ClockPosition.TOP_CENTER -> Gravity.CENTER_HORIZONTAL or Gravity.TOP
            ClockPosition.CENTER -> Gravity.CENTER
        }
        clockWeatherHeader.gravity = gravity
        val textGravity = if (prefs.clockPosition == ClockPosition.TOP_LEFT) {
            Gravity.START
        } else {
            Gravity.CENTER_HORIZONTAL
        }
        dateTextView.gravity = textGravity
        weatherSummaryTextView.gravity = textGravity
        weatherDetailTextView.gravity = textGravity

        clockView.configure(
            style = prefs.clockStyle,
            use24Hour = prefs.use24HourFormat,
            scaleMultiplier = resolved.clockScaleMultiplier,
            primaryColor = resolved.primaryTextColor,
            accentColor = resolved.accentColor
        )

        dateTextView.setTextColor(resolved.secondaryTextColor)
        weatherSummaryTextView.setTextColor(resolved.primaryTextColor)
        weatherDetailTextView.setTextColor(resolved.accentColor)
        dockContainer.alpha = resolved.dockOpacity

        if (weather != null) {
            val tempRounded = kotlin.math.round(weather.temperatureC).toInt()
            val label = categoryLabel(weather.category)
            val cacheTag = if (weather.isFromCache) " · cached" else ""
            weatherSummaryTextView.text = "$tempRounded°C · $label$cacheTag"
            weatherDetailTextView.text =
                "${weather.locationLabel} · Wind ${weather.windSpeedKmh.toInt()} km/h"
        } else if (!prefs.weatherEffectsEnabled) {
            weatherSummaryTextView.text = context.getString(style.labelResId)
            weatherDetailTextView.text = "Weather visuals off"
        } else {
            weatherSummaryTextView.text = context.getString(R.string.weather_loading)
            weatherDetailTextView.text = prefs.manualCity
        }

        if (resolved.showWeatherCanvas) {
            wallpaperView.visibility = View.VISIBLE
            wallpaperView.applyState(
                style = style,
                weather = weather,
                windEnabled = prefs.windEffectsEnabled,
                intensityPercent = prefs.animationIntensity
            )
            wallpaperView.setActive(true)
        } else {
            wallpaperView.setActive(false)
            wallpaperView.visibility = View.GONE
        }
    }

    private fun categoryLabel(category: WeatherConditionCategory): String = when (category) {
        WeatherConditionCategory.CLEAR -> "Clear"
        WeatherConditionCategory.PARTLY_CLOUDY -> "Partly cloudy"
        WeatherConditionCategory.CLOUDY -> "Cloudy"
        WeatherConditionCategory.OVERCAST -> "Overcast"
        WeatherConditionCategory.FOG_MIST -> "Fog / Mist"
        WeatherConditionCategory.RAIN_LIGHT -> "Light rain"
        WeatherConditionCategory.RAIN_MODERATE -> "Rain"
        WeatherConditionCategory.RAIN_HEAVY -> "Heavy rain"
        WeatherConditionCategory.SNOW -> "Snow"
        WeatherConditionCategory.THUNDERSTORM -> "Thunderstorm"
    }

    private fun bindDockSlots() {
        dockSlots.forEachIndexed { index, imageView ->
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
            imageView.alpha = 0.55f
            imageView.setOnClickListener {
                openDrawerCallback?.invoke(index)
            }
            imageView.setOnLongClickListener(null)
        }
    }
}
