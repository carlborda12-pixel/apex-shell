package com.apextech.shell

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// ============================================================================
// Base de los apartados
// ============================================================================
abstract class Page(val a: MainActivity) {
    abstract val root: View
    open fun onShow() {}
    open fun onHide() {}

    /** Encabezado tipo HUD: etiqueta + chip. */
    fun header(left: String, tag: String, filled: Boolean = true, color: Int = T.p.accent): LinearLayout {
        val h = a.hbox(Gravity.CENTER_VERTICAL)
        h.addView(a.label(left), lp(0, WRAP, 1f))
        h.addView(a.tag(tag, color, filled))
        return h
    }

    /** Página desplazable con espacio para la barra flotante. */
    fun scroll(content: LinearLayout): ScrollView = ScrollView(a).apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        isFillViewport = true
        clipToPadding = false
        content.setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(120))
        addView(content, FrameLayout.LayoutParams(if (a.spec.tablet) minOf(a.dp(640), a.resources.displayMetrics.widthPixels) else MATCH, WRAP, Gravity.CENTER_HORIZONTAL))
    }
}

// ============================================================================
// INICIO
// ============================================================================
class HomePage(a: MainActivity) : Page(a) {
    private val content = a.vbox(Gravity.CENTER_HORIZONTAL)
    override val root = scroll(content)
    val clock = OrbitalClock(a)
    val constellation = ConstellationView(a)
    val style: String = a.prefs.sp.run {
        // desde la 3.8 el inicio por defecto es el globo (una sola vez: después respeta lo que elijas)
        if (!getBoolean("home_globe_v1", false)) edit().putString("home_style", "globo").putBoolean("home_globe_v1", true).putBoolean("home_map_v1", true).apply()
        getString("home_style", "globo") ?: "globo"
    }
    val globeStyle = style == "globo"
    val globe = GlobeView(a)
    val starStyle = style == "constelacion"
    val mapStyle = style == "mapa"
    val map = HomeMapView(a)
    private val mapInfo = a.text("", 10.5f, T.p.muted, mono = true, center = true)
    private val mapChips = a.btnRow()
    private val mapTick = object : Runnable { override fun run() { updateMap(); if ((mapStyle || globeStyle) && root.isShown) MAIN.postDelayed(this, 4000) } }
    private val bigTime = HackText(a)
    private val bigDate = a.text("", 11f, T.p.muted, mono = true, center = true, spacing = 0.12f)
    private val legend = a.btnRow()
    private val sysTag = a.tag("SYS.OK", T.p.accent, filled = true)
    private val headLabel = a.label("アペックス // ${android.os.Build.MODEL.lowercase()}")
    private val wifiAlert = a.vbox().apply { visibility = View.GONE }
    private val weatherRow = a.hbox(Gravity.CENTER)
    private val feedCard = a.vbox()
    private val feedRows = a.vbox()
    private val feedTag = a.tag("0 NEW", T.p.secondary)
    private val mini = a.hbox(Gravity.CENTER_VERTICAL)
    private val miniTitle = a.text("", 13f, lines = 1)
    private val miniSub = a.text("", 10f, T.p.muted, mono = true, lines = 1)
    private val miniPlay = ImageView(a)
    val dock = a.hbox(Gravity.CENTER)
    val widgetBox = a.vbox(Gravity.CENTER_HORIZONTAL)
    val ticker = TickerView(a)
    val modeRow = a.hbox(Gravity.CENTER).apply { visibility = View.GONE }
    private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFmt = SimpleDateFormat("EEE dd · MMM · yyyy", Locale.getDefault())
    private var taps = 0
    private var lastTap = 0L
    private var lastMinute = ""

    init {
        content.addView(wifiAlert, lp().m(b = a.dp(8)))
        val head = a.hbox(Gravity.CENTER)
        head.addView(headLabel); head.addView(sysTag, lp(WRAP, WRAP).m(l = a.dp(8)))
        content.addView(head, lp(WRAP, WRAP))
        if (globeStyle) {
            bigTime.setTypeface(Fonts.monoBold(a)); bigTime.setTextSizePx(a.sp(if (a.spec.compact) 46f else 56f) * UiScale.f); bigTime.setColor(T.p.text)
            content.addView(bigTime, lp(WRAP, WRAP).m(t = a.dp(8)))
            content.addView(bigDate, lp(WRAP, WRAP).m(t = a.dp(2)))
            content.addView(globe, lp().m(t = a.dp(10)))
            content.addView(mapInfo, lp().m(t = a.dp(2)))
            globe.onTap = { code -> openMap(code) }
            globe.onLong = { a.fx.long(globe); onClockLong() }
            mapInfo.setOnClickListener { openMap(null) }
            bigTime.setOnClickListener { onClockTap() }
            bigTime.setOnLongClickListener { a.fx.long(it); onClockLong(); true }
        } else if (mapStyle) {
            bigTime.setTypeface(Fonts.monoBold(a)); bigTime.setTextSizePx(a.sp(if (a.spec.compact) 46f else 56f) * UiScale.f); bigTime.setColor(T.p.text)
            content.addView(bigTime, lp(WRAP, WRAP).m(t = a.dp(8)))
            content.addView(bigDate, lp(WRAP, WRAP).m(t = a.dp(2)))
            map.background = Bg.card(a, 22)
            content.addView(map, lp().m(t = a.dp(12)))
            content.addView(mapInfo, lp().m(t = a.dp(8)))
            content.addView(mapChips, lp().m(t = a.dp(6)))
            map.onTap = { code -> openMap(code) }
            map.onLong = { a.fx.long(map); onClockLong() }
            mapInfo.setOnClickListener { openMap(null) }
            bigTime.setOnClickListener { onClockTap() }
            bigTime.setOnLongClickListener { a.fx.long(it); onClockLong(); true }
        } else if (starStyle) {
            bigTime.setTypeface(Fonts.monoBold(a)); bigTime.setTextSizePx(a.sp(if (a.spec.compact) 46f else 56f) * UiScale.f); bigTime.setColor(T.p.text)
            content.addView(bigTime, lp(WRAP, WRAP).m(t = a.dp(8)))
            content.addView(bigDate, lp(WRAP, WRAP).m(t = a.dp(2)))
            val side = minOf(a.resources.displayMetrics.widthPixels - a.dp(24), a.dp(if (a.spec.tablet) 460 else 400))
            val h = if (a.spec.compact) (side * 0.82f).toInt() else (side * 0.92f).toInt()
            content.addView(constellation, lp(side, h).m(t = a.dp(4)))
            for ((c, l) in listOf(T.p.primary to "sistemas", T.p.secondary to "red", T.p.accent to "apps", T.p.danger to "amenazas"))
                legend.addView(a.text(spans("● " to c, l to T.p.muted), 9.5f, mono = true))
            content.addView(legend, lp().m(t = a.dp(2)))
            constellation.onTap = { n -> onStar(n) }
            constellation.onLong = { a.fx.long(constellation); onClockLong() }
            bigTime.setOnClickListener { onClockTap() }
            bigTime.setOnLongClickListener { a.fx.long(it); onClockLong(); true }
        } else {
            content.addView(clock, lp(a.dp(a.spec.clockDp), a.dp(a.spec.clockDp)).m(t = a.dp(6)))
            clock.setSizeDp(a.spec.clockDp)
        }
        content.addView(weatherRow, lp(MATCH, WRAP).m(t = a.dp(6)))
        content.addView(modeRow, lp(MATCH, WRAP).m(t = a.dp(8)))

        // registro
        feedCard.background = Bg.card(a)
        feedCard.setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(10))
        val fh = a.hbox(Gravity.CENTER_VERTICAL)
        fh.addView(a.label("registro // 記録"), lp(0, WRAP, 1f)); fh.addView(feedTag)
        feedCard.addView(fh, lp().m(b = a.dp(4)))
        feedCard.addView(feedRows, lp())
        feedCard.setOnClickListener { a.go("notis") }
        content.addView(feedCard, lp().m(t = a.dp(14)))

        // reproductor
        mini.background = Bg.card(a, 30)
        mini.setPadding(a.dp(14), a.dp(10), a.dp(10), a.dp(10))
        val disc = View(a).apply { background = Bg.circle(a, T.p.secondary) }
        disc.background = android.graphics.drawable.GradientDrawable().apply {
            gradientType = android.graphics.drawable.GradientDrawable.SWEEP_GRADIENT
            shape = android.graphics.drawable.GradientDrawable.OVAL
            colors = intArrayOf(T.p.secondary, T.p.primary, T.p.accent, T.p.secondary)
        }
        mini.addView(disc, lp(a.dp(36), a.dp(36)).m(r = a.dp(12)))
        val tcol = a.vbox(); tcol.addView(miniTitle); tcol.addView(miniSub, lp(WRAP, WRAP).m(t = a.dp(2)))
        mini.addView(tcol, lp(0, WRAP, 1f))
        mini.addView(btn(R.drawable.ic_prev, false) { MediaCtl.prev() })
        miniPlay.setImageResource(R.drawable.ic_pause)
        mini.addView(btn(R.drawable.ic_pause, true) { MediaCtl.toggle() }.also { (it as FrameLayout).getChildAt(0).let { iv -> miniPlay.tag = iv } })
        mini.addView(btn(R.drawable.ic_next, false) { MediaCtl.next() })
        mini.visibility = View.GONE
        content.addView(mini, lp().m(t = a.dp(12)))

        if (a.prefs.sp.getBoolean("ticker", true)) content.addView(ticker, lp().m(t = a.dp(12)))
        ticker.setOnClickListener { a.go("escudo") }
        content.addView(widgetBox, lp().m(t = a.dp(14)))
        content.addView(dock, lp().m(t = a.dp(4)))

        clock.setOnClickListener { onClockTap() }
        clock.setOnLongClickListener { a.fx.long(it); onClockLong(); true }
        // en el globo, las notificaciones van justo debajo
        if (globeStyle) { content.removeView(feedCard); content.addView(feedCard, content.indexOfChild(mapInfo) + 1, lp().m(t = a.dp(12))) }
    }

    private fun btn(icon: Int, main: Boolean, onClick: () -> Unit): View {
        val f = FrameLayout(a)
        val iv = a.icon(icon, if (main) T.p.primary else T.p.muted, if (main) 16 else 14)
        f.addView(iv, flp(a.dp(if (main) 16 else 14), a.dp(if (main) 16 else 14), Gravity.CENTER))
        if (main) f.background = Bg.circle(a, withAlpha(T.p.primary, 0x14), T.p.primary)
        f.setOnClickListener { a.fx.tap(it); onClick() }
        f.layoutParams = lp(a.dp(if (main) 40 else 34), a.dp(if (main) 40 else 34)).m(l = a.dp(4))
        return f
    }

    private fun onClockTap() {
        val now = System.currentTimeMillis()
        taps = if (now - lastTap < 450) taps + 1 else 1
        lastTap = now
        if (taps >= 3) { taps = 0; if (!a.prefs.panic) a.enterPanic(); return }
        MAIN.postDelayed({ if (taps == 1 && System.currentTimeMillis() - lastTap >= 440) { taps = 0; a.open(Intent(AlarmClock.ACTION_SHOW_ALARMS)) } }, 460)
    }

    /** Tocar una estrella te lleva a lo que representa. */
    private fun onStar(n: ConstellationView.Node?) {
        if (n == null) { a.go("escudo"); return }
        when (n.kind) {
            "sys" -> { a.go("escudo"); a.shield.show("monitor") }
            "net", "dev" -> { a.go("escudo"); a.shield.show("net") }
            "fwapp", "threat" -> { a.go("escudo"); a.shield.show("fw") }
            "watch" -> { a.go("escudo"); a.shield.show("watch") }
            "app" -> a.apps.firstOrNull { "pkg:" + it.pkg == n.key }?.let { a.launch(it, null) }
            else -> a.go("escudo")
        }
    }

    /** Recalcula las estrellas (al mostrar el inicio, cada minuto y con avisos nuevos). */
    fun updateTicker() {
        if (a.prefs.panic || a.prefs.guest) { ticker.visibility = View.GONE; return }
        ticker.visibility = View.VISIBLE
        TickerFeed.build(a) { ticker.set(it) }
    }

    private val NAMES = mapOf("globo" to "globo", "mapa" to "mapa", "constelacion" to "constelación", "orbital" to "orbital")
    private val NEXT = mapOf("globo" to "mapa", "mapa" to "constelacion", "constelacion" to "orbital", "orbital" to "globo")

    /** Abre el mapa completo del escudo (con el país marcado si tocaste uno). */
    private fun openMap(code: String?) {
        a.go("escudo")
        if (FwStore.running) { a.shield.guard.mapSel = code; a.shield.show("map") } else a.shield.show("fw")
    }

    fun updateMap() {
        if (!mapStyle && !globeStyle) return
        map.fwOn = FwStore.running; globe.fwOn = FwStore.running
        if (a.prefs.panic || a.prefs.guest || !FwStore.running) {
            map.dests = emptyList(); map.status = if (FwStore.running) "" else "sin datos"
            if (globe.dests.isNotEmpty()) globe.dests = emptyList(); globe.status = ""
            mapChips.removeAllViews()
            mapInfo.text = if (a.prefs.panic || a.prefs.guest) "" else "prendé el firewall del escudo para ver a dónde se conectan tus apps →"
            mapInfo.setTextColor(T.p.accent); return
        }
        val stats = FwStore.countries.values.map { cs -> synchronized(cs) { HomeMapView.Dest(cs.code, cs.hits, cs.trackers) } }.filter { it.hits > 0 }.sortedByDescending { it.hits }
        val total = stats.sumOf { it.hits }; val tr = stats.sumOf { it.trackers }
        if (globeStyle) {
            val g = stats.map { GlobeView.Dest(it.code, it.hits, it.trackers) }
            if (g.map { it.code } != globe.dests.map { it.code }) globe.dests = g
            globe.status = "${stats.size} países · $tr rastreadores"
        } else { map.dests = stats; map.status = "${stats.size} países · $tr rastreadores" }
        mapInfo.setTextColor(T.p.muted)
        mapInfo.text = if (total == 0) "firewall activo · esperando conexiones" else "$total conexiones · ${stats.count { it.code != "AR" }} países fuera de argentina"
        mapChips.removeAllViews()
        if (globeStyle) return
        for (d in stats.take(5)) mapChips.addView(a.chip("${WorldData.flag(d.code)} ${d.code} ${d.hits}", false, if (d.trackers * 2 > d.hits) T.p.danger else T.p.secondary) { openMap(d.code) })
    }

    fun updateConstellation() {
        updateTicker(); updateMap()
        if (!starStyle) return
        if (a.prefs.panic || a.prefs.guest) { constellation.setNodes(emptyList()); return }
        constellation.setNodes(ConstellationData.build(a))
    }

    private fun onClockLong() {
        if (a.prefs.panic) { a.exitPanic(); return }
        a.sheet.menu("apex//shell", listOf(
            Sheet.Row((if (a.prefs.sp.getBoolean("ticker", true)) "[x]" else "[ ]") + " ticker de novedades", 0, R.drawable.ic_list) {
                a.prefs.sp.edit().putBoolean("ticker", !a.prefs.sp.getBoolean("ticker", true)).apply(); a.rebuildUi()
            },
            Sheet.Row("estilo de inicio: ${NAMES[style] ?: style} → ${NAMES[NEXT[style] ?: "globo"]}", T.p.secondary, R.drawable.ic_refresh) {
                a.prefs.sp.edit().putString("home_style", NEXT[style] ?: "globo").apply(); a.rebuildUi()
            },
            Sheet.Row("concurso SIDE · estudiar para el examen", T.p.accent, R.drawable.ic_book) { AcademyActivity.concurso(a) },
            Sheet.Row("ajustes", T.p.primary, R.drawable.ic_gear) { a.openSettings() },
            Sheet.Row("cambiar tema · ${T.p.next().label}", 0, R.drawable.ic_refresh) { a.changePalette(T.p.next()) },
            Sheet.Row(if (LockScreen.enabled(a)) "pantalla de bloqueo apex: activada → apagar" else "activar la pantalla de bloqueo apex", T.p.primary, R.drawable.ic_lock) {
                if (LockScreen.enabled(a)) { LockScreen.disable(a); a.flash("pantalla de bloqueo apex apagada") }
                else if (LockScreen.enable(a)) a.flash("listo: apagá la pantalla y prendela para verla")
                else a.flash("activá \"mostrar sobre otras apps\" para Apex y volvé a tocar acá")
            },
            Sheet.Row(if (LockScreen.withFingerprint(a)) "huella en la pantalla apex: activa ✓" else "activar la huella en la pantalla apex", T.p.accent, R.drawable.ic_fp) {
                if (LockScreen.withFingerprint(a)) a.flash("ya está: apoyá el dedo con la pantalla apex visible")
                else { a.flash("accesibilidad › apex · bloqueo y panel → activar"); LockScreen.openAccess(a) }
            },
            Sheet.Row("poner / actualizar el globo de bloqueo", T.p.secondary, R.drawable.ic_lock) { a.applyWallpaper() },
            Sheet.Row("guardar el globo en la galería", 0, R.drawable.ic_plus) {
                BG.execute { val b = LockGlobe.render(a); val ok = LockGlobe.saveToGallery(a, b); b.recycle(); MAIN.post { a.flash(if (ok) "> guardado en Imágenes › Apex (apex-globo.png)" else "no se pudo guardar", !ok) } }
            },
            *(if (LockGlobe.enabled(a)) arrayOf(Sheet.Row("quitar el globo de bloqueo…", 0, R.drawable.ic_x) {
                a.sheet.menu("¿quitar el globo de la pantalla de bloqueo?", listOf(
                    Sheet.Row("sí, volver al fondo del sistema", T.p.danger, R.drawable.ic_x) { LockGlobe.disable(a); a.flash("listo: la pantalla de bloqueo usa el fondo del sistema") },
                    Sheet.Row("no, dejarlo", T.p.primary, R.drawable.ic_lock) { }))
            }) else emptyArray()),
            Sheet.Row("modo foco", T.p.accent, R.drawable.ic_moon) { a.launcher.focusMenu() },
            Sheet.Row("perfil: ${Profiles.current(a.prefs)}", 0, R.drawable.ic_user) { a.launcher.profileMenu() },
            Sheet.Row("agregar widget", 0, R.drawable.ic_plus) { a.launcher.addWidget() },
            Sheet.Row("quitar widget", 0, R.drawable.ic_x) { a.launcher.removeWidgetMenu() },
            Sheet.Row("modo pánico", T.p.danger, R.drawable.ic_ghost) { a.enterPanic() },
            Sheet.Row("elegir launcher predeterminado", 0, R.drawable.ic_home) { a.open(Intent(Settings.ACTION_HOME_SETTINGS)) }
        ))
    }

    fun updateTime(glitchOnChange: Boolean) {
        val tz = TimeZone.getDefault(); timeFmt.timeZone = tz; dateFmt.timeZone = tz
        val now = Date()
        val t = timeFmt.format(now)
        clock.time.setText(t)
        clock.date.text = dateFmt.format(now).lowercase().replace(".", "")
        if (starStyle || mapStyle || globeStyle) {
            bigTime.setText(t); bigDate.text = clock.date.text
            if (glitchOnChange && lastMinute.isNotEmpty() && t != lastMinute && a.prefs.glitch && !a.eco()) bigTime.glitch()
        }
        if (glitchOnChange && lastMinute.isNotEmpty() && t != lastMinute && a.prefs.glitch && !a.eco()) clock.time.glitch()
        lastMinute = t
    }

    fun updateStats() {
        val ram = SysStats.ram(a); val rom = SysStats.rom(); val bat = SysStats.bat(a)
        clock.setData(ram[2].toFloat(), bat.level / 100f, rom[2].toFloat())
        constellation.battery = bat.level / 100f; constellation.charging = bat.charging
        constellation.centerLabel = "${bat.level}%"; constellation.invalidate()
        sysTag.text = when { a.prefs.panic -> "SYS.OK"; a.eco() -> "ECO"; bat.charging -> "⚡ ${bat.level}%"; else -> "SYS.OK" }
    }

    fun updateWeather(w: Weather.W?) {
        weatherRow.removeAllViews()
        if (!a.prefs.weather) return
        if (w == null) { weatherRow.addView(a.label("clima: sin conexión")); return }
        val pill = a.hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.pill(a, 0, T.p.line); setPadding(a.dp(12), a.dp(5), a.dp(12), a.dp(5)) }
        pill.addView(a.icon(Weather.icon(w.code), T.p.accent, 16), lp(a.dp(16), a.dp(16)).m(r = a.dp(6)))
        pill.addView(a.text(Weather.CITY, 12f))
        pill.addView(a.text(" ${w.temp.toInt()}°", 12f, T.p.primary, bold = true))
        weatherRow.addView(pill)
        weatherRow.addView(a.text(spans(
            " st " to T.p.muted, "${w.feels.toInt()}°" to T.p.text, " · lluvia " to T.p.muted, "${w.rain}%" to T.p.secondary,
            " · hum ${w.hum}% · " to T.p.muted, "↑${w.max.toInt()} ↓${w.min.toInt()}" to T.p.accent
        ), 10f, mono = true), lp(WRAP, WRAP).m(l = a.dp(8)))
    }

    fun updateFeed() {
        feedRows.removeAllViews()
        feedCard.visibility = if (a.prefs.panic) View.GONE else View.VISIBLE
        if (!NotifStore.granted(a)) {
            feedTag.text = "OFF"
            val r = a.text("activá el acceso a notificaciones →", 12f, T.p.accent, mono = true)
            r.setPadding(0, a.dp(8), 0, a.dp(6))
            r.setOnClickListener { a.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            feedRows.addView(r); return
        }
        val list = NotifStore.list()
        feedTag.text = "${list.size} NEW"
        if (list.isEmpty()) { feedRows.addView(a.text("sin actividad", 12f, T.p.muted, mono = true).apply { setPadding(0, a.dp(8), 0, a.dp(6)) }); return }
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val shown = if (globeStyle) 4 else 3
        list.take(shown).forEachIndexed { i, n ->
            val row = a.hbox(Gravity.TOP)
            val rail = a.vbox(Gravity.CENTER_HORIZONTAL)
            val danger = (n.phish?.level ?: 0) >= 1
            val dotC = if (danger) T.p.danger else if (i == 0) T.p.secondary else T.p.lineStrong
            rail.addView(View(a).apply { background = Bg.circle(a, if (i == 0 || danger) dotC else 0, dotC, 2f) }, lp(a.dp(10), a.dp(10)).m(t = a.dp(4)))
            if (i < minOf(shown - 1, list.size - 1)) rail.addView(View(a).apply { setBackgroundColor(T.p.line) }, lp(a.dp(1), 0, 1f).m(t = a.dp(4)))
            row.addView(rail, lp(a.dp(14), MATCH).m(r = a.dp(12)))
            val col = a.vbox()
            val top = a.hbox(Gravity.CENTER_VERTICAL)
            top.addView(a.text(n.title.ifEmpty { n.app }, 14f, lines = 1), lp(0, WRAP, 1f))
            top.addView(a.text(fmt.format(Date(n.time)), 10f, T.p.muted, mono = true))
            col.addView(top)
            col.addView(a.text((if (danger) "⚠ " else "") + "${n.app} › ${n.text}", 11f, if (danger) T.p.danger else T.p.muted, mono = true, lines = 1), lp().m(t = a.dp(2)))
            row.addView(col, lp(0, WRAP, 1f))
            row.setPadding(0, a.dp(7), 0, a.dp(7))
            row.setOnClickListener { a.fx.tap(it); if (!NotifStore.open(a, n)) a.go("notis") }
            feedRows.addView(row, lp())
        }
    }

    fun updateMedia() {
        if (!MediaCtl.active) { mini.visibility = View.GONE; return }
        mini.visibility = View.VISIBLE
        miniTitle.text = MediaCtl.title
        miniSub.text = MediaCtl.artist.ifEmpty { "reproduciendo" } + " · ネオン"
        ((miniPlay.tag as? ImageView))?.setImageResource(if (MediaCtl.playing) R.drawable.ic_pause else R.drawable.ic_play)
    }

    fun showWifiAlert(info: NetScan.Info?) {
        wifiAlert.removeAllViews()
        if (info == null || !info.insecure) { wifiAlert.visibility = View.GONE; return }
        val card = a.hbox(Gravity.CENTER_VERTICAL)
        card.background = Bg.card(a, 22, withAlpha(T.p.accent, 0x99), T.p.accent, 0x22)
        card.setPadding(a.dp(14), a.dp(10), a.dp(10), a.dp(10))
        card.addView(a.icon(R.drawable.ic_warn, T.p.accent, 22), lp(a.dp(22), a.dp(22)).m(r = a.dp(12)))
        val col = a.vbox()
        col.addView(a.text(spans("red ${info.security ?: "abierta"}" to T.p.accent, " · ${info.ssid ?: "wifi"}" to T.p.text), 13f, lines = 1))
        col.addView(a.text("sin cifrado · cualquiera puede ver tu tráfico", 10f, T.p.muted, mono = true, lines = 1))
        card.addView(col, lp(0, WRAP, 1f))
        card.addView(a.act("vpn", 1, T.p.accent) { a.open(Intent(Settings.ACTION_VPN_SETTINGS)) }, lp(WRAP, WRAP).m(l = a.dp(6)))
        card.addView(a.act("✕") { wifiAlert.visibility = View.GONE; a.wifiDismissed = info.ssid ?: "?" }, lp(WRAP, WRAP).m(l = a.dp(6)))
        wifiAlert.addView(card, lp())
        wifiAlert.visibility = View.VISIBLE
        card.translationY = -a.dp(30).toFloat(); card.alpha = 0f
        card.anim(450, Interp.over).translationY(0f).alpha(1f).start()
        a.fx.deny(card)
    }

    fun buildDock(tiles: List<AppTile>) {
        dock.removeAllViews()
        val avail = (a.resources.displayMetrics.widthPixels) - a.dp(32)
        val cell = minOf(a.dp(86), avail / maxOf(1, a.spec.dockSlots))
        for (t in tiles) dock.addView(t, lp(cell, WRAP))
    }

    fun intro() {
        if (globeStyle) { bigTime.scramble(600, 80); globe.alpha = 0f; globe.scaleX = 0.9f; globe.scaleY = 0.9f; globe.anim(700).alpha(1f).scaleX(1f).scaleY(1f).start() }
        else if (mapStyle) { bigTime.scramble(600, 80); map.alpha = 0f; map.translationY = a.dp(12).toFloat(); map.anim(600).alpha(1f).translationY(0f).start() }
        else if (starStyle) { bigTime.scramble(600, 80); constellation.alpha = 0f; constellation.scaleX = 0.85f; constellation.scaleY = 0.85f; constellation.anim(600).alpha(1f).scaleX(1f).scaleY(1f).start() }
        else { clock.time.scramble(600, 80); clock.arcs.reveal() }
        var k = 0
        for (v in listOf(weatherRow, feedCard, mini)) if (v.visibility == View.VISIBLE) v.popIn(k++, 70)
        for (i in 0 until dock.childCount) dock.getChildAt(i).popIn(k++, 60)
    }

    override fun onShow() {
        if (a.prefs.spin && !a.eco()) clock.ticks.startSpin()
        constellation.animate = a.prefs.spin && !a.eco()
        map.animate = a.prefs.spin && !a.eco(); globe.animate = a.prefs.spin && !a.eco()
        ticker.animate = !a.eco()
        updateConstellation(); intro()
        if (mapStyle || globeStyle) { MAIN.removeCallbacks(mapTick); MAIN.postDelayed(mapTick, 4000) }
    }
    override fun onHide() { clock.ticks.stopSpin(); constellation.animate = false; map.animate = false; globe.animate = false; ticker.animate = false; MAIN.removeCallbacks(mapTick) }
}

// ============================================================================
// APPS (grilla + buscador con comandos)
// ============================================================================
class AppsPage(a: MainActivity) : Page(a) {
    override val root = a.vbox()
    private val chips = a.hbox(Gravity.CENTER)
    private val pkgTag = a.tag("000 PKG", T.p.primary)
    val extras = a.vbox(Gravity.CENTER_HORIZONTAL)
    val grid = TileGrid(a)
    private val gridScroll = ScrollView(a)
    private val empty = a.text("", 12f, T.p.text, mono = true, center = true).apply { visibility = View.GONE; setLineSpacing(a.dp(4).toFloat(), 1f) }
    val input = EditText(a)
    private val bar = a.hbox(Gravity.CENTER_VERTICAL)
    var category = Cat.ALL
    var results: List<AppEntry> = emptyList()
    private var contactGen = 0

    init {
        root.setPadding(a.dp(16), a.dp(10), a.dp(16), 0)
        val head = header("apex // apps · アプリ", "", false, T.p.primary)
        head.removeViewAt(1); head.addView(pkgTag)
        root.addView(head, lp())
        val hs = HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; isFillViewport = true; addView(chips, FrameLayout.LayoutParams(MATCH, WRAP)) }
        root.addView(hs, lp().m(t = a.dp(10)))
        root.addView(extras, lp())
        val f = FrameLayout(a)
        gridScroll.isVerticalScrollBarEnabled = false; gridScroll.overScrollMode = View.OVER_SCROLL_NEVER; gridScroll.clipToPadding = false
        grid.setPadding(0, a.dp(6), 0, a.dp(12))
        gridScroll.addView(grid, FrameLayout.LayoutParams(MATCH, WRAP))
        f.addView(gridScroll, flp())
        f.addView(empty, flp(MATCH, WRAP, Gravity.CENTER))
        root.addView(f, lp(MATCH, 0, 1f))

        // buscador
        bar.background = Bg.card(a, 26)
        bar.setPadding(a.dp(18), a.dp(4), a.dp(14), a.dp(4))
        bar.addView(a.text(">", 15f, T.p.accent, mono = true), lp(WRAP, WRAP).m(r = a.dp(10)))
        input.apply {
            background = null; typeface = Fonts.mono(a); textSize = 14f
            setTextColor(T.p.text); setHintTextColor(T.p.muted); hint = "buscar o comando_"
            isSingleLine = true; imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            textCursorDrawable = android.graphics.drawable.GradientDrawable().apply { setColor(T.p.primary); setSize(a.dp(2), a.dp(18)) }
            setPadding(0, a.dp(10), 0, a.dp(10))
        }
        bar.addView(input, lp(0, WRAP, 1f))
        bar.addView(a.text("検索", 10f, T.p.muted, mono = true))
        root.addView(bar, lp().m(t = a.dp(8), b = a.dp(104)))

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { refresh(true) }
        })
        input.setOnEditorActionListener { _, id, ev ->
            if (id == EditorInfo.IME_ACTION_GO || (ev != null && ev.keyCode == KeyEvent.KEYCODE_ENTER && ev.action == KeyEvent.ACTION_DOWN)) { submit(); true } else false
        }
    }

    /** Espacio inferior: con teclado abierto el buscador sube; sin teclado deja lugar a la barra. */
    fun setKeyboard(open: Boolean) {
        (bar.layoutParams as LinearLayout.LayoutParams).bottomMargin = if (open) a.dp(10) else a.dp(104)
        bar.requestLayout()
    }

    fun setCount(n: Int) { pkgTag.text = "${n.toString().padStart(3, '0')} PKG" }

    fun buildChips() {
        chips.removeAllViews()
        val visible = a.visibleApps()
        val used = visible.map { it.cat }.toSet()
        for (c in Cat.entries) {
            if (c != Cat.ALL && c !in used) continue
            chips.addView(a.chip(c.dir, c == category) { v ->
                if (category != c) { a.fx.tap(v); category = c; buildChips(); refresh(true) }
            }, lp(WRAP, WRAP).m(l = a.dp(3), r = a.dp(3)))
        }
    }

    fun refresh(animate: Boolean) {
        val raw = input.text.toString().trim()
        val q = Search.normalize(raw)
        val base = a.visibleApps()
        val list: List<AppEntry> = when {
            q.startsWith("/") || raw.startsWith("?") -> emptyList()
            q.isEmpty() -> base.filter { category == Cat.ALL || it.cat == category }
            else -> base.asSequence().map { it to Search.score(it.norm, q) }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }.toList()
        }
        results = list
        val views = list.mapNotNull { a.tiles[it.key] }
        val vis = views.toHashSet()
        list.forEachIndexed { i, ap ->
            val t = a.tiles[ap.key] ?: return@forEachIndexed
            val r = Search.range(ap.norm, q)
            t.setHighlight(r?.first ?: -1, if (r != null) r.last + 1 else -1)
            t.hot = q.isNotEmpty() && i == 0
        }
        for (t in a.tiles.values) if (t !in vis) { t.hot = false; t.setHighlight(-1, -1) }
        grid.show(views, animate && a.current == "apps")
        buildExtras(raw, q, list.isEmpty())
    }

    private fun buildExtras(raw: String, q: String, noApps: Boolean) {
        extras.removeAllViews()
        contactGen++
        when {
            q.startsWith("/") -> {
                val c = q.removePrefix("/").substringBefore(' ')
                Commands.list.filter { it.name.startsWith(c) }.take(6).forEach { cmd ->
                    extras.addView(row("/${cmd.name} · ${cmd.desc}") { input.setText(""); a.runCommand(cmd.name, "") })
                }
            }
            raw.startsWith("?") -> raw.removePrefix("?").trim().takeIf { it.isNotEmpty() }?.let { w -> extras.addView(row("~ buscar en la web: $w", true) { a.webSearch(w) }) }
            q.isNotEmpty() -> {
                Calc.eval(raw)?.let { r -> extras.addView(row("= $r   (tocá para copiar)", true) { a.copy(r) }) }
                if (LinkCheck.extract(raw).isNotEmpty()) extras.addView(row("⚠ analizar este link en el escudo", true) { a.shield.openLink(raw) })
                if (q.length >= 2 && a.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) contacts(raw, contactGen)
            }
        }
        if (noApps && extras.childCount == 0 && q.isNotEmpty() && !q.startsWith("/")) {
            empty.text = "bash: $raw: no encontrado\n\n?texto busca en la web · /ayuda"
            empty.visibility = View.VISIBLE
        } else empty.visibility = View.GONE
    }

    fun showHelp() {
        hideKeyboard()
        grid.show(emptyList(), true)
        extras.removeAllViews()
        val lines = ArrayList<String>()
        lines += "comandos"; lines += ""
        Commands.list.forEach { lines += "/" + it.name.padEnd(10) + it.desc }
        lines += ""; lines += "2*3+1     calculadora"; lines += "?texto    buscar en la web"
        val w = lines.maxOf { it.length }
        empty.text = lines.joinToString("\n") { it.padEnd(w) }
        empty.visibility = View.VISIBLE
    }

    private fun row(t: String, bright: Boolean = false, onClick: () -> Unit) = a.text(t, 13f, if (bright) T.p.primary else T.p.text, mono = true, center = true).apply {
        background = Bg.press(a, null, 14)
        setPadding(a.dp(12), a.dp(9), a.dp(12), a.dp(9))
        setOnClickListener { a.fx.tap(it); onClick() }
        layoutParams = lp()
    }

    private fun contacts(q: String, gen: Int) {
        BG.execute {
            val found = ArrayList<Triple<Long, String, String>>()
            try {
                val uri = ContactsContract.Contacts.CONTENT_FILTER_URI.buildUpon().appendPath(q).build()
                a.contentResolver.query(uri, arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY), null, null, null)?.use { c ->
                    while (c.moveToNext() && found.size < 3) found += Triple(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "")
                }
            } catch (e: Exception) { }
            MAIN.post {
                if (gen != contactGen || found.isEmpty()) return@post
                empty.visibility = View.GONE
                for ((id, lk, name) in found) extras.addView(row("@ ${name.lowercase()}") { a.open(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.getLookupUri(id, lk))) })
            }
        }
    }

    private fun submit() {
        val raw = input.text.toString().trim()
        val q = Search.normalize(raw)
        when {
            raw.isEmpty() -> hideKeyboard()
            q.startsWith("/") -> {
                val parts = raw.removePrefix("/").trim().split(Regex("\\s+"), 2)
                input.setText("")
                a.runCommand(Search.normalize(parts[0]), parts.getOrElse(1) { "" })
            }
            raw.startsWith("?") -> a.webSearch(raw.removePrefix("?").trim())
            results.isNotEmpty() -> a.launch(results[0], a.tiles[results[0].key])
            else -> Calc.eval(raw)?.let { a.copy(it) }
        }
    }

    fun hideKeyboard() {
        a.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(input.windowToken, 0)
        input.clearFocus()
    }

    fun clear() { if (input.text.isNotEmpty()) input.setText(""); hideKeyboard() }

    override fun onShow() { gridScroll.scrollTo(0, 0); grid.intro() }
    override fun onHide() { clear() }
}

object Commands {
    class Cmd(val name: String, val desc: String)
    val list = listOf(
        Cmd("escudo", "panel de seguridad"), Cmd("concurso", "estudiar para el examen de la SIDE · simulacro y repaso"), Cmd("academia", "aprender ciberseguridad · lecciones, quiz y labs"), Cmd("protector", "protector de pantalla con el globo"), Cmd("bloqueo", "poner / actualizar el globo de bloqueo"), Cmd("lock", "pantalla de bloqueo apex (globo + terminal)"), Cmd("panel", "panel rápido: accesos y notificaciones"), Cmd("auditar", "escanear qr de un sistema"), Cmd("lab", "laboratorio de seguridad"), Cmd("tls", "revisar certificado"), Cmd("dns", "dns y mail"),
        Cmd("cve", "vulnerabilidades explotadas"), Cmd("qr", "qr seguro"), Cmd("2fa", "autenticador"), Cmd("firewall", "conexiones y bloqueos"),
        Cmd("alarma", "alarma antirrobo"), Cmd("monitor", "estado de mis sistemas"), Cmd("vigilante", "cambios sospechosos"), Cmd("foco", "modo foco"),
        Cmd("perfil", "trabajo / personal"), Cmd("mapa", "mapa de conexiones"), Cmd("widget", "agregar widget"), Cmd("ping", "ping"), Cmd("whois", "whois"), Cmd("speed", "velocidad"), Cmd("red", "escáner de red"), Cmd("boveda", "bóveda cifrada"),
        Cmd("pass", "generar clave · /pass 20"), Cmd("link", "verificar un link"), Cmd("panico", "modo pánico"),
        Cmd("invitado", "modo invitado"), Cmd("tema", "cambia el color"), Cmd("fondo", "globo en la pantalla de bloqueo"),
        Cmd("eco", "modo eco on/off"), Cmd("ajustes", "ajustes de apex"), Cmd("wifi", "panel de internet"),
        Cmd("bt", "bluetooth"), Cmd("sistema", "ajustes de android"), Cmd("avisos", "permiso de notificaciones"),
        Cmd("contactos", "buscar contactos"), Cmd("ocultas", "apps ocultas"), Cmd("home", "elegir launcher"), Cmd("ayuda", "esta ayuda")
    )
}

@Suppress("unused")
private fun unusedUri() = Uri.EMPTY
@Suppress("unused")
private fun unusedTv(t: TextView) = t
