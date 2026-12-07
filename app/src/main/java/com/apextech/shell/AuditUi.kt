package com.apextech.shell

import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import java.text.DateFormat
import java.util.Date

/** Pantallas de "auditar mis sistemas": escanear el qr firmado, progreso, informe e historial. */
class AuditUi(private val a: MainActivity, private val s: ShieldPage) {
    private var ticket: AuditTicket.T? = null
    private var running = false
    private var step = -1
    private var current: SysAudit.Report? = null
    private var pdfPending: SysAudit.Report? = null
    private var onStep: ((Int) -> Unit)? = null

    private fun sevColor(v: Int) = when (v) { 4 -> T.p.danger; 3 -> T.p.danger; 2 -> T.p.accent; 1 -> T.p.secondary; else -> T.p.muted }
    private fun gradeColor(g: String) = when (g) { "A" -> T.p.primary; "B" -> T.p.primary; "C" -> T.p.accent; else -> T.p.danger }
    private fun centered() = lp(WRAP, WRAP).also { it.gravity = Gravity.CENTER_HORIZONTAL }

    // ------------------------------------------------------------------ entrada
    /** Llega un código (qr, enlace o pegado): se valida la firma y se muestra la confirmación. */
    fun open(raw: String) {
        val r = AuditTicket.parse(raw)
        if (r.ticket == null) {
            a.go("escudo"); s.show("sys")
            a.sheet.custom("código rechazado", a.vbox(Gravity.CENTER_HORIZONTAL).apply {
                addView(a.icon(R.drawable.ic_x, T.p.danger, 32), lp(a.dp(32), a.dp(32)))
                addView(a.text(r.error ?: "código inválido", 14f, T.p.danger, center = true), lp().m(t = a.dp(12)))
                addView(a.text("apex solo audita sistemas con un qr firmado por apextech y vigente", 10.5f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(8)))
            })
            a.fx.deny(a.window.decorView)
            return
        }
        if (running) { a.flash("ya hay una auditoría en curso", true); return }
        ticket = r.ticket; current = null; step = -1
        a.go("escudo"); s.show("sys:run")
    }

    fun scan() {
        QrScan.scan(a, onResult = { open(it) }, onError = { a.flash(it, true) })
    }

    private fun paste() {
        val clip = a.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()
        a.sheet.input("pegá el código de auditoría", clip?.takeIf { AuditTicket.looksLike(it) } ?: "", "apexshell://audit?d=…", multiline = true) { open(it) }
    }

    // ------------------------------------------------------------------ inicio
    fun hub(): View {
        val c = s.page("SYS.AUDIT", "監査", "auditar mis sistemas")
        c.addView(s.card(24).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(FrameLayout(a).apply {
                background = Bg.circle(a, withAlpha(T.p.primary, 0x12), T.p.lineStrong)
                addView(a.icon(R.drawable.ic_scan, T.p.primary, 30), flp(a.dp(30), a.dp(30), Gravity.CENTER))
            }, lp(a.dp(68), a.dp(68)).m(t = a.dp(6)))
            addView(a.text("escaneá el qr de tu sistema", 15f, center = true), lp().m(t = a.dp(12)))
            addView(a.text("lo generás en el panel de admin. va firmado por apextech y vence en minutos", 10f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(4)))
            val b = a.hbox(Gravity.CENTER)
            b.addView(a.act("escanear qr", 1) { scan() }, lp(WRAP, WRAP).m(r = a.dp(8)))
            b.addView(a.act("pegar código", 2) { paste() })
            addView(b, lp().m(t = a.dp(14), b = a.dp(6)))
        }, lp())
        c.addView(s.card().apply {
            addView(a.label("qué revisa · solo lectura"))
            for (t in listOf("certificado, cabeceras y dns del dominio", "archivos que no deberían estar públicos (.env, .git, backups)",
                "cors y claves secretas en el código del navegador", "supabase: tablas y buckets que se leen sin login", "versiones con vulnerabilidades explotadas"))
                addView(a.hbox(Gravity.TOP).apply {
                    setPadding(0, a.dp(5), 0, 0)
                    addView(a.text("›", 12f, T.p.primary, mono = true), lp(a.dp(14), WRAP)); addView(a.text(t, 11.5f), lp(0, WRAP, 1f))
                })
        }, lp().m(t = a.dp(10)))

        val hist = SysAudit.history(a)
        c.addView(s.sectionLabel("historial · ${hist.size}"))
        if (hist.isEmpty()) c.addView(a.text("todavía no auditaste ningún sistema", 11f, T.p.muted, mono = true, center = true))
        val df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        for ((i, r) in hist.withIndex()) {
            val prev = hist.drop(i + 1).firstOrNull { it.target == r.target }
            val delta = prev?.let { r.score - it.score }
            val row = a.hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.card(a, 18); setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(10)) }
            row.addView(RingView(a).apply { color = gradeColor(r.grade); text = r.grade; strokeDp = 3f; textSizeSp = 14f; layoutParams = lp(a.dp(42), a.dp(42)); post { animateTo(r.score / 100f, 500) } }, lp(a.dp(42), a.dp(42)).m(r = a.dp(12)))
            val col = a.vbox()
            col.addView(a.text(r.name, 13f, lines = 1))
            col.addView(a.text("${df.format(Date(r.at))} · ${r.score}/100" + (delta?.let { if (it > 0) " ▲$it" else if (it < 0) " ▼${-it}" else " =" } ?: ""), 9.5f, T.p.muted, mono = true), lp().m(t = a.dp(2)))
            val crit = r.count(4) + r.count(3)
            if (crit > 0) col.addView(a.text("$crit graves", 9.5f, T.p.danger, mono = true), lp().m(t = a.dp(2)))
            row.addView(col, lp(0, WRAP, 1f))
            row.addView(a.icon(R.drawable.ic_chevron, T.p.muted, 14), lp(a.dp(14), a.dp(14)))
            row.setOnClickListener { a.fx.tap(it); current = r; s.show("sys:report") }
            c.addView(row, lp().m(b = a.dp(6)))
        }
        c.addView(a.text("el historial se guarda cifrado en el teléfono", 9f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(8)))
        return s.scroll(c)
    }

    fun view(id: String): View = when (id) { "run" -> run(); "report" -> report(); else -> hub() }

    // ------------------------------------------------------------------ confirmar y correr
    private fun run(): View {
        val t = ticket ?: return hub()
        val c = s.page("SYS.AUDIT", "監査", "auditoría", "sys")
        if (!running && current == null) {
            c.addView(s.card(24).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(a.icon(R.drawable.ic_check, T.p.primary, 26), lp(a.dp(26), a.dp(26)).m(t = a.dp(4)))
                addView(a.text("firma de apextech válida", 10f, T.p.primary, mono = true, center = true), lp().m(t = a.dp(6)))
                addView(a.text(t.name, 18f, center = true), lp().m(t = a.dp(10)))
                addView(a.text(t.target + (t.supabase?.let { "\n$it" } ?: ""), 10.5f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(4)))
                val mins = ((t.exp * 1000 - System.currentTimeMillis()) / 60_000).coerceAtLeast(0)
                addView(a.text("código vigente ${if (mins > 120) "${mins / 60} h" else "$mins min"} más", 9.5f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(8)))
                addView(a.text("se hacen unos 60 pedidos de solo lectura, como un visitante. no se escribe nada ni se descargan datos.", 11f, center = true).apply { setLineSpacing(a.dp(2).toFloat(), 1f) }, lp().m(t = a.dp(12)))
                addView(a.act("auditar ahora", 1) { start() }, lp(WRAP, WRAP).m(t = a.dp(14), b = a.dp(6)))
            }, lp())
            return s.scroll(c)
        }
        val ring = RingView(a).apply { color = T.p.primary; color2 = T.p.secondary; strokeDp = 6f; ticks = 40; text = "${maxOf(step, 0) * 100 / SysAudit.STEPS.size}%"; sub = "auditando" }
        c.addView(ring, lp(a.dp(150), a.dp(150)).also { it.gravity = Gravity.CENTER_HORIZONTAL })
        c.addView(a.text(t.name, 15f, center = true), lp().m(t = a.dp(10)))
        val list = s.card()
        val rows = SysAudit.STEPS.mapIndexed { i, name ->
            val ic = a.icon(R.drawable.ic_clock, T.p.muted, 14)
            val tv = a.text(name, 12.5f, T.p.muted)
            list.addView(a.hbox(Gravity.CENTER_VERTICAL).apply { setPadding(0, a.dp(6), 0, a.dp(6)); addView(ic, lp(a.dp(14), a.dp(14)).m(r = a.dp(12))); addView(tv, lp(0, WRAP, 1f)) })
            ic to tv
        }
        c.addView(list, lp().m(t = a.dp(14)))
        fun paint(cur: Int) {
            rows.forEachIndexed { i, (ic, tv) ->
                when {
                    i < cur -> { ic.setImageResource(R.drawable.ic_check); ic.setColorFilter(T.p.primary); tv.setTextColor(T.p.text) }
                    i == cur -> { ic.setImageResource(R.drawable.ic_scan); ic.setColorFilter(T.p.accent); tv.setTextColor(T.p.accent) }
                    else -> { ic.setImageResource(R.drawable.ic_clock); ic.setColorFilter(T.p.muted); tv.setTextColor(T.p.muted) }
                }
            }
            ring.text = "${cur * 100 / SysAudit.STEPS.size}%"
            ring.animateTo(cur / SysAudit.STEPS.size.toFloat(), 500)
        }
        paint(maxOf(step, 0))
        onStep = { i -> if (s.sub == "sys:run") paint(i) }
        return s.scroll(c)
    }

    private fun start() {
        val t = ticket ?: return
        if (t.exp * 1000 < System.currentTimeMillis() - 60_000) { a.flash("el código venció: generá uno nuevo", true); return }
        running = true; step = 0
        s.show("sys:run")
        Thread {
            val r = try { SysAudit.run(a.applicationContext, t, a.apps) { i, _ -> step = i; onStep?.invoke(i) } } catch (e: Exception) { null }
            if (r != null) try { SysAudit.save(a, r) } catch (e: Exception) { }
            MAIN.post {
                running = false; ticket = null; onStep = null
                if (r == null) { a.flash("no se pudo completar la auditoría", true); if (s.sub == "sys:run") s.show("sys"); return@post }
                current = r
                a.fx.open(a.window.decorView)
                if (s.sub == "sys:run") s.show("sys:report") else a.flash("> auditoría de ${r.name} lista: nota ${r.grade}")
            }
        }.start()
    }

    // ------------------------------------------------------------------ informe
    private fun report(): View {
        val r = current ?: return hub()
        val c = s.page("SYS.REPORT", "報告", "informe", "sys")
        val col = gradeColor(r.grade)
        c.addView(RingView(a).apply { color = col; strokeDp = 10f; ticks = 30; text = r.grade; sub = "${r.score}/100"; textSizeSp = 40f; post { animateTo(r.score / 100f, 900) } },
            lp(a.dp(150), a.dp(150)).also { it.gravity = Gravity.CENTER_HORIZONTAL })
        c.addView(a.text(r.name, 18f, center = true), lp().m(t = a.dp(10)))
        c.addView(a.text("${r.target}\n${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.at))} · ${r.ms / 1000} s", 10f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(4)))
        val chips = FlowLayout(a)
        for (v in 4 downTo 0) {
            val n = r.count(v); if (n == 0 && v < 3) continue
            chips.addView(a.text("${SysAudit.SEV[v]} $n", 10f, if (n == 0) T.p.muted else sevColor(v), mono = true).apply {
                background = Bg.pill(a, 0, if (n == 0) T.p.line else withAlpha(sevColor(v), 0x99)); setPadding(a.dp(10), a.dp(4), a.dp(10), a.dp(4))
            })
        }
        c.addView(chips, centered().m(t = a.dp(12)))
        if (r.stack.isNotEmpty()) c.addView(a.text(r.stack.joinToString(" · "), 9.5f, T.p.secondary, mono = true, center = true), lp().m(t = a.dp(8)))

        c.addView(s.sectionLabel(if (r.findings.isEmpty()) "sin hallazgos" else "hallazgos · ${r.findings.size}"))
        for (x in r.findings) {
            val k = s.card(18, if (x.sev >= 3) T.p.danger else 0)
            val h = a.hbox(Gravity.CENTER_VERTICAL)
            h.addView(a.tag(SysAudit.SEV[x.sev].uppercase(), sevColor(x.sev)), lp(WRAP, WRAP).m(r = a.dp(8)))
            h.addView(a.text(x.area, 9.5f, T.p.muted, mono = true), lp(0, WRAP, 1f))
            k.addView(h)
            k.addView(a.text(x.title, 13.5f), lp().m(t = a.dp(8)))
            if (x.detail.isNotEmpty()) k.addView(a.text(x.detail, 10.5f, T.p.muted, mono = true).apply { setTextIsSelectable(true) }, lp().m(t = a.dp(4)))
            val fix = a.text("→ " + x.fix, 11f, T.p.primary).apply { setTextIsSelectable(true); visibility = if (x.sev >= 3) View.VISIBLE else View.GONE; setLineSpacing(a.dp(2).toFloat(), 1f) }
            k.addView(fix, lp().m(t = a.dp(8)))
            k.setOnClickListener { fix.visibility = if (fix.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
            c.addView(k, lp().m(b = a.dp(8)))
        }
        if (r.findings.isNotEmpty()) c.addView(a.text("tocá un hallazgo para ver cómo corregirlo", 9f, T.p.muted, mono = true, center = true), lp())

        c.addView(s.sectionLabel("controles superados · ${r.oks.size}"))
        val oks = s.card()
        for (o in r.oks) oks.addView(a.hbox(Gravity.TOP).apply {
            setPadding(0, a.dp(3), 0, a.dp(3))
            addView(a.icon(R.drawable.ic_check, T.p.primary, 12), lp(a.dp(12), a.dp(12)).m(r = a.dp(10), t = a.dp(2)))
            addView(a.text(o, 11.5f), lp(0, WRAP, 1f))
        })
        c.addView(oks, lp())

        val acts = a.hbox(Gravity.CENTER)
        acts.addView(a.act("guardar pdf", 1) { savePdf(r) }, lp(WRAP, WRAP).m(r = a.dp(8)))
        acts.addView(a.act("borrar") {
            a.pin.ask("borrar informe", r.name, onOk = { SysAudit.delete(a, r.at); current = null; s.show("sys") })
        })
        c.addView(acts, lp().m(t = a.dp(16)))
        c.addView(a.text("análisis externo y no invasivo: un informe limpio no garantiza que no haya fallas", 9f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(10)))
        return s.scroll(c)
    }

    private fun savePdf(r: SysAudit.Report) {
        pdfPending = r
        val host = Uri.parse(r.target).host ?: "sistema"
        val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(Date(r.at))
        @Suppress("DEPRECATION")
        a.startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf")
            .putExtra(Intent.EXTRA_TITLE, "auditoria-$host-$day.pdf"), MainActivity.REQ_PDF)
    }

    fun onPdf(uri: Uri) {
        val r = pdfPending ?: return
        pdfPending = null
        BG.execute {
            val ok = try { a.contentResolver.openOutputStream(uri)?.use { SysAudit.pdf(r, it) }; true } catch (e: Exception) { false }
            MAIN.post { a.flash(if (ok) "> informe guardado en pdf" else "no se pudo guardar el pdf", !ok) }
        }
    }

}
