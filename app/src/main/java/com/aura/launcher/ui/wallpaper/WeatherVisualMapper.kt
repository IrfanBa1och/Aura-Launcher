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
            in 5..10 -> TimeOfDayPhase.MORNING
            in 11..16 -> TimeOfDayPhase.AFTERNOON
            in 17..19 -> TimeOfDayPhase.EVENING
            else -> TimeOfDayPhase.NIGHT
        }
    }

    fun resolveSkyGradient(
        style: LauncherStyle,
        phase: TimeOfDayPhase,
        category: WeatherConditionCategory?
    ): IntArray {
        if (style == LauncherStyle.MINIMAL) {
            return intArrayOf(Color.parseColor("#05070B"), Color.parseColor("#0D1117"))
        }
        if (style == LauncherStyle.PREMIUM_DARK) {
            return when (category) {
                WeatherConditionCategory.THUNDERSTORM ->
                    intArrayOf(Color.parseColor("#090C12"), Color.parseColor("#161E2E"))
                WeatherConditionCategory.RAIN_LIGHT,
                WeatherConditionCategory.RAIN_MODERATE,
                WeatherConditionCategory.RAIN_HEAVY ->
                    intArrayOf(Color.parseColor("#0B1320"), Color.parseColor("#18283B"))
                else ->
                    intArrayOf(Color.parseColor("#0B0F19"), Color.parseColor("#162136"))
            }
        }
        if (style == LauncherStyle.NATURAL) {
            return when (phase) {
                TimeOfDayPhase.MORNING ->
                    intArrayOf(Color.parseColor("#13383A"), Color.parseColor("#2B5852"))
                TimeOfDayPhase.AFTERNOON ->
                    intArrayOf(Color.parseColor("#153B33"), Color.parseColor("#24594B"))
                TimeOfDayPhase.EVENING ->
                    intArrayOf(Color.parseColor("#2D1E38"), Color.parseColor("#543344"))
                TimeOfDayPhase.NIGHT ->
                    intArrayOf(Color.parseColor("#09151E"), Color.parseColor("#132936"))
            }
        }
        if (style == LauncherStyle.SOFT_GLASS) {
            return when (phase) {
                TimeOfDayPhase.MORNING ->
                    intArrayOf(Color.parseColor("#232946"), Color.parseColor("#3E497A"))
                TimeOfDayPhase.AFTERNOON ->
                    intArrayOf(Color.parseColor("#1E3148"), Color.parseColor("#355070"))
                TimeOfDayPhase.EVENING ->
                    intArrayOf(Color.parseColor("#2B1E3D"), Color.parseColor("#5C374C"))
                TimeOfDayPhase.NIGHT ->
                    intArrayOf(Color.parseColor("#141122"), Color.parseColor("#241E38"))
            }
        }

        // Atmospheric, Dynamic Weather, Pebble Clock
        return when (category) {
            WeatherConditionCategory.THUNDERSTORM ->
                intArrayOf(Color.parseColor("#0D111A"), Color.parseColor("#1F2937"))
            WeatherConditionCategory.RAIN_HEAVY,
            WeatherConditionCategory.RAIN_MODERATE ->
                intArrayOf(Color.parseColor("#142232"), Color.parseColor("#263B52"))
            WeatherConditionCategory.RAIN_LIGHT ->
                intArrayOf(Color.parseColor("#1A2D42"), Color.parseColor("#2F4A66"))
            WeatherConditionCategory.OVERCAST ->
                intArrayOf(Color.parseColor("#26303D"), Color.parseColor("#3B4859"))
            WeatherConditionCategory.CLOUDY ->
                intArrayOf(Color.parseColor("#1E3148"), Color.parseColor("#355070"))
            WeatherConditionCategory.FOG_MIST ->
                intArrayOf(Color.parseColor("#25323B"), Color.parseColor("#425461"))
            WeatherConditionCategory.SNOW ->
                intArrayOf(Color.parseColor("#1F3347"), Color.parseColor("#3D5A73"))
            WeatherConditionCategory.PARTLY_CLOUDY,
            WeatherConditionCategory.CLEAR,
            null -> when (phase) {
                TimeOfDayPhase.MORNING ->
                    intArrayOf(Color.parseColor("#1B3B5A"), Color.parseColor("#3B6E8C"))
                TimeOfDayPhase.AFTERNOON ->
                    intArrayOf(Color.parseColor("#15436B"), Color.parseColor("#2E739E"))
                TimeOfDayPhase.EVENING ->
                    intArrayOf(Color.parseColor("#2C1E3E"), Color.parseColor("#7A444E"))
                TimeOfDayPhase.NIGHT ->
                    intArrayOf(Color.parseColor("#0B1324"), Color.parseColor("#182848"))
            }
        }
    }

    fun resolveStyle(
        style: LauncherStyle,
        weather: WeatherSnapshot?,
        weatherEffectsEnabled: Boolean
    ): ResolvedStyleConfig {
        val phase = currentTimePhase()
        val gradient = resolveSkyGradient(style, phase, weather?.category)
        val showCanvas = weatherEffectsEnabled && style != LauncherStyle.MINIMAL

        val primaryText = Color.parseColor("#F8FAFC")
        val secondaryText = Color.parseColor("#E2E8F0")
        val accent = when (style) {
            LauncherStyle.NATURAL -> Color.parseColor("#86EFAC")
            LauncherStyle.SOFT_GLASS -> Color.parseColor("#E9D5FF")
            LauncherStyle.PEBBLE_CLOCK -> Color.parseColor("#FDE68A")
            else -> Color.parseColor("#7DD3FC")
        }

        val dockOpacity = when (style) {
            LauncherStyle.MINIMAL -> 0.65f
            LauncherStyle.SOFT_GLASS -> 0.96f
            else -> 0.86f
        }

        val clockScale = when (style) {
            LauncherStyle.PEBBLE_CLOCK -> 1.22f
            LauncherStyle.MINIMAL -> 0.95f
            else -> 1.05f
        }

        return ResolvedStyleConfig(
            style = style,
            baseBackgroundColor = gradient[0],
            primaryTextColor = primaryText,
            secondaryTextColor = secondaryText,
            accentColor = accent,
            showWeatherCanvas = showCanvas,
            dockOpacity = dockOpacity,
            clockScaleMultiplier = clockScale
        )
    }
}
