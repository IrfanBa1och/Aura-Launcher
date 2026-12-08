package com.aura.launcher.data

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.SharedPreferences

class WidgetStorageManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("aura_widget_prefs", Context.MODE_PRIVATE)

    var boundWidgetId: Int
        get() = prefs.getInt(KEY_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        set(value) = prefs.edit().putInt(KEY_WIDGET_ID, value).apply()

    fun clearWidget() {
        prefs.edit().remove(KEY_WIDGET_ID).apply()
    }

    companion object {
        private const val KEY_WIDGET_ID = "bound_appwidget_id"
    }
}
