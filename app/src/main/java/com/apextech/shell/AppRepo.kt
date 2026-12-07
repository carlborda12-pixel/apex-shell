package com.apextech.shell

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore

/** "Directorios" automáticos del cajón. */
enum class Cat(val dir: String) {
    ALL("todas"), SOCIAL("social"), MEDIA("media"), GAMES("juegos"), TOOLS("tools"), OTHER("otros")
}

class AppEntry(
    val key: String,
    val component: ComponentName,
    val info: ActivityInfo,
    val original: String,
    val cat: Cat
) {
    var display: String = original.lowercase()
        private set
    var norm: String = Search.normalize(original)
        private set
    var label: String = original
        set(v) {
            field = v
            display = v.lowercase()
            norm = Search.normalize(v)
        }

    @Volatile var icon: Bitmap? = null
    var badge = 0
    var locked = false
    val pkg: String get() = component.packageName
}

object AppRepo {

    fun load(ctx: Context, prefs: Prefs): List<AppEntry> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list: List<ResolveInfo> = if (Ui.isTiramisu)
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        else
            @Suppress("DEPRECATION") pm.queryIntentActivities(intent, 0)

        val renames = prefs.renames()
        val locked = prefs.locked
        val seen = HashSet<String>()
        val out = ArrayList<AppEntry>(list.size)
        for (ri in list) {
            val ai = ri.activityInfo ?: continue
            if (ai.packageName == ctx.packageName) continue
            val cn = ComponentName(ai.packageName, ai.name)
            val key = cn.flattenToString()
            if (!seen.add(key)) continue
            val orig = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { ai.packageName }
            val e = AppEntry(key, cn, ai, orig, categorize(ai.applicationInfo))
            renames[key]?.let { e.label = it }
            e.locked = key in locked
            out += e
        }
        out.sortBy { it.norm }
        return out
    }

    fun labelFor(ctx: Context, key: String): String {
        val cn = ComponentName.unflattenFromString(key) ?: return key
        return try {
            @Suppress("DEPRECATION")
            ctx.packageManager.getActivityInfo(cn, 0).loadLabel(ctx.packageManager).toString().lowercase()
        } catch (e: Exception) { cn.packageName }
    }

    private fun categorize(ai: ApplicationInfo): Cat {
        when (ai.category) {
            ApplicationInfo.CATEGORY_SOCIAL -> return Cat.SOCIAL
            ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_IMAGE -> return Cat.MEDIA
            ApplicationInfo.CATEGORY_GAME -> return Cat.GAMES
            ApplicationInfo.CATEGORY_PRODUCTIVITY, ApplicationInfo.CATEGORY_MAPS,
            ApplicationInfo.CATEGORY_NEWS, ApplicationInfo.CATEGORY_ACCESSIBILITY -> return Cat.TOOLS
        }
        val p = ai.packageName.lowercase()
        return when {
            listOf("whatsapp", "telegram", "messag", "mms", "instagram", "facebook", "twitter", "tiktok", "discord", "signal", "snapchat", "threads").any { it in p } -> Cat.SOCIAL
            listOf("camera", "gallery", "photo", "music", "spotify", "video", "player", "youtube", "netflix", "radio", "podcast").any { it in p } -> Cat.MEDIA
            listOf("game", "games").any { it in p } -> Cat.GAMES
            (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 -> Cat.TOOLS
            listOf("calc", "clock", "calendar", "files", "contacts", "dialer", "settings", "notes", "drive", "docs", "mail", "maps", "bank", "pago", "wallet").any { it in p } -> Cat.TOOLS
            else -> Cat.OTHER
        }
    }

    /** Dock por defecto: teléfono, mensajes, cámara y navegador del sistema. */
    fun defaultDock(ctx: Context, apps: List<AppEntry>): List<String> {
        val pm = ctx.packageManager
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"))
        )
        val out = ArrayList<String>()
        for (i in intents) {
            @Suppress("DEPRECATION")
            val pkg = pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            val direct = if (pkg != null && pkg != "android") apps.firstOrNull { it.pkg == pkg } else null
            @Suppress("DEPRECATION")
            val cand = direct ?: pm.queryIntentActivities(i, 0).asSequence()
                .mapNotNull { ri -> apps.firstOrNull { it.pkg == ri.activityInfo.packageName } }
                .firstOrNull()
            if (cand != null && cand.key !in out) out += cand.key
        }
        return out
    }
}
