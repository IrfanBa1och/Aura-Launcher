package com.aura.launcher.ui.wallpaper

import android.graphics.Color
import com.aura.launcher.model.LauncherStyle
import com.aura.launcher.model.ResolvedStyleConfig
import com.aura.launcher.model.TimeOfDayPhase
import com.aura.launcher.model.WeatherConditionCategory
import com.aura.launcher.model.WeatherSnapshot
import java.util.Calendar

object WeatherVisualMapper {

    fun currentTimePhase(): TimeOfDayPhase {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..11 -> TimeOfDayPhase.MORNING
            in 12..16 -> TimeOfDayPhase.AFTERNOON
            in 17..20 -> TimeOfDayPhase.EVENING
            else -> TimeOfDayPhase.NIGHT
        }
    }

    fun resolveStyle(
        style: LauncherStyle,
        weather: WeatherSnapshot?,
        weatherEffectsEnabled: Boolean
    ): ResolvedStyleConfig {
        val phase = currentTimePhase()
        val showCanvas = weatherEffectsEnabled && style != LauncherStyle.MINIMAL

        val baseBg = when (style) {
            LauncherStyle.MINIMAL -> Color.parseColor("#000000")
            LauncherStyle.PREMIUM_DARK -> Color.parseColor("#0D1117")
            LauncherStyle.SOFT_GLASS -> Color.parseColor("#17131F")
            LauncherStyle.NATURAL -> resolveNaturalColor(phase, weather?.category)
            LauncherStyle.ATMOSPHERIC,
            LauncherStyle.DYNAMIC_WEATHER,
            LauncherStyle.PEBBLE_CLOCK -> resolveWeatherTimeColor(phase, weather?.category)
        }

        val primaryText = Color.parseColor("#F8FAFC")
        val secondaryText = Color.parseColor("#CBD5E1")
        val accent = when (style) {
            LauncherStyle.NATURAL -> Color.parseColor("#86EFAC")
            LauncherStyle.SOFT_GLASS -> Color.parseColor("#E9D5FF")
            LauncherStyle.PEBBLE_CLOCK -> Color.parseColor("#FDE68A")
            else -> Color.parseColor("#7DD3FC")
        }

        val dockOpacity = when (style) {
            LauncherStyle.MINIMAL -> 0.55f
            LauncherStyle.SOFT_GLASS -> 0.92f
            else -> 0.78f
        }

        val clockScale = when (style) {
            LauncherStyle.PEBBLE_CLOCK -> 1.15f
            LauncherStyle.MINIMAL -> 0.92f
            else -> 1.0f
        }

        return ResolvedStyleConfig(
            style = style,
            baseBackgroundColor = baseBg,
            primaryTextColor = primaryText,
            secondaryTextColor = secondaryText,
            accentColor = accent,
            showWeatherCanvas = showCanvas,
            dockOpacity = dockOpacity,
            clockScaleMultiplier = clockScale
        )
    }

    private fun resolveNaturalColor(
        phase: TimeOfDayPhase,
        category: WeatherConditionCategory?
    ): Int {
        if (category == WeatherConditionCategory.THUNDERSTORM) {
            return Color.parseColor("#111827")
        }
        return when (phase) {
            TimeOfDayPhase.MORNING -> Color.parseColor("#132A2E")
            TimeOfDayPhase.AFTERNOON -> Color.parseColor("#162922")
            TimeOfDayPhase.EVENING -> Color.parseColor("#24192E")
            TimeOfDayPhase.NIGHT -> Color.parseColor("#090D16")
        }
    }

    private fun resolveWeatherTimeColor(
        phase: TimeOfDayPhase,
        category: WeatherConditionCategory?
    ): Int {
        return when (category) {
            WeatherConditionCategory.THUNDERSTORM -> Color.parseColor("#0F131A")
            WeatherConditionCategory.RAIN_HEAVY,
            WeatherConditionCategory.RAIN_MODERATE -> Color.parseColor("#131C26")
            WeatherConditionCategory.RAIN_LIGHT -> Color.parseColor("#15202B")
            WeatherConditionCategory.OVERCAST -> Color.parseColor("#1E242B")
            WeatherConditionCategory.CLOUDY -> Color.parseColor("#18222F")
            WeatherConditionCategory.FOG_MIST -> Color.parseColor("#1D262B")
            WeatherConditionCategory.SNOW -> Color.parseColor("#1B2836")
            WeatherConditionCategory.PARTLY_CLOUDY,
            WeatherConditionCategory.CLEAR,
            null -> when (phase) {
                TimeOfDayPhase.MORNING -> Color.parseColor("#162638")
                TimeOfDayPhase.AFTERNOON -> Color.parseColor("#13293D")
                TimeOfDayPhase.EVENING -> Color.parseColor("#251B33")
                TimeOfDayPhase.NIGHT -> Color.parseColor("#0D1117")
            }
        }
    }
}
