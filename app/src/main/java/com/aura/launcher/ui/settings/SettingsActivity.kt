package com.aura.launcher.ui.settings

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.aura.launcher.AuraApplication
import com.aura.launcher.databinding.ActivitySettingsBinding
import com.aura.launcher.model.ClockPosition
import com.aura.launcher.model.ClockStyle
import com.aura.launcher.model.LauncherStyle
import com.aura.launcher.ui.widgets.AuraAppWidgetHost
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var appWidgetManager: AppWidgetManager
    private lateinit var appWidgetHost: AuraAppWidgetHost
    private var pendingWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            triggerWeatherRefresh(force = true)
        } else {
            Toast.makeText(
                this,
                "Location denied — using manual city or cached weather.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private val widgetPickLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val widgetId = result.data?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (result.resultCode == Activity.RESULT_OK && widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            val info = appWidgetManager.getAppWidgetInfo(widgetId)
            if (info?.configure != null) {
                pendingWidgetId = widgetId
                val configureIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
                    component = info.configure
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                }
                try {
                    widgetConfigureLauncher.launch(configureIntent)
                } catch (_: Exception) {
                    finalizeWidgetId(widgetId)
                }
            } else {
                finalizeWidgetId(widgetId)
            }
        } else if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            appWidgetHost.deleteAppWidgetId(widgetId)
        }
    }

    private val widgetConfigureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val widgetId = pendingWidgetId
        pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            if (result.resultCode == Activity.RESULT_OK) {
                finalizeWidgetId(widgetId)
            } else {
                appWidgetHost.deleteAppWidgetId(widgetId)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        appWidgetManager = AppWidgetManager.getInstance(this)
        appWidgetHost = AuraAppWidgetHost(this, AuraAppWidgetHost.HOST_ID)

        val app = application as AuraApplication
        val prefs = app.preferencesManager

        setupSpinners(prefs)
        bindInitialValues(prefs)
        wireListeners(prefs)
    }

    private fun setupSpinners(prefs: com.aura.launcher.data.PreferencesManager) {
        val styleNames = LauncherStyle.entries.map { getString(it.labelResId) }
        binding.styleSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            styleNames
        )
        binding.styleSpinner.setSelection(LauncherStyle.entries.indexOf(prefs.launcherStyle).coerceAtLeast(0))

        val clockStyleNames = ClockStyle.entries.map { getString(it.labelResId) }
        binding.clockStyleSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            clockStyleNames
        )
        binding.clockStyleSpinner.setSelection(ClockStyle.entries.indexOf(prefs.clockStyle).coerceAtLeast(0))

        val clockPosNames = ClockPosition.entries.map { getString(it.labelResId) }
        binding.clockPositionSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            clockPosNames
        )
        binding.clockPositionSpinner.setSelection(ClockPosition.entries.indexOf(prefs.clockPosition).coerceAtLeast(0))
    }

    private fun bindInitialValues(prefs: com.aura.launcher.data.PreferencesManager) {
        binding.animationIntensitySeekBar.progress = prefs.animationIntensity
        binding.use24HourCheckBox.isChecked = prefs.use24HourFormat
        binding.weatherEffectsCheckBox.isChecked = prefs.weatherEffectsEnabled
        binding.windEffectsCheckBox.isChecked = prefs.windEffectsEnabled
        binding.manualCityEditText.setText(prefs.manualCity)
        binding.drawerSearchCheckBox.isChecked = prefs.showDrawerSearch
        binding.swipeDrawerCheckBox.isChecked = prefs.swipeDrawerGestureEnabled
    }

    private fun wireListeners(prefs: com.aura.launcher.data.PreferencesManager) {
        binding.styleSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                prefs.launcherStyle = LauncherStyle.entries[position]
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        binding.clockStyleSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                prefs.clockStyle = ClockStyle.entries[position]
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        binding.clockPositionSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                prefs.clockPosition = ClockPosition.entries[position]
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        binding.animationIntensitySeekBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) prefs.animationIntensity = progress
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            }
        )

        binding.use24HourCheckBox.setOnCheckedChangeListener { _, isChecked ->
            prefs.use24HourFormat = isChecked
        }
        binding.weatherEffectsCheckBox.setOnCheckedChangeListener { _, isChecked ->
            prefs.weatherEffectsEnabled = isChecked
        }
        binding.windEffectsCheckBox.setOnCheckedChangeListener { _, isChecked ->
            prefs.windEffectsEnabled = isChecked
        }
        binding.drawerSearchCheckBox.setOnCheckedChangeListener { _, isChecked ->
            prefs.showDrawerSearch = isChecked
        }
        binding.swipeDrawerCheckBox.setOnCheckedChangeListener { _, isChecked ->
            prefs.swipeDrawerGestureEnabled = isChecked
        }

        binding.requestLocationButton.setOnClickListener {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                triggerWeatherRefresh(force = true)
            } else {
                locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }

        binding.refreshWeatherButton.setOnClickListener {
            val cityInput = binding.manualCityEditText.text?.toString()?.trim().orEmpty()
            val app = application as AuraApplication
            if (cityInput.isNotEmpty() && cityInput != prefs.manualCity) {
                lifecycleScope.launch {
                    app.weatherRepository.updateManualCityAndFetch(cityInput)
                    Toast.makeText(
                        this@SettingsActivity,
                        "Updated location to $cityInput",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                triggerWeatherRefresh(force = true)
            }
        }

        binding.addWidgetButton.setOnClickListener {
            startWidgetPicker()
        }

        binding.removeWidgetButton.setOnClickListener {
            val app = application as AuraApplication
            val oldId = app.widgetStorageManager.boundWidgetId
            if (oldId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                appWidgetHost.deleteAppWidgetId(oldId)
                app.widgetStorageManager.clearWidget()
                Toast.makeText(this, "Widget removed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun triggerWeatherRefresh(force: Boolean) {
        val app = application as AuraApplication
        lifecycleScope.launch {
            app.weatherRepository.getWeather(forceRefresh = force)
            Toast.makeText(this@SettingsActivity, "Weather check complete", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startWidgetPicker() {
        val app = application as AuraApplication
        val previousId = app.widgetStorageManager.boundWidgetId
        if (previousId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            appWidgetHost.deleteAppWidgetId(previousId)
            app.widgetStorageManager.clearWidget()
        }

        val widgetId = appWidgetHost.allocateAppWidgetId()
        val pickIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        }
        try {
            widgetPickLauncher.launch(pickIntent)
        } catch (_: Exception) {
            appWidgetHost.deleteAppWidgetId(widgetId)
            Toast.makeText(
                this,
                "Widget picker unavailable on this device/ROM",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun finalizeWidgetId(widgetId: Int) {
        val app = application as AuraApplication
        app.widgetStorageManager.boundWidgetId = widgetId
        Toast.makeText(this, "Widget added to home screen", Toast.LENGTH_SHORT).show()
    }
}
