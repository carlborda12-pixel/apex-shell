package com.apextech.shell

import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pantalla de bloqueo Apex. Android no deja reemplazar el bloqueo del sistema, así que esta pantalla
 * se muestra ENCIMA al apagar la pantalla (con el permiso "mostrar sobre otras apps"). Al deslizar hacia
 * arriba se pide el desbloqueo real del sistema (huella o PIN): la seguridad sigue siendo la del teléfono.
 */
object LockScreen {
    private const val KEY = "apex_lock"
    fun enabled(ctx: Context) = Prefs(ctx).sp.getBoolean(KEY, false)
    fun canShow(ctx: Context) = Settings.canDrawOverlays(ctx)

    /** Activa (pide el permiso si falta). Devuelve false si hay que ir a dar el permiso. */
    fun enable(ctx: Context): Boolean {
        if (!canShow(ctx)) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }
        Prefs(ctx).sp.edit().putBoolean(KEY, true).apply(); return true
    }
    fun disable(ctx: Context) = Prefs(ctx).sp.edit().putBoolean(KEY, false).apply()

    private var receiver: BroadcastReceiver? = null
    /** Lo registra el servicio de notificaciones (que corre siempre): al apagar la pantalla, deja lista la pantalla Apex. */
    fun register(ctx: Context) {
        if (receiver != null) return
        receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_SCREEN_OFF) show(c) }
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
        else ctx.registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }
    fun unregister(ctx: Context) { receiver?.let { runCatching { ctx.unregisterReceiver(it) } }; receiver = null }

    fun show(ctx: Context) {
        val p = Prefs(ctx)
        if (!enabled(ctx) || !canShow(ctx) || p.panic || p.guest) return
        val am = ctx.getSystemService(AudioManager::class.java)
        if (am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION || am.mode == AudioManager.MODE_RINGTONE) return
        runCatching { ctx.startActivity(Intent(ctx, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)) }
    }
}

/** El logo de ApexTech dibujado (la "A" sin barra cruzada y el rectángulo verde). */
class ApexLogoView(ctx: Context) : View(ctx) {
    private val a = Path().apply { moveTo(413f, 40f); lineTo(698f, 610f); lineTo(583f, 610f); lineTo(413f, 268f); lineTo(242f, 610f); lineTo(128f, 610f); close() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val s = minOf(width / 600f, height / 600f)
        c.save(); c.translate(width / 2f - 413f * s, height / 2f - 325f * s); c.scale(s, s)
        p.color = 0xFFF4F4F0.toInt(); c.drawPath(a, p)
        p.color = 0xFF2EE08E.toInt(); c.drawRect(356f, 468f, 470f, 525f, p)
        c.restore()
    }
}

class LockActivity : Activity() {
    private lateinit var globe: GlobeView
    private lateinit var time: TextView
    private lateinit var cursor: View
    private lateinit var date: TextView
    private lateinit var shieldLine: TextView
    private lateinit var log: TextView
    private lateinit var sudoCur: View
    private lateinit var content: LinearLayout
    private val fmtT = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val fmtD = SimpleDateFormat("EEE d MMM yyyy", Locale("es", "AR"))
    private var blink = true
    private val present = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { finish() } }
    private val tick = object : Runnable {
        override fun run() {
            blink = !blink; cursor.alpha = if (blink) 0.85f else 0f; sudoCur.alpha = if (blink) 1f else 0f
            refreshTime()
            MAIN.postDelayed(this, 530)
        }
    }
    private val data = object : Runnable { override fun run() { refreshData(); MAIN.postDelayed(this, 4000) } }
    private val pulse: (FwStore.Entry) -> Unit = { e -> if (e.blocked) MAIN.post { globe.hit(e.domain) } }

    private fun mono(size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        textSize = size * UiScale.f; setTextColor(color); gravity = Gravity.CENTER
        typeface = if (bold) Fonts.monoBold(this@LockActivity) else Fonts.mono(this@LockActivity)
    }
    private fun prompt(cmd: String, extra: CharSequence? = null): CharSequence {
        val b = SpannableStringBuilder()
        b.append("apex@${Prefs(this).sp.getString("lock_host", "moto")}:~$ ", ForegroundColorSpan(T.p.muted), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        b.append(cmd, ForegroundColorSpan(T.p.text), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (extra != null) { b.append("  "); b.append(extra) }
        return b
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(false)
        val prefs = Prefs(this); T.p = prefs.palette
        val dp = { v: Float -> (v * resources.displayMetrics.density).toInt() }
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }

        content.addView(ApexLogoView(this), LinearLayout.LayoutParams(dp(42f), dp(42f)).apply { topMargin = dp(18f) })
        content.addView(TextView(this).apply {
            text = "APEXTECH"; textSize = 12f; setTextColor(0xFFF4F4F0.toInt()); letterSpacing = 0.55f; typeface = Fonts.sans(this@LockActivity); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6f) })
        content.addView(mono(12f, T.p.text).apply { text = prompt("date") }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(14f) })
        val timeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        time = mono(64f, T.p.primary, bold = true).apply { includeFontPadding = false }
        cursor = View(this).apply { setBackgroundColor(T.p.primary) }
        timeRow.addView(time); timeRow.addView(cursor, LinearLayout.LayoutParams(dp(16f), dp(48f)).apply { leftMargin = dp(6f) })
        content.addView(timeRow, LinearLayout.LayoutParams(-2, -2))
        date = mono(11.5f, T.p.muted)
        content.addView(date, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2f) })
        shieldLine = mono(11.5f, T.p.text)
        content.addView(shieldLine, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8f) })
        globe = GlobeView(this).apply { shield = true; frameMs = 70L; animate = !prefs.eco }
        val dm = resources.displayMetrics
        val gw = minOf(dm.widthPixels - dp(24f), (dm.heightPixels * 0.4f).toInt())
        content.addView(globe, LinearLayout.LayoutParams(gw, -2).apply { topMargin = dp(2f) })
        log = mono(11.5f, T.p.text).apply { setLineSpacing(0f, 1.25f) }
        content.addView(log, LinearLayout.LayoutParams(-2, -2))
        val sudoRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        sudoRow.addView(mono(11.5f, T.p.accent).apply { text = "[sudo] contraseña para ${prefs.sp.getString("lock_user", "carlos")}: " })
        sudoCur = View(this).apply { setBackgroundColor(T.p.primary) }
        sudoRow.addView(sudoCur, LinearLayout.LayoutParams(dp(8f), dp(14f)))
        content.addView(mono(11.5f, T.p.text).apply { text = prompt("sudo unlock") }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(10f) })
        content.addView(sudoRow, LinearLayout.LayoutParams(-2, -2))

        val hint = mono(10f, T.p.muted).apply {
            text = "⌃\nTOCÁ O DESLIZÁ PARA DESBLOQUEAR\nhuella: con la pantalla apagada"; letterSpacing = 0.25f; setLineSpacing(0f, 1.35f)
            setOnClickListener { unlock() }
        }
        root.addView(content, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        root.addView(hint, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dp(18f) })
        setContentView(root)
        Ui.edgeToEdge(window)
        root.setOnApplyWindowInsetsListener { v, ins -> val i = Ui.insets(ins); v.setPadding(i[0], i[1], i[2], i[3]); ins }

        // deslizar hacia arriba
        var downY = 0f; var downX = 0f; var downAt = 0L
        root.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downY = e.rawY; downX = e.rawX; downAt = System.currentTimeMillis() }
                MotionEvent.ACTION_MOVE -> { val dy = (e.rawY - downY).coerceAtMost(0f); content.translationY = dy * 0.4f; content.alpha = 1f + dy / (root.height * 0.8f) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val tap = kotlin.math.abs(e.rawY - downY) < dp(12f) && kotlin.math.abs(e.rawX - downX) < dp(12f) && System.currentTimeMillis() - downAt < 400
                    if (e.actionMasked == MotionEvent.ACTION_UP && (tap || downY - e.rawY > dp(110f))) unlock()
                    else content.animate().translationY(0f).alpha(1f).setDuration(200).start()
                }
            }
            true
        }
        // bloqueos recientes del firewall como impactos en la cúpula
        val now = System.currentTimeMillis()
        FwStore.recent(300).filter { it.blocked && now - it.t < 600_000L }.take(6).forEach { globe.hit(it.domain, it.t) }
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(present, IntentFilter(Intent.ACTION_USER_PRESENT), Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(present, IntentFilter(Intent.ACTION_USER_PRESENT))
    }

    private fun unlock() {
        val km = getSystemService(KeyguardManager::class.java)
        content.animate().translationY(-content.height * 0.08f).alpha(0f).setDuration(180).start()
        if (km.isKeyguardLocked) km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { finish() }
            override fun onDismissCancelled() { content.animate().translationY(0f).alpha(1f).setDuration(200).start() }
            override fun onDismissError() { finish() }
        }) else finish()
    }

    private fun refreshTime() {
        val n = Date()
        val t = fmtT.format(n); if (time.text != t) time.text = t
        val w = Weather.cached(Prefs(this))
        val d = fmtD.format(n).replace(".", "") + " · posadas" + (w?.let { " · ${it.temp.toInt()}°" } ?: "")
        if (date.text != d) date.text = d
    }

    private fun refreshData() {
        val p = Prefs(this)
        // línea del escudo
        val today = FwStore.blockedTotal
        val b = SpannableStringBuilder()
        b.append(if (FwStore.running) "● ${today} ataques frenados" else "○ escudo apagado", ForegroundColorSpan(if (FwStore.running) 0xFF2EE08E.toInt() else T.p.muted), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        shieldLine.text = prompt("globe --live --shield", b)
        // globo
        globe.fwOn = FwStore.running
        if (FwStore.running) {
            val stats = FwStore.countries.values.map { cs -> synchronized(cs) { GlobeView.Dest(cs.code, cs.hits, cs.trackers) } }.filter { it.hits > 0 }.sortedByDescending { it.hits }
            if (stats.map { it.code } != globe.dests.map { it.code }) globe.dests = stats
        }
        // registro: solo la app, nunca quién escribe ni qué dice
        class L(val t: Long, val tag: String, val color: Int, val text: String)
        val lines = ArrayList<L>()
        NotifStore.list().take(4).forEach { lines += L(it.time, "[ msg]", T.p.secondary, it.app.lowercase(Locale.ROOT)) }
        FwStore.recent(200).filter { it.blocked }.take(2).forEach { lines += L(it.t, "[ blk]", T.p.danger, "rastreador" + if (it.country.isNotEmpty()) " · ${it.country}" else "") }
        val bat = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val lvl = bat?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) } ?: -1
        if (FwStore.running) lines += L(System.currentTimeMillis() - 1, "[ ok ]", T.p.primary, "firewall · $today bloqueos")
        else if (lvl >= 0) lines += L(System.currentTimeMillis() - 1, "[ ok ]", T.p.primary, "batería $lvl%")
        val sb = SpannableStringBuilder()
        sb.append(prompt("tail -f /var/log/apex"))
        val f = SimpleDateFormat("HH:mm", Locale.getDefault())
        for (l in lines.sortedByDescending { it.t }.take(4).reversed()) {
            sb.append("\n")
            sb.append(f.format(Date(l.t)) + " ", ForegroundColorSpan(T.p.muted), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.append(l.tag, ForegroundColorSpan(l.color), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.append(" " + l.text, ForegroundColorSpan(T.p.text), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (p.panic || p.guest) sb.clear()
        log.text = sb
    }

    override fun onResume() {
        super.onResume()
        refreshTime(); refreshData()
        globe.animate = !Prefs(this).eco
        FwStore.pulses.add(pulse)
        MAIN.post(tick); MAIN.post(data)
        content.translationY = 0f; content.alpha = 1f
    }
    override fun onPause() {
        super.onPause()
        globe.animate = false
        FwStore.pulses.remove(pulse)
        MAIN.removeCallbacks(tick); MAIN.removeCallbacks(data)
    }
    override fun onDestroy() { runCatching { unregisterReceiver(present) }; super.onDestroy() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { /* el atrás no saca la pantalla: se desliza */ }
}
