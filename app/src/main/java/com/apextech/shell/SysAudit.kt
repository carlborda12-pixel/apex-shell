package com.apextech.shell

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

// ============================================================================
// AUDITORÍA DE SISTEMAS PROPIOS: QR firmado por ApexTech + análisis externo.
// Todas las pruebas son pasivas o de solo lectura: no hay fuerza bruta, no se
// escribe nada y los datos que pudieran quedar expuestos no se descargan.
// ============================================================================

object AuditTicket {
    /** Clave pública de ApexTech (ECDSA P-256). La privada firma los QR en tus sistemas. */
    private const val PUB = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEDdylka29crwgAi+p/hUku4e6zhgF9+Fz3pkxxUcq0lelYDM7UoIBkbMsZ3O3Sl1A2cN2bltbNCpYQFv83VZdgQ=="

    class T(val target: String, val host: String, val name: String, val supabase: String?, val iat: Long, val exp: Long)
    class Result(val ticket: T?, val error: String?)

    private fun b64url(s: String): ByteArray = Base64.decode(s, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    fun looksLike(raw: String) = raw.trim().startsWith("apexshell://audit")

    fun parse(raw: String): Result {
        val s = raw.trim()
        if (!looksLike(s)) return Result(null, "no es un código de auditoría de apex")
        val q = s.substringAfter('?', "").split('&').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        val d = q["d"] ?: return Result(null, "código incompleto")
        val sg = q["s"] ?: return Result(null, "el código no está firmado")
        val data = try { b64url(d) } catch (e: Exception) { return Result(null, "código dañado") }
        val ok = try {
            val pub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.decode(PUB, Base64.NO_WRAP)))
            Signature.getInstance("SHA256withECDSA").run { initVerify(pub); update(data); verify(b64url(sg)) }
        } catch (e: Exception) { false }
        if (!ok) return Result(null, "firma inválida: este qr no lo generó apextech")
        val j = try { JSONObject(data.toString(Charsets.UTF_8)) } catch (e: Exception) { return Result(null, "código dañado") }
        val now = System.currentTimeMillis() / 1000
        val exp = j.optLong("exp"); val iat = j.optLong("iat")
        if (j.optInt("v") != 1) return Result(null, "versión de código no soportada: actualizá apex")
        if (exp < now - 60) return Result(null, "el código venció: generá uno nuevo en el sistema")
        if (iat > now + 300) return Result(null, "la hora del código no coincide con la del teléfono")
        val t = j.optString("t")
        val u = try { URL(t) } catch (e: Exception) { null }
        if (u == null || u.protocol != "https") return Result(null, "el sistema tiene que usar https")
        val sb = j.optString("sb").takeIf { it.startsWith("https://") }
        return Result(T("https://${u.host}${if (u.port > 0 && u.port != 443) ":${u.port}" else ""}", u.host, j.optString("n").ifEmpty { u.host }, sb, iat, exp), null)
    }
}

object SysAudit {
    /** Gravedad: 4 crítico · 3 alto · 2 medio · 1 bajo · 0 informativo. */
    class F(val sev: Int, val area: String, val title: String, val detail: String, val fix: String)
    class Report(val target: String, val name: String, val at: Long, val ms: Long, val score: Int, val grade: String,
                 val findings: List<F>, val oks: List<String>, val stack: List<String>) {
        fun count(s: Int) = findings.count { it.sev == s }
    }

    val STEPS = listOf("certificado tls", "cabeceras http", "dns y mail", "archivos expuestos", "cors", "código público", "supabase", "versiones y cve")
    val SEV = listOf("info", "bajo", "medio", "alto", "crítico")
    private val PENALTY = intArrayOf(0, 2, 7, 15, 30)
    private const val UA = "ApexShell-Audit/1.0 (auditoria autorizada por ApexTech)"

    // ------------------------------------------------------------------ http
    private class Resp(val code: Int, val headers: Map<String, List<String>>, val body: ByteArray, val url: String) {
        fun h(n: String) = headers[n]?.firstOrNull()
        val text: String get() = body.toString(Charsets.UTF_8)
    }

    private fun req(url: String, method: String = "GET", headers: Map<String, String> = emptyMap(), max: Int = 256 * 1024,
                    follow: Boolean = true, body: String? = null): Resp {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method; c.instanceFollowRedirects = follow
        c.connectTimeout = 8000; c.readTimeout = 10000
        c.setRequestProperty("User-Agent", UA)
        for ((k, v) in headers) c.setRequestProperty(k, v)
        if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toByteArray()) } }
        try {
            val code = c.responseCode
            val hs = c.headerFields.filterKeys { it != null }.mapKeys { it.key.lowercase() }
            val bytes = if (method == "HEAD") ByteArray(0) else try {
                (if (code >= 400) c.errorStream else c.inputStream)?.use { ins ->
                    val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(16 * 1024); var total = 0
                    while (total < max) { val n = ins.read(buf, 0, minOf(buf.size, max - total)); if (n < 0) break; out.write(buf, 0, n); total += n }
                    out.toByteArray()
                } ?: ByteArray(0)
            } catch (e: Exception) { ByteArray(0) }
            return Resp(code, hs, bytes, c.url.toString())
        } finally { c.disconnect() }
    }

    private fun sha(b: ByteArray, n: Int = 4096): String = MessageDigest.getInstance("SHA-256").digest(b.copyOf(minOf(n, b.size))).joinToString("") { "%02x".format(it) }

    // ------------------------------------------------------------------ motor
    fun run(ctx: Context, t: AuditTicket.T, apps: List<AppEntry>, step: (Int, String) -> Unit): Report {
        val t0 = System.currentTimeMillis()
        val f = ArrayList<F>(); val ok = ArrayList<String>(); val stack = LinkedHashSet<String>()
        fun guard(i: Int, block: () -> Unit) {
            MAIN.post { step(i, STEPS[i]) }
            try { block() } catch (e: Exception) { f += F(0, STEPS[i], "no se pudo completar este paso", e.message?.take(120) ?: "error de conexión", "volvé a intentar con mejor conexión") }
        }

        // 1. tls
        guard(0) {
            val r = TlsCheck.check(t.host)
            val leaf = r.chain.firstOrNull()
            if (!r.trusted) f += F(4, "tls", "certificado no confiable", r.error ?: "", "renová el certificado; en vercel se hace solo si el dominio apunta bien")
            else if (!r.hostOk) f += F(4, "tls", "el certificado no corresponde al dominio", t.host, "emití un certificado que incluya ${t.host}")
            else ok += "certificado válido (${leaf?.issuer ?: "?"})"
            if (leaf != null) when {
                leaf.daysLeft < 0 -> f += F(4, "tls", "certificado vencido", "venció hace ${-leaf.daysLeft} días", "renovalo ya")
                leaf.daysLeft < 15 -> f += F(2, "tls", "el certificado vence pronto", "quedan ${leaf.daysLeft} días", "revisá la renovación automática")
                else -> ok += "certificado vigente por ${leaf.daysLeft} días"
            }
            if (r.protocol != "tlsv1.3" && r.protocol != "tlsv1.2") f += F(3, "tls", "protocolo viejo: ${r.protocol}", "", "desactivá tls 1.0 y 1.1")
            else ok += "protocolo ${r.protocol}"
        }

        // 2. cabeceras
        guard(1) {
            val h = Headers.check(t.target)
            val fixes = mapOf(
                "https" to (4 to "servilo solo por https"),
                "http → https" to (2 to "redirigí todo http a https (vercel lo hace por defecto con dominios propios)"),
                "strict-transport-security" to (2 to "agregá Strict-Transport-Security: max-age=31536000; includeSubDomains (en vercel.json → headers)"),
                "content-security-policy" to (2 to "definí una Content-Security-Policy; empezá en modo report-only para no romper nada"),
                "x-frame-options" to (2 to "agregá X-Frame-Options: DENY o frame-ancestors 'none' en la csp"),
                "x-content-type-options" to (1 to "agregá X-Content-Type-Options: nosniff"),
                "referrer-policy" to (1 to "agregá Referrer-Policy: strict-origin-when-cross-origin"),
                "permissions-policy" to (1 to "agregá Permissions-Policy: camera=(), microphone=(), geolocation=()"),
                "server / x-powered-by" to (1 to "ocultá las versiones del servidor y quitá X-Powered-By (next.js: poweredByHeader: false)"),
                "cookies" to (2 to "poné Secure, HttpOnly y SameSite=Lax en las cookies de sesión")
            )
            for (it in h.items) {
                val (sev, fix) = fixes[it.name] ?: (1 to it.tip)
                if (it.ok == 0) ok += "${it.name} ✓" else f += F(if (it.ok == 2) sev else minOf(sev, 1).coerceAtLeast(1), "cabeceras", if (it.value == null) "falta ${it.name}" else "${it.name} mejorable", it.value ?: it.tip, fix)
            }
            ok += "nota de cabeceras: ${h.grade}"
        }

        // 3. dns y mail
        guard(2) {
            val platform = listOf("vercel.app", "netlify.app", "github.io", "pages.dev", "onrender.com", "web.app", "firebaseapp.com", "herokuapp.com", "supabase.co")
            if (platform.any { t.host.endsWith(it) }) ok += "dominio de la plataforma: spf y dmarc no aplican"
            else {
                val d = DnsLab.lookup(LinkCheck.registrable(t.host))
                for ((lvl, txt) in d.checks) when {
                    lvl == 0 -> ok += txt
                    txt.startsWith("sin spf") || txt.startsWith("sin dmarc") || txt.contains("+all") || txt.contains("inválido") ->
                        f += F(2, "dns", txt, d.domain, "configurá spf con -all y dmarc con p=quarantine o p=reject en tu dns")
                    else -> f += F(1, "dns", txt, d.domain, "revisá los registros del dominio")
                }
            }
        }

        // 4. archivos expuestos (contra una línea base: muchas apps responden 200 a cualquier ruta)
        guard(3) {
            val base = req("${t.target}/apex-audit-${System.nanoTime().toString(36)}", follow = true, max = 64 * 1024)
            val baseHash = sha(base.body)
            fun probe(path: String, max: Int = 64 * 1024): Resp? = try {
                val r = req(t.target + path, follow = false, max = max)
                if (r.code == 200 && r.body.isNotEmpty() && sha(r.body) != baseHash) r else null
            } catch (e: Exception) { null }
            val text = { r: Resp -> r.text.take(4000) }
            val checks: List<Triple<String, (Resp) -> Boolean, F>> = listOf(
                Triple("/.env", { r -> Regex("(?m)^[A-Z][A-Z0-9_]{2,}=").containsMatchIn(text(r)) && !text(r).contains("<html", true) },
                    F(4, "archivos", "archivo .env público", "/.env expone variables y claves", "borralo del sitio publicado y rotá todas las claves que tenía")),
                Triple("/.env.local", { r -> Regex("(?m)^[A-Z][A-Z0-9_]{2,}=").containsMatchIn(text(r)) && !text(r).contains("<html", true) },
                    F(4, "archivos", "archivo .env.local público", "", "borralo y rotá las claves")),
                Triple("/.env.production", { r -> Regex("(?m)^[A-Z][A-Z0-9_]{2,}=").containsMatchIn(text(r)) && !text(r).contains("<html", true) },
                    F(4, "archivos", "archivo .env.production público", "", "borralo y rotá las claves")),
                Triple("/.git/HEAD", { r -> text(r).startsWith("ref: refs/") || Regex("^[0-9a-f]{40}\\s*$").matches(text(r)) },
                    F(4, "archivos", "repositorio .git expuesto", "se puede descargar todo el código fuente y su historial", "no publiques la carpeta .git")),
                Triple("/.git/config", { r -> text(r).contains("[core]") },
                    F(4, "archivos", ".git/config expuesto", "", "no publiques la carpeta .git")),
                Triple("/backup.sql", { r -> text(r).contains("CREATE TABLE", true) || text(r).contains("INSERT INTO", true) },
                    F(4, "archivos", "copia de la base de datos pública", "/backup.sql", "borrala del servidor ya")),
                Triple("/dump.sql", { r -> text(r).contains("CREATE TABLE", true) || text(r).contains("INSERT INTO", true) },
                    F(4, "archivos", "volcado de base de datos público", "/dump.sql", "borralo del servidor ya")),
                Triple("/backup.zip", { r -> r.body.size > 3 && r.body[0] == 'P'.code.toByte() && r.body[1] == 'K'.code.toByte() },
                    F(4, "archivos", "backup .zip público", "/backup.zip", "borralo del servidor")),
                Triple("/config.json", { r -> text(r).trimStart().startsWith("{") && Regex("(?i)\"[^\"]*(secret|password|private|token)[^\"]*\"\\s*:").containsMatchIn(text(r)) },
                    F(3, "archivos", "config.json con datos sensibles", "/config.json", "sacá las claves del archivo público")),
                Triple("/phpinfo.php", { r -> text(r).contains("PHP Version") },
                    F(2, "archivos", "phpinfo expuesto", "muestra la configuración completa del servidor", "borralo")),
                Triple("/server-status", { r -> text(r).contains("Server Status", true) },
                    F(2, "archivos", "estado de apache expuesto", "/server-status", "restringilo a localhost")),
                Triple("/.DS_Store", { r -> r.body.size > 8 && r.body[4] == 'B'.code.toByte() && r.body[5] == 'u'.code.toByte() && r.body[6] == 'd'.code.toByte() },
                    F(1, "archivos", ".DS_Store publicado", "revela nombres de archivos y carpetas", "borralo y agregalo al .gitignore")),
                Triple("/docker-compose.yml", { r -> text(r).contains("services:") },
                    F(2, "archivos", "docker-compose.yml público", "", "no lo publiques: suele tener contraseñas")),
                Triple("/package.json", { r -> text(r).trimStart().startsWith("{") && text(r).contains("\"dependencies\"") },
                    F(1, "archivos", "package.json público", "muestra librerías y versiones exactas", "no lo publiques en la carpeta del sitio"))
            )
            val pool = Executors.newFixedThreadPool(4)
            val found = java.util.Collections.synchronizedList(ArrayList<F>())
            for ((path, test, finding) in checks) pool.execute { probe(path)?.let { if (test(it)) found += finding } }
            pool.shutdown(); pool.awaitTermination(60, TimeUnit.SECONDS)
            f += found
            val missing = checks.size - found.size
            if (found.isEmpty()) ok += "ningún archivo sensible expuesto (${checks.size} rutas revisadas)" else ok += "$missing rutas sensibles protegidas"
            val sec = probe("/.well-known/security.txt")
            if (sec != null && sec.text.contains("Contact:", true)) ok += "tiene security.txt" else f += F(0, "archivos", "sin security.txt", "", "publicá /.well-known/security.txt con un contacto para reportar fallas")
            probe("/robots.txt")?.text?.let { rb ->
                val hidden = Regex("(?im)^disallow:\\s*(/\\S*(admin|panel|dashboard|private|backup|api)\\S*)").findAll(rb).map { it.groupValues[1] }.toList()
                if (hidden.isNotEmpty()) f += F(0, "archivos", "robots.txt muestra rutas internas", hidden.take(5).joinToString(", "), "robots.txt no protege nada: asegurá esas rutas con login")
            }
        }

        // 5. cors
        guard(4) {
            val evil = "https://apex-audit.invalid"
            val r = req(t.target, headers = mapOf("Origin" to evil), max = 1024)
            val acao = r.h("access-control-allow-origin"); val cred = r.h("access-control-allow-credentials") == "true"
            when {
                acao == evil && cred -> f += F(3, "cors", "cors refleja cualquier origen con credenciales", "otro sitio puede leer datos de tus usuarios logueados", "permití solo tus dominios en Access-Control-Allow-Origin")
                acao == evil -> f += F(2, "cors", "cors refleja cualquier origen", "", "permití solo tus dominios")
                acao == "*" -> f += F(0, "cors", "cors abierto a todos (*)", "normal en sitios públicos sin login", "si hay datos privados, limitá el origen")
                else -> ok += "cors cerrado a otros sitios"
            }
        }

        // 6. código público
        var sbUrl = t.supabase; var sbKey: String? = null; var sbKeyJwt = false
        val candidates = LinkedHashSet<String>(); val buckets = LinkedHashSet<String>()
        guard(5) {
            val main = req(t.target, max = 768 * 1024)
            val html = main.text
            main.h("server")?.let { stack += "servidor: $it" }
            main.h("x-powered-by")?.let { stack += it }
            if (main.h("x-vercel-id") != null || main.h("server")?.contains("vercel", true) == true) stack += "vercel"
            if (html.contains("/_next/") || html.contains("__NEXT_DATA__")) stack += "next.js"
            if (html.contains("/assets/index-") && html.contains("type=\"module\"")) stack += "vite"
            if (html.contains("__nuxt")) stack += "nuxt"
            if (html.contains("ng-version")) stack += "angular"
            if (html.contains("wp-content")) stack += "wordpress"
            Regex("<meta[^>]+name=[\"']generator[\"'][^>]+content=[\"']([^\"']+)").find(html)?.let { stack += it.groupValues[1] }
            if (Regex("(?i)<(script|img|iframe|link)[^>]+(src|href)=[\"']http://").containsMatchIn(html))
                f += F(1, "código", "contenido mixto", "la página carga recursos por http", "cambiá esos recursos a https")
            val base = URL(main.url)
            val srcs = Regex("<(?:script|link)[^>]+(?:src|href)=[\"']([^\"']+\\.m?js(?:\\?[^\"']*)?)[\"']").findAll(html)
                .map { try { URL(base, it.groupValues[1]) } catch (e: Exception) { null } }
                .filterNotNull().filter { it.host == base.host }.map { it.toString() }.distinct().take(12).toList()
            val sb = StringBuilder(html)
            var total = 0L; var mapChecked = false
            for (s in srcs) {
                if (total > 10L * 1024 * 1024) break
                val r = try { req(s, max = 3 * 1024 * 1024) } catch (e: Exception) { continue }
                total += r.body.size
                val js = r.text
                sb.append('\n').append(js)
                if (!mapChecked) Regex("//# sourceMappingURL=([^\\s'\"]+\\.map)").find(js.takeLast(500))?.let { m ->
                    mapChecked = true
                    val mapUrl = URL(URL(s), m.groupValues[1]).toString()
                    val mr = try { req(mapUrl, max = 2048) } catch (e: Exception) { null }
                    if (mr != null && mr.code == 200 && mr.text.trimStart().startsWith("{") && mr.text.contains("\"sources\""))
                        f += F(2, "código", "source maps públicos", "se puede reconstruir el código fuente original", "desactivá los source maps en producción (vite: build.sourcemap false; next: productionBrowserSourceMaps false)")
                }
            }
            val all = sb.toString()
            ok += "${srcs.size} archivos javascript revisados"

            // secretos que nunca deberían estar en el navegador
            val secrets = listOf(
                Regex("sk_live_[0-9A-Za-z]{20,}") to "clave secreta de stripe", Regex("rk_live_[0-9A-Za-z]{20,}") to "clave restringida de stripe",
                Regex("APP_USR-\\d{12,}-\\d{6}-[0-9a-f]{32}-\\d{6,}") to "access token de mercado pago",
                Regex("AKIA[0-9A-Z]{16}") to "clave de aws", Regex("-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----") to "clave privada",
                Regex("ghp_[A-Za-z0-9]{36}|github_pat_[A-Za-z0-9_]{50,}") to "token de github", Regex("xox[baprs]-[A-Za-z0-9-]{10,}") to "token de slack",
                Regex("sk-ant-[A-Za-z0-9_-]{20,}") to "clave de anthropic", Regex("sk-(?:proj-)?[A-Za-z0-9_-]{40,}") to "clave de openai",
                Regex("SG\\.[A-Za-z0-9_-]{22}\\.[A-Za-z0-9_-]{43}") to "clave de sendgrid", Regex("re_[A-Za-z0-9]{8}_[A-Za-z0-9]{20,}") to "clave de resend",
                Regex("sb_secret_[A-Za-z0-9_-]{20,}") to "clave secreta de supabase"
            )
            var leaked = 0
            for ((rx, what) in secrets) rx.find(all)?.let { m ->
                leaked++
                f += F(4, "código", "$what en el código público", m.value.take(12) + "…", "sacala del frontend, rotala ya y usala solo desde el servidor")
            }
            if (Regex("AIza[0-9A-Za-z_-]{35}").containsMatchIn(all)) f += F(0, "código", "clave de google en el código", "normal en mapas o firebase", "restringila por dominio en google cloud")
            if (leaked == 0) ok += "sin claves secretas en el código público"

            // supabase
            Regex("https://([a-z0-9]{20})\\.supabase\\.co").find(all)?.let { if (sbUrl == null) sbUrl = it.value }
            if (sbUrl != null) stack += "supabase"
            for (m in Regex("eyJ[A-Za-z0-9_-]{8,}\\.eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{16,}").findAll(all)) {
                val p = try { JSONObject(String(Base64.decode(m.value.split('.')[1], Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP))) } catch (e: Exception) { continue }
                val role = p.optString("role")
                if (role == "service_role") { f += F(4, "supabase", "clave service_role en el código público", "salta todas las reglas de seguridad de la base", "rotá la clave en supabase y usala solo en el servidor"); }
                else if (role == "anon" && sbKey == null) { sbKey = m.value; sbKeyJwt = true }
            }
            if (sbKey == null) Regex("sb_publishable_[A-Za-z0-9_-]{20,}").find(all)?.let { sbKey = it.value }
            Regex("\\.from\\(\\s*[\"'`]([A-Za-z0-9_]{2,40})[\"'`]\\s*\\)").findAll(all).forEach { candidates += it.groupValues[1] }
            Regex("storage\\s*\\.from\\(\\s*[\"'`]([A-Za-z0-9_.-]{2,40})[\"'`]").findAll(all).forEach { buckets += it.groupValues[1] }
        }

        // 7. supabase
        guard(6) {
            val sb = sbUrl
            val key = sbKey
            if (sb == null) { ok += "no se detectó supabase"; return@guard }
            if (key == null) { f += F(0, "supabase", "no se encontró la clave pública", sb, "si el sistema usa supabase desde el servidor, está bien"); return@guard }
            val hk = HashMap<String, String>(); hk["apikey"] = key; if (sbKeyJwt) hk["Authorization"] = "Bearer $key"
            val tables = LinkedHashSet<String>()
            try {
                val root = req("$sb/rest/v1/", headers = hk + ("Accept" to "application/openapi+json"), max = 512 * 1024)
                if (root.code == 200) {
                    val paths = JSONObject(root.text).optJSONObject("paths")
                    paths?.keys()?.forEach { p -> if (p.length > 1 && !p.startsWith("/rpc/")) tables += p.trimStart('/') }
                    if (tables.isNotEmpty()) f += F(1, "supabase", "el esquema de la base es público", "${tables.size} tablas listadas con la clave pública", "no es grave si todas tienen rls; podés ocultarlo revocando el acceso de anon al esquema")
                }
            } catch (e: Exception) { }
            candidates.filter { it.lowercase() !in buckets.map { b -> b.lowercase() } }.forEach { tables += it }
            val sensitive = Regex("(?i)client|customer|user|usuario|profile|perfil|pago|payment|order|pedido|lead|factura|invoice|venta|sale|turno|reserva|booking|mensaje|message|empleado|employee|contact|contacto|caja|stock|cobro|deuda|admin|auth|token|session")
            val publicish = Regex("(?i)^(producto|products?|categor|post|evento|event|catalog|faq|banner|noticia|news|galer|servicio|service)")
            var protected = 0; var exposed = 0
            val pool = Executors.newFixedThreadPool(4)
            val res = java.util.Collections.synchronizedList(ArrayList<Pair<String, Int>>())
            for (tb in tables.take(40)) pool.execute {
                try {
                    val r = req("$sb/rest/v1/$tb?select=*", method = "HEAD", headers = hk + mapOf("Prefer" to "count=exact", "Range" to "0-0"))
                    when (r.code) {
                        200, 206 -> res += tb to (r.h("content-range")?.substringAfter('/')?.toIntOrNull() ?: -1)
                        401, 403 -> res += tb to -2
                    }
                } catch (e: Exception) { }
            }
            pool.shutdown(); pool.awaitTermination(60, TimeUnit.SECONDS)
            for ((tb, n) in res.sortedBy { it.first }) when {
                n == -2 || n == 0 -> protected++
                else -> {
                    exposed++
                    val sev = when { sensitive.containsMatchIn(tb) -> 4; publicish.containsMatchIn(tb) -> 1; else -> 3 }
                    f += F(sev, "supabase", "la tabla \"$tb\" se lee sin iniciar sesión", if (n > 0) "$n filas visibles para cualquiera" else "devuelve datos sin login",
                        if (sev == 1) "si es contenido público a propósito está bien; si no, activá rls" else "activá rls: alter table $tb enable row level security; y creá políticas solo para lo que tenga que ser público")
                }
            }
            if (res.isNotEmpty()) ok += "$protected de ${res.size} tablas no devuelven datos sin login"
            if (exposed == 0 && res.isNotEmpty()) ok += "rls ok en todas las tablas probadas"

            // storage
            try {
                val bl = req("$sb/storage/v1/bucket", headers = hk, max = 64 * 1024)
                if (bl.code == 200) JSONArray(bl.text).let { a -> for (i in 0 until a.length()) buckets += a.getJSONObject(i).optString("name") }
            } catch (e: Exception) { }
            val privateish = Regex("(?i)factura|invoice|comprobante|recibo|dni|document|doc|privad|private|backup|contrato|legajo|cv|firma")
            for (b in buckets.filter { it.isNotEmpty() }.take(12)) {
                try {
                    val r = req("$sb/storage/v1/object/list/$b", method = "POST", headers = hk, body = "{\"prefix\":\"\",\"limit\":3,\"offset\":0}", max = 16 * 1024)
                    if (r.code == 200 && r.text.trimStart().startsWith("[") && JSONArray(r.text).length() > 0) {
                        val sev = if (privateish.containsMatchIn(b)) 4 else 1
                        f += F(sev, "supabase", "el bucket \"$b\" se puede listar sin login", "cualquiera ve los nombres de los archivos", "agregá una política de storage que limite el listado a usuarios autorizados")
                    }
                } catch (e: Exception) { }
            }

            // auth
            try {
                val a = req("$sb/auth/v1/settings", headers = hk, max = 32 * 1024)
                if (a.code == 200) {
                    val j = JSONObject(a.text)
                    if (!j.optBoolean("disable_signup", false)) f += F(1, "supabase", "cualquiera puede crear una cuenta", "el registro está abierto", "si es un sistema interno, desactivá el registro en authentication → settings; si no, revisá que las políticas no den acceso a todo usuario logueado")
                    else ok += "registro de cuentas cerrado"
                    if (j.optBoolean("mailer_autoconfirm", false)) f += F(2, "supabase", "las cuentas nuevas no confirman el email", "", "activá la confirmación de email")
                }
            } catch (e: Exception) { }
        }

        // 8. versiones y cve
        guard(7) {
            val names = stack.map { it.lowercase() }
            val (_, kev) = try { Kev.load(ctx, false, apps) } catch (e: Exception) { 0 to emptyList() }
            val map = mapOf("next.js" to "next.js", "wordpress" to "wordpress", "nginx" to "nginx", "apache" to "http server", "php" to "php", "nuxt" to "nuxt", "angular" to "angular")
            var any = false
            for ((key, prod) in map) {
                if (names.none { it.contains(key) }) continue
                val hits = kev.filter { it.product.lowercase().contains(prod) || (key == "next.js" && it.product.contains("Next", true)) }
                if (hits.isNotEmpty()) { any = true; f += F(2, "versiones", "${hits.size} vulnerabilidades explotadas conocidas para $key", "la más reciente: ${hits.first().cve} (${hits.first().added})", "verificá que tu versión de $key esté actualizada") }
            }
            if (!any) ok += "sin vulnerabilidades explotadas conocidas para el stack detectado"
            names.firstOrNull { Regex("\\d+\\.\\d+").containsMatchIn(it) && (it.contains("nginx") || it.contains("apache") || it.contains("php")) }?.let {
                f += F(1, "versiones", "el servidor muestra su versión", it, "ocultá la versión en la configuración del servidor")
            }
        }

        val score = (100 - f.sumOf { PENALTY[it.sev] }).coerceIn(0, 100)
        val grade = when { f.any { it.sev == 4 } -> if (score >= 40) "D" else "F"; score >= 90 -> "A"; score >= 75 -> "B"; score >= 60 -> "C"; score >= 40 -> "D"; else -> "F" }
        return Report(t.target, t.name, System.currentTimeMillis(), System.currentTimeMillis() - t0, score, grade,
            f.sortedByDescending { it.sev }, ok, stack.toList())
    }

    // ------------------------------------------------------------------ historial (cifrado: describe debilidades de sistemas)
    private fun file(ctx: Context) = File(ctx.filesDir, "audits.bin")

    private fun toJson(r: Report) = JSONObject().put("t", r.target).put("n", r.name).put("at", r.at).put("ms", r.ms).put("s", r.score).put("g", r.grade)
        .put("st", JSONArray(r.stack)).put("ok", JSONArray(r.oks))
        .put("f", JSONArray().apply { for (x in r.findings) put(JSONObject().put("v", x.sev).put("a", x.area).put("t", x.title).put("d", x.detail).put("x", x.fix)) })

    private fun fromJson(o: JSONObject): Report {
        val fa = o.getJSONArray("f"); val oa = o.getJSONArray("ok"); val sa = o.getJSONArray("st")
        return Report(o.getString("t"), o.getString("n"), o.getLong("at"), o.optLong("ms"), o.getInt("s"), o.getString("g"),
            (0 until fa.length()).map { val j = fa.getJSONObject(it); F(j.getInt("v"), j.getString("a"), j.getString("t"), j.getString("d"), j.getString("x")) },
            (0 until oa.length()).map { oa.getString(it) }, (0 until sa.length()).map { sa.getString(it) })
    }

    fun history(ctx: Context): List<Report> = try {
        val a = JSONArray(Vault.dec(file(ctx).readBytes()).toString(Charsets.UTF_8))
        (0 until a.length()).map { fromJson(a.getJSONObject(it)) }
    } catch (e: Exception) { emptyList() }

    fun save(ctx: Context, r: Report) {
        val all = (listOf(r) + history(ctx)).take(40)
        val a = JSONArray(); all.forEach { a.put(toJson(it)) }
        file(ctx).writeBytes(Vault.enc(a.toString().toByteArray()))
    }

    fun delete(ctx: Context, at: Long) {
        val all = history(ctx).filter { it.at != at }
        val a = JSONArray(); all.forEach { a.put(toJson(it)) }
        file(ctx).writeBytes(Vault.enc(a.toString().toByteArray()))
    }

    // ------------------------------------------------------------------ informe pdf (a4, imprimible)
    fun pdf(r: Report, out: OutputStream) {
        val doc = PdfDocument()
        val W = 595; val H = 842; val M = 48
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var y = 0f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val sevColor = intArrayOf(0xFF6B7280.toInt(), 0xFF2563EB.toInt(), 0xFFD97706.toInt(), 0xFFEA580C.toInt(), 0xFFDC2626.toInt())
        fun newPage() {
            page?.let { doc.finishPage(it) }
            page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, ++pageNo).create())
            y = M.toFloat()
            p.typeface = Typeface.DEFAULT; p.textSize = 8f; p.color = 0xFF9CA3AF.toInt()
            page!!.canvas.drawText("ApexTech · informe de seguridad externo · ${r.name} · página $pageNo", M.toFloat(), (H - 24).toFloat(), p)
        }
        fun text(s: String, size: Float, color: Int = Color.BLACK, bold: Boolean = false, indent: Int = 0, gap: Float = 4f) {
            p.textSize = size; p.color = color; p.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val maxW = (W - 2 * M - indent).toFloat()
            for (para in s.split('\n')) {
                var rest = para
                if (rest.isEmpty()) { y += size; continue }
                while (rest.isNotEmpty()) {
                    var n = p.breakText(rest, true, maxW, null)
                    if (n < rest.length) { val sp = rest.lastIndexOf(' ', n); if (sp > 0) n = sp }
                    if (y + size > H - 48) newPage()
                    y += size
                    page!!.canvas.drawText(rest.substring(0, n).trim(), (M + indent).toFloat(), y, p)
                    rest = rest.substring(n).trimStart()
                }
            }
            y += gap
        }
        newPage()
        text("Informe de seguridad externo", 20f, Color.BLACK, true, gap = 2f)
        text(r.name, 13f, 0xFF374151.toInt())
        text("${r.target}  ·  ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(r.at))}", 9f, 0xFF6B7280.toInt(), gap = 14f)
        text("Nota: ${r.grade}   ·   Puntaje: ${r.score}/100", 16f, if (r.score >= 75) 0xFF059669.toInt() else if (r.score >= 50) 0xFFD97706.toInt() else 0xFFDC2626.toInt(), true)
        text("Críticos ${r.count(4)} · Altos ${r.count(3)} · Medios ${r.count(2)} · Bajos ${r.count(1)} · Informativos ${r.count(0)}", 10f, 0xFF374151.toInt(), gap = 6f)
        if (r.stack.isNotEmpty()) text("Tecnologías detectadas: ${r.stack.joinToString(", ")}", 9f, 0xFF6B7280.toInt(), gap = 14f)
        text("Hallazgos", 14f, Color.BLACK, true, gap = 6f)
        if (r.findings.isEmpty()) text("No se encontraron problemas.", 10f)
        for (x in r.findings) {
            text("[${SEV[x.sev].uppercase()}]  ${x.title}", 10.5f, sevColor[x.sev], true, gap = 1f)
            if (x.detail.isNotEmpty()) text(x.detail, 9f, 0xFF374151.toInt(), indent = 12, gap = 1f)
            text("Cómo corregirlo: ${x.fix}", 9f, 0xFF4B5563.toInt(), indent = 12, gap = 8f)
        }
        text("Controles superados", 14f, Color.BLACK, true, gap = 6f)
        for (o in r.oks) text("✓  $o", 9f, 0xFF059669.toInt(), gap = 2f)
        y += 12
        text("Análisis externo y no invasivo realizado con autorización del titular del sistema. Revisa lo que es visible desde internet; no reemplaza una auditoría completa ni garantiza la ausencia de vulnerabilidades.", 8f, 0xFF9CA3AF.toInt())
        text("ApexTech · Posadas, Misiones", 8f, 0xFF9CA3AF.toInt())
        page?.let { doc.finishPage(it) }
        doc.writeTo(out); doc.close()
    }
}
