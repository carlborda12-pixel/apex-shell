package com.apextech.shell

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

// ============================================================================
// QR seguro · autenticador 2FA · analizador de APK
// ============================================================================

/** Qué trae un QR y qué tan riesgoso es abrirlo. */
object QrInspect {
    sealed class Kind {
        class Link(val url: String, val check: LinkCheck.Result) : Kind()
        class Wifi(val ssid: String, val security: String, val password: String?, val hidden: Boolean) : Kind()
        class Otp(val uri: String, val label: String) : Kind()
        class Audit(val raw: String) : Kind()
        class Pair(val raw: String) : Kind()
        class Phone(val number: String, val sms: Boolean, val body: String?) : Kind()
        class Mail(val to: String) : Kind()
        class Text(val text: String) : Kind()
    }

    private fun unescape(s: String) = s.replace("\\;", ";").replace("\\,", ",").replace("\\:", ":").replace("\\\\", "\\")

    fun inspect(raw: String): Kind {
        val s = raw.trim()
        return when {
            AuditTicket.looksLike(s) -> Kind.Audit(s)
            s.startsWith("apexdeck://pair", true) -> Kind.Pair(s)
            s.startsWith("otpauth://", true) -> Kind.Otp(s, Uri.decode(Uri.parse(s).path?.trimStart('/') ?: "cuenta"))
            s.startsWith("WIFI:", true) -> {
                val f = Regex("([TSPH]):((?:\\\\.|[^;])*);").findAll(s.substring(5)).associate { it.groupValues[1] to unescape(it.groupValues[2]) }
                val t = (f["T"] ?: "nopass").uppercase()
                Kind.Wifi(f["S"] ?: "?", when (t) { "WPA", "WPA2" -> "wpa/wpa2"; "SAE", "WPA3" -> "wpa3"; "WEP" -> "wep"; else -> "abierta" }, f["P"], f["H"] == "true")
            }
            s.startsWith("tel:", true) -> Kind.Phone(s.substring(4), false, null)
            s.startsWith("smsto:", true) || s.startsWith("sms:", true) -> {
                val p = s.substringAfter(':').split(':', limit = 2)
                Kind.Phone(p[0], true, p.getOrNull(1))
            }
            s.startsWith("mailto:", true) -> Kind.Mail(s.substring(7).substringBefore('?'))
            Regex("^(https?://|www\\.)", RegexOption.IGNORE_CASE).containsMatchIn(s) || Regex("^[a-z0-9-]+(\\.[a-z0-9-]+)+(/\\S*)?$", RegexOption.IGNORE_CASE).matches(s) -> {
                val u = if (s.startsWith("http", true)) s else "https://$s"
                Kind.Link(u, LinkCheck.analyze(u))
            }
            else -> Kind.Text(s)
        }
    }

    /** Números cortos o de tarifa especial que se usan en estafas por qr/sms. */
    fun premium(n: String): Boolean {
        val d = n.filter { it.isDigit() }
        return d.length in 3..6 || d.startsWith("0600") || d.startsWith("0609") || d.startsWith("0610")
    }
}

/** Códigos 2FA (TOTP, RFC 6238) guardados cifrados en la bóveda. */
object Totp {
    class Acc(val id: Long, var issuer: String, var name: String, val secret: String, val algo: String, val digits: Int, val period: Int)

    private fun file(ctx: Context) = File(ctx.filesDir, "totp.bin")

    fun base32(s: String): ByteArray {
        val a = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val clean = s.uppercase().filter { it in a }
        var buf = 0; var bits = 0
        val out = java.io.ByteArrayOutputStream()
        for (c in clean) {
            buf = (buf shl 5) or a.indexOf(c); bits += 5
            if (bits >= 8) { out.write((buf shr (bits - 8)) and 0xFF); bits -= 8 }
        }
        return out.toByteArray()
    }

    fun code(acc: Acc, now: Long = System.currentTimeMillis()): String {
        val counter = now / 1000 / acc.period
        val msg = ByteArray(8) { i -> (counter shr ((7 - i) * 8)).toByte() }
        val alg = when (acc.algo.uppercase()) { "SHA256" -> "HmacSHA256"; "SHA512" -> "HmacSHA512"; else -> "HmacSHA1" }
        val mac = Mac.getInstance(alg).apply { init(SecretKeySpec(base32(acc.secret), alg)) }.doFinal(msg)
        val o = mac[mac.size - 1].toInt() and 0x0F
        val bin = ((mac[o].toInt() and 0x7F) shl 24) or ((mac[o + 1].toInt() and 0xFF) shl 16) or ((mac[o + 2].toInt() and 0xFF) shl 8) or (mac[o + 3].toInt() and 0xFF)
        var mod = 1; repeat(acc.digits) { mod *= 10 }
        return (bin % mod).toString().padStart(acc.digits, '0')
    }

    fun remaining(acc: Acc, now: Long = System.currentTimeMillis()): Float = 1f - ((now / 1000f) % acc.period) / acc.period

    fun parse(uri: String): Acc? = try {
        val u = Uri.parse(uri.trim())
        require(u.scheme.equals("otpauth", true) && u.host.equals("totp", true))
        val label = Uri.decode(u.path?.trimStart('/') ?: "")
        val issuer = u.getQueryParameter("issuer") ?: label.substringBefore(':', "")
        val name = if (label.contains(':')) label.substringAfter(':').trim() else label
        val secret = u.getQueryParameter("secret")!!.replace(" ", "")
        require(base32(secret).size >= 10)
        Acc(System.nanoTime(), issuer, name, secret, u.getQueryParameter("algorithm") ?: "SHA1",
            u.getQueryParameter("digits")?.toIntOrNull()?.coerceIn(6, 8) ?: 6, u.getQueryParameter("period")?.toIntOrNull()?.coerceIn(10, 120) ?: 30)
    } catch (e: Exception) { null }

    fun manual(issuer: String, name: String, secret: String): Acc? {
        val s = secret.replace(" ", "").uppercase()
        return if (base32(s).size >= 10) Acc(System.nanoTime(), issuer, name, s, "SHA1", 6, 30) else null
    }

    fun load(ctx: Context): MutableList<Acc> = try {
        val a = JSONArray(Vault.dec(file(ctx).readBytes()).toString(Charsets.UTF_8))
        (0 until a.length()).map { val o = a.getJSONObject(it); Acc(o.getLong("id"), o.optString("i"), o.optString("n"), o.getString("s"), o.optString("a", "SHA1"), o.optInt("d", 6), o.optInt("p", 30)) }.toMutableList()
    } catch (e: Exception) { ArrayList() }

    fun save(ctx: Context, list: List<Acc>) {
        val a = JSONArray()
        for (x in list) a.put(JSONObject().put("id", x.id).put("i", x.issuer).put("n", x.name).put("s", x.secret).put("a", x.algo).put("d", x.digits).put("p", x.period))
        file(ctx).writeBytes(Vault.enc(a.toString().toByteArray()))
    }
}

/** Analiza un APK antes de instalarlo: permisos, firma y si es la misma app que ya tenés. */
object ApkInspect {
    class R(val label: String, val pkg: String, val version: String, val targetSdk: Int, val sizeBytes: Long, val sha256: String,
            val certSubject: String?, val certSha: String?, val debugCert: Boolean,
            val installedVersion: String?, val sameSigner: Boolean?, val perms: List<Pair<String, Boolean>>, val notes: List<Pair<Int, String>>, val score: Int)

    private val SPY = mapOf(
        "android.permission.READ_SMS" to 3, "android.permission.RECEIVE_SMS" to 3, "android.permission.SEND_SMS" to 3,
        "android.permission.BIND_ACCESSIBILITY_SERVICE" to 4, "android.permission.SYSTEM_ALERT_WINDOW" to 2,
        "android.permission.REQUEST_INSTALL_PACKAGES" to 2, "android.permission.READ_CALL_LOG" to 2, "android.permission.RECORD_AUDIO" to 2,
        "android.permission.CAMERA" to 1, "android.permission.ACCESS_FINE_LOCATION" to 1, "android.permission.ACCESS_BACKGROUND_LOCATION" to 2,
        "android.permission.READ_CONTACTS" to 1, "android.permission.BIND_DEVICE_ADMIN" to 3, "android.permission.QUERY_ALL_PACKAGES" to 1,
        "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE" to 2, "android.permission.RECEIVE_BOOT_COMPLETED" to 1,
        "android.permission.READ_PHONE_STATE" to 1, "android.permission.MANAGE_EXTERNAL_STORAGE" to 2, "android.permission.CALL_PHONE" to 2
    )

    fun cert(pi: PackageInfo): Pair<String?, String?> = try {
        val s = pi.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }?.firstOrNull()
        if (s == null) null to null else {
            val c = CertificateFactory.getInstance("X.509").generateCertificate(s.toByteArray().inputStream()) as X509Certificate
            c.subjectX500Principal.name to MessageDigest.getInstance("SHA-256").digest(c.encoded).joinToString(":") { "%02X".format(it) }
        }
    } catch (e: Exception) { null to null }

    @Suppress("DEPRECATION")
    fun inspect(ctx: Context, uri: Uri): R {
        val f = File(ctx.cacheDir, "inspect.apk")
        val md = MessageDigest.getInstance("SHA-256"); var size = 0L
        ctx.contentResolver.openInputStream(uri)!!.use { ins -> f.outputStream().use { out ->
            val b = ByteArray(64 * 1024); while (true) { val n = ins.read(b); if (n < 0) break; out.write(b, 0, n); md.update(b, 0, n); size += n }
        } }
        try {
            val pm = ctx.packageManager
            val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS
            val pi = (if (Ui.isTiramisu) pm.getPackageArchiveInfo(f.path, PackageManager.PackageInfoFlags.of(flags.toLong())) else pm.getPackageArchiveInfo(f.path, flags))
                ?: throw IllegalArgumentException("el archivo no es un apk válido")
            val ai = pi.applicationInfo!!
            ai.sourceDir = f.path; ai.publicSourceDir = f.path
            val label = try { pm.getApplicationLabel(ai).toString() } catch (e: Exception) { pi.packageName }
            val (subj, sha) = cert(pi)
            val debug = subj?.contains("CN=Android Debug") == true
            val installed = try { if (Ui.isTiramisu) pm.getPackageInfo(pi.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())) else pm.getPackageInfo(pi.packageName, PackageManager.GET_SIGNING_CERTIFICATES) } catch (e: Exception) { null }
            val same = installed?.let { cert(it).second == sha }
            val perms = (pi.requestedPermissions ?: emptyArray()).map { p ->
                val danger = try { pm.getPermissionInfo(p, 0).protection == PermissionInfo.PROTECTION_DANGEROUS } catch (e: Exception) { false }
                p to (danger || p in SPY)
            }.sortedByDescending { it.second }
            val services = (pi.services ?: emptyArray()).map { it.permission }
            val notes = ArrayList<Pair<Int, String>>()
            var score = 0
            for ((p, _) in perms) SPY[p]?.let { score += it }
            if ("android.permission.BIND_ACCESSIBILITY_SERVICE" in services) { score += 4; notes += 2 to "trae un servicio de accesibilidad: puede leer y tocar la pantalla" }
            if ("android.permission.BIND_DEVICE_ADMIN" in (pi.receivers ?: emptyArray()).map { it.permission }) { score += 3; notes += 2 to "pide ser administrador del dispositivo: difícil de desinstalar" }
            if ("android.permission.BIND_NOTIFICATION_LISTENER_SERVICE" in services) notes += 1 to "puede leer tus notificaciones (y códigos por sms)"
            val p = perms.map { it.first }
            if (p.any { it.endsWith("READ_SMS") || it.endsWith("RECEIVE_SMS") } && p.any { it.endsWith("SYSTEM_ALERT_WINDOW") }) { score += 3; notes += 2 to "sms + dibujar encima de otras apps: patrón típico de troyano bancario" }
            if (same == false) { score += 6; notes.add(0, 2 to "¡firma distinta a la app instalada! puede ser una copia modificada") }
            if (same == true) notes += 0 to "misma firma que la versión instalada"
            if (debug) { score += 2; notes += 1 to "firmada con clave de depuración" }
            if (ai.targetSdkVersion < 29) { score += 2; notes += 1 to "apunta a android ${PermLab.sdkName(ai.targetSdkVersion)}: evita protecciones modernas" }
            if (perms.isEmpty()) notes += 0 to "no pide permisos"
            return R(label, pi.packageName, pi.versionName ?: "?", ai.targetSdkVersion, size, md.digest().joinToString("") { "%02x".format(it) },
                subj, sha, debug, installed?.versionName, same, perms, notes, score.coerceAtMost(30))
        } finally { f.delete() }
    }
}
