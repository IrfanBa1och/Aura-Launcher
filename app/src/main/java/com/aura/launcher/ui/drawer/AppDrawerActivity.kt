package com.aura.launcher.ui.drawer

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.aura.launcher.AuraApplication
import com.aura.launcher.R
import com.aura.launcher.databinding.ActivityAppDrawerBinding
import com.aura.launcher.model.AppEntry
import com.aura.launcher.receiver.PackageChangeReceiver
import kotlinx.coroutines.launch

class AppDrawerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAppDrawerBinding
    private lateinit var adapter: AppDrawerAdapter
    private var allApps: List<AppEntry> = emptyList()
    private var pickForDock: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAppDrawerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        pickForDock = intent.getBooleanExtra(EXTRA_PICK_FOR_DOCK, false)
        val app = application as AuraApplication

        binding.drawerSearchEditText.visibility =
            if (app.preferencesManager.showDrawerSearch) View.VISIBLE else View.GONE

        adapter = AppDrawerAdapter(
            appRepository = app.appRepository,
            onAppClick = { entry ->
                if (pickForDock) {
                    val result = Intent().apply {
                        putExtra(EXTRA_SELECTED_PACKAGE, entry.packageName)
                        putExtra(EXTRA_SELECTED_CLASS, entry.className)
                    }
                    setResult(Activity.RESULT_OK, result)
                    finish()
                } else {
                    app.appRepository.launchApp(entry.componentName)
                }
            },
            onAppLongClick = { entry ->
                showAppOptionsDialog(entry)
                true
            }
        )

        binding.drawerRecyclerView.layoutManager = GridLayoutManager(this, 4)
        binding.drawerRecyclerView.setHasFixedSize(true)
        binding.drawerRecyclerView.adapter = adapter

        binding.drawerSearchEditText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyFilter(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        binding.restoreHiddenButton.setOnClickListener {
            app.preferencesManager.clearHiddenPackages()
            reloadApps()
        }

        PackageChangeReceiver.onPackagesChanged = {
            runOnUiThread { reloadApps() }
        }

        reloadApps()
    }

    override fun onDestroy() {
        PackageChangeReceiver.onPackagesChanged = null
        super.onDestroy()
    }

    private fun reloadApps() {
        val app = application as AuraApplication
        binding.restoreHiddenButton.visibility =
            if (app.preferencesManager.hiddenPackages.isNotEmpty()) View.VISIBLE else View.GONE

        lifecycleScope.launch {
            allApps = app.appRepository.loadLaunchableApps(includeHidden = false)
            applyFilter(binding.drawerSearchEditText.text?.toString().orEmpty())
        }
    }

    private fun applyFilter(query: String) {
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            allApps
        } else {
            allApps.filter { it.label.lowercase().contains(q) }
        }
        adapter.submitList(filtered)
        binding.drawerEmptyTextView.visibility =
            if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showAppOptionsDialog(entry: AppEntry) {
        val app = application as AuraApplication
        val options = arrayOf(
            getString(R.string.app_info),
            getString(R.string.hide_app),
            getString(R.string.uninstall_app)
        )
        AlertDialog.Builder(this)
            .setTitle(entry.label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> app.appRepository.openAppInfo(entry.packageName)
                    1 -> {
                        app.preferencesManager.hidePackage(entry.packageName)
                        reloadApps()
                    }
                    2 -> app.appRepository.requestUninstall(entry.packageName)
                }
            }
            .show()
    }

    companion object {
        const val EXTRA_PICK_FOR_DOCK = "pick_for_dock"
        const val EXTRA_SELECTED_PACKAGE = "selected_package"
        const val EXTRA_SELECTED_CLASS = "selected_class"
    }
}
