package com.apextech.shell

import android.graphics.Color
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView

// ============================================================================
// PIN propio con teclado orbital. También crea el PIN la primera vez.
// ============================================================================
class PinOverlay(private val a: MainActivity) {
    val root = FrameLayout(a).apply { setBackgroundColor(T.p.bg); isClickable = true; visibility = View.GONE }
    private val tag = a.tag("ACCESO RESTRINGIDO", T.p.danger)
    private val title = a.text("", 22f, T.p.text, bold = true, center = true)
    private val sub = a.text("", 11f, T.p.muted, mono = true, spacing = 0.15f, center = true)
    private val pad = RadialPad(a)
    private val bio = a.act("huella")
    private val erase = a.act("borrar")
    private val buf = StringBuilder()
    private var mode = 0 // 0 verificar, 1 crear, 2 confirmar
    private var first = ""
    private var what = ""
    private var sessionFails = 0
    private var onOk: (() -> Unit)? = null
    private var onCancel: (() -> Unit)? = null

    val isShowing get() = root.visibility == View.VISIBLE

    init {
        val col = a.vbox(Gravity.CENTER_HORIZONTAL)
        col.addView(tag, lp(WRAP, WRAP))
        col.addView(title, lp(WRAP, WRAP).m(t = a.dp(14)))
        col.addView(sub, lp(WRAP, WRAP).m(t = a.dp(6)))
        col.addView(pad, lp(MATCH, WRAP).m(t = a.dp(20)))
        val row = a.hbox(Gravity.CENTER)
        row.addView(bio, lp(WRAP, WRAP).m(r = a.dp(16)))
        row.addView(erase, lp(WRAP, WRAP))
        col.addView(row, lp(WRAP, WRAP).m(t = a.dp(14)))
        root.addView(col, flp(MATCH, WRAP, Gravity.CENTER))
        pad.length = PinStore.LEN
        pad.onDigit = { d -> digit(d) }
        erase.setOnClickListener { if (buf.isNotEmpty()) { buf.setLength(buf.length - 1); pad.setFilled(buf.length) } }
        bio.setOnClickListener {
            Locker.auth(a, what, onOk = { granted("huella") }, onFail = { })
        }
    }

    /** Pide el PIN; si todavía no existe, primero lo crea. */
    fun ask(title: String, what: String, onOk: () -> Unit, onCancel: (() -> Unit)? = null) {
        this.what = what; this.onOk = onOk; this.onCancel = onCancel
        sessionFails = 0
        if (!PinStore.has(a.prefs)) { mode = 1; this.title.text = "creá tu pin"; sub.text = "6 dígitos · protege bóveda y apps"; tag.text = "NUEVO PIN"; tag.setTextColor(T.p.accent) }
        else { mode = 0; this.title.text = title; sub.text = "ingresá tu pin · 暗証番号"; tag.text = "ACCESO RESTRINGIDO"; tag.setTextColor(T.p.danger) }
        bio.visibility = if (mode == 0 && Locker.secure(a)) View.VISIBLE else View.GONE
        show()
    }

    /** Cambiar el PIN (verifica el actual primero). */
    fun change() = ask("pin actual", "cambiar pin", onOk = {
        MAIN.postDelayed({ mode = 1; first = ""; title.text = "nuevo pin"; sub.text = "6 dígitos"; tag.text = "NUEVO PIN"; tag.setTextColor(T.p.accent); bio.visibility = View.GONE; onOk = { a.flash("> pin actualizado") }; show() }, 450)
    })

    private fun show() {
        buf.clear(); pad.setFilled(0)
        root.visibility = View.VISIBLE
        root.translationY = root.height.toFloat().coerceAtLeast(a.dp(600).toFloat())
        root.anim(380).translationY(0f).start()
    }

    fun hide(cancelled: Boolean = true) {
        if (!isShowing) return
        root.anim(320).alpha(0f).scaleX(1.06f).scaleY(1.06f).withEndAction {
            root.visibility = View.GONE; root.alpha = 1f; root.scaleX = 1f; root.scaleY = 1f
        }.start()
        if (cancelled) onCancel?.invoke()
    }

    private fun digit(d: Int) {
        val until = PinStore.lockedUntil(a.prefs)
        if (mode == 0 && until > System.currentTimeMillis()) {
            sub.text = "bloqueado · probá en ${(until - System.currentTimeMillis()) / 1000 + 1} s"
            a.fx.deny(pad); pad.shake(); return
        }
        if (buf.length >= PinStore.LEN) return
        buf.append(d)
        pad.setFilled(buf.length)
        a.fx.tap(pad)
        if (buf.length == PinStore.LEN) MAIN.postDelayed({ complete() }, 120)
    }

    private fun complete() {
        val pin = buf.toString()
        when (mode) {
            1 -> { first = pin; mode = 2; buf.clear(); pad.setFilled(0); title.text = "repetí el pin"; Glyphs.decrypt(title, "repetí el pin", 260) }
            2 -> if (pin == first) { PinStore.set(a.prefs, pin); granted("pin nuevo") } else {
                fail(false); mode = 1; title.text = "no coinciden · creá tu pin"
            }
            else -> if (PinStore.check(a.prefs, pin)) { PinStore.ok(a.prefs); granted("pin") } else fail(true)
        }
    }

    private fun granted(how: String) {
        pad.setFilled(PinStore.LEN, T.p.accent)
        tag.setTextColor(T.p.accent)
        Glyphs.decrypt(tag, "ACCESO CONCEDIDO", 320)
        a.fx.open(pad)
        AccessLog.add(a, true, how, what, "acceso concedido")
        val cb = onOk
        MAIN.postDelayed({ hide(cancelled = false); cb?.invoke() }, 480)
    }

    private fun fail(log: Boolean) {
        pad.setFilled(PinStore.LEN, T.p.danger)
        pad.shake(); a.fx.deny(pad)
        if (log) {
            PinStore.fail(a.prefs)
            sessionFails++
            AccessLog.add(a, false, "pin", what, "pin fallido")
            if (sessionFails == 3 && a.prefs.intruderPhoto) {
                IntruderCam.capture(a) { jpeg ->
                    if (jpeg != null) {
                        val name = Vault.savePhoto(a, jpeg)
                        AccessLog.add(a, false, "intruso", what, "3 pin fallidos · se tomó foto", name)
                    }
                }
            }
        }
        MAIN.postDelayed({ buf.clear(); pad.setFilled(0) }, 520)
    }
}

// ============================================================================
// Animación al enchufar el cargador
// ============================================================================
class ChargeOverlay(private val a: MainActivity) {
    val root = FrameLayout(a).apply { setBackgroundColor(T.p.bg); isClickable = true; visibility = View.GONE }
    private val ring = ChargeView(a)
    private val pct = a.text("", 72f, T.p.text, center = true)
    private val mode = a.text("", 11f, T.p.primary, mono = true, spacing = 0.2f, center = true)
    private val stats = a.hbox(Gravity.CENTER)
    private var hideAt = 0L

    init {
        val col = a.vbox(Gravity.CENTER_HORIZONTAL)
        col.addView(a.tag("⚡ POWER.IN", T.p.accent, filled = true), lp(WRAP, WRAP))
        col.addView(a.label("充電中 // cargando"), lp(WRAP, WRAP).m(t = a.dp(10)))
        val f = FrameLayout(a)
        f.addView(ring, flp(a.dp(300), a.dp(300)))
        val center = a.vbox(Gravity.CENTER_HORIZONTAL)
        center.addView(pct); center.addView(mode, lp(WRAP, WRAP).m(t = a.dp(6)))
        f.addView(center, flp(WRAP, WRAP, Gravity.CENTER))
        col.addView(f, lp(a.dp(300), a.dp(300)).m(t = a.dp(28)))
        col.addView(stats, lp(WRAP, WRAP).m(t = a.dp(26)))
        col.addView(a.label("tocá para volver"), lp(WRAP, WRAP).m(t = a.dp(40)))
        root.addView(col, flp(MATCH, WRAP, Gravity.CENTER))
        root.setOnClickListener { hide() }
    }

    fun show() {
        val b = SysStats.bat(a)
        val w = SysStats.watts(a, b.volt)
        val m = SysStats.minutesToFull(a)
        ring.level = b.level / 100f
        pct.text = spans("${b.level}" to T.p.text, "%" to T.p.primary)
        mode.text = if (w >= 15) "carga rápida" else "cargando"
        stats.removeAllViews()
        for ((k, v) in listOf("100% en" to (if (m > 0) "$m min" else "--"), "potencia" to (if (w > 0) "${w.toInt()} w" else "--"), "temp" to "${b.temp}°c")) {
            val c = a.vbox(Gravity.CENTER_HORIZONTAL).apply { background = Bg.card(a, 18); setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(10)) }
            c.addView(a.label(k)); c.addView(a.text(v, 15f), lp(WRAP, WRAP).m(t = a.dp(4)))
            stats.addView(c, lp(WRAP, WRAP).m(l = a.dp(5), r = a.dp(5)))
        }
        root.alpha = 0f; root.visibility = View.VISIBLE
        root.anim(300).alpha(1f).start()
        ring.play()
        hideAt = SystemClock.uptimeMillis() + 9000
        MAIN.postDelayed({ if (SystemClock.uptimeMillis() >= hideAt - 50) hide() }, 9000)
    }

    val isShowing get() = root.visibility == View.VISIBLE
    fun hide() {
        if (!isShowing) return
        ring.stop()
        root.anim(300).alpha(0f).withEndAction { root.visibility = View.GONE }.start()
    }
}

/** Aviso flotante breve. */
class Flash(private val a: android.content.Context) {
    val view: TextView = a.text("", 14f, T.p.primary, mono = true, center = true).apply {
        setPadding(a.dp(18), a.dp(14), a.dp(18), a.dp(14)); visibility = View.GONE; letterSpacing = 0.06f
    }
    private var seq = 0

    fun show(msg: String, error: Boolean = false) {
        val s = ++seq
        val c = if (error) T.p.danger else T.p.primary
        view.setTextColor(c)
        view.background = Bg.pill(a, withAlpha(T.p.bg, 0xF0), withAlpha(c, 0x99), 18)
        view.visibility = View.VISIBLE; view.alpha = 0f; view.scaleX = .92f; view.scaleY = .92f
        view.anim(160).alpha(1f).scaleX(1f).scaleY(1f).start()
        Glyphs.decrypt(view, msg, 260)
        MAIN.postDelayed({ if (s == seq) view.anim(220).alpha(0f).withEndAction { if (s == seq) view.visibility = View.GONE }.start() }, 1500)
    }
}

@Suppress("unused")
private val keepColor = Color.BLACK
