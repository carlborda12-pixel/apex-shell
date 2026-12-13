package com.apextech.shell

import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/**
 * Protector de pantalla de Apex (Ajustes › Pantalla › Protector de pantalla): el mismo globo del inicio,
 * con la hora, la fecha, la batería y las últimas notificaciones (solo app y hora, sin el texto,
 * porque el protector suele quedar a la vista mientras carga). Todo se corre unos píxeles cada minuto
 * para que no se marque la pantalla, y el globo dibuja pocos cuadros por segundo.
 */
class ApexDream : DreamService() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var globe: GlobeView
    private lateinit var time: TextView
    private lateinit var date: TextView
    private lateinit var info: TextView
    private lateinit var notis: LinearLayout
    private lateinit var col: LinearLayout
    private val fmtTime = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val fmtDate = SimpleDateFormat("EEE d · MMM · yyyy", Locale("es", "AR"))
    private val fmtNoti = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val prefs by lazy { Prefs(this) }

    private val tick = object : Runnable {
        override fun run() {
            refresh()
            val now = System.currentTimeMillis()
            main.postDelayed(this, 60_000 - now % 60_000 + 50)
        }
    }
    private val data = object : Runnable { override fun run() { updateGlobe(); main.postDelayed(this, 5000) } }

    private fun tv(size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        textSize = size * UiScale.f; setTextColor(color); gravity = Gravity.CENTER
        typeface = if (bold) Fonts.monoBold(this@ApexDream) else Fonts.mono(this@ApexDream)
        letterSpacing = if (bold) 0.02f else 0.12f
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = false
        T.p = prefs.palette
        val dp = { v: Int -> (v * resources.displayMetrics.density).toInt() }
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        time = tv(64f, T.p.text, bold = true)
        date = tv(11f, T.p.muted)
        globe = GlobeView(this).apply { frameMs = 90L; animate = !prefs.eco }
        info = tv(10.5f, T.p.muted)
        notis = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(time, LinearLayout.LayoutParams(-2, -2))
        col.addView(date, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2) })
        val gw = minOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels) - dp(48)
        col.addView(globe, LinearLayout.LayoutParams(gw, -2).apply { topMargin = dp(14) })
        col.addView(info, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
        col.addView(notis, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        root.addView(col, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply { leftMargin = dp(24); rightMargin = dp(24) })
        setContentView(root)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        col.alpha = 0f; col.animate().alpha(1f).setDuration(900).start()
        main.post(tick); main.post(data)
    }

    override fun onDreamingStopped() { main.removeCallbacksAndMessages(null); globe.animate = false; super.onDreamingStopped() }
    override fun onDetachedFromWindow() { main.removeCallbacksAndMessages(null); super.onDetachedFromWindow() }

    private fun refresh() {
        val now = Date()
        time.text = fmtTime.format(now)
        date.text = fmtDate.format(now).uppercase(Locale("es", "AR")).replace(".", "")
        // corrimiento anti-marcas: hasta 14 dp en cada eje, cada minuto
        val r = 14 * resources.displayMetrics.density
        col.animate().translationX(Random.nextFloat() * 2 * r - r).translationY(Random.nextFloat() * 2 * r - r).setDuration(2500).start()
        val bat = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = bat?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) } ?: -1
        val charging = (bat?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1).let { it == BatteryManager.BATTERY_STATUS_CHARGING || it == BatteryManager.BATTERY_STATUS_FULL }
        info.text = if (level >= 0) "${if (charging) "⚡ " else ""}$level%" else ""
        notis.removeAllViews()
        if (prefs.panic || prefs.guest) return
        val list = NotifStore.list()
        if (list.isEmpty()) return
        notis.addView(tv(9.5f, T.p.muted).apply { text = "REGISTRO // 記録 · ${list.size}" })
        for (n in list.take(4)) notis.addView(tv(12f, T.p.text).apply {
            text = "${fmtNoti.format(Date(n.time))}   ${n.app}"
            setPadding(0, (5 * resources.displayMetrics.density).toInt(), 0, 0)
            setTextColor(if ((n.phish?.level ?: 0) >= 1) T.p.danger else T.p.text)
        })
    }

    private fun updateGlobe() {
        globe.fwOn = FwStore.running
        if (!FwStore.running || prefs.panic || prefs.guest) { if (globe.dests.isNotEmpty()) globe.dests = emptyList(); globe.status = ""; return }
        val stats = FwStore.countries.values.map { cs -> synchronized(cs) { GlobeView.Dest(cs.code, cs.hits, cs.trackers) } }.filter { it.hits > 0 }.sortedByDescending { it.hits }
        if (stats.map { it.code } != globe.dests.map { it.code }) globe.dests = stats
        globe.status = "${stats.size} países · ${stats.sumOf { it.trackers }} rastreadores"
        if (globe.visibility != View.VISIBLE) globe.visibility = View.VISIBLE
    }
}
