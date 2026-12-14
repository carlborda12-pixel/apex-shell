package com.apextech.shell

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import org.json.JSONObject

/** Ajustes en estilo orbital: tarjetas redondeadas, todo centrado. */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var fx: Fx
    private lateinit var sheet: Sheet
    private lateinit var frame: FrameLayout
    private lateinit var scroll: ScrollView
    private lateinit var list: LinearLayout
    private lateinit var flash: Flash

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        T.p = prefs.palette
        UiScale.update(this)
        fx = Fx(this, prefs)
        frame = FrameLayout(this)
        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; clipToPadding = false }
        list = vbox(Gravity.CENTER_HORIZONTAL)
        scroll.addView(list, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        frame.addView(scroll)
        setContentView(frame)
        sheet = Sheet(frame, fx)
        flash = Flash(this)
        frame.addView(flash.view, flp(WRAP, WRAP, Gravity.CENTER))
        Ui.edgeToEdge(window)
        frame.setOnApplyWindowInsetsListener { _, insets ->
            val i = Ui.insets(insets)
            scroll.setPadding(dp(16) + i[0], i[1] + dp(16), dp(16) + i[2], i[3] + dp(28))
            sheet.bottomInset = i[3]
            insets
        }
        fitWidth()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        fitWidth()
    }

    private fun fitWidth() {
        val l = Layout.of(this)
        sheet.maxWidthPx = if (l.tablet) dp(520) else Int.MAX_VALUE
        val w = if (l.tablet) dp(560) else ViewGroup.LayoutParams.MATCH_PARENT
        list.layoutParams = FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL)
    }

    override fun onResume() { super.onResume(); render() }

    override fun onDestroy() { fx.release(); super.onDestroy() }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() { if (sheet.isShowing) sheet.dismiss() else super.onBackPressed() }

    // ---------------------------------------------------------------

    private var group: LinearLayout? = null

    private fun render() {
        val y = scroll.scrollY
        window.setBackgroundDrawable(Bg.window(this, prefs.scan))
        list.removeAllViews()

        val head = vbox(Gravity.CENTER_HORIZONTAL)
        val ring = RingView(this).apply { color = T.p.primary; color2 = T.p.secondary; strokeDp = 3f; ticks = 36; text = "⚙"; textSizeSp = 18f; layoutParams = lp(dp(64), dp(64)); post { animateTo(1f, 900) } }
        head.addView(ring)
        head.addView(text("apex//shell", 20f, bold = true, center = true), lp(WRAP, WRAP).m(t = dp(10)))
        head.addView(label("ajustes · 設定"), lp(WRAP, WRAP).m(t = dp(4)))
        list.addView(head, lp())

        section("tema")
        val pals = hbox(Gravity.CENTER)
        for (pal in Palette.entries) {
            val sel = pal == T.p
            val c = vbox(Gravity.CENTER_HORIZONTAL).apply { setPadding(dp(6), dp(10), dp(6), dp(10)) }
            val dot = FrameLayout(this).apply {
                background = Bg.circle(this@SettingsActivity, pal.bg, if (sel) pal.primary else withAlpha(pal.primary, 0x55), if (sel) 2f else 1f)
                addView(View(this@SettingsActivity).apply { background = Bg.circle(this@SettingsActivity, pal.primary) }, flp(dp(12), dp(12), Gravity.CENTER))
                addView(View(this@SettingsActivity).apply { background = Bg.circle(this@SettingsActivity, pal.secondary) }, flp(dp(6), dp(6), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(6), dp(6), 0) })
            }
            c.addView(dot, lp(dp(46), dp(46)))
            c.addView(text(pal.label, 10f, if (sel) pal.primary else T.p.muted, mono = true, center = true), lp(WRAP, WRAP).m(t = dp(6)))
            c.setOnClickListener {
                fx.tap(it)
                if (pal == T.p) return@setOnClickListener
                prefs.palette = pal; T.p = pal
                if (prefs.lockWallAuto) applyWallpaper(silent = true)
                render()
            }
            pals.addView(c, lp(0, WRAP, 1f))
        }
        group!!.addView(pals, lp())

        section("efectos")
        toggle("glitch del reloj", prefs.glitch) { prefs.glitch = it }
        toggle("anillo orbital girando", prefs.spin) { prefs.spin = it }
        toggle("scanlines de fondo", prefs.scan) { prefs.scan = it }
        toggle("animación de arranque", prefs.boot) { prefs.boot = it }
        toggle("animación de carga", prefs.chargeAnim) { prefs.chargeAnim = it }
        toggle("modo eco con ahorro de batería", prefs.ecoAuto) { prefs.ecoAuto = it }
        toggle("modo eco siempre", prefs.eco) { prefs.eco = it }
        if (!Layout.of(this).tablet) toggle("girar la pantalla", prefs.rotate) { prefs.rotate = it }

        section("íconos")
        toggle("teñir íconos con el tema", prefs.tintIcons) { prefs.tintIcons = it }
        val packs = IconPack.installed(this)
        val packName = packs.firstOrNull { it.first == prefs.iconPack }?.second ?: "ninguno"
        action("pack de íconos", packName.lowercase()) {
            sheet.menu("pack de íconos", listOf(Sheet.Row("ninguno", T.p.primary) { prefs.iconPack = ""; render() }) +
                packs.map { (pkg, name) -> Sheet.Row(name.lowercase()) { prefs.iconPack = pkg; render() } } +
                if (packs.isEmpty()) listOf(Sheet.Row("(no hay packs instalados)", T.p.muted, 0, null)) else emptyList())
        }
        action("columnas", if (prefs.columns == 0) "auto" else prefs.columns.toString()) {
            sheet.menu("columnas", listOf(0, 3, 4, 5, 6).map { n -> Sheet.Row(if (n == 0) "auto" else n.toString()) { prefs.columns = n; render() } })
        }

        section("pantalla de bloqueo")
        action("aplicar el globo de bloqueo", "bloqueo") { applyWallpaper(false) }
        toggle("actualizarlo al cambiar de tema", prefs.lockWallAuto) { prefs.lockWallAuto = it }
        toggle("renovarlo cada 30 min (día y noche, conexiones)", LockGlobe.enabled(this)) { if (it) LockGlobe.enable(this) else LockGlobe.disable(this) }
        toggle("pantalla de bloqueo apex (globo + terminal, encima del bloqueo)", LockScreen.enabled(this)) { if (it) { if (!LockScreen.enable(this)) flash.show("activá \"mostrar sobre otras apps\" y volvé a encenderlo") } else LockScreen.disable(this) }
        toggle("huella en la pantalla apex (servicio de accesibilidad de apex)", LockScreen.withFingerprint(this)) { flash.show("activá o apagá \"apex · bloqueo y panel\" en accesibilidad"); LockScreen.openAccess(this) }
        toggle("panel apex en todo el teléfono (bajar desde arriba, en cualquier app)", prefs.sp.getBoolean("panel_global", true) && LockScreen.withFingerprint(this)) {
            prefs.sp.edit().putBoolean("panel_global", it).apply()
            if (it && !LockScreen.withFingerprint(this)) { flash.show("activá \"apex · bloqueo y panel\" en accesibilidad: es el mismo permiso"); LockScreen.openAccess(this) }
            ApexAccess.instance?.refreshStrip()
        }
        toggle("deslizar hacia abajo en el inicio abre el panel apex (apagado: el de android)", prefs.sp.getBoolean("panel_pull", true)) { prefs.sp.edit().putBoolean("panel_pull", it).apply() }

        section("seguridad")
        action("pin de apex", if (PinStore.has(prefs)) "cambiar" else "crear") { toMain("change_pin") }
        val camOk = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        toggle("foto del intruso (3 pin fallidos)", prefs.intruderPhoto && camOk) {
            if (it && !camOk) { requestPermissions(arrayOf(Manifest.permission.CAMERA), REQ_CAM) } else prefs.intruderPhoto = it
        }
        toggle("anti-phishing en notificaciones", prefs.antiPhishing) { prefs.antiPhishing = it }
        toggle("alerta de wifi inseguro", prefs.wifiAlert) { prefs.wifiAlert = it }
        action("registro de accesos", "${AccessLog.list(this).size} eventos") { toMain("log") }

        section("clima")
        toggle("clima en el inicio · ${Weather.CITY}", prefs.weather) { prefs.weather = it }

        section("permisos")
        action("launcher predeterminado", if (isDefaultHome()) "✓ activo" else "elegir") { open(Intent(Settings.ACTION_HOME_SETTINGS)) }
        action("acceso a notificaciones", if (NotifStore.granted(this)) "✓ activo" else "activar") { open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        action("brillo y rotación", if (Settings.System.canWrite(this)) "✓ activo" else "activar") {
            open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
        }
        perm("ubicación (nombre del wifi)", Manifest.permission.ACCESS_FINE_LOCATION, REQ_LOC)
        perm("contactos en el buscador", Manifest.permission.READ_CONTACTS, REQ_CONTACTS)

        section("sensaciones")
        toggle("vibración", prefs.haptics) { prefs.haptics = it }
        toggle("sonidos", prefs.sounds) { prefs.sounds = it; fx.ensure() }

        section("apps")
        action("apps ocultas", "${prefs.hidden.size} · en la bóveda") { toMain("vault") }
        action("apps bloqueadas", prefs.locked.size.toString()) { toMain("locked") }
        action("restaurar dock por defecto", "") {
            val k = Profiles.dockKey(prefs); prefs.sp.edit().remove(k).remove("${k}_set").apply()
            flash.show("> el dock se rearma al volver al inicio")
        }

        section("respaldo")
        action("exportar configuración", ".json") {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = "application/json"; putExtra(Intent.EXTRA_TITLE, "apex-shell-respaldo.json")
            }, REQ_EXPORT)
        }
        action("importar configuración", ".json") {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "application/json" }, REQ_IMPORT)
        }
        list.addView(text("el respaldo no incluye el pin, la bóveda ni las fotos", 9.5f, T.p.muted, mono = true, center = true), lp().m(t = dp(8)))

        val ver = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "" }
        list.addView(text("apex shell v$ver · apextech · posadas", 11f, T.p.muted, mono = true, center = true), lp().m(t = dp(28)))
        list.addView(text("jetbrains mono + sora · ofl 1.1", 10f, withAlpha(T.p.muted, 0x99), mono = true, center = true), lp().m(t = dp(4)))
        list.addView(text("países por ip: nro.net (cc by 4.0) · ip-location-db (cc0) · natural earth", 10f, withAlpha(T.p.muted, 0x99), mono = true, center = true), lp().m(t = dp(2)))
        scroll.post { scroll.scrollTo(0, y) }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        try {
            when (requestCode) {
                REQ_EXPORT -> {
                    val o = prefs.exportJson()
                    for (k in SECRET_KEYS) o.remove(k)
                    contentResolver.openOutputStream(uri)?.use { it.write(o.toString(2).toByteArray()) }
                    flash.show("> configuración exportada")
                }
                REQ_IMPORT -> {
                    val txt = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return
                    val keep = SECRET_KEYS.associateWith { prefs.sp.all[it] }
                    prefs.importJson(JSONObject(txt))
                    val ed = prefs.sp.edit()
                    for ((k, v) in keep) when (v) {
                        is String -> ed.putString(k, v); is Long -> ed.putLong(k, v); is Int -> ed.putInt(k, v); null -> ed.remove(k)
                    }
                    ed.putBoolean("panic", false).putBoolean("guest", false).apply()
                    T.p = prefs.palette
                    render()
                    flash.show("> configuración importada")
                }
            }
        } catch (e: Exception) {
            flash.show(e.message ?: "archivo inválido", true)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAM && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) prefs.intruderPhoto = true
        render()
    }

    // ---------------------------------------------------------------

    private fun toMain(action: String) {
        startActivity(Intent(this, MainActivity::class.java).putExtra("apex_action", action).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }

    private fun applyWallpaper(silent: Boolean) {
        val pal = T.p
        if (!silent) flash.show("> generando el globo de bloqueo…")
        BG.execute {
            val err = ThemeWallpaper.apply(applicationContext, pal, lockOnly = true)
            MAIN.post { if (!isDestroyed && (!silent || err != null)) flash.show(if (err == null) "> globo en la pantalla de bloqueo" else "no se pudo poner el globo: $err", err != null) }
        }
    }

    private fun isDefaultHome(): Boolean {
        @Suppress("DEPRECATION")
        val ri = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)
        return ri?.activityInfo?.packageName == packageName
    }

    private fun open(i: Intent) {
        try { startActivity(i) } catch (e: Exception) { flash.show("no disponible en este teléfono", true) }
    }

    // ---------- piezas de UI ----------

    private fun section(title: String) {
        list.addView(label(title), lp(WRAP, WRAP).m(t = dp(22), b = dp(8)))
        val g = vbox().apply { background = Bg.card(this@SettingsActivity, 24); setPadding(dp(6), dp(6), dp(6), dp(6)) }
        list.addView(g, lp())
        group = g
    }

    private fun item(): LinearLayout = hbox(Gravity.CENTER_VERTICAL).apply {
        background = Bg.press(this@SettingsActivity, null, 18)
        setPadding(dp(12), dp(12), dp(12), dp(12))
    }

    private fun toggle(label: String, value: Boolean, set: (Boolean) -> Unit) {
        val r = item()
        r.addView(text(label, 13.5f, if (value) T.p.text else T.p.muted), lp(0, WRAP, 1f))
        val sw = FrameLayout(this).apply { background = Bg.pill(this@SettingsActivity, if (value) withAlpha(T.p.primary, 0x33) else 0, if (value) T.p.primary else T.p.line) }
        sw.addView(View(this).apply { background = Bg.circle(this@SettingsActivity, if (value) T.p.primary else T.p.muted) },
            flp(dp(14), dp(14), Gravity.CENTER_VERTICAL or if (value) Gravity.END else Gravity.START).apply { setMargins(dp(4), 0, dp(4), 0) })
        r.addView(sw, lp(dp(40), dp(22)).m(l = dp(10)))
        r.setOnClickListener { fx.tap(it); set(!value); render() }
        group!!.addView(r, lp())
    }

    private fun action(label: String, value: String, onClick: () -> Unit) {
        val r = item()
        r.addView(text(label, 13.5f), lp(0, WRAP, 1f))
        if (value.isNotEmpty()) r.addView(text(value, 11f, if (value.startsWith("✓")) T.p.primary else T.p.muted, mono = true), lp(WRAP, WRAP).m(l = dp(10)))
        r.addView(icon(R.drawable.ic_chevron, T.p.muted, 14), lp(dp(14), dp(14)).m(l = dp(8)))
        r.setOnClickListener { fx.tap(it); onClick() }
        group!!.addView(r, lp())
    }

    private fun perm(label: String, perm: String, req: Int) {
        val ok = checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED
        action(label, if (ok) "✓ activo" else "activar") {
            if (!ok) requestPermissions(arrayOf(perm), req)
            else open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
    }

    companion object {
        private const val REQ_EXPORT = 1
        private const val REQ_IMPORT = 2
        private const val REQ_CAM = 3
        private const val REQ_LOC = 4
        private const val REQ_CONTACTS = 5
        /** Nunca salen del teléfono en un respaldo. */
        private val SECRET_KEYS = listOf("pin_hash", "pin_salt", "pin_fails", "pin_lock_until", "access_log", "wx_json")
    }
}
