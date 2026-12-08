package com.apextech.shell

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

// ============================================================================
// FIREWALL DNS: una VPN local que solo intercepta las consultas DNS. Ningún
// dato sale del teléfono hacia apextech: las consultas permitidas van a
// cloudflare (1.1.1.1) y las bloqueadas reciben "no existe".
// ============================================================================

object FwStore {
    class Entry(val t: Long, val domain: String, val uid: Int, val app: String, val blocked: Boolean, val why: String,
                val country: String = "", var firstCountry: Boolean = false)

    /** Conexiones por país (a partir de las ips que devuelve el dns). */
    class CountryStat(val code: String) { var hits = 0; var trackers = 0; val apps = HashMap<String, Int>(); val domains = LinkedHashSet<String>() }
    val countries = ConcurrentHashMap<String, CountryStat>()
    class AppStat(val uid: Int, val app: String) { var queries = 0; var blocked = 0; val domains = HashSet<String>() }

    @Volatile var running = false
    val log = ArrayDeque<Entry>()
    val apps = ConcurrentHashMap<Int, AppStat>()
    @Volatile var total = 0
    @Volatile var blockedTotal = 0
    @Volatile var since = 0L
    var listener: (() -> Unit)? = null
    val pulses = java.util.concurrent.CopyOnWriteArrayList<(Entry) -> Unit>()

    fun reset() { synchronized(log) { log.clear() }; apps.clear(); countries.clear(); total = 0; blockedTotal = 0; since = System.currentTimeMillis() }

    fun add(e: Entry) {
        synchronized(log) { log.addFirst(e); while (log.size > 1500) log.removeLast() }
        total++; if (e.blocked) blockedTotal++
        apps.getOrPut(e.uid) { AppStat(e.uid, e.app) }.let { it.queries++; if (e.blocked) it.blocked++; if (it.domains.size < 300) it.domains += e.domain }
        if (e.country.isNotEmpty()) {
            var created = false
            val cs = countries.getOrPut(e.country) { created = true; CountryStat(e.country) }
            e.firstCountry = created
            synchronized(cs) {
                cs.hits++; cs.apps[e.app] = (cs.apps[e.app] ?: 0) + 1
                if (isTracker(e.domain)) cs.trackers++
                if (cs.domains.size < 200) cs.domains += e.domain
            }
        }
        listener?.let { MAIN.post(it) }
        for (p in pulses) p(e)
    }

    fun recent(n: Int): List<Entry> = synchronized(log) { log.take(n) }

    /** Rastreadores y publicidad conocidos (se bloquea el dominio y sus subdominios). */
    val TRACKERS = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com", "app-measurement.com", "adservice.google.com",
        "admob.com", "2mdn.net", "adsrvr.org", "adnxs.com", "criteo.com", "criteo.net", "taboola.com", "outbrain.com", "scorecardresearch.com",
        "quantserve.com", "moatads.com", "amazon-adsystem.com", "appsflyer.com", "adjust.com", "applovin.com", "applvn.com", "unityads.unity3d.com",
        "mopub.com", "vungle.com", "chartboost.com", "inmobi.com", "startappservice.com", "tapjoy.com", "pubmatic.com", "rubiconproject.com",
        "openx.net", "smaato.net", "hotjar.com", "mixpanel.com", "segment.io", "amplitude.com", "clarity.ms", "bat.bing.com", "ads.tiktok.com",
        "analytics.tiktok.com", "ads.linkedin.com", "an.facebook.com", "pixel.facebook.com", "ads-twitter.com", "analytics.twitter.com",
        "adcolony.com", "mintegral.com", "rayjump.com", "pangolin-sdk.com", "doubleverify.com", "adsafeprotected.com", "yieldmo.com",
        "media.net", "zedo.com", "branch-ads.com", "ironsrc.mobi", "supersonicads.com", "flurry.com", "kochava.com", "singular.net"
    )

    fun isTracker(d: String): Boolean { var x = d; while (true) { if (x in TRACKERS) return true; val i = x.indexOf('.'); if (i < 0) return false; x = x.substring(i + 1) } }

    fun blockedDomains(p: Prefs): Set<String> = HashSet(p.sp.getStringSet("fw_domains", null) ?: emptySet())
    fun blockedApps(p: Prefs): Set<String> = HashSet(p.sp.getStringSet("fw_apps", null) ?: emptySet())
    fun setBlockedDomains(p: Prefs, s: Set<String>) = p.sp.edit().putStringSet("fw_domains", HashSet(s)).apply()
    fun setBlockedApps(p: Prefs, s: Set<String>) = p.sp.edit().putStringSet("fw_apps", HashSet(s)).apply()
}

class GuardVpn : VpnService() {
    private var pfd: ParcelFileDescriptor? = null
    private var reader: Thread? = null
    private val pool = Executors.newFixedThreadPool(8)
    private lateinit var out: FileOutputStream
    private val uidLabels = HashMap<Int, String>()
    private lateinit var prefs: Prefs
    @Volatile private var blockedUids: Set<Int> = emptySet()
    @Volatile private var blockedDomains: Set<String> = emptySet()
    @Volatile private var trackers = true

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stop(); return START_NOT_STICKY }
        if (intent?.action == ACTION_RELOAD) { reload(); return START_STICKY }
        if (pfd != null) return START_STICKY
        prefs = Prefs(this)
        reload()
        Thread { try { GeoIp.load(applicationContext) } catch (e: Exception) { } }.start()
        val b = Builder().setSession("apex · firewall dns").addAddress(VPN_IP, 32).addDnsServer(DNS_IP).addRoute(DNS_IP, 32).setMtu(1500).setBlocking(true)
        try { b.addDisallowedApplication(packageName) } catch (e: Exception) { }
        pfd = try { b.establish() } catch (e: Exception) { null }
        val fd = pfd ?: run { stopSelf(); return START_NOT_STICKY }
        out = FileOutputStream(fd.fileDescriptor)
        FwStore.reset(); FwStore.running = true
        prefs.sp.edit().putBoolean("fw_on", true).apply()
        reader = Thread({ loop(FileInputStream(fd.fileDescriptor)) }, "apex-fw").apply { start() }
        return START_STICKY
    }

    private fun reload() {
        if (!::prefs.isInitialized) prefs = Prefs(this)
        trackers = prefs.fwTrackers
        blockedDomains = FwStore.blockedDomains(prefs)
        val pm = packageManager
        blockedUids = FwStore.blockedApps(prefs).mapNotNull { try { pm.getApplicationInfo(it, 0).uid } catch (e: Exception) { null } }.toSet()
    }

    private fun loop(ins: FileInputStream) {
        val buf = ByteArray(32767)
        while (!Thread.interrupted()) {
            val n = try { ins.read(buf) } catch (e: Exception) { break }
            if (n <= 0) { if (n < 0) break; continue }
            val pkt = buf.copyOf(n)
            pool.execute { try { handle(pkt) } catch (e: Exception) { } }
        }
    }

    private fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)

    private fun handle(p: ByteArray) {
        if ((p[0].toInt() shr 4) != 4 || p[9].toInt() != 17) return
        val ihl = (p[0].toInt() and 0x0F) * 4
        val src = p.copyOfRange(12, 16); val dst = p.copyOfRange(16, 20)
        val sport = u16(p, ihl); val dport = u16(p, ihl + 2)
        if (dport != 53) return
        val dns = p.copyOfRange(ihl + 8, p.size)
        if (dns.size < 12) return
        val (name, _) = qname(dns)
        val domain = name.lowercase().trimEnd('.')
        val uid = try {
            getSystemService(ConnectivityManager::class.java).getConnectionOwnerUid(OsConstants.IPPROTO_UDP,
                InetSocketAddress(InetAddress.getByAddress(src), sport), InetSocketAddress(InetAddress.getByAddress(dst), 53))
        } catch (e: Exception) { -1 }
        val app = label(uid)
        val why = when {
            uid in blockedUids -> "app bloqueada"
            domain in blockedDomains || blockedDomains.any { domain.endsWith(".$it") } -> "dominio bloqueado"
            trackers && FwStore.isTracker(domain) -> "rastreador"
            else -> ""
        }
        val reply = if (why.isNotEmpty()) nxdomain(dns) else forward(dns) ?: return
        val country = if (why.isEmpty()) answers(reply).firstOrNull { !GeoIp.isPrivate(it) }?.let { GeoIp.country(it) } ?: "" else ""
        FwStore.add(FwStore.Entry(System.currentTimeMillis(), domain, uid, app, why.isNotEmpty(), why, country))
        write(dst, src, sport, reply)
    }

    private fun qname(d: ByteArray): Pair<String, Int> {
        val sb = StringBuilder(); var i = 12
        while (i < d.size) { val l = d[i].toInt() and 0xFF; if (l == 0 || l >= 0xC0) break; if (sb.isNotEmpty()) sb.append('.'); sb.append(String(d, i + 1, minOf(l, d.size - i - 1), Charsets.US_ASCII)); i += l + 1 }
        return sb.toString() to i
    }

    /** Ips v4 (registros A) de una respuesta dns. */
    private fun answers(r: ByteArray): List<ByteArray> {
        if (r.size < 12) return emptyList()
        val qd = u16(r, 4); val an = u16(r, 6)
        var i = 12
        fun skipName() { while (i < r.size) { val l = r[i].toInt() and 0xFF; if (l == 0) { i++; return }; if (l >= 0xC0) { i += 2; return }; i += l + 1 } }
        repeat(qd) { skipName(); i += 4 }
        val out = ArrayList<ByteArray>()
        repeat(an) {
            if (i >= r.size) return out
            skipName()
            if (i + 10 > r.size) return out
            val type = u16(r, i); val len = u16(r, i + 8); i += 10
            if (type == 1 && len == 4 && i + 4 <= r.size) out += r.copyOfRange(i, i + 4)
            i += len
        }
        return out
    }

    private fun nxdomain(q: ByteArray): ByteArray {
        val r = q.copyOf()
        r[2] = ((q[2].toInt() and 0x79) or 0x80).toByte()   // es respuesta, mismo opcode y rd
        r[3] = 0x83.toByte()                                   // recursión disponible + nxdomain
        for (i in 6..11) r[i] = 0                              // sin respuestas
        return r
    }

    private fun forward(q: ByteArray): ByteArray? {
        for (server in UPSTREAM) {
            try {
                DatagramSocket().use { s ->
                    protect(s); s.soTimeout = 3500
                    s.send(DatagramPacket(q, q.size, InetAddress.getByName(server), 53))
                    val b = ByteArray(4096); val pk = DatagramPacket(b, b.size)
                    s.receive(pk)
                    return b.copyOf(pk.length)
                }
            } catch (e: Exception) { }
        }
        return null
    }

    private fun write(from: ByteArray, to: ByteArray, port: Int, payload: ByteArray) {
        val len = 28 + payload.size
        val p = ByteArray(len)
        p[0] = 0x45; p[2] = (len shr 8).toByte(); p[3] = len.toByte(); p[6] = 0x40; p[8] = 64; p[9] = 17
        System.arraycopy(from, 0, p, 12, 4); System.arraycopy(to, 0, p, 16, 4)
        var sum = 0; for (i in 0 until 20 step 2) sum += u16(p, i)
        while (sum shr 16 != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        val ck = sum.inv() and 0xFFFF; p[10] = (ck shr 8).toByte(); p[11] = ck.toByte()
        p[20] = 0; p[21] = 53; p[22] = (port shr 8).toByte(); p[23] = port.toByte()
        val ul = 8 + payload.size; p[24] = (ul shr 8).toByte(); p[25] = ul.toByte()
        System.arraycopy(payload, 0, p, 28, payload.size)
        synchronized(this) { try { out.write(p) } catch (e: Exception) { } }
    }

    private fun label(uid: Int): String = synchronized(uidLabels) {
        uidLabels.getOrPut(uid) {
            when (uid) {
                -1 -> "app desconocida"; 0 -> "sistema (root)"; 1000 -> "sistema android"; 1051 -> "resolvedor dns"
                else -> packageManager.getPackagesForUid(uid)?.firstOrNull()?.let { pk ->
                    try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pk, 0)).toString() } catch (e: Exception) { pk }
                } ?: "uid $uid"
            }
        }
    }

    private fun stop() {
        FwStore.running = false
        if (::prefs.isInitialized) prefs.sp.edit().putBoolean("fw_on", false).apply() else Prefs(this).sp.edit().putBoolean("fw_on", false).apply()
        reader?.interrupt()
        try { pfd?.close() } catch (e: Exception) { }
        pfd = null
        pool.shutdownNow()
        FwStore.listener?.let { MAIN.post(it) }
        stopSelf()
    }

    override fun onRevoke() { stop(); super.onRevoke() }
    override fun onDestroy() { if (pfd != null) stop(); super.onDestroy() }

    companion object {
        const val VPN_IP = "10.111.222.2"
        const val DNS_IP = "10.111.222.1"
        val UPSTREAM = listOf("1.1.1.1", "1.0.0.1", "8.8.8.8")
        const val ACTION_STOP = "apex.fw.STOP"
        const val ACTION_RELOAD = "apex.fw.RELOAD"

        fun start(ctx: Context) = ctx.startService(Intent(ctx, GuardVpn::class.java))
        fun stop(ctx: Context) = ctx.startService(Intent(ctx, GuardVpn::class.java).setAction(ACTION_STOP))
        fun reload(ctx: Context) { if (FwStore.running) ctx.startService(Intent(ctx, GuardVpn::class.java).setAction(ACTION_RELOAD)) }
    }
}

// ============================================================================
// herramientas de red
// ============================================================================

object NetTools {
    /** ping del sistema (no necesita root). Cada línea se informa al momento. */
    fun ping(host: String, count: Int, line: (String) -> Unit): Int {
        val p = ProcessBuilder("/system/bin/ping", "-c", "$count", "-W", "2", host).redirectErrorStream(true).start()
        p.inputStream.bufferedReader().useLines { it.forEach { l -> if (l.isNotBlank()) line(l) } }
        return p.waitFor()
    }

    class Hop(val ttl: Int, val ip: String?, val ms: Float?, val reached: Boolean)

    /** traceroute armado con ping y ttl creciente. */
    fun trace(host: String, maxHops: Int, hop: (Hop) -> Unit) {
        val ip = InetAddress.getAllByName(host).firstOrNull { it is Inet4Address }?.hostAddress ?: throw IllegalArgumentException("no se pudo resolver $host")
        for (ttl in 1..maxHops) {
            val t0 = System.nanoTime()
            val pr = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "1", "-t", "$ttl", ip).redirectErrorStream(true).start()
            val txt = pr.inputStream.bufferedReader().readText(); pr.waitFor()
            val ms = (System.nanoTime() - t0) / 1_000_000f
            val from = Regex("[Ff]rom ([0-9.]+)").find(txt)?.groupValues?.get(1)
            val reached = Regex("bytes from ([0-9.]+)").find(txt)
            val time = Regex("time=([0-9.]+)").find(txt)?.groupValues?.get(1)?.toFloatOrNull()
            when {
                reached != null -> { hop(Hop(ttl, reached.groupValues[1], time ?: ms, true)); return }
                from != null -> hop(Hop(ttl, from, ms, false))
                else -> hop(Hop(ttl, null, null, false))
            }
        }
    }

    class Whois(val rows: List<Pair<String, String>>)

    private fun get(url: String): String {
        val c = URL(url).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000; c.setRequestProperty("Accept", "application/rdap+json, application/json")
        try { if (c.responseCode != 200) throw java.io.IOException("sin datos (http ${c.responseCode})"); return c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
    }

    /** whois moderno (rdap): dominio o ip. */
    fun whois(q: String): Whois {
        val s = q.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/')
        val isIp = Regex("^[0-9.]+$|:").containsMatchIn(s)
        val j = JSONObject(if (isIp) get("https://rdap.org/ip/$s") else try { get("https://rdap.org/domain/$s") } catch (e: Exception) {
            if (s.endsWith(".ar")) get("https://rdap.nic.ar/domain/$s") else throw e
        })
        val rows = ArrayList<Pair<String, String>>()
        if (isIp) {
            rows += "red" to (j.optString("name").ifEmpty { "?" }); rows += "rango" to "${j.optString("startAddress")} – ${j.optString("endAddress")}"
            j.optString("country").takeIf { it.isNotEmpty() }?.let { rows += "país" to it }
        } else {
            rows += "dominio" to j.optString("ldhName", s).lowercase()
            j.optJSONArray("status")?.let { a -> rows += "estado" to (0 until a.length()).joinToString(", ") { a.getString(it) } }
        }
        j.optJSONArray("events")?.let { a ->
            for (i in 0 until a.length()) { val e = a.getJSONObject(i)
                val k = when (e.optString("eventAction")) { "registration" -> "registrado"; "expiration" -> "vence"; "last changed" -> "modificado"; else -> null } ?: continue
                rows += k to e.optString("eventDate").take(10) }
        }
        j.optJSONArray("entities")?.let { a ->
            for (i in 0 until a.length()) { val e = a.getJSONObject(i)
                val roles = e.optJSONArray("roles")?.let { r -> (0 until r.length()).map { r.getString(it) } } ?: emptyList()
                val fn = e.optJSONArray("vcardArray")?.optJSONArray(1)?.let { v -> (0 until v.length()).map { v.getJSONArray(it) }.firstOrNull { it.getString(0) == "fn" }?.getString(3) }
                if (fn != null && ("registrar" in roles || "registrant" in roles || isIp)) rows += (if ("registrar" in roles) "registrador" else roles.firstOrNull() ?: "entidad") to fn }
        }
        j.optJSONArray("nameservers")?.let { a -> rows += "servidores dns" to (0 until a.length()).joinToString("\n") { a.getJSONObject(it).optString("ldhName").lowercase() } }
        return Whois(rows)
    }

    class Speed(val pingMs: Int, val jitterMs: Int, val downMbps: Float, val upMbps: Float, val downMb: Float)

    /** test de velocidad contra cloudflare (usa unos 30 mb de datos). */
    fun speed(progress: (String, Float) -> Unit): Speed {
        val pings = ArrayList<Long>()
        repeat(6) {
            val t0 = System.nanoTime()
            (URL("https://speed.cloudflare.com/__down?bytes=0").openConnection() as java.net.HttpURLConnection).let { c -> c.connectTimeout = 5000; c.responseCode; c.inputStream.close(); c.disconnect() }
            pings += (System.nanoTime() - t0) / 1_000_000
        }
        val ps = pings.drop(1).sorted()
        val ping = ps.first().toInt(); val jitter = (ps.last() - ps.first()).toInt()
        progress("bajada", 0f)
        var down = 0L; val tD = System.nanoTime()
        val dc = URL("https://speed.cloudflare.com/__down?bytes=25000000").openConnection() as java.net.HttpURLConnection
        dc.connectTimeout = 8000; dc.readTimeout = 10000
        dc.inputStream.use { ins -> val b = ByteArray(64 * 1024)
            while (true) { val n = ins.read(b); if (n < 0) break; down += n
                val s = (System.nanoTime() - tD) / 1e9f; if (down % (1L shl 20) < n) progress("bajada", down * 8 / s / 1e6f); if (s > 10) break } }
        dc.disconnect()
        val downMbps = down * 8 / ((System.nanoTime() - tD) / 1e9f) / 1e6f
        progress("subida", 0f)
        val body = ByteArray(6_000_000).also { java.util.Random().nextBytes(it) }
        val tU = System.nanoTime()
        val uc = URL("https://speed.cloudflare.com/__up").openConnection() as java.net.HttpURLConnection
        uc.doOutput = true; uc.requestMethod = "POST"; uc.setFixedLengthStreamingMode(body.size); uc.connectTimeout = 8000; uc.readTimeout = 20000
        var sent = 0
        uc.outputStream.use { o -> while (sent < body.size) { val n = minOf(64 * 1024, body.size - sent); o.write(body, sent, n); sent += n
            val s = (System.nanoTime() - tU) / 1e9f; if (sent % (1 shl 20) < n) progress("subida", sent * 8 / s / 1e6f); if (s > 12) break } }
        try { uc.responseCode } catch (e: Exception) { }
        uc.disconnect()
        val upMbps = sent * 8 / ((System.nanoTime() - tU) / 1e9f) / 1e6f
        return Speed(ping, jitter, downMbps, upMbps, (down + sent) / 1048576f)
    }

    class DnsChk(val servers: List<String>, val checks: List<Pair<Int, String>>)

    /** ¿la red te está mintiendo con el dns? compara el dns del wifi con uno seguro (dns sobre https). */
    fun dnsCheck(ctx: Context): DnsChk {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val lp = cm.getLinkProperties(cm.activeNetwork)
        val servers = (lp?.dnsServers?.mapNotNull { it.hostAddress } ?: emptyList()).map { ip ->
            ip + when (ip) { "8.8.8.8", "8.8.4.4" -> " (google)"; "1.1.1.1", "1.0.0.1" -> " (cloudflare)"; "9.9.9.9" -> " (quad9)"; GuardVpn.DNS_IP -> " (firewall de apex)"; else -> if (ip.startsWith("192.168.") || ip.startsWith("10.")) " (tu router)" else "" }
        }
        val c = ArrayList<Pair<Int, String>>()
        if (lp?.isPrivateDnsActive == true) c += 0 to "dns privado cifrado activo${lp.privateDnsServerName?.let { " ($it)" } ?: ""}"
        val fake = "apex-${System.nanoTime().toString(36)}-no-existe.com"
        val hijack = try { InetAddress.getAllByName(fake).isNotEmpty() } catch (e: Exception) { false }
        c += if (hijack) 2 to "la red responde dominios que no existen: te redirige (publicidad o portal cautivo)" else 0 to "los dominios inexistentes fallan como deben"
        val sites = listOf("google.com", "mercadopago.com.ar", "mercadolibre.com.ar", "bna.com.ar", "bancogalicia.com", "whatsapp.com", "facebook.com", "github.com")
        var bad = 0; var diff = 0
        for (d in sites) {
            val sys = try { InetAddress.getAllByName(d).filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress } } catch (e: Exception) { emptyList() }
            if (sys.isEmpty()) { c += 1 to "$d no resuelve en esta red"; continue }
            if (sys.any { it.startsWith("10.") || it.startsWith("192.168.") || it.startsWith("127.") || it.startsWith("0.") || Regex("^172\\.(1[6-9]|2\\d|3[01])\\.").containsMatchIn(it) }) { bad++; c += 2 to "$d apunta a una ip privada (${sys.first()}): posible redirección a un sitio falso"; continue }
            val doh = try {
                val j = JSONObject((URL("https://cloudflare-dns.com/dns-query?name=$d&type=A").openConnection() as java.net.HttpURLConnection).apply { setRequestProperty("Accept", "application/dns-json"); connectTimeout = 6000; readTimeout = 6000 }.inputStream.bufferedReader().readText())
                j.optJSONArray("Answer")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optInt("type") == 1 }.map { it.optString("data") } } ?: emptyList()
            } catch (e: Exception) { emptyList() }
            if (doh.isNotEmpty() && sys.none { s -> doh.any { it.substringBeforeLast('.').substringBeforeLast('.') == s.substringBeforeLast('.').substringBeforeLast('.') } }) diff++
        }
        if (bad == 0) c += 0 to "${sites.size} sitios importantes apuntan a ips públicas"
        if (diff > 0) c += (if (diff >= 4) 1 else 0) to "$diff sitios resuelven distinto que el dns seguro (normal en sitios con cdn; sospechoso si son muchos)"
        else c += 0 to "las respuestas coinciden con el dns seguro"
        return DnsChk(servers, c)
    }

}
