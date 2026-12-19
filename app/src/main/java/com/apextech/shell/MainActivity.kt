package com.apextech.shell

import android.annotation.SuppressLint

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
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
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    lateinit var prefs: Prefs
    lateinit var fx: Fx
    lateinit var sheet: Sheet
    lateinit var pin: PinOverlay
    lateinit var panel: QuickPanel
    private lateinit var charge: ChargeOverlay
    private lateinit var flashV: Flash
    lateinit var spec: Layout
    private lateinit var icons: IconLoader
    lateinit var launcher: LauncherUi
    private var watchAt = 0L

    private lateinit var root: FrameLayout
    private lateinit var pagesHost: FrameLayout
    private lateinit var overlay: FrameLayout
    private lateinit var nav: NavBar
    private lateinit var sweep: View
    private var guestView: View? = null

    lateinit var home: HomePage
    lateinit var appsPage: AppsPage
    lateinit var notis: NotisPage
    lateinit var control: ControlPage
    lateinit var shield: ShieldPage
    private val pages = LinkedHashMap<String, Page>()
    var current = "inicio"
        private set

    var apps: List<AppEntry> = emptyList()
    val byKey = HashMap<String, AppEntry>()
    val tiles = HashMap<String, AppTile>()
    private val iconCache = HashMap<String, Bitmap>()
    private var loadGen = 0
    private var resumed = false
    private var iconSig = ""
    private var dataSig = ""
    var wifiDismissed = ""
    private var insetTop = 0
    private var insetBottom = 0

    // ---------------------------------------------------------------- receptores
    private val tick = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { home.updateTime(true); home.updateStats(); launcher.checkAuto(); launcher.updateChips(); if (current == "inicio") home.updateConstellation() }
    }
    private val power = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_POWER_CONNECTED -> if (prefs.chargeAnim && !prefs.guest) charge.show()
                else -> { home.updateStats(); applyEffects() }
            }
        }
    }
    private val packages = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { loadApps(false) }
    }
    private val netCb = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { MAIN.post { checkWifi() } }
        override fun onLost(network: Network) { MAIN.post { home.showWifiAlert(null) } }
    }
    private val notifListener: () -> Unit = { onNotifs() }
    private val mediaListener: () -> Unit = { home.updateMedia(); notis.updateMedia() }

    // =====================================================================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        T.p = prefs.palette
        LockScreen.register(applicationContext)   // respaldo: también lo registra el servicio de notificaciones
        // 3.13: el fondo de bloqueo de Apex pasa a ser el globo (una vez, si usabas el fondo automático)
        if (!prefs.sp.getBoolean("lock_globe_v1", false)) {
            prefs.sp.edit().putBoolean("lock_globe_v1", true).apply()
            if (prefs.lockWallAuto || LockGlobe.enabled(this)) applyWallpaper(silent = false)
        } else if (LockGlobe.enabled(this)) LockGlobe.schedule(this)
        fx = Fx(this, prefs)
        icons = IconLoader(this)
        spec = Layout.of(this)
        UiScale.update(this)
        Notify.channels(this)
        try { ApexJob.schedule(this) } catch (e: Exception) { }
        applyOrientation()
        lightProfileIfNeeded()
        build()
        launcher = LauncherUi(this)
        FwStore.pulses += { e -> MAIN.post {
            if (current == "inicio") {
                home.constellation.pulse(if (e.blocked) "threat" else "app:" + e.app, if (e.blocked) T.p.danger else T.p.accent, !e.blocked)
                if (home.mapStyle && !prefs.panic && !prefs.guest) home.map.pulse(e.country, if (e.blocked) T.p.danger else T.p.accent)
                if (home.globeStyle && !prefs.panic && !prefs.guest) home.globe.pulse(e.country, if (e.blocked) T.p.danger else T.p.accent)
                TickerFeed.fromEntry(e)?.let { home.ticker.push(it) }
            }
        } }
        registerSystem(packages, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED); addAction(Intent.ACTION_PACKAGE_REPLACED); addDataScheme("package")
        })
        NotifStore.listeners += notifListener
        MediaCtl.listeners += mediaListener
        iconSig = prefs.iconSignature(); dataSig = prefs.dataSignature()
        loadApps(true)
        showPage("inicio", false)
        if (savedInstanceState == null && !booted && prefs.boot) boot()
        booted = true
        handleAction(intent)
    }

    /** Arma (o rearma, al cambiar de tema) toda la interfaz. */
    private fun build() {
        window.setBackgroundDrawable(Bg.window(this, prefs.scan))
        Ui.edgeToEdge(window)
        root = FrameLayout(this)
        pagesHost = FrameLayout(this)
        root.addView(pagesHost, flp())
        sweep = View(this).apply {
            background = Bg.pill(this@MainActivity, T.p.primary); alpha = 0f
            elevation = dp(10).toFloat()
        }
        root.addView(sweep, flp(dp(2), MATCH))
        nav = NavBar(this)
        root.addView(nav, flp(WRAP, dp(62), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        overlay = FrameLayout(this)
        root.addView(overlay, flp())
        sheet = Sheet(overlay, fx)
        pin = PinOverlay(this); charge = ChargeOverlay(this); flashV = Flash(this); panel = QuickPanel(this, object : PanelHost {
            override fun tap(v: View) = fx.tap(v)
            override fun open(i: Intent) = this@MainActivity.open(i)
            override fun flash(msg: String, error: Boolean) { this@MainActivity.flash(msg, error) }
            override fun go(page: String) = this@MainActivity.go(page)
            override fun eco() { prefs.eco = !prefs.eco; applyEffects() }
        })
        overlay.addView(panel.root, flp())
        overlay.addView(charge.root, flp())
        overlay.addView(flashV.view, flp(WRAP, WRAP, Gravity.CENTER))
        overlay.addView(pin.root, flp())
        setContentView(root)

        home = HomePage(this); appsPage = AppsPage(this); notis = NotisPage(this); control = ControlPage(this); shield = ShieldPage(this)
        pages.clear()
        pages["inicio"] = home; pages["apps"] = appsPage; pages["notis"] = notis; pages["control"] = control; pages["escudo"] = shield
        for (p in pages.values) { pagesHost.addView(p.root, flp()); p.root.visibility = View.GONE }
        appsPage.grid.tileScale = spec.tileScale
        appsPage.grid.columnsPref = prefs.columns
        nav.onSelect = { k -> fx.tap(nav); go(k) }
        buildNav()

        root.setOnApplyWindowInsetsListener { _, ins ->
            val p = Ui.insets(ins)
            val ime = Ui.imeVisible(ins)
            insetTop = p[1]; insetBottom = p[3]
            pagesHost.setPadding(p[0], p[1], p[2], p[3])
            (nav.layoutParams as FrameLayout.LayoutParams).bottomMargin = p[3] + dp(18)
            nav.visibility = if (ime || prefs.guest) View.GONE else View.VISIBLE
            appsPage.setKeyboard(ime)
            sheet.bottomInset = p[3]
            pin.root.setPadding(0, p[1], 0, p[3])
            panel.applyInsets(p[1])
            guestView?.setPadding(p[0], p[1], p[2], p[3])
            ins
        }
        sheet.maxWidthPx = if (spec.tablet) dp(520) else Int.MAX_VALUE
        if (prefs.guest) showGuest()
    }

    private fun buildNav() {
        val items = ArrayList<NavBar.Item>()
        items += NavBar.Item("inicio", "inicio", R.drawable.ic_home)
        items += NavBar.Item("apps", "apps", R.drawable.ic_apps)
        if (!prefs.panic) {
            items += NavBar.Item("notis", "notis", R.drawable.ic_bell)
            items += NavBar.Item("control", "control", R.drawable.ic_ctrl)
            items += NavBar.Item("escudo", "escudo", R.drawable.ic_shield)
        }
        nav.setItems(items)
        nav.select(current, false)
        nav.setBadge("notis", NotifStore.total())
    }

    // =====================================================================
    // navegación entre apartados
    // =====================================================================
    fun go(key: String) {
        if (prefs.panic && key !in setOf("inicio", "apps")) { flash("no disponible", true); return }
        if (key == current) { if (key == "escudo") shield.back(); return }
        showPage(key, true)
    }

    private fun showPage(key: String, animate: Boolean) {
        val old = pages[current]
        val next = pages[key] ?: return
        val keys = pages.keys.toList()
        val dir = if (keys.indexOf(key) > keys.indexOf(current)) 1 else -1
        if (old != null && old !== next) {
            old.onHide()
            if (animate) old.root.anim(380).translationX(-dir * root.width * 0.25f).alpha(0f).withEndAction { old.root.visibility = View.GONE; old.root.translationX = 0f; old.root.alpha = 1f }.start()
            else old.root.visibility = View.GONE
        }
        current = key
        next.root.visibility = View.VISIBLE
        if (animate) {
            next.root.translationX = dir * root.width * 0.35f; next.root.alpha = 0f
            next.root.anim(420).translationX(0f).alpha(1f).start()
            sweep.alpha = 1f
            sweep.translationX = if (dir > 0) root.width.toFloat() else 0f
            sweep.anim(450).translationX(if (dir > 0) 0f else root.width.toFloat()).alpha(0f).start()
        }
        nav.select(key, animate)
        next.onShow()
    }

    // =====================================================================
    // ciclo de vida
    // =====================================================================
    override fun onResume() {
        super.onResume()
        resumed = true
        if (T.p != prefs.palette) { T.p = prefs.palette; rebuild(); return }
        applyOrientation()
        appsPage.grid.columnsPref = prefs.columns
        val iS = prefs.iconSignature(); val dS = prefs.dataSignature()
        if (iS != iconSig) { iconSig = iS; dataSig = dS; iconCache.clear(); loadApps(true) } else if (dS != dataSig) { dataSig = dS; loadApps(false) }
        window.setBackgroundDrawable(Bg.window(this, prefs.scan))
        registerSystem(tick, IntentFilter().apply { addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED) })
        registerSystem(power, IntentFilter().apply { addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_BATTERY_CHANGED); addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) })
        try { getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(netCb) } catch (e: Exception) { }
        MediaCtl.start(this)
        home.updateTime(false); home.updateStats(); home.updateFeed(); home.updateMedia()
        if (prefs.weather) Weather.refresh(prefs) { home.updateWeather(it) } else home.updateWeather(null)
        checkWifi()
        launcher.checkAuto(); launcher.updateChips()
        if (System.currentTimeMillis() - watchAt > 5 * 60_000L) { watchAt = System.currentTimeMillis(); BG.execute { try { Watchdog.run(applicationContext) } catch (e: Exception) { } } }
        fx.ensure()
        nav.setBadge("notis", NotifStore.total())
        pages[current]?.onShow()
    }

    override fun onPause() {
        resumed = false
        safeUnregister(tick); safeUnregister(power)
        try { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(netCb) } catch (e: Exception) { }
        MediaCtl.stop()
        pages[current]?.onHide()
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        if (::launcher.isInitialized) { launcher.widgets.start(); launcher.refreshWidgets() }
    }

    override fun onStop() {
        super.onStop()
        launcher.widgets.stop()
        sheet.dismiss()
        panel.hide()
        charge.hide()
        if (current == "apps") appsPage.clear()
        if (shield.sub == "vault" || shield.sub == "totp") shield.show("hub")
    }

    override fun onDestroy() {
        safeUnregister(packages)
        NotifStore.listeners -= notifListener
        MediaCtl.listeners -= mediaListener
        fx.release()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // botón de inicio
        if (sheet.isShowing) sheet.dismiss()
        if (charge.isShowing) charge.hide()
        if (prefs.guest) return
        if (handleAction(intent)) return
        if (current != "inicio") go("inicio")
    }

    /** Acciones pedidas desde la pantalla de ajustes. */
    private fun handleAction(i: Intent?): Boolean {
        // qr de vinculación de apex deck (pc) leído con la cámara
        if (i?.data?.scheme == "apexdeck") {
            val raw = i.dataString ?: return false
            i.data = null
            if (prefs.guest || prefs.panic) { flash("no disponible en este modo", true); return true }
            MAIN.post { shield.link.pairFrom(raw) }
            return true
        }
        // compartir → apex shell: se manda a la pc vinculada
        if (i?.action == Intent.ACTION_SEND) {
            if (prefs.guest || prefs.panic) return true
            val copy = Intent(i); i.action = null
            MAIN.post { shield.link.share(copy) }
            return true
        }
        // enlace apexshell://audit desde la cámara, un qr o un link
        if (i?.data?.scheme == "apexshell") {
            val raw = i.dataString ?: return false
            i.data = null
            if (prefs.guest || prefs.panic) { flash("no disponible en este modo", true); return true }
            MAIN.post { shield.audit.open(raw) }
            return true
        }
        // tocaste un .apk: se analiza antes de instalar
        if (i?.action == Intent.ACTION_VIEW && (i.type == "application/vnd.android.package-archive" || i.data?.path?.endsWith(".apk") == true)) {
            val u = i.data ?: return false
            i.data = null
            if (prefs.guest || prefs.panic) return true
            MAIN.post { shield.guard.inspectApk(u) }
            return true
        }
        when (i?.getStringExtra("apex_action")) {
            "alarm" -> { go("escudo"); shield.show("alarm"); if (AlarmService.triggered) shield.guard.disarm() }
            "watch" -> { go("escudo"); shield.show("watch") }
            "monitor" -> { go("escudo"); shield.show("monitor") }
            "page_escudo" -> go("escudo")
            "page_control" -> go("control")
            "change_pin" -> pin.change()
            "vault" -> { go("escudo"); shield.openVault() }
            "log" -> { go("escudo"); shield.show("log") }
            "locked" -> lockedList()
            else -> return false
        }
        i.removeExtra("apex_action")
        return true
    }

    // ---------------------------------------------------------------- deslizar hacia abajo en el inicio
    private var pullY = 0f; private var pullX = 0f; private var pulling = 0   // 0 nada · 1 mirando · 2 abrió · -1 descartado
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pullY = e.rawY; pullX = e.rawX
                pulling = if (current == "inicio" && !panel.isShowing && !sheet.isShowing && !pin.isShowing && !charge.isShowing && !prefs.guest
                    && home.root.scrollY == 0 && e.rawY < resources.displayMetrics.heightPixels * 0.7f) 1 else 0
            }
            MotionEvent.ACTION_MOVE -> if (pulling == 1) {
                val dy = e.rawY - pullY; val dx = kotlin.math.abs(e.rawX - pullX)
                if (dx > dp(40) || dy < -dp(20)) pulling = -1
                else if (dy > dp(72) && dy > dx * 2) {
                    pulling = 2
                    super.dispatchTouchEvent(MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }.also { MAIN.post { it.recycle() } })
                    fx.tap(root)
                    if (prefs.sp.getBoolean("panel_pull", true)) panel.show() else expandSystemPanel()
                    return true
                }
            }
        }
        if (pulling == 2) { if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) pulling = 0; return true }
        return super.dispatchTouchEvent(e)
    }

    @SuppressLint("WrongConstant")
    private fun expandSystemPanel() {
        try { val sb = getSystemService("statusbar"); sb.javaClass.getMethod("expandNotificationsPanel").invoke(sb) } catch (e: Exception) { }
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        when {
            panel.isShowing -> panel.hide()
            sheet.isShowing -> sheet.dismiss()
            pin.isShowing -> pin.hide()
            charge.isShowing -> charge.hide()
            prefs.guest -> {}
            current == "escudo" && shield.back() -> {}
            current == "apps" && appsPage.input.text.isNotEmpty() -> appsPage.clear()
            current != "inicio" -> go("inicio")
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val old = spec; val oldScale = UiScale.f
        spec = Layout.of(this); UiScale.update(this)
        if (old != spec || oldScale != UiScale.f) rebuild()
    }

    fun rebuildUi() = rebuild()

    private fun rebuild() {
        pages[current]?.onHide()
        val keep = current
        guestView = null; guestGrid = null
        tiles.clear()
        build()
        current = ""
        onAppsLoaded(apps)
        showPage(if (prefs.panic && keep !in setOf("inicio", "apps")) "inicio" else keep.ifEmpty { "inicio" }, false)
        if (::launcher.isInitialized) { launcher.refreshWidgets(); launcher.updateChips() }
        if (resumed) { home.updateTime(false); home.updateStats(); home.updateFeed(); home.updateMedia(); home.updateWeather(Weather.cached(prefs)) }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val ok = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        when (requestCode) {
            REQ_CAM -> { if (ok) prefs.intruderPhoto = true; if (current == "escudo") shield.show("log") }
            REQ_LOC, REQ_BT -> if (current == "escudo") shield.show(shield.sub)
            REQ_CONTACTS -> flash(if (ok) "> contactos: acceso concedido" else "> contactos: denegado", !ok)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_FILE && resultCode == RESULT_OK) data?.data?.let { shield.lab.onFile(it) }
        if (requestCode == REQ_PDF && resultCode == RESULT_OK) data?.data?.let { shield.audit.onPdf(it) }
        if (requestCode == REQ_APK && resultCode == RESULT_OK) data?.data?.let { shield.guard.inspectApk(it) }
        if (requestCode == REQ_VPN) { if (resultCode == RESULT_OK) shield.guard.onVpnReady() else flash("sin permiso de vpn no se puede prender el firewall", true) }
        if (requestCode == REQ_WIDGET_BIND || requestCode == REQ_WIDGET_CONFIG) launcher.onResult(requestCode, resultCode)
    }

    // =====================================================================
    // apps
    // =====================================================================
    private fun loadApps(reloadPack: Boolean) {
        val gen = ++loadGen
        val tint = prefs.tintIcons; val pack = prefs.iconPack; val size = dp(40 * spec.tileScale)
        val cache = HashMap(iconCache)
        BG.execute {
            if (reloadPack) icons.setPack(pack)
            val list = AppRepo.load(this, prefs)
            for (a in list) a.icon = cache[a.key]
            MAIN.post { if (gen == loadGen && !isDestroyed) onAppsLoaded(list) }
            var n = 0
            for (a in list) {
                if (gen != loadGen) return@execute
                if (a.icon != null) continue
                try { icons.load(a, size, tint) } catch (e: Exception) { }
                if (++n % 10 == 0) MAIN.post { if (gen == loadGen) invalidateTiles() }
            }
            MAIN.post { if (gen == loadGen) { for (a in list) a.icon?.let { iconCache[a.key] = it }; invalidateTiles(); if (current == "notis") notis.refresh() } }
        }
    }

    private fun onAppsLoaded(list: List<AppEntry>) {
        apps = list
        byKey.clear(); list.forEach { byKey[it.key] = it }
        val tint = prefs.tintIcons
        for (a in list) {
            val t = tiles.getOrPut(a.key) { newTile() }
            t.bind(a); t.tintIcons = tint; t.scale = spec.tileScale
            a.badge = NotifStore.count(a.pkg)
        }
        tiles.keys.retainAll(byKey.keys)
        appsPage.grid.setAll(list.mapNotNull { tiles[it.key] })
        if (!prefs.dockConfigured) prefs.dock = AppRepo.defaultDock(this, list)
        buildDock()
        if (prefs.guest) fillGuest()
        appsPage.setCount(list.size)
        appsPage.buildChips()
        appsPage.refresh(false)
    }

    fun reloadData() { dataSig = prefs.dataSignature(); loadApps(false) }

    /** Apps visibles según el modo (ocultas y bloqueadas desaparecen en pánico). */
    fun visibleApps(): List<AppEntry> {
        val hidden = prefs.hidden + Profiles.hidden(prefs)
        return apps.filter { it.key !in hidden && !(prefs.panic && it.locked) }
    }

    fun newTile(): AppTile = AppTile(this).apply {
        setOnClickListener { v -> (v as AppTile).app?.let { launch(it, v) } }
        setOnLongClickListener { v -> (v as AppTile).app?.let { tileMenu(it, v as AppTile) }; true }
    }

    private fun invalidateTiles() {
        for (t in tiles.values) t.invalidate()
        guestGrid?.let { g -> for (i in 0 until g.childCount) g.getChildAt(i).invalidate() }
        for (i in 0 until home.dock.childCount) home.dock.getChildAt(i).invalidate()
    }

    private fun buildDock() {
        val list = ArrayList<AppTile>()
        for (key in prefs.dock.take(spec.dockSlots)) {
            val a = byKey[key] ?: continue
            if (prefs.panic && a.locked) continue
            list += newTile().apply { bind(a); tintIcons = prefs.tintIcons; scale = spec.tileScale }
        }
        home.buildDock(list)
    }

    fun appIcon(pkg: String): Bitmap? = apps.firstOrNull { it.pkg == pkg }?.icon

    fun launch(app: AppEntry, v: View?, skipLock: Boolean = false) {
        if (!skipLock && launcher.focusGate(app) { launch(app, v, true) }) return
        if (app.locked && !skipLock) {
            pin.ask(app.display, app.display, onOk = { doLaunch(app, v) }, onCancel = { (v as? AppTile)?.denyFx() })
            return
        }
        doLaunch(app, v)
    }

    private fun doLaunch(app: AppEntry, v: View?) {
        (v as? AppTile)?.pulse()
        fx.open(v ?: root)
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val opts = v?.takeIf { it.isAttachedToWindow && it.width > 0 }?.let { ActivityOptions.makeClipRevealAnimation(it, 0, 0, it.width, it.height).toBundle() }
        try { startActivity(i, opts) } catch (e: Exception) { flash("no se pudo abrir ${app.display}", true); loadApps(false) }
    }

    fun tileMenu(app: AppEntry, tile: AppTile) {
        if (prefs.guest) return
        fx.long(tile)
        appsPage.hideKeyboard()
        val dock = prefs.dock
        val rows = ArrayList<Sheet.Row>()
        rows += Sheet.Row("abrir", T.p.primary, R.drawable.ic_home) { launch(app, tile) }
        rows += if (app.key in dock) Sheet.Row("quitar del dock", 0, R.drawable.ic_x) { prefs.dock = dock - app.key; buildDock() }
        else Sheet.Row("fijar en el dock", 0, R.drawable.ic_plus) {
            val l = dock.toMutableList(); if (l.size >= spec.dockSlots) l.removeAt(l.size - 1); l += app.key; prefs.dock = l; buildDock(); flash("> fijada en el dock")
        }
        rows += Sheet.Row("renombrar", 0, R.drawable.ic_code) {
            sheet.input("renombrar · ${app.display}", app.label) { n ->
                val v = n.trim()
                prefs.setRename(app.key, if (v.isEmpty() || v == app.original) null else v)
                reloadData()
            }
        }
        rows += Sheet.Row("ocultar en la bóveda", 0, R.drawable.ic_eye) { prefs.hidden = prefs.hidden + app.key; reloadData(); flash("> oculta · está en la bóveda") }
        rows += if (app.locked) Sheet.Row("desbloquear", T.p.accent, R.drawable.ic_lock) {
            pin.ask("desbloquear", app.display, onOk = { prefs.locked = prefs.locked - app.key; reloadData(); flash("> app liberada") })
        } else Sheet.Row("bloquear con pin", T.p.accent, R.drawable.ic_lock) {
            val doLock = { prefs.locked = prefs.locked + app.key; reloadData(); flash("> app cifrada") }
            if (!PinStore.has(prefs)) pin.ask("", "crear pin", onOk = doLock) else doLock()
        }
        rows += Sheet.Row("info de la app", 0, R.drawable.ic_gear) { open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.pkg, null))) }
        rows += Sheet.Row("desinstalar", T.p.danger, R.drawable.ic_trash) { open(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.pkg, null))) }
        sheet.menu(app.display, rows)
    }

    private fun lockedList() {
        val keys = prefs.locked.sorted()
        if (keys.isEmpty()) { flash("> no hay apps bloqueadas"); return }
        sheet.menu("tocá para liberar", keys.map { k ->
            Sheet.Row(byKey[k]?.display ?: AppRepo.labelFor(this, k), 0, R.drawable.ic_lock) {
                pin.ask("liberar app", byKey[k]?.display ?: k, onOk = { prefs.locked = prefs.locked - k; reloadData(); flash("> app liberada") })
            }
        })
    }

    // =====================================================================
    // notificaciones
    // =====================================================================
    private fun onNotifs() {
        nav.setBadge("notis", NotifStore.total())
        for (a in apps) {
            val n = NotifStore.count(a.pkg)
            if (n != a.badge) { val grew = n > a.badge; a.badge = n; tiles[a.key]?.let { it.invalidate(); if (grew) it.pulse() } }
        }
        for (i in 0 until home.dock.childCount) home.dock.getChildAt(i).invalidate()
        home.updateFeed()
        if (current == "inicio") home.updateConstellation()
        if (current == "notis") notis.refresh()
    }

    // =====================================================================
    // modos
    // =====================================================================
    fun enterPanic() {
        if (!PinStore.has(prefs)) { pin.ask("", "crear pin", onOk = { enterPanic() }); return }
        prefs.panic = true
        AccessLog.add(this, true, "panico", "inicio", "modo pánico activado")
        sheet.dismiss()
        rebuild()
        showPage("inicio", false)
        fx.long(root)
    }

    fun exitPanic() = pin.ask("salir del modo pánico", "modo pánico", onOk = {
        prefs.panic = false
        AccessLog.add(this, true, "panico", "inicio", "modo pánico desactivado")
        rebuild()
    })

    fun enterGuest() {
        if (!PinStore.has(prefs)) { pin.ask("", "crear pin", onOk = { enterGuest() }); return }
        prefs.guest = true
        AccessLog.add(this, true, "invitado", "${prefs.guestApps.size} apps", "modo invitado activado")
        rebuild()
    }

    private var guestGrid: FlowLayout? = null

    /** Las apps del invitado se cargan en segundo plano: se completan cuando llegan. */
    private fun fillGuest() {
        val grid = guestGrid ?: return
        grid.removeAllViews()
        for (key in prefs.guestApps) {
            val a = byKey[key] ?: continue
            val t = AppTile(this).apply { bind(a); scale = 1.15f; tintIcons = prefs.tintIcons }
            t.setOnClickListener { doLaunch(a, t) }
            grid.addView(t, FrameLayout.LayoutParams(dp(92), WRAP))
        }
    }

    private fun showGuest() {
        pagesHost.visibility = View.GONE
        nav.visibility = View.GONE
        val v = vbox(Gravity.CENTER_HORIZONTAL)
        v.setPadding(dp(16), dp(12) + insetTop, dp(16), dp(16) + insetBottom)
        val banner = hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.card(this@MainActivity, 22, withAlpha(T.p.secondary, 0x88), T.p.secondary, 0x1C); setPadding(dp(14), dp(12), dp(12), dp(12)) }
        banner.addView(icon(R.drawable.ic_guest, T.p.secondary, 22), lp(dp(22), dp(22)).m(r = dp(12)))
        val bc = vbox(); bc.addView(text("modo invitado", 15f)); bc.addView(text("${prefs.guestApps.size} apps disponibles", 10f, T.p.muted, mono = true))
        banner.addView(bc, lp(0, WRAP, 1f))
        banner.addView(act("salir", 2, T.p.secondary) {
            pin.ask("salir del modo invitado", "modo invitado", onOk = {
                prefs.guest = false; AccessLog.add(this, true, "invitado", "", "modo invitado desactivado"); rebuild()
            })
        })
        v.addView(banner, lp())
        val clock = HackText(this).apply { setTextSizePx(sp(60f)); setText(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())) }
        v.addView(clock, lp(WRAP, WRAP).m(t = dp(30)))
        v.addView(label("hola · ゲスト"), lp(WRAP, WRAP))
        val grid = FlowLayout(this)
        guestGrid = grid
        fillGuest()
        v.addView(grid, lp(WRAP, WRAP).m(t = dp(30)))
        val blocked = vbox().apply { background = Bg.card(this@MainActivity); setPadding(dp(16), dp(14), dp(16), dp(14)) }
        blocked.addView(label("bloqueado para el invitado"))
        for (t in listOf("notificaciones y mensajes", "ajustes, wifi y escudo", "apps ocultas y bóveda", "cambiar el launcher")) {
            val r = hbox(Gravity.CENTER_VERTICAL).apply { setPadding(0, dp(6), 0, dp(6)) }
            r.addView(icon(R.drawable.ic_lock, T.p.muted, 13), lp(dp(13), dp(13)).m(r = dp(10))); r.addView(text(t, 12f))
            blocked.addView(r)
        }
        v.addView(blocked, lp().m(t = dp(30)))
        guestView = v
        root.addView(v, 1, flp())
    }

    // =====================================================================
    // comandos del buscador
    // =====================================================================
    fun runCommand(name: String, arg: String) {
        when (name) {
            "escudo" -> go("escudo")
            "lab" -> { go("escudo"); shield.show("lab") }
            "bloqueo", "pantalla de bloqueo" -> applyWallpaper()
            "huella" -> { if (LockScreen.withFingerprint(this)) flash("huella en la pantalla apex: activa") else { flash("accesibilidad › apex · bloqueo y panel → activar"); LockScreen.openAccess(this) } }
            "lock", "pantalla apex" -> { if (LockScreen.enable(this)) flash("pantalla de bloqueo apex activada · apagá y prendé la pantalla") else flash("activá \"mostrar sobre otras apps\" para Apex y repetí la orden") }
            "protector", "salvapantallas" -> { open(Intent(android.provider.Settings.ACTION_DREAM_SETTINGS)); flash("elegí \"Apex · globo\"") }
            "panel", "notificaciones", "cortina" -> panel.show()
            "concurso", "side", "examen", "eni" -> AcademyActivity.concurso(this)
            "academia", "aprender", "curso", "estudiar" -> AcademyActivity.open(this, if (arg.startsWith("term")) "term" else if (arg.startsWith("rep")) "review" else null)
            "tls", "cert" -> { go("escudo"); shield.show("lab:tls") }
            "dns" -> { go("escudo"); shield.show("lab:dns") }
            "hash" -> { go("escudo"); shield.show("lab:hash") }
            "jwt", "b64", "decode" -> { go("escudo"); shield.show("lab:dec") }
            "cve", "kev" -> { go("escudo"); shield.show("lab:kev") }
            "auditar", "audit" -> { go("escudo"); shield.audit.scan() }
            "qr" -> shield.guard.scanQr()
            "2fa", "totp" -> shield.guard.openTotp()
            "firewall", "fw" -> { go("escudo"); shield.show("fw") }
            "alarma" -> { go("escudo"); shield.show("alarm") }
            "monitor" -> { go("escudo"); shield.show("monitor") }
            "vigilante" -> { go("escudo"); shield.show("watch") }
            "apk" -> { go("escudo"); shield.show("apk") }
            "ping", "trace", "whois", "speed", "dnschk" -> { go("escudo"); shield.show("lab:$name") }
            "foco" -> launcher.focusMenu()
            "mapa" -> { go("escudo"); shield.show("map") }
            "perfil", "trabajo", "personal" -> if (name == "perfil") launcher.profileMenu() else launcher.switchProfile(if (name == "trabajo") Profiles.WORK else Profiles.PERSONAL)
            "widget" -> launcher.addWidget()
            "tags", "rastreadores" -> { go("escudo"); shield.show("lab:trackers") }
            "red", "net" -> { go("escudo"); shield.show("net") }
            "boveda" -> { go("escudo"); shield.openVault() }
            "pass", "clave" -> {
                val n = arg.trim().toIntOrNull()?.coerceIn(8, 64) ?: 20
                val p = PassGen.generate(n, true, true, true, true)
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("apex", p))
                flash("> clave de $n copiada · 60 s")
                MAIN.postDelayed({ try { val cm = getSystemService(ClipboardManager::class.java); if (cm.primaryClip?.getItemAt(0)?.text?.toString() == p) cm.clearPrimaryClip() } catch (e: Exception) { } }, 60_000)
            }
            "link" -> shield.openLink(arg)
            "panico" -> enterPanic()
            "invitado" -> { go("escudo") }
            "tema", "theme" -> changePalette(Palette.entries.firstOrNull { it.id == Search.normalize(arg.trim()) } ?: T.p.next())
            "fondo", "wallpaper" -> applyWallpaper()
            "eco" -> { prefs.eco = !prefs.eco; applyEffects(); flash("> modo eco: ${if (prefs.eco) "on" else "off"}") }
            "ajustes", "config" -> openSettings()
            "wifi" -> open(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
            "bt", "bluetooth" -> open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            "sistema", "android" -> open(Intent(Settings.ACTION_SETTINGS))
            "avisos", "notif" -> open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            "contactos" -> requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQ_CONTACTS)
            "ocultas" -> { go("escudo"); shield.openVault() }
            "home", "launcher" -> open(Intent(Settings.ACTION_HOME_SETTINGS))
            "ayuda", "help", "" -> appsPage.showHelp()
            else -> flash("bash: /$name: no encontrado", true)
        }
    }

    // =====================================================================
    // tema, efectos y sistema
    // =====================================================================
    fun eco(): Boolean = prefs.eco || !android.animation.ValueAnimator.areAnimatorsEnabled() ||
        (prefs.ecoAuto && getSystemService(PowerManager::class.java).isPowerSaveMode)

    fun applyEffects() {
        if (current == "inicio") { if (prefs.spin && !eco()) home.clock.ticks.startSpin() else home.clock.ticks.stopSpin(); home.constellation.animate = prefs.spin && !eco(); home.map.animate = prefs.spin && !eco(); home.globe.animate = prefs.spin && !eco(); home.ticker.animate = !eco() }
        home.updateStats()
    }

    fun changePalette(p: Palette) {
        if (p == T.p) return
        prefs.palette = p; T.p = p
        rebuild()
        if (prefs.lockWallAuto) applyWallpaper(silent = true)
        flash("> tema: ${p.label}")
    }

    fun applyWallpaper(silent: Boolean = false) {
        val p = T.p
        if (!silent) flash("> generando el globo de bloqueo…")
        BG.execute {
            val err = ThemeWallpaper.apply(applicationContext, p, lockOnly = true)
            MAIN.post { if (!silent || err != null) flash(if (err == null) "> globo en la pantalla de bloqueo · se renueva cada 30 min" else "no se pudo poner el globo: $err", err != null) }
        }
    }

    private fun checkWifi() {
        if (!prefs.wifiAlert) { home.showWifiAlert(null); return }
        val i = try { NetScan.info(this) } catch (e: Exception) { null }
        if (i != null && i.insecure && wifiDismissed != (i.ssid ?: "?")) home.showWifiAlert(i) else home.showWifiAlert(null)
    }

    fun openSettings() = open(Intent(this, SettingsActivity::class.java))

    fun open(i: Intent): Boolean = try {
        if (i.component?.packageName != packageName) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(i); true
    } catch (e: Exception) { flash("no disponible en este teléfono", true); false }

    fun webSearch(q: String) {
        if (q.isEmpty()) return
        try { startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q)))) }
    }

    fun copy(t: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("apex", t))
        flash("> copiado: ${t.take(40)}")
    }

    fun flash(msg: String, error: Boolean = false) = flashV.show(msg, error)

    private fun applyOrientation() {
        val want = if (Layout.of(this).tablet || prefs.rotate) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        if (requestedOrientation != want) requestedOrientation = want
    }

    private fun lightProfileIfNeeded() {
        if (prefs.perfChecked) return
        prefs.perfChecked = true
        val am = getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        if (am.isLowRamDevice || mi.totalMem < 3L * 1024 * 1024 * 1024) { prefs.eco = true; prefs.spin = false }
    }

    private fun boot() {
        val t = text("", 12f, T.p.primary, mono = true).apply {
            setBackgroundColor(T.p.bg); gravity = Gravity.CENTER; setLineSpacing(dp(6).toFloat(), 1f); isClickable = true
        }
        overlay.addView(t, flp())
        val lines = listOf("apex//shell · orbital v3", "", "[ ok ] verificando integridad", "[ ok ] montando /sys/apex", "[ ok ] escudo en línea · 防御",
            "[ ok ] cifrado aes-256 · keystore", "[ ok ] enlazando órbitas", "", "> acceso concedido")
        val sb = StringBuilder()
        lines.forEachIndexed { i, l -> MAIN.postDelayed({ sb.append(l).append('\n'); Glyphs.decrypt(t, sb.toString().trimEnd(), 160) }, 100L + i * 120) }
        val end = { if (t.parent != null) t.anim(300).alpha(0f).withEndAction { overlay.removeView(t) }.start(); home.intro() }
        t.setOnClickListener { end() }
        MAIN.postDelayed({ end() }, 100L + lines.size * 120 + 350)
    }

    private fun registerSystem(r: BroadcastReceiver, f: IntentFilter) {
        if (Ui.isTiramisu) registerReceiver(r, f, Context.RECEIVER_EXPORTED) else registerReceiver(r, f)
    }

    private fun safeUnregister(r: BroadcastReceiver) { try { unregisterReceiver(r) } catch (e: IllegalArgumentException) { } }

    companion object {
        private var booted = false
        const val REQ_CONTACTS = 7
        const val REQ_CAM = 8
        const val REQ_LOC = 9
        const val REQ_BT = 10
        const val REQ_FILE = 11
        const val REQ_PDF = 12
        const val REQ_APK = 13
        const val REQ_VPN = 14
        const val REQ_WIDGET_BIND = 15
        const val REQ_WIDGET_CONFIG = 16
        const val REQ_NOTIF = 17
    }
}

