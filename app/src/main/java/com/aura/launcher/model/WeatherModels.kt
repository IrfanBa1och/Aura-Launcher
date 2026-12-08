package com.aura.launcher.model

enum class WeatherConditionCategory {
    CLEAR,
    PARTLY_CLOUDY,
    CLOUDY,
    OVERCAST,
    FOG_MIST,
    RAIN_LIGHT,
    RAIN_MODERATE,
    RAIN_HEAVY,
    SNOW,
    THUNDERSTORM
}

enum class TimeOfDayPhase {
    MORNING,
    AFTERNOON,
    EVENING,
    NIGHT
}

enum class WindStrength {
    CALM,
    LIGHT,
    MODERATE,
    STRONG,
    STORM
}

data class WeatherSnapshot(
    val temperatureC: Double,
    val weatherCode: Int,
    val category: WeatherConditionCategory,
    val windSpeedKmh: Double,
    val windDirectionDeg: Double,
    val windStrength: WindStrength,
    val isDay: Boolean,
    val locationLabel: String,
    val fetchedAtEpochMs: Long,
    val isFromCache: Boolean = false,
    val isLocationDenied: Boolean = false
)
