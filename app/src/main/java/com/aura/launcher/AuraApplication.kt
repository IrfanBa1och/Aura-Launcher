package com.aura.launcher

import android.app.Application
import com.aura.launcher.data.AppRepository
import com.aura.launcher.data.IconCache
import com.aura.launcher.data.PreferencesManager
import com.aura.launcher.data.WeatherRepository
import com.aura.launcher.data.WidgetStorageManager

class AuraApplication : Application() {

    lateinit var preferencesManager: PreferencesManager
        private set

    lateinit var iconCache: IconCache
        private set

    lateinit var appRepository: AppRepository
        private set

    lateinit var weatherRepository: WeatherRepository
        private set

    lateinit var widgetStorageManager: WidgetStorageManager
        private set

    override fun onCreate() {
        super.onCreate()
        preferencesManager = PreferencesManager(applicationContext)
        iconCache = IconCache(maxEntries = 120)
        appRepository = AppRepository(applicationContext, iconCache, preferencesManager)
        weatherRepository = WeatherRepository(applicationContext, preferencesManager)
        widgetStorageManager = WidgetStorageManager(applicationContext)
    }
}
