package com.aura.launcher.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aura.launcher.AuraApplication

class PackageChangeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val pkg = intent.data?.schemeSpecificPart ?: return
        val app = context.applicationContext as? AuraApplication ?: return

        if (action == Intent.ACTION_PACKAGE_REMOVED ||
            action == Intent.ACTION_PACKAGE_REPLACED ||
            action == Intent.ACTION_PACKAGE_ADDED
        ) {
            app.iconCache.removePackage(pkg)
            onPackagesChanged?.invoke()
        }
    }

    companion object {
        var onPackagesChanged: (() -> Unit)? = null
    }
}
