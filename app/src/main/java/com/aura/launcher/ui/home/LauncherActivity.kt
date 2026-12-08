package com.aura.launcher.ui.home

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.aura.launcher.AuraApplication
import com.aura.launcher.databinding.ActivityLauncherBinding
import com.aura.launcher.ui.drawer.AppDrawerActivity
import com.aura.launcher.ui.settings.SettingsActivity
import com.aura.launcher.ui.widgets.AuraAppWidgetHost
import kotlinx.coroutines.launch
import kotlin.math.abs

class LauncherActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLauncherBinding
    private lateinit var workspaceController: HomeWorkspaceController
    private lateinit var appWidgetHost: AuraAppWidgetHost
    private lateinit var appWidgetManager: AppWidgetManager
    private lateinit var gestureDetector: GestureDetector

    private var pendingDockSlot: Int? = null

    private val timeTickReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (::workspaceController.isInitialized) {
                workspaceController.refreshClockAndDate()
            }
        }
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val app = application as AuraApplication
        if (granted) {
            refreshWeatherAsync(force = true)
        } else {
            val cached = app.weatherRepository.getCachedWeather()
            workspaceController.updateWeather(cached?.copy(isLocationDenied = true))
        }
    }

    private val drawerResultLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val pkg = result.data?.getStringExtra(AppDrawerActivity.EXTRA_SELECTED_PACKAGE)
            val cls = result.data?.getStringExtra(AppDrawerActivity.EXTRA_SELECTED_CLASS)
            val slot = pendingDockSlot
            pendingDockSlot = null
            if (pkg != null && cls != null && slot != null) {
                val app = application as AuraApplication
                app.preferencesManager.setDockComponent(slot, ComponentName(pkg, cls))
                workspaceController.renderImmediateState()
            }
        } else {
            pendingDockSlot = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLauncherBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val app = application as AuraApplication
        appWidgetManager = AppWidgetManager.getInstance(this)
        appWidgetHost = AuraAppWidgetHost(this, AuraAppWidgetHost.HOST_ID)

        val dockViews = listOf(
            binding.dockSlot0,
            binding.dockSlot1,
            binding.dockSlot2,
            binding.dockSlot3
        )

        workspaceController = HomeWorkspaceController(
            context = this,
            prefs = app.preferencesManager,
            appRepository = app.appRepository,
            homeRootLayout = binding.homeRootLayout,
            wallpaperView = binding.wallpaperView,
            clockWeatherHeader = binding.clockWeatherHeader,
            clockView = binding.clockView,
            dateTextView = binding.dateTextView,
            weatherSummaryTextView = binding.weatherSummaryTextView,
            weatherDetailTextView = binding.weatherDetailTextView,
            dockContainer = binding.dockContainer,
            dockSlots = dockViews
        )

        workspaceController.openDrawerCallback = { slot ->
            openAppDrawer(slot)
        }

        val initialCachedWeather = app.weatherRepository.getCachedWeather()
        workspaceController.updateWeather(initialCachedWeather)
        workspaceController.renderImmediateState()

        setupControls()
        setupSwipeGesture()
        restoreBoundWidgetIfAny()

        lifecycleScope.launch {
            val installed = app.appRepository.loadLaunchableApps(includeHidden = false)
            workspaceController.seedDefaultDockIfEmpty(installed)
        }

        refreshWeatherAsync(force = false)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        val app = application as AuraApplication
        workspaceController.updateWeather(app.weatherRepository.getCachedWeather())
        workspaceController.renderImmediateState()
        restoreBoundWidgetIfAny()
    }

    override fun onStart() {
        super.onStart()
        appWidgetHost.startListening()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        registerReceiver(timeTickReceiver, filter)
    }

    override fun onResume() {
        super.onResume()
        val app = application as AuraApplication
        val latestCached = app.weatherRepository.getCachedWeather()
        workspaceController.updateWeather(latestCached)
        workspaceController.renderImmediateState()
        restoreBoundWidgetIfAny()
        refreshWeatherAsync(force = false)
    }

    override fun onPause() {
        binding.wallpaperView.setActive(false)
        super.onPause()
    }

    override fun onStop() {
        try {
            unregisterReceiver(timeTickReceiver)
        } catch (_: IllegalArgumentException) {
        }
        appWidgetHost.stopListening()
        super.onStop()
    }

    @Deprecated("Launcher home screen handles back press as a no-op")
    override fun onBackPressed() {
        // Intentional no-op on HOME activity
    }

    private fun setupControls() {
        binding.openDrawerButton.setOnClickListener {
            openAppDrawer(targetDockSlot = null)
        }
        binding.openSettingsButton.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.weatherSummaryTextView.setOnClickListener {
            refreshWeatherAsync(force = true)
        }
    }

    private fun setupSwipeGesture() {
        gestureDetector = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float
                ): Boolean {
                    val app = application as AuraApplication
                    if (!app.preferencesManager.swipeDrawerGestureEnabled) return false
                    if (e1 == null) return false
                    val dy = e2.y - e1.y
                    if (dy < -140f && abs(velocityY) > 250f && abs(dy) > abs(e2.x - e1.x)) {
                        openAppDrawer(targetDockSlot = null)
                        return true
                    }
                    return false
                }
            }
        )
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::gestureDetector.isInitialized) {
            gestureDetector.onTouchEvent(ev)
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun openAppDrawer(targetDockSlot: Int?) {
        pendingDockSlot = targetDockSlot
        val intent = Intent(this, AppDrawerActivity::class.java).apply {
            putExtra(AppDrawerActivity.EXTRA_PICK_FOR_DOCK, targetDockSlot != null)
        }
        if (targetDockSlot != null) {
            drawerResultLauncher.launch(intent)
        } else {
            startActivity(intent)
        }
    }

    private fun restoreBoundWidgetIfAny() {
        val app = application as AuraApplication
        val widgetId = app.widgetStorageManager.boundWidgetId
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            binding.widgetContainer.removeAllViews()
            binding.widgetContainer.visibility = FrameLayout.GONE
            return
        }

        val info = appWidgetManager.getAppWidgetInfo(widgetId)
        if (info == null) {
            app.widgetStorageManager.clearWidget()
            binding.widgetContainer.removeAllViews()
            binding.widgetContainer.visibility = FrameLayout.GONE
            return
        }

        try {
            val hostView = appWidgetHost.createView(applicationContext, widgetId, info)
            binding.widgetContainer.removeAllViews()
            binding.widgetContainer.addView(
                hostView,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            binding.widgetContainer.visibility = FrameLayout.VISIBLE
        } catch (_: Exception) {
            binding.widgetContainer.removeAllViews()
            binding.widgetContainer.visibility = FrameLayout.GONE
        }
    }

    private fun refreshWeatherAsync(force: Boolean) {
        val app = application as AuraApplication
        if (!app.preferencesManager.weatherEffectsEnabled) return

        lifecycleScope.launch {
            val snapshot = app.weatherRepository.getWeather(forceRefresh = force)
            if (snapshot != null) {
                workspaceController.updateWeather(snapshot)
            }
        }
    }

    fun requestLocationPermissionIfNeeded() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        } else {
            refreshWeatherAsync(force = true)
        }
    }
}
