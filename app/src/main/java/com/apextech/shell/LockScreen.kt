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
    fun canShow(ctx: Context) = Settings.canDrawOverlays(ctx) || ApexAccess.instance != null
    fun withFingerprint(ctx: Context) = ApexAccess.on(ctx)
    fun openAccess(ctx: Context) = runCatching { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    /** Activa (pide el permiso si falta). Devuelve false si hay que ir a dar el permiso. */
    fun enable(ctx: Context): Boolean {
        if (!canShow(ctx) && !withFingerprint(ctx)) {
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
        // con el servicio de accesibilidad: ventana encima del bloqueo que deja usar la huella
        ApexAccess.instance?.let { if (it.showLock()) return }
        if (!Settings.canDrawOverlays(ctx)) return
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

/** La interfaz de la pantalla Apex: la usan la ventana de accesibilidad (con huella) y la actividad de respaldo. */
class LockUi(private val ctx: Context, private val onUnlock: () -> Unit) {
    val root = FrameLayout(ctx).apply { setBackgroundColor(Color.BLACK) }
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
    private val tick = object : Runnable {
        override fun run() {
            blink = !blink; cursor.alpha = if (blink) 0.85f else 0f; sudoCur.alpha = if (blink) 1f else 0f
            refreshTime()
            MAIN.postDelayed(this, 530)
        }
    }
    private val data = object : Runnable { override fun run() { refreshData(); MAIN.postDelayed(this, 4000) } }
    private val pulse: (FwStore.Entry) -> Unit = { e -> if (e.blocked) MAIN.post { globe.hit(e.domain) } }

    private fun mono(size: Float, color: Int, bold: Boolean = false) = TextView(ctx).apply {
        textSize = size * UiScale.f; setTextColor(color); gravity = Gravity.CENTER
        typeface = if (bold) Fonts.monoBold(ctx) else Fonts.mono(ctx)
    }
    private fun prompt(cmd: String, extra: CharSequence? = null): CharSequence {
        val b = SpannableStringBuilder()
        b.append("apex@${Prefs(ctx).sp.getString("lock_host", "moto")}:~$ ", ForegroundColorSpan(T.p.muted), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        b.append(cmd, ForegroundColorSpan(T.p.text), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (extra != null) { b.append("  "); b.append(extra) }
        return b
    }

    @SuppressLint("ClickableViewAccessibility")
    fun build(hintText: String) {
        val prefs = Prefs(ctx); T.p = prefs.palette
        val resources = ctx.resources
        val dp = { v: Float -> (v * resources.displayMetrics.density).toInt() }
        content = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }

        content.addView(ApexLogoView(ctx), LinearLayout.LayoutParams(dp(42f), dp(42f)).apply { topMargin = dp(18f) })
        content.addView(TextView(ctx).apply {
            text = "APEXTECH"; textSize = 12f; setTextColor(0xFFF4F4F0.toInt()); letterSpacing = 0.55f; typeface = Fonts.sans(ctx); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6f) })
        content.addView(mono(12f, T.p.text).apply { text = prompt("date") }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(14f) })
        val timeRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        time = mono(64f, T.p.primary, bold = true).apply { includeFontPadding = false }
        cursor = View(ctx).apply { setBackgroundColor(T.p.primary) }
        timeRow.addView(time); timeRow.addView(cursor, LinearLayout.LayoutParams(dp(16f), dp(48f)).apply { leftMargin = dp(6f) })
        content.addView(timeRow, LinearLayout.LayoutParams(-2, -2))
        date = mono(11.5f, T.p.muted)
        content.addView(date, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2f) })
        shieldLine = mono(11.5f, T.p.text)
        content.addView(shieldLine, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8f) })
        globe = GlobeView(ctx).apply { shield = true; frameMs = 70L; animate = !prefs.eco }
        val dm = resources.displayMetrics
        val gw = minOf(dm.widthPixels - dp(24f), (dm.heightPixels * 0.4f).toInt())
        content.addView(globe, LinearLayout.LayoutParams(gw, -2).apply { topMargin = dp(2f) })
        log = mono(11.5f, T.p.text).apply { setLineSpacing(0f, 1.25f) }
        content.addView(log, LinearLayout.LayoutParams(-2, -2))
        val sudoRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        sudoRow.addView(mono(11.5f, T.p.accent).apply { text = "[sudo] contraseña para ${prefs.sp.getString("lock_user", "carlos")}: " })
        sudoCur = View(ctx).apply { setBackgroundColor(T.p.primary) }
        sudoRow.addView(sudoCur, LinearLayout.LayoutParams(dp(8f), dp(14f)))
        content.addView(mono(11.5f, T.p.text).apply { text = prompt("sudo unlock") }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(10f) })
        content.addView(sudoRow, LinearLayout.LayoutParams(-2, -2))

        val hint = mono(10f, T.p.muted).apply {
            text = hintText; letterSpacing = 0.25f; setLineSpacing(0f, 1.35f)
            setOnClickListener { unlock() }
        }
        root.addView(content, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        root.addView(hint, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dp(18f) })
        // en la ventana de accesibilidad a veces no llegan los márgenes del sistema: mínimo la barra de estado
        val sbId = resources.getIdentifier("status_bar_height", "dimen", "android")
        val sbH = if (sbId > 0) resources.getDimensionPixelSize(sbId) else dp(28f)
        root.setPadding(0, sbH, 0, dp(24f))
        root.setOnApplyWindowInsetsListener { v, ins -> val i = Ui.insets(ins); v.setPadding(i[0], maxOf(i[1], sbH), i[2], maxOf(i[3], dp(24f))); ins }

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
    }

    private fun unlock() {
        content.animate().translationY(-content.height * 0.08f).alpha(0f).setDuration(180).start()
        onUnlock()
    }
    fun restore() { content.animate().translationY(0f).alpha(1f).setDuration(200).start() }

    private fun refreshTime() {
        val n = Date()
        val t = fmtT.format(n); if (time.text != t) time.text = t
        val w = Weather.cached(Prefs(ctx))
        val d = fmtD.format(n).replace(".", "") + " · posadas" + (w?.let { " · ${it.temp.toInt()}°" } ?: "")
        if (date.text != d) date.text = d
    }

    private fun refreshData() {
        val p = Prefs(ctx)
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
        val bat = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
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

    fun start() {
        refreshTime(); refreshData()
        globe.animate = !Prefs(ctx).eco
        FwStore.pulses.add(pulse)
        MAIN.removeCallbacks(tick); MAIN.removeCallbacks(data)
        MAIN.post(tick); MAIN.post(data)
        content.translationY = 0f; content.alpha = 1f
    }
    fun stop() {
        globe.animate = false
        FwStore.pulses.remove(pulse)
        MAIN.removeCallbacks(tick); MAIN.removeCallbacks(data)
    }
}

/** Respaldo sin accesibilidad: una actividad encima del bloqueo (Android no escucha la huella mientras la tapa). */
class LockActivity : Activity() {
    private lateinit var ui: LockUi
    private val present = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { finish() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(false)
        ui = LockUi(this) { dismiss() }
        ui.build("⌃\nTOCÁ O DESLIZÁ PARA DESBLOQUEAR\nhuella: activá \"pantalla apex con huella\" en ajustes")
        setContentView(ui.root)
        Ui.edgeToEdge(window)
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(present, IntentFilter(Intent.ACTION_USER_PRESENT), Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(present, IntentFilter(Intent.ACTION_USER_PRESENT))
    }

    private fun dismiss() {
        val km = getSystemService(KeyguardManager::class.java)
        if (km.isKeyguardLocked) km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { finish() }
            override fun onDismissCancelled() { ui.restore() }
            override fun onDismissError() { finish() }
        }) else finish()
    }

    override fun onResume() { super.onResume(); ui.start() }
    override fun onPause() { super.onPause(); ui.stop() }
    override fun onDestroy() { runCatching { unregisterReceiver(present) }; super.onDestroy() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { /* el atrás no saca la pantalla: se desliza */ }
}

/** Pide el desbloqueo real (PIN / patrón) desde la ventana de accesibilidad: es invisible y se cierra sola. */
class UnlockActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        val km = getSystemService(KeyguardManager::class.java)
        if (!km.isKeyguardLocked) { finish(); return }
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { finish() }
            override fun onDismissCancelled() { finish() }
            override fun onDismissError() { finish() }
        })
    }
}

/**
 * Servicio de accesibilidad de Apex: dibuja la pantalla Apex como ventana de accesibilidad encima del bloqueo.
 * Al no ser una app "encima" del bloqueo, Android sigue escuchando la huella: al apoyar el dedo desbloquea
 * y la ventana se va sola. No lee el contenido de otras apps (canRetrieveWindowContent = false).
 */
class ApexAccess : android.accessibilityservice.AccessibilityService() {
    companion object {
        @Volatile var instance: ApexAccess? = null
        fun on(ctx: Context): Boolean {
            val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return list.split(':').any { it.equals("${ctx.packageName}/${ApexAccess::class.java.name}", true) || it.equals("${ctx.packageName}/.ApexAccess", true) }
        }
    }
    private var ui: LockUi? = null
    private val wm by lazy { getSystemService(android.view.WindowManager::class.java) }
    private val km by lazy { getSystemService(KeyguardManager::class.java) }
    private val am by lazy { getSystemService(AudioManager::class.java) }
    private var modeCb: Any? = null
    private val sys = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_USER_PRESENT -> { hide(); strip(true) }
                Intent.ACTION_SCREEN_ON -> ui?.start()      // con la pantalla apagada no anima nada (no gasta)
                Intent.ACTION_SCREEN_OFF -> { ui?.stop(); strip(false); closePanel() }
            }
        }
    }
    // por si se desbloquea sin USER_PRESENT (desbloqueo facial, smart lock): mira cada segundo mientras se ve
    private val watch = object : Runnable {
        override fun run() { if (ui == null) return; if (!km.isKeyguardLocked) { hide(); return }; MAIN.postDelayed(this, 1000) }
    }

    override fun onServiceConnected() {
        instance = this
        val f = IntentFilter().apply { addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) }
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(sys, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(sys, f)
        if (android.os.Build.VERSION.SDK_INT >= 31) runCatching {
            val l = AudioManager.OnModeChangedListener { m -> if (m == AudioManager.MODE_RINGTONE || m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION) MAIN.post { hide() } }
            am.addOnModeChangedListener(mainExecutor, l); modeCb = l
        }
        LockScreen.register(applicationContext)
        if (!km.isKeyguardLocked) strip(true)
    }

    // ------------------------------------------------------------------ panel apex en todo el teléfono
    // Una franja invisible del alto de la barra de estado: al deslizar hacia abajo desde arriba abre el panel
    // de Apex en lugar de la cortina del sistema. Con el teléfono bloqueado se saca y queda la del sistema.
    private var stripV: View? = null
    private var panel: QuickPanel? = null
    private var panelWin: FrameLayout? = null

    fun refreshStrip() = strip(!km.isKeyguardLocked)

    private fun sbHeight(): Int { val id = resources.getIdentifier("status_bar_height", "dimen", "android"); return if (id > 0) resources.getDimensionPixelSize(id) else dp(28) }

    @SuppressLint("ClickableViewAccessibility")
    private fun strip(want: Boolean) {
        val on = want && Prefs(this).sp.getBoolean("panel_global", true) && !Prefs(this).guest
        if (on == (stripV != null)) return
        if (!on) { stripV?.let { runCatching { wm.removeView(it) } }; stripV = null; return }
        val v = View(this)
        var y0 = 0f; var fired = false
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { y0 = e.rawY; fired = false }
                MotionEvent.ACTION_MOVE -> if (!fired && e.rawY - y0 > dp(24)) { fired = true; openPanel() }
                MotionEvent.ACTION_UP -> if (!fired) { /* un toque en la barra no hace nada, como en Android */ }
            }
            true
        }
        val lp = android.view.WindowManager.LayoutParams(
            android.view.WindowManager.LayoutParams.MATCH_PARENT, sbHeight(),
            android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.START
        if (android.os.Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        try { wm.addView(v, lp); stripV = v } catch (e: Exception) { }
    }

    fun openPanel() {
        if (panelWin != null) return
        val host = object : PanelHost {
            override fun tap(v: View) { v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY) }
            override fun open(i: Intent): Boolean = try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); closePanel(); true
            } catch (e: Exception) { flash("no disponible en este teléfono", true); false }
            override fun flash(msg: String, error: Boolean) { android.widget.Toast.makeText(this@ApexAccess, msg, android.widget.Toast.LENGTH_SHORT).show() }
            override fun go(page: String) {
                runCatching { startActivity(Intent(this@ApexAccess, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT).putExtra("apex_action", "page_$page")) }
            }
            override fun eco() { val p = Prefs(this@ApexAccess); p.eco = !p.eco }
            override fun hidden() { panelWin?.let { runCatching { wm.removeView(it) } }; panelWin = null; panel = null }
        }
        T.p = Prefs(this).palette
        val qp = QuickPanel(this, host)
        val win = object : FrameLayout(this) {
            override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
                if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK) { if (event.action == android.view.KeyEvent.ACTION_UP) qp.hide(); return true }
                return super.dispatchKeyEvent(event)
            }
        }
        win.addView(qp.root, FrameLayout.LayoutParams(-1, -1))
        qp.applyInsets(sbHeight())
        val lp = android.view.WindowManager.LayoutParams(
            android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.MATCH_PARENT,
            android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.START
        if (android.os.Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        try { wm.addView(win, lp); panelWin = win; panel = qp; win.isFocusable = true; win.isFocusableInTouchMode = true; win.requestFocus(); qp.show() } catch (e: Exception) { }
    }

    fun closePanel() { panel?.hide() }

    override fun onAccessibilityEvent(e: android.view.accessibility.AccessibilityEvent?) {
        // si sobre el bloqueo aparece otra cosa (llamada, alarma, cámara) la pantalla Apex se aparta
        if (ui == null || e == null || e.eventType != android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg != packageName && pkg != "com.android.systemui" && pkg != "android") hide()
    }
    override fun onInterrupt() {}

    private var tries = 0
    private val retry = Runnable { showLock() }
    fun showLock(): Boolean {
        if (ui != null) return true
        panelWin?.let { runCatching { wm.removeView(it) } }; panelWin = null; panel = null
        // si el bloqueo tarda unos segundos en activarse, espera (hasta ~15 s) con la pantalla apagada
        if (!km.isKeyguardLocked) {
            val pm = getSystemService(android.os.PowerManager::class.java)
            if (!pm.isInteractive && tries++ < 15) { MAIN.removeCallbacks(retry); MAIN.postDelayed(retry, 1000) } else tries = 0
            return true
        }
        tries = 0
        val u = LockUi(this) { askUnlock() }
        return try {
            u.build("⌃\nTOCÁ O DESLIZÁ · O APOYÁ TU HUELLA")
            val lp = android.view.WindowManager.LayoutParams(
                android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.MATCH_PARENT,
                android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                android.graphics.PixelFormat.OPAQUE)
            lp.gravity = Gravity.TOP or Gravity.START
            if (android.os.Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            lp.screenOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            wm.addView(u.root, lp)
            ui = u
            if (getSystemService(android.os.PowerManager::class.java).isInteractive) u.start()
            MAIN.postDelayed(watch, 1000)
            true
        } catch (e: Exception) { false }
    }

    fun hide() {
        val u = ui ?: return
        ui = null
        MAIN.removeCallbacks(watch)
        u.stop()
        runCatching { wm.removeView(u.root) }
    }

    /** Deslizar / tocar: saca la pantalla Apex y pide el PIN del sistema (la huella ya funcionaba antes). */
    private fun askUnlock() {
        MAIN.postDelayed({
            hide()
            if (km.isKeyguardLocked) runCatching { startActivity(Intent(this, UnlockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) }
        }, 170)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        hide(); strip(false); panelWin?.let { runCatching { wm.removeView(it) } }; panelWin = null; instance = null
        runCatching { unregisterReceiver(sys) }
        if (android.os.Build.VERSION.SDK_INT >= 31) (modeCb as? AudioManager.OnModeChangedListener)?.let { runCatching { am.removeOnModeChangedListener(it) } }
        return super.onUnbind(intent)
    }
    override fun onDestroy() { hide(); strip(false); panelWin?.let { runCatching { wm.removeView(it) } }; panelWin = null; instance = null; super.onDestroy() }
}
