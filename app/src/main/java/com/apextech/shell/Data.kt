package com.apextech.shell

import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.media.AudioAttributes
import android.media.MediaMetadata
import android.media.SoundPool
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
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
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

val BG: java.util.concurrent.ExecutorService = Executors.newFixedThreadPool(3)
val MAIN = Handler(Looper.getMainLooper())

// ============================================================================
// Centro de notificaciones propio
// ============================================================================
class NItem(
    val key: String, val pkg: String, val app: String, val title: String, val text: String, val time: Long,
    val intent: PendingIntent?, val reply: Notification.Action?, val clearable: Boolean, val autoCancel: Boolean,
    val phish: LinkCheck.Result?
)

object NotifStore {
    private val items = ArrayList<NItem>()
    private val labels = HashMap<String, String>()
    @Volatile var service: NotifService? = null
    val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun granted(ctx: Context): Boolean =
        ctx.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(ctx, NotifService::class.java))

    fun list(): List<NItem> = synchronized(items) { ArrayList(items) }
    fun count(pkg: String): Int = synchronized(items) { items.count { it.pkg == pkg } }
    fun total(): Int = synchronized(items) { items.size }

    fun rebuild(svc: NotificationListenerService) {
        val arr = try { svc.activeNotifications } catch (e: Exception) { null } ?: return
        val phishOn = Prefs(svc).antiPhishing
        val out = ArrayList<NItem>()
        for (sbn in arr) build(svc, sbn, phishOn)?.let { out += it }
        out.sortByDescending { it.time }
        synchronized(items) { items.clear(); items.addAll(out) }
        MAIN.post { listeners.forEach { it() } }
    }

    fun clear() { synchronized(items) { items.clear() }; MAIN.post { listeners.forEach { it() } } }

    private fun build(ctx: Context, sbn: StatusBarNotification, phishOn: Boolean): NItem? {
        if (sbn.packageName == ctx.packageName || sbn.isOngoing) return null
        val n = sbn.notification
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return null
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return null
        val reply = n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
        val app = labels.getOrPut(sbn.packageName) {
            try { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(sbn.packageName, 0)).toString().lowercase() }
            catch (e: Exception) { sbn.packageName }
        }
        val phish = if (phishOn) LinkCheck.analyzeMessage(title, text) else null
        return NItem(sbn.key, sbn.packageName, app, title, text, sbn.postTime, n.contentIntent, reply,
            sbn.isClearable, (n.flags and Notification.FLAG_AUTO_CANCEL) != 0, phish)
    }

    /** Opciones para que Android 14+ permita abrir la app desde el launcher (que está en primer plano). */
    private fun balOptions(): Bundle? =
        if (Build.VERSION.SDK_INT >= 34) ActivityOptions.makeBasic()
            .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()
        else null

    fun open(ctx: Context, it: NItem): Boolean = try {
        it.intent?.send(ctx, 0, null, null, null, null, balOptions())
        if (it.autoCancel) cancel(it.key)
        it.intent != null
    } catch (e: Exception) { false }

    fun reply(ctx: Context, it: NItem, msg: String): Boolean {
        val a = it.reply ?: return false
        val inputs = a.remoteInputs ?: return false
        return try {
            val intent = Intent()
            val b = Bundle()
            for (ri in inputs) b.putCharSequence(ri.resultKey, msg)
            RemoteInput.addResultsToIntent(inputs, intent, b)
            a.actionIntent.send(ctx, 0, intent)
            true
        } catch (e: Exception) { false }
    }

    fun cancel(key: String) { try { service?.cancelNotification(key) } catch (e: Exception) { } }
    fun cancelAll() { try { service?.cancelAllNotifications() } catch (e: Exception) { } }

    /** No molestar: el servicio de notificaciones puede cambiarlo sin permisos extra. */
    fun dndOn(): Boolean = (service?.currentInterruptionFilter ?: NotificationListenerService.INTERRUPTION_FILTER_ALL) > NotificationListenerService.INTERRUPTION_FILTER_ALL
    fun setDnd(on: Boolean): Boolean {
        val s = service ?: return false
        return try {
            s.requestInterruptionFilter(if (on) NotificationListenerService.INTERRUPTION_FILTER_PRIORITY else NotificationListenerService.INTERRUPTION_FILTER_ALL)
            true
        } catch (e: Exception) { false }
    }
}

class NotifService : NotificationListenerService() {
    override fun onListenerConnected() { NotifStore.service = this; NotifStore.rebuild(this) }
    override fun onListenerDisconnected() { NotifStore.service = null; NotifStore.clear() }
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        // modo foco: los avisos de apps en pausa esperan hasta que termine
        if (sbn != null && !sbn.isOngoing && sbn.packageName != packageName) {
            val p = Prefs(this)
            if (Focus.blocks(p, sbn.packageName)) try { snoozeNotification(sbn.key, Focus.snoozeMs(p)); return } catch (e: Exception) { }
        }
        NotifStore.rebuild(this)
    }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = NotifStore.rebuild(this)
    override fun onInterruptionFilterChanged(interruptionFilter: Int) { MAIN.post { NotifStore.listeners.forEach { it() } } }
}

// ============================================================================
// Música: controles de la app que esté sonando
// ============================================================================
object MediaCtl {
    var ctrl: MediaController? = null
        private set
    val listeners = CopyOnWriteArrayList<() -> Unit>()
    private var msm: MediaSessionManager? = null
    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { list -> pick(list) }
    private val cb = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) { fire() }
        override fun onMetadataChanged(metadata: MediaMetadata?) { fire() }
        override fun onSessionDestroyed() { ctrl = null; fire() }
    }

    private fun fire() = MAIN.post { listeners.forEach { it() } }

    fun start(ctx: Context) {
        if (!NotifStore.granted(ctx)) return
        val m = ctx.getSystemService(MediaSessionManager::class.java) ?: return
        msm = m
        val cn = ComponentName(ctx, NotifService::class.java)
        try { m.addOnActiveSessionsChangedListener(sessions, cn); pick(m.getActiveSessions(cn)) } catch (e: SecurityException) { }
    }

    fun stop() {
        try { msm?.removeOnActiveSessionsChangedListener(sessions) } catch (e: Exception) { }
        ctrl?.unregisterCallback(cb)
        ctrl = null
    }

    private fun pick(list: List<MediaController>?) {
        val c = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list?.firstOrNull()
        if (c?.sessionToken != ctrl?.sessionToken) {
            ctrl?.unregisterCallback(cb)
            ctrl = c
            c?.registerCallback(cb)
        }
        fire()
    }

    val active: Boolean get() = ctrl?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) != null
    val playing: Boolean get() = ctrl?.playbackState?.state == PlaybackState.STATE_PLAYING
    val title: String get() = ctrl?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
    val artist: String get() = ctrl?.metadata?.let { it.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: it.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) }.orEmpty()
    val pkg: String get() = ctrl?.packageName.orEmpty()
    val duration: Long get() = ctrl?.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
    val position: Long get() {
        val s = ctrl?.playbackState ?: return 0L
        if (s.state != PlaybackState.STATE_PLAYING) return s.position
        return s.position + ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong()
    }

    fun toggle() { val t = ctrl?.transportControls ?: return; if (playing) t.pause() else t.play() }
    fun next() { ctrl?.transportControls?.skipToNext() }
    fun prev() { ctrl?.transportControls?.skipToPrevious() }

    fun fmt(ms: Long): String { val s = ms / 1000; return "%02d:%02d".format(s / 60, s % 60) }
}

// ============================================================================
// Clima (Open-Meteo, gratis y sin registro). Se consulta como mucho una vez por hora.
// ============================================================================
object Weather {
    class W(val temp: Double, val feels: Double, val hum: Int, val rain: Int, val max: Double, val min: Double, val code: Int, val at: Long)

    const val CITY = "posadas"
    private const val LAT = -27.3671
    private const val LON = -55.8961

    fun cached(p: Prefs): W? = p.sp.getString("wx_json", null)?.let { parse(it) }

    fun refresh(p: Prefs, force: Boolean = false, cb: (W?) -> Unit) {
        val c = cached(p)
        if (!force && c != null && System.currentTimeMillis() - c.at < 60 * 60_000) { cb(c); return }
        BG.execute {
            val w = try { fetch() } catch (e: Exception) { null }
            if (w != null) p.sp.edit().putString("wx_json", toJson(w)).apply()
            MAIN.post { cb(w ?: c) }
        }
    }

    private fun fetch(): W {
        val url = URL("https://api.open-meteo.com/v1/forecast?latitude=$LAT&longitude=$LON" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
            "&timezone=America%2FArgentina%2FCordoba&forecast_days=1")
        val con = url.openConnection() as HttpURLConnection
        con.connectTimeout = 8000; con.readTimeout = 8000
        val body = con.inputStream.bufferedReader().use { it.readText() }
        con.disconnect()
        val o = JSONObject(body)
        val cur = o.getJSONObject("current")
        val d = o.getJSONObject("daily")
        return W(
            cur.getDouble("temperature_2m"), cur.getDouble("apparent_temperature"), cur.getInt("relative_humidity_2m"),
            d.getJSONArray("precipitation_probability_max").optInt(0, 0),
            d.getJSONArray("temperature_2m_max").getDouble(0), d.getJSONArray("temperature_2m_min").getDouble(0),
            cur.getInt("weather_code"), System.currentTimeMillis()
        )
    }

    private fun toJson(w: W) = JSONObject().put("t", w.temp).put("f", w.feels).put("h", w.hum).put("r", w.rain)
        .put("mx", w.max).put("mn", w.min).put("c", w.code).put("at", w.at).toString()

    private fun parse(s: String): W? = try {
        val o = JSONObject(s)
        W(o.getDouble("t"), o.getDouble("f"), o.getInt("h"), o.getInt("r"), o.getDouble("mx"), o.getDouble("mn"), o.getInt("c"), o.getLong("at"))
    } catch (e: Exception) { null }

    fun icon(code: Int): Int = when (code) {
        0 -> R.drawable.ic_sun
        1, 2 -> R.drawable.ic_partly
        3 -> R.drawable.ic_cloud
        45, 48 -> R.drawable.ic_fog
        in 51..67, in 80..82 -> R.drawable.ic_rain
        in 95..99 -> R.drawable.ic_storm
        else -> R.drawable.ic_cloud
    }
}

// ============================================================================
// Estadísticas del sistema (datos reales, consultas baratas)
// ============================================================================
object SysStats {
    private const val GB = 1073741824.0
    class Bat(val level: Int, val temp: Float, val volt: Float, val charging: Boolean)

    fun fmtBytes(b: Long): String = when {
        b >= 1L shl 30 -> "%.1f gb".format(b / GB)
        b >= 1L shl 20 -> "%.1f mb".format(b / 1048576.0)
        b >= 1024 -> "${b / 1024} kb"
        else -> "$b b"
    }

    /** [usado GB, total GB, fracción] */
    fun ram(ctx: Context): DoubleArray {
        val am = ctx.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val used = (mi.totalMem - mi.availMem) / GB
        return doubleArrayOf(used, mi.totalMem / GB, used * GB / mi.totalMem)
    }

    fun rom(): DoubleArray = try {
        val st = StatFs(Environment.getDataDirectory().path)
        val used = (st.totalBytes - st.availableBytes) / GB
        doubleArrayOf(used, st.totalBytes / GB, used * GB / st.totalBytes)
    } catch (e: Exception) { doubleArrayOf(0.0, 1.0, 0.0) }

    fun bat(ctx: Context): Bat {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val st = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        return Bat(
            if (level >= 0 && scale > 0) level * 100 / scale else 0,
            (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f,
            (i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0) / 1000f,
            st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        )
    }

    /** Potencia de carga aproximada en watts (algunos teléfonos no la informan). */
    fun watts(ctx: Context, volt: Float): Float {
        val bm = ctx.getSystemService(BatteryManager::class.java)
        var ua = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).toFloat()
        if (ua == Int.MIN_VALUE.toFloat() || ua == 0f) return 0f
        if (kotlin.math.abs(ua) < 20_000) ua *= 1000 // algunos fabricantes informan mA
        return kotlin.math.abs(ua) / 1_000_000f * volt
    }

    fun minutesToFull(ctx: Context): Long {
        val ms = ctx.getSystemService(BatteryManager::class.java).computeChargeTimeRemaining()
        return if (ms > 0) ms / 60_000 else -1
    }

    private var lastRx = -1L
    private var lastTx = -1L
    private var lastT = 0L

    /** [bajada B/s, subida B/s] desde la última llamada. */
    fun net(): FloatArray {
        val rx = TrafficStats.getTotalRxBytes(); val tx = TrafficStats.getTotalTxBytes(); val t = SystemClock.elapsedRealtime()
        val out = if (lastRx < 0 || t <= lastT) floatArrayOf(0f, 0f)
        else floatArrayOf((rx - lastRx) * 1000f / (t - lastT), (tx - lastTx) * 1000f / (t - lastT))
        lastRx = rx; lastTx = tx; lastT = t
        return out
    }

    fun rate(bps: Float): String = when {
        bps >= 1_000_000 -> String.format(Locale.US, "%.2f mb/s", bps / 1_000_000)
        bps >= 1000 -> "${(bps / 1000).toInt()} kb/s"
        else -> "${bps.toInt()} b/s"
    }

    fun uptime(): String {
        val m = SystemClock.elapsedRealtime() / 60000
        val d = m / 1440; val h = (m / 60) % 24; val mm = m % 60
        return if (d > 0) "${d}d${h.toString().padStart(2, '0')}h" else "${h.toString().padStart(2, '0')}h${mm.toString().padStart(2, '0')}m"
    }

    fun kernel(): String = System.getProperty("os.version")?.substringBefore('-') ?: "?"

    fun netLabel(ctx: Context): String {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return "?"
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "sin red"
        val base = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "datos"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "eth"
            else -> "red"
        }
        return if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) "$base+vpn" else base
    }

    fun vpn(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
    }

    fun cellular(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    }
}

// ============================================================================
// Registro de accesos (bóveda, apps bloqueadas, intrusos, modos)
// ============================================================================
object AccessLog {
    class E(val t: Long, val ok: Boolean, val kind: String, val what: String, val detail: String, val photo: String?)

    fun add(ctx: Context, ok: Boolean, kind: String, what: String, detail: String, photo: String? = null) {
        val p = Prefs(ctx)
        val arr = try { JSONArray(p.sp.getString("access_log", "[]")) } catch (e: Exception) { JSONArray() }
        val o = JSONObject().put("t", System.currentTimeMillis()).put("ok", ok).put("k", kind).put("w", what).put("d", detail)
        if (photo != null) o.put("p", photo)
        val out = JSONArray().put(o)
        for (i in 0 until min(arr.length(), 149)) out.put(arr.get(i))
        p.sp.edit().putString("access_log", out.toString()).apply()
    }

    fun list(ctx: Context): List<E> {
        val arr = try { JSONArray(Prefs(ctx).sp.getString("access_log", "[]")) } catch (e: Exception) { JSONArray() }
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            E(o.getLong("t"), o.getBoolean("ok"), o.optString("k"), o.optString("w"), o.optString("d"), o.optString("p").ifEmpty { null })
        }
    }

    fun clear(ctx: Context) = Prefs(ctx).sp.edit().remove("access_log").apply()
}

// ============================================================================
// Vibración y sonidos
// ============================================================================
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
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        ).build()
        sClick = p.load(app, R.raw.fx_click, 1); sOpen = p.load(app, R.raw.fx_open, 1); sDeny = p.load(app, R.raw.fx_deny, 1)
        pool = p
    }

    fun release() { pool?.release(); pool = null }
    fun tap(v: View) { haptic(v, HapticFeedbackConstants.VIRTUAL_KEY); play(sClick, .45f) }
    fun open(v: View) { haptic(v, if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY); play(sOpen, .55f) }
    fun long(v: View) = haptic(v, HapticFeedbackConstants.LONG_PRESS)
    fun deny(v: View) { haptic(v, if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS); play(sDeny, .7f) }
    private fun haptic(v: View, c: Int) { if (prefs.haptics) v.performHapticFeedback(c) }
    private fun play(id: Int, vol: Float) { if (!prefs.sounds) return; ensure(); pool?.play(id, vol, vol, 1, 0, 1f) }
}

// ============================================================================
// Fondo orbital para la pantalla de bloqueo (imagen fija: cero consumo)
// ============================================================================
object ThemeWallpaper {
    fun apply(ctx: Context, p: Palette, lockOnly: Boolean = true): Boolean = try {
        val d = ctx.resources.displayMetrics.density
        val w: Int; val h: Int
        if (Build.VERSION.SDK_INT >= 30) {
            val b = ctx.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            w = b.width(); h = b.height()
        } else { val dm = ctx.resources.displayMetrics; w = dm.widthPixels; h = dm.heightPixels }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(p.bg)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = w / 2f; val cy = h * 0.33f; val R = w * 0.40f
        paint.shader = RadialGradient(cx, cy, w * 0.8f, intArrayOf(withAlpha(p.primary, 0x38), withAlpha(p.secondary, 0x0C), Color.TRANSPARENT), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null

        // marcas
        for (i in 0 until 120) {
            val a = Math.toRadians(i * 3.0)
            val major = i % 10 == 0
            paint.color = withAlpha(p.primary, if (major) 0x99 else 0x40)
            paint.strokeWidth = (if (major) 2f else 1f) * d
            val r1 = R + 26 * d; val r2 = r1 - (if (major) 14 else 7) * d
            c.drawLine(cx + (r1 * sin(a)).toFloat(), cy - (r1 * cos(a)).toFloat(), cx + (r2 * sin(a)).toFloat(), cy - (r2 * cos(a)).toFloat(), paint)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2 * d; paint.color = withAlpha(p.primary, 0x88); c.drawCircle(cx, cy, R, paint)
        paint.strokeWidth = 1.5f * d; paint.color = withAlpha(p.secondary, 0x77)
        paint.pathEffect = DashPathEffect(floatArrayOf(3 * d, 9 * d), 0f); c.drawCircle(cx, cy, R * 0.85f, paint); paint.pathEffect = null
        paint.strokeWidth = 1f * d; paint.color = withAlpha(p.accent, 0x77)
        paint.pathEffect = DashPathEffect(floatArrayOf(60 * d, 20 * d), 0f); c.drawCircle(cx, cy, R * 0.69f, paint); paint.pathEffect = null
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 4 * d; paint.color = p.primary; paint.setShadowLayer(8 * d, 0f, 0f, p.primary)
        val o = RectF(cx - R - 10 * d, cy - R - 10 * d, cx + R + 10 * d, cy + R + 10 * d)
        c.drawArc(o, -90f, 90f, false, paint)
        paint.strokeWidth = 3 * d; paint.color = withAlpha(p.secondary, 0xCC); paint.setShadowLayer(6 * d, 0f, 0f, p.secondary)
        c.drawArc(o, 90f, 90f, false, paint)
        paint.clearShadowLayer(); paint.style = Paint.Style.FILL

        // katakana laterales
        paint.typeface = Fonts.mono(ctx); paint.textSize = 10 * d; paint.color = withAlpha(p.primary, 0x30)
        val kana = "アペックスシェルネットランナー接続確立"
        kana.forEachIndexed { i, ch -> c.drawText(ch.toString(), if (i % 2 == 0) 20 * d else w - 30 * d, h * 0.6f + i * 14 * d, paint) }

        paint.textAlign = Paint.Align.CENTER
        paint.letterSpacing = 0.5f; paint.textSize = 11 * d; paint.color = withAlpha(p.primary, 0xC0)
        c.drawText("APEX//SHELL", cx, h * 0.77f, paint)
        paint.letterSpacing = 0.35f; paint.textSize = 8 * d; paint.color = p.muted
        c.drawText(p.label.uppercase() + " · ネットランナー", cx, h * 0.77f + 18 * d, paint)

        val flags = if (lockOnly) WallpaperManager.FLAG_LOCK else WallpaperManager.FLAG_LOCK or WallpaperManager.FLAG_SYSTEM
        WallpaperManager.getInstance(ctx).setBitmap(bmp, null, true, flags)
        bmp.recycle()
        true
    } catch (t: Throwable) { false }
}
