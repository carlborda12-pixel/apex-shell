package com.apextech.shell

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ============================================================================
// NOTIS: centro de notificaciones propio
// ============================================================================
class NotisPage(a: MainActivity) : Page(a) {
    private val content = a.vbox()
    override val root = scroll(content)
    private val title = HackText(a)
    private val media = a.hbox(Gravity.CENTER_VERTICAL)
    private val mediaRing = RingView(a).apply { strokeDp = 4f; color2 = T.p.secondary }
    private val disc = View(a)
    private val mTitle = a.text("", 16f, lines = 1)
    private val mSub = a.text("", 11f, T.p.muted, mono = true)
    private val mPlay = ImageView(a)
    private val chips = a.hbox(Gravity.CENTER)
    private val list = a.vbox()
    private var filter = ""
    private var discSpin: ObjectAnimator? = null
    private val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    private var visible = false
    private val ticker = object : Runnable {
        override fun run() {
            if (!visible) return
            val d = MediaCtl.duration
            if (d > 0) { mediaRing.progress = MediaCtl.position.toFloat() / d; mSub.text = "${MediaCtl.artist.ifEmpty { "reproduciendo" }} · ${MediaCtl.fmt(MediaCtl.position)} / ${MediaCtl.fmt(d)}" }
            MAIN.postDelayed(this, 1000)
        }
    }

    init {
        content.addView(header("apex // notis · 通知", "LIVE"), lp())
        val tr = a.hbox(Gravity.CENTER_VERTICAL)
        title.setTypeface(Fonts.sansBold(a)); title.setTextSizePx(a.sp(25f)); title.setColor(T.p.text)
        tr.addView(title, lp(WRAP, WRAP))
        tr.addView(View(a), lp(0, 1, 1f))
        tr.addView(a.act("limpiar ×", 2) { clearAll() })
        content.addView(tr, lp().m(t = a.dp(6)))

        media.background = Bg.card(a)
        media.setPadding(a.dp(14), a.dp(14), a.dp(16), a.dp(14))
        val f = FrameLayout(a)
        f.addView(mediaRing, flp(a.dp(84), a.dp(84)))
        disc.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            gradientType = android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT
            gradientRadius = a.dp(30).toFloat()
            colors = intArrayOf(T.p.accent, T.p.surface, withAlpha(T.p.primary, 0x30), T.p.surface)
        }
        f.addView(disc, flp(a.dp(56), a.dp(56), Gravity.CENTER))
        media.addView(f, lp(a.dp(84), a.dp(84)).m(r = a.dp(16)))
        val col = a.vbox()
        col.addView(a.text("en reproducción", 10f, T.p.secondary, mono = true, spacing = 0.2f))
        col.addView(mTitle, lp().m(t = a.dp(4)))
        col.addView(mSub, lp().m(t = a.dp(2)))
        val ctr = a.hbox(Gravity.CENTER_VERTICAL)
        ctr.addView(ctl(R.drawable.ic_prev, T.p.muted) { MediaCtl.prev() })
        mPlay.setImageResource(R.drawable.ic_pause); mPlay.setColorFilter(T.p.primary)
        ctr.addView(FrameLayout(a).apply { addView(mPlay, flp(a.dp(18), a.dp(18), Gravity.CENTER)); setOnClickListener { a.fx.tap(it); MediaCtl.toggle() } }, lp(a.dp(44), a.dp(36)))
        ctr.addView(ctl(R.drawable.ic_next, T.p.muted) { MediaCtl.next() })
        col.addView(ctr, lp().m(t = a.dp(8)))
        media.addView(col, lp(0, WRAP, 1f))
        content.addView(media, lp().m(t = a.dp(12)))

        val hs = HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; isFillViewport = true; addView(chips, FrameLayout.LayoutParams(MATCH, WRAP)) }
        content.addView(hs, lp().m(t = a.dp(12)))
        content.addView(list, lp().m(t = a.dp(4)))
    }

    private fun ctl(icon: Int, color: Int, onClick: () -> Unit) = FrameLayout(a).apply {
        addView(a.icon(icon, color, 15), flp(a.dp(15), a.dp(15), Gravity.CENTER))
        setOnClickListener { a.fx.tap(it); onClick() }
        layoutParams = lp(a.dp(40), a.dp(36))
    }

    fun refresh() {
        val all = NotifStore.list()
        title.setText("${all.size} entrantes")
        updateMedia()
        // filtros por app
        chips.removeAllViews()
        val apps = all.groupBy { it.app }.entries.sortedByDescending { it.value.size }.take(4)
        if (filter.isNotEmpty() && apps.none { it.key == filter }) filter = ""
        chips.addView(a.chip("todas (${all.size})", filter.isEmpty()) { filter = ""; refresh() }, lp(WRAP, WRAP).m(l = a.dp(3), r = a.dp(3)))
        for ((app, items) in apps) chips.addView(a.chip("$app ${items.size}", filter == app) { filter = app; refresh() }, lp(WRAP, WRAP).m(l = a.dp(3), r = a.dp(3)))

        list.removeAllViews()
        if (!NotifStore.granted(a)) {
            val c = a.vbox(Gravity.CENTER_HORIZONTAL).apply { background = Bg.card(a, 22, withAlpha(T.p.accent, 0x88), T.p.accent, 0x14); setPadding(a.dp(16), a.dp(16), a.dp(16), a.dp(16)) }
            c.addView(a.text("activá el acceso a notificaciones", 15f, center = true))
            c.addView(a.text("así apex muestra tus avisos, te deja responder y detecta estafas. todo queda en el teléfono.", 11f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(6)))
            c.addView(a.act("activar", 1, T.p.accent) { a.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }, lp(WRAP, WRAP).m(t = a.dp(12)))
            list.addView(c, lp().m(t = a.dp(8)))
            return
        }
        val items = if (filter.isEmpty()) all else all.filter { it.app == filter }
        if (items.isEmpty()) { list.addView(a.text("sin avisos · todo tranquilo", 12f, T.p.muted, mono = true, center = true).apply { setPadding(0, a.dp(30), 0, 0) }, lp()); return }
        items.forEachIndexed { i, n -> list.addView(item(n, i < items.size - 1), lp()) }
    }

    private fun item(n: NItem, line: Boolean): View {
        val danger = (n.phish?.level ?: 0) >= 1
        val row = a.hbox(Gravity.TOP)
        val rail = a.vbox(Gravity.CENTER_HORIZONTAL).apply { setPadding(0, a.dp(14), 0, 0) }
        val ic = ImageView(a).apply {
            val bmp = a.appIcon(n.pkg)
            if (danger) { setImageResource(R.drawable.ic_warn); setColorFilter(T.p.danger) }
            else if (bmp != null) { setImageBitmap(bmp); if (bmp.config == android.graphics.Bitmap.Config.ALPHA_8) setColorFilter(T.p.primary) else colorFilter = T.p.iconFilter }
            else { setImageResource(R.drawable.ic_bell); setColorFilter(T.p.primary) }
            background = Bg.circle(a, withAlpha(if (danger) T.p.danger else T.p.primary, 0x14), if (danger) T.p.danger else T.p.lineStrong)
            setPadding(a.dp(9), a.dp(9), a.dp(9), a.dp(9))
        }
        rail.addView(ic, lp(a.dp(38), a.dp(38)))
        if (line) rail.addView(View(a).apply { setBackgroundColor(T.p.line) }, lp(a.dp(1), 0, 1f).m(t = a.dp(6)))
        row.addView(rail, lp(a.dp(38), MATCH).m(r = a.dp(12)))

        val card = a.vbox()
        card.background = if (danger) Bg.card(a, 20, withAlpha(T.p.danger, 0xAA), T.p.danger, 0x22) else Bg.card(a, 20)
        card.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12))
        val top = a.hbox(Gravity.CENTER_VERTICAL)
        top.addView(a.text(n.title.ifEmpty { n.app }, 14f, lines = 1), lp(0, WRAP, 1f))
        top.addView(a.text("${n.app} · ${fmt.format(Date(n.time))}", 10f, T.p.muted, mono = true))
        card.addView(top)
        if (danger) card.addView(a.tag(if (n.phish!!.level == 2) "⚠ PHISHING PROBABLE" else "⚠ LINK DUDOSO", T.p.danger, filled = n.phish.level == 2), lp(WRAP, WRAP).m(t = a.dp(6)))
        card.addView(a.text(n.text, 12.5f, withAlpha(T.p.text, 0xC0), lines = 6).apply { setLineSpacing(a.dp(3).toFloat(), 1f) }, lp().m(t = a.dp(6)))
        if (n.phish != null) {
            if (danger) card.addView(a.text(n.phish.reasons.take(3).joinToString("\n") { "· " + it.second }, 10f, withAlpha(T.p.danger, 0xDD), mono = true).apply { setLineSpacing(a.dp(2).toFloat(), 1f) }, lp().m(t = a.dp(6)))
            else card.addView(a.text("✓ ${n.phish.reasons.firstOrNull()?.second ?: "link verificado"}", 10f, T.p.primary, mono = true), lp().m(t = a.dp(6)))
        }
        val reply = a.hbox(Gravity.CENTER_VERTICAL).apply { visibility = View.GONE; background = Bg.pill(a, 0, T.p.lineStrong, 14); setPadding(a.dp(12), 0, a.dp(6), 0) }
        val et = EditText(a).apply {
            background = null; typeface = Fonts.mono(a); textSize = 12f; setTextColor(T.p.primary); setHintTextColor(T.p.muted); hint = "> respuesta_"
            isSingleLine = true; setPadding(0, a.dp(8), 0, a.dp(8))
        }
        reply.addView(et, lp(0, WRAP, 1f))
        val send = a.icon(R.drawable.ic_send, T.p.primary, 18)
        reply.addView(FrameLayout(a).apply { addView(send, flp(a.dp(18), a.dp(18), Gravity.CENTER)) }, lp(a.dp(36), a.dp(36)))
        card.addView(reply, lp().m(t = a.dp(8)))
        val acts = a.hbox(Gravity.CENTER_VERTICAL)
        if (n.reply != null) acts.addView(a.act("↳ responder", 2) {
            reply.visibility = View.VISIBLE; et.requestFocus()
            a.getSystemService(InputMethodManager::class.java).showSoftInput(et, 0)
        }, lp(WRAP, WRAP).m(r = a.dp(8)))
        if (danger) acts.addView(a.act("ver análisis", 2, T.p.danger) { a.shield.openLink(n.phish!!.url) }, lp(WRAP, WRAP).m(r = a.dp(8)))
        else acts.addView(a.act("abrir") { if (!NotifStore.open(a, n)) a.flash("no se puede abrir", true) }, lp(WRAP, WRAP).m(r = a.dp(8)))
        if (n.clearable) acts.addView(a.act("✕") { dismiss(row, n) })
        card.addView(acts, lp().m(t = a.dp(9)))
        (reply.getChildAt(1)).setOnClickListener {
            val msg = et.text.toString().trim()
            if (msg.isEmpty()) return@setOnClickListener
            a.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(et.windowToken, 0)
            if (NotifStore.reply(a, n, msg)) {
                a.fx.open(it); et.setText(""); et.hint = "✓ enviado"; et.isEnabled = false
                MAIN.postDelayed({ dismiss(row, n) }, 700)
            } else a.flash("no se pudo responder", true)
        }
        row.addView(card, lp(0, WRAP, 1f).m(t = a.dp(8)))
        return row
    }

    private fun dismiss(row: View, n: NItem) {
        a.fx.tap(row)
        row.anim(260).translationX(-row.width.toFloat()).alpha(0f).withEndAction {
            val h = row.height
            ValueAnimator.ofInt(h, 0).apply {
                duration = 200
                addUpdateListener { v -> row.layoutParams.height = v.animatedValue as Int; row.requestLayout() }
                onEnd { NotifStore.cancel(n.key) }
                start()
            }
        }.start()
    }

    private fun clearAll() {
        val rows = (0 until list.childCount).map { list.getChildAt(it) }
        rows.forEachIndexed { i, r -> r.anim(260, delay = i * 50L).translationX(-r.width.toFloat()).alpha(0f).start() }
        MAIN.postDelayed({ NotifStore.cancelAll() }, 260L + rows.size * 50L)
    }

    fun updateMedia() {
        media.visibility = if (MediaCtl.active) View.VISIBLE else View.GONE
        if (!MediaCtl.active) return
        mTitle.text = MediaCtl.title
        mPlay.setImageResource(if (MediaCtl.playing) R.drawable.ic_pause else R.drawable.ic_play)
        if (MediaCtl.playing && visible && !a.eco()) {
            if (discSpin == null) discSpin = ObjectAnimator.ofFloat(disc, View.ROTATION, 0f, 360f).apply { duration = 6000; interpolator = LinearInterpolator(); repeatCount = ValueAnimator.INFINITE; start() }
        } else { discSpin?.cancel(); discSpin = null }
    }

    override fun onShow() {
        visible = true
        refresh()
        var k = 0
        if (media.visibility == View.VISIBLE) media.popIn(k++)
        for (i in 0 until list.childCount) list.getChildAt(i).popIn(k++)
        MAIN.post(ticker)
    }

    override fun onHide() { visible = false; MAIN.removeCallbacks(ticker); discSpin?.cancel(); discSpin = null }
}

// ============================================================================
// CONTROL: interruptores, brillo, volumen y monitor
// ============================================================================
class ControlPage(a: MainActivity) : Page(a) {
    private val content = a.vbox()
    override val root = scroll(content)
    private val grid = a.vbox()
    private val bright = Slider(a)
    private val vol = Slider(a)
    private val brightV = a.text("", 11f, T.p.primary, mono = true)
    private val volV = a.text("", 11f, T.p.primary, mono = true)
    private val stack = RingStack(a)
    private val legend = a.vbox()
    private val spark = Sparkline(a)
    private val rates = a.text("", 11f, mono = true)
    private val footer = a.text("", 10f, T.p.muted, mono = true, center = true)
    private var torchOn = false
    private var torchId: String? = null
    private var visible = false
    private var tick = 0
    private val cam by lazy { a.getSystemService(CameraManager::class.java) }
    private val audio by lazy { a.getSystemService(AudioManager::class.java) }
    private val torchCb = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { if (cameraId == torchId) { torchOn = enabled; if (visible) buildToggles() } }
    }
    private val loop = object : Runnable {
        override fun run() {
            if (!visible) return
            val n = SysStats.net()
            spark.push(n[0] + n[1])
            rates.text = spans("↓ ${SysStats.rate(n[0])}" to T.p.primary, "  " to T.p.muted, "↑ ${SysStats.rate(n[1])}" to T.p.secondary)
            if (tick++ % 5 == 0) updateMonitor(false)
            MAIN.postDelayed(this, 1000)
        }
    }

    init {
        content.addView(header("apex // control · 制御", "ROOTLESS", false), lp())
        content.addView(grid, lp().m(t = a.dp(10)))
        content.addView(sliderRow("brillo", bright, brightV), lp().m(t = a.dp(12)))
        content.addView(sliderRow("volumen", vol, volV), lp().m(t = a.dp(4)))

        val mon = a.hbox(Gravity.CENTER_VERTICAL)
        mon.background = Bg.card(a)
        mon.setPadding(a.dp(12), a.dp(12), a.dp(16), a.dp(12))
        stack.arcs += listOf(RingStack.Arc(0f, T.p.primary, 7f, 0.86f), RingStack.Arc(0f, T.p.secondary, 7f, 0.68f), RingStack.Arc(0f, T.p.accent, 7f, 0.50f))
        mon.addView(stack, lp(a.dp(140), a.dp(140)).m(r = a.dp(14)))
        mon.addView(legend, lp(0, WRAP, 1f))
        content.addView(mon, lp().m(t = a.dp(14)))

        val net = a.vbox()
        net.background = Bg.card(a)
        net.setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12))
        val nh = a.hbox(Gravity.CENTER_VERTICAL)
        nh.addView(a.label("red // ネット"), lp(0, WRAP, 1f)); nh.addView(rates)
        net.addView(nh, lp())
        net.addView(spark, lp(MATCH, a.dp(50)).m(t = a.dp(6)))
        net.addView(footer, lp().m(t = a.dp(4)))
        content.addView(net, lp().m(t = a.dp(10)))

        bright.onChange = { v, _ -> setBrightness(v) }
        vol.onChange = { v, done ->
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * max).toInt(), 0)
            volV.text = "${(v * 100).toInt()}%"
            if (done) a.fx.tap(vol)
        }
        torchId = try { cam.cameraIdList.firstOrNull { cam.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } } catch (e: Exception) { null }
    }

    private fun sliderRow(name: String, s: Slider, v: TextView): View {
        val r = a.hbox(Gravity.CENTER_VERTICAL)
        r.addView(a.text(name, 11f, T.p.muted, mono = true), lp(a.dp(64), WRAP))
        r.addView(s, lp(0, WRAP, 1f))
        r.addView(v, lp(a.dp(38), WRAP).also { v.gravity = Gravity.END })
        return r
    }

    private class Tg(val icon: Int, val name: String, val state: String, val on: Boolean, val alt: Boolean, val click: () -> Unit)

    private fun buildToggles() {
        val wifiInfo = NetScan.info(a)
        val bt = try { a.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true } catch (e: Exception) { false }
        val rotOn = Settings.System.getInt(a.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
        val list = listOf(
            Tg(R.drawable.ic_torch, "linterna", if (torchOn) "on" else "off", torchOn, false) { torch() },
            Tg(R.drawable.ic_moon, "no molestar", if (NotifStore.dndOn()) "on" else "off", NotifStore.dndOn(), true) { dnd() },
            Tg(R.drawable.ic_wifi, "wifi", if (wifiInfo.wifi) (wifiInfo.ssid ?: "conectado") else "off", wifiInfo.wifi, false) { a.open(Intent(Settings.Panel.ACTION_WIFI)) },
            Tg(R.drawable.ic_bt, "bluetooth", if (bt) "on" else "off", bt, false) { a.open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
            Tg(R.drawable.ic_data, "datos", if (SysStats.cellular(a)) "en uso" else "off", SysStats.cellular(a), false) { a.open(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)) },
            Tg(R.drawable.ic_shield, "vpn", if (wifiInfo.vpn) "activa" else "off", wifiInfo.vpn, true) { a.open(Intent(Settings.ACTION_VPN_SETTINGS)) },
            Tg(R.drawable.ic_rot, "rotación", if (rotOn) "on" else "off", rotOn, false) { rotation(!rotOn) },
            Tg(R.drawable.ic_leaf, "modo eco", if (a.prefs.eco) "on" else "off", a.prefs.eco, false) { a.prefs.eco = !a.prefs.eco; a.applyEffects(); buildToggles() }
        )
        grid.removeAllViews()
        list.chunked(2).forEach { pair ->
            val r = a.hbox()
            pair.forEachIndexed { i, t -> r.addView(toggle(t), lp(0, WRAP, 1f).m(l = if (i == 1) a.dp(8) else 0)) }
            grid.addView(r, lp().m(b = a.dp(8)))
        }
    }

    private fun toggle(t: Tg): View {
        val c = if (t.alt) T.p.secondary else T.p.primary
        val v = a.hbox(Gravity.CENTER_VERTICAL)
        v.background = if (t.on) Bg.card(a, 20, withAlpha(c, 0x80), c, 0x26) else Bg.card(a, 20, withAlpha(T.p.primary, 0x1E), T.p.primary, 0x06)
        v.setPadding(a.dp(12), a.dp(11), a.dp(10), a.dp(11))
        val ic = FrameLayout(a).apply {
            background = if (t.on) Bg.circle(a, c, c) else Bg.circle(a, withAlpha(T.p.primary, 0x0E), withAlpha(T.p.primary, 0x40))
            addView(a.icon(t.icon, if (t.on) android.graphics.Color.BLACK else T.p.muted, 18), flp(a.dp(18), a.dp(18), Gravity.CENTER))
        }
        v.addView(ic, lp(a.dp(38), a.dp(38)).m(r = a.dp(10)))
        val col = a.vbox()
        col.addView(a.text(t.name, 12f))
        col.addView(a.text(t.state, 10f, if (t.on) c else T.p.muted, mono = true, lines = 1))
        v.addView(col, lp(0, WRAP, 1f))
        v.setOnClickListener { a.fx.tap(it); t.click() }
        return v
    }

    private fun torch() {
        val id = torchId ?: run { a.flash("sin linterna", true); return }
        try { cam.setTorchMode(id, !torchOn); torchOn = !torchOn; buildToggles() } catch (e: Exception) { a.flash("linterna en uso", true) }
    }

    private fun dnd() {
        if (NotifStore.service == null) { a.flash("necesita acceso a notificaciones", true); a.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); return }
        NotifStore.setDnd(!NotifStore.dndOn()); MAIN.postDelayed({ buildToggles() }, 250)
    }

    private fun rotation(on: Boolean) {
        if (!Settings.System.canWrite(a)) { askWrite(); return }
        Settings.System.putInt(a.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (on) 1 else 0); buildToggles()
    }

    private fun askWrite() {
        a.flash("dale permiso a apex para cambiar ajustes")
        a.open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${a.packageName}")))
    }

    private fun setBrightness(v: Float) {
        brightV.text = "${(v * 100).toInt()}%"
        if (!Settings.System.canWrite(a)) { askWrite(); return }
        Settings.System.putInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (v * 255).toInt().coerceIn(1, 255))
    }

    private fun updateMonitor(reveal: Boolean) {
        val ram = SysStats.ram(a); val rom = SysStats.rom(); val bat = SysStats.bat(a)
        stack.arcs[0].progress = ram[2].toFloat(); stack.arcs[1].progress = bat.level / 100f; stack.arcs[2].progress = rom[2].toFloat()
        stack.center = SysStats.uptime(); stack.centerSub = "UPTIME"
        if (reveal) stack.reveal() else stack.invalidate()
        legend.removeAllViews()
        fun line(dot: Int, k: String, v: String) {
            val r = a.hbox(Gravity.CENTER_VERTICAL)
            r.addView(View(a).apply { background = Bg.circle(a, dot) }, lp(a.dp(7), a.dp(7)).m(r = a.dp(8)))
            r.addView(a.text(k, 11f, T.p.muted, mono = true), lp(0, WRAP, 1f))
            r.addView(a.text(v, 11f, mono = true))
            legend.addView(r, lp().m(b = a.dp(7)))
        }
        line(T.p.primary, "ram", String.format(Locale.US, "%.1f/%.1fg", ram[0], ram[1]))
        line(T.p.secondary, "bat", "${bat.level}% · ${bat.volt}v")
        line(T.p.accent, "rom", "${rom[0].toInt()}/${rom[1].toInt()}g")
        line(T.p.muted, "temp", "${bat.temp}°c")
        footer.text = "kernel ${SysStats.kernel()} · android ${android.os.Build.VERSION.RELEASE} · ${SysStats.netLabel(a)}"
    }

    override fun onShow() {
        visible = true
        try { cam.registerTorchCallback(torchCb, MAIN) } catch (e: Exception) { }
        buildToggles()
        bright.value = Settings.System.getInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        brightV.text = "${(bright.value * 100).toInt()}%"
        vol.value = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        volV.text = "${(vol.value * 100).toInt()}%"
        updateMonitor(true)
        SysStats.net()
        var k = 0
        for (i in 0 until grid.childCount) grid.getChildAt(i).popIn(k++)
        MAIN.postDelayed(loop, 1000)
    }

    override fun onHide() {
        visible = false
        MAIN.removeCallbacks(loop)
        try { cam.unregisterTorchCallback(torchCb) } catch (e: Exception) { }
    }
}

@Suppress("unused") private val keepPerm = Manifest.permission.CAMERA
@Suppress("unused") private fun keepPm(p: PackageManager) = p
@Suppress("unused") private fun keepLl(l: LinearLayout) = l
