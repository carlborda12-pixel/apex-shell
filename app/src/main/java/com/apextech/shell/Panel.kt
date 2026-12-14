package com.apextech.shell

import android.bluetooth.BluetoothManager
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ============================================================================
// Panel rápido Apex (3.18): se abre deslizando hacia abajo en el inicio.
// Accesos grandes que se iluminan, brillo, volumen y notificaciones en tarjetas.
// Android no deja reemplazar la cortina del sistema: dentro de otras apps sigue la de Motorola.
// ============================================================================
/** Lo que el panel necesita de quien lo muestra (el inicio de Apex o la ventana de accesibilidad). */
interface PanelHost {
    fun tap(v: View)
    fun open(i: Intent): Boolean
    fun flash(msg: String, error: Boolean = false)
    fun go(page: String)
    fun eco()
    fun hidden() {}
}

class QuickPanel(private val a: android.content.Context, private val host: PanelHost) {
    val root = FrameLayout(a)
    private val dim = View(a)
    private val panel = a.vbox(Gravity.CENTER_HORIZONTAL)
    private val time = a.text("", 28f, T.p.text, mono = true, bold = true)
    private val info = a.text("", 10.5f, T.p.muted, mono = true, center = true, lines = 1)
    private val grid = a.vbox()
    private val bright = Slider(a)
    private val vol = Slider(a).apply { tint = T.p.secondary }
    private val brightV = a.text("", 10f, T.p.muted, mono = true)
    private val volV = a.text("", 10f, T.p.muted, mono = true)
    private val nLabel = a.text("", 10f, T.p.muted, mono = true, center = true, spacing = 0.28f)
    private val cards = a.vbox()
    private val cardsScroll = ScrollView(a).apply { isVerticalScrollBarEnabled = false; addView(cards) }
    private val cam by lazy { a.getSystemService(CameraManager::class.java) }
    private val audio by lazy { a.getSystemService(AudioManager::class.java) }
    private var torchId: String? = null
    private var torchOn = false
    var isShowing = false
        private set
    private val notif: () -> Unit = { if (isShowing) { buildCards(); buildTiles() } }
    private val torchCb = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { if (cameraId == torchId) { torchOn = enabled; if (isShowing) buildTiles() } }
    }
    private val clock = object : Runnable { override fun run() { if (!isShowing) return; updateTop(); MAIN.postDelayed(this, 20_000) } }

    init {
        root.visibility = View.GONE
        dim.setBackgroundColor(Color.BLACK); dim.alpha = 0f
        dim.setOnClickListener { hide() }
        root.addView(dim, flp())
        panel.background = GradientDrawable().apply {
            setColor(T.p.bg)
            val r = a.dp(26).toFloat(); cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
            setStroke(a.dp(1), withAlpha(T.p.primary, 0x40))
        }
        panel.elevation = a.dp(16).toFloat()
        panel.isClickable = true
        root.addView(panel, flp(MATCH, WRAP, Gravity.TOP))

        val top = a.hbox(Gravity.CENTER_VERTICAL)
        top.addView(time, lp(WRAP, WRAP))
        top.addView(info, lp(0, WRAP, 1f).m(l = a.dp(8), r = a.dp(8)))
        top.addView(ApexLogoView(a), lp(a.dp(26), a.dp(26)))
        panel.addView(top, lp())
        panel.addView(grid, lp().m(t = a.dp(14)))
        panel.addView(sliderRow(R.drawable.ic_bright, bright, brightV), lp().m(t = a.dp(10)))
        panel.addView(sliderRow(R.drawable.ic_volume, vol, volV), lp())
        panel.addView(nLabel, lp().m(t = a.dp(12), b = a.dp(2)))
        panel.addView(cardsScroll, lp())
        val foot = a.hbox(Gravity.CENTER)
        foot.addView(a.text("limpiar todo", 11f, T.p.muted, mono = true).apply {
            setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8))
            setOnClickListener { host.tap(it); NotifStore.cancelAll() }
        })
        foot.addView(a.text("ajustes", 11f, T.p.primary, mono = true).apply {
            setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8))
            setOnClickListener { host.tap(it); hide(); host.go("control") }
        })
        panel.addView(foot, lp().m(t = a.dp(4)))
        panel.addView(View(a).apply { background = Bg.pill(a, withAlpha(T.p.primary, 0x66)) }, lp(a.dp(44), a.dp(4)).m(t = a.dp(6)))

        // deslizar hacia arriba sobre el panel lo cierra
        var y0 = 0f
        panel.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { y0 = e.rawY; true }
                MotionEvent.ACTION_MOVE -> { panel.translationY = (e.rawY - y0).coerceAtMost(0f); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (y0 - e.rawY > a.dp(60)) hide() else panel.animate().translationY(0f).setDuration(160).start(); true
                }
                else -> false
            }
        }

        bright.onChange = { v, _ -> setBrightness(v) }
        vol.onChange = { v, done ->
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * max).toInt(), 0) } catch (e: Exception) { }
            volV.text = "${(v * 100).toInt()}%"
            if (done) host.tap(vol)
        }
    }

    fun applyInsets(top: Int) { panel.setPadding(a.dp(18), top + a.dp(12), a.dp(18), a.dp(12)) }

    private fun sliderRow(icon: Int, s: Slider, v: TextView): View {
        val r = a.hbox(Gravity.CENTER_VERTICAL)
        r.addView(a.icon(icon, T.p.muted, 18), lp(a.dp(18), a.dp(18)).m(r = a.dp(4)))
        r.addView(s, lp(0, WRAP, 1f))
        r.addView(v, lp(a.dp(36), WRAP).also { v.gravity = Gravity.END })
        return r
    }

    fun show() {
        if (isShowing) return
        isShowing = true
        if (torchId == null) torchId = try { cam.cameraIdList.firstOrNull { cam.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } } catch (e: Exception) { null }
        try { cam.registerTorchCallback(torchCb, MAIN) } catch (e: Exception) { }
        NotifStore.listeners += notif
        updateTop(); buildTiles(); buildCards()
        bright.value = Settings.System.getInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        brightV.text = "${(bright.value * 100).toInt()}%"
        vol.value = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        volV.text = "${(vol.value * 100).toInt()}%"
        root.visibility = View.VISIBLE
        // la lista de avisos no pasa de ~45% de la pantalla
        cardsScroll.layoutParams = (cardsScroll.layoutParams as LinearLayout.LayoutParams).apply { height = WRAP }
        cards.post {
            val max = (a.resources.displayMetrics.heightPixels * 0.42f).toInt()
            if (cards.height > max) cardsScroll.layoutParams = (cardsScroll.layoutParams as LinearLayout.LayoutParams).apply { height = max }
        }
        panel.translationY = -a.resources.displayMetrics.heightPixels * 0.6f
        panel.animate().translationY(0f).setDuration(260).setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
        dim.animate().alpha(0.55f).setDuration(260).start()
        MAIN.postDelayed(clock, 20_000)
    }

    fun hide() {
        if (!isShowing) return
        isShowing = false
        NotifStore.listeners -= notif
        try { cam.unregisterTorchCallback(torchCb) } catch (e: Exception) { }
        MAIN.removeCallbacks(clock)
        dim.animate().alpha(0f).setDuration(200).start()
        panel.animate().translationY(-panel.height.toFloat() - a.dp(20)).setDuration(200).withEndAction { if (!isShowing) { root.visibility = View.GONE; host.hidden() } }.start()
    }

    private fun updateTop() {
        time.text = DateFormat.getTimeFormat(a).format(Date())
        val bat = SysStats.bat(a)
        info.text = SimpleDateFormat("EEE d MMM", Locale("es", "AR")).format(Date()).replace(".", "").lowercase() + " · ⚡ ${bat.level}%"
    }

    // ------------------------------------------------------------------ accesos
    private class Tile(val icon: Int, val name: String, val on: Boolean, val color: Int, val click: () -> Unit)

    private fun buildTiles() {
        val w = NetScan.info(a)
        val bt = try { a.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true } catch (e: Exception) { false }
        val rot = Settings.System.getInt(a.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
        val cell = SysStats.cellular(a)
        val list = listOf(
            Tile(R.drawable.ic_wifi, "wifi", w.wifi, T.p.primary) { host.open(Intent(Settings.Panel.ACTION_WIFI)) },
            Tile(R.drawable.ic_data, "datos", cell, T.p.secondary) { host.open(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)) },
            Tile(R.drawable.ic_bt, "bluetooth", bt, T.p.secondary) { host.open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
            Tile(R.drawable.ic_shield, "escudo", FwStore.running, T.p.primary) { hide(); host.go("escudo") },
            Tile(R.drawable.ic_torch, "linterna", torchOn, T.p.primary) { torch() },
            Tile(R.drawable.ic_leaf, "modo eco", Prefs(a).eco, T.p.primary) { host.eco(); buildTiles() },
            Tile(R.drawable.ic_moon, "no molestar", NotifStore.dndOn(), T.p.accent) { dnd() },
            Tile(R.drawable.ic_rot, "rotar", rot, T.p.primary) { rotation(!rot) }
        )
        grid.removeAllViews()
        list.chunked(4).forEach { row ->
            val r = a.hbox(Gravity.CENTER)
            row.forEach { r.addView(tile(it), lp(0, WRAP, 1f)) }
            grid.addView(r, lp().m(b = a.dp(10)))
        }
    }

    private fun tile(t: Tile): View {
        val col = a.vbox(Gravity.CENTER_HORIZONTAL)
        val box = FrameLayout(a)
        box.background = GradientDrawable().apply {
            cornerRadius = a.dp(18).toFloat()
            if (t.on) setColor(t.color) else { setColor(Color.TRANSPARENT); setStroke(a.dp(1), withAlpha(T.p.primary, 0x40)) }
        }
        if (t.on) box.elevation = a.dp(6).toFloat()
        if (t.on && android.os.Build.VERSION.SDK_INT >= 28) { box.outlineSpotShadowColor = t.color; box.outlineAmbientShadowColor = t.color }
        box.addView(a.icon(t.icon, if (t.on) Color.BLACK else T.p.muted, 22), flp(a.dp(22), a.dp(22), Gravity.CENTER))
        col.addView(box, lp(a.dp(56), a.dp(56)))
        col.addView(a.text(t.name, 10f, if (t.on) T.p.text else T.p.muted, mono = true, center = true, lines = 1), lp().m(t = a.dp(6)))
        col.setOnClickListener { host.tap(box); t.click() }
        return col
    }

    private fun torch() {
        val id = torchId ?: run { host.flash("sin linterna", true); return }
        try { cam.setTorchMode(id, !torchOn); torchOn = !torchOn; buildTiles() } catch (e: Exception) { host.flash("linterna en uso", true) }
    }

    private fun dnd() {
        if (NotifStore.service == null) { host.flash("necesita acceso a notificaciones", true); host.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); return }
        NotifStore.setDnd(!NotifStore.dndOn()); MAIN.postDelayed({ if (isShowing) buildTiles() }, 250)
    }

    private fun askWrite() {
        host.flash("dale permiso a apex para cambiar ajustes")
        host.open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${a.packageName}")))
    }

    private fun rotation(on: Boolean) {
        if (!Settings.System.canWrite(a)) { askWrite(); return }
        Settings.System.putInt(a.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (on) 1 else 0); buildTiles()
    }

    private fun setBrightness(v: Float) {
        brightV.text = "${(v * 100).toInt()}%"
        if (!Settings.System.canWrite(a)) { askWrite(); return }
        Settings.System.putInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (v * 255).toInt().coerceIn(1, 255))
    }

    // ------------------------------------------------------------------ avisos
    private fun buildCards() {
        cards.removeAllViews()
        if (!NotifStore.granted(a)) {
            nLabel.text = "NOTIFICACIONES"
            cards.addView(card("APEX", "Dale acceso a las notificaciones", "tocá para abrir el permiso", "", T.p.accent) {
                host.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }, lp())
            return
        }
        val list = NotifStore.list()
        nLabel.text = "NOTIFICACIONES · ${list.size}"
        if (list.isEmpty()) { cards.addView(a.text("> sin avisos nuevos", 11f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(10), b = a.dp(6))); return }
        val fmt = DateFormat.getTimeFormat(a)
        for (n in list.take(12)) {
            val phish = n.phish != null
            val head = if (phish) "ESCUDO · PHISHING · ${n.app.uppercase()}" else n.app.uppercase()
            val v = card(head, n.title.ifBlank { n.app }, n.text, fmt.format(Date(n.time)), if (phish) T.p.danger else T.p.secondary) {
                hide(); if (!NotifStore.open(a, n)) host.flash("no se pudo abrir", true)
            }
            if (n.clearable) v.setOnLongClickListener { host.tap(it); NotifStore.cancel(n.key); true }
            cards.addView(v, lp().m(t = a.dp(8)))
        }
    }

    private fun card(head: String, title: String, body: String, at: String, color: Int, click: () -> Unit): View {
        val c = a.vbox()
        c.background = Bg.card(a, 16, withAlpha(T.p.primary, 0x2A), T.p.primary, 0x08)
        c.setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(10))
        val h = a.hbox(Gravity.CENTER_VERTICAL)
        h.addView(a.text(head, 10f, color, mono = true, lines = 1, spacing = 0.06f), lp(0, WRAP, 1f))
        h.addView(a.text(at, 10f, T.p.muted, mono = true))
        c.addView(h, lp())
        c.addView(a.text(title, 14f, T.p.text, lines = 1), lp().m(t = a.dp(3)))
        if (body.isNotBlank()) c.addView(a.text(body, 11f, T.p.muted, mono = true, lines = 2), lp().m(t = a.dp(2)))
        c.setOnClickListener { host.tap(it); click() }
        return c
    }
}
