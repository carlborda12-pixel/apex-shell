// Motores de análisis compartidos por el lab y la auditoría (portados del apk).
"use strict";
const Tls = {
  async check(host, port = 443) {
    const r = await Apex.ps("tls", [host, port]);
    if (!r || typeof r !== "object") throw new Error(typeof r === "string" ? r : "sin respuesta");
    const errs = String(r.errs || "None");
    r.trusted = !/ChainErrors|NotAvailable/i.test(errs);
    r.hostOk = !/NameMismatch/i.test(errs);
    r.chain = Array.isArray(r.chain) ? r.chain : r.chain ? [r.chain] : [];
    for (const c of r.chain) c.sans = Array.isArray(c.sans) ? c.sans : c.sans ? [c.sans] : [];
    return r;
  },
};

const Checks = (() => {
  const { http } = Apex;

  async function headers(input) {
    let u = input.trim(); if (!/^https?:\/\//.test(u)) u = "https://" + u;
    const host = new URL(u).host;
    const chain = [];
    let cur = u, res = await http(cur, { follow: false, max: 4096 });
    for (let i = 0; i < 6 && res.status >= 300 && res.status < 400 && res.h("location"); i++) {
      chain.push(`${res.status} → ${res.h("location")}`); cur = new URL(res.h("location"), cur).toString(); res = await http(cur, { follow: false, max: 4096 });
    }
    const get = n => (res.headers[n] || []).join(", ") || null;
    const items = []; let score = 0;
    let httpRedirect = false;
    try { const r = await http(`http://${host}/`, { follow: false, max: 1024 }); httpRedirect = r.status >= 300 && r.status < 400 && /^https/i.test(r.h("location") || ""); } catch { }
    const https = cur.startsWith("https");
    items.push({ name: "https", ok: https ? 0 : 3, value: https ? "sí" : "no", tip: "sin https todo viaja en texto plano" });
    items.push({ name: "http → https", ok: httpRedirect ? 0 : 2, value: httpRedirect ? "redirige" : "no redirige", tip: "quien entra por http no queda protegido" }); if (httpRedirect) score += 10;
    const hsts = get("strict-transport-security"), age = +((hsts || "").match(/max-age=(\d+)/) || [])[1] || 0;
    items.push({ name: "strict-transport-security", ok: !hsts ? 3 : age < 15552000 ? 2 : 0, value: hsts, tip: "obliga a usar https siempre (ideal: 6 meses o más)" }); if (hsts) score += age >= 15552000 ? 25 : 15;
    const csp = get("content-security-policy");
    items.push({ name: "content-security-policy", ok: !csp ? 3 : /unsafe-(inline|eval)/.test(csp) ? 2 : 0, value: csp && csp.slice(0, 200), tip: "frena ataques xss limitando de dónde se cargan scripts" }); if (csp) score += /unsafe-/.test(csp) ? 15 : 25;
    const xfo = get("x-frame-options"), fa = /frame-ancestors/.test(csp || "");
    items.push({ name: "x-frame-options", ok: xfo || fa ? 0 : 3, value: xfo || (fa ? "(por csp frame-ancestors)" : null), tip: "evita que metan tu sitio en un iframe (clickjacking)" }); if (xfo || fa) score += 15;
    const xcto = get("x-content-type-options");
    items.push({ name: "x-content-type-options", ok: /nosniff/i.test(xcto || "") ? 0 : 2, value: xcto, tip: "nosniff evita que el navegador adivine tipos de archivo" }); if (xcto) score += 10;
    const rp = get("referrer-policy"); items.push({ name: "referrer-policy", ok: rp ? 0 : 2, value: rp, tip: "controla qué url se filtra a otros sitios" }); if (rp) score += 10;
    const pp = get("permissions-policy"); items.push({ name: "permissions-policy", ok: pp ? 0 : 2, value: pp && pp.slice(0, 160), tip: "limita cámara, micrófono y ubicación" }); if (pp) score += 5;
    const server = get("server"), powered = get("x-powered-by"), leak = (server && /\d/.test(server)) || powered;
    items.push({ name: "server / x-powered-by", ok: leak ? 2 : 0, value: [server, powered].filter(Boolean).join(" · ") || null, tip: "mostrar versiones ayuda a buscar vulnerabilidades" }); if (leak) score -= 5;
    const cookies = res.headers["set-cookie"] || [];
    if (cookies.length) { const bad = cookies.filter(c => !/secure/i.test(c) || !/httponly/i.test(c) || !/samesite/i.test(c)).length;
      items.push({ name: "cookies", ok: bad ? 2 : 0, value: `${cookies.length} cookies · ${bad} sin secure/httponly/samesite`, tip: "las cookies de sesión deberían tener las tres banderas" }); if (bad) score -= 5; }
    if (!https) score = 0;
    score = Math.max(0, Math.min(100, score));
    const grade = score >= 85 ? "A" : score >= 70 ? "B" : score >= 55 ? "C" : score >= 40 ? "D" : score >= 25 ? "E" : "F";
    return { url: cur, status: res.status, grade, score, items, redirects: chain };
  }

  async function doh(name, type) {
    const r = await http(`https://cloudflare-dns.com/dns-query?name=${encodeURIComponent(name)}&type=${type}`, { headers: { Accept: "application/dns-json" } });
    const j = JSON.parse(r.text);
    const T = { 1: "A", 28: "AAAA", 5: "CNAME", 15: "MX", 2: "NS", 16: "TXT", 257: "CAA" };
    return { recs: (j.Answer || []).filter(a => T[a.type] === type).map(a => ({ type, data: String(a.data).replace(/^"|"$/g, "").replace(/" "/g, ""), ttl: a.TTL })), ad: !!j.AD };
  }

  async function dns(input) {
    const d = input.trim().toLowerCase().replace(/^https?:\/\//, "").split("/")[0].replace(/^www\./, "").replace(/\.$/, "");
    const types = ["A", "AAAA", "CNAME", "MX", "NS", "TXT", "CAA"];
    const res = await Promise.all([...types.map(t => doh(d, t).catch(() => ({ recs: [], ad: false }))), doh("_dmarc." + d, "TXT").catch(() => ({ recs: [] }))]);
    const records = res.slice(0, -1).flatMap(r => r.recs), dnssec = res.slice(0, -1).some(r => r.ad), dmarc = res[res.length - 1].recs;
    if (!records.length) throw new Error("el dominio no existe o no responde");
    const c = [];
    const spf = records.filter(r => r.type === "TXT" && r.data.startsWith("v=spf1"));
    if (!spf.length) c.push([3, `sin spf: cualquiera puede mandar mails haciéndose pasar por ${d}`]);
    else if (spf.length > 1) c.push([3, `hay ${spf.length} registros spf: debe haber uno solo`]);
    else if (/\+all/.test(spf[0].data)) c.push([3, "spf con +all: autoriza a todo internet"]);
    else if (/\?all/.test(spf[0].data)) c.push([2, "spf con ?all: no protege"]);
    else if (/~all/.test(spf[0].data)) c.push([2, "spf con ~all (suave): conviene -all"]);
    else if (/-all/.test(spf[0].data)) c.push([0, "spf estricto (-all)"]);
    const dm = dmarc.find(r => /^v=DMARC1/i.test(r.data)), pol = ((dm && dm.data.match(/p=(\w+)/)) || [])[1];
    if (!records.some(r => r.type === "MX")) c.push([0, "no recibe mail (sin mx)"]);
    c.push(!pol ? [3, "sin dmarc: los mails falsos no se rechazan"] : pol === "none" ? [2, "dmarc en modo none: solo monitorea"] : pol === "quarantine" ? [0, "dmarc en cuarentena"] : [0, "dmarc en reject (lo mejor)"]);
    if (dm) records.push({ type: "DMARC", data: dm.data, ttl: dm.ttl });
    c.push(records.some(r => r.type === "CAA") ? [0, "caa: limita qué autoridades emiten certificados"] : [2, "sin caa: cualquier autoridad puede emitir certificados"]);
    c.push(dnssec ? [0, "dnssec validado"] : [2, "sin dnssec"]);
    return { domain: d, records, checks: c };
  }

  function subnet(input) {
    const t = input.trim().replace(/\s/g, "");
    const toN = ip => { const p = ip.split(".").map(Number); if (p.length !== 4 || p.some(x => !(x >= 0 && x <= 255))) throw 0; return ((p[0] << 24) >>> 0) + (p[1] << 16) + (p[2] << 8) + p[3]; };
    const ip = n => [24, 16, 8, 0].map(s => (n >>> s) & 255).join(".");
    let [a, pre] = t.split("/"); pre = pre == null ? 24 : pre.includes(".") ? toN(pre).toString(2).split("1").length - 1 : +pre;
    if (!(pre >= 0 && pre <= 32)) throw 0;
    const n = toN(a), mask = pre === 0 ? 0 : (0xFFFFFFFF << (32 - pre)) >>> 0, net = (n & mask) >>> 0, bc = (net | (~mask >>> 0)) >>> 0;
    const hosts = pre >= 31 ? 2 ** (32 - pre) : Math.max(0, bc - net - 1), o = n >>> 24, o2 = (n >>> 16) & 255;
    const kind = o === 10 || (o === 172 && o2 >= 16 && o2 <= 31) || (o === 192 && o2 === 168) ? "privada (rfc 1918)" : o === 127 ? "loopback" : o === 100 && o2 >= 64 && o2 <= 127 ? "cgnat (de tu proveedor)" : o === 169 && o2 === 254 ? "link-local (sin dhcp)" : "pública";
    return [["dirección", `${ip(n)}/${pre}`], ["máscara", ip(mask)], ["wildcard", ip(~mask >>> 0)], ["red", ip(net)], ["broadcast", ip(bc)],
      ["primer host", ip(pre >= 31 ? net : net + 1)], ["último host", ip(pre >= 31 ? bc : bc - 1)], ["hosts usables", hosts.toLocaleString("es-AR")],
      ["clase", o < 128 ? "a" : o < 192 ? "b" : o < 224 ? "c" : o < 240 ? "d (multicast)" : "e"], ["tipo", kind], ["binario", [24, 16, 8, 0].map(s => ((n >>> s) & 255).toString(2).padStart(8, "0")).join(".")]];
  }

  /** puerto: [servicio, riesgo 0-3, nota] */
  const PORTS = { 21: ["ftp", 2, "sin cifrar"], 22: ["ssh", 0, ""], 23: ["telnet", 3, "manda todo sin cifrar"], 25: ["smtp", 0, ""], 53: ["dns", 0, ""], 80: ["http", 0, "web sin cifrar"],
    110: ["pop3", 1, ""], 135: ["msrpc", 2, "rpc de windows expuesto"], 139: ["netbios", 2, ""], 143: ["imap", 1, ""], 443: ["https", 0, ""], 445: ["smb", 2, "blanco de ransomware"],
    554: ["rtsp", 1, "cámara: revisá la clave"], 1433: ["mssql", 2, ""], 1883: ["mqtt", 2, "sin cifrar"], 1900: ["upnp", 1, ""], 2049: ["nfs", 2, ""], 3000: ["dev web", 1, ""],
    3306: ["mysql", 2, ""], 3389: ["rdp", 2, "escritorio remoto expuesto"], 5000: ["upnp / dev", 1, ""], 5432: ["postgres", 2, ""], 5555: ["adb", 3, "control total de un android"],
    5900: ["vnc", 2, "revisá que tenga clave"], 5985: ["winrm", 2, ""], 6379: ["redis", 3, "suele no tener clave"], 7547: ["tr-069", 2, "gestión remota del router"], 8000: ["http alt", 0, ""],
    8008: ["chromecast", 0, ""], 8080: ["http proxy", 1, ""], 8443: ["https alt", 0, ""], 8888: ["http alt", 0, ""], 9000: ["web admin", 1, ""], 9100: ["impresora", 1, ""],
    9200: ["elasticsearch", 3, "expone datos sin login"], 11211: ["memcached", 3, ""], 27017: ["mongodb", 3, "suele no tener clave"], 37777: ["dvr dahua", 2, "cámaras"], 49152: ["upnp", 1, ""], 62078: ["iphone sync", 0, ""] };

  async function dnsCheck() {
    const sites = ["google.com", "mercadopago.com.ar", "mercadolibre.com.ar", "bna.com.ar", "bancogalicia.com", "whatsapp.com", "facebook.com", "github.com"];
    const fake = `apex-${Date.now().toString(36)}-no-existe.com`;
    const sys = await Apex.ps("resolve", [[fake, ...sites].join(",")]);
    const ans = sys.answers || {}, c = [];
    const servers = (Array.isArray(sys.servers) ? sys.servers : [sys.servers]).filter(Boolean).map(ip => ip + ({ "8.8.8.8": " (google)", "8.8.4.4": " (google)", "1.1.1.1": " (cloudflare)", "1.0.0.1": " (cloudflare)", "9.9.9.9": " (quad9)" }[ip] || (Apex.isPrivateIp(ip) ? " (tu router)" : "")));
    const fk = [].concat(ans[fake] || []);
    c.push(fk.length ? [3, "la red responde dominios que no existen: te redirige (publicidad o portal cautivo)"] : [0, "los dominios inexistentes fallan como deben"]);
    let bad = 0, diff = 0;
    for (const d of sites) {
      const s = [].concat(ans[d] || []);
      if (!s.length) { c.push([2, d + " no resuelve en esta red"]); continue; }
      if (s.some(Apex.isPrivateIp)) { bad++; c.push([3, `${d} apunta a una ip privada (${s[0]}): posible sitio falso`]); continue; }
      const r = await doh(d, "A").catch(() => ({ recs: [] }));
      const safe = r.recs.map(x => x.data);
      const pre = ip => ip.split(".").slice(0, 2).join(".");
      if (safe.length && !s.some(x => safe.some(y => pre(x) === pre(y)))) diff++;
    }
    if (!bad) c.push([0, `${sites.length} sitios importantes apuntan a ips públicas`]);
    c.push(diff ? [diff >= 4 ? 2 : 1, `${diff} sitios resuelven distinto que el dns seguro (normal con cdn; sospechoso si son muchos)`] : [0, "las respuestas coinciden con el dns seguro"]);
    return { servers, checks: c };
  }

  async function kev(force) {
    let c = await Apex.store.get("kev", null);
    if (force || !c || Date.now() - c.at > 12 * 3600000) {
      try {
        const r = await http("https://www.cisa.gov/sites/default/files/feeds/known_exploited_vulnerabilities.json", { max: 8 * 1024 * 1024, timeout: 30 });
        const j = JSON.parse(r.text);
        c = { at: Date.now(), count: j.vulnerabilities.length, vulnerabilities: j.vulnerabilities.map(v => ({ cveID: v.cveID, vendorProject: v.vendorProject, product: v.product, vulnerabilityName: v.vulnerabilityName, dateAdded: v.dateAdded, knownRansomwareCampaignUse: v.knownRansomwareCampaignUse })) };
        c.vulnerabilities.sort((a, b) => b.dateAdded.localeCompare(a.dateAdded));
        await Apex.store.set("kev", c);
      } catch (e) { if (!c) throw e; }
    }
    return c;
  }

  const QUIZ = [
    { ch: "sms", from: "+54 9 11 5xxx-xxxx", body: "Mercado Pago: detectamos un ingreso desde un dispositivo nuevo. Si no fuiste vos, bloqueá tu cuenta en mercadopago-seguridad.com/bloqueo", scam: true, why: "el dominio no es mercadopago.com.ar: le agregaron \"-seguridad\". Mercado Pago avisa dentro de la app." },
    { ch: "whatsapp", from: "Contacto: Mamá", body: "Hola, cambié de número, agendame este. ¿Me podés transferir 85.000 que mañana te los devuelvo? Es urgente", scam: true, why: "número nuevo + urgencia + pedido de plata: llamá al número viejo antes de transferir." },
    { ch: "email", from: "no-reply@accounts.google.com", body: "Alerta de seguridad: se inició sesión en tu cuenta desde un Samsung Galaxy nuevo. Si fuiste vos, no hace falta que hagas nada.", scam: false, why: "remitente y link son de google.com reales y no pide datos. Igual conviene entrar escribiendo la dirección vos." },
    { ch: "sms", from: "Correo Argentino", body: "Su paquete está retenido por falta de pago de $1.250. Abone en correoargentino-envios.online antes de 24 hs", scam: true, why: "dominio .online falso, monto chico para que pagues con tarjeta y plazo urgente." },
    { ch: "whatsapp", from: "+54 9 376 4xx-xxxx", body: "Hola! Te mandé un código de 6 dígitos por error, ¿me lo pasás?", scam: true, why: "es el robo de whatsapp más común: ese código es el de TU cuenta." },
    { ch: "email", from: "ARCA <notificaciones@arca-gob.com>", body: "Tiene una deuda pendiente. Descargue el comprobante adjunto (Comprobante_Deuda.zip) para regularizar", scam: true, why: "el dominio no es .gob.ar, el adjunto es un .zip y genera miedo con una deuda." },
    { ch: "llamada", from: "\"Soporte de Microsoft\"", body: "Detectamos un virus en su computadora. Instale AnyDesk y páseme el código para que lo eliminemos", scam: true, why: "microsoft nunca llama. con anydesk toman control de tu pc y de tu home banking." },
    { ch: "sms", from: "ANSES", body: "ANSES: Te corresponde un bono de $70.000. Validá tu CBU en anses-bono.com.ar/validar", scam: true, why: "anses no pide la clave por links. el dominio no es anses.gob.ar." },
    { ch: "email", from: "GitHub <noreply@github.com>", body: "[GitHub] A third-party OAuth application has been added to your account. Review at github.com/settings/applications", scam: false, why: "remitente real, link a github.com y no pide datos." },
    { ch: "instagram", from: "@soporte.meta.verificado", body: "Tu cuenta infringe derechos de autor y será eliminada en 24 hs. Apelá acá: meta-appeal-center.com", scam: true, why: "meta no escribe por mensaje directo y el dominio no es de meta." },
    { ch: "pop-up", from: "Navegador", body: "¡ALERTA! Su PC está infectada. Llame ya al 0800-xxx-xxxx para soporte de Windows", scam: true, why: "una página web no puede detectar virus: es una estafa de soporte técnico. cerrá la pestaña." },
    { ch: "email", from: "Netflix <info@mailer.netflix.com>", body: "Tu pago no se pudo procesar. Actualizá tu forma de pago en netflix.com/YourAccount", scam: false, why: "subdominio y link reales de netflix. igual, lo más seguro es entrar a la app." },
  ];

  const CHEATS = [
    ["puertos comunes", [["21 · 22 · 23", "ftp · ssh · telnet (sin cifrar)"], ["25 · 53 · 80 · 443", "smtp · dns · http · https"], ["135 · 139 · 445", "rpc · netbios · smb (windows)"], ["3306 · 5432 · 1433", "mysql · postgres · sql server"], ["3389 · 5900", "escritorio remoto · vnc"], ["6379 · 9200 · 27017", "redis · elasticsearch · mongodb"]]],
    ["owasp top 10 (2021)", [["A01", "control de acceso roto"], ["A02", "fallas criptográficas"], ["A03", "inyección (sql, comandos, xss)"], ["A04", "diseño inseguro"], ["A05", "mala configuración"], ["A06", "componentes desactualizados"], ["A07", "fallas de autenticación"], ["A08", "integridad de software y datos"], ["A09", "falta de logs y monitoreo"], ["A10", "ssrf"]]],
    ["windows para seguridad", [["netstat -ano", "conexiones y pid de cada una"], ["Get-NetTCPConnection -State Listen", "puertos escuchando (powershell)"], ["Get-MpComputerStatus", "estado de defender"], ["Get-AuthenticodeSignature archivo.exe", "firma digital"], ["Get-FileHash archivo -Algorithm SHA256", "hash de un archivo"], ["schtasks /query /fo LIST /v", "tareas programadas"], ["certmgr.msc", "certificados del usuario"], ["wevtutil qe Security /c:20 /f:text", "últimos eventos de seguridad"]]],
    ["nmap (en tu red o con permiso)", [["nmap -sn 192.168.1.0/24", "equipos vivos"], ["nmap -sV ip", "versiones de servicios"], ["nmap -sC -sV ip", "scripts + versiones"], ["nmap -p- ip", "los 65535 puertos"], ["nmap --script vuln ip", "vulnerabilidades conocidas"]]],
  ];

  return { headers, dns, doh, subnet, PORTS, dnsCheck, kev, QUIZ, CHEATS };
})();
