package com.apextech.shell

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

/** Menú inferior propio (reemplaza los diálogos del sistema). */
class Sheet(private val host: FrameLayout, private val fx: Fx) {
    private val ctx: Context = host.context
    private var backdrop: View? = null
    private var panel: LinearLayout? = null
    var maxWidthPx = Int.MAX_VALUE
    var bottomInset = 0
        set(v) {
            field = v
            (panel?.layoutParams as? FrameLayout.LayoutParams)?.let { it.bottomMargin = ctx.dp(10) + v; panel?.layoutParams = it }
        }

    class Row(val text: String, val color: Int = 0, val icon: Int = 0, val action: (() -> Unit)?)

    val isShowing: Boolean get() = panel != null

    fun menu(title: String, rows: List<Row>) {
        val list = ctx.vbox()
        for (r in rows) list.addView(row(r), lp())
        open(title, scrollIfLong(list, rows.size > 7))
    }

    /** Selección múltiple (apps del modo invitado). */
    fun multi(title: String, items: List<Pair<String, String>>, selected: Set<String>, onDone: (Set<String>) -> Unit) {
        val sel = HashSet(selected)
        val list = ctx.vbox()
        for ((key, label) in items) {
            val t = ctx.text("", 14f, T.p.text, mono = true)
            fun paint() { val on = key in sel; t.text = (if (on) "[x] " else "[ ] ") + label; t.setTextColor(if (on) T.p.primary else T.p.muted) }
            paint()
            t.setPadding(ctx.dp(16), ctx.dp(11), ctx.dp(16), ctx.dp(11))
            t.background = Bg.press(ctx, null)
            t.setOnClickListener { fx.tap(it); if (!sel.add(key)) sel.remove(key); paint() }
            list.addView(t, lp())
        }
        val box = ctx.vbox()
        box.addView(scrollIfLong(list, true))
        box.addView(ctx.act("listo · ${"activar"}", 1) { dismiss { onDone(sel) } }, lp(WRAP, WRAP).m(t = ctx.dp(12)).also { it.gravity = Gravity.CENTER_HORIZONTAL })
        open(title, box)
    }

    fun input(title: String, initial: String, hint: String = "", password: Boolean = false, multiline: Boolean = false, onOk: (String) -> Unit) {
        val box = ctx.vbox(Gravity.CENTER_HORIZONTAL)
        val et = field(initial, hint, password, multiline)
        box.addView(et, lp())
        val buttons = ctx.hbox(Gravity.CENTER)
        buttons.addView(ctx.act("cancelar") { hideKeyboard(et); dismiss() }, lp(WRAP, WRAP).m(r = ctx.dp(8)))
        buttons.addView(ctx.act("aceptar", 1) { val v = et.text.toString(); hideKeyboard(et); dismiss { onOk(v) } })
        box.addView(buttons, lp(WRAP, WRAP).m(t = ctx.dp(14)))
        if (!multiline) et.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { val v = et.text.toString(); hideKeyboard(et); dismiss { onOk(v) }; true } else false }
        open(title, box)
        et.requestFocus()
        et.postDelayed({ ctx.getSystemService(InputMethodManager::class.java).showSoftInput(et, 0) }, 150)
    }

    /** Editor de dos campos (notas de la bóveda). */
    fun note(title: String, t0: String, b0: String, onSave: (String, String) -> Unit, onDelete: (() -> Unit)?) {
        val box = ctx.vbox()
        val t = field(t0, "título", false, false)
        val b = field(b0, "contenido cifrado…", false, true).apply { minLines = 5; gravity = Gravity.TOP or Gravity.START }
        box.addView(t, lp()); box.addView(b, lp().m(t = ctx.dp(8)))
        val buttons = ctx.hbox(Gravity.CENTER)
        if (onDelete != null) buttons.addView(ctx.act("borrar", 2, T.p.danger) { hideKeyboard(b); dismiss { onDelete() } }, lp(WRAP, WRAP).m(r = ctx.dp(8)))
        buttons.addView(ctx.act("cancelar") { hideKeyboard(b); dismiss() }, lp(WRAP, WRAP).m(r = ctx.dp(8)))
        buttons.addView(ctx.act("guardar", 1) { hideKeyboard(b); dismiss { onSave(t.text.toString(), b.text.toString()) } })
        box.addView(buttons, lp(WRAP, WRAP).m(t = ctx.dp(14)).also { it.gravity = Gravity.CENTER_HORIZONTAL })
        open(title, box)
        t.requestFocus()
    }

    /** Contenido libre (foto del intruso, listas). */
    fun custom(title: String, view: View) = open(title, view)

    private fun field(initial: String, hint: String, password: Boolean, multiline: Boolean) = EditText(ctx).apply {
        setText(initial); setSelection(initial.length)
        this.hint = hint
        typeface = Fonts.mono(ctx); textSize = 15f
        setTextColor(T.p.text); setHintTextColor(T.p.muted)
        highlightColor = withAlpha(T.p.primary, 0x44)
        background = Bg.pill(ctx, withAlpha(T.p.primary, 0x0A), T.p.lineStrong, 16)
        setPadding(ctx.dp(14), ctx.dp(11), ctx.dp(14), ctx.dp(11))
        inputType = when {
            password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            multiline -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        if (!multiline) { isSingleLine = true; imeOptions = EditorInfo.IME_ACTION_DONE }
        textCursorDrawable = GradientDrawable().apply { setColor(T.p.primary); setSize(ctx.dp(2), ctx.dp(18)) }
    }

    private fun scrollIfLong(v: View, long: Boolean): View = if (!long) v else ScrollView(ctx).apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        addView(v)
        layoutParams = LinearLayout.LayoutParams(MATCH, minOf(ctx.dp(420), ctx.resources.displayMetrics.heightPixels / 2))
    }

    private fun hideKeyboard(v: View) = ctx.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0)

    private fun row(r: Row): View {
        val h = ctx.hbox(Gravity.CENTER_VERTICAL).apply { setPadding(ctx.dp(14), ctx.dp(12), ctx.dp(14), ctx.dp(12)) }
        val col = if (r.color != 0) r.color else T.p.text
        if (r.icon != 0) h.addView(ctx.icon(r.icon, col, 18), lp(ctx.dp(18), ctx.dp(18)).m(r = ctx.dp(12)))
        h.addView(ctx.text(r.text, 14f, col), lp(0, WRAP, 1f))
        val act = r.action
        if (act != null) { h.background = Bg.press(ctx, null, 16); h.setOnClickListener { fx.tap(it); dismiss { act() } } }
        return h
    }

    private fun open(title: String, body: View) {
        dismissNow()
        val bd = View(ctx).apply { setBackgroundColor(0xC0000000.toInt()); alpha = 0f; setOnClickListener { dismiss() } }
        host.addView(bd, flp())
        val p = ctx.vbox().apply {
            background = Bg.card(ctx, 26, T.p.lineStrong, tintAlpha = 0x12).also { (it as GradientDrawable).colors = intArrayOf(withAlpha(T.p.primary, 0x12), T.p.surface) }
            setPadding(ctx.dp(14), ctx.dp(16), ctx.dp(14), ctx.dp(16))
            isClickable = true
        }
        val head = ctx.hbox(Gravity.CENTER_VERTICAL)
        head.addView(View(ctx).apply { background = Bg.circle(ctx, T.p.primary) }, lp(ctx.dp(6), ctx.dp(6)).m(r = ctx.dp(8)))
        head.addView(ctx.label(title, T.p.muted), lp(0, WRAP, 1f))
        p.addView(head, lp().m(l = ctx.dp(6), b = ctx.dp(10)))
        p.addView(body, lp())
        val w = if (host.width - ctx.dp(20) > maxWidthPx) maxWidthPx else MATCH
        host.addView(p, flp(w, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            leftMargin = ctx.dp(10); rightMargin = ctx.dp(10); bottomMargin = ctx.dp(10) + bottomInset
        })
        backdrop = bd; panel = p
        bd.anim(180).alpha(1f).start()
        p.translationY = ctx.dp(380).toFloat(); p.alpha = 0f
        p.anim(280).translationY(0f).alpha(1f).start()
    }

    fun dismiss(then: (() -> Unit)? = null) {
        val p = panel ?: run { then?.invoke(); return }
        val bd = backdrop
        panel = null; backdrop = null
        p.anim(180).translationY(ctx.dp(300).toFloat()).alpha(0f).withEndAction { host.removeView(p) }.start()
        bd?.anim(180)?.alpha(0f)?.withEndAction { host.removeView(bd) }?.start()
        then?.invoke()
    }

    private fun dismissNow() {
        panel?.let { host.removeView(it) }; backdrop?.let { host.removeView(it) }
        panel = null; backdrop = null
    }
}

/** Huella / rostro / PIN del sistema como alternativa al PIN propio. */
object Locker {
    fun secure(ctx: Context): Boolean = ctx.getSystemService(KeyguardManager::class.java).isDeviceSecure

    fun auth(act: Activity, subtitle: String, onOk: () -> Unit, onFail: () -> Unit) {
        val b = BiometricPrompt.Builder(act).setTitle("acceso restringido").setSubtitle(subtitle)
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        else @Suppress("DEPRECATION") b.setDeviceCredentialAllowed(true)
        try {
            b.build().authenticate(CancellationSignal(), act.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onOk()
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) = onFail()
            })
        } catch (e: Exception) { onFail() }
    }
}

@Suppress("unused")
private val unusedColor = Color.BLACK
