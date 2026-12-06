package com.irfan.aura

import android.app.Application
import android.content.Context
import java.io.PrintWriter
import java.io.StringWriter

class AuraApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                prefs.edit().putString(KEY_LAST_CRASH, sw.toString()).commit()
            } catch (_: Throwable) {
                // Ignore secondary failures inside crash handler
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        const val PREFS_NAME = "aura_prefs"
        const val KEY_LAST_CRASH = "last_crash_trace"
    }
}
