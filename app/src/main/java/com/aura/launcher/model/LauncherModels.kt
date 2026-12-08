package com.aura.launcher.model

import android.content.ComponentName

data class AppEntry(
    val label: String,
    val packageName: String,
    val className: String,
    val componentName: ComponentName,
    val isHidden: Boolean = false
)
