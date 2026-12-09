package com.apextech.shell

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** ESCUDO: panel central de seguridad y sus módulos. */
class ShieldPage(a: MainActivity) : Page(a) {
    private val host = FrameLayout(a)
    override val root: View = host
    private var report: Audit.Report? = null
    private var checks: List<DeviceCheck.Check>? = null
    private var scanning = false
    var sub = "hub"
        private set
    private var pendingLink: String? = null
    private var netInfo: NetScan.Info? = null
    private var devs = ArrayList<NetScan.Dev>()
    private var netScanning = false

    // claves
    private var pwLen = 20
    private var pwUp = true; private var pwLow = true; private var pwDig = true; private var pwSym = true
    private var pw = ""

    // ------------------------------------------------------------------ navegación
    fun show(name: String) {
        sub = name
        host.removeAllViews()
        val v = when (name) {
            "audit" -> audit(); "device" -> device(); "spy" -> spy(); "net" -> net(); "vault" -> vault()
            "keys" -> keys(); "links" -> links(); "log" -> log(); "lab" -> lab.hub()
            "sys" -> audit.hub()
            "qr" -> guard.qrView(); "totp" -> guard.totpView(); "apk" -> guard.apkView(); "watch" -> guard.watchView()
            "alarm" -> guard.alarmView(); "monitor" -> guard.monitorView(); "fw" -> guard.fwView(); "map" -> guard.mapView()
            "pc" -> link.view()
            else -> if (name.startsWith("lab:")) lab.tool(name.removePrefix("lab:")) else if (name.startsWith("sys:")) audit.view(name.removePrefix("sys:")) else hub()
        }
        host.addView(v, flp())
        val c = ((v as? android.widget.ScrollView)?.getChildAt(0) as? LinearLayout) ?: return
        for (i in 1 until c.childCount) c.getChildAt(i).popIn(i - 1, 30)
    }

    val lab = Lab(a, this)
    val audit = AuditUi(a, this)
    val guard = GuardUi(a, this)
    val link = LinkUi(a, this)

    fun back(): Boolean {
        show(when { sub == "hub" -> return false; sub == "lab:permapp" -> "lab:perms"; sub.startsWith("lab:") -> "lab"; sub.startsWith("sys:") -> "sys"; else -> "hub" })
        return true
    }

    fun openLink(url: String) {
        pendingLink = url
        a.go("escudo")
        show("links")
    }

    fun openVault() = a.pin.ask("bóveda", "bóveda", onOk = { show("vault") })

    private fun scanAll(then: (() -> Unit)? = null) {
        if (scanning) return
        scanning = true
        BG.execute {
            val r = try { Audit.run(a, a.prefs) } catch (e: Exception) { null }
            val ch = try { DeviceCheck.run(a, r?.unknownSources ?: emptyList()) } catch (e: Exception) { emptyList() }
            MAIN.post {
                scanning = false
                report = r; checks = ch
                if (a.current == "escudo") { if (then != null) then() else show(sub) }
            }
        }
    }

    private fun overall(): Int {
        val r = report ?: return 0
        val ch = checks ?: return r.score
        val ok = ch.count { it.ok }.toFloat() / ch.size.coerceAtLeast(1)
        return (r.score * 0.6f + ok * 100 * 0.4f).toInt()
    }

    // ------------------------------------------------------------------ piezas
    internal fun page(tag: String, kana: String, title: String?, parent: String = "hub"): LinearLayout {
        val c = a.vbox()
        c.addView(header("apex // escudo · $kana", tag), lp())
        if (title != null) {
            val b = a.hbox(Gravity.CENTER_VERTICAL)
            b.addView(a.icon(R.drawable.ic_back, T.p.muted, 20), lp(a.dp(20), a.dp(20)).m(r = a.dp(8)))
            b.addView(a.text(title, 20f, bold = true))
            b.setPadding(0, a.dp(8), 0, a.dp(8))
            b.setOnClickListener { a.fx.tap(it); show(parent) }
            c.addView(b, lp())
        }
        return c
    }

    internal fun sectionLabel(t: String, color: Int = T.p.muted) = a.label(t, color).apply { setPadding(a.dp(4), a.dp(16), 0, a.dp(8)) }

    internal fun card(radius: Int = 22, warn: Int = 0): LinearLayout = a.vbox().apply {
        background = if (warn != 0) Bg.card(a, radius, withAlpha(warn, 0x99), warn, 0x1C) else Bg.card(a, radius)
        setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12))
    }

    internal fun ring(p: Float, color: Int, text: String, sub: String, size: Int, stroke: Float = 8f, ticks: Int = 0): RingView = RingView(a).apply {
        this.color = color; this.text = text; this.sub = sub; strokeDp = stroke; this.ticks = ticks
        layoutParams = lp(a.dp(size), a.dp(size))
        post { animateTo(p) }
    }

    internal fun row(icon: Int, title: String, detail: String, color: Int, action: View? = null, onClick: (() -> Unit)? = null): LinearLayout {
        val r = a.hbox(Gravity.CENTER_VERTICAL)
        r.background = if (color == T.p.primary) Bg.card(a, 18) else Bg.card(a, 18, withAlpha(color, 0x80), color, 0x14)
        r.setPadding(a.dp(12), a.dp(10), a.dp(10), a.dp(10))
        r.addView(a.icon(icon, color, 18), lp(a.dp(18), a.dp(18)).m(r = a.dp(12)))
        val col = a.vbox()
        col.addView(a.text(title, 12.5f, lines = 1))
        col.addView(a.text(detail, 9.5f, if (color == T.p.primary) T.p.muted else color, mono = true, lines = 2))
        r.addView(col, lp(0, WRAP, 1f))
        if (action != null) r.addView(action, lp(WRAP, WRAP).m(l = a.dp(8)))
        if (onClick != null) r.setOnClickListener { a.fx.tap(it); onClick() }
        return r
    }

    private fun appDetails(pkg: String) = a.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)))
    private fun uninstall(pkg: String) = a.open(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null)))

    // ------------------------------------------------------------------ panel central
    private fun hub(): View {
        val c = page("SHIELD", "防御", null)
        val r = report; val ch = checks
        val sc = a.hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.card(a); setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12)) }
        val score = overall()
        val col = when { r == null -> T.p.muted; score >= 75 -> T.p.primary; score >= 50 -> T.p.accent; else -> T.p.danger }
        sc.addView(ring(score / 100f, col, if (r == null) "--" else "$score", "/100", 92, 8f, 40), lp(a.dp(92), a.dp(92)).m(r = a.dp(16)))
        val t = a.vbox()
        t.addView(a.text(when { r == null -> if (scanning) "escaneando…" else "sin escanear"; score >= 75 -> "protección alta"; score >= 50 -> "protección media"; else -> "protección baja" }, 10f, col, mono = true, spacing = 0.2f))
        val okN = ch?.count { it.ok } ?: 0
        t.addView(a.text(if (ch == null) "analizando apps y ajustes" else "$okN de ${ch.size} controles ok", 15f), lp().m(t = a.dp(4)))
        t.addView(a.text(if (r == null) "" else "${r.scanned} apps analizadas", 10f, T.p.muted, mono = true), lp().m(t = a.dp(4)))
        t.addView(a.act(if (scanning) "escaneando…" else "escanear todo", 2) { if (!scanning) { scanAll(); show("hub") } }, lp(WRAP, WRAP).m(t = a.dp(8)))
        sc.addView(t, lp(0, WRAP, 1f))
        c.addView(sc, lp().m(t = a.dp(10)))

        val log = AccessLog.list(a)
        val intr = log.count { it.kind == "intruso" }
        val notes = Vault.loadNotes(a).size
        val phishToday = NotifStore.list().count { (it.phish?.level ?: 0) >= 1 }
        val mods = listOf(
            Triple(R.drawable.ic_eye, "auditoría", r?.let { "${it.risky.size} alertas" to (if (it.risky.isEmpty()) 0 else 1) } ?: ("--" to 0)) to "audit",
            Triple(R.drawable.ic_device, "dispositivo", ch?.let { val f = it.count { x -> !x.ok }; (if (f == 0) "todo ok" else "$f a corregir") to (if (f == 0) 0 else 1) } ?: ("--" to 0)) to "device",
            Triple(R.drawable.ic_bug, "apps espía", r?.let { (if (it.spy.isEmpty()) "limpio ✓" else "${it.spy.size} sospechosa${if (it.spy.size > 1) "s" else ""}") to (if (it.spy.isEmpty()) 0 else 2) } ?: ("--" to 0)) to "spy",
            Triple(R.drawable.ic_wifi, "red", (netInfo?.let { "${it.security ?: SysStats.netLabel(a)}${if (devs.isNotEmpty()) " · ${devs.size} disp." else ""}" } ?: SysStats.netLabel(a)) to (if (netInfo?.insecure == true) 1 else 0)) to "net",
            Triple(R.drawable.ic_lock, "bóveda", "${a.prefs.hidden.size} apps · $notes notas" to 0) to "vault",
            Triple(R.drawable.ic_key, "claves", "generar · filtradas" to 0) to "keys",
            Triple(R.drawable.ic_link, "anti-phishing", (if (!a.prefs.antiPhishing) "apagado" else if (phishToday > 0) "$phishToday detectado${if (phishToday > 1) "s" else ""}" else "activo") to (if (phishToday > 0) 1 else 0)) to "links",
            Triple(R.drawable.ic_list, "registro", (if (intr > 0) "$intr intruso${if (intr > 1) "s" else ""}" else "${log.size} eventos") to (if (intr > 0) 2 else 0)) to "log",
            Triple(R.drawable.ic_scan, "qr seguro", "escaneá antes de abrir" to 0) to "qr",
            Triple(R.drawable.ic_lap, "pc vinculada", link.tileState()) to "pc",
            Triple(R.drawable.ic_key, "autenticador 2fa", "${try { Totp.load(a).size } catch (e: Exception) { 0 }} códigos" to 0) to "totp"
        )
        val grid = a.vbox()
        mods.chunked(2).forEach { pair ->
            val rr = a.hbox()
            pair.forEachIndexed { i, (m, key) ->
                val (icon, name, st) = m
                val color = when (st.second) { 2 -> T.p.danger; 1 -> T.p.accent; else -> T.p.primary }
                val tile = a.hbox(Gravity.CENTER_VERTICAL).apply {
                    background = if (st.second == 0) Bg.card(a, 20) else Bg.card(a, 20, withAlpha(color, 0x88), color, 0x14)
                    setPadding(a.dp(12), a.dp(11), a.dp(10), a.dp(11))
                }
                tile.addView(FrameLayout(a).apply {
                    background = Bg.circle(a, withAlpha(color, 0x12), withAlpha(color, 0x77))
                    addView(a.icon(icon, color, 17), flp(a.dp(17), a.dp(17), Gravity.CENTER))
                }, lp(a.dp(36), a.dp(36)).m(r = a.dp(10)))
                val cc = a.vbox()
                cc.addView(a.text(name, 12.5f, lines = 1))
                cc.addView(a.text(st.first, 9.5f, if (st.second == 0) T.p.muted else color, mono = true, lines = 1))
                tile.addView(cc, lp(0, WRAP, 1f))
                tile.setOnClickListener { a.fx.tap(it); when (key) { "vault" -> openVault(); "totp" -> guard.openTotp(); else -> show(key) } }
                rr.addView(tile, lp(0, WRAP, 1f).m(l = if (i == 1) a.dp(8) else 0))
            }
            grid.addView(rr, lp().m(b = a.dp(8)))
        }
        c.addView(grid, lp().m(t = a.dp(10)))

        c.addView(sectionLabel("modos // モード"))
        val modes = a.hbox()
        val panic = card(20).apply {
            val h = a.hbox(Gravity.CENTER_VERTICAL)
            h.addView(a.icon(R.drawable.ic_ghost, T.p.danger, 18), lp(a.dp(18), a.dp(18)).m(r = a.dp(8)))
            h.addView(a.text("modo pánico", 13f)); addView(h)
            addView(a.text("3 toques en el reloj\noculta todo lo sensible", 9.5f, T.p.muted, mono = true).apply { setLineSpacing(a.dp(2).toFloat(), 1f) }, lp().m(t = a.dp(8)))
            setOnClickListener { a.fx.tap(it); a.enterPanic() }
        }
        val guest = card(20).apply {
            val h = a.hbox(Gravity.CENTER_VERTICAL)
            h.addView(a.icon(R.drawable.ic_guest, T.p.secondary, 18), lp(a.dp(18), a.dp(18)).m(r = a.dp(8)))
            h.addView(a.text("modo invitado", 13f)); addView(h)
            addView(a.text("${a.prefs.guestApps.size} apps permitidas\nsale con tu pin", 9.5f, T.p.muted, mono = true).apply { setLineSpacing(a.dp(2).toFloat(), 1f) }, lp().m(t = a.dp(8)))
            setOnClickListener { a.fx.tap(it); pickGuest() }
        }
        modes.addView(panic, lp(0, WRAP, 1f)); modes.addView(guest, lp(0, WRAP, 1f).m(l = a.dp(8)))
        c.addView(modes, lp())

        c.addView(sectionLabel("protección activa // 常時"))
        val evs = Watchdog.events(a.prefs).count { System.currentTimeMillis() - it.t < 7 * 86_400_000L }
        val mon = SiteMonitor.sites(a.prefs); val mst = SiteMonitor.state(a.prefs); val mup = mon.count { mst[it.url]?.up == true }
        val act = listOf(
            Triple(R.drawable.ic_power, "firewall", (if (FwStore.running) "activo · ${FwStore.blockedTotal} bloqueos" else "apagado") to (if (FwStore.running) 0 else -1)) to "fw",
            Triple(R.drawable.ic_eye, "vigilante", (if (evs > 0) "$evs cambios esta semana" else "sin cambios") to (if (evs > 0) 1 else 0)) to "watch",
            Triple(R.drawable.ic_bell, "alarma antirrobo", (if (AlarmService.triggered) "¡disparada!" else if (AlarmService.armed) "armada" else "desarmada") to (if (AlarmService.triggered) 2 else if (AlarmService.armed) 0 else -1)) to "alarm",
            Triple(R.drawable.ic_globe, "monitor", (if (mon.isEmpty()) "agregá tus sistemas" else "$mup/${mon.size} en línea") to (if (mon.isNotEmpty() && mup < mon.size) 2 else if (mon.isEmpty()) -1 else 0)) to "monitor",
            Triple(R.drawable.ic_pin, "mapa de conexiones", (if (FwStore.running) "${FwStore.countries.size} países" else "con el firewall") to (if (FwStore.running) 0 else -1)) to "map",
            Triple(R.drawable.ic_power, "firewall · reglas", "rastreadores y apps" to -1) to "fw"
        )
        act.chunked(2).forEach { pair ->
            val rr = a.hbox()
            pair.forEachIndexed { i, (m, key) ->
                val (icon, name, st) = m
                val color = when (st.second) { 2 -> T.p.danger; 1 -> T.p.accent; -1 -> T.p.muted; else -> T.p.primary }
                val tile = a.hbox(Gravity.CENTER_VERTICAL).apply {
                    background = if (st.second <= 0) Bg.card(a, 20) else Bg.card(a, 20, withAlpha(color, 0x88), color, 0x14)
                    setPadding(a.dp(12), a.dp(11), a.dp(10), a.dp(11))
                }
                tile.addView(FrameLayout(a).apply {
                    background = Bg.circle(a, withAlpha(color, 0x12), withAlpha(color, 0x77))
                    addView(a.icon(icon, color, 17), flp(a.dp(17), a.dp(17), Gravity.CENTER))
                }, lp(a.dp(36), a.dp(36)).m(r = a.dp(10)))
                val cc = a.vbox()
                cc.addView(a.text(name, 12.5f, lines = 1))
                cc.addView(a.text(st.first, 9.5f, if (st.second <= 0) T.p.muted else color, mono = true, lines = 1))
                tile.addView(cc, lp(0, WRAP, 1f))
                tile.setOnClickListener { a.fx.tap(it); show(key) }
                rr.addView(tile, lp(0, WRAP, 1f).m(l = if (i == 1) a.dp(8) else 0))
            }
            c.addView(rr, lp().m(b = a.dp(8)))
        }

        c.addView(sectionLabel("mis sistemas // 監査"))
        val sysCard = a.hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.card(a, 22, withAlpha(T.p.primary, 0x88), T.p.primary, 0x14); setPadding(a.dp(14), a.dp(12), a.dp(12), a.dp(12)) }
        sysCard.addView(FrameLayout(a).apply {
            background = Bg.circle(a, withAlpha(T.p.primary, 0x14), withAlpha(T.p.primary, 0x88))
            addView(a.icon(R.drawable.ic_scan, T.p.primary, 19), flp(a.dp(19), a.dp(19), Gravity.CENTER))
        }, lp(a.dp(42), a.dp(42)).m(r = a.dp(12)))
        val sc2 = a.vbox()
        sc2.addView(a.text("auditar mis sistemas", 14f))
        val last = SysAudit.history(a).firstOrNull()
        sc2.addView(a.text(last?.let { "último: ${it.name} · nota ${it.grade}" } ?: "escaneá el qr firmado de tu sistema", 9.5f, T.p.muted, mono = true, lines = 1), lp().m(t = a.dp(3)))
        sysCard.addView(sc2, lp(0, WRAP, 1f))
        sysCard.addView(a.act("qr", 1) { audit.scan() })
        sysCard.setOnClickListener { a.fx.tap(it); show("sys") }
        c.addView(sysCard, lp())

        c.addView(sectionLabel("laboratorio // 研究室"))
        val labCard = a.hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.card(a, 22, withAlpha(T.p.secondary, 0x77), T.p.secondary, 0x12); setPadding(a.dp(14), a.dp(12), a.dp(12), a.dp(12)) }
        labCard.addView(FrameLayout(a).apply {
            background = Bg.circle(a, withAlpha(T.p.secondary, 0x14), withAlpha(T.p.secondary, 0x88))
            addView(a.icon(R.drawable.ic_flask, T.p.secondary, 19), flp(a.dp(19), a.dp(19), Gravity.CENTER))
        }, lp(a.dp(42), a.dp(42)).m(r = a.dp(12)))
        val lc = a.vbox()
        lc.addView(a.text("laboratorio", 14f))
        lc.addView(a.text("19 herramientas · tls · dns · whois · ping · permisos · rastreadores · cve", 9.5f, T.p.muted, mono = true, lines = 2), lp().m(t = a.dp(3)))
        labCard.addView(lc, lp(0, WRAP, 1f))
        labCard.addView(a.icon(R.drawable.ic_chevron, T.p.secondary, 14), lp(a.dp(14), a.dp(14)))
        labCard.setOnClickListener { a.fx.tap(it); show("lab") }
        c.addView(labCard, lp())
        return scroll(c)
    }

    private fun pickGuest() {
        val items = a.apps.filter { it.key !in a.prefs.hidden && !it.locked }.map { it.key to it.display }
        a.sheet.multi("apps para el invitado", items, a.prefs.guestApps) { sel ->
            if (sel.isEmpty()) { a.flash("elegí al menos una app", true); return@multi }
            a.prefs.guestApps = sel
            a.enterGuest()
        }
    }

    // ------------------------------------------------------------------ auditoría
    private fun audit(): View {
        val c = page("AUDIT", "監査", "auditoría de privacidad")
        val r = report ?: return scroll(c.apply { addView(loading()) })
        val sc = a.hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.card(a); setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12)) }
        val col = if (r.score >= 75) T.p.primary else if (r.score >= 50) T.p.accent else T.p.danger
        sc.addView(ring(r.score / 100f, col, "${r.score}", "/100", 96), lp(a.dp(96), a.dp(96)).m(r = a.dp(16)))
        val t = a.vbox()
        t.addView(a.text(if (r.risky.isEmpty()) "sin alertas" else "${r.risky.size} apps necesitan revisión", 15f))
        t.addView(a.text("${r.scanned} apps · permisos concedidos", 10f, T.p.muted, mono = true), lp().m(t = a.dp(4)))
        sc.addView(t, lp(0, WRAP, 1f))
        c.addView(sc, lp().m(t = a.dp(6)))

        val cats = listOf(
            Triple(R.drawable.ic_cam, "cámara", "camara"), Triple(R.drawable.ic_mic, "micrófono", "microfono"),
            Triple(R.drawable.ic_pin, "ubicación", "ubicacion"), Triple(R.drawable.ic_user, "contactos", "contactos"),
            Triple(R.drawable.ic_msg, "sms", "sms"), Triple(R.drawable.ic_acc, "accesibilidad", "accesibilidad"),
            Triple(R.drawable.ic_bell, "notificaciones", "notificaciones"), Triple(R.drawable.ic_shield, "admin. disp.", "admin")
        )
        val g = a.vbox()
        cats.chunked(2).forEach { pair ->
            val rr = a.hbox()
            pair.forEachIndexed { i, (icon, name, key) ->
                val apps = r.cats[key] ?: emptyList()
                val always = if (key == "ubicacion") (r.cats["ubic_siempre"]?.size ?: 0) else 0
                val warn = (key in setOf("accesibilidad", "admin", "sms") && apps.isNotEmpty()) || always > 0
                val color = if (warn) T.p.accent else T.p.primary
                val tile = row(icon, name, "${apps.size} apps${if (always > 0) " · $always siempre ⚠" else if (warn) " ⚠" else ""}", color) {
                    if (apps.isEmpty()) return@row
                    a.sheet.menu("$name · ${apps.size} apps", apps.sorted().map { lbl ->
                        Sheet.Row(lbl, 0, R.drawable.ic_gear) { a.apps.firstOrNull { it.display == lbl }?.let { appDetails(it.pkg) } ?: a.open(Intent(Settings.ACTION_APPLICATION_SETTINGS)) }
                    })
                }
                rr.addView(tile, lp(0, WRAP, 1f).m(l = if (i == 1) a.dp(8) else 0))
            }
            g.addView(rr, lp().m(b = a.dp(8)))
        }
        c.addView(g, lp().m(t = a.dp(10)))
        if (r.risky.isNotEmpty()) {
            c.addView(sectionLabel("alertas // 警告"))
            for (ap in r.risky.take(8)) {
                val col2 = if (ap.level >= 2) T.p.accent else T.p.primary
                c.addView(row(R.drawable.ic_warn, ap.label, ap.flags.joinToString(" + "), col2, a.act("revisar", 2, col2) { appDetails(ap.pkg) }), lp().m(b = a.dp(6)))
            }
        }
        return scroll(c)
    }

    // ------------------------------------------------------------------ dispositivo
    private fun device(): View {
        val c = page("DEVICE", "端末", "estado del dispositivo")
        val ch = checks ?: return scroll(c.apply { addView(loading()) })
        val ok = ch.count { it.ok }
        val sc = a.hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.card(a); setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12)) }
        val col = if (ok == ch.size) T.p.primary else T.p.accent
        sc.addView(ring(ok / ch.size.toFloat(), col, "$ok/${ch.size}", "ok", 84, 7f), lp(a.dp(84), a.dp(84)).m(r = a.dp(16)))
        val t = a.vbox()
        t.addView(a.text(if (ok == ch.size) "todo en orden" else "${ch.size - ok} puntos a corregir", 10f, col, mono = true, spacing = 0.2f))
        t.addView(a.text(if (ok == ch.size) "tu teléfono está bien configurado" else "corregilos y subís tu protección", 14f), lp().m(t = a.dp(5)))
        sc.addView(t, lp(0, WRAP, 1f))
        c.addView(sc, lp().m(t = a.dp(6)))
        c.addView(a.space(10))
        for (k in ch) {
            val color = if (k.ok) T.p.primary else T.p.accent
            val action: View = if (k.ok) a.icon(R.drawable.ic_check, T.p.primary, 16)
            else if (k.intent != null) a.act(k.fix, 1, T.p.accent) { if (!a.open(k.intent)) a.open(Intent(Settings.ACTION_SETTINGS)) }
            else a.icon(R.drawable.ic_warn, T.p.accent, 16)
            c.addView(row(k.icon, k.name, k.detail, color, action), lp().m(b = a.dp(6)))
        }
        return scroll(c)
    }

    // ------------------------------------------------------------------ apps espía
    private fun spy(): View {
        val c = page("SPY.SCAN", "スパイ", "apps espía y de origen dudoso")
        val r = report ?: return scroll(c.apply { addView(loading()) })
        c.addView(a.text("${r.scanned} apps analizadas · permisos + origen + antigüedad", 10f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(2)))
        c.addView(sectionLabel("posible espía · ${r.spy.size}", if (r.spy.isEmpty()) T.p.primary else T.p.danger))
        if (r.spy.isEmpty()) c.addView(row(R.drawable.ic_check, "no se encontraron apps espía", "ninguna app combina permisos de vigilancia", T.p.primary), lp())
        for (ap in r.spy) {
            val k = card(22, T.p.danger)
            val h = a.hbox(Gravity.CENTER_VERTICAL)
            h.addView(a.icon(R.drawable.ic_bug, T.p.danger, 22), lp(a.dp(22), a.dp(22)).m(r = a.dp(12)))
            val col = a.vbox()
            val nm = a.hbox(Gravity.CENTER_VERTICAL)
            nm.addView(a.text(ap.label, 14f), lp(WRAP, WRAP).m(r = a.dp(8)))
            nm.addView(a.tag(if (ap.level == 3) "CRÍTICO" else "ALTO", T.p.danger))
            col.addView(nm)
            col.addView(a.text("${if (ap.launcher) "" else "sin ícono · "}${if (ap.sideloaded) "instalada fuera de la tienda" else "de tienda"}", 10f, T.p.muted, mono = true), lp().m(t = a.dp(3)))
            h.addView(col, lp(0, WRAP, 1f))
            k.addView(h)
            val flags = FlowLayout(a)
            for (f in ap.flags) flags.addView(a.text(f, 9f, withAlpha(T.p.danger, 0xEE), mono = true).apply { background = Bg.pill(a, 0, withAlpha(T.p.danger, 0x88)); setPadding(a.dp(8), a.dp(3), a.dp(8), a.dp(3)) })
            k.addView(flags, lp().m(t = a.dp(10)))
            val acts = a.btnRow()
            acts.addView(a.act("desinstalar", 1, T.p.danger) { uninstall(ap.pkg) }, lp(WRAP, WRAP).m(r = a.dp(8)))
            acts.addView(a.act("quitar permisos") { appDetails(ap.pkg) }, lp(WRAP, WRAP).m(r = a.dp(8)))
            acts.addView(a.act("ignorar") { a.prefs.ignoredRisks = a.prefs.ignoredRisks + ap.pkg; scanAll { show("spy") } })
            k.addView(acts, lp().m(t = a.dp(12)))
            c.addView(k, lp().m(b = a.dp(8)))
        }
        c.addView(sectionLabel("origen dudoso · ${r.dubious.size}", T.p.accent))
        for (ap in r.dubious.take(12)) c.addView(row(R.drawable.ic_apk, ap.label, "instalada desde ${ap.installer ?: "un archivo apk"}", T.p.accent, a.act("revisar") { appDetails(ap.pkg) }), lp().m(b = a.dp(6)))
        if (r.dubious.isEmpty()) c.addView(row(R.drawable.ic_check, "todas vienen de tiendas oficiales", "", T.p.primary), lp())
        c.addView(sectionLabel("sin actualizar · ${r.stale.size}"))
        for (ap in r.stale.take(10)) c.addView(row(R.drawable.ic_clock, ap.label, "sin updates hace ${ap.staleYears} años", T.p.primary, a.act("desinstalar") { uninstall(ap.pkg) }), lp().m(b = a.dp(6)))
        return scroll(c)
    }

    // ------------------------------------------------------------------ red
    private var netTab = "cerca"
    private var near: List<NetScan.Near>? = null
    private var nearScanning = false

    private fun net(): View {
        val c = page("NET.SCAN", "ネット", "escáner de red")
        val tabs = a.btnRow()
        for ((k, l) in listOf("cerca" to "redes cercanas", "mia" to "equipos en mi red")) {
            tabs.addView(a.chip(l, netTab == k) { a.fx.tap(it); netTab = k; show("net") }, lp(WRAP, WRAP).m(l = a.dp(4), r = a.dp(4)))
        }
        c.addView(tabs, lp().m(t = a.dp(2), b = a.dp(10)))
        if (netTab == "cerca") nearby(c) else myNet(c)
        return scroll(c)
    }

    private fun bars(n: Int, color: Int): View = a.text(spans("▂▄▆█".take(n) to color, "▂▄▆█".drop(n) to T.p.line), 12f, mono = true)

    private fun nearby(c: LinearLayout) {
        when (NetScan.nearbyBlocker(a)) {
            "permiso" -> {
                c.addView(blocker("Android solo muestra las redes cercanas si la app tiene permiso de ubicación. Apex no guarda ni envía tu ubicación.", "dar permiso") {
                    a.requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), MainActivity.REQ_LOC)
                }, lp()); return
            }
            "ubicacion" -> {
                c.addView(blocker("Prendé la ubicación del teléfono: Android la exige para escanear redes wifi.", "abrir ubicación") {
                    a.open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                }, lp()); return
            }
            "wifi" -> {
                c.addView(blocker("El wifi está apagado. Prendelo para ver las redes de alrededor.", "abrir wifi") {
                    a.open(Intent(Settings.Panel.ACTION_WIFI))
                }, lp()); return
            }
        }
        val radar = RadarView(a)
        val rf = FrameLayout(a)
        rf.addView(radar, flp(a.dp(260), a.dp(260), Gravity.CENTER))
        c.addView(rf, lp(MATCH, a.dp(270)))
        val status = a.text("", 10f, T.p.primary, mono = true, center = true)
        c.addView(status, lp())
        val list = a.vbox()
        fun paint(all: List<NetScan.Near>) {
            list.removeAllViews(); radar.clearBlips()
            val bad = all.count { it.risk >= 2 }
            status.text = if (all.isEmpty()) "no se encontraron redes · probá de nuevo en unos segundos" else "${all.size} redes · ${if (bad == 0) "ninguna peligrosa" else "$bad riesgosas"}"
            status.setTextColor(if (bad > 0) T.p.accent else T.p.primary)
            for (n in all) {
                radar.addBlip(n.bssid.ifEmpty { n.ssid }, if (n.connected) R.drawable.ic_check else R.drawable.ic_wifi, n.risk >= 2)
                val col = when { n.risk >= 2 -> T.p.danger; n.risk == 1 -> T.p.accent; else -> T.p.primary }
                val detail = listOf(n.security, n.band, "${n.level} dbm").joinToString(" · ") + if (n.note.isNotEmpty()) "\n" + n.note else ""
                val right = a.vbox(Gravity.END)
                right.addView(bars(n.bars, col))
                if (n.connected) right.addView(a.tag("CONECTADO", T.p.primary), lp(WRAP, WRAP).m(t = a.dp(4)))
                else if (n.risk >= 2) right.addView(a.tag("EVITAR", T.p.danger), lp(WRAP, WRAP).m(t = a.dp(4)))
                list.addView(row(if (n.risk >= 2) R.drawable.ic_warn else R.drawable.ic_wifi, n.ssid, detail, col, right), lp().m(b = a.dp(6)))
            }
        }
        val btn = a.act("escanear redes", 1)
        fun run() {
            if (nearScanning) return
            nearScanning = true; radar.scanning(true); btn.text = "escaneando…"; status.text = "buscando redes cercanas…"
            NetScan.nearby(a) { all ->
                nearScanning = false; near = all
                if (sub == "net" && netTab == "cerca") { radar.scanning(false); btn.text = "escanear de nuevo"; paint(all) }
            }
        }
        btn.setOnClickListener { a.fx.tap(it); run() }
        c.addView(btn, lp(WRAP, WRAP).m(t = a.dp(10)).also { it.gravity = Gravity.CENTER_HORIZONTAL })
        c.addView(list, lp().m(t = a.dp(12)))
        c.addView(a.text("android permite 4 escaneos cada 2 minutos · si repetís muy seguido muestra el último resultado", 9f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(8)))
        val cached = near
        if (cached != null) radar.post { paint(cached) } else radar.post { run() }
    }

    private fun blocker(msg: String, btn: String, onClick: () -> Unit): View = card(22).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        addView(a.icon(R.drawable.ic_pin, T.p.accent, 28), lp(a.dp(28), a.dp(28)).m(t = a.dp(6)))
        addView(a.text(msg, 12.5f, center = true).apply { setLineSpacing(a.dp(3).toFloat(), 1f) }, lp().m(t = a.dp(12)))
        addView(a.act(btn, 1) { onClick() }, lp(WRAP, WRAP).m(t = a.dp(14), b = a.dp(6)))
    }

    private fun myNet(c: LinearLayout) {
        val i = NetScan.info(a).also { netInfo = it }
        val k = card()
        val h = a.hbox(Gravity.CENTER_VERTICAL)
        h.addView(FrameLayout(a).apply { background = Bg.circle(a, withAlpha(T.p.primary, 0x12), T.p.lineStrong); addView(a.icon(R.drawable.ic_wifi, if (i.insecure) T.p.accent else T.p.primary, 19), flp(a.dp(19), a.dp(19), Gravity.CENTER)) }, lp(a.dp(44), a.dp(44)).m(r = a.dp(12)))
        val col = a.vbox()
        val nm = a.hbox(Gravity.CENTER_VERTICAL)
        nm.addView(a.text(if (i.wifi) (i.ssid ?: "wifi") else SysStats.netLabel(a), 15f), lp(WRAP, WRAP).m(r = a.dp(8)))
        i.security?.let { nm.addView(a.tag(it.uppercase() + if (i.insecure) " ⚠" else " ✓", if (i.insecure) T.p.accent else T.p.primary)) }
        col.addView(nm)
        col.addView(a.text(listOfNotNull(if (i.freqMhz > 0) (if (i.freqMhz > 4900) "5 ghz" else "2.4 ghz") else null, if (i.rssi != 0) "${i.rssi} dbm" else null, if (i.vpn) "vpn activa" else "sin vpn").joinToString(" · "), 10f, T.p.muted, mono = true), lp().m(t = a.dp(3)))
        h.addView(col, lp(0, WRAP, 1f))
        k.addView(h)
        val g = a.text(spans("ip " to T.p.muted, "${i.ip ?: "--"}" to T.p.text, "   gateway " to T.p.muted, "${i.gateway ?: "--"}" to T.p.text, "\ndns " to T.p.muted,
            (i.privateDns ?: i.dns.take(2).joinToString(", ").ifEmpty { "--" }) to T.p.text, if (i.privateDns != null) "  (privado ✓)" to T.p.primary else "" to 0), 10f, mono = true)
        g.setLineSpacing(a.dp(3).toFloat(), 1f)
        k.addView(g, lp().m(t = a.dp(10)))
        if (i.wifi && i.ssid == null && a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            k.addView(a.act("mostrar nombre y seguridad de la red", 2) { a.requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), MainActivity.REQ_LOC) }, lp(WRAP, WRAP).m(t = a.dp(10)))
        c.addView(k, lp())

        val radar = RadarView(a)
        val rf = FrameLayout(a)
        rf.addView(radar, flp(a.dp(260), a.dp(260), Gravity.CENTER))
        c.addView(rf, lp(MATCH, a.dp(270)).m(t = a.dp(10)))
        val status = a.text(if (devs.isEmpty()) "tocá escanear para ver quién está conectado a tu wifi" else "${devs.size} dispositivos · ${devs.count { it.warn }} para revisar", 10f, T.p.primary, mono = true, center = true)
        c.addView(status, lp())
        val list = a.vbox()
        val shown = HashMap<String, View>()
        fun addDev(d: NetScan.Dev) {
            radar.addBlip(d.ip, d.icon, d.warn)
            val v = row(d.icon, d.name ?: "desconocido", "${d.ip}${if (d.ports.isNotEmpty()) " · " + d.ports.joinToString(" · ") else ""}${if (d.note.isNotEmpty()) " · " + d.note else ""}",
                if (d.warn) T.p.accent else T.p.primary, if (d.warn) a.tag("REVISAR", T.p.accent) else null)
            val old = shown[d.ip]
            if (old != null) { val idx = list.indexOfChild(old); list.removeView(old); list.addView(v, idx, lp().m(b = a.dp(6))) }
            else list.addView(v, lp().m(b = a.dp(6)))
            shown[d.ip] = v
            status.text = "${shown.size} dispositivos encontrados…"
        }
        val btn = a.act(if (netScanning) "escaneando…" else "escanear mi red", 1)
        btn.setOnClickListener {
            if (netScanning || !i.wifi) { if (!i.wifi) a.flash("conectate a un wifi para escanear", true); return@setOnClickListener }
            netScanning = true; devs.clear(); list.removeAllViews(); shown.clear(); radar.clearBlips(); radar.scanning(true)
            btn.text = "escaneando…"; status.text = "escaneando ${i.ip?.substringBeforeLast('.')}.0/24 · tarda unos 30 s"
            NetScan.scan(i, found = { d -> if (sub == "net" && netTab == "mia") addDev(d) }, done = { all ->
                netScanning = false; devs = ArrayList(all)
                try {
                    val arr = org.json.JSONArray(); all.take(12).forEach { d -> arr.put(org.json.JSONObject().put("ip", d.ip).put("n", d.name ?: d.kind).put("w", d.warn)) }
                    a.prefs.sp.edit().putString("net_last", org.json.JSONObject().put("ssid", i.ssid ?: "").put("d", arr).toString()).apply()
                } catch (e: Exception) { }
                if (sub == "net" && netTab == "mia") { radar.scanning(false); btn.text = "escanear de nuevo"; status.text = "${all.size} dispositivos · ${all.count { it.warn }} para revisar" }
            }, ctx = a)
        }
        c.addView(btn, lp(WRAP, WRAP).m(t = a.dp(10)).also { it.gravity = Gravity.CENTER_HORIZONTAL })
        c.addView(list, lp().m(t = a.dp(12)))
        c.addView(a.text("algunos celulares no responden a ningún método y pueden no aparecer", 9f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(8)))
        if (devs.isNotEmpty()) radar.post { devs.forEach { addDev(it) } }
    }

    // ------------------------------------------------------------------ bóveda
    private fun vault(): View {
        val c = page("VAULT", "金庫", "bóveda")
        c.addView(a.tag("aes-256-gcm · android keystore", T.p.primary), lp(WRAP, WRAP).m(t = a.dp(2)).also { it.gravity = Gravity.CENTER_HORIZONTAL })
        c.addView(a.text("se cierra sola al salir del escudo", 10f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(6)))
        c.addView(sectionLabel("apps ocultas · ${a.prefs.hidden.size}"))
        val apps = FlowLayout(a)
        for (key in a.prefs.hidden.sorted()) {
            val ap = a.byKey[key] ?: continue
            val t = AppTile(a).apply { bind(ap); tintIcons = a.prefs.tintIcons }
            t.setOnClickListener { a.launch(ap, t, skipLock = true) }
            t.setOnLongClickListener {
                a.sheet.menu(ap.display, listOf(Sheet.Row("volver a mostrar", T.p.primary) { a.prefs.hidden = a.prefs.hidden - key; a.reloadData(); show("vault") }))
                true
            }
            apps.addView(t, FrameLayout.LayoutParams(a.dp(84), WRAP))
        }
        if (a.prefs.hidden.isEmpty()) c.addView(a.text("mantené apretada una app y elegí \"ocultar\"", 11f, T.p.muted, mono = true, center = true))
        else c.addView(apps, lp())

        val nh = a.hbox(Gravity.CENTER_VERTICAL)
        nh.addView(sectionLabel("notas cifradas"), lp(0, WRAP, 1f))
        nh.addView(a.act("+ nueva", 2) { editNote(null) })
        c.addView(nh, lp())
        val notes = Vault.loadNotes(a).sortedByDescending { it.date }
        val df = SimpleDateFormat("dd MMM", Locale.getDefault())
        for (n in notes) {
            val masked = n.body.take(4) + "•".repeat(minOf(10, maxOf(0, n.body.length - 4)))
            c.addView(row(R.drawable.ic_lock, n.title.ifEmpty { "sin título" }, masked, T.p.primary, a.text(df.format(Date(n.date)).lowercase(), 10f, T.p.muted, mono = true)) { editNote(n) }, lp().m(b = a.dp(6)))
        }
        if (notes.isEmpty()) c.addView(a.text("guardá claves, accesos o datos privados", 11f, T.p.muted, mono = true, center = true))
        c.addView(a.act("bloquear ⏻", 2) { show("hub") }, lp(WRAP, WRAP).m(t = a.dp(16)).also { it.gravity = Gravity.CENTER_HORIZONTAL })
        return scroll(c)
    }

    private fun editNote(n: Vault.Note?) {
        a.sheet.note(if (n == null) "nueva nota cifrada" else "nota cifrada", n?.title ?: "", n?.body ?: "", onSave = { t, b ->
            val all = Vault.loadNotes(a)
            if (n == null) all += Vault.Note(System.currentTimeMillis(), t, b, System.currentTimeMillis())
            else all.firstOrNull { it.id == n.id }?.let { it.title = t; it.body = b; it.date = System.currentTimeMillis() }
            Vault.saveNotes(a, all); a.flash("> nota cifrada"); show("vault")
        }, onDelete = if (n == null) null else ({ Vault.saveNotes(a, Vault.loadNotes(a).filter { it.id != n.id }); show("vault") }))
    }

    // ------------------------------------------------------------------ claves
    private fun keys(): View {
        val c = page("KEYGEN", "生成", "claves")
        if (pw.isEmpty()) pw = PassGen.generate(pwLen, pwUp, pwLow, pwDig, pwSym)
        val k = card(24)
        k.gravity = Gravity.CENTER_HORIZONTAL
        k.addView(a.label("contraseña generada · 生成"))
        val pwV = a.text("", 20f, mono = true, center = true).apply { setPadding(0, a.dp(12), 0, a.dp(12)) }
        k.addView(pwV, lp())
        val strength = ring(0f, T.p.primary, "", "", 70, 7f)
        val sText = a.text("", 15f, T.p.primary)
        val sSub = a.text("", 10f, T.p.muted, mono = true)
        fun paint() {
            pwV.text = colored(pw)
            val bits = PassGen.bits(pwLen, pwUp, pwLow, pwDig, pwSym)
            val col = if (bits >= 70) T.p.primary else if (bits >= 50) T.p.accent else T.p.danger
            strength.color = col; strength.text = "$bits"; strength.animateTo((bits / 130f).coerceAtMost(1f), 600)
            sText.text = PassGen.strength(bits); sText.setTextColor(col)
            sSub.text = "$bits bits de entropía"
        }
        val btns = a.btnRow()
        btns.addView(a.act("copiar", 2) { copySecret(pw) }, lp(WRAP, WRAP).m(r = a.dp(8)))
        btns.addView(a.act("otra") { regen(pwV) { paint() } }, lp(WRAP, WRAP).m(r = a.dp(8)))
        btns.addView(a.act("¿filtrada?") { leak(pw) })
        k.addView(btns, lp(WRAP, WRAP))
        k.addView(a.text("se borra del portapapeles en 60 s", 9f, T.p.muted, mono = true), lp(WRAP, WRAP).m(t = a.dp(8)))
        c.addView(k, lp().m(t = a.dp(6)))

        val st = a.hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.card(a); setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12)) }
        st.addView(strength, lp(a.dp(70), a.dp(70)).m(r = a.dp(16)))
        val sc = a.vbox(); sc.addView(sText); sc.addView(sSub, lp().m(t = a.dp(4)))
        st.addView(sc, lp(0, WRAP, 1f))
        c.addView(st, lp().m(t = a.dp(10)))

        val len = Slider(a).apply { value = (pwLen - 8) / 32f }
        val lenV = a.text("$pwLen", 12f, T.p.primary, mono = true)
        len.onChange = { v, done -> pwLen = 8 + (v * 32).toInt(); lenV.text = "$pwLen"; if (done) { pw = PassGen.generate(pwLen, pwUp, pwLow, pwDig, pwSym); paint() } }
        val lr = a.hbox(Gravity.CENTER_VERTICAL)
        lr.addView(a.text("largo", 11f, T.p.muted, mono = true), lp(a.dp(56), WRAP)); lr.addView(len, lp(0, WRAP, 1f)); lr.addView(lenV, lp(a.dp(28), WRAP))
        c.addView(lr, lp().m(t = a.dp(12)))
        val opts = a.hbox()
        fun opt(label: String, get: () -> Boolean, set: (Boolean) -> Unit): View {
            val t = a.chip(label, get())
            t.setOnClickListener { set(!get()); t.setTextColor(if (get()) Color.BLACK else T.p.muted); t.background = Bg.pill(a, if (get()) T.p.primary else 0, if (get()) T.p.primary else T.p.line); pw = PassGen.generate(pwLen, pwUp, pwLow, pwDig, pwSym); paint() }
            return t
        }
        opts.addView(opt("ABC", { pwUp }, { pwUp = it }), lp(0, WRAP, 1f).m(r = a.dp(4)))
        opts.addView(opt("abc", { pwLow }, { pwLow = it }), lp(0, WRAP, 1f).m(r = a.dp(4)))
        opts.addView(opt("123", { pwDig }, { pwDig = it }), lp(0, WRAP, 1f).m(r = a.dp(4)))
        opts.addView(opt("#$%", { pwSym }, { pwSym = it }), lp(0, WRAP, 1f))
        for (i in 0 until opts.childCount) (opts.getChildAt(i) as TextView).gravity = Gravity.CENTER
        c.addView(opts, lp().m(t = a.dp(10)))

        c.addView(sectionLabel("¿tu clave está filtrada? · 漏洩"))
        val lk = card()
        val et = EditText(a).apply {
            hint = "escribí una clave para verificar"; typeface = Fonts.mono(a); textSize = 14f; setTextColor(T.p.text); setHintTextColor(T.p.muted)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            background = Bg.pill(a, withAlpha(T.p.primary, 0x08), T.p.lineStrong, 16); setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(10))
        }
        lk.addView(et, lp())
        lk.addView(a.act("verificar", 1) {
            val p = et.text.toString(); if (p.isEmpty()) return@act
            a.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(et.windowToken, 0)
            leak(p)
        }, lp(WRAP, WRAP).m(t = a.dp(10)))
        lk.addView(a.text("tu clave nunca sale del teléfono: solo se envían los primeros 5 caracteres de su huella sha-1 (k-anonimato)", 9.5f, T.p.muted, mono = true).apply { setLineSpacing(a.dp(2).toFloat(), 1f) }, lp().m(t = a.dp(10)))
        c.addView(lk, lp())
        paint()
        return scroll(c)
    }

    private fun colored(s: String): CharSequence = spans(*s.map { ch ->
        ch.toString() to when { ch.isUpperCase() -> T.p.text; ch.isLowerCase() -> T.p.primary; ch.isDigit() -> T.p.secondary; else -> T.p.accent }
    }.toTypedArray())

    private fun regen(v: TextView, then: () -> Unit) {
        var n = 0
        val r = object : Runnable {
            override fun run() {
                if (n++ < 6) { v.text = colored(PassGen.generate(pwLen, pwUp, pwLow, pwDig, pwSym)); MAIN.postDelayed(this, 45) }
                else { pw = PassGen.generate(pwLen, pwUp, pwLow, pwDig, pwSym); then() }
            }
        }
        MAIN.post(r)
    }

    private fun copySecret(s: String) {
        val cm = a.getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("apex", s))
        a.flash("> copiada · se borra en 60 s")
        MAIN.postDelayed({ try { if (cm.primaryClip?.getItemAt(0)?.text?.toString() == s) cm.clearPrimaryClip() } catch (e: Exception) { } }, 60_000)
    }

    private fun leak(p: String) {
        a.flash("> consultando filtraciones…")
        BG.execute {
            val n = PassGen.pwnedCount(p)
            MAIN.post {
                when {
                    n < 0 -> a.flash("sin conexión", true)
                    n == 0 -> a.flash("✓ 0 filtraciones · nunca apareció")
                    else -> a.sheet.custom("resultado", a.vbox(Gravity.CENTER_HORIZONTAL).apply {
                        addView(ring(1f, T.p.danger, "⚠", "", 80, 7f))
                        addView(a.text("filtrada ${"%,d".format(n).replace(',', '.')} veces", 18f, T.p.danger, center = true), lp().m(t = a.dp(12)))
                        addView(a.text("aparece en filtraciones públicas: no la uses y cambiala donde la tengas", 11f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(6)))
                    })
                }
            }
        }
    }

    // ------------------------------------------------------------------ links
    private fun links(): View {
        val c = page("LINK.CHK", "リンク", "verificador de links")
        val toggle = a.text(if (a.prefs.antiPhishing) "[x] anti-phishing en notificaciones" else "[ ] anti-phishing en notificaciones", 12f, if (a.prefs.antiPhishing) T.p.primary else T.p.muted, mono = true)
        toggle.setOnClickListener { a.prefs.antiPhishing = !a.prefs.antiPhishing; NotifStore.service?.let { NotifStore.rebuild(it) }; show("links") }
        c.addView(toggle, lp().m(t = a.dp(2), b = a.dp(10)))
        val bar = a.hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.card(a, 24); setPadding(a.dp(16), a.dp(2), a.dp(8), a.dp(2)) }
        bar.addView(a.text(">", 14f, T.p.accent, mono = true), lp(WRAP, WRAP).m(r = a.dp(8)))
        val et = EditText(a).apply {
            hint = "pegá un link"; typeface = Fonts.mono(a); textSize = 12f; setTextColor(T.p.text); setHintTextColor(T.p.muted); background = null
            isSingleLine = true; setPadding(0, a.dp(10), 0, a.dp(10))
        }
        bar.addView(et, lp(0, WRAP, 1f))
        bar.addView(a.act("pegar") { a.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.let { et.setText(it) } })
        c.addView(bar, lp())
        val result = a.vbox(Gravity.CENTER_HORIZONTAL)
        c.addView(a.act("analizar", 1) { analyze(et.text.toString(), result); a.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(et.windowToken, 0) }, lp(WRAP, WRAP).m(t = a.dp(10)).also { it.gravity = Gravity.CENTER_HORIZONTAL })
        c.addView(result, lp().m(t = a.dp(10)))
        c.addView(a.text("análisis local · el link no se envía a nadie", 9f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(12)))
        pendingLink?.let { et.setText(it); pendingLink = null; result.post { analyze(it, result) } }
        return scroll(c)
    }

    private fun analyze(url: String, out: LinearLayout) {
        out.removeAllViews()
        if (url.isBlank()) return
        val u = LinkCheck.extract(url).firstOrNull() ?: url.trim()
        val r = LinkCheck.analyze(u)
        val col = when (r.level) { 2 -> T.p.danger; 1 -> T.p.accent; else -> T.p.primary }
        out.addView(ring(r.score / 100f, col, "${r.score}%", "riesgo", 150, 11f))
        out.addView(a.text(r.verdict, 22f, col, bold = true, center = true), lp().m(t = a.dp(8)))
        out.addView(a.text(if (r.level == 2) "no lo abras · probable robo de datos" else if (r.level == 1) "abrilo solo si confiás en quien lo mandó" else "no se encontraron señales de estafa", 10f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(4)))
        val k = card()
        for ((lvl, txt) in r.reasons) {
            val rr = a.hbox(Gravity.CENTER_VERTICAL).apply { setPadding(0, a.dp(5), 0, a.dp(5)) }
            val c2 = when (lvl) { 2 -> T.p.danger; 1 -> T.p.accent; else -> T.p.primary }
            rr.addView(a.icon(if (lvl == 0) R.drawable.ic_check else if (lvl == 2) R.drawable.ic_x else R.drawable.ic_warn, c2, 14), lp(a.dp(14), a.dp(14)).m(r = a.dp(10)))
            rr.addView(a.text(txt, 12f), lp(0, WRAP, 1f))
            k.addView(rr)
        }
        out.addView(k, lp().m(t = a.dp(12)))
        val acts = a.btnRow()
        acts.addView(a.act("no abrir", 1) { out.removeAllViews() }, lp(WRAP, WRAP).m(r = a.dp(8)))
        acts.addView(a.act("abrir igual") { a.open(Intent(Intent.ACTION_VIEW, Uri.parse(if (u.contains("://")) u else "https://$u"))) }, lp(WRAP, WRAP).m(r = a.dp(8)))
        acts.addView(a.act("copiar") { a.copy(u) })
        out.addView(acts, lp(WRAP, WRAP).m(t = a.dp(12)))
    }

    // ------------------------------------------------------------------ registro
    private fun log(): View {
        val c = page("ACCESS.LOG", "記録", "registro de accesos")
        val tg = a.text((if (a.prefs.intruderPhoto) "[x]" else "[ ]") + " foto del intruso (3 pin fallidos)", 12f, if (a.prefs.intruderPhoto) T.p.primary else T.p.muted, mono = true)
        tg.setOnClickListener {
            if (!a.prefs.intruderPhoto && a.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                a.requestPermissions(arrayOf(Manifest.permission.CAMERA), MainActivity.REQ_CAM); return@setOnClickListener
            }
            a.prefs.intruderPhoto = !a.prefs.intruderPhoto; show("log")
        }
        c.addView(tg, lp().m(t = a.dp(2), b = a.dp(10)))
        val events = AccessLog.list(a)
        val intr = events.firstOrNull { it.kind == "intruso" && it.photo != null }
        val df = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
        if (intr != null) {
            val k = a.hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.card(a, 22, withAlpha(T.p.danger, 0x99), T.p.danger, 0x1C); setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12)) }
            val img = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = Bg.pill(a, T.p.surface, T.p.danger, 18); clipToOutline = true }
            k.addView(img, lp(a.dp(92), a.dp(92)).m(r = a.dp(14)))
            BG.execute { val b = Vault.loadPhoto(a, intr.photo!!); MAIN.post { b?.let { img.setImageBitmap(it) } } }
            val col = a.vbox()
            col.addView(a.text("intruso detectado", 15f))
            col.addView(a.text("${df.format(Date(intr.t))} · ${intr.detail}\nintentó abrir: ${intr.what}", 10f, T.p.muted, mono = true).apply { setLineSpacing(a.dp(2).toFloat(), 1f) }, lp().m(t = a.dp(4)))
            val ac = a.btnRow()
            ac.addView(a.act("ver foto", 1, T.p.danger) {
                BG.execute { val b = Vault.loadPhoto(a, intr.photo!!); MAIN.post { if (b != null) a.sheet.custom("foto del intruso", ImageView(a).apply { setImageBitmap(b); adjustViewBounds = true }) } }
            }, lp(WRAP, WRAP).m(r = a.dp(8)))
            ac.addView(a.act("borrar") { Vault.deletePhoto(a, intr.photo!!); AccessLog.add(a, true, "sistema", "registro", "foto borrada"); show("log") })
            col.addView(ac, lp().m(t = a.dp(8)))
            k.addView(col, lp(0, WRAP, 1f))
            c.addView(k, lp())
        }
        c.addView(sectionLabel("últimos eventos"))
        if (events.isEmpty()) c.addView(a.text("sin eventos todavía", 11f, T.p.muted, mono = true, center = true))
        events.take(30).forEachIndexed { i, e ->
            val r = a.hbox(Gravity.TOP)
            val col = when { e.kind == "intruso" || !e.ok -> T.p.danger; e.kind == "invitado" -> T.p.secondary; e.kind == "panico" -> T.p.accent; else -> T.p.primary }
            val rail = a.vbox(Gravity.CENTER_HORIZONTAL)
            rail.addView(FrameLayout(a).apply {
                background = Bg.circle(a, 0, col)
                addView(a.icon(when { !e.ok -> R.drawable.ic_x; e.kind == "invitado" -> R.drawable.ic_guest; e.kind == "panico" -> R.drawable.ic_ghost; else -> R.drawable.ic_check }, col, 12), flp(a.dp(12), a.dp(12), Gravity.CENTER))
            }, lp(a.dp(26), a.dp(26)))
            if (i < minOf(events.size, 30) - 1) rail.addView(View(a).apply { setBackgroundColor(T.p.line) }, lp(a.dp(1), 0, 1f).m(t = a.dp(4)))
            r.addView(rail, lp(a.dp(26), MATCH).m(r = a.dp(12)))
            val cc = a.vbox()
            val top = a.hbox(); top.addView(a.text(e.detail, 13f, lines = 1), lp(0, WRAP, 1f)); top.addView(a.text(df.format(Date(e.t)), 10f, T.p.muted, mono = true))
            cc.addView(top); cc.addView(a.text(e.what, 10f, T.p.muted, mono = true), lp().m(t = a.dp(2)))
            r.addView(cc, lp(0, WRAP, 1f).m(b = a.dp(10)))
            r.setPadding(0, a.dp(2), 0, 0)
            c.addView(r, lp())
        }
        if (events.isNotEmpty()) c.addView(a.act("borrar registro") { a.pin.ask("borrar registro", "registro", onOk = { AccessLog.clear(a); show("log") }) }, lp(WRAP, WRAP).m(t = a.dp(10)).also { it.gravity = Gravity.CENTER_HORIZONTAL })
        return scroll(c)
    }

    internal fun loading(): View = a.vbox(Gravity.CENTER_HORIZONTAL).apply {
        addView(RingView(a).apply { color = T.p.primary; strokeDp = 4f; layoutParams = lp(a.dp(70), a.dp(70)); post { animateTo(0.9f, 2500) } })
        addView(a.text("analizando…", 11f, T.p.muted, mono = true), lp(WRAP, WRAP).m(t = a.dp(10)))
        setPadding(0, a.dp(40), 0, 0)
    }

    override fun onShow() {
        if (report == null && !scanning) scanAll()
        show(sub)
    }

    override fun onHide() { if (sub == "vault" || sub == "totp") sub = "hub" }
}

/** Contenedor que acomoda chips en varias líneas. */
class FlowLayout(ctx: android.content.Context) : android.view.ViewGroup(ctx) {
    private val gap = ctx.dp(6)
    var center = false
    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        var x = 0; var y = 0; var rowH = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == GONE) continue
            measureChild(c, MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), hs)
            if (x + c.measuredWidth > w && x > 0) { x = 0; y += rowH + gap; rowH = 0 }
            x += c.measuredWidth + gap; rowH = maxOf(rowH, c.measuredHeight)
        }
        setMeasuredDimension(w, y + rowH)
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        var y = 0; var i = 0
        while (i < childCount) {
            // armar una línea
            var x = 0; var rowH = 0; var j = i
            while (j < childCount) {
                val c = getChildAt(j)
                if (c.visibility == GONE) { j++; continue }
                if (x + c.measuredWidth > w && x > 0) break
                x += c.measuredWidth + gap; rowH = maxOf(rowH, c.measuredHeight); j++
            }
            var cx = if (center) ((w - (x - gap)) / 2).coerceAtLeast(0) else 0
            for (k in i until j) {
                val c = getChildAt(k)
                if (c.visibility == GONE) continue
                val cw = minOf(c.measuredWidth, w)
                c.layout(cx, y + (rowH - c.measuredHeight) / 2, cx + cw, y + (rowH - c.measuredHeight) / 2 + c.measuredHeight)
                cx += cw + gap
            }
            y += rowH + gap; i = if (j == i) i + 1 else j
        }
    }
    override fun generateLayoutParams(p: android.view.ViewGroup.LayoutParams?) = android.view.ViewGroup.LayoutParams(p)
    override fun generateDefaultLayoutParams() = android.view.ViewGroup.LayoutParams(WRAP, WRAP)
}
