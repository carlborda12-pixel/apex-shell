package com.apextech.shell

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** LAB: herramientas para estudiar y auditar seguridad, dentro del escudo. */
class Lab(private val a: MainActivity, private val s: ShieldPage) {

    private class Tool(val id: String, val icon: Int, val name: String, val sub: String)

    private val tools = listOf(
        Tool("dec", R.drawable.ic_code, "decodificador", "base64 · hex · url · jwt"),
        Tool("hash", R.drawable.ic_hash, "hashes", "md5 · sha · archivos"),
        Tool("tls", R.drawable.ic_cert, "certificados", "tls de un sitio"),
        Tool("headers", R.drawable.ic_shield, "cabeceras http", "nota de la a a la f"),
        Tool("dns", R.drawable.ic_dns, "dns y mail", "spf · dmarc · caa"),
        Tool("subnet", R.drawable.ic_calc, "subredes", "calculadora ipv4"),
        Tool("ports", R.drawable.ic_target, "puertos", "un equipo de tu red"),
        Tool("perms", R.drawable.ic_apk, "permisos", "explorador de apps"),
        Tool("traffic", R.drawable.ic_bars, "tráfico", "datos por app hoy"),
        Tool("trackers", R.drawable.ic_tag, "rastreadores", "airtag · smarttag · tile"),
        Tool("kev", R.drawable.ic_bug, "vulnerabilidades", "explotadas · cisa kev"),
        Tool("ping", R.drawable.ic_wifi, "ping", "¿responde? latencia"),
        Tool("trace", R.drawable.ic_router, "traceroute", "ruta hasta un sitio"),
        Tool("whois", R.drawable.ic_search, "whois", "quién registró un dominio"),
        Tool("speed", R.drawable.ic_bolt, "velocidad", "bajada · subida · ping"),
        Tool("dnschk", R.drawable.ic_dns, "¿dns manipulado?", "redes que te engañan"),
        Tool("apk", R.drawable.ic_apk, "analizar apk", "antes de instalar"),
        Tool("quiz", R.drawable.ic_quiz, "quiz phishing", "entrená el ojo"),
        Tool("cheats", R.drawable.ic_book, "machetes", "puertos · owasp · nmap")
    )

    // ------------------------------------------------------------------ piezas

    private fun field(hint: String, multi: Boolean = false, mono: Boolean = true, initial: String = ""): EditText = EditText(a).apply {
        this.hint = hint; setText(initial); typeface = if (mono) Fonts.mono(a) else Fonts.sans(a); textSize = 13f
        setTextColor(T.p.text); setHintTextColor(T.p.muted)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or (if (multi) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
        if (multi) { minLines = 3; maxLines = 8; gravity = Gravity.TOP } else isSingleLine = true
        background = Bg.pill(a, withAlpha(T.p.primary, 0x08), T.p.lineStrong, 16)
        setPadding(a.dp(14), a.dp(11), a.dp(14), a.dp(11))
    }

    private fun hideKb(v: View) = a.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0)

    private fun lc(l: Int) = when (l) { 2 -> T.p.danger; 1 -> T.p.accent; else -> T.p.primary }

    private fun note(level: Int, text: String): View = a.hbox(Gravity.TOP).apply {
        setPadding(0, a.dp(5), 0, a.dp(5))
        addView(a.icon(if (level == 0) R.drawable.ic_check else if (level == 2) R.drawable.ic_x else R.drawable.ic_warn, lc(level), 14), lp(a.dp(14), a.dp(14)).m(r = a.dp(10), t = a.dp(1)))
        addView(a.text(text, 12f), lp(0, WRAP, 1f))
    }

    private fun kv(k: String, v: String, color: Int = T.p.text): View = a.hbox(Gravity.TOP).apply {
        setPadding(0, a.dp(4), 0, a.dp(4))
        addView(a.text(k, 10.5f, T.p.muted, mono = true), lp(a.dp(110), WRAP))
        addView(a.text(v, 11.5f, color, mono = true).apply { setTextIsSelectable(true) }, lp(0, WRAP, 1f))
    }

    private fun output(title: String, body: String, color: Int = T.p.text): LinearLayout = s.card().apply {
        val h = a.hbox(Gravity.CENTER_VERTICAL)
        h.addView(a.label(title), lp(0, WRAP, 1f))
        h.addView(a.act("copiar") { a.copy(body) })
        addView(h)
        addView(a.text(body, 11.5f, color, mono = true).apply { setTextIsSelectable(true); setLineSpacing(a.dp(2).toFloat(), 1f) }, lp().m(t = a.dp(8)))
    }

    private fun work(out: LinearLayout, msg: String, job: () -> (() -> Unit)) {
        out.removeAllViews()
        out.addView(s.loading().also { (it as LinearLayout).getChildAt(1).let { t -> (t as TextView).text = msg } })
        BG.execute {
            val ui = try { job() } catch (e: Exception) { { out.removeAllViews(); out.addView(note(2, e.message?.take(140) ?: "error de conexión")) } }
            MAIN.post { if (out.isAttachedToWindow) ui() }
        }
    }

    private fun centered(v: View) = lp(WRAP, WRAP).also { it.gravity = Gravity.CENTER_HORIZONTAL }

    private fun blocker(icon: Int, msg: String, btn: String, onClick: () -> Unit): View = s.card(22).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        addView(a.icon(icon, T.p.accent, 28), lp(a.dp(28), a.dp(28)).m(t = a.dp(6)))
        addView(a.text(msg, 12.5f, center = true).apply { setLineSpacing(a.dp(3).toFloat(), 1f) }, lp().m(t = a.dp(12)))
        addView(a.act(btn, 1) { onClick() }, lp(WRAP, WRAP).m(t = a.dp(14), b = a.dp(6)))
    }

    // ------------------------------------------------------------------ grilla

    fun hub(): View {
        val c = s.page("LAB", "研究室", "laboratorio")
        c.addView(a.text("herramientas para estudiar y auditar · todo defensivo", 10f, T.p.muted, mono = true, center = true), lp().m(b = a.dp(10)))
        // academia: la misma ruta de la pc (lecciones, quiz, terminal y laboratorios)
        val ac = a.hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.card(a, 20); setPadding(a.dp(14), a.dp(14), a.dp(12), a.dp(14)) }
        ac.addView(FrameLayout(a).apply {
            background = Bg.circle(a, T.p.primary, T.p.primary)
            addView(a.icon(R.drawable.ic_book, T.p.bg, 20), flp(a.dp(20), a.dp(20), Gravity.CENTER))
        }, lp(a.dp(44), a.dp(44)).m(r = a.dp(12)))
        val acText = a.vbox()
        acText.addView(a.text("academia", 15f))
        acText.addView(a.text("básico · intermedio · avanzado · para cualquiera · quiz y 17 labs", 9.5f, T.p.muted, mono = true))
        ac.addView(acText, lp(0, WRAP, 1f))
        ac.addView(a.icon(R.drawable.ic_chevron, T.p.primary, 16), lp(a.dp(16), a.dp(16)))
        ac.setOnClickListener { a.fx.tap(it); AcademyActivity.open(a) }
        c.addView(ac, lp().m(b = a.dp(10)))
        // concurso SIDE: guía para el examen de conocimientos generales
        val cz = a.hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.card(a, 20); setPadding(a.dp(14), a.dp(14), a.dp(12), a.dp(14)) }
        cz.addView(FrameLayout(a).apply {
            background = Bg.circle(a, T.p.accent, T.p.accent)
            addView(a.icon(R.drawable.ic_shield, T.p.bg, 20), flp(a.dp(20), a.dp(20), Gravity.CENTER))
        }, lp(a.dp(44), a.dp(44)).m(r = a.dp(12)))
        val czText = a.vbox()
        czText.addView(a.text("concurso SIDE", 15f))
        czText.addView(a.text("conocimientos generales · simulacro · errores · fichas · apuntes", 9.5f, T.p.muted, mono = true))
        cz.addView(czText, lp(0, WRAP, 1f))
        cz.addView(a.icon(R.drawable.ic_chevron, T.p.accent, 16), lp(a.dp(16), a.dp(16)))
        cz.setOnClickListener { a.fx.tap(it); AcademyActivity.concurso(a) }
        c.addView(cz, lp().m(b = a.dp(10)))
        tools.chunked(2).forEach { pair ->
            val r = a.hbox()
            pair.forEachIndexed { i, t ->
                val tile = a.hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.card(a, 20); setPadding(a.dp(12), a.dp(11), a.dp(10), a.dp(11)) }
                tile.addView(FrameLayout(a).apply {
                    background = Bg.circle(a, withAlpha(T.p.primary, 0x12), withAlpha(T.p.primary, 0x77))
                    addView(a.icon(t.icon, T.p.primary, 17), flp(a.dp(17), a.dp(17), Gravity.CENTER))
                }, lp(a.dp(36), a.dp(36)).m(r = a.dp(10)))
                val cc = a.vbox()
                cc.addView(a.text(t.name, 12.5f, lines = 1))
                cc.addView(a.text(t.sub, 9.5f, T.p.muted, mono = true, lines = 1))
                tile.addView(cc, lp(0, WRAP, 1f))
                tile.setOnClickListener { a.fx.tap(it); s.show(if (t.id == "apk") "apk" else "lab:" + t.id) }
                r.addView(tile, lp(0, WRAP, 1f).m(l = if (i == 1) a.dp(8) else 0))
            }
            if (pair.size == 1) r.addView(View(a), lp(0, 1, 1f).m(l = a.dp(8)))
            c.addView(r, lp().m(b = a.dp(8)))
        }
        return s.scroll(c)
    }

    fun tool(id: String): View = when (id) {
        "dec" -> decoder(); "hash" -> hashes(); "tls" -> tls(); "headers" -> headers(); "dns" -> dns(); "subnet" -> subnet()
        "ports" -> ports(); "perms" -> perms(); "permapp" -> permApp(); "traffic" -> traffic(); "trackers" -> trackers()
        "kev" -> kev(); "quiz" -> quiz(); "cheats" -> cheats()
        "ping", "trace", "whois", "speed", "dnschk" -> s.guard.netTool(id)
        else -> hub()
    }

    // ------------------------------------------------------------------ decodificador
    private var decIn = ""

    private fun decoder(): View {
        val c = s.page("LAB.DECODE", "復号", "decodificador", "lab")
        val f = field("pegá texto, base64, hex, una url o un jwt", multi = true, initial = decIn)
        c.addView(f, lp())
        val out = a.vbox()
        fun show(r: Codec.Out, title: String) { out.removeAllViews(); out.addView(output(title, r.text, if (r.ok) T.p.text else T.p.danger), lp()) }
        val ops = listOf(
            "base64 →" to { t: String -> show(Codec.b64dec(t), "base64 decodificado") }, "→ base64" to { t: String -> show(Codec.b64enc(t), "base64") },
            "hex →" to { t: String -> show(Codec.hexDec(t), "hex decodificado") }, "→ hex" to { t: String -> show(Codec.hexEnc(t), "hex") },
            "url →" to { t: String -> show(Codec.urlDec(t), "url decodificada") }, "→ url" to { t: String -> show(Codec.urlEnc(t), "url codificada") }
        )
        val g = FlowLayout(a)
        for ((l, fn) in ops) g.addView(a.act(l, 2) { decIn = f.text.toString(); hideKb(f); fn(decIn) })
        g.addView(a.act("jwt", 1) {
            decIn = f.text.toString(); hideKb(f); out.removeAllViews()
            val j = Codec.jwt(decIn)
            if (j == null) { out.addView(note(2, "no es un jwt válido (header.payload.firma)")); return@act }
            val k = s.card(); for ((lv, t) in j.notes) k.addView(note(lv, t)); out.addView(k, lp())
            out.addView(output("header", j.header), lp().m(t = a.dp(8)))
            out.addView(output("payload", j.payload), lp().m(t = a.dp(8)))
        })
        c.addView(g, lp().m(t = a.dp(10)))
        c.addView(out, lp().m(t = a.dp(12)))
        c.addView(a.text("todo se procesa en el teléfono", 9f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(10)))
        return s.scroll(c)
    }

    // ------------------------------------------------------------------ hashes
    private var hashOut: LinearLayout? = null

    private fun hashes(): View {
        val c = s.page("LAB.HASH", "ハッシュ", "hashes", "lab")
        val f = field("texto a hashear", multi = true)
        c.addView(f, lp())
        val out = a.vbox().also { hashOut = it }
        val btns = a.btnRow()
        btns.addView(a.act("hashear texto", 1) {
            hideKb(f); out.removeAllViews()
            val t = f.text.toString()
            out.addView(s.card().apply { for ((alg, h) in Hashes.ofText(t)) addView(kv(alg.lowercase(), h)) }, lp())
        }, lp(WRAP, WRAP).m(r = a.dp(8)))
        btns.addView(a.act("elegir archivo", 2) {
            @Suppress("DEPRECATION")
            a.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), MainActivity.REQ_FILE)
        })
        c.addView(btns, lp().m(t = a.dp(10)))
        c.addView(out, lp().m(t = a.dp(12)))

        c.addView(s.sectionLabel("identificar o comparar"))
        val id = field("pegá un hash")
        val cmp = field("otro hash para comparar (opcional)")
        val res = a.vbox()
        c.addView(id, lp()); c.addView(cmp, lp().m(t = a.dp(8)))
        c.addView(a.act("analizar", 2) {
            hideKb(id); res.removeAllViews()
            val h = id.text.toString().trim(); val o = cmp.text.toString().trim()
            if (h.isEmpty()) return@act
            res.addView(note(if (Hashes.identify(h) == null) 1 else 0, Hashes.identify(h)?.let { "parece $it" } ?: "formato no reconocido"))
            if (o.isNotEmpty()) res.addView(if (h.equals(o, true)) note(0, "coinciden: es el mismo contenido") else note(2, "no coinciden: el contenido es distinto"))
            if (Hashes.identify(h)?.startsWith("md5") == true || Hashes.identify(h) == "sha-1") res.addView(note(1, "md5 y sha-1 están rotos para firmas: usá sha-256"))
        }, centered(c).m(t = a.dp(10)))
        c.addView(res, lp().m(t = a.dp(8)))
        return s.scroll(c)
    }

    /** Vuelve del selector de archivos: la pantalla se rearma al volver, así que se calcula después. */
    fun onFile(uri: Uri) {
        MAIN.post { hashOut?.takeIf { it.isAttachedToWindow }?.let { hashFile(it, uri) } }
    }

    private fun hashFile(out: LinearLayout, uri: Uri) {
        work(out, "calculando…") {
            val (name, list) = Hashes.ofFile(a, uri)
            return@work { out.removeAllViews(); out.addView(s.card().apply { addView(a.text(name, 12.5f)); for ((alg, h) in list) addView(kv(alg.lowercase(), h)) }, lp()) }
        }
    }

    // ------------------------------------------------------------------ certificados
    private fun tls(): View {
        val c = s.page("LAB.TLS", "証明書", "certificados tls", "lab")
        val f = field("dominio, ej: apextech.com.ar")
        c.addView(f, lp())
        val out = a.vbox()
        c.addView(a.act("revisar", 1) {
            hideKb(f); val host = f.text.toString().trim(); if (host.isEmpty()) return@act
            work(out, "conectando…") {
                val r = TlsCheck.check(host)
                return@work {
                    out.removeAllViews()
                    val leaf = r.chain.firstOrNull()
                    val ok = r.trusted && r.hostOk && (leaf?.daysLeft ?: -1) > 0
                    val col = if (!ok) T.p.danger else if ((leaf?.daysLeft ?: 0) < 15) T.p.accent else T.p.primary
                    out.addView(s.ring(if (leaf == null) 0f else (leaf.daysLeft.coerceIn(0, 90) / 90f), col, if (leaf == null) "--" else "${leaf.daysLeft}", "días", 120, 9f), centered(out))
                    out.addView(a.text(if (ok) "certificado válido" else "certificado con problemas", 18f, col, bold = true, center = true), lp().m(t = a.dp(8)))
                    val k = s.card()
                    k.addView(note(if (r.trusted) 0 else 2, if (r.trusted) "cadena confiable para android" else "no confiable: ${r.error}"))
                    k.addView(note(if (r.hostOk) 0 else 2, if (r.hostOk) "el certificado es para ${r.host}" else "el certificado NO corresponde a ${r.host}"))
                    if (leaf != null) k.addView(note(when { leaf.daysLeft < 0 -> 2; leaf.daysLeft < 15 -> 1; else -> 0 }, if (leaf.daysLeft < 0) "vencido" else "vence en ${leaf.daysLeft} días"))
                    k.addView(note(if (r.protocol == "tlsv1.3" || r.protocol == "tlsv1.2") 0 else 2, "protocolo ${r.protocol}"))
                    out.addView(k, lp().m(t = a.dp(12)))
                    r.chain.forEachIndexed { i, cert ->
                        out.addView(s.sectionLabel(if (i == 0) "certificado del sitio" else if (i == r.chain.size - 1) "raíz / intermedio $i" else "intermedio $i"))
                        out.addView(s.card().apply {
                            addView(kv("para", cert.subject)); addView(kv("emisor", cert.issuer))
                            addView(kv("desde", java.text.DateFormat.getDateInstance().format(java.util.Date(cert.from))))
                            addView(kv("hasta", java.text.DateFormat.getDateInstance().format(java.util.Date(cert.to)), if (cert.daysLeft < 15) T.p.accent else T.p.text))
                            addView(kv("clave", cert.key)); addView(kv("firma", cert.sigAlg))
                            if (cert.sans.isNotEmpty()) addView(kv("dominios", cert.sans.take(8).joinToString("\n") + if (cert.sans.size > 8) "\n+${cert.sans.size - 8} más" else ""))
                            addView(kv("sha-256", cert.sha256))
                        }, lp())
                    }
                    out.addView(a.text("cifrado: ${r.cipher}", 9.5f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(10)))
                }
            }
        }, centered(c).m(t = a.dp(10)))
        c.addView(out, lp().m(t = a.dp(14)))
        return s.scroll(c)
    }

    // ------------------------------------------------------------------ cabeceras
    private fun headers(): View {
        val c = s.page("LAB.HTTP", "ヘッダ", "cabeceras de seguridad", "lab")
        val f = field("sitio, ej: apextech.com.ar")
        c.addView(f, lp())
        val out = a.vbox()
        c.addView(a.act("analizar", 1) {
            hideKb(f); val u = f.text.toString().trim(); if (u.isEmpty()) return@act
            work(out, "pidiendo el sitio…") {
                val r = Headers.check(u)
                return@work {
                    out.removeAllViews()
                    val col = when (r.grade) { "A" -> T.p.primary; "B", "C" -> T.p.accent; else -> T.p.danger }
                    out.addView(s.ring(r.score / 100f, col, r.grade, "${r.score}/100", 130, 10f, 30), centered(out))
                    out.addView(a.text(r.url, 10f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(8)))
                    for (rd in r.redirects) out.addView(a.text(rd, 9.5f, T.p.muted, mono = true, center = true), lp())
                    for (it in r.items) {
                        out.addView(s.card(18, if (it.ok == 2) T.p.danger else 0).apply {
                            val h = a.hbox(Gravity.CENTER_VERTICAL)
                            h.addView(a.icon(if (it.ok == 0) R.drawable.ic_check else if (it.ok == 2) R.drawable.ic_x else R.drawable.ic_warn, lc(it.ok), 14), lp(a.dp(14), a.dp(14)).m(r = a.dp(10)))
                            h.addView(a.text(it.name, 12.5f, mono = true), lp(0, WRAP, 1f))
                            addView(h)
                            addView(a.text(it.value ?: "falta", 10.5f, if (it.value == null) lc(it.ok) else T.p.text, mono = true).apply { setTextIsSelectable(true) }, lp().m(t = a.dp(6)))
                            addView(a.text(it.tip, 10f, T.p.muted), lp().m(t = a.dp(4)))
                        }, lp().m(t = a.dp(8)))
                    }
                }
            }
        }, centered(c).m(t = a.dp(10)))
        c.addView(out, lp().m(t = a.dp(14)))
        return s.scroll(c)
    }

    // ------------------------------------------------------------------ dns
    private fun dns(): View {
        val c = s.page("LAB.DNS", "名前", "dns y seguridad del mail", "lab")
        val f = field("dominio, ej: apextech.com.ar")
        c.addView(f, lp())
        val out = a.vbox()
        c.addView(a.act("consultar", 1) {
            hideKb(f); val d = f.text.toString().trim(); if (d.isEmpty()) return@act
            work(out, "consultando dns…") {
                val r = DnsLab.lookup(d)
                return@work {
                    out.removeAllViews()
                    val k = s.card(); k.addView(a.label("análisis")); for ((l, t) in r.checks) k.addView(note(l, t)); out.addView(k, lp())
                    for (type in listOf("A", "AAAA", "CNAME", "MX", "NS", "TXT", "DMARC", "CAA")) {
                        val recs = r.records.filter { it.type == type }
                        if (recs.isEmpty()) continue
                        out.addView(s.sectionLabel(type.lowercase() + " · ${recs.size}"))
                        out.addView(s.card().apply { for (x in recs) addView(kv("ttl ${x.ttl}", x.data)) }, lp())
                    }
                    out.addView(a.text("consulta por dns sobre https (cloudflare)", 9f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(10)))
                }
            }
        }, centered(c).m(t = a.dp(10)))
        c.addView(out, lp().m(t = a.dp(14)))
        return s.scroll(c)
    }

    // ------------------------------------------------------------------ subredes
    private fun subnet(): View {
        val c = s.page("LAB.CIDR", "網", "calculadora de subredes", "lab")
        val mine = NetScan.info(a).let { i -> i.ip?.let { "$it/${i.prefix}" } ?: "" }
        val f = field("ej: 192.168.1.10/24 o 10.0.0.1/255.0.0.0", initial = mine)
        c.addView(f, lp())
        val out = a.vbox()
        fun calc() {
            out.removeAllViews()
            try { val r = Subnet.calc(f.text.toString()); out.addView(s.card().apply { for ((k, v) in r.rows) addView(kv(k, v)) }, lp()) }
            catch (e: Exception) { out.addView(note(2, "formato inválido: usá ip/prefijo")) }
        }
        c.addView(a.act("calcular", 1) { hideKb(f); calc() }, centered(c).m(t = a.dp(10)))
        c.addView(out, lp().m(t = a.dp(12)))
        if (mine.isNotEmpty()) out.post { calc() }
        return s.scroll(c)
    }

    // ------------------------------------------------------------------ puertos
    private fun ports(): View {
        val c = s.page("LAB.PORTS", "港", "puertos de un equipo", "lab")
        val gw = NetScan.info(a).gateway ?: ""
        val f = field("ip de tu red, ej: $gw".trimEnd(' ', ':'), initial = gw)
        c.addView(f, lp())
        c.addView(a.text("solo direcciones privadas: es para auditar tus equipos (router, cámaras, pc)", 9.5f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(6)))
        val out = a.vbox()
        val status = a.text("", 10f, T.p.primary, mono = true, center = true)
        var busy = false
        c.addView(a.act("escanear ${PortScan.SERVICES.size} puertos", 1) { v ->
            hideKb(f); val host = f.text.toString().trim()
            if (busy || host.isEmpty()) return@act
            if (!PortScan.allowed(host)) { a.flash("solo ips privadas de tu red", true); return@act }
            busy = true; out.removeAllViews(); status.text = "escaneando $host…"
            PortScan.scan(host, found = { p ->
                out.addView(s.row(R.drawable.ic_target, "${p.port} · ${p.service}", listOfNotNull(p.banner, p.note.ifEmpty { null }).joinToString(" · ").ifEmpty { "abierto" },
                    lc(p.risk), if (p.risk >= 2) a.tag("RIESGO", T.p.danger) else null), lp().m(b = a.dp(6)))
            }, done = { all ->
                busy = false
                status.text = if (all.isEmpty()) "ningún puerto abierto de la lista (o el equipo no existe)" else "${all.size} abiertos · ${all.count { it.risk >= 2 }} riesgosos"
            })
        }, centered(c).m(t = a.dp(10)))
        c.addView(status, lp().m(t = a.dp(10)))
        c.addView(out, lp().m(t = a.dp(10)))
        return s.scroll(c)
    }

    // ------------------------------------------------------------------ permisos
    private var permApps: List<PermLab.App>? = null
    private var permQuery = ""
    private var permSystem = false
    private var permPkg: String? = null

    private fun perms(): View {
        val c = s.page("LAB.PERMS", "権限", "explorador de permisos", "lab")
        val f = field("buscar app", mono = false, initial = permQuery)
        c.addView(f, lp())
        val sys = a.chip("incluir apps del sistema", permSystem)
        sys.setOnClickListener { permSystem = !permSystem; permQuery = f.text.toString(); s.show("lab:perms") }
        c.addView(sys, centered(c).m(t = a.dp(8)))
        val list = a.vbox()
        c.addView(list, lp().m(t = a.dp(10)))
        fun paint() {
            list.removeAllViews()
            val q = Search.normalize(f.text.toString())
            val all = (permApps ?: return).filter { (permSystem || !it.system) && (q.isEmpty() || Search.normalize(it.label).contains(q) || it.pkg.contains(q)) }
            for (ap in all.take(60)) {
                list.addView(a.hbox(Gravity.CENTER_VERTICAL).apply {
                    background = Bg.press(a, null, 16); setPadding(a.dp(10), a.dp(9), a.dp(10), a.dp(9))
                    val ic = android.widget.ImageView(a); a.appIcon(ap.pkg)?.let { ic.setImageBitmap(it) } ?: ic.setImageResource(R.drawable.ic_apk)
                    addView(ic, lp(a.dp(28), a.dp(28)).m(r = a.dp(12)))
                    val col = a.vbox(); col.addView(a.text(ap.label, 13f, lines = 1)); col.addView(a.text(ap.pkg, 9.5f, T.p.muted, mono = true, lines = 1))
                    addView(col, lp(0, WRAP, 1f))
                    addView(a.icon(R.drawable.ic_chevron, T.p.muted, 14), lp(a.dp(14), a.dp(14)))
                    setOnClickListener { a.fx.tap(it); permQuery = f.text.toString(); permPkg = ap.pkg; s.show("lab:permapp") }
                }, lp())
            }
            if (all.size > 60) list.addView(a.text("+${all.size - 60} más · escribí para filtrar", 10f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(8)))
        }
        f.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}
            override fun onTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}
            override fun afterTextChanged(p0: android.text.Editable?) { paint() }
        })
        if (permApps == null) {
            list.addView(s.loading())
            BG.execute { val l = PermLab.apps(a); MAIN.post { permApps = l; if (s.sub == "lab:perms") paint() } }
        } else paint()
        return s.scroll(c)
    }

    private fun permApp(): View {
        val pkg = permPkg ?: return perms()
        val c = s.page("LAB.PERMS", "権限", "detalle de la app", "lab:perms")
        val out = a.vbox()
        c.addView(out, lp())
        work(out, "leyendo la app…") {
            val d = PermLab.detail(a, pkg)
            return@work {
                out.removeAllViews()
                val head = a.vbox(Gravity.CENTER_HORIZONTAL)
                val ic = android.widget.ImageView(a); a.appIcon(pkg)?.let { ic.setImageBitmap(it) } ?: ic.setImageResource(R.drawable.ic_apk)
                head.addView(ic, lp(a.dp(48), a.dp(48)))
                head.addView(a.text(d.label, 17f, center = true), lp().m(t = a.dp(8)))
                head.addView(a.text("${d.pkg}\nv${d.version}", 10f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(4)))
                out.addView(head, lp())
                if (d.flags.isNotEmpty()) out.addView(s.card().apply { for ((l, t) in d.flags) addView(note(l, t)) }, lp().m(t = a.dp(12)))
                out.addView(s.card().apply {
                    addView(kv("android min", PermLab.sdkName(d.minSdk))); addView(kv("apunta a", "android ${PermLab.sdkName(d.targetSdk)} (sdk ${d.targetSdk})"))
                    addView(kv("instalada por", d.installer ?: "archivo apk / adb", if (d.installer == null) T.p.accent else T.p.text))
                    addView(kv("instalada", java.text.DateFormat.getDateInstance().format(java.util.Date(d.firstInstall))))
                    addView(kv("actualizada", java.text.DateFormat.getDateInstance().format(java.util.Date(d.lastUpdate))))
                    d.certSubject?.let { addView(kv("firma", Regex("CN=([^,]+)").find(it)?.groupValues?.get(1) ?: it, if (d.debugCert) T.p.danger else T.p.text)) }
                    d.certSha256?.let { addView(kv("sha-256", it)) }
                }, lp().m(t = a.dp(10)))
                val granted = d.perms.filter { it.granted }
                out.addView(s.sectionLabel("permisos · ${granted.size} concedidos de ${d.perms.size}"))
                out.addView(s.card().apply {
                    if (d.perms.isEmpty()) addView(a.text("no pide permisos", 11f, T.p.muted, mono = true))
                    for (p in d.perms) {
                        val col = when { (p.dangerous || p.special) && p.granted -> T.p.accent; p.granted -> T.p.primary; else -> T.p.muted }
                        addView(a.hbox(Gravity.CENTER_VERTICAL).apply {
                            setPadding(0, a.dp(4), 0, a.dp(4))
                            addView(a.text(if (p.granted) "●" else "○", 10f, col, mono = true), lp(a.dp(16), WRAP))
                            addView(a.text(p.short, 11.5f, if (p.granted) T.p.text else T.p.muted, mono = true), lp(0, WRAP, 1f))
                            if (p.dangerous || p.special) addView(a.tag(if (p.special) "ESPECIAL" else "SENSIBLE", col))
                        })
                    }
                }, lp())
                if (d.exported.isNotEmpty()) {
                    out.addView(s.sectionLabel("componentes exportados sin permiso · ${d.exported.size}"))
                    out.addView(s.card().apply { for ((k, v) in d.exported.take(25)) addView(kv(k, v)) }, lp())
                    out.addView(a.text("otras apps pueden abrirlos o mandarles datos: no siempre es un problema, pero es por donde se buscan fallas", 9.5f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(6)))
                }
                out.addView(a.act("abrir en ajustes", 2) { a.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))) }, centered(out).m(t = a.dp(14)))
            }
        }
        return s.scroll(c)
    }

    // ------------------------------------------------------------------ tráfico
    private fun traffic(): View {
        val c = s.page("LAB.TRAFFIC", "通信", "tráfico por app · hoy", "lab")
        if (!Traffic.granted(a)) {
            c.addView(blocker(R.drawable.ic_bars, "Para ver cuántos datos usa cada app, Android pide activar \"acceso al uso\" para Apex Shell.", "activar acceso") {
                a.open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }, lp())
            return s.scroll(c)
        }
        val out = a.vbox()
        c.addView(out, lp())
        work(out, "sumando el tráfico…") {
            val list = Traffic.today(a)
            return@work {
                out.removeAllViews()
                val total = list.sumOf { it.total }.coerceAtLeast(1)
                val bg = list.sumOf { it.bg }
                out.addView(s.card().apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    addView(a.text(SysStats.fmtBytes(total), 24f, T.p.primary, bold = true, center = true))
                    addView(a.text("usados hoy · ${SysStats.fmtBytes(bg)} en segundo plano", 10f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(4)))
                }, lp())
                val max = list.firstOrNull()?.total?.coerceAtLeast(1) ?: 1
                for (u in list.take(30)) {
                    val suspicious = u.bgTx > 20L * 1048576 || (u.bg > 50L * 1048576 && u.bg * 10 > u.total * 6)
                    val col = if (suspicious) T.p.accent else T.p.primary
                    out.addView(s.card(18, if (suspicious) T.p.accent else 0).apply {
                        val h = a.hbox(Gravity.CENTER_VERTICAL)
                        h.addView(a.text(u.label, 12.5f, lines = 1), lp(0, WRAP, 1f))
                        h.addView(a.text(SysStats.fmtBytes(u.total), 11f, col, mono = true))
                        addView(h)
                        val ratio = (u.total.toFloat() / max).coerceIn(0.02f, 1f)
                        addView(a.hbox().apply {
                            background = Bg.pill(a, T.p.line)
                            addView(View(a).apply { background = Bg.pill(a, col) }, lp(0, MATCH, ratio))
                            addView(View(a), lp(0, MATCH, 1f - ratio + 0.0001f))
                        }, lp(MATCH, a.dp(4)).m(t = a.dp(6)))
                        addView(a.text("↓ ${SysStats.fmtBytes(u.rx)}  ↑ ${SysStats.fmtBytes(u.tx)}  · 2º plano ${SysStats.fmtBytes(u.bg)}" + if (suspicious) "\nsube muchos datos en segundo plano" else "", 9.5f, if (suspicious) T.p.accent else T.p.muted, mono = true), lp().m(t = a.dp(6)))
                        if (u.pkg != null) setOnClickListener { permPkg = u.pkg; s.show("lab:permapp") }
                    }, lp().m(t = a.dp(8)))
                }
                out.addView(a.text("incluye wifi y datos móviles desde las 00:00 · tocá una app para ver sus permisos", 9f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(10)))
            }
        }
        return s.scroll(c)
    }

    // ------------------------------------------------------------------ rastreadores
    private var trScanning = false

    private fun trackers(): View {
        val c = s.page("LAB.TAGS", "追跡", "detector de rastreadores", "lab")
        when (Trackers.blocker(a)) {
            "permiso" -> { c.addView(blocker(R.drawable.ic_bt, "Para buscar rastreadores Android pide permiso de dispositivos cercanos y ubicación. Nada sale del teléfono.", "dar permiso") {
                a.requestPermissions(Trackers.perms(), MainActivity.REQ_BT) }, lp()); return s.scroll(c) }
            "ubicacion" -> { c.addView(blocker(R.drawable.ic_pin, "Prendé la ubicación: Android la exige para escanear bluetooth.", "abrir ubicación") {
                a.open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }, lp()); return s.scroll(c) }
            "bt" -> { c.addView(blocker(R.drawable.ic_bt, "Prendé el bluetooth para buscar rastreadores cerca.", "abrir bluetooth") {
                a.open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }, lp()); return s.scroll(c) }
            "sin" -> { c.addView(note(2, "este equipo no tiene bluetooth")); return s.scroll(c) }
        }
        val radar = RadarView(a)
        val rf = FrameLayout(a); rf.addView(radar, flp(a.dp(240), a.dp(240), Gravity.CENTER))
        c.addView(rf, lp(MATCH, a.dp(250)))
        val status = a.text("", 10f, T.p.primary, mono = true, center = true)
        c.addView(status, lp())
        val list = a.vbox()
        fun paint(all: List<Trackers.T>) {
            list.removeAllViews(); radar.clearBlips()
            val follow = all.count { it.following }
            status.text = when { all.isEmpty() -> "no hay rastreadores cerca"; follow > 0 -> "⚠ $follow te podría estar siguiendo"; else -> "${all.size} rastreadores cerca · ninguno te sigue" }
            status.setTextColor(if (follow > 0) T.p.danger else T.p.primary)
            for (t in all) {
                radar.addBlip(t.key, R.drawable.ic_tag, t.following)
                list.addView(s.row(R.drawable.ic_tag, t.kind, "${t.distance} · ${t.rssi} dbm\nvisto ${t.seen} ${if (t.seen == 1) "vez" else "veces"} en ${t.minutes} min",
                    if (t.following) T.p.danger else T.p.primary, if (t.following) a.tag("TE SIGUE", T.p.danger) else null), lp().m(b = a.dp(6)))
            }
        }
        val btn = a.act("escanear 15 s", 1)
        btn.setOnClickListener {
            if (trScanning) return@setOnClickListener
            trScanning = true; radar.scanning(true); btn.text = "escaneando…"; status.text = "buscando airtags, smarttags, tile, chipolo…"
            Trackers.scan(a, a.prefs) { all -> trScanning = false; if (s.sub == "lab:trackers") { radar.scanning(false); btn.text = "escanear de nuevo"; paint(all) } }
        }
        c.addView(btn, centered(c).m(t = a.dp(10)))
        c.addView(list, lp().m(t = a.dp(12)))
        c.addView(s.card().apply {
            addView(a.label("cómo usarlo"))
            addView(a.text("Escaneá varias veces durante 10 a 15 minutos, y mejor en lugares distintos. Si el mismo tag aparece siempre, alguien puede haberlo escondido en tus cosas o en el auto.\n\nSi lo encontrás: buscalo con la distancia que marca, sacale la pila y, si sospechás seguimiento, hacé la denuncia y llevalo.", 11.5f).apply { setLineSpacing(a.dp(3).toFloat(), 1f) }, lp().m(t = a.dp(8)))
        }, lp().m(t = a.dp(12)))
        c.addView(a.act("borrar historial", 0) { Trackers.clear(a.prefs); s.show("lab:trackers") }, centered(c).m(t = a.dp(10)))
        val prev = Trackers.history(a.prefs)
        if (prev.isNotEmpty()) radar.post { paint(prev) } else status.text = "tocá escanear"
        return s.scroll(c)
    }

    // ------------------------------------------------------------------ vulnerabilidades
    private var kevFilter = "mias"
    private var kevData: Pair<Int, List<Kev.V>>? = null

    private fun kev(): View {
        val c = s.page("LAB.KEV", "脆弱性", "vulnerabilidades explotadas", "lab")
        c.addView(a.text("catálogo de cisa (ee.uu.) de fallas que ya se están usando en ataques reales", 10f, T.p.muted, mono = true, center = true), lp())
        val chips = a.btnRow()
        for ((k, l) in listOf("mias" to "te afectan", "nuevas" to "últimas", "ransom" to "ransomware")) {
            chips.addView(a.chip(l, kevFilter == k) { kevFilter = k; s.show("lab:kev") }, lp(WRAP, WRAP).m(l = a.dp(3), r = a.dp(3)))
        }
        c.addView(chips, lp().m(t = a.dp(10), b = a.dp(10)))
        val out = a.vbox()
        c.addView(out, lp())
        var loader: (Boolean) -> Unit = {}
        fun paint(d: Pair<Int, List<Kev.V>>) {
            out.removeAllViews()
            val list = when (kevFilter) {
                "mias" -> d.second.filter { it.match != null }.take(40)
                "ransom" -> d.second.filter { it.ransomware }.take(40)
                else -> d.second.take(40)
            }
            out.addView(a.text("${d.first} vulnerabilidades en el catálogo · parche de tu teléfono: ${android.os.Build.VERSION.SECURITY_PATCH}", 9.5f, T.p.muted, mono = true, center = true), lp().m(b = a.dp(8)))
            if (list.isEmpty()) out.addView(note(0, if (kevFilter == "mias") "ninguna coincide con tus apps o tu teléfono" else "sin resultados"))
            for (v in list) out.addView(s.card(18, if (v.match != null) T.p.accent else 0).apply {
                val h = a.hbox(Gravity.CENTER_VERTICAL)
                h.addView(a.text(v.cve, 11f, T.p.primary, mono = true), lp(0, WRAP, 1f))
                if (v.ransomware) h.addView(a.tag("RANSOMWARE", T.p.danger), lp(WRAP, WRAP).m(r = a.dp(6)))
                h.addView(a.text(v.added, 9.5f, T.p.muted, mono = true))
                addView(h)
                addView(a.text("${v.vendor} · ${v.product}", 13f), lp().m(t = a.dp(6)))
                addView(a.text(v.name, 10.5f, T.p.muted), lp().m(t = a.dp(2)))
                v.match?.let { addView(a.text("→ $it", 10.5f, T.p.accent, mono = true), lp().m(t = a.dp(6))) }
                setOnClickListener {
                    a.sheet.custom(v.cve, a.vbox().apply {
                        addView(a.text("${v.vendor} · ${v.product}", 14f))
                        addView(a.text(v.desc, 12f, T.p.text).apply { setLineSpacing(a.dp(2).toFloat(), 1f) }, lp().m(t = a.dp(10)))
                        addView(a.label("qué hacer"), lp().m(t = a.dp(12)))
                        addView(a.text(v.action, 11.5f, T.p.muted), lp().m(t = a.dp(4)))
                        addView(a.act("ver en nvd", 2) { a.open(Intent(Intent.ACTION_VIEW, Uri.parse("https://nvd.nist.gov/vuln/detail/${v.cve}"))) }, lp(WRAP, WRAP).m(t = a.dp(12)))
                    })
                }
            }, lp().m(b = a.dp(8)))
            out.addView(a.act("actualizar catálogo", 0) { kevData = null; loader(true) }, centered(out).m(t = a.dp(6)))
        }
        fun load(force: Boolean) {
            work(out, "descargando el catálogo…") {
                val d = Kev.load(a, force, a.apps)
                return@work { kevData = d; paint(d) }
            }
        }
        loader = ::load
        kevData?.let { paint(it) } ?: load(false)
        return s.scroll(c)
    }

    // ------------------------------------------------------------------ quiz
    private var qOrder = PhishQuiz.ALL.indices.shuffled()
    private var qIdx = 0
    private var qScore = 0

    private fun quiz(): View {
        val c = s.page("LAB.QUIZ", "訓練", "quiz de phishing", "lab")
        if (qIdx >= qOrder.size) {
            val pct = qScore * 100 / qOrder.size
            val col = if (pct >= 80) T.p.primary else if (pct >= 50) T.p.accent else T.p.danger
            c.addView(s.ring(pct / 100f, col, "$qScore/${qOrder.size}", "aciertos", 140, 10f, 24), centered(c).m(t = a.dp(16)))
            c.addView(a.text(when { pct >= 90 -> "ojo de netrunner"; pct >= 70 -> "muy bien"; pct >= 50 -> "vas bien, seguí practicando"; else -> "cuidado: repasá las explicaciones" }, 18f, col, bold = true, center = true), lp().m(t = a.dp(12)))
            c.addView(a.act("jugar de nuevo", 1) { qOrder = PhishQuiz.ALL.indices.shuffled(); qIdx = 0; qScore = 0; s.show("lab:quiz") }, centered(c).m(t = a.dp(16)))
            return s.scroll(c)
        }
        val q = PhishQuiz.ALL[qOrder[qIdx]]
        c.addView(a.text("${qIdx + 1} de ${qOrder.size} · ${qScore} aciertos", 10f, T.p.muted, mono = true, center = true), lp())
        c.addView(s.card(22).apply {
            val h = a.hbox(Gravity.CENTER_VERTICAL)
            h.addView(a.tag(q.channel.uppercase(), T.p.secondary), lp(WRAP, WRAP).m(r = a.dp(8)))
            h.addView(a.text(q.from, 11f, T.p.muted, mono = true, lines = 1), lp(0, WRAP, 1f))
            addView(h)
            addView(a.text(q.body, 14f).apply { setLineSpacing(a.dp(3).toFloat(), 1f) }, lp().m(t = a.dp(12)))
        }, lp().m(t = a.dp(10)))
        val res = a.vbox()
        val btns = a.btnRow()
        fun answer(saysScam: Boolean) {
            btns.visibility = View.GONE
            val right = saysScam == q.scam
            if (right) { qScore++; a.fx.tap(res) } else a.fx.deny(res)
            res.addView(s.card(22, if (right) 0 else T.p.danger).apply {
                addView(a.text(if (right) "¡bien!" else "no", 18f, if (right) T.p.primary else T.p.danger, bold = true))
                addView(a.text(if (q.scam) "es una estafa" else "es real", 12f, T.p.muted, mono = true), lp().m(t = a.dp(2)))
                addView(a.text(q.why, 12.5f).apply { setLineSpacing(a.dp(3).toFloat(), 1f) }, lp().m(t = a.dp(10)))
            }, lp())
            res.addView(a.act(if (qIdx + 1 < qOrder.size) "siguiente →" else "ver resultado", 1) { qIdx++; s.show("lab:quiz") }, centered(res).m(t = a.dp(12)))
        }
        btns.addView(a.act("es estafa", 1, T.p.danger) { answer(true) }, lp(WRAP, WRAP).m(r = a.dp(10)))
        btns.addView(a.act("es real", 1) { answer(false) })
        c.addView(btns, lp().m(t = a.dp(16)))
        c.addView(res, lp().m(t = a.dp(12)))
        return s.scroll(c)
    }

    // ------------------------------------------------------------------ machetes
    private fun cheats(): View {
        val c = s.page("LAB.CHEATS", "早見", "machetes", "lab")
        for (sh in Cheats.ALL) {
            c.addView(s.card().apply {
                val h = a.hbox(Gravity.CENTER_VERTICAL)
                h.addView(a.text(sh.title, 14f), lp(0, WRAP, 1f))
                h.addView(a.act("a la bóveda", 2) {
                    val all = Vault.loadNotes(a)
                    all += Vault.Note(System.currentTimeMillis(), "machete · ${sh.title}", sh.rows.joinToString("\n") { "${it.first}  —  ${it.second}" }, System.currentTimeMillis())
                    Vault.saveNotes(a, all); a.flash("> guardado cifrado en la bóveda")
                })
                addView(h)
                for ((k, v) in sh.rows) addView(a.vbox().apply {
                    setPadding(0, a.dp(6), 0, a.dp(6))
                    addView(a.text(k, 11.5f, T.p.primary, mono = true).apply { setTextIsSelectable(true) })
                    addView(a.text(v, 11f, T.p.muted), lp().m(t = a.dp(2)))
                }, lp())
            }, lp().m(b = a.dp(10)))
        }
        c.addView(a.text("nmap y los escaneos de puertos: solo en tus equipos o con permiso por escrito", 9.5f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(4)))
        return s.scroll(c)
    }
}
