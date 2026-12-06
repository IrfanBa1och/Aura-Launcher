package com.irfan.aura

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import java.util.Locale

data class AppInfo(
    val label: String,
    val packageName: String
)

class AppRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences(AuraApplication.PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAllLaunchableApps(): List<AppInfo> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val myPackage = context.packageName
        val seen = HashSet<String>()
        val result = ArrayList<AppInfo>(resolveInfos.size)

        for (ri in resolveInfos) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == myPackage || !seen.add(pkg)) continue
            val label = ri.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: pkg
            result.add(AppInfo(label = label, packageName = pkg))
        }

        result.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        return result
    }

    fun getFavorites(allApps: List<AppInfo>): List<AppInfo> {
        val appMap = allApps.associateBy { it.packageName }
        val saved = prefs.getString(KEY_FAVORITES, null)

        if (saved != null) {
            if (saved.isEmpty()) return emptyList()
            return saved.split(",")
                .mapNotNull { appMap[it] }
                .take(8)
        }

        // First launch defaults: WhatsApp, Chrome, Camera, Gallery, Notes, Maps, Files, Settings
        val preferredPackages = listOf(
            "com.whatsapp",
            "com.android.chrome",
            "com.transsion.camera",
            "com.android.camera",
            "com.android.camera2",
            "com.google.android.apps.photos",
            "com.transsion.gallery",
            "com.android.gallery3d",
            "com.google.android.keep",
            "com.transsion.notebook",
            "com.google.android.apps.maps",
            "com.google.android.apps.nbu.files",
            "com.android.documentsui",
            "com.android.settings"
        )

        val picked = ArrayList<AppInfo>(8)
        for (pkg in preferredPackages) {
            val found = appMap[pkg]
            if (found != null && picked.none { it.packageName == found.packageName }) {
                picked.add(found)
                if (picked.size == 8) break
            }
        }

        // Fill remaining slots up to 8 with popular/first installed apps if fewer than 8 matched
        if (picked.size < 8) {
            for (app in allApps) {
                if (picked.none { it.packageName == app.packageName }) {
                    picked.add(app)
                    if (picked.size == 8) break
                }
            }
        }

        saveFavorites(picked.map { it.packageName })
        return picked
    }

    fun addFavorite(packageName: String) {
        val current = getSavedFavoritePackages().toMutableList()
        if (!current.contains(packageName)) {
            if (current.size >= 8) {
                current.removeAt(current.lastIndex)
            }
            current.add(packageName)
            saveFavorites(current)
        }
    }

    fun removeFavorite(packageName: String) {
        val current = getSavedFavoritePackages().toMutableList()
        if (current.remove(packageName)) {
            saveFavorites(current)
        }
    }

    private fun getSavedFavoritePackages(): List<String> {
        val saved = prefs.getString(KEY_FAVORITES, "") ?: ""
        return if (saved.isEmpty()) emptyList() else saved.split(",")
    }

    private fun saveFavorites(packages: List<String>) {
        prefs.edit().putString(KEY_FAVORITES, packages.joinToString(",")).apply()
    }

    fun resolveDockPackages(allApps: List<AppInfo>): List<DockSlot> {
        val pm = context.packageManager
        val appMap = allApps.associateBy { it.packageName }

        fun findByIntent(intent: Intent, fallbackKeywords: List<String>): String? {
            val ri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            val pkg = ri?.activityInfo?.packageName
            if (pkg != null && pkg != "android" && appMap.containsKey(pkg)) return pkg
            return allApps.firstOrNull { app ->
                fallbackKeywords.any { kw -> app.packageName.lowercase(Locale.US).contains(kw) }
            }?.packageName
        }

        val phonePkg = findByIntent(Intent(Intent.ACTION_DIAL), listOf("dialer", "phone", "contacts"))
        val msgPkg = findByIntent(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING),
            listOf("messaging", "mms", "sms", "messages")
        )
        val camPkg = findByIntent(Intent(MediaStore.ACTION_IMAGE_CAPTURE), listOf("camera"))
        val settingsPkg = if (appMap.containsKey("com.android.settings")) {
            "com.android.settings"
        } else {
            allApps.firstOrNull { it.packageName.lowercase(Locale.US).contains("settings") }?.packageName
        }

        return listOf(
            DockSlot("Phone", phonePkg, Intent(Intent.ACTION_DIAL)),
            DockSlot("Messages", msgPkg, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING)),
            DockSlot("Camera", camPkg, Intent(MediaStore.ACTION_IMAGE_CAPTURE)),
            DockSlot("Settings", settingsPkg, Intent(android.provider.Settings.ACTION_SETTINGS))
        )
    }

    data class DockSlot(
        val title: String,
        val packageName: String?,
        val fallbackIntent: Intent
    )

    companion object {
        private const val KEY_FAVORITES = "favorite_packages"
    }
}
