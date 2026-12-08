package com.aura.launcher.model

import androidx.annotation.ColorInt
import com.aura.launcher.R

enum class LauncherStyle(val id: String, val labelResId: Int) {
    MINIMAL("minimal", R.string.style_minimal),
    ATMOSPHERIC("atmospheric", R.string.style_atmospheric),
    PREMIUM_DARK("premium_dark", R.string.style_premium_dark),
    SOFT_GLASS("soft_glass", R.string.style_soft_glass),
    NATURAL("natural", R.string.style_natural),
    DYNAMIC_WEATHER("dynamic_weather", R.string.style_dynamic_weather),
    PEBBLE_CLOCK("pebble_clock", R.string.style_pebble_clock);

    companion object {
        fun fromId(id: String?): LauncherStyle =
            entries.firstOrNull { it.id == id } ?: PREMIUM_DARK
    }
}

enum class ClockStyle(val id: String, val labelResId: Int) {
    DIGITAL_CLEAN("digital_clean", R.string.clock_style_digital_clean),
    DIGITAL_BOLD("digital_bold", R.string.clock_style_digital_bold),
    ANALOG("analog", R.string.clock_style_analog);

    companion object {
        fun fromId(id: String?): ClockStyle =
            entries.firstOrNull { it.id == id } ?: DIGITAL_CLEAN
    }
}

enum class ClockPosition(val id: String, val labelResId: Int) {
    TOP_LEFT("top_left", R.string.clock_pos_top_left),
    TOP_CENTER("top_center", R.string.clock_pos_top_center),
    CENTER("center", R.string.clock_pos_center);

    companion object {
        fun fromId(id: String?): ClockPosition =
            entries.firstOrNull { it.id == id } ?: TOP_LEFT
    }
}

data class ResolvedStyleConfig(
    val style: LauncherStyle,
    @ColorInt val baseBackgroundColor: Int,
    @ColorInt val primaryTextColor: Int,
    @ColorInt val secondaryTextColor: Int,
    @ColorInt val accentColor: Int,
    val showWeatherCanvas: Boolean,
    val dockOpacity: Float,
    val clockScaleMultiplier: Float
)
