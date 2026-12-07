package com.apextech.shell

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** Soporte de packs de íconos (formato ADW / Nova / Apex, el estándar de la Play Store). */
class IconPack(private val ctx: Context, val pkg: String) {
    private val res: Resources = ctx.packageManager.getResourcesForApplication(pkg)
    private val map = HashMap<String, String>()

    init { parse() }

    private fun parse() {
        val id = res.getIdentifier("appfilter", "xml", pkg)
        val parser: XmlPullParser = if (id != 0) res.getXml(id) else {
            val pctx = ctx.createPackageContext(pkg, 0)
            XmlPullParserFactory.newInstance().newPullParser().apply {
                setInput(pctx.assets.open("appfilter.xml"), "UTF-8")
            }
        }
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && parser.name == "item") {
                val comp = parser.getAttributeValue(null, "component")
                val dr = parser.getAttributeValue(null, "drawable")
                if (comp != null && dr != null && comp.startsWith("ComponentInfo{")) {
                    map[comp.removePrefix("ComponentInfo{").removeSuffix("}")] = dr
                }
            }
            ev = parser.next()
        }
    }

    fun drawableFor(cn: ComponentName): Drawable? {
        val name = map[cn.flattenToString()] ?: map[cn.flattenToShortString()] ?: return null
        val id = res.getIdentifier(name, "drawable", pkg)
        if (id == 0) return null
        return try { res.getDrawable(id, null) } catch (e: Exception) { null }
    }

    companion object {
        private val ACTIONS = listOf(
            "org.adw.launcher.THEMES", "com.novalauncher.THEME",
            "com.anddoes.launcher.THEME", "com.gau.go.launcherex.theme"
        )

        /** Lista de (paquete, nombre) de packs instalados. */
        fun installed(ctx: Context): List<Pair<String, String>> {
            val pm = ctx.packageManager
            val out = LinkedHashMap<String, String>()
            for (a in ACTIONS) {
                @Suppress("DEPRECATION")
                for (ri in pm.queryIntentActivities(Intent(a), PackageManager.GET_META_DATA)) {
                    val p = ri.activityInfo.packageName
                    if (p !in out) out[p] = ri.loadLabel(pm).toString()
                }
            }
            return out.map { it.key to it.value }
        }
    }
}

class IconLoader(private val ctx: Context) {
    private val pm = ctx.packageManager
    @Volatile private var pack: IconPack? = null
    private var packId = ""

    /** Llamar desde un hilo de fondo: parsear el pack puede tardar. */
    fun setPack(pkg: String) {
        if (pkg == packId) return
        packId = pkg
        pack = if (pkg.isEmpty()) null else try { IconPack(ctx, pkg) } catch (e: Exception) { null }
    }

    /**
     * Procesa el ícono una sola vez. Orden:
     * pack de íconos > capa monocromática (Android 13+) > primer plano del ícono adaptativo > ícono completo.
     * La versión monocromática se guarda como máscara ALPHA_8 (1 byte por píxel).
     */
    fun load(app: AppEntry, size: Int, themed: Boolean) {
        val packDr = pack?.drawableFor(app.component)
        if (packDr != null) { app.icon = render(packDr, size, 1f); return }
        val dr = try { app.info.loadIcon(pm) } catch (e: Exception) { pm.defaultActivityIcon }
        if (themed && dr is AdaptiveIconDrawable) {
            if (Ui.isTiramisu) {
                val mono = dr.monochrome
                if (mono != null) {
                    val full = render(mono, size, 1.5f)
                    app.icon = full.extractAlpha().also { full.recycle() }
                    return
                }
            }
            val fg = dr.foreground
            if (fg != null) { app.icon = render(fg, size, 1.5f); return }
        }
        app.icon = render(dr, size, 1f)
    }

    private fun render(d: Drawable, size: Int, scale: Float): Bitmap {
        val dr = d.mutate()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = (size * scale).toInt()
        val off = (size - s) / 2
        dr.setBounds(off, off, off + s, off + s)
        dr.draw(c)
        return bmp
    }
}
