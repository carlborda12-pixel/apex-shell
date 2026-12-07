package com.apextech.shell

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationManager
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.AudioAttributes
import android.media.SoundPool
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import java.util.Locale

/** Panel de sistema: datos reales, se consultan una vez por minuto. */
object SystemInfo {
    private const val GB = 1073741824.0

    fun line(ctx: Context, oneLine: Boolean = false): String {
        val am = ctx.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val ram = "ram ${f1((mi.totalMem - mi.availMem) / GB)}/${f1(mi.totalMem / GB)}g"
        val rom = try {
            val st = StatFs(Environment.getDataDirectory().path)
            "rom ${(st.totalBytes - st.availableBytes) / GB.toLong()}/${st.totalBytes / GB.toLong()}g"
        } catch (e: Exception) { "rom ?" }
        return "$ram · $rom" + (if (oneLine) " · " else "\n") + "${net(ctx)} · up ${uptime()}"
    }

    private fun f1(v: Double) = String.format(Locale.US, "%.1f", v)

    private fun net(ctx: Context): String {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return "net ?"
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "net off"
        val base = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "net wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "net datos"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "net eth"
            else -> "net on"
        }
        return if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) "$base+vpn" else base
    }

    private fun uptime(): String {
        val m = SystemClock.elapsedRealtime() / 60000
        val d = m / 1440
        val h = (m / 60) % 24
        val mm = m % 60
        return if (d > 0) "${d}d${h.toString().padStart(2, '0')}h" else "${h.toString().padStart(2, '0')}h${mm.toString().padStart(2, '0')}m"
    }
}

/** Contador de notificaciones por app. Lo alimenta NotifService. */
object Badges {
    private val counts = HashMap<String, Int>()
    private val main = Handler(Looper.getMainLooper())
    var listener: (() -> Unit)? = null

    fun count(pkg: String): Int = synchronized(counts) { counts[pkg] ?: 0 }
    fun total(): Int = synchronized(counts) { counts.values.sum() }

    fun replace(m: Map<String, Int>) {
        synchronized(counts) { counts.clear(); counts.putAll(m) }
        main.post { listener?.invoke() }
    }

    fun granted(ctx: Context): Boolean =
        ctx.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(ctx, NotifService::class.java))
}

class NotifService : NotificationListenerService() {
    override fun onListenerConnected() = recount()
    override fun onListenerDisconnected() = Badges.replace(emptyMap())
    override fun onNotificationPosted(sbn: StatusBarNotification?) = recount()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = recount()

    private fun recount() {
        val arr = try { activeNotifications } catch (e: Exception) { null } ?: return
        val m = HashMap<String, Int>()
        for (n in arr) {
            if (n.isOngoing || n.packageName == packageName) continue
            if ((n.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue
            m[n.packageName] = (m[n.packageName] ?: 0) + 1
        }
        Badges.replace(m)
    }
}

/** Vibración y sonidos de interfaz. Los sonidos se cargan solo si están activados. */
class Fx(ctx: Context, private val prefs: Prefs) {
    private val app = ctx.applicationContext
    private var pool: SoundPool? = null
    private var sClick = 0
    private var sOpen = 0
    private var sDeny = 0

    fun ensure() {
        if (!prefs.sounds) { release(); return }
        if (pool != null) return
        val p = SoundPool.Builder().setMaxStreams(2).setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        ).build()
        sClick = p.load(app, R.raw.fx_click, 1)
        sOpen = p.load(app, R.raw.fx_open, 1)
        sDeny = p.load(app, R.raw.fx_deny, 1)
        pool = p
    }

    fun release() { pool?.release(); pool = null }

    fun tap(v: View) { haptic(v, HapticFeedbackConstants.VIRTUAL_KEY); play(sClick, .45f) }
    fun open(v: View) {
        haptic(v, if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
        play(sOpen, .55f)
    }
    fun long(v: View) = haptic(v, HapticFeedbackConstants.LONG_PRESS)
    fun deny(v: View) {
        haptic(v, if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
        play(sDeny, .7f)
    }

    private fun haptic(v: View, c: Int) { if (prefs.haptics) v.performHapticFeedback(c) }
    private fun play(id: Int, vol: Float) {
        if (!prefs.sounds) return
        ensure()
        pool?.play(id, vol, vol, 1, 0, 1f)
    }
}

/**
 * Genera un fondo con el color del tema y lo aplica al sistema y a la pantalla de bloqueo.
 * En Android 12+ el sistema toma ese color para Ajustes, teclado, notificaciones y menús.
 */
object ThemeWallpaper {
    fun apply(ctx: Context, p: Palette): Boolean = try {
        val d = ctx.resources.displayMetrics.density
        val w: Int
        val h: Int
        if (Build.VERSION.SDK_INT >= 30) {
            val b = ctx.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            w = b.width(); h = b.height()
        } else {
            val dm = ctx.resources.displayMetrics
            w = dm.widthPixels; h = dm.heightPixels
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.BLACK)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        paint.shader = RadialGradient(
            w / 2f, h * 0.45f, maxOf(w, h) * 0.6f,
            intArrayOf(withAlpha(p.bright, 0x70), withAlpha(p.dim, 0x30), Color.TRANSPARENT),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null

        paint.typeface = Fonts.regular(ctx)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 13 * d
        val cell = 16 * d
        val colW = 19 * d
        val cols = (w / colW).toInt()
        for (i in 0 until cols) {
            val len = 6 + Glyphs.hash(i, 5, 5) % 14
            val head = (Glyphs.hash(i, 6, 6) % (h + (len * cell).toInt())).toFloat()
            val x = colW / 2 + i * colW
            for (j in 0 until len) {
                val y = head - j * cell
                val a = if (j == 0) 0.5f else 0.22f * (1f - j.toFloat() / len)
                paint.color = withAlpha(if (j == 0) p.bright else p.fg, (a * 255).toInt())
                c.drawText(Glyphs.RAIN, Glyphs.hash(i, j, 9) % Glyphs.RAIN.size, 1, x, y, paint)
            }
        }

        paint.color = withAlpha(Color.BLACK, 0x55)
        var y = 0f
        while (y < h) { c.drawRect(0f, y, w.toFloat(), y + d, paint); y += 3 * d }

        paint.typeface = Fonts.bold(ctx)
        paint.textSize = w * 0.28f
        paint.color = p.bright
        paint.setShadowLayer(w * 0.04f, 0f, 0f, withAlpha(p.bright, 0xCC))
        c.drawText(">_", w / 2f, h * 0.47f, paint)
        paint.clearShadowLayer()
        paint.typeface = Fonts.regular(ctx)
        paint.textSize = 14 * d
        paint.letterSpacing = 0.3f
        paint.color = p.dim
        c.drawText("apex//shell", w / 2f, h * 0.47f + 44 * d, paint)

        WallpaperManager.getInstance(ctx).setBitmap(bmp, null, true, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
        bmp.recycle()
        true
    } catch (t: Throwable) { false }
}
