package com.apextech.shell

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ExifInterface
import android.media.ImageReader
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Uri
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.view.Surface
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Calendar
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import kotlin.math.ln

// ============================================================================
// PIN propio (PBKDF2, nunca se guarda en claro)
// ============================================================================
object PinStore {
    const val LEN = 6
    fun has(p: Prefs) = p.sp.contains("pin_hash")

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 20_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun set(p: Prefs, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        p.sp.edit()
            .putString("pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("pin_hash", Base64.encodeToString(derive(pin, salt), Base64.NO_WRAP))
            .putInt("pin_fails", 0).apply()
    }

    fun check(p: Prefs, pin: String): Boolean {
        val salt = Base64.decode(p.sp.getString("pin_salt", "") ?: "", Base64.NO_WRAP)
        val hash = Base64.decode(p.sp.getString("pin_hash", "") ?: "", Base64.NO_WRAP)
        if (salt.isEmpty() || hash.isEmpty()) return false
        return MessageDigest.isEqual(derive(pin, salt), hash)
    }

    /** Bloqueo temporal tras 5 fallos seguidos. */
    fun lockedUntil(p: Prefs): Long = p.sp.getLong("pin_lock_until", 0)
    fun fail(p: Prefs): Int {
        val n = p.sp.getInt("pin_fails", 0) + 1
        val e = p.sp.edit().putInt("pin_fails", n)
        if (n % 5 == 0) e.putLong("pin_lock_until", System.currentTimeMillis() + 30_000L * (n / 5))
        e.apply()
        return n
    }
    fun ok(p: Prefs) = p.sp.edit().putInt("pin_fails", 0).apply()
}

// ============================================================================
// Bóveda: AES-256-GCM con llave del Android Keystore (la llave nunca sale del chip)
// ============================================================================
object Vault {
    private const val ALIAS = "apex_vault"
    class Note(val id: Long, var title: String, var body: String, var date: Long)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        kg.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return kg.generateKey()
    }

    fun enc(data: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return c.iv + c.doFinal(data)
    }

    fun dec(data: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
        return c.doFinal(data, 12, data.size - 12)
    }

    private fun notesFile(ctx: Context) = File(ctx.filesDir, "vault.bin")

    fun loadNotes(ctx: Context): MutableList<Note> = try {
        val f = notesFile(ctx)
        if (!f.exists()) mutableListOf() else {
            val arr = JSONArray(String(dec(f.readBytes()), Charsets.UTF_8))
            (0 until arr.length()).map { i -> arr.getJSONObject(i).let { Note(it.getLong("id"), it.getString("t"), it.getString("b"), it.getLong("d")) } }.toMutableList()
        }
    } catch (e: Exception) { mutableListOf() }

    fun saveNotes(ctx: Context, notes: List<Note>) {
        val arr = JSONArray()
        for (n in notes) arr.put(JSONObject().put("id", n.id).put("t", n.title).put("b", n.body).put("d", n.date))
        notesFile(ctx).writeBytes(enc(arr.toString().toByteArray(Charsets.UTF_8)))
    }

    fun savePhoto(ctx: Context, jpeg: ByteArray): String {
        val dir = File(ctx.filesDir, "intr").apply { mkdirs() }
        val name = "intr_${System.currentTimeMillis()}.bin"
        File(dir, name).writeBytes(enc(jpeg))
        return name
    }

    fun loadPhoto(ctx: Context, name: String): Bitmap? = try {
        val bytes = dec(File(File(ctx.filesDir, "intr"), name).readBytes())
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        val rot = when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f
        }
        if (rot == 0f) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot) }, true)
    } catch (e: Exception) { null }

    fun deletePhoto(ctx: Context, name: String) { File(File(ctx.filesDir, "intr"), name).delete() }
}

// ============================================================================
// Foto del intruso: una captura silenciosa con la cámara frontal (Camera2, sin librerías)
// ============================================================================
object IntruderCam {
    @SuppressLint("MissingPermission")
    fun capture(ctx: Context, done: (ByteArray?) -> Unit) {
        if (ctx.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) { done(null); return }
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = try {
            cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT }
        } catch (e: Exception) { null } ?: run { done(null); return }
        val thread = HandlerThread("apex-cam").apply { start() }
        val h = Handler(thread.looper)
        val finished = AtomicBoolean(false)
        var device: CameraDevice? = null
        var reader: ImageReader? = null
        var tex: SurfaceTexture? = null
        fun finish(b: ByteArray?) {
            if (!finished.compareAndSet(false, true)) return
            try { device?.close() } catch (e: Exception) { }
            try { reader?.close() } catch (e: Exception) { }
            try { tex?.release() } catch (e: Exception) { }
            thread.quitSafely()
            MAIN.post { done(b) }
        }
        h.postDelayed({ finish(null) }, 5000)
        try {
            val ch = cm.getCameraCharacteristics(id)
            val map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val size = map?.getOutputSizes(ImageFormat.JPEG)?.filter { it.width <= 1280 }?.maxByOrNull { it.width * it.height }
                ?: run { finish(null); return }
            val sensor = ch.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 270
            reader = ImageReader.newInstance(size.width, size.height, ImageFormat.JPEG, 2).apply {
                setOnImageAvailableListener({ r ->
                    val img = r.acquireLatestImage()
                    if (img != null) {
                        val buf = img.planes[0].buffer
                        val bytes = ByteArray(buf.remaining()).also { buf.get(it) }
                        img.close()
                        finish(bytes)
                    }
                }, h)
            }
            tex = SurfaceTexture(0).apply { setDefaultBufferSize(640, 480) }
            val preview = Surface(tex)
            cm.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(cam: CameraDevice) {
                    device = cam
                    @Suppress("DEPRECATION")
                    cam.createCaptureSession(listOf(preview, reader!!.surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(s: CameraCaptureSession) {
                            try {
                                // unos cuadros de vista previa para que ajuste la exposición, y después la foto
                                val pre = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply { addTarget(preview) }
                                s.setRepeatingRequest(pre.build(), null, h)
                                h.postDelayed({
                                    try {
                                        val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                                            addTarget(reader!!.surface)
                                            set(CaptureRequest.JPEG_ORIENTATION, sensor)
                                            set(CaptureRequest.JPEG_QUALITY, 80.toByte())
                                        }
                                        s.capture(req.build(), null, h)
                                    } catch (e: Exception) { finish(null) }
                                }, 700)
                            } catch (e: Exception) { finish(null) }
                        }
                        override fun onConfigureFailed(s: CameraCaptureSession) = finish(null)
                    }, h)
                }
                override fun onDisconnected(cam: CameraDevice) = finish(null)
                override fun onError(cam: CameraDevice, error: Int) = finish(null)
            }, h)
        } catch (e: Exception) { finish(null) }
    }
}

// ============================================================================
// Auditoría de privacidad + detector de apps espía + origen dudoso
// ============================================================================
object Audit {
    class AppRisk(
        val pkg: String, val label: String, val flags: List<String>, val spyScore: Int,
        val sideloaded: Boolean, val launcher: Boolean, val staleYears: Int, val installer: String?
    ) {
        val level: Int get() = when { spyScore >= 8 -> 3; spyScore >= 6 -> 2; spyScore >= 4 -> 1; else -> 0 }
    }

    class Report(
        val scanned: Int, val cats: Map<String, List<String>>, val risky: List<AppRisk>,
        val spy: List<AppRisk>, val dubious: List<AppRisk>, val stale: List<AppRisk>, val unknownSources: List<String>, val score: Int
    )

    @Volatile var last: Report? = null

    private val STORES = setOf("com.android.vending", "com.sec.android.app.samsungapps", "com.huawei.appmarket", "com.xiaomi.market",
        "com.xiaomi.mipicks", "com.amazon.venezia", "org.fdroid.fdroid", "com.heytap.market", "com.oppo.market", "com.motorola.ccc.ota")

    @Suppress("DEPRECATION")
    fun run(ctx: Context, prefs: Prefs): Report {
        val pm = ctx.packageManager
        val pkgs: List<PackageInfo> = if (Ui.isTiramisu) pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        else pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        val cr = ctx.contentResolver
        val acc = (Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").split(':').map { it.substringBefore('/') }.toSet()
        val nls = (Settings.Secure.getString(cr, "enabled_notification_listeners") ?: "").split(':').map { it.substringBefore('/') }.toSet()
        val admins = ctx.getSystemService(DevicePolicyManager::class.java).activeAdmins?.map { it.packageName }?.toSet() ?: emptySet()
        val launchers = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName }.toSet()
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val ignored = prefs.ignoredRisks
        val now = System.currentTimeMillis()

        val cats = linkedMapOf<String, MutableList<String>>(
            "camara" to mutableListOf(), "microfono" to mutableListOf(), "ubicacion" to mutableListOf(), "ubic_siempre" to mutableListOf(),
            "contactos" to mutableListOf(), "sms" to mutableListOf(), "accesibilidad" to mutableListOf(), "admin" to mutableListOf(), "notificaciones" to mutableListOf()
        )
        val unknownSources = ArrayList<String>()
        val all = ArrayList<AppRisk>()

        for (pi in pkgs) {
            val ai = pi.applicationInfo ?: continue
            if (pi.packageName == ctx.packageName) continue
            val system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 && (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            if (system) continue
            val label = ai.loadLabel(pm).toString().lowercase()
            val granted = HashSet<String>()
            val req = pi.requestedPermissions
            val fl = pi.requestedPermissionsFlags
            if (req != null && fl != null) for (i in req.indices) if ((fl[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0) granted += req[i]

            val flags = ArrayList<String>()
            var s = 0
            fun has(p: String) = p in granted
            if (has(Manifest.permission.CAMERA)) { cats["camara"]!! += label; flags += "cámara"; s += 1 }
            if (has(Manifest.permission.RECORD_AUDIO)) { cats["microfono"]!! += label; flags += "micrófono"; s += 1 }
            if (has(Manifest.permission.ACCESS_FINE_LOCATION) || has(Manifest.permission.ACCESS_COARSE_LOCATION)) { cats["ubicacion"]!! += label }
            if (has(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) { cats["ubic_siempre"]!! += label; flags += "ubicación siempre"; s += 2 }
            if (has(Manifest.permission.READ_CONTACTS)) { cats["contactos"]!! += label; flags += "contactos"; s += 1 }
            if (has(Manifest.permission.READ_SMS) || has(Manifest.permission.RECEIVE_SMS)) { cats["sms"]!! += label; flags += "lee sms"; s += 2 }
            if (has(Manifest.permission.READ_CALL_LOG)) { flags += "registro de llamadas"; s += 1 }
            if (pi.packageName in acc) { cats["accesibilidad"]!! += label; flags += "accesibilidad"; s += 3 }
            if (pi.packageName in admins) { cats["admin"]!! += label; flags += "admin. dispositivo"; s += 3 }
            if (pi.packageName in nls) { cats["notificaciones"]!! += label; flags += "lee notificaciones"; s += 2 }

            val installer = try {
                if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pi.packageName).installingPackageName
                else pm.getInstallerPackageName(pi.packageName)
            } catch (e: Exception) { null }
            val sideloaded = installer == null || installer !in STORES
            val launcher = pi.packageName in launchers
            if (!launcher) { s += 2; flags += "sin ícono" }
            if (sideloaded) s += 2

            if (Manifest.permission.REQUEST_INSTALL_PACKAGES in (req ?: emptyArray())) {
                val mode = try { ops.unsafeCheckOpNoThrow("android:request_install_packages", ai.uid, pi.packageName) } catch (e: Exception) { AppOpsManager.MODE_DEFAULT }
                if (mode == AppOpsManager.MODE_ALLOWED) unknownSources += label
            }
            val years = ((now - pi.lastUpdateTime) / (365L * 24 * 3600 * 1000)).toInt()
            if (pi.packageName !in ignored) all += AppRisk(pi.packageName, label, flags, s, sideloaded, launcher, years, installer)
        }

        // apps sin ícono y sin permisos sensibles no son sospechosas por sí solas
        val spy = all.filter { it.level >= 2 && (it.flags.any { f -> f in setOf("accesibilidad", "admin. dispositivo", "lee notificaciones", "lee sms") }) }.sortedByDescending { it.spyScore }
        val risky = all.filter { it.level >= 1 && it !in spy && it.flags.any { f -> f != "sin ícono" } }.sortedByDescending { it.spyScore }
        val dubious = all.filter { it.sideloaded && it.launcher && it !in spy }.sortedBy { it.label }
        val stale = all.filter { it.staleYears >= 2 && it.launcher }.sortedByDescending { it.staleYears }
        val score = (100 - spy.count { it.level == 3 } * 18 - spy.count { it.level == 2 } * 10 - risky.size * 3 - dubious.size * 2 - unknownSources.size * 4).coerceIn(5, 100)
        return Report(all.size, cats, risky, spy, dubious, stale, unknownSources, score).also { last = it }
    }
}

// ============================================================================
// Estado del dispositivo
// ============================================================================
object DeviceCheck {
    class Check(val icon: Int, val name: String, val detail: String, val ok: Boolean, val fix: String = "", val intent: Intent? = null)

    fun run(ctx: Context, unknownSources: List<String>): List<Check> {
        val cr = ctx.contentResolver
        val out = ArrayList<Check>()
        val secure = ctx.getSystemService(KeyguardManager::class.java).isDeviceSecure
        out += Check(R.drawable.ic_lock, "bloqueo de pantalla", if (secure) "configurado" else "sin bloqueo · cualquiera entra", secure, "configurar", Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD))

        val patch = Build.VERSION.SECURITY_PATCH
        val months = try {
            val (y, m) = patch.split("-").let { it[0].toInt() to it[1].toInt() }
            val now = Calendar.getInstance()
            (now.get(Calendar.YEAR) - y) * 12 + (now.get(Calendar.MONTH) + 1 - m)
        } catch (e: Exception) { 0 }
        out += Check(R.drawable.ic_shield, "parche de seguridad", if (months <= 3) "$patch · al día" else "$patch · hace $months meses", months <= 3, "actualizar", Intent("android.settings.SYSTEM_UPDATE_SETTINGS"))

        val enc = ctx.getSystemService(DevicePolicyManager::class.java).storageEncryptionStatus
        val encOk = enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE || enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER || enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY
        out += Check(R.drawable.ic_chip, "almacenamiento cifrado", if (encOk) "activo" else "inactivo", encOk, "", null)

        val adb = Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1
        out += Check(R.drawable.ic_usb, "depuración usb", if (adb) "ACTIVA · con un cable se accede al teléfono" else "desactivada", !adb, "desactivar", Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        val dev = Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        out += Check(R.drawable.ic_code, "opciones de desarrollador", if (dev) "activas" else "desactivadas", !dev, "desactivar", Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))

        out += Check(R.drawable.ic_apk, "instalar apps desconocidas",
            if (unknownSources.isEmpty()) "ninguna app puede" else "permitido para ${unknownSources.take(2).joinToString(", ")}${if (unknownSources.size > 2) "…" else ""}",
            unknownSources.isEmpty(), "revisar", Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))

        val root = rooted()
        out += Check(R.drawable.ic_root, "root", if (root) "DETECTADO · las protecciones de android no aplican" else "no detectado", !root)

        val dns = Settings.Global.getString(cr, "private_dns_mode") ?: "opportunistic"
        val dnsOk = dns == "hostname"
        out += Check(R.drawable.ic_dns, "dns privado", when (dns) { "hostname" -> "activo · ${Settings.Global.getString(cr, "private_dns_specifier") ?: ""}"; "off" -> "desactivado · tu proveedor ve tus sitios"; else -> "automático · mejor fijar uno" }, dnsOk, "activar", Intent("android.settings.WIRELESS_SETTINGS"))

        val vpn = SysStats.vpn(ctx)
        out += Check(R.drawable.ic_shield, "vpn", if (vpn) "activa" else "inactiva · recomendada en wifi públicas", vpn, "abrir", Intent(Settings.ACTION_VPN_SETTINGS))
        return out
    }

    private fun rooted(): Boolean {
        val paths = listOf("/system/xbin/su", "/system/bin/su", "/sbin/su", "/su/bin/su", "/data/local/xbin/su", "/data/local/bin/su", "/system/app/Superuser.apk", "/data/adb/magisk")
        return paths.any { File(it).exists() } || Build.TAGS?.contains("test-keys") == true
    }
}

// ============================================================================
// Verificador de links + anti-phishing (todo local, no se envía nada)
// ============================================================================
object LinkCheck {
    class Result(val url: String, val score: Int, val reasons: List<Pair<Int, String>>) {
        /** 0 = seguro, 1 = dudoso, 2 = peligroso */
        val level: Int get() = when { score >= 60 -> 2; score >= 30 -> 1; else -> 0 }
        val verdict: String get() = when (level) { 2 -> "peligroso"; 1 -> "dudoso"; else -> "parece seguro" }
    }

    private val URL_RX = Regex("(?i)\\b((?:https?://|www\\.)[^\\s<>\"]+|[a-z0-9][a-z0-9-]{1,62}(?:\\.[a-z0-9-]{1,62})*\\.(?:com|net|org|ar|top|xyz|info|click|link|site|online|shop|live|io|co|me|ly|gl|app|dev|ru|cn|tk|ml|ga|cf|gq|zip|mov|vip|cc|lat|store|bio)(?:/[^\\s<>\"]*)?)")
    private val RISKY_TLD = setOf("top", "xyz", "click", "link", "zip", "mov", "gq", "tk", "ml", "cf", "ga", "work", "rest", "buzz", "loan", "vip", "lat", "icu", "cfd", "sbs", "online", "site", "live", "shop")
    private val SHORT = setOf("bit.ly", "tinyurl.com", "t.co", "cutt.ly", "is.gd", "rb.gy", "acortar.link", "shorturl.at", "goo.gl", "ow.ly", "t.ly", "s.id", "tiny.cc", "rebrand.ly", "bitly.com")
    private val BRANDS = mapOf(
        "bna" to "bna.com.ar", "nacion" to "bna.com.ar", "galicia" to "bancogalicia.com", "santander" to "santander.com.ar",
        "macro" to "macro.com.ar", "bbva" to "bbva.com.ar", "mercadopago" to "mercadopago.com.ar", "mercadolibre" to "mercadolibre.com.ar",
        "afip" to "afip.gob.ar", "arca" to "arca.gob.ar", "anses" to "anses.gob.ar", "mibanco" to "", "correoargentino" to "correoargentino.com.ar",
        "whatsapp" to "whatsapp.com", "netflix" to "netflix.com", "paypal" to "paypal.com", "apple" to "apple.com", "microsoft" to "microsoft.com",
        "google" to "google.com", "instagram" to "instagram.com", "facebook" to "facebook.com", "uala" to "uala.com.ar", "naranjax" to "naranjax.com",
        "brubank" to "brubank.com", "personalpay" to "personalpay.com.ar", "modo" to "modo.com.ar"
    )
    private val TRUSTED = setOf("google.com", "drive.google.com", "docs.google.com", "youtube.com", "youtu.be", "whatsapp.com", "wa.me", "instagram.com",
        "facebook.com", "mercadolibre.com.ar", "mercadopago.com.ar", "bna.com.ar", "gob.ar", "github.com", "microsoft.com", "apple.com", "netflix.com", "spotify.com", "maps.app.goo.gl")
    private val BAIT = listOf("suspend", "bloque", "verific", "valid", "actualiz", "urgente", "premio", "ganaste", "sorteo", "reembolso", "multa", "deuda", "paquete retenido", "clave", "token", "login", "inicia sesion", "iniciá sesión", "confirmá", "confirma tus datos")

    fun extract(text: String): List<String> = URL_RX.findAll(text).map { it.value.trimEnd('.', ',', ')', '!', '?') }.toList()

    fun registrable(host: String): String {
        val parts = host.split('.').filter { it.isNotEmpty() }
        if (parts.size <= 2) return host
        val sld = parts[parts.size - 2]
        return if (sld in setOf("com", "gob", "gov", "net", "org", "edu", "co", "mil", "int") && parts.last().length == 2) parts.takeLast(3).joinToString(".") else parts.takeLast(2).joinToString(".")
    }

    fun analyze(raw: String): Result {
        val url = raw.trim()
        val u = try { Uri.parse(if (url.contains("://")) url else "http://$url") } catch (e: Exception) { null }
        val host = (u?.host ?: "").lowercase()
        val reasons = ArrayList<Pair<Int, String>>()
        var s = 0
        if (host.isEmpty()) return Result(url, 50, listOf(2 to "no parece un link válido"))
        val reg = registrable(host)
        val tld = host.substringAfterLast('.')
        if (TRUSTED.any { host == it || host.endsWith(".$it") }) return Result(url, 0, listOf(0 to "dominio conocido: $reg"))

        if (host.startsWith("xn--") || host.contains(".xn--")) { s += 40; reasons += 2 to "usa caracteres falsos (punycode) para imitar otro sitio" }
        if (Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(host)) { s += 35; reasons += 2 to "es una dirección ip, no un dominio" }
        if (reg in SHORT) { s += 25; reasons += 1 to "es un link acortado: oculta el destino real" }
        if (tld in RISKY_TLD) { s += 25; reasons += 2 to "dominio .$tld: barato y muy usado en estafas" }
        val flat = host.replace("-", "").replace(".", "")
        for ((brand, official) in BRANDS) {
            if (flat.contains(brand) && (official.isEmpty() || (reg != official && !host.endsWith(".$official")))) {
                s += 45; reasons += 2 to "imita a ${if (official.isNotEmpty()) official else brand}"; break
            }
        }
        if (url.contains('@')) { s += 20; reasons += 2 to "tiene un @ que puede esconder el destino" }
        if (host.count { it == '.' } >= 4) { s += 10; reasons += 1 to "demasiados subdominios" }
        if (host.count { it == '-' } >= 2) { s += 10; reasons += 1 to "muchos guiones en el dominio" }
        val path = (u?.path ?: "").lowercase()
        if (listOf("login", "signin", "verify", "verific", "update", "secure", "cuenta", "account", "banking").any { path.contains(it) }) { s += 15; reasons += 1 to "pide iniciar sesión o verificar datos" }
        if (u?.scheme == "http") { s += 10; reasons += 1 to "sin https: la conexión no está cifrada" }
        else reasons += 1 to "usa https, pero eso no lo hace seguro"
        if (s == 0) reasons.clear()
        if (reasons.isEmpty()) reasons += 0 to "no se encontraron señales de riesgo"
        return Result(url, s.coerceAtMost(100), reasons)
    }

    /** Analiza un mensaje: link raro, o texto de "carnada" + link. */
    fun analyzeMessage(title: String, text: String): Result? {
        val urls = extract(text)
        if (urls.isEmpty()) return null
        val worst = urls.map { analyze(it) }.maxByOrNull { it.score } ?: return null
        val lower = (title + " " + text).lowercase()
        val bait = BAIT.count { lower.contains(it) }
        val unknownSender = title.trim().startsWith("+") || title.trim().firstOrNull()?.isDigit() == true
        var score = worst.score + bait * 10 + if (unknownSender) 10 else 0
        val reasons = ArrayList(worst.reasons.filter { it.first > 0 })
        if (bait > 0) reasons += 1 to "usa palabras típicas de estafa (urgencia, verificar, premio)"
        if (unknownSender) reasons += 1 to "llegó de un número desconocido"
        score = score.coerceAtMost(100)
        return if (score >= 30) Result(worst.url, score, reasons) else Result(worst.url, score, listOf(0 to "link verificado · ${registrable(Uri.parse(if (worst.url.contains("://")) worst.url else "http://${worst.url}").host ?: "")}"))
    }
}

// ============================================================================
// Generador de contraseñas + verificación de filtraciones (k-anonimato)
// ============================================================================
object PassGen {
    private const val UP = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val LOW = "abcdefghijkmnopqrstuvwxyz"
    private const val DIG = "23456789"
    private const val SYM = "#\$%&@!?*+=-_"
    private val rnd = SecureRandom()

    fun generate(len: Int, up: Boolean, low: Boolean, dig: Boolean, sym: Boolean): String {
        val sets = listOfNotNull(UP.takeIf { up }, LOW.takeIf { low }, DIG.takeIf { dig }, SYM.takeIf { sym }).ifEmpty { listOf(LOW) }
        val all = sets.joinToString("")
        val out = CharArray(len) { all[rnd.nextInt(all.length)] }
        sets.forEachIndexed { i, s -> if (i < len) out[rnd.nextInt(len)] = s[rnd.nextInt(s.length)] }
        return String(out)
    }

    fun bits(len: Int, up: Boolean, low: Boolean, dig: Boolean, sym: Boolean): Int {
        val pool = (if (up) UP.length else 0) + (if (low) LOW.length else 0) + (if (dig) DIG.length else 0) + (if (sym) SYM.length else 0)
        return if (pool <= 1) 0 else (len * ln(pool.toDouble()) / ln(2.0)).toInt()
    }

    fun strength(bits: Int): String = when { bits >= 100 -> "muy fuerte"; bits >= 70 -> "fuerte"; bits >= 50 -> "aceptable"; else -> "débil" }

    /** Cuántas veces apareció en filtraciones (-1 si no hay conexión). Solo se envían 5 caracteres del SHA-1. */
    fun pwnedCount(pass: String): Int = try {
        val sha = MessageDigest.getInstance("SHA-1").digest(pass.toByteArray()).joinToString("") { "%02X".format(it) }
        val con = URL("https://api.pwnedpasswords.com/range/${sha.take(5)}").openConnection() as HttpURLConnection
        con.setRequestProperty("Add-Padding", "true")
        con.connectTimeout = 8000; con.readTimeout = 8000
        val body = con.inputStream.bufferedReader().use { it.readText() }
        con.disconnect()
        body.lineSequence().map { it.trim().split(':') }.firstOrNull { it.size == 2 && it[0] == sha.drop(5) }?.get(1)?.toIntOrNull() ?: 0
    } catch (e: Exception) { -1 }
}

// ============================================================================
// Red: info de la conexión, alerta de wifi insegura y escáner de dispositivos
// ============================================================================
object NetScan {
    class Info(val wifi: Boolean, val ssid: String?, val security: String?, val insecure: Boolean, val rssi: Int, val freqMhz: Int,
               val ip: String?, val prefix: Int, val gateway: String?, val dns: List<String>, val privateDns: String?, val vpn: Boolean)
    class Dev(val ip: String, val name: String?, val ports: List<Int>, val kind: String, val icon: Int, val warn: Boolean, val note: String)

    @Suppress("DEPRECATION")
    fun info(ctx: Context): Info {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val net = cm.activeNetwork
        val caps = cm.getNetworkCapabilities(net)
        val lp: LinkProperties? = cm.getLinkProperties(net)
        val wifi = caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
        var ip: String? = null; var prefix = 24
        lp?.linkAddresses?.firstOrNull { it.address is Inet4Address }?.let { ip = it.address.hostAddress; prefix = it.prefixLength }
        val gw = lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress
        val dns = lp?.dnsServers?.mapNotNull { it.hostAddress } ?: emptyList()
        var ssid: String? = null; var sec: String? = null; var rssi = 0; var freq = 0
        if (wifi) {
            val wm = ctx.applicationContext.getSystemService(WifiManager::class.java)
            val wi: WifiInfo? = wm?.connectionInfo
            ssid = wi?.ssid?.trim('"')?.takeIf { it.isNotEmpty() && it != "<unknown ssid>" }
            rssi = wi?.rssi ?: 0; freq = wi?.frequency ?: 0
            sec = if (Build.VERSION.SDK_INT >= 31 && wi != null) when (wi.currentSecurityType) {
                WifiInfo.SECURITY_TYPE_OPEN -> "abierta"; WifiInfo.SECURITY_TYPE_OWE -> "owe"; WifiInfo.SECURITY_TYPE_WEP -> "wep"
                WifiInfo.SECURITY_TYPE_PSK -> "wpa2"; WifiInfo.SECURITY_TYPE_SAE -> "wpa3"; WifiInfo.SECURITY_TYPE_EAP, WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE -> "enterprise"
                else -> null
            } else try {
                wm?.scanResults?.firstOrNull { it.BSSID == wi?.bssid }?.capabilities?.let { c ->
                    when { c.contains("SAE") -> "wpa3"; c.contains("EAP") -> "enterprise"; c.contains("PSK") -> "wpa2"; c.contains("WEP") -> "wep"; else -> "abierta" }
                }
            } catch (e: Exception) { null }
        }
        val vpn = caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) == true
        return Info(wifi, ssid, sec, wifi && (sec == "abierta" || sec == "wep"), rssi, freq, ip, prefix, gw, dns, lp?.privateDnsServerName, vpn)
    }

    // ------------------------------------------------------------------ redes wifi cercanas

    class Near(val ssid: String, val bssid: String, val security: String, val level: Int, val freqMhz: Int,
               val wps: Boolean, val connected: Boolean, val risk: Int, val note: String) {
        /** 0 a 4 rayitas de señal. */
        val bars: Int get() = when { level >= -55 -> 4; level >= -67 -> 3; level >= -75 -> 2; level >= -85 -> 1; else -> 0 }
        val band: String get() = when { freqMhz >= 5925 -> "6 ghz"; freqMhz >= 4900 -> "5 ghz"; else -> "2.4 ghz" }
    }

    /** Qué falta para poder ver las redes cercanas (Android exige ubicación). */
    fun nearbyBlocker(ctx: Context): String? {
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return "permiso"
        val lm = ctx.getSystemService(android.location.LocationManager::class.java)
        if (lm != null && !lm.isLocationEnabled) return "ubicacion"
        val wm = ctx.applicationContext.getSystemService(WifiManager::class.java)
        if (wm != null && !wm.isWifiEnabled) return "wifi"
        return null
    }

    private fun secOf(c: String): String = when {
        c.contains("WEP") -> "wep"
        c.contains("SAE") && c.contains("PSK") -> "wpa2/wpa3"
        c.contains("SAE") -> "wpa3"
        c.contains("OWE") -> "owe"
        c.contains("EAP") -> "enterprise"
        c.contains("RSN") && c.contains("PSK") -> "wpa2"
        c.contains("WPA") && c.contains("PSK") -> "wpa"
        else -> "abierta"
    }

    /**
     * Pide un escaneo de redes y devuelve la lista analizada. Android limita los escaneos
     * (4 cada 2 minutos), así que si no deja, se usan los últimos resultados.
     */
    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun nearby(ctx: Context, done: (List<Near>) -> Unit) {
        val app = ctx.applicationContext
        val wm = app.getSystemService(WifiManager::class.java) ?: run { MAIN.post { done(emptyList()) }; return }
        var finished = false
        lateinit var rx: android.content.BroadcastReceiver
        val finish = {
            if (!finished) {
                finished = true
                try { app.unregisterReceiver(rx) } catch (e: Exception) { }
                BG.execute {
                    val list = try { analyze(wm, wm.scanResults ?: emptyList()) } catch (e: Exception) { emptyList() }
                    MAIN.post { done(list) }
                }
            }
        }
        rx = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { finish() }
        }
        val f = android.content.IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        if (Ui.isTiramisu) app.registerReceiver(rx, f, Context.RECEIVER_EXPORTED) else app.registerReceiver(rx, f)
        val started = try { wm.startScan() } catch (e: Exception) { false }
        MAIN.postDelayed({ finish() }, if (started) 8000L else 300L)
    }

    @Suppress("DEPRECATION")
    private fun analyze(wm: WifiManager, raw: List<android.net.wifi.ScanResult>): List<Near> {
        val cur = try { wm.connectionInfo } catch (e: Exception) { null }
        val curBssid = cur?.bssid
        val curSsid = cur?.ssid?.trim('"')
        // misma red con distintas seguridades = posible red gemela (evil twin)
        val secsBySsid = HashMap<String, MutableSet<String>>()
        for (r in raw) { val n = r.SSID ?: ""; if (n.isNotEmpty()) secsBySsid.getOrPut(n) { HashSet() } += secOf(r.capabilities ?: "") }
        val best = LinkedHashMap<String, android.net.wifi.ScanResult>()
        for (r in raw.sortedByDescending { it.level }) {
            val key = (r.SSID ?: "").ifEmpty { "~" + r.BSSID }
            val prev = best[key]
            if (prev == null || (r.BSSID == curBssid)) best[key] = r
        }
        return best.values.map { r ->
            val ssid = r.SSID ?: ""
            val caps = r.capabilities ?: ""
            val sec = secOf(caps)
            val wps = caps.contains("WPS")
            val connected = r.BSSID == curBssid || (ssid.isNotEmpty() && ssid == curSsid)
            val secs = secsBySsid[ssid] ?: emptySet()
            val twin = ssid.isNotEmpty() && secs.size > 1 && ("abierta" in secs || "wep" in secs)
            val notes = ArrayList<String>()
            var risk = 0
            when (sec) {
                "abierta" -> { risk = 2; notes += "sin contraseña: cualquiera ve lo que navegás" }
                "wep" -> { risk = 2; notes += "wep se rompe en minutos" }
                "wpa" -> { risk = 1; notes += "wpa viejo (tkip)" }
            }
            if (twin) { risk = 2; notes.add(0, "posible red gemela falsa: mismo nombre con otra seguridad") }
            if (wps && risk < 1) { risk = 1; notes += "wps activo: se puede forzar el pin" } else if (wps) notes += "wps activo"
            if (ssid.isEmpty()) notes += "red oculta"
            Near(ssid.ifEmpty { "(oculta)" }, r.BSSID ?: "", sec, r.level, r.frequency, wps, connected, risk, notes.joinToString(" · "))
        }.sortedWith(compareByDescending<Near> { it.connected }.thenByDescending { it.risk }.thenByDescending { it.level })
    }

    // ------------------------------------------------------------------ equipos en mi red

    private val PORTS = intArrayOf(80, 443, 22, 53, 554, 8008, 8009, 445, 139, 3389, 5555, 1883, 8080, 8443, 9100, 62078, 7000, 49152, 5000, 23)

    /**
     * Escanea la red local (máx. /24). Combina tres métodos porque muchos celulares no
     * responden al ping: puertos tcp, anuncios upnp/ssdp (tv, router, consolas) y mdns
     * (iphone, chromecast, impresoras). Cada dispositivo encontrado se informa al momento.
     */
    fun scan(info: Info, found: (Dev) -> Unit, done: (List<Dev>) -> Unit, ctx: Context? = null) {
        val ip = info.ip ?: run { MAIN.post { done(emptyList()) }; return }
        val base = ip.substringBeforeLast('.')
        val pool = Executors.newFixedThreadPool(48)
        val out = java.util.concurrent.ConcurrentHashMap<String, Dev>()
        val hints = java.util.concurrent.ConcurrentHashMap<String, String>()   // ip -> nombre por ssdp/mdns
        fun report(host: String, name: String?, open: List<Int>) {
            val d = classify(host, name ?: hints[host], open, host == info.gateway)
            val prev = out[host]
            if (prev != null && prev.name != null && prev.name != "desconocido" && d.name == "desconocido") return
            out[host] = d
            MAIN.post { found(d) }
        }
        // 1) anuncios upnp/ssdp
        BG.execute {
            try {
                java.net.DatagramSocket().use { sock ->
                    sock.soTimeout = 600
                    val msg = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: ssdp:all\r\n\r\n".toByteArray()
                    val grp = InetAddress.getByName("239.255.255.250")
                    repeat(2) { sock.send(java.net.DatagramPacket(msg, msg.size, grp, 1900)) }
                    val buf = ByteArray(2048)
                    val until = System.currentTimeMillis() + 3500
                    while (System.currentTimeMillis() < until) {
                        val pk = java.net.DatagramPacket(buf, buf.size)
                        try { sock.receive(pk) } catch (e: java.net.SocketTimeoutException) { continue }
                        val host = pk.address.hostAddress ?: continue
                        if (host == ip || !host.startsWith("$base.")) continue
                        val txt = String(pk.data, 0, pk.length)
                        val server = Regex("(?im)^server:\\s*(.+)$").find(txt)?.groupValues?.get(1)?.trim()
                        val nm = ssdpName(server)
                        if (nm != null) hints.putIfAbsent(host, nm)
                        if (!out.containsKey(host)) report(host, nm, emptyList())
                    }
                }
            } catch (e: Exception) { }
        }
        // 2) mdns / bonjour
        if (ctx != null) mdns(ctx.applicationContext, base) { host, nm ->
            hints[host] = nm
            if (out[host]?.name.let { it == null || it == "desconocido" }) report(host, nm, out[host]?.ports ?: emptyList())
        }
        // 3) barrido de puertos
        for (i in 1..254) {
            val host = "$base.$i"
            if (host == ip) continue
            pool.execute {
                try {
                    val addr = InetAddress.getByName(host)
                    var alive = addr.isReachable(400)
                    val open = ArrayList<Int>()
                    for (p in PORTS) {
                        if (!alive && p !in intArrayOf(80, 443, 53, 8008, 62078, 7000, 445, 5000)) continue
                        if (tcp(host, p, if (alive) 250 else 200)) { open += p; alive = true }
                    }
                    if (!alive && !out.containsKey(host)) return@execute
                    val name = try { addr.canonicalHostName.takeIf { it != host } } catch (e: Exception) { null }
                    report(host, name, open)
                } catch (e: Exception) { }
            }
        }
        pool.shutdown()
        BG.execute {
            pool.awaitTermination(30, TimeUnit.SECONDS)
            pool.shutdownNow()
            Thread.sleep(300)
            val list = out.values.sortedBy { it.ip.substringAfterLast('.').toIntOrNull() ?: 0 }
            MAIN.post { done(list) }
        }
    }

    private fun ssdpName(server: String?): String? {
        val s = server?.lowercase() ?: return null
        return when {
            "samsung" in s || "tizen" in s -> "tv samsung"
            "webos" in s || "lg" in s -> "tv lg"
            "roku" in s -> "roku"
            "android" in s && "tv" in s -> "android tv"
            "playstation" in s -> "playstation"
            "xbox" in s -> "xbox"
            "sonos" in s -> "parlante sonos"
            "windows" in s -> "computadora windows"
            "linux" in s && ("igd" in s || "upnp" in s) -> "router"
            else -> null
        }
    }

    /** Busca servicios mdns comunes durante unos segundos y devuelve ip + nombre. */
    private fun mdns(ctx: Context, base: String, found: (String, String) -> Unit) {
        val nsd = ctx.getSystemService(android.net.nsd.NsdManager::class.java) ?: return
        val types = listOf("_googlecast._tcp" to "chromecast", "_airplay._tcp" to "apple tv / mac", "_companion-link._tcp" to "iphone / ipad",
            "_ipp._tcp" to "impresora", "_printer._tcp" to "impresora", "_raop._tcp" to "parlante airplay", "_spotify-connect._tcp" to "parlante",
            "_hap._tcp" to "domótica", "_smb._tcp" to "computadora", "_workstation._tcp" to "computadora", "_adb-tls-connect._tcp" to "android (depuración)")
        val queue = java.util.ArrayDeque<Pair<android.net.nsd.NsdServiceInfo, String>>()
        var resolving = false
        val listeners = ArrayList<android.net.nsd.NsdManager.DiscoveryListener>()
        fun next() {
            if (resolving) return
            val (svc, kind) = synchronized(queue) { queue.pollFirst() } ?: return
            resolving = true
            try {
                @Suppress("DEPRECATION")
                nsd.resolveService(svc, object : android.net.nsd.NsdManager.ResolveListener {
                    override fun onResolveFailed(s: android.net.nsd.NsdServiceInfo?, e: Int) { MAIN.post { resolving = false; next() } }
                    override fun onServiceResolved(s: android.net.nsd.NsdServiceInfo) {
                        @Suppress("DEPRECATION")
                        val h = s.host?.hostAddress
                        if (h != null && h.startsWith("$base.")) {
                            val nm = s.serviceName?.take(28)?.lowercase()?.let { if (kind == "computadora" || it.length < 3) kind else "$it · $kind" } ?: kind
                            found(h, nm)
                        }
                        MAIN.post { resolving = false; next() }
                    }
                })
            } catch (e: Exception) { resolving = false }
        }
        for ((t, kind) in types) {
            val l = object : android.net.nsd.NsdManager.DiscoveryListener {
                override fun onStartDiscoveryFailed(p0: String?, p1: Int) {}
                override fun onStopDiscoveryFailed(p0: String?, p1: Int) {}
                override fun onDiscoveryStarted(p0: String?) {}
                override fun onDiscoveryStopped(p0: String?) {}
                override fun onServiceLost(p0: android.net.nsd.NsdServiceInfo?) {}
                override fun onServiceFound(s: android.net.nsd.NsdServiceInfo) { synchronized(queue) { queue += s to kind }; MAIN.post { next() } }
            }
            try { nsd.discoverServices(t, android.net.nsd.NsdManager.PROTOCOL_DNS_SD, l); listeners += l } catch (e: Exception) { }
        }
        MAIN.postDelayed({ for (l in listeners) try { nsd.stopServiceDiscovery(l) } catch (e: Exception) { } }, 9000)
    }

    private fun tcp(host: String, port: Int, timeout: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(host, port), timeout) }; true
    } catch (e: Exception) { false }

    private fun classify(ip: String, name: String?, ports: List<Int>, gateway: Boolean): Dev {
        val n = name?.let { if (it.contains(' ')) it else it.substringBefore('.') }?.lowercase()
        return when {
            gateway -> Dev(ip, n ?: "router", ports, "router", R.drawable.ic_router, 23 in ports || 5555 in ports, if (23 in ports) "telnet abierto en el router" else "gateway")
            554 in ports -> Dev(ip, n ?: "desconocido", ports, "cámara", R.drawable.ic_cctv, true, "posible cámara ip")
            5555 in ports -> Dev(ip, n ?: "desconocido", ports, "android", R.drawable.ic_device, true, "depuración adb abierta en red")
            8008 in ports || 8009 in ports -> Dev(ip, n ?: "tv / chromecast", ports, "tv", R.drawable.ic_tvx, false, "transmisión")
            445 in ports || 3389 in ports -> Dev(ip, n ?: "computadora", ports, "pc", R.drawable.ic_lap, 3389 in ports, if (3389 in ports) "escritorio remoto abierto" else "compartir archivos")
            9100 in ports -> Dev(ip, n ?: "impresora", ports, "impresora", R.drawable.ic_tab, false, "impresora")
            62078 in ports -> Dev(ip, n ?: "iphone / ipad", ports, "apple", R.drawable.ic_device, false, "")
            1883 in ports -> Dev(ip, n ?: "dispositivo iot", ports, "iot", R.drawable.ic_chip, true, "mqtt sin cifrar")
            n != null && ("tv" in n || "chromecast" in n || "roku" in n) -> Dev(ip, n, ports, "tv", R.drawable.ic_tvx, false, "")
            n != null && ("impresora" in n) -> Dev(ip, n, ports, "impresora", R.drawable.ic_tab, false, "")
            n != null && ("computadora" in n || "mac" in n) -> Dev(ip, n, ports, "pc", R.drawable.ic_lap, false, "")
            n != null && ("depuración" in n) -> Dev(ip, n, ports, "android", R.drawable.ic_device, true, "depuración inalámbrica activa")
            n != null && ("domótica" in n || "parlante" in n || "playstation" in n || "xbox" in n) -> Dev(ip, n, ports, "iot", R.drawable.ic_chip, false, "")
            n != null -> Dev(ip, n, ports, "equipo", R.drawable.ic_device, false, "")
            ports.isEmpty() -> Dev(ip, "celular u otro equipo", ports, "?", R.drawable.ic_device, false, "no expone servicios (normal en celulares)")
            else -> Dev(ip, "desconocido", ports, "?", R.drawable.ic_device, false, "sin identificar")
        }
    }
}
