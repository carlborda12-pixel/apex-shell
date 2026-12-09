// Mis sistemas: auditoría externa con código firmado por ApexTech + monitor de disponibilidad.
"use strict";
const Ticket = (() => {
  // Clave pública de ApexTech (ECDSA P-256), la misma que trae el apk.
  const PUB = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEDdylka29crwgAi+p/hUku4e6zhgF9+Fz3pkxxUcq0lelYDM7UoIBkbMsZ3O3Sl1A2cN2bltbNCpYQFv83VZdgQ==";
  const b64url = s => Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/").padEnd(Math.ceil(s.length / 4) * 4, "=")), c => c.charCodeAt(0));
  /** La firma viene en DER (como la genera node); webcrypto la quiere como r||s de 64 bytes. */
  function derToRaw(der) {
    let i = 2; if (der[1] & 0x80) i += der[1] & 0x7f;
    const read = () => { i++; const len = der[i++]; let v = der.slice(i, i + len); i += len; while (v.length > 32 && v[0] === 0) v = v.slice(1); const o = new Uint8Array(32); o.set(v, 32 - v.length); return o; };
    const r = read(), s = read(); const out = new Uint8Array(64); out.set(r); out.set(s, 32); return out;
  }
  const looksLike = s => /^\s*apexshell:\/\/audit/i.test(s || "");
  async function parse(raw) {
    const s = (raw || "").trim();
    if (!looksLike(s)) return { error: "no es un código de auditoría de apex" };
    const q = Object.fromEntries(s.slice(s.indexOf("?") + 1).split("&").map(p => p.split("=")));
    if (!q.d) return { error: "código incompleto" }; if (!q.s) return { error: "el código no está firmado" };
    let data;
    try { data = b64url(q.d); } catch { return { error: "código dañado" }; }
    let ok = false;
    try {
      const key = await crypto.subtle.importKey("spki", Uint8Array.from(atob(PUB), c => c.charCodeAt(0)), { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]);
      ok = await crypto.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, key, derToRaw(b64url(q.s)), data);
    } catch { ok = false; }
    if (!ok) return { error: "firma inválida: este código no lo generó apextech" };
    const j = JSON.parse(new TextDecoder().decode(data)), now = Date.now() / 1000;
    if (j.v !== 1) return { error: "versión de código no soportada" };
    if (j.exp < now - 60) return { error: "el código venció: generá uno nuevo en el sistema" };
    let u; try { u = new URL(j.t); } catch { return { error: "dirección inválida" }; }
    if (u.protocol !== "https:") return { error: "el sistema tiene que usar https" };
    return { ticket: { target: u.origin, host: u.host, name: j.n || u.host, supabase: /^https:\/\//.test(j.sb || "") ? j.sb : null, exp: j.exp } };
  }
  return { parse, looksLike, derToRaw };
})();

const Audit = (() => {
  const { http } = Apex;
  const STEPS = ["certificado tls", "cabeceras http", "dns y mail", "archivos expuestos", "cors", "código público", "supabase", "versiones y cve"];
  const SEV = ["info", "bajo", "medio", "alto", "crítico"], PEN = [0, 2, 7, 15, 30];
  const sha = async b => Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256", b.slice(0, 4096)))).map(x => x.toString(16).padStart(2, "0")).join("");

  async function run(t, onStep) {
    const t0 = Date.now(), f = [], ok = [], stack = new Set();
    const F = (sev, area, title, detail, fix) => f.push({ sev, area, title, detail: detail || "", fix });
    async function step(i, fn) { onStep(i); try { await fn(); } catch (e) { F(0, STEPS[i], "no se pudo completar este paso", String(e.message || e).slice(0, 120), "volvé a intentar con mejor conexión"); } }

    await step(0, async () => {
      const r = await Tls.check(t.host); const leaf = r.chain[0]; const days = leaf ? Math.floor((new Date(leaf.to) - Date.now()) / 86400000) : -1;
      if (!r.trusted) F(4, "tls", "certificado no confiable", r.errs, "renová el certificado");
      else if (!r.hostOk) F(4, "tls", "el certificado no corresponde al dominio", t.host, "emití uno que incluya " + t.host);
      else ok.push(`certificado válido (${leaf?.issuer || "?"})`);
      if (days < 0) F(4, "tls", "certificado vencido", "", "renovalo ya"); else if (days < 15) F(2, "tls", "el certificado vence pronto", `quedan ${days} días`, "revisá la renovación automática"); else ok.push(`certificado vigente por ${days} días`);
      if (!/tls1[23]|tls12|tls13/i.test(r.protocol)) F(3, "tls", "protocolo viejo: " + r.protocol, "", "desactivá tls 1.0 y 1.1"); else ok.push("protocolo " + r.protocol);
    });

    await step(1, async () => {
      const h = await Checks.headers(t.target);
      const fixes = { "https": [4, "servilo solo por https"], "http → https": [2, "redirigí todo http a https"], "strict-transport-security": [2, "agregá Strict-Transport-Security: max-age=31536000; includeSubDomains (en vercel.json → headers)"],
        "content-security-policy": [2, "definí una Content-Security-Policy (empezá en report-only)"], "x-frame-options": [2, "agregá X-Frame-Options: DENY"], "x-content-type-options": [1, "agregá X-Content-Type-Options: nosniff"],
        "referrer-policy": [1, "agregá Referrer-Policy: strict-origin-when-cross-origin"], "permissions-policy": [1, "agregá Permissions-Policy: camera=(), microphone=(), geolocation=()"],
        "server / x-powered-by": [1, "ocultá versiones del servidor (next.js: poweredByHeader: false)"], "cookies": [2, "Secure, HttpOnly y SameSite en las cookies de sesión"] };
      for (const it of h.items) { const [sev, fix] = fixes[it.name] || [1, it.tip]; if (it.ok === 0) ok.push(it.name + " ✓"); else F(it.ok === 3 ? sev : 1, "cabeceras", it.value ? it.name + " mejorable" : "falta " + it.name, it.value || it.tip, fix); }
      ok.push("nota de cabeceras: " + h.grade);
    });

    await step(2, async () => {
      if (/(vercel\.app|netlify\.app|github\.io|pages\.dev|onrender\.com|web\.app|firebaseapp\.com|supabase\.co)$/.test(t.host)) { ok.push("dominio de la plataforma: spf y dmarc no aplican"); return; }
      const parts = t.host.split("."), reg = parts.slice(/\.(com|gob|org|net|edu)\.ar$/.test(t.host) ? -3 : -2).join(".");
      const d = await Checks.dns(reg);
      for (const [lvl, txt] of d.checks) { if (lvl === 0) ok.push(txt); else F(/^sin (spf|dmarc)|\+all|debe haber uno/.test(txt) ? 2 : 1, "dns", txt, d.domain, "configurá spf con -all y dmarc con p=quarantine o reject"); }
    });

    await step(3, async () => {
      const base = await http(`${t.target}/apex-audit-${Date.now().toString(36)}`, { max: 65536 }); const bh = await sha(base.bytes);
      const probe = async p => { try { const r = await http(t.target + p, { follow: false, max: 65536 }); return r.status === 200 && r.bytes.length && (await sha(r.bytes)) !== bh ? r : null; } catch { return null; } };
      const env = r => /^[A-Z][A-Z0-9_]{2,}=/m.test(r.text.slice(0, 4000)) && !/<html/i.test(r.text.slice(0, 4000));
      const sql = r => /CREATE TABLE|INSERT INTO/i.test(r.text.slice(0, 4000));
      const list = [
        ["/.env", env, [4, ".env público", "expone variables y claves", "borralo del sitio y rotá todas las claves"]],
        ["/.env.local", env, [4, ".env.local público", "", "borralo y rotá las claves"]],
        ["/.env.production", env, [4, ".env.production público", "", "borralo y rotá las claves"]],
        ["/.git/HEAD", r => /^ref: refs\/|^[0-9a-f]{40}\s*$/.test(r.text.slice(0, 200)), [4, "repositorio .git expuesto", "se puede bajar todo el código", "no publiques la carpeta .git"]],
        ["/.git/config", r => r.text.includes("[core]"), [4, ".git/config expuesto", "", "no publiques la carpeta .git"]],
        ["/backup.sql", sql, [4, "copia de la base de datos pública", "/backup.sql", "borrala ya"]],
        ["/dump.sql", sql, [4, "volcado de base de datos público", "/dump.sql", "borralo ya"]],
        ["/backup.zip", r => r.bytes[0] === 0x50 && r.bytes[1] === 0x4b, [4, "backup .zip público", "/backup.zip", "borralo"]],
        ["/config.json", r => /^\s*\{/.test(r.text) && /"[^"]*(secret|password|private|token)[^"]*"\s*:/i.test(r.text), [3, "config.json con datos sensibles", "", "sacá las claves del archivo público"]],
        ["/phpinfo.php", r => r.text.includes("PHP Version"), [2, "phpinfo expuesto", "muestra toda la configuración del servidor", "borralo"]],
        ["/server-status", r => /Server Status/i.test(r.text), [2, "estado de apache expuesto", "", "restringilo a localhost"]],
        ["/.DS_Store", r => r.bytes.length > 8 && r.bytes[4] === 0x42 && r.bytes[5] === 0x75 && r.bytes[6] === 0x64, [1, ".DS_Store publicado", "revela nombres de archivos", "borralo"]],
        ["/docker-compose.yml", r => r.text.includes("services:"), [2, "docker-compose.yml público", "", "no lo publiques: suele tener contraseñas"]],
        ["/package.json", r => /^\s*\{/.test(r.text) && r.text.includes('"dependencies"'), [1, "package.json público", "muestra librerías y versiones", "no lo publiques en la carpeta del sitio"]],
      ];
      const found = (await Promise.all(list.map(async ([p, test, fd]) => { const r = await probe(p); return r && test(r) ? fd : null; }))).filter(Boolean);
      found.forEach(x => F(x[0], "archivos", x[1], x[2], x[3]));
      ok.push(found.length ? `${list.length - found.length} rutas sensibles protegidas` : `ningún archivo sensible expuesto (${list.length} rutas revisadas)`);
      const sec = await probe("/.well-known/security.txt");
      if (sec && /Contact:/i.test(sec.text)) ok.push("tiene security.txt"); else F(0, "archivos", "sin security.txt", "", "publicá /.well-known/security.txt con un contacto");
    });

    await step(4, async () => {
      const evil = "https://apex-audit.invalid";
      const r = await http(t.target, { headers: { Origin: evil }, max: 1024 });
      const acao = r.h("access-control-allow-origin"), cred = r.h("access-control-allow-credentials") === "true";
      if (acao === evil && cred) F(3, "cors", "cors refleja cualquier origen con credenciales", "otro sitio puede leer datos de usuarios logueados", "permití solo tus dominios");
      else if (acao === evil) F(2, "cors", "cors refleja cualquier origen", "", "permití solo tus dominios");
      else if (acao === "*") F(0, "cors", "cors abierto a todos (*)", "normal en sitios públicos", "si hay datos privados, limitá el origen");
      else ok.push("cors cerrado a otros sitios");
    });

    let sbUrl = t.supabase, sbKey = null, sbJwt = false; const cand = new Set(), buckets = new Set();
    await step(5, async () => {
      const main = await http(t.target, { max: 786432 }); const html = main.text;
      if (main.h("server")) stack.add("servidor: " + main.h("server")); if (main.h("x-powered-by")) stack.add(main.h("x-powered-by"));
      if (main.h("x-vercel-id") || /vercel/i.test(main.h("server") || "")) stack.add("vercel");
      if (/\/_next\/|__NEXT_DATA__/.test(html)) stack.add("next.js"); if (/\/assets\/index-/.test(html) && /type="module"/.test(html)) stack.add("vite"); if (/wp-content/.test(html)) stack.add("wordpress");
      if (/<(script|img|iframe|link)[^>]+(src|href)=["']http:\/\//i.test(html)) F(1, "código", "contenido mixto", "la página carga recursos por http", "pasalos a https");
      const srcs = [...html.matchAll(/<(?:script|link)[^>]+(?:src|href)=["']([^"']+\.m?js(?:\?[^"']*)?)["']/g)].map(m => { try { return new URL(m[1], main.url); } catch { return null; } })
        .filter(u => u && u.host === new URL(main.url).host).map(String).filter((v, i, a) => a.indexOf(v) === i).slice(0, 12);
      let all = html, mapDone = false;
      for (const s of srcs) {
        const r = await http(s, { max: 3 * 1024 * 1024 }).catch(() => null); if (!r) continue;
        all += "\n" + r.text;
        const m = !mapDone && r.text.slice(-500).match(/\/\/# sourceMappingURL=([^\s'"]+\.map)/);
        if (m) { mapDone = true; const mr = await http(new URL(m[1], s).toString(), { max: 2048 }).catch(() => null);
          if (mr && mr.status === 200 && /^\s*\{/.test(mr.text) && mr.text.includes('"sources"')) F(2, "código", "source maps públicos", "se puede reconstruir el código fuente", "desactivalos en producción"); }
      }
      ok.push(srcs.length + " archivos javascript revisados");
      const secrets = [[/sk_live_[0-9A-Za-z]{20,}/, "clave secreta de stripe"], [/APP_USR-\d{12,}-\d{6}-[0-9a-f]{32}-\d{6,}/, "access token de mercado pago"], [/AKIA[0-9A-Z]{16}/, "clave de aws"],
        [/-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----/, "clave privada"], [/ghp_[A-Za-z0-9]{36}|github_pat_[A-Za-z0-9_]{50,}/, "token de github"], [/sk-ant-[A-Za-z0-9_-]{20,}/, "clave de anthropic"],
        [/sk-(?:proj-)?[A-Za-z0-9_-]{40,}/, "clave de openai"], [/SG\.[A-Za-z0-9_-]{22}\.[A-Za-z0-9_-]{43}/, "clave de sendgrid"], [/sb_secret_[A-Za-z0-9_-]{20,}/, "clave secreta de supabase"]];
      let leaked = 0;
      for (const [rx, what] of secrets) { const m = all.match(rx); if (m) { leaked++; F(4, "código", what + " en el código público", m[0].slice(0, 12) + "…", "sacala del frontend, rotala ya y usala solo desde el servidor"); } }
      if (!leaked) ok.push("sin claves secretas en el código público");
      const su = all.match(/https:\/\/[a-z0-9]{20}\.supabase\.co/); if (!sbUrl && su) sbUrl = su[0]; if (sbUrl) stack.add("supabase");
      for (const m of all.matchAll(/eyJ[A-Za-z0-9_-]{8,}\.eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{16,}/g)) {
        let p; try { p = JSON.parse(atob(m[0].split(".")[1].replace(/-/g, "+").replace(/_/g, "/"))); } catch { continue; }
        if (p.role === "service_role") F(4, "supabase", "clave service_role en el código público", "salta todas las reglas de seguridad", "rotala y usala solo en el servidor");
        else if (p.role === "anon" && !sbKey) { sbKey = m[0]; sbJwt = true; }
      }
      if (!sbKey) { const pk = all.match(/sb_publishable_[A-Za-z0-9_-]{20,}/); if (pk) sbKey = pk[0]; }
      for (const m of all.matchAll(/\.from\(\s*["'`]([A-Za-z0-9_]{2,40})["'`]\s*\)/g)) cand.add(m[1]);
      for (const m of all.matchAll(/storage\s*\.from\(\s*["'`]([A-Za-z0-9_.-]{2,40})["'`]/g)) buckets.add(m[1]);
    });

    await step(6, async () => {
      if (!sbUrl) { ok.push("no se detectó supabase"); return; }
      if (!sbKey) { F(0, "supabase", "no se encontró la clave pública", sbUrl, "si usa supabase desde el servidor, está bien"); return; }
      const hk = { apikey: sbKey }; if (sbJwt) hk.Authorization = "Bearer " + sbKey;
      const tables = new Set();
      try { const root = await http(sbUrl + "/rest/v1/", { headers: { ...hk, Accept: "application/openapi+json" }, max: 524288 });
        if (root.status === 200) { for (const p of Object.keys(JSON.parse(root.text).paths || {})) if (p.length > 1 && !p.startsWith("/rpc/")) tables.add(p.slice(1));
          if (tables.size) F(1, "supabase", "el esquema de la base es público", `${tables.size} tablas listadas con la clave pública`, "no es grave si todas tienen rls"); } } catch { }
      const bl = [...buckets].map(b => b.toLowerCase());
      cand.forEach(c => { if (!bl.includes(c.toLowerCase())) tables.add(c); });
      const sens = /client|customer|user|usuario|profile|perfil|pago|payment|order|pedido|lead|factura|invoice|venta|sale|turno|reserva|booking|mensaje|message|empleado|employee|contact|caja|stock|cobro|deuda|admin|auth|token|session/i;
      const pub = /^(producto|products?|categor|post|evento|event|catalog|faq|banner|noticia|news|galer|servicio|service)/i;
      let prot = 0, exposed = 0, tested = 0;
      await Promise.all([...tables].slice(0, 40).map(async tb => {
        try { const r = await http(`${sbUrl}/rest/v1/${tb}?select=*`, { method: "HEAD", headers: { ...hk, Prefer: "count=exact", Range: "0-0" }, max: 0 });
          if (r.status === 200 || r.status === 206) { tested++; const n = +((r.h("content-range") || "").split("/")[1]);
            if (!n) prot++; else { exposed++; const sev = sens.test(tb) ? 4 : pub.test(tb) ? 1 : 3;
              F(sev, "supabase", `la tabla "${tb}" se lee sin iniciar sesión`, n > 0 ? `${n} filas visibles para cualquiera` : "devuelve datos sin login", sev === 1 ? "si es contenido público a propósito está bien" : `activá rls: alter table ${tb} enable row level security;`); } }
          else if (r.status === 401 || r.status === 403) { tested++; prot++; } } catch { }
      }));
      if (tested) ok.push(`${prot} de ${tested} tablas no devuelven datos sin login`);
      try { const b = await http(sbUrl + "/storage/v1/bucket", { headers: hk, max: 65536 }); if (b.status === 200) JSON.parse(b.text).forEach(x => buckets.add(x.name)); } catch { }
      const priv = /factura|invoice|comprobante|recibo|dni|document|doc|privad|private|backup|contrato|legajo|cv|firma/i;
      for (const bk of [...buckets].slice(0, 12)) { try { const r = await http(`${sbUrl}/storage/v1/object/list/${bk}`, { method: "POST", headers: { ...hk, "Content-Type": "application/json" }, body: '{"prefix":"","limit":3,"offset":0}', max: 16384 });
        if (r.status === 200 && /^\s*\[/.test(r.text) && JSON.parse(r.text).length) F(priv.test(bk) ? 4 : 1, "supabase", `el bucket "${bk}" se puede listar sin login`, "cualquiera ve los nombres de los archivos", "limitá el listado con una política de storage"); } catch { } }
      try { const a = await http(sbUrl + "/auth/v1/settings", { headers: hk, max: 32768 }); if (a.status === 200) { const j = JSON.parse(a.text);
        if (!j.disable_signup) F(1, "supabase", "cualquiera puede crear una cuenta", "el registro está abierto", "si es un sistema interno, desactivá el registro"); else ok.push("registro de cuentas cerrado");
        if (j.mailer_autoconfirm) F(2, "supabase", "las cuentas nuevas no confirman el email", "", "activá la confirmación de email"); } } catch { }
    });

    await step(7, async () => {
      const kev = await Checks.kev(false).catch(() => null); const names = [...stack].map(s => s.toLowerCase()); let any = false;
      for (const [key, prod] of [["next.js", "next"], ["wordpress", "wordpress"], ["nginx", "nginx"], ["apache", "http server"], ["php", "php"]]) {
        if (!names.some(n => n.includes(key)) || !kev) continue;
        const hits = kev.vulnerabilities.filter(v => v.product.toLowerCase().includes(prod));
        if (hits.length) { any = true; F(2, "versiones", `${hits.length} vulnerabilidades explotadas conocidas para ${key}`, `la más reciente: ${hits[0].cveID} (${hits[0].dateAdded})`, `verificá que tu versión de ${key} esté actualizada`); }
      }
      if (!any) ok.push("sin vulnerabilidades explotadas conocidas para el stack detectado");
    });

    const score = Math.max(0, Math.min(100, 100 - f.reduce((s, x) => s + PEN[x.sev], 0)));
    const grade = f.some(x => x.sev === 4) ? (score >= 40 ? "D" : "F") : score >= 90 ? "A" : score >= 75 ? "B" : score >= 60 ? "C" : score >= 40 ? "D" : "F";
    f.sort((a, b) => b.sev - a.sev);
    return { target: t.target, name: t.name, at: Date.now(), ms: Date.now() - t0, score, grade, findings: f, oks: ok, stack: [...stack] };
  }
  return { run, STEPS, SEV };
})();

const Systems = (() => {
  const { h, icon, ring, note, kv, label, btn, head, loading, store, http } = Apex;
  let view = "hub", ticket = null, current = null, step = -1, running = false, monTimer = 0;
  const gradeCol = g => /[AB]/.test(g) ? Apex.P.primary : g === "C" ? Apex.P.accent : Apex.P.danger;
  const sevCol = v => v >= 3 ? Apex.P.danger : v === 2 ? Apex.P.accent : v === 1 ? Apex.P.secondary : Apex.P.muted;

  // ------------------------------------------------------------ monitor
  async function sites() { return store.get("sites", []); }
  async function monState() { return store.get("monstate", {}); }
  async function checkAll(notifyChanges = true) {
    const list = await sites(), prev = await monState(), next = {};
    for (const s of list) {
      const t0 = performance.now(); let code = 0, ms = 0;
      try { const r = await http(s.url, { max: 1024, timeout: 12 }); code = r.status; ms = r.ms; } catch { ms = Math.round(performance.now() - t0); }
      // cualquier respuesta del servidor menor a 500 = en línea (401/403 = tiene login o protección, pero responde)
      const up = code > 0 && code < 500, old = prev[s.url];
      let cert = old && Date.now() - old.at < 6 * 3600000 ? old.cert : null;
      if (cert == null) { try { const r = await Tls.check(new URL(s.url).host); cert = r.chain[0] ? Math.floor((new Date(r.chain[0].to) - Date.now()) / 86400000) : null; } catch { cert = null; } }
      const fails = up ? 0 : (old?.fails || 0) + 1;
      next[s.url] = { up, code, ms, cert, at: Date.now(), fails };
      if (notifyChanges && Apex.pref.get("monAlerts", true)) {
        if (fails === 2) Apex.notify(`${s.name} está caído`, `no responde (${code ? "error " + code : "sin conexión"}) · ${s.url}`);
        if (old && old.fails >= 2 && up) Apex.notify(`${s.name} volvió`, `responde en ${ms} ms`);
        if (cert != null && cert >= 0 && cert < 14 && (!old || old.cert >= 14)) Apex.notify(`certificado de ${s.name}`, `vence en ${cert} días`);
      }
    }
    await store.set("monstate", next); await store.set("monat", Date.now());
    return next;
  }
  // el monitor puede estar abierto en dos ventanas (escritorio y panel): solo revisa si pasó casi una hora
  async function scheduled() { if (Date.now() - (await store.get("monat", 0)) > 55 * 60000) checkAll(); }
  function startMonitor() { if (!monTimer) { setTimeout(scheduled, 15000); monTimer = setInterval(scheduled, 10 * 60000); } }

  // ------------------------------------------------------------ código de auditoría
  async function open(raw, root) {
    const r = await Ticket.parse(raw);
    if (r.error) { Apex.sheet("código rechazado", h("div", null, note(3, r.error), h("div", { class: "s", style: "margin-top:8px" }, "apex solo audita sistemas con un código firmado por apextech y vigente"))); return; }
    ticket = r.ticket; current = null; view = "run"; step = -1; render(root);
  }
  /** Lee un qr desde una imagen (archivo o portapapeles) con jsQR. */
  async function qrFromBlob(blob) {
    const bmp = await createImageBitmap(blob); const c = document.createElement("canvas"); c.width = bmp.width; c.height = bmp.height;
    const g = c.getContext("2d"); g.drawImage(bmp, 0, 0); const d = g.getImageData(0, 0, c.width, c.height);
    const r = jsQR(d.data, d.width, d.height); return r ? r.data : null;
  }

  async function hub(root) {
    const input = h("textarea", { class: "field", placeholder: "pegá el código apexshell://audit?… o una captura del qr (ctrl+v)" });
    const file = h("input", { type: "file", accept: "image/*", style: "display:none" });
    const go = () => open(input.value, root);
    input.addEventListener("paste", async e => { const it = [...(e.clipboardData?.items || [])].find(i => i.type.startsWith("image/")); if (it) { e.preventDefault(); const t = await qrFromBlob(it.getAsFile()); t ? open(t, root) : Apex.flash("no se encontró un qr en la imagen", true); } });
    file.onchange = async () => { const fl = file.files[0]; if (!fl) return; const t = await qrFromBlob(fl); t ? open(t, root) : Apex.flash("no se encontró un qr en la imagen", true); };
    const hist = await store.get("audits", []);
    const list = await sites(), st = await monState(), monAt = await store.get("monat", 0);
    const monBox = h("div");
    const paintMon = (state) => monBox.replaceChildren(list.length ? h("div", { class: "grid2" }, list.map(s => {
      const x = state[s.url]; const g = hist.find(a => a.target === s.url)?.grade;
      const c = !x ? Apex.P.muted : !x.up ? Apex.P.danger : x.cert != null && x.cert < 14 ? Apex.P.accent : Apex.P.primary;
      return h("div", { class: "card" + (x && !x.up ? " bad" : "") }, h("div", { class: "row" }, h("div", { style: `width:10px;height:10px;border-radius:50%;background:${c};flex:none` }),
        h("div", { class: "grow" }, h("div", { class: "t ell" }, s.name), h("div", { class: "s ell" }, !x ? "sin revisar" : x.up ? `en línea · ${x.ms} ms${x.cert != null ? " · cert " + x.cert + " d" : ""}` : `caído · ${x.code ? "error " + x.code : "sin respuesta"}`), h("div", { class: "s ell" }, s.url.replace("https://", ""))),
        g ? h("div", { style: `font-size:22px;font-family:jb;color:${gradeCol(g)}` }, g) : null,
        h("button", { class: "act", title: "quitar", onclick: async () => { await store.set("sites", list.filter(x => x.url !== s.url)); render(root); } }, "×")));
    })) : h("div", { class: "empty" }, "agregá las webs y sistemas de tus clientes: se revisan cada hora mientras apex deck esté abierto (también en la bandeja)"));
    paintMon(st);
    const nu = h("input", { class: "field", placeholder: "https://mi-sistema.com" }), nn = h("input", { class: "field", placeholder: "nombre" });
    root.replaceChildren(...[head("mis sistemas", "監査"),
      h("div", { class: "grid2" },
        h("div", { class: "card" }, h("div", { class: "t" }, "auditar con código firmado"), h("div", { class: "s", style: "margin-bottom:10px" }, "el panel de tu sistema muestra un qr/código firmado por apextech que vence en minutos"),
          input, file, h("div", { class: "btns", style: "margin-top:10px" }, btn("auditar", "p", go), btn("abrir imagen del qr", "t", () => file.click()))),
        h("div", { class: "card" }, h("div", { class: "t" }, "qué revisa (solo lectura)"), ["certificado, cabeceras y dns", "archivos que no deberían estar públicos (.env, .git, backups)", "cors y claves secretas en el código del navegador", "supabase: tablas y buckets que se leen sin login", "versiones con vulnerabilidades explotadas"].map(x => h("div", { class: "s", style: "margin-top:6px" }, "› " + x)))),
      label(`monitor · ${list.length}`),
      h("div", { class: "row", style: "margin-bottom:10px;flex-wrap:wrap" }, h("div", { style: "flex:2;min-width:220px" }, nu), h("div", { style: "flex:1;min-width:140px" }, nn),
        btn("+ agregar", "t", async () => { let u = nu.value.trim(); if (!u) return; if (!/^https?:\/\//.test(u)) u = "https://" + u; try { u = new URL(u).origin; } catch { Apex.flash("dirección inválida", true); return; }
          if (list.some(x => x.url === u)) return; await store.set("sites", [...list, { url: u, name: nn.value.trim() || new URL(u).host }]); render(root); }),
        btn("revisar ahora", "", async e => { e.target.textContent = "revisando…"; paintMon(await checkAll(false)); e.target.textContent = "revisar ahora"; })),
      monAt ? h("div", { class: "s", style: "margin:-4px 0 8px" }, "última revisión: " + Apex.fmtDate(monAt)) : null, monBox,
      label(`historial de auditorías · ${hist.length}`),
      hist.length ? h("div", { class: "grid2" }, hist.map((r, i) => { const prev = hist.slice(i + 1).find(x => x.target === r.target); const d = prev ? r.score - prev.score : null;
        return h("div", { class: "card click row", onclick: () => { current = r; view = "report"; render(root); } }, ring(r.score / 100, gradeCol(r.grade), r.grade, "", 52, 5),
          h("div", { class: "grow" }, h("div", { class: "t ell" }, r.name), h("div", { class: "s" }, `${Apex.fmtDate(r.at)} · ${r.score}/100${d == null ? "" : d > 0 ? " ▲" + d : d < 0 ? " ▼" + -d : " ="}`), r.findings.filter(x => x.sev >= 3).length ? h("div", { class: "s c-bad" }, r.findings.filter(x => x.sev >= 3).length + " graves") : null)); }))
        : h("div", { class: "empty" }, "todavía no auditaste ningún sistema")].filter(Boolean));
  }

  function run(root) {
    const t = ticket; const mins = Math.max(0, Math.round((t.exp * 1000 - Date.now()) / 60000));
    if (!running && !current) {
      root.replaceChildren(head("auditoría", "監査", btn("‹ volver", "", () => { view = "hub"; render(root); })),
        h("div", { class: "card center", style: "max-width:560px;margin:0 auto" }, h("div", { class: "c-ok mono" }, "✓ firma de apextech válida"), h("div", { style: "font-size:22px;margin-top:10px" }, t.name),
          h("div", { class: "s" }, t.target + (t.supabase ? " · " + t.supabase : "")), h("div", { class: "s" }, `código vigente ${mins > 120 ? Math.round(mins / 60) + " h" : mins + " min"} más`),
          h("div", { style: "margin:14px 0" }, "se hacen unos 60 pedidos de solo lectura, como un visitante. no se escribe nada ni se descargan datos."),
          h("div", { class: "btns c" }, btn("auditar ahora", "p", start))));
      return;
    }
    const steps = h("div", { class: "card", style: "max-width:520px;margin:14px auto 0" });
    const paint = () => steps.replaceChildren(...Audit.STEPS.map((n, i) => h("div", { class: "row", style: "padding:6px 0" }, h("div", { style: `width:18px;color:${i < step ? Apex.P.primary : i === step ? Apex.P.accent : Apex.P.muted}` }, i < step ? "✓" : i === step ? "›" : "·"), h("div", { style: `color:${i < step ? "var(--text)" : i === step ? Apex.P.accent : Apex.P.muted}` }, n))));
    root.replaceChildren(head("auditando", "監査"), h("div", { class: "center" }, h("div", { class: "spin" }), h("div", { style: "font-size:18px" }, t.name)), steps);
    paint(); Systems._paint = paint;
  }
  async function start() {
    const root = document.getElementById("page");
    if (ticket.exp * 1000 < Date.now() - 60000) { Apex.flash("el código venció", true); return; }
    running = true; step = 0; run(root);
    let r = null;
    try { r = await Audit.run(ticket, i => { step = i; Systems._paint && Systems._paint(); }); } catch (e) { Apex.flash("no se pudo completar: " + e, true); }
    running = false; ticket = null;
    if (!r) { view = "hub"; render(root); return; }
    const hist = await store.get("audits", []); await store.set("audits", [r, ...hist].slice(0, 40));
    current = r; view = "report"; if (App.page === "systems") render(document.getElementById("page"));
    Apex.notify(`auditoría de ${r.name}`, `nota ${r.grade} · ${r.score}/100`);
  }

  function report(root) {
    const r = current;
    root.replaceChildren(head("informe", "報告", btn("guardar pdf", "t", () => window.print()), btn("‹ volver", "", () => { view = "hub"; render(root); })),
      h("div", { class: "card row", style: "gap:22px;padding:18px 22px" }, ring(r.score / 100, gradeCol(r.grade), r.grade, r.score + "/100", 130, 10),
        h("div", { class: "grow" }, h("div", { style: "font-size:22px" }, r.name), h("div", { class: "s sel" }, r.target), h("div", { class: "s" }, `${Apex.fmtDate(r.at)} · ${Math.round(r.ms / 1000)} s`),
          h("div", { class: "btns", style: "margin-top:10px" }, [4, 3, 2, 1, 0].filter(v => v >= 3 || r.findings.some(x => x.sev === v)).map(v => h("span", { class: "tag", style: `color:${sevCol(v)}` }, `${Audit.SEV[v]} ${r.findings.filter(x => x.sev === v).length}`))),
          r.stack.length ? h("div", { class: "s c-sec", style: "margin-top:8px" }, r.stack.join(" · ")) : null)),
      label(r.findings.length ? `hallazgos · ${r.findings.length}` : "sin hallazgos"),
      h("div", { class: "grid2" }, r.findings.map(x => h("div", { class: "card" + (x.sev >= 3 ? " bad" : "") }, h("div", { class: "row" }, h("span", { class: "tag", style: `color:${sevCol(x.sev)}` }, Audit.SEV[x.sev]), h("span", { class: "s grow" }, x.area)),
        h("div", { class: "t", style: "margin-top:8px" }, x.title), x.detail ? h("div", { class: "s sel" }, x.detail) : null, h("div", { class: "s c-ok sel", style: "margin-top:6px" }, "→ " + x.fix)))),
      label(`controles superados · ${r.oks.length}`), h("div", { class: "card" }, r.oks.map(o => note(0, o))),
      h("div", { class: "s center", style: "margin-top:12px" }, "análisis externo y no invasivo · un informe limpio no garantiza que no haya fallas · apextech · posadas, misiones"),
      h("div", { class: "btns c", style: "margin-top:12px" }, btn("borrar informe", "d", async () => { const hist = await store.get("audits", []); await store.set("audits", hist.filter(x => x.at !== r.at)); view = "hub"; render(root); })));
  }

  function render(root) { if (view === "run" && ticket) run(root); else if (view === "report" && current) report(root); else { view = "hub"; hub(root); } }
  return { render, startMonitor, checkAll, open, sites, monState, reset: () => { if (!running) view = "hub"; } };
})();
