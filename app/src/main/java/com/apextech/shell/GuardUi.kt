package com.apextech.shell

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pantallas de protección activa del escudo y herramientas de red del lab. */
class GuardUi(private val a: MainActivity, private val s: ShieldPage) {
    private val hm = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dm = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())

    private fun lc(l: Int) = when { l >= 3 -> T.p.danger; l == 2 -> T.p.accent; l == 1 -> T.p.secondary; else -> T.p.primary }
    private fun centered() = lp(WRAP, WRAP).also { it.gravity = Gravity.CENTER_HORIZONTAL }
    private fun hideKb(v: View) = a.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0)

    private fun field(hint: String, initial: String = ""): EditText = EditText(a).apply {
        this.hint = hint; setText(initial); typeface = Fonts.mono(a); textSize = 13f; isSingleLine = true
        setTextColor(T.p.text); setHintTextColor(T.p.muted)
        background = Bg.pill(a, withAlpha(T.p.primary, 0x08), T.p.lineStrong, 16); setPadding(a.dp(14), a.dp(11), a.dp(14), a.dp(11))
    }

    private fun note(level: Int, text: String): View = a.hbox(Gravity.TOP).apply {
        setPadding(0, a.dp(5), 0, a.dp(5))
        addView(a.icon(if (level == 0) R.drawable.ic_check else if (level >= 2) R.drawable.ic_x else R.drawable.ic_warn, lc(level), 14), lp(a.dp(14), a.dp(14)).m(r = a.dp(10), t = a.dp(1)))
        addView(a.text(text, 12f), lp(0, WRAP, 1f))
    }

    private fun kv(k: String, v: String, color: Int = T.p.text): View = a.hbox(Gravity.TOP).apply {
        setPadding(0, a.dp(4), 0, a.dp(4))
        addView(a.text(k, 10.5f, T.p.muted, mono = true), lp(a.dp(104), WRAP))
        addView(a.text(v, 11.5f, color, mono = true).apply { setTextIsSelectable(true) }, lp(0, WRAP, 1f))
    }

    private fun toggle(label: String, on: Boolean, onClick: () -> Unit): View = a.text((if (on) "[x] " else "[ ] ") + label, 12f, if (on) T.p.primary else T.p.muted, mono = true).apply {
        setPadding(0, a.dp(6), 0, a.dp(6)); setOnClickListener { a.fx.tap(it); onClick() }
    }

    private fun bigSwitch(on: Boolean, title: String, sub: String, onClick: () -> Unit): View = s.card(24, if (on) T.p.primary else 0).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        addView(FrameLayout(a).apply {
            background = Bg.circle(a, if (on) withAlpha(T.p.primary, 0x22) else 0, if (on) T.p.primary else T.p.lineStrong, 2f)
            addView(a.icon(R.drawable.ic_power, if (on) T.p.primary else T.p.muted, 30), flp(a.dp(30), a.dp(30), Gravity.CENTER))
        }, lp(a.dp(76), a.dp(76)).m(t = a.dp(6)))
        addView(a.text(title, 16f, if (on) T.p.primary else T.p.text, center = true), lp().m(t = a.dp(10)))
        addView(a.text(sub, 10f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(4), b = a.dp(4)))
        setOnClickListener { a.fx.tap(it); onClick() }
    }

    fun askNotifications() {
        if (Ui.isTiramisu && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            a.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), MainActivity.REQ_NOTIF)
    }

    // =================================================================== QR seguro
    private var qr: QrInspect.Kind? = null

    fun scanQr() = QrScan.scan(a, onResult = { handleQr(it) }, onError = { a.flash(it, true) })

    fun handleQr(raw: String) {
        when (val k = QrInspect.inspect(raw)) {
            is QrInspect.Kind.Audit -> s.audit.open(k.raw)
            is QrInspect.Kind.Pair -> s.link.pairFrom(k.raw)
            is QrInspect.Kind.Otp -> openTotp { addTotp(k.uri) }
            else -> { qr = k; a.go("escudo"); s.show("qr") }
        }
    }

    fun qrView(): View {
        val c = s.page("QR.SAFE", "安全", "qr seguro")
        val k = qr
        if (k == null) {
            c.addView(s.card(24).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(a.icon(R.drawable.ic_scan, T.p.primary, 34), lp(a.dp(34), a.dp(34)).m(t = a.dp(6)))
                addView(a.text("escaneá cualquier qr antes de abrirlo", 14f, center = true), lp().m(t = a.dp(10)))
                addView(a.text("menús, estacionamientos, facturas, wifi: apex te dice qué hay detrás y si es una estafa", 10f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(4)))
                addView(a.act("escanear", 1) { scanQr() }, lp(WRAP, WRAP).m(t = a.dp(14), b = a.dp(6)))
            }, lp())
            return s.scroll(c)
        }
        when (k) {
            is QrInspect.Kind.Link -> {
                val r = k.check; val col = when (r.level) { 2 -> T.p.danger; 1 -> T.p.accent; else -> T.p.primary }
                c.addView(s.ring(r.score / 100f, col, "${r.score}%", "riesgo", 130, 10f), centered())
                c.addView(a.text(r.verdict, 20f, col, bold = true, center = true), lp().m(t = a.dp(8)))
                c.addView(a.text(k.url, 11f, T.p.muted, mono = true, center = true).apply { setTextIsSelectable(true) }, lp().m(t = a.dp(6)))
                c.addView(s.card().apply { for ((l, t) in r.reasons) addView(note(l, t)) }, lp().m(t = a.dp(12)))
                if (r.level >= 1) c.addView(a.text("en la calle, revisá que el qr no sea una calcomanía pegada encima del original", 10f, T.p.accent, mono = true, center = true), lp().m(t = a.dp(8)))
                val b = a.btnRow()
                b.addView(a.act(if (r.level == 2) "no abrir" else "cerrar", 1) { qr = null; s.show("qr") }, lp(WRAP, WRAP).m(r = a.dp(8)))
                b.addView(a.act("abrir", 2, if (r.level == 2) T.p.danger else T.p.primary) { a.open(Intent(Intent.ACTION_VIEW, Uri.parse(k.url))) }, lp(WRAP, WRAP).m(r = a.dp(8)))
                b.addView(a.act("copiar") { a.copy(k.url) })
                c.addView(b, lp().m(t = a.dp(14)))
            }
            is QrInspect.Kind.Wifi -> {
                val bad = k.security == "abierta" || k.security == "wep"
                c.addView(s.card(24, if (bad) T.p.accent else 0).apply {
                    addView(a.text(k.ssid, 18f), lp())
                    addView(kv("seguridad", k.security, if (bad) T.p.accent else T.p.primary))
                    if (k.hidden) addView(kv("red", "oculta"))
                    k.password?.let { addView(kv("contraseña", it)) }
                    addView(note(if (bad) 2 else 0, if (bad) "red insegura: cualquiera cerca puede ver tu tráfico. usá vpn o datos" else "red con contraseña y cifrado"))
                }, lp())
                val b = a.btnRow()
                k.password?.let { pw -> b.addView(a.act("copiar clave", 1) { a.copy(pw) }, lp(WRAP, WRAP).m(r = a.dp(8))) }
                b.addView(a.act("ajustes wifi", 2) { a.open(Intent(Settings.Panel.ACTION_WIFI)) })
                c.addView(b, lp().m(t = a.dp(12)))
            }
            is QrInspect.Kind.Phone -> {
                val prem = QrInspect.premium(k.number)
                c.addView(s.card(24, if (prem) T.p.danger else 0).apply {
                    addView(a.text(if (k.sms) "mandar sms" else "llamar", 12f, T.p.muted, mono = true))
                    addView(a.text(k.number, 20f), lp().m(t = a.dp(4)))
                    k.body?.let { addView(kv("mensaje", it)) }
                    addView(note(if (prem) 2 else 1, if (prem) "número corto o de tarifa especial: puede cobrarte o suscribirte a servicios" else "verificá que el número sea de quien dice ser"))
                }, lp())
            }
            is QrInspect.Kind.Mail -> c.addView(s.card().apply { addView(kv("correo", k.to)); addView(note(1, "verificá el dominio del correo antes de mandar datos")) }, lp())
            is QrInspect.Kind.Text -> c.addView(s.card().apply {
                addView(a.label("texto"))
                addView(a.text(k.text, 13f, mono = true).apply { setTextIsSelectable(true) }, lp().m(t = a.dp(8)))
                if (Regex("(?i)(seed|mnemonic|private key|\\b(?:[a-z]+\\s){11,23}[a-z]+\\b)").containsMatchIn(k.text)) addView(note(2, "parece una frase semilla o clave: nunca la compartas"))
            }, lp())
            else -> {}
        }
        c.addView(a.act("escanear otro", 0) { scanQr() }, centered().m(t = a.dp(14)))
        return s.scroll(c)
    }

    // =================================================================== 2FA
    fun openTotp(then: (() -> Unit)? = null) = a.pin.ask("autenticador 2fa", "2fa", onOk = { a.go("escudo"); s.show("totp"); then?.invoke() })

    private fun addTotp(uri: String) {
        val acc = Totp.parse(uri) ?: run { a.flash("código 2fa inválido", true); return }
        val l = Totp.load(a); l += acc; Totp.save(a, l)
        a.flash("> ${acc.issuer.ifEmpty { acc.name }} agregado")
        if (s.sub == "totp") s.show("totp")
    }

    fun totpView(): View {
        val c = s.page("2FA", "認証", "autenticador")
        c.addView(a.text("códigos cifrados con aes-256 · protegidos con tu pin", 10f, T.p.muted, mono = true, center = true), lp())
        val accs = Totp.load(a)
        val b = a.btnRow()
        b.addView(a.act("escanear qr", 1) { QrScan.scan(a, onResult = { r -> if (r.startsWith("otpauth", true)) addTotp(r) else a.flash("ese qr no es de 2fa", true) }, onError = { a.flash(it, true) }) }, lp(WRAP, WRAP).m(r = a.dp(8)))
        b.addView(a.act("cargar clave", 2) { manualTotp() })
        c.addView(b, lp().m(t = a.dp(10), b = a.dp(12)))
        if (accs.isEmpty()) c.addView(a.text("en cada servicio, activá la verificación en dos pasos y elegí \"app de autenticación\": escaneá el qr que te muestran", 11f, T.p.muted, mono = true, center = true).apply { setLineSpacing(a.dp(2).toFloat(), 1f) })
        val tick = ArrayList<() -> Unit>()
        for (acc in accs) {
            val row = a.hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.card(a, 20); setPadding(a.dp(14), a.dp(12), a.dp(12), a.dp(12)) }
            val col = a.vbox()
            col.addView(a.text(acc.issuer.ifEmpty { acc.name }, 12f, T.p.muted, lines = 1))
            val code = a.text("", 26f, T.p.primary, mono = true, bold = true).apply { letterSpacing = 0.12f }
            col.addView(code, lp().m(t = a.dp(2)))
            if (acc.issuer.isNotEmpty() && acc.name.isNotEmpty()) col.addView(a.text(acc.name, 10f, T.p.muted, mono = true, lines = 1))
            row.addView(col, lp(0, WRAP, 1f))
            val ring = RingView(a).apply { color = T.p.primary; strokeDp = 3f; textSizeSp = 10f }
            row.addView(ring, lp(a.dp(38), a.dp(38)))
            val paint = {
                val v = Totp.code(acc); code.text = if (v.length == 6) v.substring(0, 3) + " " + v.substring(3) else v
                val rem = Totp.remaining(acc); ring.progress = rem; ring.text = "${(rem * acc.period).toInt() + 1}"
                ring.color = if (rem < 0.2f) T.p.danger else T.p.primary; code.setTextColor(if (rem < 0.2f) T.p.accent else T.p.primary); ring.invalidate()
            }
            paint(); tick += paint
            row.setOnClickListener {
                val v = Totp.code(acc)
                val cm = a.getSystemService(ClipboardManager::class.java); cm.setPrimaryClip(ClipData.newPlainText("2fa", v))
                a.flash("> código copiado · se borra en 30 s")
                MAIN.postDelayed({ try { if (cm.primaryClip?.getItemAt(0)?.text?.toString() == v) cm.clearPrimaryClip() } catch (e: Exception) { } }, 30_000)
            }
            row.setOnLongClickListener {
                a.sheet.menu(acc.issuer.ifEmpty { acc.name }, listOf(
                    Sheet.Row("renombrar", 0, R.drawable.ic_code) { a.sheet.input("nombre", acc.issuer) { n -> val l = Totp.load(a); l.firstOrNull { it.id == acc.id }?.issuer = n.trim(); Totp.save(a, l); s.show("totp") } },
                    Sheet.Row("borrar", T.p.danger, R.drawable.ic_trash) { a.pin.ask("borrar 2fa", acc.issuer, onOk = { Totp.save(a, Totp.load(a).filter { it.id != acc.id }); s.show("totp") }) }
                )); true
            }
            c.addView(row, lp().m(b = a.dp(8)))
        }
        if (accs.isNotEmpty()) c.addView(a.text("tocá para copiar · mantené para renombrar o borrar\nantes de borrar un código, desactivá el 2fa en ese servicio", 9.5f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(6)))
        val loop = object : Runnable { override fun run() { if (s.sub != "totp" || !c.isAttachedToWindow) return; tick.forEach { it() }; MAIN.postDelayed(this, 1000) } }
        MAIN.postDelayed(loop, 1000)
        return s.scroll(c)
    }

    private fun manualTotp() {
        val v = a.vbox()
        val iss = field("servicio (ej: github)"); val acc = field("cuenta (opcional)"); val sec = field("clave secreta (base32)")
        v.addView(iss, lp()); v.addView(acc, lp().m(t = a.dp(8))); v.addView(sec, lp().m(t = a.dp(8)))
        v.addView(a.act("guardar", 1) {
            val x = Totp.manual(iss.text.toString().trim(), acc.text.toString().trim(), sec.text.toString())
            if (x == null) { a.flash("clave inválida", true); return@act }
            val l = Totp.load(a); l += x; Totp.save(a, l); hideKb(sec); a.sheet.dismiss(); s.show("totp")
        }, lp(WRAP, WRAP).m(t = a.dp(12)))
        a.sheet.custom("cargar clave 2fa", v)
    }

    // =================================================================== analizador de apk
    private var apk: ApkInspect.R? = null

    fun inspectApk(uri: Uri) {
        a.go("escudo"); apk = null; s.show("apk")
        BG.execute {
            val r = try { ApkInspect.inspect(a, uri) } catch (e: Exception) { null }
            MAIN.post { apk = r; if (r == null) a.flash("no se pudo leer el apk", true); if (s.sub == "apk") s.show("apk") }
        }
    }

    fun pickApk() {
        @Suppress("DEPRECATION")
        a.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/vnd.android.package-archive"), MainActivity.REQ_APK)
    }

    fun apkView(): View {
        val c = s.page("APK.SCAN", "検査", "analizador de apk")
        val r = apk
        if (r == null) {
            c.addView(s.card(24).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(a.icon(R.drawable.ic_apk, T.p.primary, 32), lp(a.dp(32), a.dp(32)).m(t = a.dp(6)))
                addView(a.text("revisá un apk antes de instalarlo", 14f, center = true), lp().m(t = a.dp(10)))
                addView(a.text("también podés tocar un .apk en descargas y elegir \"apex shell\" para abrirlo", 10f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(4)))
                addView(a.act("elegir apk", 1) { pickApk() }, lp(WRAP, WRAP).m(t = a.dp(14), b = a.dp(6)))
            }, lp())
            return s.scroll(c)
        }
        val col = when { r.score >= 12 || r.sameSigner == false -> T.p.danger; r.score >= 6 -> T.p.accent; else -> T.p.primary }
        c.addView(s.ring((r.score / 30f).coerceIn(0.03f, 1f), col, "${r.score}", "riesgo", 120, 9f), centered())
        c.addView(a.text(r.label, 18f, center = true), lp().m(t = a.dp(8)))
        c.addView(a.text("${r.pkg}\nv${r.version}${r.installedVersion?.let { " · instalada: v$it" } ?: " · no instalada"}", 10f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(4)))
        c.addView(s.card().apply { for ((l, t) in r.notes) addView(note(l, t)) }, lp().m(t = a.dp(12)))
        c.addView(s.card().apply {
            addView(kv("tamaño", SysStats.fmtBytes(r.sizeBytes))); addView(kv("android", "apunta a ${PermLab.sdkName(r.targetSdk)}"))
            r.certSubject?.let { addView(kv("firma", Regex("CN=([^,]+)").find(it)?.groupValues?.get(1) ?: it, if (r.debugCert) T.p.danger else T.p.text)) }
            r.certSha?.let { addView(kv("cert sha-256", it)) }
            addView(kv("apk sha-256", r.sha256))
        }, lp().m(t = a.dp(8)))
        c.addView(s.sectionLabel("permisos · ${r.perms.size}"))
        c.addView(s.card().apply {
            for ((p, risky) in r.perms.take(40)) addView(a.text((if (risky) "● " else "○ ") + p.substringAfterLast('.').lowercase().replace('_', ' '), 11.5f, if (risky) T.p.accent else T.p.muted, mono = true).apply { setPadding(0, a.dp(3), 0, a.dp(3)) })
            if (r.perms.size > 40) addView(a.text("+${r.perms.size - 40} más", 10f, T.p.muted, mono = true))
        }, lp())
        c.addView(a.text(if (col == T.p.danger) "recomendación: no lo instales" else if (col == T.p.accent) "instalalo solo si confiás en el origen" else "no se ven señales de riesgo", 13f, col, center = true), lp().m(t = a.dp(14)))
        c.addView(a.text("para instalarlo, abrilo desde descargas con el instalador de android", 9.5f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(4)))
        c.addView(a.act("analizar otro", 0) { apk = null; pickApk() }, centered().m(t = a.dp(12)))
        return s.scroll(c)
    }

    // =================================================================== vigilante
    fun watchView(): View {
        val c = s.page("WATCHDOG", "監視", "vigilante de cambios")
        val snap = try { org.json.JSONObject(a.prefs.sp.getString("watch_snap", "{}")) } catch (e: Exception) { org.json.JSONObject() }
        val at = a.prefs.sp.getLong("watch_at", 0)
        c.addView(s.card(24).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(a.icon(R.drawable.ic_eye, T.p.primary, 28), lp(a.dp(28), a.dp(28)).m(t = a.dp(4)))
            addView(a.text("revisa cada 15 minutos aunque no abras apex", 13f, center = true), lp().m(t = a.dp(8)))
            addView(a.text(if (at == 0L) "todavía no revisó" else "última revisión: ${dm.format(Date(at))}", 10f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(4)))
            addView(a.act("revisar ahora", 1) { BG.execute { val e = Watchdog.run(a); MAIN.post { a.flash(if (e.isEmpty()) "> sin cambios" else "> ${e.size} cambios detectados", e.isNotEmpty()); if (s.sub == "watch") s.show("watch") } } }, lp(WRAP, WRAP).m(t = a.dp(12), b = a.dp(4)))
        }, lp())
        c.addView(toggle("avisarme con una notificación", a.prefs.watch) { a.prefs.watch = !a.prefs.watch; if (a.prefs.watch) askNotifications(); s.show("watch") }, lp().m(t = a.dp(8)))
        c.addView(s.sectionLabel("qué vigila ahora"))
        fun names(k: String): List<String> = snap.optJSONArray(k)?.let { arr -> (0 until arr.length()).map { arr.getString(it) } } ?: emptyList()
        fun lbl(p: String) = try { a.packageManager.getApplicationLabel(a.packageManager.getApplicationInfo(p, 0)).toString() } catch (e: Exception) { p }
        c.addView(s.card().apply {
            addView(kv("accesibilidad", names("acc").joinToString("\n") { lbl(it) }.ifEmpty { "ninguna ✓" }, if (names("acc").isEmpty()) T.p.primary else T.p.accent))
            addView(kv("leen avisos", names("nl").joinToString("\n") { lbl(it) }.ifEmpty { "ninguna ✓" }))
            addView(kv("administradores", names("adm").joinToString("\n") { lbl(it) }.ifEmpty { "ninguno ✓" }))
            addView(kv("instalan apps", names("unk").joinToString("\n") { lbl(it) }.ifEmpty { "ninguna ✓" }))
            addView(kv("certificados", names("ca").joinToString("\n").ifEmpty { "ninguno de usuario ✓" }, if (names("ca").isEmpty()) T.p.primary else T.p.danger))
            addView(kv("depuración usb", if (snap.optBoolean("adb")) "activa ⚠" else "apagada ✓", if (snap.optBoolean("adb")) T.p.accent else T.p.primary))
            addView(kv("sim", snap.optString("sim").substringAfter('|').ifEmpty { "sin sim" }))
        }, lp())
        val evs = Watchdog.events(a.prefs)
        val h = a.hbox(Gravity.CENTER_VERTICAL); h.addView(s.sectionLabel("cambios detectados · ${evs.size}"), lp(0, WRAP, 1f))
        if (evs.isNotEmpty()) h.addView(a.act("limpiar") { Watchdog.clear(a.prefs); s.show("watch") })
        c.addView(h, lp())
        if (evs.isEmpty()) c.addView(a.text("sin cambios sospechosos", 11f, T.p.muted, mono = true, center = true))
        for (e in evs.take(30)) c.addView(s.row(if (e.sev >= 3) R.drawable.ic_warn else R.drawable.ic_eye, e.title, "${dm.format(Date(e.t))} · ${e.detail}", lc(e.sev)), lp().m(b = a.dp(6)))
        return s.scroll(c)
    }

    // =================================================================== alarma
    fun alarmView(): View {
        val c = s.page("ANTI.THEFT", "警報", "alarma antirrobo")
        val armed = AlarmService.armed; val trig = AlarmService.triggered
        if (trig) {
            c.addView(s.card(24, T.p.danger).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(a.icon(R.drawable.ic_warn, T.p.danger, 40), lp(a.dp(40), a.dp(40)).m(t = a.dp(6)))
                addView(a.text("¡alarma disparada!", 20f, T.p.danger, bold = true, center = true), lp().m(t = a.dp(10)))
                addView(a.act("desarmar con pin", 1, T.p.danger) { disarm() }, lp(WRAP, WRAP).m(t = a.dp(14), b = a.dp(6)))
            }, lp())
            return s.scroll(c)
        }
        c.addView(bigSwitch(armed, if (armed) "alarma armada" else "armar alarma", if (armed) "tocá para desarmar con tu pin" else "suena si mueven o desenchufan el teléfono") { if (armed) disarm() else arm() })
        if (!armed) {
            c.addView(toggle("al mover el teléfono", a.prefs.sp.getBoolean("alarm_motion", true)) { a.prefs.sp.edit().putBoolean("alarm_motion", !a.prefs.sp.getBoolean("alarm_motion", true)).apply(); s.show("alarm") }, lp().m(t = a.dp(10)))
            c.addView(toggle("al desenchufar el cargador", a.prefs.sp.getBoolean("alarm_power", true)) { a.prefs.sp.edit().putBoolean("alarm_power", !a.prefs.sp.getBoolean("alarm_power", true)).apply(); s.show("alarm") }, lp())
        }
        c.addView(s.card().apply {
            addView(a.label("cómo usarla"))
            addView(a.text("Armala y dejá el teléfono quieto: se activa a los 10 segundos. Sirve en un bar, la facultad o cargando en un lugar público. Si lo mueven o lo desenchufan suena fuerte al máximo volumen, aunque esté en silencio, y solo se apaga con tu PIN de Apex.", 11.5f).apply { setLineSpacing(a.dp(3).toFloat(), 1f) }, lp().m(t = a.dp(8)))
        }, lp().m(t = a.dp(12)))
        return s.scroll(c)
    }

    private fun arm() {
        if (!PinStore.has(a.prefs)) { a.pin.ask("", "crear pin", onOk = { arm() }); return }
        val motion = a.prefs.sp.getBoolean("alarm_motion", true); val power = a.prefs.sp.getBoolean("alarm_power", true)
        if (!motion && !power) { a.flash("elegí al menos un disparador", true); return }
        askNotifications()
        AlarmService.arm(a, motion, power)
        a.flash("> alarma armada · se activa en 10 s")
        MAIN.postDelayed({ if (s.sub == "alarm") s.show("alarm") }, 300)
    }

    fun disarm() = a.pin.ask("desarmar alarma", "alarma", onOk = { AlarmService.disarm(a); a.flash("> alarma desarmada"); MAIN.postDelayed({ if (s.sub == "alarm") s.show("alarm") }, 300) })

    // =================================================================== monitor de sistemas
    private var monBusy = false

    fun monitorView(): View {
        val c = s.page("MONITOR", "監視", "monitor de mis sistemas")
        val sites = SiteMonitor.sites(a.prefs); val st = SiteMonitor.state(a.prefs)
        val hist = SysAudit.history(a)
        val up = sites.count { st[it.url]?.up == true }
        c.addView(s.card(24).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(a.text(if (sites.isEmpty()) "--" else "$up/${sites.size}", 30f, if (up == sites.size) T.p.primary else T.p.danger, bold = true, center = true))
            addView(a.text("sistemas en línea · revisa cada hora", 10f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(4)))
            val at = a.prefs.sp.getLong("mon_at", 0)
            if (at > 0) addView(a.text("última revisión: ${dm.format(Date(at))}", 9.5f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(2)))
            val b = a.btnRow()
            b.addView(a.act(if (monBusy) "revisando…" else "revisar ahora", 1) {
                if (monBusy || sites.isEmpty()) return@act
                monBusy = true; s.show("monitor")
                BG.execute { try { SiteMonitor.runAll(a) } catch (e: Exception) { }; MAIN.post { monBusy = false; if (s.sub == "monitor") s.show("monitor") } }
            }, lp(WRAP, WRAP).m(r = a.dp(8)))
            b.addView(a.act("+ agregar", 2) { addSite() })
            addView(b, lp().m(t = a.dp(12), b = a.dp(4)))
        }, lp())
        c.addView(toggle("avisarme si se cae o vence el certificado", a.prefs.monitorAlerts) { a.prefs.monitorAlerts = !a.prefs.monitorAlerts; if (a.prefs.monitorAlerts) askNotifications(); s.show("monitor") }, lp().m(t = a.dp(8)))
        val fromAudits = hist.map { it.target }.distinct().filter { t -> sites.none { it.url == t } }
        if (fromAudits.isNotEmpty()) c.addView(a.act("agregar ${fromAudits.size} sistemas auditados", 2) {
            for (t in fromAudits) SiteMonitor.add(a.prefs, t, hist.first { it.target == t }.name); s.show("monitor")
        }, centered().m(t = a.dp(4)))
        c.addView(s.sectionLabel("sistemas · ${sites.size}"))
        if (sites.isEmpty()) c.addView(a.text("agregá las webs y sistemas de tus clientes", 11f, T.p.muted, mono = true, center = true))
        for (site in sites) {
            val x = st[site.url]
            val grade = hist.firstOrNull { it.target == site.url }?.grade
            val col = when { x == null -> T.p.muted; !x.up -> T.p.danger; x.certDays in 0..13 -> T.p.accent; else -> T.p.primary }
            val row = a.hbox(Gravity.CENTER_VERTICAL).apply { background = Bg.card(a, 18, if (x != null && !x.up) withAlpha(T.p.danger, 0x99) else T.p.line); setPadding(a.dp(12), a.dp(11), a.dp(12), a.dp(11)) }
            row.addView(View(a).apply { background = Bg.circle(a, col) }, lp(a.dp(10), a.dp(10)).m(r = a.dp(12)))
            val cc = a.vbox()
            cc.addView(a.text(site.name, 13f, lines = 1))
            cc.addView(a.text(if (x == null) "sin revisar" else listOfNotNull(if (x.up) "en línea · ${x.ms} ms" else "caído · ${if (x.code == 0) "sin respuesta" else "error ${x.code}"}",
                if (x.certDays > -999) "cert ${x.certDays} d" else null).joinToString(" · "), 9.5f, col, mono = true), lp().m(t = a.dp(2)))
            cc.addView(a.text(site.url.removePrefix("https://"), 9.5f, T.p.muted, mono = true, lines = 1))
            row.addView(cc, lp(0, WRAP, 1f))
            if (grade != null) row.addView(a.text(grade, 18f, when (grade) { "A", "B" -> T.p.primary; "C" -> T.p.accent; else -> T.p.danger }, bold = true), lp(WRAP, WRAP).m(l = a.dp(8)))
            row.setOnLongClickListener {
                a.sheet.menu(site.name, listOf(
                    Sheet.Row("abrir", 0, R.drawable.ic_globe) { a.open(Intent(Intent.ACTION_VIEW, Uri.parse(site.url))) },
                    Sheet.Row("quitar del monitor", T.p.danger, R.drawable.ic_trash) { SiteMonitor.remove(a.prefs, site.url); s.show("monitor") })); true
            }
            c.addView(row, lp().m(b = a.dp(6)))
        }
        if (sites.isNotEmpty()) c.addView(a.text("la letra es la nota de la última auditoría · mantené apretado para quitar", 9f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(6)))
        return s.scroll(c)
    }

    private fun addSite() {
        val v = a.vbox(); val u = field("https://mi-sistema.com"); val n = field("nombre (opcional)")
        v.addView(u, lp()); v.addView(n, lp().m(t = a.dp(8)))
        v.addView(a.act("agregar", 1) {
            if (!SiteMonitor.add(a.prefs, u.text.toString(), n.text.toString())) { a.flash("dirección inválida o repetida", true); return@act }
            hideKb(u); a.sheet.dismiss(); askNotifications(); s.show("monitor")
        }, lp(WRAP, WRAP).m(t = a.dp(12)))
        a.sheet.custom("agregar sistema", v)
    }

    // =================================================================== firewall
    private var fwTab = "vivo"

    fun startFirewall() {
        val i = VpnService.prepare(a)
        @Suppress("DEPRECATION")
        if (i != null) a.startActivityForResult(i, MainActivity.REQ_VPN) else onVpnReady()
    }

    fun onVpnReady() { GuardVpn.start(a); a.flash("> firewall activo"); MAIN.postDelayed({ if (s.sub == "fw") s.show("fw") }, 400) }

    fun fwView(): View {
        val c = s.page("FIREWALL", "防火壁", "firewall y conexiones")
        val on = FwStore.running
        c.addView(bigSwitch(on, if (on) "firewall activo" else "firewall apagado", if (on) "${FwStore.total} consultas · ${FwStore.blockedTotal} bloqueadas" else "vpn local: nada sale del teléfono hacia apextech") {
            if (on) { GuardVpn.stop(a); MAIN.postDelayed({ s.show("fw") }, 300) } else startFirewall()
        })
        val lp2 = a.getSystemService(android.net.ConnectivityManager::class.java).let { it.getLinkProperties(it.activeNetwork) }
        if (lp2?.isPrivateDnsActive == true && lp2.privateDnsServerName != null) c.addView(s.card(18, T.p.accent).apply {
            addView(note(1, "tenés dns privado fijo (${lp2.privateDnsServerName}): android lo usa por fuera del firewall. para que funcione, poné dns privado en \"automático\""))
        }, lp().m(t = a.dp(8)))
        val tabs = a.btnRow()
        for ((k, l) in listOf("vivo" to "en vivo", "apps" to "por app", "reglas" to "reglas")) tabs.addView(a.chip(l, fwTab == k) { fwTab = k; s.show("fw") }, lp(WRAP, WRAP).m(l = a.dp(3), r = a.dp(3)))
        if (on) tabs.addView(a.chip("mapa ◎", false, T.p.secondary) { s.show("map") }, lp(WRAP, WRAP).m(l = a.dp(3), r = a.dp(3)))
        c.addView(tabs, lp().m(t = a.dp(12), b = a.dp(10)))
        val list = a.vbox()
        c.addView(list, lp())
        val bd = FwStore.blockedDomains(a.prefs); val ba = FwStore.blockedApps(a.prefs)
        fun paint() {
            list.removeAllViews()
            when (fwTab) {
                "vivo" -> {
                    val rec = FwStore.recent(60)
                    if (rec.isEmpty()) list.addView(a.text(if (on) "esperando conexiones…" else "prendé el firewall para ver a qué se conecta cada app", 11f, T.p.muted, mono = true, center = true))
                    for (e in rec) list.addView(a.hbox(Gravity.CENTER_VERTICAL).apply {
                        setPadding(a.dp(4), a.dp(5), a.dp(4), a.dp(5))
                        addView(a.text(hm.format(Date(e.t)), 9.5f, T.p.muted, mono = true), lp(a.dp(40), WRAP))
                        val cc = a.vbox()
                        cc.addView(a.text(e.domain, 11.5f, if (e.blocked) T.p.danger else T.p.text, mono = true, lines = 1))
                        cc.addView(a.text(e.app + if (e.blocked) " · ${e.why}" else "", 9.5f, if (e.blocked) T.p.danger else T.p.muted, lines = 1))
                        addView(cc, lp(0, WRAP, 1f))
                        setOnClickListener { domainMenu(e.domain) }
                    }, lp())
                }
                "apps" -> {
                    val st = FwStore.apps.values.sortedByDescending { it.queries }
                    if (st.isEmpty()) list.addView(a.text("sin datos todavía", 11f, T.p.muted, mono = true, center = true))
                    for (x in st) list.addView(s.row(R.drawable.ic_apps, x.app, "${x.queries} consultas · ${x.blocked} bloqueadas · ${x.domains.size} dominios", if (x.blocked > 0) T.p.accent else T.p.primary) {
                        a.sheet.custom(x.app, a.vbox().apply {
                            for (d in x.domains.sorted().take(80)) addView(a.text(d, 11f, if (FwStore.isTracker(d) || d in bd) T.p.danger else T.p.text, mono = true).apply { setPadding(0, a.dp(3), 0, a.dp(3)); setOnClickListener { a.sheet.dismiss(); domainMenu(d) } })
                        })
                    }, lp().m(b = a.dp(6)))
                }
                else -> {
                    list.addView(toggle("bloquear rastreadores y publicidad (${FwStore.TRACKERS.size} redes)", a.prefs.fwTrackers) { a.prefs.fwTrackers = !a.prefs.fwTrackers; GuardVpn.reload(a); s.show("fw") })
                    list.addView(s.sectionLabel("apps sin internet · ${ba.size}"))
                    list.addView(a.act("+ elegir apps", 2) {
                        a.sheet.multi("cortar internet a…", a.apps.map { it.pkg to it.display }.distinctBy { it.first }.sortedBy { it.second.lowercase() }, ba) { sel -> FwStore.setBlockedApps(a.prefs, sel); GuardVpn.reload(a); s.show("fw") }
                    }, lp(WRAP, WRAP))
                    for (p in ba.sorted()) list.addView(a.text("● " + (a.apps.firstOrNull { it.pkg == p }?.display ?: p), 12f, T.p.danger).apply { setPadding(0, a.dp(5), 0, a.dp(5)) })
                    list.addView(s.sectionLabel("dominios bloqueados · ${bd.size}"))
                    list.addView(a.act("+ agregar dominio", 2) { a.sheet.input("bloquear dominio", "", "ej: ejemplo.com") { d -> val x = d.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/'); if (x.contains('.')) { FwStore.setBlockedDomains(a.prefs, bd + x); GuardVpn.reload(a); s.show("fw") } } }, lp(WRAP, WRAP))
                    for (d in bd.sorted()) list.addView(a.text("● $d", 12f, T.p.danger, mono = true).apply { setPadding(0, a.dp(5), 0, a.dp(5)); setOnClickListener { domainMenu(d) } })
                    list.addView(a.text("el bloqueo es por dns: apps que usan ip fija o su propio dns cifrado pueden saltearlo", 9.5f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(12)))
                }
            }
        }
        paint()
        var last = 0L
        FwStore.listener = { if (s.sub == "fw" && fwTab != "reglas" && System.currentTimeMillis() - last > 1500) { last = System.currentTimeMillis(); paint() } }
        return s.scroll(c)
    }

    private fun domainMenu(d: String) {
        val bd = FwStore.blockedDomains(a.prefs)
        a.sheet.menu(d, listOf(
            if (d in bd) Sheet.Row("desbloquear", T.p.primary, R.drawable.ic_check) { FwStore.setBlockedDomains(a.prefs, bd - d); GuardVpn.reload(a); s.show("fw") }
            else Sheet.Row("bloquear este dominio", T.p.danger, R.drawable.ic_x) { FwStore.setBlockedDomains(a.prefs, bd + d); GuardVpn.reload(a); s.show("fw") },
            Sheet.Row("whois del dominio", 0, R.drawable.ic_search) { whoisQuery = d; s.show("lab:whois") },
            Sheet.Row("copiar", 0, R.drawable.ic_copy) { a.copy(d) }))
    }

    // =================================================================== mapa de conexiones
    private var mapApp: String? = null
    private var mapSel: String? = null

    fun mapView(): View {
        val c = s.page("GEO.MAP", "地図", "mapa de conexiones")
        if (!FwStore.running) {
            c.addView(bigSwitch(false, "prendé el firewall", "el mapa se arma con las conexiones que pasan por el firewall") { startFirewall() })
            return s.scroll(c)
        }
        val all = FwStore.countries.values.toList()
        val stats = all.map { cs -> synchronized(cs) { Triple(cs.code, if (mapApp == null) cs.hits else cs.apps[mapApp] ?: 0, cs.trackers) } }.filter { it.second > 0 }.sortedByDescending { it.second }
        val total = stats.sumOf { it.second }.coerceAtLeast(1)
        val abroad = stats.filter { it.first != "AR" }.sumOf { it.second }
        c.addView(a.text("${stats.size} países · $total conexiones · ${abroad * 100 / total}% fuera de argentina", 10.5f, T.p.muted, mono = true, center = true), lp())
        val chips = a.btnRow()
        chips.addView(a.chip("todas", mapApp == null) { mapApp = null; mapSel = null; s.show("map") })
        val topApps = all.flatMap { cs -> synchronized(cs) { cs.apps.entries.map { it.key to it.value } } }.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
            .entries.sortedByDescending { it.value }.take(6)
        for ((app, _) in topApps) chips.addView(a.chip(app, mapApp == app) { mapApp = app; mapSel = null; s.show("map") })
        c.addView(chips, lp().m(t = a.dp(10)))
        val map = ConnMapView(a)
        map.animate = a.prefs.spin && !a.eco()
        map.dests = stats.map { ConnMapView.Dest(it.first, it.second, it.third) }
        map.selected = mapSel
        c.addView(map, lp().m(t = a.dp(10)))
        val detail = a.vbox()
        c.addView(detail, lp().m(t = a.dp(8)))
        fun showDetail(code: String) {
            mapSel = code; map.selected = code; detail.removeAllViews()
            val cs = FwStore.countries[code] ?: return
            synchronized(cs) {
                detail.addView(s.card(20, if (cs.trackers * 2 > cs.hits) T.p.danger else 0).apply {
                    addView(a.text("${WorldData.flag(code)}  ${WorldData.name(code)}", 16f))
                    addView(a.text("${cs.hits} conexiones · ${cs.trackers} a rastreadores", 10f, T.p.muted, mono = true), lp().m(t = a.dp(4)))
                    addView(a.label("apps"), lp().m(t = a.dp(10)))
                    for ((app, n) in cs.apps.entries.sortedByDescending { it.value }.take(8)) addView(kv(app, "$n"))
                    addView(a.label("dominios"), lp().m(t = a.dp(10)))
                    for (d in cs.domains.take(15)) addView(a.text(d, 11f, if (FwStore.isTracker(d)) T.p.danger else T.p.text, mono = true).apply { setPadding(0, a.dp(3), 0, a.dp(3)); setOnClickListener { domainMenu(d) } })
                }, lp())
            }
        }
        map.onSelect = { showDetail(it) }
        mapSel?.let { showDetail(it) }
        c.addView(s.sectionLabel("países"))
        for ((code, n, tr) in stats.take(30)) {
            val row = a.hbox(Gravity.CENTER_VERTICAL).apply { setPadding(a.dp(4), a.dp(7), a.dp(4), a.dp(7)) }
            row.addView(a.text(WorldData.flag(code), 16f), lp(a.dp(28), WRAP))
            val col = a.vbox()
            col.addView(a.text(WorldData.name(code), 12.5f, if (tr * 2 > n) T.p.danger else T.p.text, lines = 1))
            val ratio = (n.toFloat() / stats.first().second).coerceIn(0.03f, 1f)
            col.addView(a.hbox().apply {
                background = Bg.pill(a, T.p.line)
                addView(View(a).apply { background = Bg.pill(a, if (code == "AR") T.p.primary else if (tr * 2 > n) T.p.danger else T.p.secondary) }, lp(0, MATCH, ratio))
                addView(View(a), lp(0, MATCH, 1f - ratio + 0.0001f))
            }, lp(MATCH, a.dp(3)).m(t = a.dp(5)))
            row.addView(col, lp(0, WRAP, 1f))
            row.addView(a.text("${n * 100 / total}%", 11f, T.p.muted, mono = true), lp(a.dp(44), WRAP).m(l = a.dp(10)))
            row.setOnClickListener { a.fx.tap(it); showDetail(code); (c.parent as? android.widget.ScrollView)?.smoothScrollTo(0, 0) }
            c.addView(row, lp())
        }
        c.addView(a.text("el país sale de la ip del servidor: con cdns (cloudflare, akamai) suele marcar el servidor más cercano, no la sede de la empresa. la ubicación se calcula en el teléfono, sin enviar ips a nadie.", 9.5f, T.p.muted, mono = true, center = true).apply { setLineSpacing(a.dp(2).toFloat(), 1f) }, lp().m(t = a.dp(12)))
        var last = 0L
        FwStore.listener = { if (s.sub == "map" && System.currentTimeMillis() - last > 3000) { last = System.currentTimeMillis()
            val fresh = FwStore.countries.values.map { cs -> synchronized(cs) { ConnMapView.Dest(cs.code, if (mapApp == null) cs.hits else cs.apps[mapApp] ?: 0, cs.trackers) } }.filter { it.hits > 0 }.sortedByDescending { it.hits }
            map.dests = fresh } }
        return s.scroll(c)
    }

    // =================================================================== herramientas de red (lab)
    private var whoisQuery = ""

    fun netTool(id: String): View = when (id) { "ping" -> ping(); "trace" -> trace(); "whois" -> whois(); "speed" -> speed(); else -> dnsChk() }

    private fun console(): Pair<LinearLayout, (String, Int) -> Unit> {
        val box = s.card().apply { minimumHeight = a.dp(80) }
        val add: (String, Int) -> Unit = { t, col -> box.addView(a.text(t, 11f, col, mono = true).apply { setTextIsSelectable(true); setPadding(0, a.dp(2), 0, a.dp(2)) }) }
        return box to add
    }

    private fun ping(): View {
        val c = s.page("LAB.PING", "応答", "ping", "lab")
        val f = field("dominio o ip", "8.8.8.8"); c.addView(f, lp())
        val (box, add) = console()
        var busy = false
        c.addView(a.act("hacer ping", 1) {
            val h = f.text.toString().trim(); if (h.isEmpty() || busy) return@act
            busy = true; hideKb(f); box.removeAllViews(); add("$ ping -c 6 $h", T.p.muted)
            BG.execute {
                try { NetTools.ping(h, 6) { l -> MAIN.post { add(l, if (l.contains("time=")) T.p.primary else if (l.contains("loss") || l.contains("rtt")) T.p.accent else T.p.text) } } }
                catch (e: Exception) { MAIN.post { add("error: ${e.message}", T.p.danger) } }
                MAIN.post { busy = false }
            }
        }, centered().m(t = a.dp(10)))
        c.addView(box, lp().m(t = a.dp(12)))
        c.addView(a.text("mide si un equipo responde y cuánto tarda (latencia). si hay pérdida de paquetes, la conexión es inestable", 9.5f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(8)))
        return s.scroll(c)
    }

    private fun trace(): View {
        val c = s.page("LAB.TRACE", "経路", "traceroute", "lab")
        val f = field("dominio o ip", "google.com"); c.addView(f, lp())
        val (box, add) = console()
        var busy = false
        c.addView(a.act("trazar ruta", 1) {
            val h = f.text.toString().trim(); if (h.isEmpty() || busy) return@act
            busy = true; hideKb(f); box.removeAllViews(); add("$ traceroute $h", T.p.muted)
            BG.execute {
                try { NetTools.trace(h, 24) { hop -> MAIN.post { add("${hop.ttl.toString().padStart(2)}  ${hop.ip ?: "*"}${hop.ms?.let { "  %.0f ms".format(it) } ?: ""}${if (hop.reached) "  ← destino" else ""}", if (hop.reached) T.p.primary else if (hop.ip == null) T.p.muted else T.p.text) } } }
                catch (e: Exception) { MAIN.post { add("error: ${e.message}", T.p.danger) } }
                MAIN.post { busy = false; add("fin", T.p.muted) }
            }
        }, centered().m(t = a.dp(10)))
        c.addView(box, lp().m(t = a.dp(12)))
        c.addView(a.text("muestra cada router por el que pasan tus datos hasta el destino. los * son equipos que no responden (normal)", 9.5f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(8)))
        return s.scroll(c)
    }

    private fun whois(): View {
        val c = s.page("LAB.WHOIS", "登録", "whois", "lab")
        val f = field("dominio o ip", whoisQuery); c.addView(f, lp())
        val out = a.vbox()
        fun go() {
            val q = f.text.toString().trim(); if (q.isEmpty()) return
            hideKb(f); out.removeAllViews(); out.addView(s.loading())
            BG.execute {
                val r = try { NetTools.whois(q) } catch (e: Exception) { null }
                MAIN.post {
                    out.removeAllViews()
                    if (r == null) { out.addView(note(2, "sin datos para $q")); return@post }
                    out.addView(s.card().apply { for ((k, v) in r.rows) addView(kv(k, v)) }, lp())
                    r.rows.firstOrNull { it.first == "registrado" }?.second?.let { d ->
                        val days = try { (System.currentTimeMillis() - SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(d)!!.time) / 86_400_000 } catch (e: Exception) { -1 }
                        if (days in 0..60) out.addView(note(2, "dominio registrado hace $days días: típico de sitios de phishing"), lp().m(t = a.dp(8)))
                    }
                }
            }
        }
        c.addView(a.act("consultar", 1) { go() }, centered().m(t = a.dp(10)))
        c.addView(out, lp().m(t = a.dp(12)))
        c.addView(a.text("quién registró un dominio, cuándo y hasta cuándo. un dominio de pocos días es una alarma de estafa", 9.5f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(8)))
        if (whoisQuery.isNotEmpty()) { whoisQuery = ""; out.post { go() } }
        return s.scroll(c)
    }

    private fun speed(): View {
        val c = s.page("LAB.SPEED", "速度", "test de velocidad", "lab")
        val ring = RingView(a).apply { color = T.p.primary; color2 = T.p.secondary; strokeDp = 9f; ticks = 40; text = "--"; sub = "mbps" }
        c.addView(ring, lp(a.dp(170), a.dp(170)).also { it.gravity = Gravity.CENTER_HORIZONTAL })
        val phase = a.text("", 11f, T.p.muted, mono = true, center = true); c.addView(phase, lp().m(t = a.dp(6)))
        val out = a.vbox(); var busy = false
        c.addView(a.act("medir", 1) {
            if (busy) return@act
            busy = true; out.removeAllViews(); phase.text = "midiendo latencia…"
            BG.execute {
                val r = try { NetTools.speed { ph, mbps -> MAIN.post { phase.text = ph; ring.text = "%.0f".format(mbps); ring.animateTo((mbps / 300f).coerceIn(0f, 1f), 200) } } } catch (e: Exception) { null }
                MAIN.post {
                    busy = false
                    if (r == null) { phase.text = "no se pudo medir"; return@post }
                    phase.text = "listo · usó %.0f mb".format(r.downMb); ring.text = "%.0f".format(r.downMbps); ring.animateTo((r.downMbps / 300f).coerceIn(0f, 1f), 400)
                    out.addView(s.card().apply {
                        addView(kv("bajada", "%.1f mbps".format(r.downMbps), T.p.primary)); addView(kv("subida", "%.1f mbps".format(r.upMbps), T.p.secondary))
                        addView(kv("latencia", "${r.pingMs} ms")); addView(kv("variación", "${r.jitterMs} ms"))
                        addView(kv("red", SysStats.netLabel(a)))
                    }, lp())
                }
            }
        }, centered().m(t = a.dp(10)))
        c.addView(out, lp().m(t = a.dp(12)))
        c.addView(a.text("mide contra cloudflare. con datos móviles gasta unos 30 mb", 9.5f, T.p.muted, mono = true, center = true), lp().m(t = a.dp(8)))
        return s.scroll(c)
    }

    private fun dnsChk(): View {
        val c = s.page("LAB.DNSCHK", "偽装", "¿dns manipulado?", "lab")
        c.addView(a.text("revisa si la red donde estás te redirige a sitios falsos cambiando las respuestas del dns", 10.5f, T.p.muted, mono = true, center = true), lp())
        val out = a.vbox()
        c.addView(a.act("revisar esta red", 1) {
            out.removeAllViews(); out.addView(s.loading())
            BG.execute {
                val r = try { NetTools.dnsCheck(a) } catch (e: Exception) { null }
                MAIN.post {
                    out.removeAllViews()
                    if (r == null) { out.addView(note(2, "no se pudo revisar (¿sin conexión?)")); return@post }
                    val worst = r.checks.maxOfOrNull { it.first } ?: 0
                    out.addView(a.text(when (worst) { 2 -> "red sospechosa"; 1 -> "revisar"; else -> "dns confiable" }, 20f, lc(worst), bold = true, center = true), lp())
                    out.addView(s.card().apply { addView(kv("dns en uso", r.servers.joinToString("\n").ifEmpty { "?" })); for ((l, t) in r.checks) addView(note(l, t)) }, lp().m(t = a.dp(10)))
                    if (worst >= 2) out.addView(a.text("no entres a bancos ni pongas contraseñas en esta red. usá datos o el firewall de apex", 11f, T.p.danger, center = true), lp().m(t = a.dp(8)))
                }
            }
        }, centered().m(t = a.dp(10)))
        c.addView(out, lp().m(t = a.dp(12)))
        return s.scroll(c)
    }
}
