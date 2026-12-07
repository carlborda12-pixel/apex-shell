package com.apextech.shell

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.admin.DevicePolicyManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.telephony.TelephonyManager
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import kotlin.math.abs
import kotlin.math.sqrt

// ============================================================================
// Vigilante de cambios · monitor de sistemas · alarma antirrobo
// ============================================================================

object Notify {
    const val CH_ALERT = "apex_alertas"
    const val CH_ALARM = "apex_alarma"
    const val CH_SVC = "apex_servicios"

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_ALERT, "alertas de seguridad", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_ALARM, "alarma antirrobo", NotificationManager.IMPORTANCE_HIGH).apply { setBypassDnd(true) })
        nm.createNotificationChannel(NotificationChannel(CH_SVC, "servicios de apex", NotificationManager.IMPORTANCE_LOW))
    }

    fun open(ctx: Context, action: String, code: Int): PendingIntent = PendingIntent.getActivity(ctx, code,
        Intent(ctx, MainActivity::class.java).putExtra("apex_action", action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun alert(ctx: Context, id: Int, title: String, text: String, action: String) {
        channels(ctx)
        val n = Notification.Builder(ctx, CH_ALERT).setSmallIcon(R.drawable.ic_shield).setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text)).setColor(T.p.primary).setAutoCancel(true)
            .setContentIntent(open(ctx, action, id)).build()
        try { ctx.getSystemService(NotificationManager::class.java).notify(id, n) } catch (e: SecurityException) { }
    }
}

// ---------------------------------------------------------------- vigilante

object Watchdog {
    class Ev(val t: Long, val sev: Int, val title: String, val detail: String)

    private fun label(ctx: Context, pkg: String) = try { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString() } catch (e: Exception) { pkg }

    @Suppress("DEPRECATION")
    fun snapshot(ctx: Context): JSONObject {
        val cr = ctx.contentResolver
        fun pkgs(key: String) = (Settings.Secure.getString(cr, key) ?: "").split(':').filter { it.isNotBlank() }.map { it.substringBefore('/') }.toSortedSet()
        val o = JSONObject()
        o.put("acc", JSONArray(pkgs("enabled_accessibility_services").toList()))
        o.put("nl", JSONArray(pkgs("enabled_notification_listeners").toList().filter { it != ctx.packageName }))
        o.put("adm", JSONArray(ctx.getSystemService(DevicePolicyManager::class.java).activeAdmins?.map { it.packageName }?.distinct()?.sorted() ?: emptyList<String>()))
        o.put("adb", Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1)
        o.put("ca", JSONArray(try {
            val ks = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
            ks.aliases().toList().filter { it.startsWith("user:") }.map { a ->
                (ks.getCertificate(a) as? java.security.cert.X509Certificate)?.subjectX500Principal?.name?.let { Regex("CN=([^,]+)").find(it)?.groupValues?.get(1) ?: it } ?: a
            }.sorted()
        } catch (e: Exception) { emptyList() }))
        val tm = ctx.getSystemService(TelephonyManager::class.java)
        o.put("sim", try { "${tm?.simOperator ?: ""}|${tm?.simOperatorName ?: ""}" } catch (e: Exception) { "" })
        val ao = ctx.getSystemService(AppOpsManager::class.java)
        val pm = ctx.packageManager
        val unk = ArrayList<String>()
        val apps = if (Ui.isTiramisu) pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())) else pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        for (pi in apps) {
            val ai = pi.applicationInfo ?: continue
            if ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 && (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) continue
            if (pi.requestedPermissions?.contains("android.permission.REQUEST_INSTALL_PACKAGES") == true) {
                val m = try { ao.unsafeCheckOpNoThrow("android:request_install_packages", ai.uid, pi.packageName) } catch (e: Exception) { AppOpsManager.MODE_DEFAULT }
                if (m == AppOpsManager.MODE_ALLOWED) unk += pi.packageName
            }
        }
        o.put("unk", JSONArray(unk.sorted()))
        o.put("apps", JSONArray(apps.filter { (it.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM == 0 }.map { it.packageName }.sorted()))
        return o
    }

    private fun list(o: JSONObject, k: String): Set<String> = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()

    fun events(p: Prefs): List<Ev> = try {
        val a = JSONArray(p.sp.getString("watch_events", "[]")); (0 until a.length()).map { val o = a.getJSONObject(it); Ev(o.getLong("t"), o.getInt("v"), o.getString("ti"), o.getString("d")) }
    } catch (e: Exception) { emptyList() }

    fun clear(p: Prefs) = p.sp.edit().remove("watch_events").apply()

    /** Compara con la foto anterior y avisa de lo que cambió. Devuelve los eventos nuevos. */
    @Suppress("DEPRECATION")
    fun run(ctx: Context): List<Ev> {
        val p = Prefs(ctx)
        val now = snapshot(ctx)
        val prevS = p.sp.getString("watch_snap", null)
        p.sp.edit().putString("watch_snap", now.toString()).putLong("watch_at", System.currentTimeMillis()).apply()
        if (prevS == null) return emptyList()
        val prev = JSONObject(prevS)
        val evs = ArrayList<Ev>()
        val t = System.currentTimeMillis()
        for (x in list(now, "acc") - list(prev, "acc")) evs += Ev(t, 4, "${label(ctx, x)} obtuvo accesibilidad", "puede leer la pantalla y tocar por vos. si no lo activaste vos, desactivalo ya")
        for (x in list(now, "nl") - list(prev, "nl")) evs += Ev(t, 3, "${label(ctx, x)} puede leer tus notificaciones", "incluye mensajes y códigos de verificación")
        for (x in list(now, "adm") - list(prev, "adm")) evs += Ev(t, 4, "${label(ctx, x)} es administrador del dispositivo", "puede bloquear o borrar el teléfono y es difícil de desinstalar")
        for (x in list(now, "ca") - list(prev, "ca")) evs += Ev(t, 4, "se instaló un certificado de usuario: $x", "permite espiar conexiones cifradas. si no lo instalaste vos, borralo en ajustes → seguridad → credenciales")
        for (x in list(now, "unk") - list(prev, "unk")) evs += Ev(t, 3, "${label(ctx, x)} puede instalar apps", "se le habilitó instalar apps desconocidas")
        if (now.optBoolean("adb") && !prev.optBoolean("adb")) evs += Ev(t, 2, "se activó la depuración usb", "con un cable se puede controlar el teléfono. apagala si no la usás")
        val simA = prev.optString("sim"); val simB = now.optString("sim")
        if (simA.isNotEmpty() && simA != "|" && simB != simA) evs += Ev(t, 3, "cambió la sim", "antes: ${simA.substringAfter('|')} · ahora: ${simB.substringAfter('|').ifEmpty { "sin sim" }}. si no fuiste vos, llamá a tu compañía (puede ser robo de línea)")
        val newApps = list(now, "apps") - list(prev, "apps")
        val pm = ctx.packageManager
        for (x in newApps) {
            val inst = try { if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(x).installingPackageName else pm.getInstallerPackageName(x) } catch (e: Exception) { null }
            if (inst == null || inst !in setOf("com.android.vending", "com.amazon.venezia", "com.sec.android.app.samsungapps", "org.fdroid.fdroid", "com.huawei.appmarket", "com.xiaomi.market"))
                evs += Ev(t, 2, "se instaló ${label(ctx, x)} desde fuera de la tienda", "revisala en el escudo → apps espía")
        }
        if (evs.isEmpty()) return evs
        val all = JSONArray()
        for (e in evs + events(p)) { if (all.length() >= 60) break; all.put(JSONObject().put("t", e.t).put("v", e.sev).put("ti", e.title).put("d", e.detail)) }
        p.sp.edit().putString("watch_events", all.toString()).apply()
        if (p.watch) evs.forEachIndexed { i, e -> Notify.alert(ctx, 2000 + (e.title.hashCode() and 0xFFF) + i, e.title, e.detail, "watch") }
        for (e in evs) AccessLog.add(ctx, e.sev < 3, "vigilante", e.title, "cambio detectado")
        return evs
    }
}

// ---------------------------------------------------------------- monitor de sistemas

object SiteMonitor {
    class Site(val url: String, val name: String)
    class St(val up: Boolean, val code: Int, val ms: Long, val certDays: Int, val at: Long, val fails: Int)

    fun sites(p: Prefs): List<Site> = try {
        val a = JSONArray(p.sp.getString("mon_sites", "[]")); (0 until a.length()).map { val o = a.getJSONObject(it); Site(o.getString("u"), o.getString("n")) }
    } catch (e: Exception) { emptyList() }

    fun setSites(p: Prefs, l: List<Site>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("u", it.url).put("n", it.name)) }
        p.sp.edit().putString("mon_sites", a.toString()).apply()
    }

    fun add(p: Prefs, url: String, name: String): Boolean {
        val u = (if (url.startsWith("http")) url else "https://$url").trim().trimEnd('/')
        val host = try { URL(u).host } catch (e: Exception) { return false }
        if (host.isNullOrEmpty() || sites(p).any { it.url == u }) return false
        setSites(p, sites(p) + Site(u, name.ifBlank { host }))
        return true
    }

    fun remove(p: Prefs, url: String) { setSites(p, sites(p).filter { it.url != url }) }

    fun state(p: Prefs): Map<String, St> = try {
        val o = JSONObject(p.sp.getString("mon_state", "{}"))
        o.keys().asSequence().associateWith { k -> val j = o.getJSONObject(k); St(j.getBoolean("up"), j.getInt("c"), j.getLong("ms"), j.getInt("cd"), j.getLong("at"), j.optInt("f")) }
    } catch (e: Exception) { emptyMap() }

    private fun check(s: Site, prev: St?): St {
        val t0 = System.currentTimeMillis()
        var code = 0
        try {
            val c = URL(s.url).openConnection() as HttpURLConnection
            c.connectTimeout = 10000; c.readTimeout = 10000; c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "ApexShell-Monitor/1.0")
            code = c.responseCode; c.disconnect()
        } catch (e: Exception) { }
        val ms = System.currentTimeMillis() - t0
        val days = if (prev != null && System.currentTimeMillis() - prev.at < 6 * 3600_000L && prev.certDays > -999) prev.certDays
            else try { TlsCheck.check(URL(s.url).host).chain.firstOrNull()?.daysLeft ?: -999 } catch (e: Exception) { -999 }
        val up = code in 200..399
        return St(up, code, ms, days, System.currentTimeMillis(), if (up) 0 else (prev?.fails ?: 0) + 1)
    }

    /** Revisa todos los sitios y avisa caídas, recuperaciones y certificados por vencer. */
    fun runAll(ctx: Context): Map<String, St> {
        val p = Prefs(ctx)
        val prev = state(p)
        val out = JSONObject()
        val res = HashMap<String, St>()
        for (s in sites(p)) {
            val old = prev[s.url]
            val st = check(s, old)
            res[s.url] = st
            out.put(s.url, JSONObject().put("up", st.up).put("c", st.code).put("ms", st.ms).put("cd", st.certDays).put("at", st.at).put("f", st.fails))
            val id = 3000 + (s.url.hashCode() and 0xFFF)
            if (p.monitorAlerts) {
                if (st.fails == 2) Notify.alert(ctx, id, "${s.name} está caído", "no responde (${if (st.code == 0) "sin conexión" else "error ${st.code}"}) · ${s.url}", "monitor")
                if (old != null && old.fails >= 2 && st.up) Notify.alert(ctx, id, "${s.name} volvió", "responde en ${st.ms} ms", "monitor")
                val key = "mon_cert_${s.url.hashCode()}"
                if (st.certDays in 0..13 && System.currentTimeMillis() - p.sp.getLong(key, 0) > 20 * 3600_000L) {
                    p.sp.edit().putLong(key, System.currentTimeMillis()).apply()
                    Notify.alert(ctx, id + 1, "el certificado de ${s.name} vence en ${st.certDays} días", s.url, "monitor")
                }
            }
        }
        p.sp.edit().putString("mon_state", out.toString()).putLong("mon_at", System.currentTimeMillis()).apply()
        return res
    }
}

// ---------------------------------------------------------------- tarea periódica

class ApexJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            try { Watchdog.run(applicationContext) } catch (e: Exception) { }
            val p = Prefs(applicationContext)
            if (System.currentTimeMillis() - p.sp.getLong("mon_at", 0) > 55 * 60_000L && SiteMonitor.sites(p).isNotEmpty())
                try { SiteMonitor.runAll(applicationContext) } catch (e: Exception) { }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    companion object {
        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java)
            if (js.getPendingJob(77) != null) return
            js.schedule(JobInfo.Builder(77, ComponentName(ctx, ApexJob::class.java)).setPeriodic(15 * 60_000L).setPersisted(true).build())
        }
    }
}

// ---------------------------------------------------------------- alarma antirrobo

class AlarmService : Service(), SensorEventListener {
    private var player: MediaPlayer? = null
    private var sm: SensorManager? = null
    private var base = FloatArray(3); private var baseSet = false; private var strikes = 0
    private var armedAt = 0L

    private val power = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_POWER_DISCONNECTED && byPower) trigger("desenchufaron el cargador") }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notif(text: String, alarm: Boolean): Notification {
        Notify.channels(this)
        return Notification.Builder(this, if (alarm) Notify.CH_ALARM else Notify.CH_SVC).setSmallIcon(R.drawable.ic_lock)
            .setContentTitle(if (alarm) "¡alarma antirrobo!" else "alarma armada").setContentText(text).setOngoing(true)
            .setColor(if (alarm) T.p.danger else T.p.primary).setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(Notify.open(this, "alarm", 4001)).build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        byPower = intent?.getBooleanExtra("power", true) ?: byPower
        byMotion = intent?.getBooleanExtra("motion", true) ?: byMotion
        val n = notif("se activa en 10 segundos · ${listOfNotNull(if (byMotion) "movimiento" else null, if (byPower) "cargador" else null).joinToString(" y ")}", false)
        if (Build.VERSION.SDK_INT >= 34) startForeground(4000, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(4000, n)
        armed = true; triggered = false; armedAt = System.currentTimeMillis() + 10_000
        if (Ui.isTiramisu) registerReceiver(power, IntentFilter(Intent.ACTION_POWER_DISCONNECTED), Context.RECEIVER_EXPORTED) else registerReceiver(power, IntentFilter(Intent.ACTION_POWER_DISCONNECTED))
        if (byMotion) {
            sm = getSystemService(SensorManager::class.java)
            sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        }
        AccessLog.add(this, true, "alarma", "antirrobo", "alarma armada")
        return START_STICKY
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (triggered || System.currentTimeMillis() < armedAt) return
        if (!baseSet) { base = e.values.clone(); baseSet = true; return }
        val d = sqrt((e.values[0] - base[0]).let { it * it } + (e.values[1] - base[1]).let { it * it } + (e.values[2] - base[2]).let { it * it })
        if (d > 2.2f) { if (++strikes >= 3) trigger("movieron el teléfono") } else { strikes = 0; for (i in 0..2) base[i] = base[i] * 0.9f + e.values[i] * 0.1f }
        if (abs(d) < 0.01f) return
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    private fun trigger(why: String) {
        if (triggered || System.currentTimeMillis() < armedAt) return
        triggered = true
        getSystemService(android.app.NotificationManager::class.java).notify(4000, notif("$why · abrí apex y desarmala con tu pin", true))
        AccessLog.add(this, false, "alarma", why, "alarma disparada")
        try {
            val am = getSystemService(AudioManager::class.java)
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        } catch (e: Exception) { }
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setDataSource(this@AlarmService, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
                isLooping = true; prepare(); start()
            }
        } catch (e: Exception) { }
        try {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 400), 0))
        } catch (e: Exception) { }
        try { startActivity(Intent(this, MainActivity::class.java).putExtra("apex_action", "alarm").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
    }

    override fun onDestroy() {
        armed = false; triggered = false
        try { unregisterReceiver(power) } catch (e: Exception) { }
        sm?.unregisterListener(this)
        player?.let { try { it.stop() } catch (e: Exception) { }; it.release() }; player = null
        try { getSystemService(Vibrator::class.java)?.cancel() } catch (e: Exception) { }
        AccessLog.add(this, true, "alarma", "antirrobo", "alarma desarmada")
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "apex.alarm.STOP"
        @Volatile var armed = false
        @Volatile var triggered = false
        @Volatile var byPower = true
        @Volatile var byMotion = true

        fun arm(ctx: Context, motion: Boolean, power: Boolean) {
            ctx.startForegroundService(Intent(ctx, AlarmService::class.java).putExtra("motion", motion).putExtra("power", power))
        }

        fun disarm(ctx: Context) { ctx.stopService(Intent(ctx, AlarmService::class.java)) }
    }
}
