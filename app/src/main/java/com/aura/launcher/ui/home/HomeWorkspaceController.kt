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

    fun renderImmediateState() {
        updateDateText()
        bindDockSlots()
        applyVisuals(latestWeather)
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
        val formatter = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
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
            com.aura.launcher.model.ClockPosition.TOP_LEFT -> Gravity.START or Gravity.TOP
            com.aura.launcher.model.ClockPosition.TOP_CENTER -> Gravity.CENTER_HORIZONTAL or Gravity.TOP
            com.aura.launcher.model.ClockPosition.CENTER -> Gravity.CENTER
        }
        clockWeatherHeader.gravity = gravity
        dateTextView.gravity = if (gravity == Gravity.CENTER_HORIZONTAL or Gravity.TOP) {
            Gravity.CENTER_HORIZONTAL
        } else {
            Gravity.START
        }
        weatherSummaryTextView.gravity = dateTextView.gravity
        weatherDetailTextView.gravity = dateTextView.gravity

        clockView.configure(
            style = prefs.clockStyle,
            use24Hour = prefs.use24HourFormat,
            scaleMultiplier = resolved.clockScaleMultiplier,
            primaryColor = resolved.primaryTextColor,
            accentColor = resolved.accentColor
        )

        dateTextView.setTextColor(resolved.secondaryTextColor)
        weatherSummaryTextView.setTextColor(resolved.primaryTextColor)
        weatherDetailTextView.setTextColor(resolved.secondaryTextColor)
        dockContainer.alpha = resolved.dockOpacity

        if (weather != null) {
            val tempRounded = kotlin.math.round(weather.temperatureC).toInt()
            val label = categoryLabel(weather.category)
            val cacheTag = if (weather.isFromCache) " (cached)" else ""
            weatherSummaryTextView.text = "$tempRounded°C · $label$cacheTag"
            weatherDetailTextView.text =
                "${weather.locationLabel} · Wind ${weather.windSpeedKmh.toInt()} km/h (${weather.windStrength.name.lowercase()})"
        } else if (!prefs.weatherEffectsEnabled) {
            weatherSummaryTextView.text = context.getString(R.string.app_name)
            weatherDetailTextView.text = ""
        } else {
            weatherSummaryTextView.text = context.getString(R.string.weather_unavailable)
            weatherDetailTextView.text = if (prefs.manualCity.isNotBlank()) prefs.manualCity else ""
        }

        if (resolved.showWeatherCanvas) {
            wallpaperView.visibility = View.VISIBLE
            wallpaperView.applyState(
                baseColor = resolved.baseBackgroundColor,
                weather = weather,
                windEnabled = prefs.windEffectsEnabled,
                intensityPercent = prefs.animationIntensity
            )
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
                        prefs.setDockComponent(index, null)
                        bindDockSlots()
                        true
                    }
                    return@forEachIndexed
                }
            }
            // Empty dock slot opens app drawer or allows quick assignment
            imageView.setImageResource(android.R.drawable.ic_menu_add)
            imageView.alpha = 0.45f
            imageView.setOnClickListener {
                openDrawerCallback?.invoke(index)
            }
            imageView.setOnLongClickListener(null)
        }
    }

    var openDrawerCallback: ((targetDockSlot: Int?) -> Unit)? = null
}
