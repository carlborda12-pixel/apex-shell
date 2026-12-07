package com.apextech.shell

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout

/** Widgets en el inicio, modo foco y perfiles trabajo/personal. */
class LauncherUi(private val a: MainActivity) {
    val widgets = Widgets(a, a.prefs)
    private var pendingId = -1

    // ------------------------------------------------------------------ widgets
    fun refreshWidgets() {
        val box = a.home.widgetBox
        box.removeAllViews()
        if (a.prefs.panic || a.prefs.guest) return
        val maxW = minOf(a.resources.displayMetrics.widthPixels - a.dp(32), a.dp(560))
        for (id in widgets.ids()) {
            val info = widgets.mgr.getAppWidgetInfo(id)
            val hv = widgets.view(id)
            if (info == null || hv == null) { widgets.remove(id); continue }
            val h = maxOf(info.minHeight, a.dp(64))
            val frame = FrameLayout(a).apply { background = Bg.card(a, 22); clipToOutline = true; setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(4)) }
            frame.addView(hv, FrameLayout.LayoutParams(MATCH, h))
            box.addView(frame, lp(maxW, WRAP).m(b = a.dp(10)).also { it.gravity = Gravity.CENTER_HORIZONTAL })
        }
    }

    fun addWidget() {
        val pm = a.packageManager
        val providers = widgets.mgr.installedProviders.sortedBy { it.loadLabel(pm).lowercase() }
        if (providers.isEmpty()) { a.flash("no hay widgets instalados", true); return }
        a.sheet.menu("agregar widget", providers.take(80).map { info ->
            val app = try { pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString() } catch (e: Exception) { info.provider.packageName }
            Sheet.Row("${info.loadLabel(pm)} · $app", 0, R.drawable.ic_apps) { bind(info) }
        })
    }

    private fun bind(info: AppWidgetProviderInfo) {
        val id = widgets.host.allocateAppWidgetId()
        pendingId = id
        if (widgets.mgr.bindAppWidgetIdIfAllowed(id, info.provider)) configure(id, info)
        else {
            @Suppress("DEPRECATION")
            a.startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider), MainActivity.REQ_WIDGET_BIND)
        }
    }

    private fun configure(id: Int, info: AppWidgetProviderInfo) {
        if (info.configure != null) {
            try { widgets.host.startAppWidgetConfigureActivityForResult(a, id, 0, MainActivity.REQ_WIDGET_CONFIG, null); return }
            catch (e: Exception) { }
        }
        done(id)
    }

    private fun done(id: Int) { widgets.add(id); pendingId = -1; refreshWidgets(); a.flash("> widget agregado") }

    fun onResult(req: Int, res: Int) {
        val id = pendingId
        if (id < 0) return
        if (res != Activity.RESULT_OK) { try { widgets.host.deleteAppWidgetId(id) } catch (e: Exception) { }; pendingId = -1; return }
        when (req) {
            MainActivity.REQ_WIDGET_BIND -> widgets.mgr.getAppWidgetInfo(id)?.let { configure(id, it) } ?: run { pendingId = -1 }
            MainActivity.REQ_WIDGET_CONFIG -> done(id)
        }
    }

    fun removeWidgetMenu() {
        val pm = a.packageManager
        val ids = widgets.ids()
        if (ids.isEmpty()) { a.flash("> no hay widgets"); return }
        a.sheet.menu("quitar widget", ids.map { id ->
            Sheet.Row(widgets.mgr.getAppWidgetInfo(id)?.loadLabel(pm) ?: "widget $id", T.p.danger, R.drawable.ic_trash) { widgets.remove(id); refreshWidgets() }
        })
    }

    // ------------------------------------------------------------------ modo foco
    fun focusMenu() {
        val p = a.prefs
        if (Focus.active(p) && Focus.until(p) > System.currentTimeMillis()) {
            val left = Focus.minutesLeft(p)
            a.sheet.menu("modo foco · ${if (left < 0) "sin límite" else "faltan $left min"}", listOf(
                Sheet.Row("terminar foco", T.p.danger, R.drawable.ic_x) { Focus.stop(p); updateChips(); a.flash("> foco terminado") },
                Sheet.Row("apps en pausa (${Focus.apps(p).size})", 0, R.drawable.ic_apps) { pickFocusApps() }))
            return
        }
        if (Focus.apps(p).isEmpty()) { pickFocusApps { focusMenu() }; return }
        a.sheet.menu("modo foco · ${Focus.apps(p).size} apps en pausa", listOf(
            Sheet.Row("25 minutos", T.p.primary, R.drawable.ic_clock) { startFocus(25) },
            Sheet.Row("50 minutos", 0, R.drawable.ic_clock) { startFocus(50) },
            Sheet.Row("90 minutos", 0, R.drawable.ic_clock) { startFocus(90) },
            Sheet.Row("hasta que lo apague", 0, R.drawable.ic_moon) { startFocus(0) },
            Sheet.Row((if (Focus.inWork(p)) "[x]" else "[ ]") + " siempre en el perfil trabajo", 0, R.drawable.ic_lap) { Focus.setInWork(p, !Focus.inWork(p)); updateChips() },
            Sheet.Row("elegir apps en pausa", 0, R.drawable.ic_apps) { pickFocusApps() }))
    }

    private fun startFocus(min: Int) {
        Focus.start(a.prefs, min)
        updateChips(); a.flash(if (min > 0) "> foco $min min · avisos en pausa" else "> foco activo")
    }

    private fun pickFocusApps(then: (() -> Unit)? = null) {
        a.sheet.multi("apps que distraen", a.apps.map { it.pkg to it.display }.distinctBy { it.first }.sortedBy { it.second.lowercase() }, Focus.apps(a.prefs)) { sel ->
            Focus.setApps(a.prefs, sel); updateChips(); then?.invoke()
        }
    }

    /** Antes de abrir una app en pausa: aviso y espera de 5 segundos si igual querés entrar. */
    fun focusGate(app: AppEntry, open: () -> Unit): Boolean {
        if (!Focus.blocks(a.prefs, app.pkg)) return false
        val left = Focus.minutesLeft(a.prefs)
        val v = a.vbox(Gravity.CENTER_HORIZONTAL)
        v.addView(RingView(a).apply { color = T.p.secondary; strokeDp = 6f; text = if (left < 0) "∞" else "$left"; sub = "min"; layoutParams = lp(a.dp(90), a.dp(90)); post { animateTo(1f, 600) } })
        v.addView(a.text("${app.display} está en pausa", 15f, center = true), lp().m(t = a.dp(12)))
        v.addView(a.text("respirá: ¿la necesitás ahora?", 11f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(4)))
        val btn = a.act("abrir igual (5)", 0)
        var n = 5
        val r = object : Runnable { override fun run() { if (!btn.isAttachedToWindow) return; n--; if (n > 0) { btn.text = "abrir igual ($n)"; MAIN.postDelayed(this, 1000) } else { btn.text = "abrir igual"; btn.setOnClickListener { a.sheet.dismiss(); open() } } } }
        MAIN.postDelayed(r, 1000)
        v.addView(btn, lp(WRAP, WRAP).m(t = a.dp(14)))
        a.sheet.custom("modo foco", v)
        return true
    }

    // ------------------------------------------------------------------ perfiles
    fun profileMenu() {
        val p = a.prefs
        val cur = Profiles.current(p)
        val other = if (cur == Profiles.WORK) Profiles.PERSONAL else Profiles.WORK
        with(Profiles) {
            a.sheet.menu("perfil: $cur", listOf(
                Sheet.Row("cambiar a $other", T.p.primary, if (other == Profiles.WORK) R.drawable.ic_lap else R.drawable.ic_home) { switchProfile(other) },
                Sheet.Row((if (p.autoProfile) "[x]" else "[ ]") + " cambiar solo por horario (${workStart(p)}–${workEnd(p)} h)", 0, R.drawable.ic_clock) {
                    p.autoProfile = !p.autoProfile; p.sp.edit().remove("prof_last_auto").apply(); checkAuto(); updateChips()
                },
                Sheet.Row("horario de trabajo", 0, R.drawable.ic_clock) { scheduleMenu() },
                Sheet.Row("apps ocultas en $cur", 0, R.drawable.ic_eye) {
                    a.sheet.multi("ocultas en el perfil $cur", a.apps.map { it.key to it.display }.sortedBy { it.second.lowercase() }, hidden(p, cur)) { sel -> setHidden(p, cur, sel); a.reloadData() }
                }))
        }
    }

    private fun scheduleMenu() {
        val p = a.prefs
        a.sheet.input("horario de trabajo", "${Profiles.workStart(p)}-${Profiles.workEnd(p)} lun-vie", "ej: 8-18 lun-vie o 9-13 lun-sab") { t ->
            val m = Regex("(\\d{1,2})\\s*-\\s*(\\d{1,2})").find(t)
            if (m == null) { a.flash("formato: 8-18 lun-vie", true); return@input }
            val from = m.groupValues[1].toInt().coerceIn(0, 23); val to = m.groupValues[2].toInt().coerceIn(1, 24)
            val names = listOf("dom", "lun", "mar", "mie", "jue", "vie", "sab")
            val dr = Regex("(dom|lun|mar|mie|mié|jue|vie|sab|sáb)\\s*-\\s*(dom|lun|mar|mie|mié|jue|vie|sab|sáb)").find(t.lowercase())
            val days = if (dr != null) {
                val a1 = names.indexOf(dr.groupValues[1].replace("é", "e").replace("á", "a")); val b1 = names.indexOf(dr.groupValues[2].replace("é", "e").replace("á", "a"))
                (if (a1 <= b1) (a1..b1) else ((a1..6) + (0..b1))).map { it + 1 }.toSet()
            } else setOf(2, 3, 4, 5, 6)
            Profiles.setSchedule(p, from, to, days)
            p.sp.edit().remove("prof_last_auto").apply(); checkAuto()
            a.flash("> trabajo de $from a $to h")
        }
    }

    fun switchProfile(to: String) {
        Profiles.set(a.prefs, to)
        a.reloadData()
        updateChips()
        a.flash("> perfil $to")
    }

    /** Llamado en cada minuto y al volver: aplica el cambio automático por horario. */
    fun checkAuto() { Profiles.autoSwitch(a.prefs)?.let { switchProfile(it) } }

    fun updateChips() {
        val row = a.home.modeRow
        row.removeAllViews()
        if (a.prefs.panic || a.prefs.guest) { row.visibility = View.GONE; return }
        val p = a.prefs
        val prof = Profiles.current(p)
        with(Profiles) {
            if (prof == Profiles.WORK || p.autoProfile) row.addView(a.text("◐ $prof", 10f, if (prof == Profiles.WORK) T.p.secondary else T.p.muted, mono = true).apply {
                background = Bg.pill(a, 0, if (prof == Profiles.WORK) withAlpha(T.p.secondary, 0x99) else T.p.line); setPadding(a.dp(10), a.dp(4), a.dp(10), a.dp(4))
                setOnClickListener { a.fx.tap(it); profileMenu() }
            }, lp(WRAP, WRAP).m(l = a.dp(4), r = a.dp(4)))
        }
        if (Focus.active(p)) {
            val left = Focus.minutesLeft(p)
            row.addView(a.text("◉ foco" + if (left > 0) " · $left min" else "", 10f, T.p.accent, mono = true).apply {
                background = Bg.pill(a, 0, withAlpha(T.p.accent, 0x99)); setPadding(a.dp(10), a.dp(4), a.dp(10), a.dp(4))
                setOnClickListener { a.fx.tap(it); focusMenu() }
            }, lp(WRAP, WRAP).m(l = a.dp(4), r = a.dp(4)))
        }
        if (AlarmService.armed) row.addView(a.text("⏻ alarma armada", 10f, T.p.danger, mono = true).apply {
            background = Bg.pill(a, 0, withAlpha(T.p.danger, 0x99)); setPadding(a.dp(10), a.dp(4), a.dp(10), a.dp(4))
            setOnClickListener { a.go("escudo"); a.shield.show("alarm") }
        }, lp(WRAP, WRAP).m(l = a.dp(4), r = a.dp(4)))
        if (FwStore.running) row.addView(a.text("⛨ firewall", 10f, T.p.primary, mono = true).apply {
            background = Bg.pill(a, 0, T.p.line); setPadding(a.dp(10), a.dp(4), a.dp(10), a.dp(4))
            setOnClickListener { a.go("escudo"); a.shield.show("fw") }
        }, lp(WRAP, WRAP).m(l = a.dp(4), r = a.dp(4)))
        row.visibility = if (row.childCount > 0) View.VISIBLE else View.GONE
    }
}
