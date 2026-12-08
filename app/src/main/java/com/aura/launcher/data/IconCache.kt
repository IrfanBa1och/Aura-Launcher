package com.aura.launcher.data

import android.content.ComponentName
import android.graphics.drawable.Drawable
import android.util.LruCache

class IconCache(maxEntries: Int = 120) {

    private val cache = object : LruCache<String, Drawable>(maxEntries) {
        override fun sizeOf(key: String, value: Drawable): Int = 1
    }

    fun get(componentName: ComponentName): Drawable? = cache.get(componentName.flattenToString())

    fun put(componentName: ComponentName, drawable: Drawable) {
        cache.put(componentName.flattenToString(), drawable)
    }

    fun removePackage(packageName: String) {
        val prefix = "$packageName/"
        val keysToRemove = cache.snapshot().keys.filter { it.startsWith(prefix) }
        for (key in keysToRemove) {
            cache.remove(key)
        }
    }

    fun clear() {
        cache.evictAll()
    }
}
