package com.irfan.aura

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.PrintWriter
import java.io.StringWriter
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class MainActivity : Activity() {

    private lateinit var rootContainer: FrameLayout
    private lateinit var skyView: SkyView
    private lateinit var homeOverlay: LinearLayout
    private lateinit var searchPillBar: LinearLayout
    private lateinit var dateTextView: TextView
    private lateinit var weatherChipView: TextView
    private lateinit var clockView: ClockView
    private lateinit var favoritesGrid: GridLayout
    private lateinit var dockContainer: LinearLayout

    // Stage B / Stage 2: App Drawer views
    private lateinit var drawerOverlay: FrameLayout
    private lateinit var searchEditText: EditText
    private lateinit var appListView: ListView
    private lateinit var letterRailView: LetterRailView
    private lateinit var letterBubbleView: TextView
    private lateinit var drawerAdapter: DrawerListAdapter

    private lateinit var appRepository: AppRepository
    private var allApps: List<AppInfo> = emptyList()
    private var isDrawerOpen = false
    private var isActivityActive = false

    private var topInsetPx = 0
    private var bottomInsetPx = 0

    private var isTimeReceiverRegistered = false
    private var isPackageReceiverRegistered = false

    private val timeTickReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshTimeAndSky()
        }
    }

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            BlobIconHelper.clearCache()
            reloadAppsAndUi()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Immediate solid sky background so screen is never plain black
        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#1F2D5C"))
        }
        setContentView(rootContainer)

        try {
            setupEdgeToEdgeWindow()

            val prefs = getSharedPreferences(AuraApplication.PREFS_NAME, Context.MODE_PRIVATE)
            val previousCrash = prefs.getString(AuraApplication.KEY_LAST_CRASH, null)
            if (!previousCrash.isNullOrEmpty()) {
                showCrashRecoveryView(previousCrash)
                return
            }

            initializeLauncherUi()
        } catch (t: Throwable) {
            showRuntimeExceptionView(t)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::skyView.isInitialized && isActivityActive && !isDrawerOpen) {
            skyView.handleForwardedTouch(ev)
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun setupEdgeToEdgeWindow() {
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )

        rootContainer.setOnApplyWindowInsetsListener { _, insets ->
            @Suppress("DEPRECATION")
            topInsetPx = insets.systemWindowInsetTop
            @Suppress("DEPRECATION")
            bottomInsetPx = insets.systemWindowInsetBottom
            applyInsetsToLayouts()
            insets
        }
    }

    private fun applyInsetsToLayouts() {
        if (::homeOverlay.isInitialized) {
            homeOverlay.setPadding(dp(20), topInsetPx + dp(10), dp(20), bottomInsetPx + dp(16))
        }
        if (::drawerOverlay.isInitialized) {
            drawerOverlay.setPadding(dp(16), topInsetPx + dp(12), dp(8), bottomInsetPx + dp(12))
        }
    }

    private fun initializeLauncherUi() {
        rootContainer.removeAllViews()
        appRepository = AppRepository(this)

        // 1. Sky Background Canvas
        skyView = SkyView(this)
        rootContainer.addView(
            skyView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        // 2. Home Screen Overlay in exact Stage 2 order:
        // search bar -> date row with weather chip -> sun/moon arc -> big clock -> favorites grid -> dock
        homeOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), topInsetPx + dp(10), dp(20), bottomInsetPx + dp(16))
        }
        rootContainer.addView(
            homeOverlay,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        buildSearchBar()
        buildTopBar()

        // Space for upper sun/moon arc
        val arcSpacer = View(this)
        homeOverlay.addView(arcSpacer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(112)))

        buildClockSection()

        // Flexible spacer between clock and favorites grid
        val lowerSpacer = View(this)
        homeOverlay.addView(lowerSpacer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        buildFavoritesSection()
        buildDockSection()

        // 3. App Drawer Overlay
        buildAppDrawerOverlay()

        // 4. Gestures: Swipe up to open drawer, long press empty space for Settings
        attachHomeGestures()

        // 5. Load Apps, Time & Weather
        reloadAppsAndUi()
        refreshTimeAndSky()
        val cachedWeather = WeatherRepository.getCachedWeather(this)
        weatherChipView.text = cachedWeather.chipText
        WeatherRepository.fetchIfNeeded(this, force = false) { data ->
            weatherChipView.text = data.chipText
            skyView.invalidate()
        }
    }

    private fun buildSearchBar() {
        searchPillBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(14), 0)
            // Frosted pill: 44dp high, 18% white fill (~46 alpha), 1dp 28% white border (~71 alpha)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(22).toFloat()
                setColor(Color.argb(46, 255, 255, 255))
                setStroke(dp(1), Color.argb(71, 255, 255, 255))
            }
            setOnClickListener {
                openAppDrawer(focusSearchAndShowKeyboard = true)
            }
        }

        val iconView = ImageView(this).apply {
            setImageResource(R.drawable.ic_search)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        val hintLabel = TextView(this).apply {
            text = "Search apps or the web"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(Color.argb(217, 255, 255, 255)) // 85% white (~217 alpha)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            setPadding(dp(10), 0, 0, 0)
        }

        searchPillBar.addView(iconView, LinearLayout.LayoutParams(dp(18), dp(18)))
        searchPillBar.addView(hintLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(44)
        ).apply {
            bottomMargin = dp(10)
        }
        homeOverlay.addView(searchPillBar, params)
    }

    private fun buildTopBar() {
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        dateTextView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setShadowLayer(4f, 0f, 1f, Color.argb(90, 0, 0, 0))
        }

        weatherChipView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.argb(46, 255, 255, 255))
                setStroke(dp(1), Color.argb(72, 255, 255, 255))
            }
            setOnClickListener {
                Toast.makeText(this@MainActivity, "Updating weather...", Toast.LENGTH_SHORT).show()
                WeatherRepository.fetchIfNeeded(this@MainActivity, force = true) { data ->
                    text = data.chipText
                    skyView.invalidate()
                }
            }
        }

        topBar.addView(dateTextView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        topBar.addView(weatherChipView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        homeOverlay.addView(topBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun buildClockSection() {
        clockView = ClockView(this)
        val clockParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(106)
        )
        homeOverlay.addView(clockView, clockParams)
    }

    private fun buildFavoritesSection() {
        favoritesGrid = GridLayout(this).apply {
            columnCount = 4
            rowCount = 2
            useDefaultMargins = false
        }
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(14)
        }
        homeOverlay.addView(favoritesGrid, params)
    }

    private fun buildDockSection() {
        dockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(30).toFloat()
                setColor(Color.argb(41, 255, 255, 255))
                setStroke(dp(1), Color.argb(76, 255, 255, 255))
            }
        }
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        homeOverlay.addView(dockContainer, params)
    }

    private fun buildAppDrawerOverlay() {
        drawerOverlay = FrameLayout(this).apply {
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setPadding(dp(16), topInsetPx + dp(12), dp(8), bottomInsetPx + dp(12))
        }

        val drawerColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        searchEditText = EditText(this).apply {
            hint = "Search apps or the web"
            setHintTextColor(Color.argb(170, 255, 255, 255))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            maxLines = 1
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(dp(16), dp(11), dp(16), dp(11))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(22).toFloat()
                setColor(Color.argb(38, 255, 255, 255))
                setStroke(dp(1), Color.argb(65, 255, 255, 255))
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    drawerAdapter.filter(s?.toString() ?: "")
                    updateLetterRail()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
            setOnEditorActionListener { _, actionId, event ->
                val isEnter = actionId == EditorInfo.IME_ACTION_GO ||
                    actionId == EditorInfo.IME_ACTION_SEARCH ||
                    (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
                if (isEnter) {
                    val firstApp = drawerAdapter.getFirstApp()
                    if (firstApp != null) {
                        closeAppDrawer()
                        launchPackage(firstApp.packageName)
                    } else {
                        val query = text?.toString()?.trim() ?: ""
                        if (query.isNotEmpty()) {
                            closeAppDrawer()
                            searchWeb(query)
                        }
                    }
                    true
                } else {
                    false
                }
            }
        }

        val searchParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            rightMargin = dp(8)
            bottomMargin = dp(10)
        }
        drawerColumn.addView(searchEditText, searchParams)

        val listAndRailRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        drawerAdapter = DrawerListAdapter()
        appListView = ListView(this).apply {
            adapter = drawerAdapter
            divider = null
            dividerHeight = 0
            isVerticalScrollBarEnabled = false
            setOnItemClickListener { _, _, position, _ ->
                when (val item = drawerAdapter.getItem(position)) {
                    is DrawerRow.AppRow -> {
                        closeAppDrawer()
                        launchPackage(item.app.packageName)
                    }
                    is DrawerRow.WebSearchRow -> {
                        closeAppDrawer()
                        searchWeb(item.query)
                    }
                    else -> Unit
                }
            }
            setOnItemLongClickListener { _, _, position, _ ->
                val item = drawerAdapter.getItem(position)
                if (item is DrawerRow.AppRow) {
                    showDrawerAppOptions(item.app)
                    true
                } else {
                    false
                }
            }
        }

        letterRailView = LetterRailView(this).apply {
            onLetterSelected = { letter, isTouching ->
                if (isTouching) {
                    letterBubbleView.text = letter.toString()
                    letterBubbleView.visibility = View.VISIBLE
                    val targetPos = drawerAdapter.getPositionForLetter(letter)
                    if (targetPos >= 0) {
                        appListView.setSelection(targetPos)
                    }
                } else {
                    letterBubbleView.visibility = View.GONE
                }
            }
        }

        listAndRailRow.addView(appListView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        listAndRailRow.addView(letterRailView, LinearLayout.LayoutParams(dp(26), ViewGroup.LayoutParams.MATCH_PARENT))

        drawerColumn.addView(listAndRailRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        drawerOverlay.addView(
            drawerColumn,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        letterBubbleView = TextView(this).apply {
            visibility = View.GONE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(64, 255, 255, 255))
                setStroke(dp(1), Color.argb(110, 255, 255, 255))
            }
        }
        val bubbleParams = FrameLayout.LayoutParams(dp(64), dp(64)).apply {
            gravity = Gravity.CENTER
        }
        drawerOverlay.addView(letterBubbleView, bubbleParams)

        val drawerGesture = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null) return false
                val dy = e2.y - e1.y
                val dx = abs(e2.x - e1.x)
                val atTop = appListView.childCount == 0 ||
                    (appListView.firstVisiblePosition == 0 && appListView.getChildAt(0).top >= 0)
                if (atTop && dy > dp(70) && velocityY > 250f && dy > dx) {
                    closeAppDrawer()
                    return true
                }
                return false
            }
        })
        appListView.setOnTouchListener { _, event ->
            drawerGesture.onTouchEvent(event)
            false
        }

        rootContainer.addView(
            drawerOverlay,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
    }

    private fun attachHomeGestures() {
        val gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null || isDrawerOpen) return false
                val dy = e1.y - e2.y
                val dx = abs(e2.x - e1.x)
                if (dy > dp(55) && velocityY < -250f && dy > dx) {
                    openAppDrawer(focusSearchAndShowKeyboard = false)
                    return true
                }
                return false
            }

            override fun onLongPress(e: MotionEvent) {
                if (!isDrawerOpen) {
                    showSettingsDialog()
                }
            }
        })

        homeOverlay.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
        }
    }

    private fun openAppDrawer(focusSearchAndShowKeyboard: Boolean = false) {
        isDrawerOpen = true
        val skyColor = skyView.renderer.getCurrentPalette().mid
        val drawerBg = Color.argb(235, Color.red(skyColor), Color.green(skyColor), Color.blue(skyColor))
        drawerOverlay.setBackgroundColor(drawerBg)
        searchEditText.setText("")
        drawerAdapter.setApps(allApps)
        updateLetterRail()
        appListView.setSelection(0)
        drawerOverlay.visibility = View.VISIBLE
        if (::skyView.isInitialized) {
            skyView.setActiveState(isActivityActive, drawerClosed = false)
        }
        if (focusSearchAndShowKeyboard) {
            searchEditText.requestFocus()
            searchEditText.post {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(searchEditText, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    private fun closeAppDrawer() {
        isDrawerOpen = false
        hideKeyboard()
        drawerOverlay.visibility = View.GONE
        if (::skyView.isInitialized) {
            skyView.setActiveState(isActivityActive, drawerClosed = true)
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(searchEditText.windowToken, 0)
    }

    private fun searchWeb(query: String) {
        val encoded = try {
            URLEncoder.encode(query, "UTF-8")
        } catch (_: Exception) {
            Uri.encode(query)
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        tryStartIntent(intent)
    }

    private fun getSavedIconSizeDp(): Int {
        val prefs = getSharedPreferences(AuraApplication.PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt("icon_size_dp", 48).coerceIn(36, 64)
    }

    private fun reloadAppsAndUi() {
        allApps = appRepository.loadAllLaunchableApps()
        populateFavoritesGrid(getSavedIconSizeDp())
        populateDock(getSavedIconSizeDp())
        if (::drawerAdapter.isInitialized) {
            drawerAdapter.setApps(allApps)
            updateLetterRail()
        }
    }

    private fun populateFavoritesGrid(iconSizeDp: Int) {
        favoritesGrid.removeAllViews()
        val favorites = appRepository.getFavorites(allApps)
        val clampedDp = iconSizeDp.coerceIn(36, 64)
        val iconSizePx = dp(clampedDp)

        // Label size scales smoothly from 10sp at 36dp to 12sp at 64dp
        val ratio = (clampedDp - 36f) / (64f - 36f)
        val labelSp = 10f + ratio * 2f

        // Row spacing scales with icon size
        val rowPadPx = dp((4f + ratio * 6f).toInt())

        // Inner glyph inside the blob scales around ~52% of the tile
        val innerGlyphRatio = 0.52f

        for (index in 0 until 8) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), rowPadPx, dp(4), rowPadPx)
            }

            val cellParams = GridLayout.LayoutParams().apply {
                width = 0
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(index % 4, 1f)
                rowSpec = GridLayout.spec(index / 4)
            }

            if (index < favorites.size) {
                val app = favorites[index]
                val iconView = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                BlobIconHelper.loadBlobIcon(
                    this,
                    app.packageName,
                    index,
                    iconSizePx,
                    innerGlyphRatio = innerGlyphRatio
                ) { drawable ->
                    iconView.setImageDrawable(drawable)
                }

                val labelView = TextView(this).apply {
                    text = app.label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, labelSp)
                    setTextColor(Color.WHITE)
                    maxLines = 1
                    gravity = Gravity.CENTER
                    setPadding(0, dp(4), 0, 0)
                    setShadowLayer(4f, 0f, 1f, Color.argb(110, 0, 0, 0))
                }

                cell.addView(iconView, LinearLayout.LayoutParams(iconSizePx, iconSizePx))
                cell.addView(labelView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

                cell.setOnClickListener {
                    launchPackage(app.packageName)
                }
                cell.setOnLongClickListener {
                    showFavoriteOptions(app)
                    true
                }
            } else {
                val placeholder = View(this)
                cell.addView(placeholder, LinearLayout.LayoutParams(iconSizePx, iconSizePx + dp(18)))
            }

            favoritesGrid.addView(cell, cellParams)
        }
    }

    private fun populateDock(iconSizeDp: Int) {
        dockContainer.removeAllViews()
        val slots = appRepository.resolveDockPackages(allApps)
        val clampedDp = iconSizeDp.coerceIn(36, 64)
        val iconSizePx = dp(clampedDp)

        slots.forEachIndexed { idx, slot ->
            val itemBox = FrameLayout(this).apply {
                setPadding(dp(4), dp(2), dp(4), dp(2))
            }
            val iconView = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
            }

            if (slot.packageName != null) {
                BlobIconHelper.loadBlobIcon(
                    this,
                    slot.packageName,
                    idx + 1,
                    iconSizePx,
                    innerGlyphRatio = 0.56f
                ) { drawable ->
                    iconView.setImageDrawable(drawable)
                }
            } else {
                iconView.setImageResource(R.drawable.ic_launcher)
            }

            itemBox.addView(
                iconView,
                FrameLayout.LayoutParams(iconSizePx, iconSizePx, Gravity.CENTER)
            )

            itemBox.setOnClickListener {
                if (slot.packageName != null) {
                    launchPackage(slot.packageName)
                } else {
                    tryStartIntent(slot.fallbackIntent)
                }
            }

            dockContainer.addView(
                itemBox,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
        }
    }

    private fun refreshTimeAndSky() {
        val now = Date()
        val dateFormat = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault())
        dateTextView.text = dateFormat.format(now)

        val prefs = getSharedPreferences(AuraApplication.PREFS_NAME, Context.MODE_PRIVATE)
        val use24Hour = prefs.getBoolean("use_24_hour", false)

        if (::skyView.isInitialized && ::clockView.isInitialized) {
            val palette = skyView.renderer.getCurrentPalette()
            clockView.updateTime(now, use24Hour, palette.horizon)
            skyView.invalidate()
        }
    }

    private fun showFavoriteOptions(app: AppInfo) {
        val options = arrayOf("Remove from home", "App info")
        AlertDialog.Builder(this)
            .setTitle(app.label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        appRepository.removeFavorite(app.packageName)
                        populateFavoritesGrid(getSavedIconSizeDp())
                    }
                    1 -> openAppInfo(app.packageName)
                }
            }
            .show()
    }

    private fun showDrawerAppOptions(app: AppInfo) {
        val options = arrayOf("Add to home", "App info", "Uninstall")
        AlertDialog.Builder(this)
            .setTitle(app.label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        appRepository.addFavorite(app.packageName)
                        populateFavoritesGrid(getSavedIconSizeDp())
                        Toast.makeText(this, "Added ${app.label} to home", Toast.LENGTH_SHORT).show()
                    }
                    1 -> openAppInfo(app.packageName)
                    2 -> uninstallApp(app.packageName)
                }
            }
            .show()
    }

    private fun showSettingsDialog() {
        val prefs = getSharedPreferences(AuraApplication.PREFS_NAME, Context.MODE_PRIVATE)
        val currentLat = prefs.getFloat("weather_lat", 31.5204f)
        val currentLon = prefs.getFloat("weather_lon", 74.3587f)
        val is24Hour = prefs.getBoolean("use_24_hour", false)
        val isAuraRingOn = prefs.getBoolean("aura_ring_enabled", true)
        val currentAnimMode = prefs.getString("anim_mode", "full") ?: "full"
        val initialIconSizeDp = prefs.getInt("icon_size_dp", 48).coerceIn(36, 64)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(8))
        }

        val cityTitle = TextView(this).apply {
            text = "Weather Coordinates (Lat, Lon)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, 0, 0, dp(6))
        }
        container.addView(cityTitle)

        val latInput = EditText(this).apply {
            hint = "Latitude (e.g. 31.5204)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            setText(currentLat.toString())
        }
        val lonInput = EditText(this).apply {
            hint = "Longitude (e.g. 74.3587)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            setText(currentLon.toString())
        }
        container.addView(latInput)
        container.addView(lonInput)

        val iconSizeLabel = TextView(this).apply {
            text = "Icon size: ${initialIconSizeDp}dp"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(12), 0, dp(4))
        }
        container.addView(iconSizeLabel)

        val iconSizeSeekBar = SeekBar(this).apply {
            max = 64 - 36
            progress = initialIconSizeDp - 36
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val liveSizeDp = 36 + progress.coerceIn(0, 28)
                    iconSizeLabel.text = "Icon size: ${liveSizeDp}dp"
                    populateFavoritesGrid(liveSizeDp)
                    populateDock(liveSizeDp)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        container.addView(iconSizeSeekBar)

        val animLabel = TextView(this).apply {
            text = "Animation (Full: 30fps+touch, Eco: 15fps clouds, Off: static)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(12), 0, dp(4))
        }
        container.addView(animLabel)

        val animModes = arrayOf("full", "eco", "off")
        val animLabels = arrayOf("Full", "Eco", "Off")
        var selectedAnimIdx = animModes.indexOf(currentAnimMode).coerceAtLeast(0)
        val animBtn = Button(this).apply {
            text = "Animation: ${animLabels[selectedAnimIdx]}"
            setOnClickListener {
                selectedAnimIdx = (selectedAnimIdx + 1) % animModes.size
                text = "Animation: ${animLabels[selectedAnimIdx]}"
            }
        }
        container.addView(animBtn)

        val switch24Hour = Switch(this).apply {
            text = "24-hour clock"
            isChecked = is24Hour
            setPadding(0, dp(14), 0, dp(8))
        }
        container.addView(switch24Hour)

        val switchAuraRing = Switch(this).apply {
            text = "Aura battery ring"
            isChecked = isAuraRingOn
            setPadding(0, dp(8), 0, dp(8))
        }
        container.addView(switchAuraRing)

        AlertDialog.Builder(this)
            .setTitle("Aura Settings")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val newLat = latInput.text.toString().toFloatOrNull() ?: 31.5204f
                val newLon = lonInput.text.toString().toFloatOrNull() ?: 74.3587f
                val finalIconSizeDp = 36 + iconSizeSeekBar.progress.coerceIn(0, 28)
                prefs.edit()
                    .putFloat("weather_lat", newLat)
                    .putFloat("weather_lon", newLon)
                    .putInt("icon_size_dp", finalIconSizeDp)
                    .putString("anim_mode", animModes[selectedAnimIdx])
                    .putBoolean("use_24_hour", switch24Hour.isChecked)
                    .putBoolean("aura_ring_enabled", switchAuraRing.isChecked)
                    .apply()

                populateFavoritesGrid(finalIconSizeDp)
                populateDock(finalIconSizeDp)
                refreshTimeAndSky()
                if (::skyView.isInitialized) {
                    skyView.setActiveState(isActivityActive, !isDrawerOpen)
                }
                WeatherRepository.fetchIfNeeded(this, force = true) { data ->
                    weatherChipView.text = data.chipText
                    skyView.invalidate()
                }
            }
            .setNegativeButton("Cancel", { _, _ ->
                val revertDp = getSavedIconSizeDp()
                populateFavoritesGrid(revertDp)
                populateDock(revertDp)
            })
            .setOnCancelListener {
                val revertDp = getSavedIconSizeDp()
                populateFavoritesGrid(revertDp)
                populateDock(revertDp)
            }
            .show()
    }

    private fun launchPackage(packageName: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            tryStartIntent(launchIntent)
        } else {
            Toast.makeText(this, "App cannot be launched", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAppInfo(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        tryStartIntent(intent)
    }

    private fun uninstallApp(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        tryStartIntent(intent)
    }

    private fun tryStartIntent(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Action unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateLetterRail() {
        letterRailView.letters = drawerAdapter.getAvailableLetters()
    }

    override fun onResume() {
        super.onResume()
        isActivityActive = true
        registerReceivers()
        if (::skyView.isInitialized) {
            skyView.setActiveState(true, !isDrawerOpen)
            refreshTimeAndSky()
            WeatherRepository.fetchIfNeeded(this, force = false) { data ->
                weatherChipView.text = data.chipText
                skyView.invalidate()
            }
        }
    }

    override fun onPause() {
        isActivityActive = false
        if (::skyView.isInitialized) {
            skyView.setActiveState(false, !isDrawerOpen)
        }
        unregisterReceivers()
        super.onPause()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (isDrawerOpen) {
            closeAppDrawer()
            return
        }
    }

    private fun registerReceivers() {
        if (!isTimeReceiverRegistered) {
            try {
                val timeFilter = IntentFilter().apply {
                    addAction(Intent.ACTION_TIME_TICK)
                    addAction(Intent.ACTION_TIME_CHANGED)
                    addAction(Intent.ACTION_TIMEZONE_CHANGED)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    registerReceiver(timeTickReceiver, timeFilter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    registerReceiver(timeTickReceiver, timeFilter)
                }
                isTimeReceiverRegistered = true
            } catch (_: Exception) {
            }
        }

        if (!isPackageReceiverRegistered) {
            try {
                val pkgFilter = IntentFilter().apply {
                    addAction(Intent.ACTION_PACKAGE_ADDED)
                    addAction(Intent.ACTION_PACKAGE_REMOVED)
                    addAction(Intent.ACTION_PACKAGE_CHANGED)
                    addDataScheme("package")
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    registerReceiver(packageChangeReceiver, pkgFilter, Context.RECEIVER_EXPORTED)
                } else {
                    registerReceiver(packageChangeReceiver, pkgFilter)
                }
                isPackageReceiverRegistered = true
            } catch (_: Exception) {
            }
        }
    }

    private fun unregisterReceivers() {
        if (isTimeReceiverRegistered) {
            try {
                unregisterReceiver(timeTickReceiver)
            } catch (_: Exception) {
            } finally {
                isTimeReceiverRegistered = false
            }
        }
        if (isPackageReceiverRegistered) {
            try {
                unregisterReceiver(packageChangeReceiver)
            } catch (_: Exception) {
            } finally {
                isPackageReceiverRegistered = false
            }
        }
    }

    private fun showCrashRecoveryView(stackTrace: String) {
        rootContainer.removeAllViews()
        val scroll = ScrollView(this).apply {
            setPadding(dp(16), topInsetPx + dp(24), dp(16), bottomInsetPx + dp(24))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val title = TextView(this).apply {
            text = "Aura Launcher recovered from a previous crash"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }

        val dismissBtn = Button(this).apply {
            text = "Dismiss"
            setOnClickListener {
                getSharedPreferences(AuraApplication.PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .remove(AuraApplication.KEY_LAST_CRASH)
                    .apply()
                try {
                    initializeLauncherUi()
                } catch (t: Throwable) {
                    showRuntimeExceptionView(t)
                }
            }
        }

        val traceText = TextView(this).apply {
            text = stackTrace
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#FFD6D6"))
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(12), 0, 0)
        }

        box.addView(title)
        box.addView(dismissBtn)
        box.addView(traceText)
        scroll.addView(box)
        rootContainer.addView(scroll)
    }

    private fun showRuntimeExceptionView(throwable: Throwable) {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        rootContainer.removeAllViews()
        val scroll = ScrollView(this).apply {
            setPadding(dp(16), dp(32), dp(16), dp(24))
        }
        val tv = TextView(this).apply {
            text = "Startup Error:\n\n${sw}"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.WHITE)
            typeface = Typeface.MONOSPACE
        }
        scroll.addView(tv)
        rootContainer.addView(scroll)
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private sealed class DrawerRow {
        data class HeaderRow(val letter: Char) : DrawerRow()
        data class AppRow(val app: AppInfo, val variantIndex: Int) : DrawerRow()
        data class WebSearchRow(val query: String) : DrawerRow()
    }

    private inner class DrawerListAdapter : BaseAdapter() {
        private var sourceApps: List<AppInfo> = emptyList()
        private var rows: List<DrawerRow> = emptyList()
        private val letterPositions = LinkedHashMap<Char, Int>()

        fun setApps(apps: List<AppInfo>) {
            sourceApps = apps
            filter(if (::searchEditText.isInitialized) searchEditText.text?.toString() ?: "" else "")
        }

        fun filter(query: String) {
            val rawQuery = query.trim()
            val lower = rawQuery.lowercase(Locale.getDefault())
            val filtered = if (lower.isEmpty()) {
                sourceApps
            } else {
                sourceApps.filter { it.label.lowercase(Locale.getDefault()).contains(lower) }
            }

            val builtRows = ArrayList<DrawerRow>(filtered.size + 26)
            letterPositions.clear()
            var lastHeader: Char? = null

            filtered.forEachIndexed { idx, app ->
                val firstChar = app.label.firstOrNull()?.uppercaseChar() ?: '#'
                val headerChar = if (firstChar in 'A'..'Z') firstChar else '#'
                if (headerChar != lastHeader) {
                    lastHeader = headerChar
                    letterPositions[headerChar] = builtRows.size
                    builtRows.add(DrawerRow.HeaderRow(headerChar))
                }
                builtRows.add(DrawerRow.AppRow(app, idx))
            }

            if (filtered.isEmpty() && rawQuery.isNotEmpty()) {
                builtRows.add(DrawerRow.WebSearchRow(rawQuery))
            }

            rows = builtRows
            notifyDataSetChanged()
        }

        fun getAvailableLetters(): List<Char> = letterPositions.keys.toList()

        fun getPositionForLetter(letter: Char): Int = letterPositions[letter] ?: -1

        fun getFirstApp(): AppInfo? {
            return rows.firstOrNull { it is DrawerRow.AppRow }?.let { (it as DrawerRow.AppRow).app }
        }

        override fun getCount(): Int = rows.size

        override fun getItem(position: Int): DrawerRow = rows[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getViewTypeCount(): Int = 3

        override fun getItemViewType(position: Int): Int {
            return when (rows[position]) {
                is DrawerRow.HeaderRow -> 0
                is DrawerRow.AppRow -> 1
                is DrawerRow.WebSearchRow -> 2
            }
        }

        override fun isEnabled(position: Int): Boolean = rows[position] !is DrawerRow.HeaderRow

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            return when (val row = rows[position]) {
                is DrawerRow.HeaderRow -> {
                    val tv = (convertView as? TextView) ?: TextView(this@MainActivity).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                        setTextColor(Color.parseColor("#85B7EB"))
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        setPadding(dp(8), dp(12), dp(8), dp(4))
                    }
                    tv.text = row.letter.toString()
                    tv
                }
                is DrawerRow.WebSearchRow -> {
                    val tv = (convertView as? TextView) ?: TextView(this@MainActivity).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                        setTextColor(Color.WHITE)
                        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                        setPadding(dp(14), dp(16), dp(14), dp(16))
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = dp(16).toFloat()
                            setColor(Color.argb(36, 255, 255, 255))
                            setStroke(dp(1), Color.argb(65, 255, 255, 255))
                        }
                    }
                    tv.text = "Search the web for ${row.query}"
                    tv
                }
                is DrawerRow.AppRow -> {
                    val holder: AppViewHolder
                    val rowView: LinearLayout
                    if (convertView == null) {
                        rowView = LinearLayout(this@MainActivity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(dp(8), dp(7), dp(8), dp(7))
                        }
                        val iconSize = dp(40)
                        val iconView = ImageView(this@MainActivity).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                        }
                        val labelView = TextView(this@MainActivity).apply {
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                            setTextColor(Color.WHITE)
                            maxLines = 1
                            setPadding(dp(14), 0, 0, 0)
                        }
                        rowView.addView(iconView, LinearLayout.LayoutParams(iconSize, iconSize))
                        rowView.addView(labelView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                        holder = AppViewHolder(iconView, labelView)
                        rowView.tag = holder
                    } else {
                        rowView = convertView as LinearLayout
                        holder = rowView.tag as AppViewHolder
                    }

                    holder.boundPackage = row.app.packageName
                    holder.labelView.text = row.app.label
                    holder.iconView.setImageDrawable(null)

                    val boundPkg = row.app.packageName
                    BlobIconHelper.loadBlobIcon(
                        this@MainActivity,
                        boundPkg,
                        row.variantIndex,
                        dp(40),
                        innerGlyphRatio = 0.70f
                    ) { drawable ->
                        if (holder.boundPackage == boundPkg) {
                            holder.iconView.setImageDrawable(drawable)
                        }
                    }
                    rowView
                }
            }
        }
    }

    private class AppViewHolder(
        val iconView: ImageView,
        val labelView: TextView,
        var boundPackage: String = ""
    )
}
