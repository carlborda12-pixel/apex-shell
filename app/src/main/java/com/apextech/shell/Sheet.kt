package com.apextech.shell

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Menú inferior con estilo terminal (reemplaza los diálogos del sistema). */
class Sheet(private val host: FrameLayout, private val fx: Fx) {
    private val ctx: Context = host.context
    private var backdrop: View? = null
    private var panel: LinearLayout? = null
    var palette = Palette.MATRIX
    /** En tablets el menú no ocupa todo el ancho. */
    var maxWidthPx = Int.MAX_VALUE
    var bottomInset = 0
        set(v) {
            field = v
            (panel?.layoutParams as? FrameLayout.LayoutParams)?.let { it.bottomMargin = ctx.dp(8) + v; panel?.layoutParams = it }
        }

    class Row(val text: String, val color: Int = 0, val action: (() -> Unit)?)

    val isShowing: Boolean get() = panel != null

    fun menu(title: String, rows: List<Row>) {
        val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        for (r in rows) list.addView(row(r))
        val body: View = if (rows.size > 7) ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(list)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(380))
        } else list
        open(title, body)
    }

    fun input(title: String, initial: String, onOk: (String) -> Unit) {
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val et = EditText(ctx).apply {
            setText(initial)
            setSelection(initial.length)
            typeface = Fonts.regular(ctx)
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(palette.bright)
            setHintTextColor(palette.dim)
            highlightColor = withAlpha(palette.faint, 0xFF)
            background = null
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_DONE
            textCursorDrawable = GradientDrawable().apply { setColor(palette.bright); setSize(ctx.dp(9), ctx.dp(18)) }
            setPadding(0, ctx.dp(10), 0, ctx.dp(10))
        }
        box.addView(et, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        box.addView(View(ctx).apply { setBackgroundColor(palette.dim) }, LinearLayout.LayoutParams(ctx.dp(200), ctx.dp(1)))
        val buttons = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val ok = { val v = et.text.toString(); hideKeyboard(et); dismiss { onOk(v) } }
        buttons.addView(row(Row("[ cancelar ]", palette.dim) { hideKeyboard(et) }))
        buttons.addView(row(Row("[ aceptar ]", palette.bright) { ok() }, keepOpen = true))
        box.addView(buttons)
        et.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { ok(); true } else false }
        open(title, box)
        et.requestFocus()
        et.postDelayed({ ctx.getSystemService(InputMethodManager::class.java).showSoftInput(et, 0) }, 150)
    }

    private fun hideKeyboard(v: View) {
        ctx.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0)
    }

    private fun row(r: Row, keepOpen: Boolean = false): TextView = TextView(ctx).apply {
        text = r.text
        typeface = Fonts.regular(ctx)
        textSize = 15f
        gravity = Gravity.CENTER
        setTextColor(if (r.color != 0) r.color else palette.fg)
        setPadding(ctx.dp(14), ctx.dp(12), ctx.dp(14), ctx.dp(12))
        val act = r.action
        if (act != null) {
            background = Ui.pressBg(palette)
            setOnClickListener {
                fx.tap(this)
                if (keepOpen) act() else dismiss { act() }
            }
        }
    }

    private fun open(title: String, body: View) {
        dismissNow()
        val bd = View(ctx).apply {
            setBackgroundColor(0xB3000000.toInt())
            alpha = 0f
            setOnClickListener { dismiss() }
        }
        host.addView(bd, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val p = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply { setColor(0xF2050805.toInt()); setStroke(ctx.dp(1), palette.dim) }
            setPadding(ctx.dp(12), ctx.dp(14), ctx.dp(12), ctx.dp(14))
            isClickable = true
        }
        p.addView(TextView(ctx).apply {
            text = title
            typeface = Fonts.regular(ctx)
            textSize = 12f
            letterSpacing = 0.15f
            gravity = Gravity.CENTER
            setTextColor(palette.dim)
        })
        p.addView(View(ctx).apply { setBackgroundColor(palette.faint) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(1)).apply { topMargin = ctx.dp(10); bottomMargin = ctx.dp(4) })
        p.addView(body)
        val w = if (host.width - ctx.dp(16) > maxWidthPx) maxWidthPx else ViewGroup.LayoutParams.MATCH_PARENT
        host.addView(p, FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            leftMargin = ctx.dp(8); rightMargin = ctx.dp(8); bottomMargin = ctx.dp(8) + bottomInset
        })
        backdrop = bd
        panel = p
        bd.anim(180).alpha(1f).start()
        p.translationY = ctx.dp(400).toFloat()
        p.alpha = 0f
        p.anim(260).translationY(0f).alpha(1f).start()
    }

    fun dismiss(then: (() -> Unit)? = null) {
        val p = panel ?: run { then?.invoke(); return }
        val bd = backdrop
        panel = null
        backdrop = null
        p.anim(180).translationY(ctx.dp(300).toFloat()).alpha(0f).withEndAction { host.removeView(p) }.start()
        bd?.anim(180)?.alpha(0f)?.withEndAction { host.removeView(bd) }?.start()
        then?.invoke()
    }

    private fun dismissNow() {
        panel?.let { host.removeView(it) }
        backdrop?.let { host.removeView(it) }
        panel = null
        backdrop = null
    }
}

/** Bloqueo de apps con huella, rostro o PIN del teléfono. */
object Locker {
    fun secure(ctx: Context): Boolean = ctx.getSystemService(KeyguardManager::class.java).isDeviceSecure

    fun auth(act: Activity, subtitle: String, onOk: () -> Unit, onFail: () -> Unit) {
        val b = BiometricPrompt.Builder(act)
            .setTitle("acceso restringido")
            .setSubtitle(subtitle)
        if (Build.VERSION.SDK_INT >= 30) {
            b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        } else {
            @Suppress("DEPRECATION") b.setDeviceCredentialAllowed(true)
        }
        try {
            b.build().authenticate(CancellationSignal(), act.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onOk()
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) = onFail()
            })
        } catch (e: Exception) { onFail() }
    }
}
