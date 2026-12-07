package com.apextech.shell

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.ParcelUuid
import android.os.Process
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

// ============================================================================
// LAB: herramientas de estudio de seguridad. Todo defensivo y sin root.
// ============================================================================

private val DAY = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
private fun fmtDate(t: Long) = DAY.format(Date(t))

private fun hex(b: ByteArray, sep: String = ""): String = b.joinToString(sep) { "%02x".format(it) }

private fun http(url: String, accept: String? = null, timeout: Int = 8000): String {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = timeout; c.readTimeout = timeout
    c.setRequestProperty("User-Agent", "ApexShell/3 (Android)")
    if (accept != null) c.setRequestProperty("Accept", accept)
    try {
        if (c.responseCode !in 200..299) throw java.io.IOException("http ${c.responseCode}")
        return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
    } finally { c.disconnect() }
}

// ---------------------------------------------------------------- decodificador

object Codec {
    class Out(val ok: Boolean, val text: String)

    fun b64enc(s: String) = Out(true, Base64.encodeToString(s.toByteArray(), Base64.NO_WRAP))
    fun b64dec(s: String): Out = try {
        val clean = s.trim().replace("\\s".toRegex(), "")
        val flags = if (clean.contains('-') || clean.contains('_')) Base64.URL_SAFE else Base64.DEFAULT
        val b = Base64.decode(clean.padEnd((clean.length + 3) / 4 * 4, '='), flags)
        Out(true, printable(b))
    } catch (e: Exception) { Out(false, "no es base64 válido") }

    fun hexEnc(s: String) = Out(true, hex(s.toByteArray(), " "))
    fun hexDec(s: String): Out = try {
        val clean = s.replace("0x", "").replace("[^0-9a-fA-F]".toRegex(), "")
        require(clean.length % 2 == 0)
        Out(true, printable(ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }))
    } catch (e: Exception) { Out(false, "no es hexadecimal válido") }

    fun urlEnc(s: String) = Out(true, URLEncoder.encode(s, "UTF-8"))
    fun urlDec(s: String): Out = try { Out(true, URLDecoder.decode(s, "UTF-8")) } catch (e: Exception) { Out(false, "codificación url inválida") }

    private fun printable(b: ByteArray): String {
        val t = b.toString(Charsets.UTF_8)
        val bad = t.count { it == '�' || (it.isISOControl() && it != '\n' && it != '\r' && it != '\t') }
        return if (bad > t.length / 10) "[binario · ${b.size} bytes]\n" + hex(b, " ") else t
    }

    class Jwt(val header: String, val payload: String, val notes: List<Pair<Int, String>>)

    /** Decodifica un JWT (sin verificar la firma, que necesita la clave). */
    fun jwt(token: String): Jwt? = try {
        val parts = token.trim().removePrefix("Bearer ").trim().split('.')
        require(parts.size >= 2)
        fun dec(p: String) = Base64.decode(p.padEnd((p.length + 3) / 4 * 4, '='), Base64.URL_SAFE).toString(Charsets.UTF_8)
        val h = JSONObject(dec(parts[0])); val p = JSONObject(dec(parts[1]))
        val notes = ArrayList<Pair<Int, String>>()
        val alg = h.optString("alg")
        when {
            alg.equals("none", true) -> notes += 2 to "alg \"none\": el token no tiene firma, cualquiera puede falsificarlo"
            alg.startsWith("HS") -> notes += 0 to "firma simétrica $alg: el servidor y quien emite comparten la misma clave"
            alg.isNotEmpty() -> notes += 0 to "firma $alg"
        }
        if (parts.size < 3 || parts[2].isEmpty()) notes += 2 to "no trae firma"
        val now = System.currentTimeMillis() / 1000
        if (p.has("exp")) {
            val exp = p.optLong("exp")
            notes += if (exp < now) 1 to "vencido el ${fmtDate(exp * 1000)}" else 0 to "vence el ${fmtDate(exp * 1000)}"
        } else notes += 1 to "no tiene vencimiento (exp)"
        if (p.has("iat")) notes += 0 to "emitido el ${fmtDate(p.optLong("iat") * 1000)}"
        if (p.has("nbf") && p.optLong("nbf") > now) notes += 1 to "todavía no es válido (nbf)"
        for (k in listOf("password", "pass", "secret", "pwd")) if (p.has(k)) notes += 2 to "el payload trae \"$k\": los jwt no están cifrados, solo firmados"
        Jwt(h.toString(2), p.toString(2), notes)
    } catch (e: Exception) { null }
}

// ---------------------------------------------------------------- hashes

object Hashes {
    val ALGS = listOf("MD5", "SHA-1", "SHA-256", "SHA-512")

    fun ofText(s: String): List<Pair<String, String>> = ALGS.map { it to hex(MessageDigest.getInstance(it).digest(s.toByteArray())) }

    fun ofFile(ctx: Context, uri: Uri): Pair<String, List<Pair<String, String>>> {
        val mds = ALGS.map { MessageDigest.getInstance(it) }
        var size = 0L
        ctx.contentResolver.openInputStream(uri)!!.use { ins ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = ins.read(buf); if (n < 0) break; size += n; for (m in mds) m.update(buf, 0, n) }
        }
        val name = try {
            ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: Exception) { null } ?: "archivo"
        return "$name · ${SysStats.fmtBytes(size)}" to ALGS.mapIndexed { i, a -> a to hex(mds[i].digest()) }
    }

    /** Identifica qué tipo de hash podría ser un texto. */
    fun identify(h: String): String? {
        val t = h.trim()
        if (!t.matches("[0-9a-fA-F]+".toRegex())) return when {
            t.startsWith("$2a$") || t.startsWith("$2b$") || t.startsWith("$2y$") -> "bcrypt"
            t.startsWith("\$argon2") -> "argon2"
            t.startsWith("$6$") -> "sha-512 crypt (linux)"
            t.startsWith("$5$") -> "sha-256 crypt (linux)"
            t.startsWith("$1$") -> "md5 crypt (viejo)"
            else -> null
        }
        return when (t.length) { 32 -> "md5 o ntlm"; 40 -> "sha-1"; 56 -> "sha-224"; 64 -> "sha-256"; 96 -> "sha-384"; 128 -> "sha-512"; else -> null }
    }
}

// ---------------------------------------------------------------- certificados tls

object TlsCheck {
    class C(val subject: String, val issuer: String, val from: Long, val to: Long, val sans: List<String>,
            val key: String, val sigAlg: String, val sha256: String) {
        val daysLeft: Int get() = ((to - System.currentTimeMillis()) / 86_400_000L).toInt()
    }
    class R(val host: String, val trusted: Boolean, val hostOk: Boolean, val error: String?, val protocol: String, val cipher: String, val chain: List<C>)

    private fun cn(dn: String): String = Regex("CN=([^,]+)").find(dn)?.groupValues?.get(1)
        ?: Regex("O=([^,]+)").find(dn)?.groupValues?.get(1) ?: dn

    private fun parse(c: X509Certificate): C {
        val sans = try { c.subjectAlternativeNames?.mapNotNull { it.getOrNull(1)?.toString() } ?: emptyList() } catch (e: Exception) { emptyList() }
        val k = c.publicKey
        val key = when (k) {
            is RSAPublicKey -> "rsa ${k.modulus.bitLength()} bits"
            is ECPublicKey -> "ec ${k.params.order.bitLength()} bits"
            else -> k.algorithm.lowercase()
        }
        return C(cn(c.subjectX500Principal.name), cn(c.issuerX500Principal.name), c.notBefore.time, c.notAfter.time, sans, key,
            c.sigAlgName.lowercase(), hex(MessageDigest.getInstance("SHA-256").digest(c.encoded), ":"))
    }

    private fun handshake(host: String, port: Int, ctx: SSLContext): SSLSocket {
        val s = ctx.socketFactory.createSocket() as SSLSocket
        s.soTimeout = 7000
        s.connect(InetSocketAddress(host, port), 7000)
        val p = s.sslParameters; p.serverNames = listOf(javax.net.ssl.SNIHostName(host)); s.sslParameters = p
        s.startHandshake()
        return s
    }

    fun check(input: String): R {
        val u = input.trim().removePrefix("https://").removePrefix("http://").substringBefore('/')
        val host = u.substringBefore(':'); val port = u.substringAfter(':', "443").toIntOrNull() ?: 443
        var trusted = true; var err: String? = null
        val sock = try { handshake(host, port, SSLContext.getDefault()) } catch (e: javax.net.ssl.SSLException) {
            trusted = false; err = (e.cause?.message ?: e.message ?: "certificado no confiable").take(160)
            // solo para poder mostrar la cadena: no se envía ningún dato por esta conexión
            val any = SSLContext.getInstance("TLS")
            any.init(null, arrayOf<TrustManager>(object : X509TrustManager {
                override fun checkClientTrusted(c: Array<out X509Certificate>?, a: String?) {}
                override fun checkServerTrusted(c: Array<out X509Certificate>?, a: String?) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }), null)
            handshake(host, port, any)
        }
        sock.use { s ->
            val ses = s.session
            val hostOk = HttpsURLConnection.getDefaultHostnameVerifier().verify(host, ses)
            val chain = ses.peerCertificates.filterIsInstance<X509Certificate>().map { parse(it) }
            return R(host, trusted, hostOk, err, ses.protocol.lowercase(), ses.cipherSuite.lowercase(), chain)
        }
    }
}

// ---------------------------------------------------------------- dns

object DnsLab {
    class Rec(val type: String, val data: String, val ttl: Int)
    class R(val domain: String, val records: List<Rec>, val dnssec: Boolean, val checks: List<Pair<Int, String>>)

    private val TYPES = listOf("A", "AAAA", "CNAME", "MX", "NS", "TXT", "CAA")

    private fun query(name: String, type: String): Pair<List<Rec>, Boolean> {
        val j = JSONObject(http("https://cloudflare-dns.com/dns-query?name=${URLEncoder.encode(name, "UTF-8")}&type=$type", "application/dns-json"))
        val ans = j.optJSONArray("Answer") ?: JSONArray()
        val out = ArrayList<Rec>()
        for (i in 0 until ans.length()) {
            val o = ans.getJSONObject(i)
            val t = when (o.optInt("type")) { 1 -> "A"; 28 -> "AAAA"; 5 -> "CNAME"; 15 -> "MX"; 2 -> "NS"; 16 -> "TXT"; 257 -> "CAA"; else -> type }
            if (t == type || (t == "CNAME" && type == "CNAME")) out += Rec(t, o.optString("data").trim('"').replace("\" \"", ""), o.optInt("TTL"))
        }
        return out to j.optBoolean("AD")
    }

    fun lookup(input: String): R {
        val d = input.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/').removePrefix("www.").trimEnd('.')
        val all = ArrayList<Rec>(); var dnssec = false
        val pool = Executors.newFixedThreadPool(4)
        val futures = TYPES.map { t -> pool.submit<Pair<List<Rec>, Boolean>> { try { query(d, t) } catch (e: Exception) { emptyList<Rec>() to false } } }
        val dm = pool.submit<List<Rec>> { try { query("_dmarc.$d", "TXT").first } catch (e: Exception) { emptyList() } }
        for (f in futures) { val (r, ad) = f.get(15, TimeUnit.SECONDS); all += r; if (ad) dnssec = true }
        val dmarc = dm.get(15, TimeUnit.SECONDS)
        pool.shutdownNow()
        if (all.isEmpty()) throw java.io.IOException("el dominio no existe o no responde")

        val c = ArrayList<Pair<Int, String>>()
        val spf = all.filter { it.type == "TXT" && it.data.startsWith("v=spf1") }
        when {
            spf.isEmpty() -> c += 2 to "sin spf: cualquiera puede mandar mails haciéndose pasar por $d"
            spf.size > 1 -> c += 2 to "hay ${spf.size} registros spf: es inválido, debe haber uno solo"
            spf[0].data.contains("+all") -> c += 2 to "spf con +all: autoriza a todo internet"
            spf[0].data.contains("?all") -> c += 1 to "spf con ?all: no protege"
            spf[0].data.contains("~all") -> c += 1 to "spf con ~all (suave): conviene -all"
            spf[0].data.contains("-all") -> c += 0 to "spf estricto (-all)"
            else -> c += 1 to "spf sin política final"
        }
        val dm1 = dmarc.firstOrNull { it.data.startsWith("v=DMARC1", true) }
        val pol = dm1?.data?.let { Regex("p=(\\w+)").find(it)?.groupValues?.get(1)?.lowercase() }
        if (all.none { it.type == "MX" }) c += 0 to "no recibe mail (sin mx)"
        c += when (pol) {
            null -> 2 to "sin dmarc: los mails falsos no se rechazan"
            "none" -> 1 to "dmarc en modo none: solo monitorea"
            "quarantine" -> 0 to "dmarc en cuarentena"
            else -> 0 to "dmarc en reject (lo mejor)"
        }
        if (dm1 != null) all += Rec("DMARC", dm1.data, dm1.ttl)
        c += if (all.any { it.type == "CAA" }) 0 to "caa: limita qué autoridades emiten certificados" else 1 to "sin caa: cualquier autoridad puede emitir certificados"
        c += if (dnssec) 0 to "dnssec validado" else 1 to "sin dnssec"
        return R(d, all, dnssec, c)
    }
}

// ---------------------------------------------------------------- subredes

object Subnet {
    class R(val rows: List<Pair<String, String>>)

    private fun toLong(ip: String): Long {
        val p = ip.trim().split('.').map { it.toInt() }
        require(p.size == 4 && p.all { it in 0..255 })
        return p.fold(0L) { acc, x -> (acc shl 8) or x.toLong() }
    }
    private fun ip(v: Long) = listOf(24, 16, 8, 0).joinToString(".") { ((v shr it) and 0xFF).toString() }

    fun calc(input: String): R {
        val t = input.trim().replace(" ", "")
        val (addr, pre) = when {
            t.contains('/') && t.substringAfter('/').contains('.') -> t.substringBefore('/') to Integer.bitCount(toLong(t.substringAfter('/')).toInt())
            t.contains('/') -> t.substringBefore('/') to t.substringAfter('/').toInt()
            else -> t to 24
        }
        require(pre in 0..32)
        val a = toLong(addr)
        val mask = if (pre == 0) 0L else (0xFFFFFFFFL shl (32 - pre)) and 0xFFFFFFFFL
        val net = a and mask
        val bc = net or (mask.inv() and 0xFFFFFFFFL)
        val hosts = when (pre) { 32 -> 1L; 31 -> 2L; else -> (bc - net - 1).coerceAtLeast(0) }
        val first = if (pre >= 31) net else net + 1
        val last = if (pre >= 31) bc else bc - 1
        val o = (a shr 24).toInt()
        val cls = when { o < 128 -> "a"; o < 192 -> "b"; o < 224 -> "c"; o < 240 -> "d (multicast)"; else -> "e" }
        val kind = when {
            o == 10 || (o == 172 && ((a shr 16) and 0xFF) in 16..31) || (o == 192 && ((a shr 16) and 0xFF) == 168L) -> "privada (rfc 1918)"
            o == 127 -> "loopback"
            o == 100 && ((a shr 16) and 0xFF) in 64..127 -> "cgnat (de tu proveedor)"
            o == 169 && ((a shr 16) and 0xFF) == 254L -> "link-local (sin dhcp)"
            else -> "pública"
        }
        return R(listOf(
            "dirección" to "${ip(a)}/$pre", "máscara" to ip(mask), "wildcard" to ip(mask.inv() and 0xFFFFFFFFL),
            "red" to ip(net), "broadcast" to ip(bc), "primer host" to ip(first), "último host" to ip(last),
            "hosts usables" to "%,d".format(hosts).replace(',', '.'), "clase" to cls, "tipo" to kind,
            "binario" to listOf(24, 16, 8, 0).joinToString(".") { ((a shr it) and 0xFF).toString(2).padStart(8, '0') }
        ))
    }
}

// ---------------------------------------------------------------- puertos de un equipo

object PortScan {
    class P(val port: Int, val service: String, val banner: String?, val risk: Int, val note: String)

    val SERVICES = linkedMapOf(
        21 to "ftp", 22 to "ssh", 23 to "telnet", 25 to "smtp", 53 to "dns", 80 to "http", 110 to "pop3", 111 to "rpcbind",
        135 to "msrpc", 139 to "netbios", 143 to "imap", 443 to "https", 445 to "smb", 554 to "rtsp", 993 to "imaps", 995 to "pop3s",
        1080 to "socks", 1433 to "mssql", 1883 to "mqtt", 1900 to "upnp", 2049 to "nfs", 3000 to "dev web", 3306 to "mysql", 3389 to "rdp",
        5000 to "upnp / dev", 5037 to "adb server", 5432 to "postgres", 5555 to "adb", 5900 to "vnc", 6379 to "redis", 7000 to "airplay",
        8000 to "http alt", 8008 to "chromecast", 8080 to "http proxy", 8443 to "https alt", 8888 to "http alt", 9000 to "web admin",
        9100 to "impresora", 9200 to "elasticsearch", 11211 to "memcached", 27017 to "mongodb", 49152 to "upnp", 62078 to "iphone sync"
    )

    private val RISK = mapOf(
        23 to (2 to "telnet manda todo sin cifrar"), 21 to (1 to "ftp sin cifrar"), 445 to (1 to "smb expuesto: blanco de ransomware"),
        3389 to (1 to "escritorio remoto expuesto"), 5555 to (2 to "adb abierto: control total del android"), 5900 to (1 to "vnc: revisá que tenga clave"),
        6379 to (2 to "redis suele no tener clave"), 27017 to (2 to "mongodb suele no tener clave"), 9200 to (2 to "elasticsearch sin auth expone datos"),
        11211 to (2 to "memcached sin auth"), 1883 to (1 to "mqtt sin cifrar"), 135 to (1 to "rpc de windows expuesto"), 139 to (1 to "netbios expuesto"),
        2049 to (1 to "nfs: revisá qué comparte"), 80 to (0 to "web sin cifrar"), 1080 to (1 to "proxy socks abierto")
    )

    /** Solo redes privadas: es una herramienta para auditar tus propios equipos. */
    fun allowed(host: String): Boolean = try {
        val a = InetAddress.getByName(host)
        a.isSiteLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress ||
            (a.address.size == 4 && (a.address[0].toInt() and 0xFF) == 100 && (a.address[1].toInt() and 0xC0) == 64)
    } catch (e: Exception) { false }

    fun scan(host: String, found: (P) -> Unit, done: (List<P>) -> Unit) {
        val out = java.util.Collections.synchronizedList(ArrayList<P>())
        val pool = Executors.newFixedThreadPool(24)
        for ((port, svc) in SERVICES) pool.execute {
            try {
                Socket().use { s ->
                    s.connect(InetSocketAddress(host, port), 600)
                    s.soTimeout = 900
                    val banner = try {
                        when (port) {
                            80, 8000, 8008, 8080, 8888, 9000, 3000, 5000 -> {
                                s.getOutputStream().write("HEAD / HTTP/1.0\r\nHost: $host\r\n\r\n".toByteArray())
                                s.getInputStream().bufferedReader().readLines().firstOrNull { it.startsWith("Server:", true) }?.substringAfter(':')?.trim()
                            }
                            21, 22, 23, 25, 110, 143 -> s.getInputStream().bufferedReader().readLine()?.trim()?.take(80)
                            else -> null
                        }
                    } catch (e: Exception) { null }
                    val (risk, note) = RISK[port] ?: (0 to "")
                    val p = P(port, svc, banner?.takeIf { it.isNotEmpty() }, risk, note)
                    out += p; MAIN.post { found(p) }
                }
            } catch (e: Exception) { }
        }
        pool.shutdown()
        BG.execute { pool.awaitTermination(40, TimeUnit.SECONDS); pool.shutdownNow(); val l = out.sortedBy { it.port }; MAIN.post { done(l) } }
    }
}

// ---------------------------------------------------------------- cabeceras http

object Headers {
    class Item(val name: String, val ok: Int, val value: String?, val tip: String)
    class R(val url: String, val status: Int, val grade: String, val score: Int, val items: List<Item>, val redirects: List<String>)

    private fun req(url: String): Triple<Int, Map<String, List<String>>, String?> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.requestMethod = "GET"
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) ApexShell")
        try {
            val code = c.responseCode
            val h = c.headerFields.filterKeys { it != null }.mapKeys { it.key.lowercase() }
            return Triple(code, h, c.getHeaderField("Location"))
        } finally { c.disconnect() }
    }

    fun check(input: String): R {
        var u = input.trim()
        if (!u.startsWith("http")) u = "https://$u"
        val host = Uri.parse(u).host ?: throw IllegalArgumentException("url inválida")
        val chain = ArrayList<String>()
        var cur = u; var res = req(cur)
        repeat(6) {
            if (res.first in 300..399 && res.third != null) {
                chain += "${res.first} → ${res.third}"
                cur = URL(URL(cur), res.third).toString(); res = req(cur)
            }
        }
        val h = res.second
        fun get(n: String) = h[n]?.joinToString(", ")
        val items = ArrayList<Item>()
        var score = 0

        val httpRedirect = try {
            val r = req("http://$host/")
            r.first in 300..399 && (r.third ?: "").startsWith("https")
        } catch (e: Exception) { false }
        val https = cur.startsWith("https")
        items += Item("https", if (https) 0 else 2, if (https) "sí" else "no", "sin https todo viaja en texto plano")
        items += Item("http → https", if (httpRedirect) 0 else 1, if (httpRedirect) "redirige" else "no redirige", "quien entra por http no queda protegido")
        if (httpRedirect) score += 10

        val hsts = get("strict-transport-security")
        val age = hsts?.let { Regex("max-age=(\\d+)").find(it)?.groupValues?.get(1)?.toLongOrNull() } ?: 0
        items += Item("strict-transport-security", when { hsts == null -> 2; age < 15_552_000 -> 1; else -> 0 }, hsts, "obliga al navegador a usar https siempre (ideal: 6 meses o más)")
        if (hsts != null) score += if (age >= 15_552_000) 25 else 15

        val csp = get("content-security-policy")
        items += Item("content-security-policy", when { csp == null -> 2; csp.contains("unsafe-inline") || csp.contains("unsafe-eval") -> 1; else -> 0 }, csp?.take(160), "frena ataques xss limitando de dónde se cargan scripts")
        if (csp != null) score += if (csp.contains("unsafe-")) 15 else 25

        val xfo = get("x-frame-options"); val fa = csp?.contains("frame-ancestors") == true
        items += Item("x-frame-options", if (xfo != null || fa) 0 else 2, xfo ?: if (fa) "(por csp frame-ancestors)" else null, "evita que metan tu sitio en un iframe (clickjacking)")
        if (xfo != null || fa) score += 15

        val xcto = get("x-content-type-options")
        items += Item("x-content-type-options", if (xcto?.contains("nosniff", true) == true) 0 else 1, xcto, "nosniff evita que el navegador adivine tipos de archivo")
        if (xcto != null) score += 10

        val rp = get("referrer-policy")
        items += Item("referrer-policy", if (rp != null) 0 else 1, rp, "controla qué url se filtra a otros sitios")
        if (rp != null) score += 10

        val pp = get("permissions-policy")
        items += Item("permissions-policy", if (pp != null) 0 else 1, pp?.take(120), "limita cámara, micrófono y ubicación desde el sitio")
        if (pp != null) score += 5

        val server = get("server"); val powered = get("x-powered-by")
        val leak = (server != null && server.any { it.isDigit() }) || powered != null
        items += Item("server / x-powered-by", if (leak) 1 else 0, listOfNotNull(server, powered).joinToString(" · ").ifEmpty { null }, "mostrar versiones ayuda a buscar vulnerabilidades conocidas")
        if (leak) score -= 5

        val cookies = h["set-cookie"] ?: emptyList()
        if (cookies.isNotEmpty()) {
            val bad = cookies.count { c -> val l = c.lowercase(); !l.contains("secure") || !l.contains("httponly") || !l.contains("samesite") }
            items += Item("cookies", if (bad == 0) 0 else 1, "${cookies.size} cookies · $bad sin secure/httponly/samesite", "las cookies de sesión deberían tener las tres banderas")
            if (bad > 0) score -= 5
        }
        if (!https) score = 0
        score = score.coerceIn(0, 100)
        val grade = when { score >= 85 -> "A"; score >= 70 -> "B"; score >= 55 -> "C"; score >= 40 -> "D"; score >= 25 -> "E"; else -> "F" }
        return R(cur, res.first, grade, score, items, chain)
    }
}

// ---------------------------------------------------------------- explorador de permisos

object PermLab {
    class App(val pkg: String, val label: String, val system: Boolean)
    class Perm(val name: String, val short: String, val granted: Boolean, val dangerous: Boolean, val special: Boolean)
    class Detail(
        val pkg: String, val label: String, val version: String, val targetSdk: Int, val minSdk: Int,
        val installer: String?, val firstInstall: Long, val lastUpdate: Long, val flags: List<Pair<Int, String>>,
        val perms: List<Perm>, val exported: List<Pair<String, String>>, val certSubject: String?, val certSha256: String?, val debugCert: Boolean
    )

    private val SPECIAL = setOf("android.permission.SYSTEM_ALERT_WINDOW", "android.permission.REQUEST_INSTALL_PACKAGES", "android.permission.PACKAGE_USAGE_STATS",
        "android.permission.MANAGE_EXTERNAL_STORAGE", "android.permission.BIND_ACCESSIBILITY_SERVICE", "android.permission.BIND_DEVICE_ADMIN",
        "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE", "android.permission.WRITE_SETTINGS", "android.permission.QUERY_ALL_PACKAGES",
        "android.permission.SCHEDULE_EXACT_ALARM", "android.permission.BIND_VPN_SERVICE", "android.permission.READ_LOGS")

    @Suppress("DEPRECATION")
    fun apps(ctx: Context): List<App> {
        val pm = ctx.packageManager
        val list: List<ApplicationInfo> = if (Ui.isTiramisu) pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0)) else pm.getInstalledApplications(0)
        return list.map { App(it.packageName, pm.getApplicationLabel(it).toString(), (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 && (it.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) }
            .sortedBy { it.label.lowercase() }
    }

    @Suppress("DEPRECATION")
    fun detail(ctx: Context, pkg: String): Detail {
        val pm = ctx.packageManager
        val f = PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or PackageManager.GET_SIGNING_CERTIFICATES
        val pi: PackageInfo = if (Ui.isTiramisu) pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(f.toLong())) else pm.getPackageInfo(pkg, f)
        val ai = pi.applicationInfo!!
        val perms = ArrayList<Perm>()
        pi.requestedPermissions?.forEachIndexed { i, name ->
            val granted = ((pi.requestedPermissionsFlags?.getOrNull(i) ?: 0) and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            val dangerous = try { pm.getPermissionInfo(name, 0).protection == PermissionInfo.PROTECTION_DANGEROUS } catch (e: Exception) { false }
            perms += Perm(name, name.substringAfterLast('.').lowercase().replace('_', ' '), granted, dangerous, name in SPECIAL)
        }
        perms.sortWith(compareByDescending<Perm> { it.dangerous || it.special }.thenByDescending { it.granted }.thenBy { it.short })
        val exported = ArrayList<Pair<String, String>>()
        pi.activities?.filter { it.exported && it.permission == null }?.forEach { exported += "actividad" to it.name.removePrefix(pkg) }
        pi.services?.filter { it.exported && it.permission == null }?.forEach { exported += "servicio" to it.name.removePrefix(pkg) }
        pi.receivers?.filter { it.exported && it.permission == null }?.forEach { exported += "receiver" to it.name.removePrefix(pkg) }
        pi.providers?.filter { it.exported && it.readPermission == null && it.writePermission == null }?.forEach { exported += "provider" to it.name.removePrefix(pkg) }

        var subject: String? = null; var sha: String? = null; var debug = false
        try {
            val sig = pi.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }?.firstOrNull()
            if (sig != null) {
                val cert = CertificateFactory.getInstance("X.509").generateCertificate(sig.toByteArray().inputStream()) as X509Certificate
                subject = cert.subjectX500Principal.name
                sha = hex(MessageDigest.getInstance("SHA-256").digest(cert.encoded), ":").uppercase()
                debug = subject.contains("CN=Android Debug")
            }
        } catch (e: Exception) { }

        val flags = ArrayList<Pair<Int, String>>()
        if ((ai.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) flags += 2 to "depurable: se puede inspeccionar y alterar en ejecución"
        if (debug) flags += 2 to "firmada con clave de depuración"
        if ((ai.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0) flags += 1 to "permite backup de sus datos por adb"
        if ((ai.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC) != 0) flags += 1 to "puede usar tráfico sin cifrar (http)"
        if (ai.targetSdkVersion < 30) flags += 1 to "apunta a android ${sdkName(ai.targetSdkVersion)}: esquiva protecciones nuevas"
        if (exported.isNotEmpty()) flags += 0 to "${exported.size} componentes exportados sin permiso"
        val installer = try {
            if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pkg).installingPackageName else pm.getInstallerPackageName(pkg)
        } catch (e: Exception) { null }
        return Detail(pkg, pm.getApplicationLabel(ai).toString(), pi.versionName ?: "?", ai.targetSdkVersion, ai.minSdkVersion,
            installer, pi.firstInstallTime, pi.lastUpdateTime, flags, perms, exported, subject, sha, debug)
    }

    fun sdkName(v: Int) = when (v) {
        in 0..22 -> "5 o anterior"; 23 -> "6"; 24, 25 -> "7"; 26, 27 -> "8"; 28 -> "9"; 29 -> "10"; 30 -> "11"; 31, 32 -> "12"
        33 -> "13"; 34 -> "14"; 35 -> "15"; else -> "16+"
    }
}

// ---------------------------------------------------------------- tráfico por app

object Traffic {
    class U(val uid: Int, val label: String, val pkg: String?, val rx: Long, val tx: Long, val bgRx: Long, val bgTx: Long) {
        val total get() = rx + tx
        val bg get() = bgRx + bgTx
    }

    fun granted(ctx: Context): Boolean {
        val ao = ctx.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val m = if (Build.VERSION.SDK_INT >= 29) ao.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else ao.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return m == AppOpsManager.MODE_ALLOWED
    }

    /** Datos de hoy por app (wifi + móvil), separando lo que usó en segundo plano. */
    @Suppress("DEPRECATION")
    fun today(ctx: Context): List<U> {
        val nsm = ctx.getSystemService(NetworkStatsManager::class.java)
        val start = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis
        val end = System.currentTimeMillis() + 60_000
        val acc = HashMap<Int, LongArray>()
        for (type in intArrayOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) {
            val st = try { nsm.querySummary(type, null, start, end) } catch (e: Exception) { null } ?: continue
            val b = NetworkStats.Bucket()
            while (st.hasNextBucket()) {
                st.getNextBucket(b)
                val a = acc.getOrPut(b.uid) { LongArray(4) }
                a[0] += b.rxBytes; a[1] += b.txBytes
                if (b.state == NetworkStats.Bucket.STATE_DEFAULT) { a[2] += b.rxBytes; a[3] += b.txBytes }
            }
            st.close()
        }
        val pm = ctx.packageManager
        return acc.mapNotNull { (uid, v) ->
            if (v[0] + v[1] < 1024) return@mapNotNull null
            val pkgs = pm.getPackagesForUid(uid)
            val pkg = pkgs?.firstOrNull()
            val label = when {
                uid == NetworkStats.Bucket.UID_REMOVED -> "apps desinstaladas"
                uid == NetworkStats.Bucket.UID_TETHERING -> "zona wifi / anclaje"
                uid == 1000 -> "sistema android"
                pkg != null -> try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (e: Exception) { pkg } + if ((pkgs.size) > 1) " (+${pkgs.size - 1})" else ""
                else -> "uid $uid"
            }
            U(uid, label, pkg, v[0], v[1], v[2], v[3])
        }.sortedByDescending { it.total }
    }
}

// ---------------------------------------------------------------- rastreadores bluetooth

object Trackers {
    class T(val key: String, val kind: String, val rssi: Int, val first: Long, val last: Long, val seen: Int) {
        val minutes get() = ((last - first) / 60_000).toInt()
        /** Te sigue: aparece en varios escaneos durante 10 minutos o más. */
        val following get() = seen >= 3 && minutes >= 10
        val distance get() = when { rssi >= -55 -> "muy cerca (< 1 m)"; rssi >= -70 -> "cerca (1-5 m)"; rssi >= -85 -> "a unos metros"; else -> "lejos" }
    }

    private val SAMSUNG = ParcelUuid.fromString("0000FD5A-0000-1000-8000-00805F9B34FB")
    private val TILE1 = ParcelUuid.fromString("0000FEED-0000-1000-8000-00805F9B34FB")
    private val TILE2 = ParcelUuid.fromString("0000FEEC-0000-1000-8000-00805F9B34FB")
    private val CHIPOLO = ParcelUuid.fromString("0000FE33-0000-1000-8000-00805F9B34FB")
    private val FMDN = ParcelUuid.fromString("0000FEAA-0000-1000-8000-00805F9B34FB")

    fun blocker(ctx: Context): String? {
        val need = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.ACCESS_FINE_LOCATION) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (need.any { ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) return "permiso"
        val lm = ctx.getSystemService(android.location.LocationManager::class.java)
        if (lm != null && !lm.isLocationEnabled) return "ubicacion"
        val ad = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return "sin"
        if (!ad.isEnabled) return "bt"
        return null
    }

    fun perms(): Array<String> = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.ACCESS_FINE_LOCATION) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun classify(r: ScanResult): String? {
        val rec = r.scanRecord ?: return null
        rec.getManufacturerSpecificData(0x004C)?.let { d -> if (d.isNotEmpty() && d[0].toInt() == 0x12) return "airtag / red buscar de apple" }
        val uuids = rec.serviceUuids ?: emptyList()
        if (rec.getServiceData(SAMSUNG) != null || SAMSUNG in uuids) return "samsung smarttag"
        if (TILE1 in uuids || TILE2 in uuids || rec.getServiceData(TILE1) != null || rec.getServiceData(TILE2) != null) return "tile"
        if (CHIPOLO in uuids || rec.getServiceData(CHIPOLO) != null) return "chipolo"
        rec.getServiceData(FMDN)?.let { d -> if (d.isNotEmpty() && (d[0].toInt() == 0x40 || d[0].toInt() == 0x41)) return "tag de la red encontrar de google" }
        return null
    }

    private fun load(p: Prefs): JSONObject = try { JSONObject(p.sp.getString("trackers", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }

    /** Lo visto en la última hora (las sesiones viejas se descartan). */
    fun history(p: Prefs): List<T> {
        val o = load(p); val now = System.currentTimeMillis()
        return o.keys().asSequence().mapNotNull { k ->
            val j = o.getJSONObject(k)
            if (now - j.optLong("l") > 60 * 60_000L) null
            else T(k, j.optString("k"), j.optInt("r"), j.optLong("f"), j.optLong("l"), j.optInt("n"))
        }.sortedByDescending { it.seen }.toList()
    }

    fun clear(p: Prefs) = p.sp.edit().remove("trackers").apply()

    /** Escanea 15 segundos y suma lo encontrado al historial. */
    @SuppressLint("MissingPermission")
    fun scan(ctx: Context, p: Prefs, done: (List<T>) -> Unit) {
        val sc = ctx.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner ?: run { done(emptyList()); return }
        val found = HashMap<String, Pair<String, Int>>()
        val cb = object : ScanCallback() {
            override fun onScanResult(type: Int, r: ScanResult) {
                val k = classify(r) ?: return
                synchronized(found) { found[r.device.address] = k to r.rssi }
            }
            override fun onBatchScanResults(results: MutableList<ScanResult>) { results.forEach { onScanResult(0, it) } }
        }
        try { sc.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb) } catch (e: Exception) { done(emptyList()); return }
        MAIN.postDelayed({
            try { sc.stopScan(cb) } catch (e: Exception) { }
            val o = load(p); val now = System.currentTimeMillis()
            synchronized(found) {
                for ((addr, v) in found) {
                    val j = o.optJSONObject(addr) ?: JSONObject().put("f", now).put("n", 0)
                    j.put("k", v.first).put("r", v.second).put("l", now).put("n", j.optInt("n") + 1)
                    o.put(addr, j)
                }
            }
            p.sp.edit().putString("trackers", o.toString()).apply()
            done(history(p))
        }, 15_000)
    }
}

// ---------------------------------------------------------------- vulnerabilidades explotadas (cisa kev)

object Kev {
    class V(val cve: String, val vendor: String, val product: String, val name: String, val added: String, val desc: String,
            val action: String, val ransomware: Boolean, val match: String?)

    private const val URL_KEV = "https://www.cisa.gov/sites/default/files/feeds/known_exploited_vulnerabilities.json"

    fun cachedAt(ctx: Context): Long = File(ctx.filesDir, "kev.json").let { if (it.exists()) it.lastModified() else 0 }

    fun load(ctx: Context, force: Boolean, apps: List<AppEntry>): Pair<Int, List<V>> {
        val f = File(ctx.filesDir, "kev.json")
        if (force || !f.exists() || System.currentTimeMillis() - f.lastModified() > 12 * 3600_000L) {
            try { val t = http(URL_KEV, "application/json", 20000); JSONObject(t); f.writeText(t) } catch (e: Exception) { if (!f.exists()) throw e }
        }
        val j = JSONObject(f.readText())
        val arr = j.getJSONArray("vulnerabilities")
        val labels = apps.map { it.display.lowercase() to it.display }
        val maker = Build.MANUFACTURER.lowercase()
        val out = ArrayList<V>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val vendor = o.optString("vendorProject"); val product = o.optString("product")
            val pl = product.lowercase(); val vl = vendor.lowercase()
            val match = when {
                vl == "android" || pl.contains("android") -> "afecta a android: revisá tu parche de seguridad (${Build.VERSION.SECURITY_PATCH})"
                vl.contains(maker) && maker.length > 2 -> "tu teléfono es ${Build.MANUFACTURER}"
                vl == "google" && (pl.contains("chromium") || pl.contains("chrome")) && labels.any { it.first.contains("chrome") } -> "tenés chrome instalado"
                pl.length >= 4 -> labels.firstOrNull { (l, _) -> l == pl || Regex("\\b${Regex.escape(pl)}\\b").containsMatchIn(l) }?.let { "tenés ${it.second} instalada" }
                else -> null
            }
            out += V(o.optString("cveID"), vendor, product, o.optString("vulnerabilityName"), o.optString("dateAdded"), o.optString("shortDescription"),
                o.optString("requiredAction"), o.optString("knownRansomwareCampaignUse").equals("Known", true), match)
        }
        out.sortByDescending { it.added }
        return arr.length() to out
    }
}

// ---------------------------------------------------------------- quiz de phishing

object PhishQuiz {
    class Q(val channel: String, val from: String, val body: String, val scam: Boolean, val why: String)

    val ALL = listOf(
        Q("sms", "+54 9 11 5xxx-xxxx", "Mercado Pago: detectamos un ingreso desde un dispositivo nuevo. Si no fuiste vos, bloqueá tu cuenta en mercadopago-seguridad.com/bloqueo", true,
            "el dominio no es mercadopago.com.ar: le agregaron \"-seguridad\". Mercado Pago avisa dentro de la app, no por sms con links."),
        Q("whatsapp", "Contacto: Mamá", "Hola hija/o, cambié de número, agendame este. ¿Me podés transferir 85.000 que mañana te los devuelvo? Es urgente", true,
            "número nuevo + urgencia + pedido de plata: llamá al número viejo antes de transferir nada."),
        Q("email", "no-reply@accounts.google.com", "Alerta de seguridad: se inició sesión en tu cuenta desde un Samsung Galaxy nuevo. Si fuiste vos, no hace falta que hagas nada. Revisá la actividad en myaccount.google.com", false,
            "remitente y link son de google.com reales, no pide datos ni tiene urgencia. Igual conviene entrar escribiendo la dirección vos."),
        Q("sms", "Correo Argentino", "Su paquete está retenido por falta de pago de \$1.250 de aranceles. Abone en correoargentino-envios.online antes de 24 hs o será devuelto", true,
            "dominio .online falso, monto chico para que pagues rápido con tarjeta, y plazo urgente. El correo no cobra así."),
        Q("whatsapp", "+54 9 376 4xx-xxxx", "Hola! Te mandé un código de 6 dígitos por error, ¿me lo pasás? Es para entrar a mi cuenta", true,
            "es el robo de whatsapp más común: ese código es el de TU cuenta. Nunca se lo pases a nadie."),
        Q("email", "ARCA <notificaciones@arca-gob.com>", "Tiene una deuda pendiente con el organismo. Descargue el comprobante adjunto (Comprobante_Deuda.zip) para regularizar", true,
            "el dominio no es .gob.ar, el adjunto es un .zip (típico de malware) y genera miedo con una deuda."),
        Q("notificación", "Banco Nación (app oficial)", "Transferencia enviada por \$12.000 a Juan Pérez. Si no la reconocés, comunicate al 0810-666-4444", false,
            "viene de la app oficial, informa un movimiento y te deriva al teléfono oficial publicado. No trae links."),
        Q("sms", "ANSES", "ANSES: Te corresponde un bono de \$70.000. Validá tu CBU en anses-bono.com.ar/validar con tu clave de la seguridad social", true,
            "ANSES no pide la clave por links. El dominio no es anses.gob.ar y promete plata para que bajes la guardia."),
        Q("email", "Netflix <info@mailer.netflix.com>", "Tu pago no se pudo procesar. Actualizá tu forma de pago en netflix.com/YourAccount", false,
            "el subdominio mailer.netflix.com y el link a netflix.com son reales. Igual lo más seguro es entrar a la app."),
        Q("instagram", "@soporte.meta.verificado", "Tu cuenta infringe derechos de autor y será eliminada en 24 hs. Apelá acá: meta-appeal-center.com", true,
            "meta no escribe por mensaje directo, la cuenta es imitación y el dominio no es de meta. Busca robarte la contraseña."),
        Q("sms", "Mercado Libre", "Tu compra del celular Motorola fue aprobada por \$489.999. Si no la hiciste, llamá al 011-5xxx-xxxx", true,
            "te asustan con una compra que no hiciste para que llames: del otro lado te piden datos o que instales una app de \"soporte\"."),
        Q("email", "GitHub <noreply@github.com>", "[GitHub] A third-party OAuth application has been added to your account. If you did not authorize this, review at github.com/settings/applications", false,
            "remitente real, link a github.com y no pide datos. Si no autorizaste nada, revisalo entrando vos.")
    )
}

// ---------------------------------------------------------------- machetes

object Cheats {
    class Sheet(val id: String, val title: String, val rows: List<Pair<String, String>>)

    val ALL = listOf(
        Sheet("ports", "puertos comunes", listOf(
            "21" to "ftp · sin cifrar", "22" to "ssh", "23" to "telnet · sin cifrar", "25" to "smtp", "53" to "dns", "80" to "http",
            "110 / 995" to "pop3 / pop3s", "143 / 993" to "imap / imaps", "443" to "https", "445" to "smb (windows)", "1433" to "mssql",
            "1883 / 8883" to "mqtt / mqtt tls", "3306" to "mysql", "3389" to "rdp", "5432" to "postgres", "5555" to "adb", "5900" to "vnc",
            "6379" to "redis", "8080" to "http alternativo", "9200" to "elasticsearch", "27017" to "mongodb")),
        Sheet("owasp", "owasp top 10 (2021)", listOf(
            "A01" to "control de acceso roto: ver o editar lo que no te corresponde", "A02" to "fallas criptográficas: datos sin cifrar o cifrado débil",
            "A03" to "inyección: sql, comandos, xss", "A04" to "diseño inseguro: el problema está en la lógica, no en el código",
            "A05" to "mala configuración: defaults, errores verbosos, cabeceras faltantes", "A06" to "componentes vulnerables o desactualizados",
            "A07" to "fallas de autenticación: claves débiles, sesiones que no expiran", "A08" to "integridad de software y datos: updates o pipelines sin verificar",
            "A09" to "falta de logs y monitoreo", "A10" to "ssrf: el servidor hace pedidos a donde el atacante quiere")),
        Sheet("nmap", "nmap (en tu red o con permiso)", listOf(
            "nmap -sn 192.168.1.0/24" to "descubrir equipos vivos", "nmap -sV ip" to "versiones de servicios",
            "nmap -sC -sV ip" to "scripts por defecto + versiones", "nmap -p- ip" to "los 65535 puertos", "nmap -O ip" to "detectar sistema operativo",
            "nmap --script vuln ip" to "buscar vulnerabilidades conocidas", "nmap -T4 -F ip" to "rápido, top 100 puertos", "nmap -oA salida ip" to "guardar en todos los formatos")),
        Sheet("linux", "linux para seguridad", listOf(
            "ss -tulpn" to "puertos escuchando y qué proceso", "ps aux --sort=-%cpu" to "procesos por cpu", "last / lastb" to "logins ok y fallidos",
            "journalctl -u ssh --since today" to "logs de ssh de hoy", "find / -perm -4000 2>/dev/null" to "binarios suid", "sha256sum archivo" to "verificar integridad",
            "curl -I https://sitio" to "ver cabeceras", "dig +short txt dominio" to "registros txt (spf)", "openssl s_client -connect sitio:443" to "ver el certificado tls",
            "chmod 600 ~/.ssh/id_ed25519" to "permisos correctos de la clave ssh"))
    )
}
