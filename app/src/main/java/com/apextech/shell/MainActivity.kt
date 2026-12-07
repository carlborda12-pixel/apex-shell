package com.apextech.shell

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.app.SearchManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.app.ActivityManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import kotlin.math.abs

class MainActivity : Activity() {

    // ---------- vistas ----------
    private lateinit var root: FrameLayout
    private lateinit var rain: MatrixRainView
    private lateinit var home: LinearLayout
    private lateinit var header: TextView
    private lateinit var clock: HackText
    private lateinit var date: TextView
    private lateinit var sysinfo: TextView
    private lateinit var status: TextView
    private lateinit var homeSpace: View
    private lateinit var hint: TextView
    private lateinit var dock: LinearLayout
    private lateinit var homeDivider: View
    private lateinit var homePrompt: View
    private lateinit var homePromptText: TextView
    private lateinit var homeCursor: TextView
    private lateinit var drawer: LinearLayout
    private lateinit var handle: View
    private lateinit var tabs: LinearLayout
    private lateinit var extras: LinearLayout
    private lateinit var scroll: DrawerScroll
    private lateinit var grid: TileGrid
    private lateinit var empty: TextView
    private lateinit var drawerDivider: View
    private lateinit var searchRow: View
    private lateinit var prompt: TextView
    private lateinit var input: EditText
    private lateinit var cursor: TextView
    private lateinit var overlay: FrameLayout
    private lateinit var flash: TextView
    private lateinit var boot: TextView

    // ---------- estado ----------
    private lateinit var prefs: Prefs
    private lateinit var fx: Fx
    private lateinit var sheet: Sheet
    private lateinit var icons: IconLoader
    private lateinit var gestures: GestureDetector

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var loadGen = 0
    private var contactGen = 0

    private var apps: List<AppEntry> = emptyList()
    private val byKey = HashMap<String, AppEntry>()
    private val tiles = HashMap<String, TileView>()
    private val iconCache = HashMap<String, Bitmap>()
    private var results: List<AppEntry> = emptyList()
    private var palette = Palette.MATRIX
    private var category = Cat.ALL
    private var drawerOpen = false
    private var resumed = false
    private var batteryPct = -1
    private var charging = false
    private var isDefaultHome = true
    private var iconSig = ""
    private var dataSig = ""
    private var lastMinute = ""
    private var flashSeq = 0
    private lateinit var spec: Layout

    private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFmt = SimpleDateFormat("EEE dd.MM.yyyy", Locale.getDefault())

    // ---------- receptores (solo mientras la pantalla está visible, salvo paquetes) ----------
    private val tickReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { updateClock(); updateSys() }
    }
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            batteryPct = if (level >= 0 && scale > 0) level * 100 / scale else -1
            val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
            updateStatus()
        }
    }
    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { updateEffects(); updateStatus() }
    }
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { loadApps(false) }
    }

    private val blink = object : Runnable {
        override fun run() {
            if (!resumed) return
            homeCursor.visibility = if (homeCursor.visibility == View.VISIBLE) View.INVISIBLE else View.VISIBLE
            if (!input.hasFocus()) cursor.visibility = homeCursor.visibility
            main.postDelayed(this, 530)
        }
    }

    private val randomGlitch = object : Runnable {
        override fun run() {
            if (resumed && !drawerOpen && prefs.glitch && !eco()) clock.glitch()
            main.postDelayed(this, 18000L + (Math.random() * 25000).toLong())
        }
    }

    // =====================================================================
    // ciclo de vida
    // =====================================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)
        fx = Fx(this, prefs)
        icons = IconLoader(this)
        bindViews()
        sheet = Sheet(overlay, fx)
        palette = prefs.palette
        grid.columnsPref = prefs.columns
        spec = Layout.of(this)
        applyOrientation()
        lightProfileIfNeeded()

        setupWindow()
        setupHome()
        setupDrawer()
        setupInput()

        header.text = "apex//shell · ${android.os.Build.MODEL.lowercase()}"
        applyResponsive(force = true)
        updateClock()
        updateSys()
        applyTheme()

        registerSystem(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        })
        Badges.listener = { onBadges() }

        iconSig = prefs.iconSignature()
        dataSig = prefs.dataSignature()
        loadApps(true)

        if (savedInstanceState == null && !booted && prefs.boot) runBoot()
        else { boot.visibility = View.GONE; introHome(false) }
        booted = true
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        // cambios hechos desde la pantalla de ajustes
        palette = prefs.palette
        grid.columnsPref = prefs.columns
        applyOrientation()
        val iSig = prefs.iconSignature()
        val dSig = prefs.dataSignature()
        if (iSig != iconSig) { iconSig = iSig; dataSig = dSig; iconCache.clear(); loadApps(true) }
        else if (dSig != dataSig) { dataSig = dSig; loadApps(false) }
        applyTheme()

        registerSystem(tickReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        registerSystem(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        registerSystem(powerReceiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))

        isDefaultHome = checkDefaultHome()
        updateClock()
        updateSys()
        updateStatus()
        updateEffects()
        fx.ensure()
        main.removeCallbacks(blink)
        main.post(blink)
        main.removeCallbacks(randomGlitch)
        main.postDelayed(randomGlitch, 15000)
    }

    override fun onPause() {
        resumed = false
        main.removeCallbacks(blink)
        main.removeCallbacks(randomGlitch)
        safeUnregister(tickReceiver)
        safeUnregister(batteryReceiver)
        safeUnregister(powerReceiver)
        rain.setRunning(false, fade = false)
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        sheet.dismiss()
        if (drawerOpen) closeDrawer(animate = false)
    }

    override fun onDestroy() {
        safeUnregister(packageReceiver)
        Badges.listener = null
        main.removeCallbacksAndMessages(null)
        io.shutdownNow()
        fx.release()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyResponsive(force = false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // botón de inicio estando ya en el launcher
        if (sheet.isShowing) sheet.dismiss()
        if (drawerOpen) closeDrawer()
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        when {
            sheet.isShowing -> sheet.dismiss()
            drawerOpen && input.text.isNotEmpty() -> input.setText("")
            drawerOpen -> closeDrawer()
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!sheet.isShowing && boot.visibility != View.VISIBLE) gestures.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CONTACTS) {
            val ok = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
            flashMsg(if (ok) "> contactos: acceso concedido" else "> contactos: acceso denegado", error = !ok)
        }
    }

    // =====================================================================
    // armado de la interfaz
    // =====================================================================

    private fun bindViews() {
        root = findViewById(R.id.root)
        rain = findViewById(R.id.rain)
        home = findViewById(R.id.home)
        header = findViewById(R.id.header)
        clock = findViewById(R.id.clock)
        date = findViewById(R.id.date)
        sysinfo = findViewById(R.id.sysinfo)
        status = findViewById(R.id.status)
        homeSpace = findViewById(R.id.homeSpace)
        hint = findViewById(R.id.hint)
        dock = findViewById(R.id.dock)
        homeDivider = findViewById(R.id.homeDivider)
        homePrompt = findViewById(R.id.homePrompt)
        homePromptText = findViewById(R.id.homePromptText)
        homeCursor = findViewById(R.id.homeCursor)
        drawer = findViewById(R.id.drawer)
        handle = findViewById(R.id.handle)
        tabs = findViewById(R.id.tabs)
        extras = findViewById(R.id.extras)
        scroll = findViewById(R.id.scroll)
        grid = findViewById(R.id.grid)
        empty = findViewById(R.id.empty)
        drawerDivider = findViewById(R.id.drawerDivider)
        searchRow = findViewById(R.id.searchRow)
        prompt = findViewById(R.id.prompt)
        input = findViewById(R.id.input)
        cursor = findViewById(R.id.cursor)
        overlay = findViewById(R.id.overlay)
        flash = findViewById(R.id.flash)
        boot = findViewById(R.id.boot)
    }

    private fun setupWindow() {
        Ui.edgeToEdge(window)
        root.setOnApplyWindowInsetsListener { _, insets ->
            val p = Ui.insets(insets)
            val side = dp(12)
            home.setPadding(side + p[0], p[1], side + p[2], p[3])
            drawer.setPadding(side + p[0], p[1], side + p[2], p[3])
            boot.setPadding(dp(16) + p[0], p[1], dp(16) + p[2], p[3])
            sheet.bottomInset = p[3]
            insets
        }
    }

    private fun setupHome() {
        gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                val s = e1 ?: return false
                val dy = e2.rawY - s.rawY
                val dx = e2.rawX - s.rawX
                if (abs(dy) < abs(dx) * 1.2f || abs(dy) < dp(60)) return false
                if (!drawerOpen) {
                    if (dy < 0) openDrawer(false) else expandNotifications()
                    return true
                }
                if (dy > 0 && scroll.scrollY == 0 && !inside(scroll, s)) { closeDrawer(); return true }
                return false
            }

            override fun onLongPress(e: MotionEvent) {
                if (drawerOpen || sheet.isShowing) return
                if (inside(homeSpace, e)) { fx.long(home); homeMenu() }
            }
        })

        homePrompt.setOnClickListener { openDrawer(true) }
        header.setOnLongClickListener { fx.long(it); openSettings(); true }
        clock.setOnClickListener { fx.tap(it); open(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
        clock.setOnLongClickListener { fx.long(it); changePalette(palette.next()); true }
        date.setOnClickListener {
            fx.tap(it)
            open(Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/${System.currentTimeMillis()}")))
        }
        status.setOnClickListener { fx.tap(it); open(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }
    }

    private fun setupDrawer() {
        drawer.background = ColorDrawable(0xEB000000.toInt())
        scroll.onDrag = { d -> drawer.translationY = d * 0.85f }
        scroll.onRelease = { d ->
            if (d > dp(110)) closeDrawer()
            else drawer.anim(180).translationY(0f).start()
        }
        handle.setOnClickListener { closeDrawer() }
        searchRow.setOnClickListener { showKeyboard() }
    }

    private fun setupInput() {
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { refresh(true) }
        })
        input.setOnEditorActionListener { _, id, ev ->
            val enter = ev != null && ev.keyCode == KeyEvent.KEYCODE_ENTER && ev.action == KeyEvent.ACTION_DOWN
            if (id == EditorInfo.IME_ACTION_GO || enter) { submit(); true } else false
        }
        input.setOnFocusChangeListener { _, has -> cursor.visibility = if (has) View.GONE else View.VISIBLE }
    }

    private fun inside(v: View, e: MotionEvent): Boolean {
        val r = Rect()
        if (!v.getGlobalVisibleRect(r)) return false
        return r.contains(e.rawX.toInt(), e.rawY.toInt())
    }

    // =====================================================================
    // tema y efectos
    // =====================================================================

    private fun applyTheme() {
        val p = palette
        window.setBackgroundDrawable(Ui.background(this, p, prefs.scan))
        header.setTextColor(p.dim)
        clock.setColor(p.bright)
        date.setTextColor(p.fg)
        sysinfo.setTextColor(p.dim)
        status.setTextColor(p.dim)
        hint.setTextColor(withAlpha(p.dim, 0xAA))
        homeDivider.setBackgroundColor(p.faint)
        drawerDivider.setBackgroundColor(p.faint)
        handle.background = GradientDrawable().apply { setColor(p.dim); cornerRadius = dp(2).toFloat() }
        homePromptText.setTextColor(p.dim)
        prompt.setTextColor(p.dim)
        homeCursor.setTextColor(p.bright)
        cursor.setTextColor(p.bright)
        input.setTextColor(p.bright)
        input.setHintTextColor(p.dim)
        input.highlightColor = withAlpha(p.faint, 0xFF)
        input.textCursorDrawable = GradientDrawable().apply { setColor(p.bright); setSize(dp(9), dp(18)) }
        empty.setTextColor(p.fg)
        boot.setTextColor(p.fg)
        rain.setPalette(p)
        sheet.palette = p
        val tint = prefs.tintIcons
        for (t in tiles.values) { t.tintIcons = tint; t.setPalette(p) }
        for (i in 0 until dock.childCount) (dock.getChildAt(i) as? TileView)?.let { it.tintIcons = tint; it.setPalette(p) }
        buildTabs()
        for (i in 0 until extras.childCount) (extras.getChildAt(i) as? TextView)?.let {
            it.setTextColor(p.fg); it.background = Ui.pressBg(p)
        }
    }

    private fun eco(): Boolean =
        prefs.eco || !ValueAnimator.areAnimatorsEnabled() ||
            (prefs.ecoAuto && getSystemService(PowerManager::class.java).isPowerSaveMode)

    private fun updateEffects() {
        rain.setRunning(prefs.rain && !eco() && resumed && !drawerOpen)
    }

    private fun changePalette(p: Palette) {
        if (p == palette) return
        val snap = if (eco()) null else snapshot()
        palette = p
        prefs.palette = p
        applyTheme()
        if (snap != null) wipeReveal(snap)
        if (prefs.glitch && !eco()) clock.glitch(300)
        if (prefs.wallpaperAuto) applyWallpaper(silent = true)
        flashMsg("> tema: ${p.label}")
    }

    private fun snapshot(): Bitmap? = try {
        if (root.width == 0 || root.height == 0) null
        else Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also {
            val c = Canvas(it)
            c.drawColor(Color.BLACK)
            root.draw(c)
        }
    } catch (t: Throwable) { null }

    private fun wipeReveal(snap: Bitmap) {
        val v = WipeView(this, snap, palette.bright)
        overlay.addView(v, 0, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 650
            interpolator = Interp.decel
            addUpdateListener { v.progress = it.animatedValue as Float }
            onEnd { overlay.removeView(v); snap.recycle() }
            start()
        }
    }

    private fun applyWallpaper(silent: Boolean = false) {
        val p = palette
        if (!silent) flashMsg("> generando fondo…")
        io.execute {
            val ok = ThemeWallpaper.apply(applicationContext, p)
            main.post {
                if (!silent || !ok) flashMsg(
                    if (ok) "> fondo aplicado\nandroid 12+ tiñe el sistema" else "err: no se pudo aplicar el fondo",
                    error = !ok
                )
            }
        }
    }

    // =====================================================================
    // adaptación a la pantalla
    // =====================================================================

    /** Teléfonos: vertical salvo que se active "girar". Tablets: giran siempre. */
    private fun applyOrientation() {
        val want = if (Layout.of(this).tablet || prefs.rotate) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        if (requestedOrientation != want) requestedOrientation = want
    }

    private fun applyResponsive(force: Boolean) {
        val old = spec
        spec = Layout.of(this)
        if (!force && old == spec) return
        val s = spec
        val t = s.textScale
        clock.setTextSizeSp(s.clockSp)
        header.textSize = 12f * t
        date.textSize = 14f * t
        sysinfo.textSize = 12f * t
        status.textSize = 12f * t
        homePromptText.textSize = 15f * t
        homeCursor.textSize = 15f * t
        prompt.textSize = 15f * t
        cursor.textSize = 15f * t
        input.textSize = 15f * t
        input.maxWidth = dp(if (s.tablet) 420 else if (s.narrow) 150 else 220)
        hint.visibility = if (s.compact) View.GONE else View.VISIBLE
        (clock.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin = dp(if (s.compact) 0 else 6)
        (sysinfo.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin = dp(if (s.compact) 6 else 12)
        grid.tileScale = s.tileScale
        grid.maxContentPx = if (s.contentMaxDp == Int.MAX_VALUE) Int.MAX_VALUE else dp(s.contentMaxDp)
        sheet.maxWidthPx = if (s.sheetMaxDp == Int.MAX_VALUE) Int.MAX_VALUE else dp(s.sheetMaxDp)
        for (tile in tiles.values) tile.scale = s.tileScale
        if (!force && old.tileScale != s.tileScale) { iconCache.clear(); loadApps(false) }
        if (!force) { buildDock(); updateSys() }
        home.requestLayout()
    }

    /** Equipos con poca RAM (tablets viejas, gama baja): arranca en modo eco. */
    private fun lightProfileIfNeeded() {
        if (prefs.perfChecked) return
        prefs.perfChecked = true
        val am = getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        if (am.isLowRamDevice || mi.totalMem < 3L * 1024 * 1024 * 1024) {
            prefs.eco = true
            main.postDelayed({ flashMsg("> perfil liviano activado\n/eco para cambiarlo") }, 2200)
        }
    }

    // =====================================================================
    // arranque e intro
    // =====================================================================

    private fun runBoot() {
        boot.visibility = View.VISIBLE
        boot.alpha = 1f
        val lines = arrayOf(
            "apex//shell bootloader v2.0", "",
            "[ ok ] verificando integridad del kernel",
            "[ ok ] montando /sys/apex",
            "[ ok ] cifrado aes-256 activo",
            "[ ok ] cargando íconos · tinte hologram",
            "[ ok ] enlazando interfaz", "",
            "> acceso concedido"
        )
        val sb = StringBuilder()
        val t0 = SystemClock.uptimeMillis()
        lines.forEachIndexed { i, l ->
            main.postAtTime({
                val prev = sb.toString()
                sb.append(l).append('\n')
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 200
                    addUpdateListener { a -> boot.text = prev + Glyphs.scramble(l, a.animatedFraction, (a.currentPlayTime / 40).toInt(), i) }
                    start()
                }
            }, BOOT, t0 + 120 + i * 140L)
        }
        main.postAtTime({ finishBoot() }, BOOT, t0 + 120 + lines.size * 140L + 350)
        boot.setOnClickListener { finishBoot() }
    }

    private fun finishBoot() {
        main.removeCallbacksAndMessages(BOOT)
        if (boot.visibility != View.VISIBLE) return
        boot.setOnClickListener(null)
        boot.anim(260).alpha(0f).withEndAction { boot.visibility = View.GONE }.start()
        introHome(true)
    }

    private fun introHome(full: Boolean) {
        clock.scramble(550, if (full) 100 else 0)
        Glyphs.decrypt(header, header.text.toString(), 600)
        Glyphs.decrypt(date, date.text.toString(), 500, 100)
        Glyphs.decrypt(sysinfo, sysinfo.text.toString(), 600, 150)
        Glyphs.decrypt(status, status.text.toString(), 600, 200)
        for (i in 0 until dock.childCount) {
            val v = dock.getChildAt(i)
            v.alpha = 0f; v.translationY = dp(20).toFloat()
            v.anim(380, Interp.over, 250L + i * 60).alpha(1f).translationY(0f).start()
        }
    }

    // =====================================================================
    // apps
    // =====================================================================

    private fun loadApps(reloadPack: Boolean) {
        val gen = ++loadGen
        val tint = prefs.tintIcons
        val pack = prefs.iconPack
        val size = dp(40 * spec.tileScale)
        val cache = HashMap(iconCache)
        io.execute {
            if (reloadPack) icons.setPack(pack)
            val list = AppRepo.load(this, prefs)
            for (a in list) a.icon = cache[a.key]
            main.post { if (gen == loadGen && !isDestroyed) onAppsLoaded(list) }
            var n = 0
            for (a in list) {
                if (gen != loadGen) return@execute
                if (a.icon != null) continue
                try { icons.load(a, size, tint) } catch (e: Exception) { /* ícono roto: queda el marco vacío */ }
                if (++n % 10 == 0) main.post { if (gen == loadGen) invalidateTiles() }
            }
            main.post {
                if (gen == loadGen) {
                    for (a in list) a.icon?.let { iconCache[a.key] = it }
                    invalidateTiles()
                }
            }
        }
    }

    private fun onAppsLoaded(list: List<AppEntry>) {
        apps = list
        byKey.clear()
        list.forEach { byKey[it.key] = it }
        val tint = prefs.tintIcons
        for (a in list) {
            val t = tiles.getOrPut(a.key) { newTile() }
            t.bind(a)
            t.scale = spec.tileScale
            t.tintIcons = tint
            t.setPalette(palette)
        }
        tiles.keys.retainAll(byKey.keys)
        grid.setAll(list.mapNotNull { tiles[it.key] })
        if (!prefs.dockConfigured) prefs.dock = AppRepo.defaultDock(this, list)
        buildDock()
        buildTabs()
        onBadges()
        updateStatus()
        refresh(false)
    }

    private fun newTile(): TileView = TileView(this).apply {
        setOnClickListener { v -> (v as TileView).app?.let { launch(it, v) } }
        setOnLongClickListener { v -> (v as TileView).app?.let { tileMenu(it, v as TileView) }; true }
    }

    private fun invalidateTiles() {
        for (t in tiles.values) t.invalidate()
        for (i in 0 until dock.childCount) dock.getChildAt(i).invalidate()
    }

    private fun buildDock() {
        dock.removeAllViews()
        val tint = prefs.tintIcons
        val slots = spec.dockSlots
        val avail = (root.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels) - dp(24)
        val cell = minOf(dp(86 * spec.tileScale), avail / slots)
        for (key in prefs.dock.take(slots)) {
            val a = byKey[key] ?: continue
            val t = newTile()
            t.scale = spec.tileScale
            t.bind(a)
            t.tintIcons = tint
            t.setPalette(palette)
            dock.addView(t, LinearLayout.LayoutParams(cell, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun buildTabs() {
        tabs.removeAllViews()
        val hidden = prefs.hidden
        val used = apps.filter { it.key !in hidden }.map { it.cat }.toSet()
        for (c in Cat.entries) {
            if (c != Cat.ALL && c !in used) continue
            val sel = c == category
            tabs.addView(TextView(this).apply {
                text = if (sel) "[/${c.dir}]" else "/${c.dir}"
                typeface = Fonts.regular(this@MainActivity)
                textSize = 12f
                setTextColor(if (sel) palette.bright else palette.dim)
                setPadding(dp(5), dp(6), dp(5), dp(6))
                setOnClickListener {
                    if (category != c) {
                        fx.tap(it)
                        category = c
                        buildTabs()
                        refresh(true)
                    }
                }
            })
        }
    }

    private fun onBadges() {
        for (a in apps) {
            val n = Badges.count(a.pkg)
            if (n != a.badge) {
                val grew = n > a.badge
                a.badge = n
                tiles[a.key]?.let { it.invalidate(); if (grew) it.pulse() }
            }
        }
        for (i in 0 until dock.childCount) (dock.getChildAt(i) as? TileView)?.invalidate()
        updateStatus()
    }

    // =====================================================================
    // cajón y búsqueda
    // =====================================================================

    private fun openDrawer(focus: Boolean) {
        if (drawerOpen) { if (focus) showKeyboard(); return }
        drawerOpen = true
        fx.tap(home)
        updateEffects()
        drawer.translationY = root.height.toFloat()
        drawer.visibility = View.VISIBLE
        drawer.anim(300).translationY(0f).start()
        home.anim(240).alpha(0f).scaleX(.94f).scaleY(.94f).start()
        scroll.scrollTo(0, 0)
        grid.intro()
        if (focus) main.postDelayed({ showKeyboard() }, 120)
    }

    private fun closeDrawer(animate: Boolean = true) {
        if (!drawerOpen) return
        drawerOpen = false
        hideKeyboard()
        if (input.text.isNotEmpty()) input.setText("")
        if (animate) {
            drawer.anim(260).translationY(root.height.toFloat())
                .withEndAction { if (!drawerOpen) drawer.visibility = View.INVISIBLE }.start()
            home.anim(280, delay = 60).alpha(1f).scaleX(1f).scaleY(1f).start()
        } else {
            drawer.animate().cancel()
            drawer.visibility = View.INVISIBLE
            home.animate().cancel()
            home.alpha = 1f; home.scaleX = 1f; home.scaleY = 1f
        }
        updateEffects()
    }

    private fun showKeyboard() {
        input.requestFocus()
        getSystemService(InputMethodManager::class.java).showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(input.windowToken, 0)
        input.clearFocus()
    }

    private fun refresh(animate: Boolean) {
        val raw = input.text.toString().trim()
        val q = Search.normalize(raw)
        val isCmd = q.startsWith("/")
        val isWeb = raw.startsWith("?")
        val hidden = prefs.hidden
        val list: List<AppEntry> = when {
            isCmd || isWeb -> emptyList()
            q.isEmpty() -> apps.filter { it.key !in hidden && (category == Cat.ALL || it.cat == category) }
            else -> apps.asSequence().filter { it.key !in hidden }
                .map { it to Search.score(it.norm, q) }.filter { it.second > 0 }
                .sortedByDescending { it.second }.map { it.first }.toList()
        }
        results = list
        val views = list.mapNotNull { tiles[it.key] }
        val visible = views.toHashSet()
        list.forEachIndexed { i, a ->
            val t = tiles[a.key] ?: return@forEachIndexed
            val r = Search.range(a.norm, q)
            t.setHighlight(r?.first ?: -1, if (r != null) r.last + 1 else -1)
            t.hot = q.isNotEmpty() && i == 0
        }
        for (t in tiles.values) if (t !in visible) { t.hot = false; t.setHighlight(-1, -1) }
        grid.show(views, animate && drawerOpen)
        buildExtras(raw, q, list.isEmpty())
    }

    private fun buildExtras(raw: String, q: String, noApps: Boolean) {
        extras.removeAllViews()
        contactGen++
        when {
            q.startsWith("/") -> {
                val c = q.removePrefix("/").substringBefore(' ')
                Commands.list.filter { it.name.startsWith(c) }.take(6).forEach { cmd ->
                    extras.addView(extraRow("/${cmd.name} · ${cmd.desc}") { input.setText(""); runCommand(cmd.name, "") })
                }
            }
            raw.startsWith("?") -> {
                val w = raw.removePrefix("?").trim()
                if (w.isNotEmpty()) extras.addView(extraRow("~ buscar en la web: $w", bright = true) { webSearch(w) })
            }
            q.isNotEmpty() -> {
                Calc.eval(raw)?.let { r -> extras.addView(extraRow("= $r   (tocá para copiar)", bright = true) { copy(r) }) }
                if (q.length >= 2 && hasContacts()) queryContacts(raw, contactGen)
            }
        }
        if (noApps && extras.childCount == 0 && q.isNotEmpty() && !q.startsWith("/")) {
            showEmpty("bash: $raw: no encontrado\n\n?texto busca en la web · /ayuda")
        } else hideEmpty()
    }

    private fun extraRow(text: String, bright: Boolean = false, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        typeface = Fonts.regular(this@MainActivity)
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(if (bright) palette.bright else palette.fg)
        background = Ui.pressBg(palette)
        setPadding(dp(12), dp(9), dp(12), dp(9))
        setOnClickListener { fx.tap(it); onClick() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun showEmpty(text: String) {
        empty.text = text
        empty.visibility = View.VISIBLE
        empty.alpha = 0f
        empty.anim(200).alpha(1f).start()
    }

    private fun hideEmpty() { empty.visibility = View.GONE }

    private fun submit() {
        val raw = input.text.toString().trim()
        val q = Search.normalize(raw)
        when {
            raw.isEmpty() -> hideKeyboard()
            q.startsWith("/") -> {
                val parts = raw.removePrefix("/").trim().split(Regex("\\s+"), 2)
                input.setText("")
                runCommand(Search.normalize(parts[0]), parts.getOrElse(1) { "" })
            }
            raw.startsWith("?") -> webSearch(raw.removePrefix("?").trim())
            results.isNotEmpty() -> launch(results[0], tiles[results[0].key])
            else -> Calc.eval(raw)?.let { copy(it) } ?: showEmpty("bash: $raw: no encontrado")
        }
    }

    // ---------- contactos ----------

    private fun hasContacts() = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    private fun queryContacts(q: String, gen: Int) {
        io.execute {
            val found = ArrayList<Triple<Long, String, String>>()
            try {
                val uri = ContactsContract.Contacts.CONTENT_FILTER_URI.buildUpon().appendPath(q).build()
                contentResolver.query(
                    uri,
                    arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY),
                    null, null, null
                )?.use { c ->
                    while (c.moveToNext() && found.size < 3) {
                        found += Triple(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "")
                    }
                }
            } catch (e: Exception) { /* sin permiso o proveedor no disponible */ }
            main.post {
                if (gen != contactGen || found.isEmpty()) return@post
                hideEmpty()
                for ((id, lookup, name) in found) {
                    extras.addView(extraRow("@ ${name.lowercase()}") {
                        open(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.getLookupUri(id, lookup)))
                    })
                }
            }
        }
    }

    // =====================================================================
    // abrir apps, bloqueo y menús
    // =====================================================================

    private fun launch(app: AppEntry, v: View?) {
        if (app.locked) { unlockThenLaunch(app, v); return }
        doLaunch(app, v)
    }

    private fun doLaunch(app: AppEntry, v: View?) {
        (v as? TileView)?.pulse()
        fx.open(v ?: root)
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val opts = v?.takeIf { it.isAttachedToWindow && it.width > 0 }
            ?.let { ActivityOptions.makeClipRevealAnimation(it, 0, 0, it.width, it.height).toBundle() }
        try {
            startActivity(intent, opts)
        } catch (e: Exception) {
            flashMsg("err: no se pudo abrir ${app.display}", error = true)
            loadApps(false)
        }
    }

    private fun unlockThenLaunch(app: AppEntry, v: View?) {
        if (!Locker.secure(this)) {
            flashMsg("configurá un bloqueo de pantalla\npara usar apps cifradas", error = true)
            return
        }
        hideKeyboard()
        Locker.auth(this, app.display,
            onOk = {
                flashMsg("> acceso concedido")
                main.postDelayed({ doLaunch(app, v) }, 380)
            },
            onFail = {
                (v as? TileView)?.denyFx()
                fx.deny(v ?: root)
                flashMsg("> acceso denegado", error = true)
            })
    }

    private fun tileMenu(app: AppEntry, tile: TileView) {
        fx.long(tile)
        hideKeyboard()
        val dockList = prefs.dock
        val inDock = app.key in dockList
        val rows = ArrayList<Sheet.Row>()
        rows += Sheet.Row("abrir", palette.bright) { launch(app, tile) }
        rows += if (inDock) Sheet.Row("quitar del dock") { prefs.dock = dockList - app.key; buildDock() }
        else Sheet.Row("fijar en el dock") {
            val l = dockList.toMutableList()
            if (l.size >= spec.dockSlots) l.removeAt(l.size - 1)
            l += app.key
            prefs.dock = l
            buildDock()
            flashMsg("> fijada en el dock")
        }
        rows += Sheet.Row("renombrar") {
            sheet.input("renombrar · ${app.display}", app.label) { name ->
                val n = name.trim()
                prefs.setRename(app.key, if (n.isEmpty() || n == app.original) null else n)
                dataSig = prefs.dataSignature()
                app.label = if (n.isEmpty()) app.original else n
                tiles[app.key]?.bind(app)
                apps = apps.sortedBy { it.norm }
                buildDock()
                refresh(true)
            }
        }
        rows += Sheet.Row("ocultar") {
            prefs.hidden = prefs.hidden + app.key
            dataSig = prefs.dataSignature()
            refresh(true)
            buildTabs()
            flashMsg("> oculta · /ocultas para verla")
        }
        rows += if (app.locked) Sheet.Row("desbloquear") {
            Locker.auth(this, "desbloquear ${app.display}", onOk = { setLocked(app, false) }, onFail = { fx.deny(root) })
        } else Sheet.Row("bloquear con huella / pin") {
            if (!Locker.secure(this)) flashMsg("primero configurá un bloqueo\nde pantalla en android", error = true)
            else setLocked(app, true)
        }
        rows += Sheet.Row("info de la app") {
            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.pkg, null)))
        }
        rows += Sheet.Row("desinstalar", 0xFFFF5A5A.toInt()) {
            open(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.pkg, null)))
        }
        sheet.menu(app.display, rows)
    }

    private fun setLocked(app: AppEntry, on: Boolean) {
        prefs.locked = if (on) prefs.locked + app.key else prefs.locked - app.key
        dataSig = prefs.dataSignature()
        app.locked = on
        tiles[app.key]?.bind(app)
        buildDock()
        flashMsg(if (on) "> app cifrada" else "> app liberada")
    }

    private fun homeMenu() {
        sheet.menu("apex//shell", listOf(
            Sheet.Row("ajustes", palette.bright) { openSettings() },
            Sheet.Row("cambiar tema · ${palette.next().label}") { changePalette(palette.next()) },
            Sheet.Row("teñir el sistema con el tema") { applyWallpaper() },
            Sheet.Row("apps ocultas") { showHidden() },
            Sheet.Row("elegir launcher predeterminado") { open(Intent(Settings.ACTION_HOME_SETTINGS)) }
        ))
    }

    private fun showHidden() {
        val go = {
            val hidden = prefs.hidden.sorted()
            if (hidden.isEmpty()) flashMsg("> no hay apps ocultas")
            else sheet.menu("apps ocultas", hidden.map { key ->
                val name = byKey[key]?.display ?: AppRepo.labelFor(this, key)
                Sheet.Row(name) {
                    sheet.menu(name, listOf(
                        Sheet.Row("abrir", palette.bright) { byKey[key]?.let { launch(it, null) } },
                        Sheet.Row("volver a mostrar") {
                            prefs.hidden = prefs.hidden - key
                            dataSig = prefs.dataSignature()
                            buildTabs()
                            refresh(true)
                        }
                    ))
                }
            })
        }
        if (Locker.secure(this)) Locker.auth(this, "apps ocultas", onOk = { go() }, onFail = { fx.deny(root) }) else go()
    }

    private fun showLocked() {
        val locked = prefs.locked.sorted()
        if (locked.isEmpty()) { flashMsg("> no hay apps bloqueadas"); return }
        sheet.menu("apps bloqueadas", locked.map { key ->
            val name = byKey[key]?.display ?: AppRepo.labelFor(this, key)
            Sheet.Row("$name · liberar") {
                Locker.auth(this, "desbloquear $name", onOk = {
                    byKey[key]?.let { setLocked(it, false) } ?: run {
                        prefs.locked = prefs.locked - key
                        dataSig = prefs.dataSignature()
                    }
                }, onFail = { fx.deny(root) })
            }
        })
    }

    // =====================================================================
    // comandos
    // =====================================================================

    private fun runCommand(name: String, arg: String) {
        when (name) {
            "tema", "theme" -> {
                val p = Palette.entries.firstOrNull { it.id == Search.normalize(arg.trim()) } ?: palette.next()
                changePalette(p)
            }
            "fondo", "wallpaper" -> applyWallpaper()
            "ajustes", "config" -> openSettings()
            "lluvia", "rain" -> { prefs.rain = !prefs.rain; updateEffects(); flashMsg("> lluvia: ${onOff(prefs.rain)}") }
            "glitch" -> { prefs.glitch = !prefs.glitch; flashMsg("> glitch: ${onOff(prefs.glitch)}") }
            "scan" -> { prefs.scan = !prefs.scan; applyTheme(); flashMsg("> scanlines: ${onOff(prefs.scan)}") }
            "eco" -> { prefs.eco = !prefs.eco; updateEffects(); updateStatus(); flashMsg("> modo eco: ${onOff(prefs.eco)}") }
            "sonido", "sonidos" -> { prefs.sounds = !prefs.sounds; fx.ensure(); flashMsg("> sonidos: ${onOff(prefs.sounds)}") }
            "vibrar", "vibracion" -> { prefs.haptics = !prefs.haptics; flashMsg("> vibración: ${onOff(prefs.haptics)}") }
            "ocultas" -> showHidden()
            "bloqueadas" -> showLocked()
            "avisos", "notif" -> open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            "contactos" -> if (hasContacts()) flashMsg("> contactos: ya tenés acceso") else requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQ_CONTACTS)
            "wifi", "net" -> open(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
            "bt", "bluetooth" -> open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            "sistema", "android" -> open(Intent(Settings.ACTION_SETTINGS))
            "home", "launcher" -> open(Intent(Settings.ACTION_HOME_SETTINGS))
            "ayuda", "help", "" -> showHelp()
            else -> showEmpty("bash: /$name: comando no encontrado\n\n/ayuda lista los comandos")
        }
    }

    private fun onOff(b: Boolean) = if (b) "on" else "off"

    private fun showHelp() {
        hideKeyboard()
        grid.show(emptyList(), drawerOpen)
        extras.removeAllViews()
        val lines = ArrayList<String>()
        lines += "comandos"
        lines += ""
        Commands.list.forEach { lines += "/" + it.name.padEnd(11) + it.desc }
        lines += ""
        lines += "búsqueda"
        lines += ""
        lines += "texto      apps (también difusa: wsp)"
        lines += "2*3+1      calculadora"
        lines += "?texto     buscar en la web"
        lines += ""
        lines += "gestos"
        lines += ""
        lines += "↑          abrir apps"
        lines += "↓          notificaciones"
        lines += "mantener   menú de la app / inicio"
        lines += "hora       alarmas · mantener: tema"
        val w = lines.maxOf { it.length }
        showEmpty(lines.joinToString("\n") { it.padEnd(w) })
    }

    // =====================================================================
    // utilidades
    // =====================================================================

    private fun openSettings() = open(Intent(this, SettingsActivity::class.java))

    private fun open(i: Intent) {
        try {
            if (i.component?.packageName != packageName) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } catch (e: Exception) {
            flashMsg("err: no disponible en este teléfono", error = true)
        }
    }

    private fun webSearch(q: String) {
        if (q.isEmpty()) return
        val i = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q)
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))))
        }
    }

    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("apex", text))
        flashMsg("> copiado: $text")
    }

    @SuppressLint("WrongConstant")
    private fun expandNotifications() {
        try {
            val sbm = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sbm)
        } catch (t: Throwable) { /* algunos fabricantes lo bloquean */ }
    }

    private fun flashMsg(text: String, error: Boolean = false) {
        val seq = ++flashSeq
        val c = if (error) 0xFFFF3B3B.toInt() else palette.bright
        flash.setTextColor(c)
        flash.background = GradientDrawable().apply { setColor(0xEE000000.toInt()); setStroke(dp(1), withAlpha(c, 0x99)) }
        flash.visibility = View.VISIBLE
        flash.alpha = 0f
        flash.scaleX = .92f; flash.scaleY = .92f
        flash.anim(160).alpha(1f).scaleX(1f).scaleY(1f).start()
        Glyphs.decrypt(flash, text, 260)
        main.postDelayed({
            if (seq == flashSeq) flash.anim(220).alpha(0f).withEndAction { if (seq == flashSeq) flash.visibility = View.GONE }.start()
        }, 1300)
    }

    private fun updateClock() {
        val tz = TimeZone.getDefault()
        timeFmt.timeZone = tz
        dateFmt.timeZone = tz
        val now = Date()
        val t = timeFmt.format(now)
        clock.setText(t)
        date.text = dateFmt.format(now).lowercase()
        if (lastMinute.isNotEmpty() && t != lastMinute && resumed && prefs.glitch && !eco() && !drawerOpen) clock.glitch()
        lastMinute = t
    }

    private fun updateSys() {
        sysinfo.text = try { SystemInfo.line(this, oneLine = spec.compact || spec.tablet) } catch (e: Exception) { "" }
    }

    private fun updateStatus() {
        val bat = if (batteryPct < 0) "bat ??" else {
            val n = ((batteryPct + 5) / 10).coerceIn(0, 10)
            "bat [" + "#".repeat(n) + "-".repeat(10 - n) + "] $batteryPct%" + if (charging) " +chg" else ""
        }
        val sb = StringBuilder("$bat · pkg ${apps.size.toString().padStart(3, '0')}")
        if (Badges.granted(this)) {
            val n = Badges.total()
            if (n > 0) sb.append(" · avisos $n")
        }
        val warn = ArrayList<String>()
        if (eco()) warn += "modo eco"
        if (!isDefaultHome) warn += "! /home para fijar launcher"
        if (warn.isNotEmpty()) sb.append('\n').append(warn.joinToString(" · "))
        status.text = sb.toString()
        status.setTextColor(if (batteryPct in 0..15 && !charging) 0xFFFF3B3B.toInt() else palette.dim)
    }

    private fun checkDefaultHome(): Boolean {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        val ri = packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)
        return ri?.activityInfo?.packageName == packageName
    }

    private fun registerSystem(r: BroadcastReceiver, f: IntentFilter) {
        if (Ui.isTiramisu) registerReceiver(r, f, Context.RECEIVER_EXPORTED) else registerReceiver(r, f)
    }

    private fun safeUnregister(r: BroadcastReceiver) {
        try { unregisterReceiver(r) } catch (e: IllegalArgumentException) { /* no estaba registrado */ }
    }

    companion object {
        private var booted = false
        private val BOOT = Any()
        private const val REQ_CONTACTS = 7
    }
}

object Commands {
    class Cmd(val name: String, val desc: String)

    val list = listOf(
        Cmd("tema", "cambia el color"),
        Cmd("fondo", "tiñe android con el tema"),
        Cmd("ajustes", "ajustes de apex shell"),
        Cmd("lluvia", "lluvia matrix on/off"),
        Cmd("glitch", "glitch del reloj on/off"),
        Cmd("scan", "scanlines on/off"),
        Cmd("eco", "modo eco on/off"),
        Cmd("sonido", "sonidos on/off"),
        Cmd("vibrar", "vibración on/off"),
        Cmd("ocultas", "apps ocultas"),
        Cmd("bloqueadas", "apps bloqueadas"),
        Cmd("avisos", "permiso de notificaciones"),
        Cmd("contactos", "buscar contactos"),
        Cmd("wifi", "panel de internet"),
        Cmd("bt", "bluetooth"),
        Cmd("sistema", "ajustes de android"),
        Cmd("home", "elegir launcher"),
        Cmd("ayuda", "esta ayuda")
    )
}
