package com.aura.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import com.aura.launcher.model.AppEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppRepository(
    private val context: Context,
    private val iconCache: IconCache,
    private val preferencesManager: PreferencesManager
) {

    suspend fun loadLaunchableApps(includeHidden: Boolean = false): List<AppEntry> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val queryIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }

            val resolveInfos = pm.queryIntentActivities(queryIntent, 0)
            val hiddenSet = preferencesManager.hiddenPackages
            val ownPackage = context.packageName

            resolveInfos
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    val cls = info.activityInfo?.name ?: return@mapNotNull null
                    if (pkg == ownPackage) return@mapNotNull null

                    val isHidden = hiddenSet.contains(pkg)
                    if (!includeHidden && isHidden) return@mapNotNull null

                    val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
                    val component = ComponentName(pkg, cls)

                    AppEntry(
                        label = label,
                        packageName = pkg,
                        className = cls,
                        componentName = component,
                        isHidden = isHidden
                    )
                }
                .distinctBy { it.componentName }
                .sortedBy { it.label.lowercase() }
        }

    fun getIcon(componentName: ComponentName): Drawable? {
        iconCache.get(componentName)?.let { return it }
        return try {
            val drawable = context.packageManager.getActivityIcon(componentName)
            iconCache.put(componentName, drawable)
            drawable
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    fun launchApp(componentName: ComponentName): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                component = componentName
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            Toast.makeText(context, "Unable to open application", Toast.LENGTH_SHORT).show()
            false
        }
    }

    fun openAppInfo(packageName: String) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Unable to open app info", Toast.LENGTH_SHORT).show()
        }
    }

    fun requestUninstall(packageName: String) {
        try {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Unable to uninstall application", Toast.LENGTH_SHORT).show()
        }
    }
}
