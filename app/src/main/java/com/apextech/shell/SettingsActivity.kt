package com.apextech.shell

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.util.concurrent.Executors

/** Ajustes visuales en estilo terminal. Todo centrado, sin diálogos del sistema. */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var fx: Fx
    private lateinit var sheet: Sheet
    private lateinit var frame: FrameLayout
    private lateinit var list: LinearLayout
    private lateinit var msg: TextView
    private val io = Executors.newSingleThreadExecutor()
    private val p get() = prefs.palette

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        fx = Fx(this, prefs)
        frame = FrameLayout(this)
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
        }
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        scroll.addView(list, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        frame.addView(scroll)
        setContentView(frame)
        sheet = Sheet(frame, fx)
        Ui.edgeToEdge(window)
        frame.setOnApplyWindowInsetsListener { _, insets ->
            val i = Ui.insets(insets)
            scroll.setPadding(dp(16) + i[0], i[1] + dp(16), dp(16) + i[2], i[3] + dp(24))
            sheet.bottomInset = i[3]
            insets
        }
        fitWidth()
        render()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        fitWidth()
    }

    /** En tablets el contenido se limita a 560dp centrado. */
    private fun fitWidth() {
        val l = Layout.of(this)
        sheet.maxWidthPx = if (l.tablet) dp(l.sheetMaxDp) else Int.MAX_VALUE
        val w = if (l.tablet) dp(560) else ViewGroup.LayoutParams.MATCH_PARENT
        list.layoutParams = FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onDestroy() {
        io.shutdownNow()
        fx.release()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (sheet.isShowing) sheet.dismiss() else super.onBackPressed()
    }

    // ---------------------------------------------------------------

    private fun render() {
        window.setBackgroundDrawable(Ui.background(this, p, prefs.scan))
        sheet.palette = p
        list.removeAllViews()

        list.addView(text("apex//shell", p.bright, 20f).apply { letterSpacing = 0.1f; typeface = Fonts.bold(this@SettingsActivity) })
        list.addView(text("ajustes", p.dim, 12f).apply { letterSpacing = 0.3f })
        msg = text("", p.bright, 13f).apply { visibility = View.GONE }
        list.addView(msg)

        section("tema")
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        for (pal in Palette.entries) {
            val sel = pal == p
            chips.addView(text(if (sel) "[${pal.label}]" else pal.label, pal.bright, 13f).apply {
                setPadding(dp(6), dp(10), dp(6), dp(10))
                setOnClickListener {
                    fx.tap(it)
                    prefs.palette = pal
                    if (prefs.wallpaperAuto) applyWallpaper()
                    render()
                }
            })
        }
        list.addView(chips)

        section("efectos")
        toggle("lluvia matrix", prefs.rain) { prefs.rain = it }
        toggle("glitch del reloj", prefs.glitch) { prefs.glitch = it }
        toggle("scanlines", prefs.scan) { prefs.scan = it }
        toggle("animación de arranque", prefs.boot) { prefs.boot = it }
        toggle("modo eco con ahorro de batería", prefs.ecoAuto) { prefs.ecoAuto = it }
        toggle("modo eco siempre", prefs.eco) { prefs.eco = it }
        if (!Layout.of(this).tablet) toggle("girar la pantalla", prefs.rotate) { prefs.rotate = it }

        section("íconos")
        toggle("teñir íconos con el tema", prefs.tintIcons) { prefs.tintIcons = it }
        val packs = IconPack.installed(this)
        val packName = packs.firstOrNull { it.first == prefs.iconPack }?.second ?: "ninguno"
        action("pack de íconos", packName.lowercase()) {
            sheet.menu("pack de íconos", listOf(Sheet.Row("ninguno") { prefs.iconPack = ""; render() }) +
                packs.map { (pkg, name) -> Sheet.Row(name.lowercase()) { prefs.iconPack = pkg; render() } } +
                if (packs.isEmpty()) listOf(Sheet.Row("(no hay packs instalados)", p.dim, null)) else emptyList())
        }
        action("columnas", if (prefs.columns == 0) "auto" else prefs.columns.toString()) {
            sheet.menu("columnas", listOf(0, 4, 5, 6).map { n ->
                Sheet.Row(if (n == 0) "auto" else n.toString()) { prefs.columns = n; render() }
            })
        }

        section("sistema")
        action("teñir android con el tema", "android 12+") { applyWallpaper() }
        toggle("actualizar fondo al cambiar tema", prefs.wallpaperAuto) { prefs.wallpaperAuto = it }
        action("launcher predeterminado", if (isDefaultHome()) "ok" else "elegir") {
            open(Intent(Settings.ACTION_HOME_SETTINGS))
        }
        action("avisos de notificaciones", if (Badges.granted(this)) "activo" else "activar") {
            open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        val contactsOk = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        action("buscar contactos", if (contactsOk) "activo" else "activar") {
            if (!contactsOk) requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 7)
        }

        section("sensaciones")
        toggle("vibración", prefs.haptics) { prefs.haptics = it }
        toggle("sonidos de terminal", prefs.sounds) { prefs.sounds = it; fx.ensure() }

        section("apps")
        action("apps ocultas", prefs.hidden.size.toString()) { guarded("apps ocultas") { hiddenList() } }
        action("apps bloqueadas", prefs.locked.size.toString()) { lockedList() }
        action("restaurar dock por defecto", "") {
            prefs.sp.edit().remove("dock").remove("dock_set").apply()
            say("> el dock se rearma al volver al inicio")
        }

        section("respaldo")
        action("exportar configuración", ".json") {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, "apex-shell-respaldo.json")
            }, REQ_EXPORT)
        }
        action("importar configuración", ".json") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
            }, REQ_IMPORT)
        }

        list.addView(View(this), LinearLayout.LayoutParams(1, dp(28)))
        val ver = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "" }
        list.addView(text("apex shell v$ver · apextech", p.dim, 11f))
        list.addView(text("fuente jetbrains mono · ofl 1.1", withAlpha(p.dim, 0x88), 10f))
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
                    contentResolver.openOutputStream(uri)?.use { it.write(prefs.exportJson().toString(2).toByteArray()) }
                    say("> configuración exportada")
                }
                REQ_IMPORT -> {
                    val txt = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return
                    prefs.importJson(JSONObject(txt))
                    render()
                    say("> configuración importada")
                }
            }
        } catch (e: Exception) {
            say("err: ${e.message ?: "archivo inválido"}", error = true)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }

    // ---------------------------------------------------------------

    private fun hiddenList() {
        val keys = prefs.hidden.sorted()
        if (keys.isEmpty()) { say("> no hay apps ocultas"); return }
        sheet.menu("tocá para volver a mostrar", keys.map { k ->
            Sheet.Row(AppRepo.labelFor(this, k)) { prefs.hidden = prefs.hidden - k; render() }
        })
    }

    private fun lockedList() {
        val keys = prefs.locked.sorted()
        if (keys.isEmpty()) { say("> no hay apps bloqueadas"); return }
        sheet.menu("tocá para liberar", keys.map { k ->
            Sheet.Row(AppRepo.labelFor(this, k)) {
                Locker.auth(this, "liberar app", onOk = { prefs.locked = prefs.locked - k; render() }, onFail = { fx.deny(frame) })
            }
        })
    }

    private fun guarded(what: String, block: () -> Unit) {
        if (Locker.secure(this)) Locker.auth(this, what, onOk = block, onFail = { fx.deny(frame) }) else block()
    }

    private fun applyWallpaper() {
        val pal = p
        say("> generando fondo…")
        io.execute {
            val ok = ThemeWallpaper.apply(applicationContext, pal)
            runOnUiThread { say(if (ok) "> fondo aplicado · android tiñe el sistema" else "err: no se pudo aplicar el fondo", !ok) }
        }
    }

    private fun isDefaultHome(): Boolean {
        @Suppress("DEPRECATION")
        val ri = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)
        return ri?.activityInfo?.packageName == packageName
    }

    private fun open(i: Intent) {
        try { startActivity(i) } catch (e: Exception) { say("err: no disponible", error = true) }
    }

    private fun say(t: String, error: Boolean = false) {
        msg.setTextColor(if (error) 0xFFFF3B3B.toInt() else p.bright)
        msg.visibility = View.VISIBLE
        Glyphs.decrypt(msg, t, 260)
    }

    // ---------- piezas de UI ----------

    private fun text(t: String, color: Int, size: Float) = TextView(this).apply {
        text = t
        typeface = Fonts.regular(this@SettingsActivity)
        textSize = size
        gravity = Gravity.CENTER
        setTextColor(color)
        setPadding(dp(8), dp(4), dp(8), dp(4))
    }

    private fun section(title: String) {
        list.addView(text("── $title ──", p.dim, 12f).apply { letterSpacing = 0.1f },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(22); bottomMargin = dp(4) })
    }

    private fun toggle(label: String, value: Boolean, set: (Boolean) -> Unit) {
        list.addView(text((if (value) "[x] " else "[ ] ") + label, if (value) p.fg else p.dim, 14f).apply {
            background = Ui.pressBg(p)
            setPadding(dp(16), dp(11), dp(16), dp(11))
            setOnClickListener { fx.tap(it); set(!value); render() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun action(label: String, value: String, onClick: () -> Unit) {
        val t = if (value.isEmpty()) "> $label" else "> $label · $value"
        list.addView(text(t, p.fg, 14f).apply {
            background = Ui.pressBg(p)
            setPadding(dp(16), dp(11), dp(16), dp(11))
            setOnClickListener { fx.tap(it); onClick() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    @Suppress("unused")
    private fun component() = ComponentName(this, NotifService::class.java)

    companion object {
        private const val REQ_EXPORT = 1
        private const val REQ_IMPORT = 2
    }
}
