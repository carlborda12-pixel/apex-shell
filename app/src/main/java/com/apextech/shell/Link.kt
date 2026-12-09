package com.apextech.shell

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cliente de la vinculación con Apex Deck (PC). Habla por la red local con un socket directo
 * (sin http del sistema) y todo va cifrado con la clave del QR (ver LinkCrypto).
 */
object Link {
    data class Pc(val host: String, val port: Int, val key: String, val name: String)

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("apex_link", Context.MODE_PRIVATE)

    fun get(ctx: Context): Pc? {
        val s = sp(ctx)
        val h = s.getString("h", null) ?: return null
        return Pc(h, s.getInt("p", 47321), s.getString("k", "") ?: "", s.getString("n", "pc") ?: "pc")
    }

    fun forget(ctx: Context) = sp(ctx).edit().clear().apply()

    private fun isPrivate(h: String): Boolean {
        val p = h.split(".").mapNotNull { it.toIntOrNull() }
        if (p.size != 4 || p.any { it !in 0..255 }) return false
        return p[0] == 10 || (p[0] == 192 && p[1] == 168) || (p[0] == 172 && p[1] in 16..31)
    }

    /** apexdeck://pair?h=192.168.1.34&p=47321&k=…&n=PC */
    fun parse(raw: String): Pc? {
        val u = Uri.parse(raw.trim())
        if (u.scheme != "apexdeck" || u.host != "pair") return null
        val h = u.getQueryParameter("h") ?: return null
        val k = u.getQueryParameter("k") ?: return null
        if (!isPrivate(h)) return null
        try { LinkCrypto.key(k) } catch (e: Exception) { return null }
        return Pc(h, u.getQueryParameter("p")?.toIntOrNull() ?: 47321, k, (u.getQueryParameter("n") ?: "pc").take(40))
    }

    fun save(ctx: Context, pc: Pc) = sp(ctx).edit().putString("h", pc.host).putInt("p", pc.port).putString("k", pc.key).putString("n", pc.name).apply()

    /** Pedido a la PC. Bloqueante: llamar fuera del hilo principal. */
    fun call(pc: Pc, cmd: String, args: JSONObject = JSONObject(), timeoutMs: Int = 6000): JSONObject {
        val key = LinkCrypto.key(pc.key)
        val msg = JSONObject().put("t", System.currentTimeMillis()).put("c", cmd).put("a", args).put("d", "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(40))
        val body = LinkCrypto.seal(key, msg.toString()).toByteArray()
        Socket().use { s ->
            s.connect(InetSocketAddress(pc.host, pc.port), 4000)
            s.soTimeout = timeoutMs
            val out = s.getOutputStream()
            out.write("POST /apex HTTP/1.1\r\nHost: ${pc.host}\r\nContent-Type: text/plain\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
            out.write(body); out.flush()
            val resp = s.getInputStream().readBytes().toString(Charsets.UTF_8)
            val i = resp.indexOf("\r\n\r\n")
            val status = resp.substringBefore("\r\n")
            if (!status.contains(" 200")) throw IllegalStateException(if (status.contains("403")) "la pc rechazó el pedido: volvé a escanear el qr" else "la pc respondió mal")
            return JSONObject(LinkCrypto.open(key, if (i >= 0) resp.substring(i + 4) else ""))
        }
    }

    /** Igual que call pero en segundo plano, con el resultado en el hilo principal. */
    fun async(ctx: Context, cmd: String, args: JSONObject = JSONObject(), timeoutMs: Int = 6000, done: (JSONObject?, String?) -> Unit) {
        val pc = get(ctx) ?: return done(null, "no hay ninguna pc vinculada")
        BG.execute {
            val r = try {
                val j = call(pc, cmd, args, timeoutMs)
                if (j.optBoolean("ok")) Pair(j, null) else Pair(null, j.optString("e", "error"))
            } catch (e: Exception) {
                Pair(null, when (e) {
                    is java.net.ConnectException, is java.net.SocketTimeoutException, is java.net.NoRouteToHostException -> "no se encontró la pc: ¿está prendida, con apex deck abierto y en la misma wifi?"
                    else -> e.message ?: "error"
                })
            }
            MAIN.post { done(r.first, r.second) }
        }
    }
}

/** Sección "pc vinculada" del escudo. */
class LinkUi(private val a: MainActivity, private val s: ShieldPage) {
    private var status: JSONObject? = null
    private var online: Boolean? = null
    private var inbox = JSONArray()
    private val dm = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())

    private fun field(hint: String): EditText = EditText(a).apply {
        this.hint = hint; typeface = Fonts.mono(a); textSize = 13f
        setTextColor(T.p.text); setHintTextColor(T.p.muted); maxLines = 4
        background = Bg.pill(a, withAlpha(T.p.primary, 0x08), T.p.lineStrong, 16); setPadding(a.dp(14), a.dp(11), a.dp(14), a.dp(11))
    }

    private fun hideKb(v: View) = a.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0)

    fun tileState(): Pair<String, Int> {
        val pc = Link.get(a) ?: return "escaneá el qr de apex deck" to 0
        return pc.name.lowercase() to 0
    }

    /** Llega un qr apexdeck://pair (desde el escáner de apex o la cámara). */
    fun pairFrom(raw: String) {
        val pc = Link.parse(raw) ?: return a.flash("ese qr no es de apex deck o no es de tu red local", true)
        a.flash("conectando con ${pc.name.lowercase()}…")
        BG.execute {
            val err = try { val j = Link.call(pc, "hello"); if (j.optBoolean("ok")) null else j.optString("e") } catch (e: Exception) { e.message ?: "no se pudo conectar" }
            MAIN.post {
                if (err != null) { a.flash("no se pudo vincular: $err", true); return@post }
                Link.save(a, pc); online = true
                a.flash("vinculado con ${pc.name.lowercase()}")
                a.go("escudo"); s.show("pc")
            }
        }
    }

    fun refresh() {
        Link.async(a, "status") { j, e ->
            online = j != null; status = j?.optJSONObject("r")
            if (e != null && Link.get(a) != null) a.flash(e, true)
            Link.async(a, "inbox") { k, _ -> k?.optJSONArray("r")?.let { if (it.length() > 0) inbox = it }; if (s.sub == "pc") s.show("pc") }
        }
    }

    fun view(): View {
        val c = s.page("PC.LINK", "連携", "pc vinculada")
        val pc = Link.get(a)
        if (pc == null) {
            c.addView(s.card(24).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(a.icon(R.drawable.ic_lap, T.p.primary, 34), lp(a.dp(34), a.dp(34)).m(t = a.dp(6)))
                addView(a.text("en la pc: apex deck → ajustes → vincular celular", 13f, center = true), lp().m(t = a.dp(10)))
                addView(a.text("después escaneá el qr que aparece. tienen que estar en la misma wifi.", 11f, T.p.muted, center = true), lp().m(t = a.dp(6)))
                addView(a.act("escanear qr de la pc", 1) { QrScan.scan(a, onResult = { pairFrom(it) }, onError = { a.flash(it, true) }) }, lp(WRAP, WRAP).m(t = a.dp(14)).also { it.gravity = Gravity.CENTER_HORIZONTAL })
            }, lp().m(t = a.dp(8)))
            return ScrollView(a).apply { addView(c) }
        }
        if (online == null) { online = false; refresh() }
        val st = status
        // cabecera
        c.addView(s.card(24).apply {
            val r = a.hbox(Gravity.CENTER_VERTICAL)
            r.addView(a.icon(R.drawable.ic_lap, if (online == true) T.p.primary else T.p.muted, 28), lp(a.dp(28), a.dp(28)).m(r = a.dp(12)))
            val col = a.vbox()
            col.addView(a.text(pc.name.lowercase(), 16f, bold = true))
            col.addView(a.text(if (online == true) "conectada · ${pc.host}" else "sin conexión · ${pc.host}", 10.5f, if (online == true) T.p.primary else T.p.muted, mono = true))
            if (st != null) {
                val sh = st.optJSONObject("shield")
                val bat = st.optInt("battery", -1)
                col.addView(a.text(listOfNotNull(sh?.let { "escudo ${it.optInt("score")}/100" }, if (bat >= 0) "batería $bat%${if (st.optBoolean("ac")) " ⚡" else ""}" else null).joinToString(" · "), 10.5f, T.p.muted, mono = true))
            }
            r.addView(col, lp(0, WRAP, 1f))
            r.addView(a.act("actualizar", 2) { refresh() })
            addView(r, lp())
        }, lp().m(t = a.dp(8)))

        // mandar algo a la pc
        c.addView(s.sectionLabel("mandar a la pc"))
        val f = field("pegá un link o escribí un texto")
        c.addView(f, lp())
        val br = a.btnRow()
        fun send(cmd: String, args: JSONObject, ok: String) { hideKb(f); Link.async(a, cmd, args) { _, e -> if (e != null) a.flash(e, true) else { a.flash(ok); f.setText("") } } }
        br.addView(a.act("abrir en la pc", 1) {
            val t = f.text.toString().trim()
            if (!t.startsWith("http://") && !t.startsWith("https://")) a.flash("para abrir tiene que ser un link http o https", true)
            else send("open", JSONObject().put("url", t), "abierto en la pc")
        })
        br.addView(a.act("copiar en la pc", 2) { val t = f.text.toString(); if (t.isNotBlank()) send("clip_set", JSONObject().put("text", t), "copiado en la pc") })
        br.addView(a.act("aviso en la pc", 0) { val t = f.text.toString(); if (t.isNotBlank()) send("notify", JSONObject().put("title", "mensaje del celular").put("text", t), "aviso enviado") })
        c.addView(br, lp().m(t = a.dp(8)))

        // acciones
        c.addView(s.sectionLabel("acciones"))
        val ar = a.btnRow()
        ar.addView(a.act("traer portapapeles", 2) {
            Link.async(a, "clip_get") { j, e ->
                if (e != null) return@async a.flash(e, true)
                val t = j?.optString("r").orEmpty()
                if (t.isBlank()) a.flash("el portapapeles de la pc está vacío") else {
                    a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("pc", t)); a.flash("copiado del portapapeles de la pc")
                }
            }
        })
        ar.addView(a.act("bloquear pc", 2, T.p.accent) { Link.async(a, "lock") { _, e -> a.flash(e ?: "pc bloqueada", e != null) } })
        ar.addView(a.act("compartir archivo", 0) { a.flash("desde cualquier app: compartir → apex shell → se manda a la pc") })
        c.addView(ar, lp())

        // lo que mandó la pc
        if (inbox.length() > 0) {
            c.addView(s.sectionLabel("desde la pc · ${inbox.length()}"))
            for (i in 0 until inbox.length()) {
                val it = inbox.getJSONObject(i)
                val v = it.optString("value"); val isLink = it.optString("kind") == "link"
                c.addView(s.row(if (isLink) R.drawable.ic_link else R.drawable.ic_note, v.take(60), dm.format(Date(it.optLong("at"))), T.p.primary,
                    a.act(if (isLink) "abrir" else "copiar", 2) {
                        if (isLink) s.openLink(v) else { a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("pc", v)); a.flash("copiado") }
                    }), lp().m(b = a.dp(6)))
            }
        }

        // estado de mis sistemas y avisos de la pc
        val sites = st?.optJSONArray("sites")
        if (sites != null && sites.length() > 0) {
            c.addView(s.sectionLabel("mis sistemas"))
            for (i in 0 until sites.length()) {
                val x = sites.getJSONObject(i)
                val up = x.opt("up") as? Boolean
                val col = when (up) { true -> T.p.primary; false -> T.p.danger; else -> T.p.muted }
                c.addView(s.row(R.drawable.ic_globe, x.optString("name"), when (up) { true -> "en línea · ${x.optInt("ms")} ms"; false -> "caído"; else -> "sin revisar" }, col), lp().m(b = a.dp(6)))
            }
        }
        val notes = st?.optJSONArray("notices")
        if (notes != null && notes.length() > 0) {
            c.addView(s.sectionLabel("avisos de la pc"))
            for (i in 0 until minOf(notes.length(), 8)) {
                val n = notes.getJSONObject(i)
                c.addView(s.row(R.drawable.ic_bell, n.optString("title").ifBlank { n.optString("app") }, "${n.optString("app")} · ${dm.format(Date(n.optLong("at")))} · ${n.optString("text")}", T.p.primary), lp().m(b = a.dp(6)))
            }
        }

        c.addView(a.btnRow().apply {
            addView(a.act("volver a escanear", 0) { QrScan.scan(a, onResult = { pairFrom(it) }, onError = { a.flash(it, true) }) })
            addView(a.act("desvincular", 2, T.p.danger) { Link.forget(a); status = null; online = null; inbox = JSONArray(); s.show("pc") })
        }, lp().m(t = a.dp(16), b = a.dp(24)))
        return ScrollView(a).apply { addView(c) }
    }

    /** Algo compartido desde otra app (texto, link o archivo) → a la pc. */
    fun share(i: Intent): Boolean {
        if (i.action != Intent.ACTION_SEND) return false
        if (Link.get(a) == null) { a.flash("primero vinculá la pc: escudo → pc vinculada", true); a.go("escudo"); s.show("pc"); return true }
        val text = i.getStringExtra(Intent.EXTRA_TEXT)
        @Suppress("DEPRECATION") val stream = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        if (stream != null) {
            BG.execute {
                val r = try {
                    val name = a.contentResolver.query(stream, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur -> if (cur.moveToFirst()) cur.getString(0) else null } ?: "archivo"
                    val bytes = a.contentResolver.openInputStream(stream)?.use { inp -> inp.readBytes() } ?: throw IllegalStateException("no se pudo leer")
                    if (bytes.size > 15 * 1024 * 1024) throw IllegalStateException("el archivo pasa los 15 mb")
                    val pc = Link.get(a)!!
                    val j = Link.call(pc, "file", JSONObject().put("name", name).put("b64", java.util.Base64.getEncoder().encodeToString(bytes)), 60000)
                    if (j.optBoolean("ok")) null else j.optString("e")
                } catch (e: Exception) { e.message ?: "error" }
                MAIN.post { a.flash(r ?: "archivo enviado a la pc (descargas → desde el celular)", r != null) }
            }
            a.flash("enviando a la pc…")
            return true
        }
        if (!text.isNullOrBlank()) {
            val url = Regex("https?://\\S+").find(text)?.value
            if (url != null) Link.async(a, "open", JSONObject().put("url", url)) { _, e -> a.flash(e ?: "abierto en la pc", e != null) }
            else Link.async(a, "clip_set", JSONObject().put("text", text)) { _, e -> a.flash(e ?: "copiado en la pc", e != null) }
            return true
        }
        return false
    }
}
