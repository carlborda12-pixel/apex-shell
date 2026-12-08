// Lab: herramientas para estudiar y auditar (todo defensivo).
"use strict";
const Lab = (() => {
  const { h, icon, ring, note, kv, label, btn, head, loading, col, http, ps, copy } = Apex;
  const field = (ph, v = "", multi = false) => multi ? h("textarea", { class: "field", placeholder: ph }, v) : h("input", { class: "field", placeholder: ph, value: v, spellcheck: "false" });
  const out = () => h("div", { style: "margin-top:14px" });
  const busy = (o, m) => o.replaceChildren(loading(m));
  const fail = (o, e) => o.replaceChildren(note(3, String(e.message || e).slice(0, 200)));

  const TOOLS = [
    ["dec", "code", "decodificador", "base64 · hex · url · jwt"], ["hash", "file", "hashes", "texto y archivos"],
    ["exe", "bug", "analizar ejecutable", "firma, hash y virustotal"], ["tls", "lock", "certificados", "tls de un sitio"],
    ["headers", "shield", "cabeceras http", "nota de la a a la f"], ["dns", "globe", "dns y mail", "spf · dmarc · caa"],
    ["whois", "search", "whois", "quién registró un dominio"], ["subnet", "list", "subredes", "calculadora ipv4"],
    ["ports", "radar", "puertos", "un equipo de tu red"], ["ping", "radar", "ping", "latencia y pérdida"],
    ["trace", "radar", "traceroute", "ruta hasta un sitio"], ["speed", "power", "velocidad", "bajada · subida · ping"],
    ["dnschk", "warn", "¿dns manipulado?", "redes que te engañan"], ["kev", "bug", "vulnerabilidades", "explotadas · cisa kev"],
    ["quiz", "eye", "quiz phishing", "entrená el ojo"], ["cheats", "list", "machetes", "puertos · owasp · nmap"],
  ];
  let tool = null;

  function render(root) {
    if (tool) return renderTool(root);
    root.replaceChildren(head("laboratorio", "研究室"), h("div", { class: "s", style: "margin:-8px 0 14px" }, "herramientas para estudiar y auditar · todo defensivo"),
      h("div", { class: "grid" }, TOOLS.map(([id, ic, name, sub]) => h("div", { class: "card click row", onclick: () => { tool = id; renderTool(root); } },
        h("div", { class: "ico", style: `color:${Apex.P.primary}` }, icon(ic === "code" ? "list" : ic)), h("div", { class: "grow" }, h("div", { class: "t" }, name), h("div", { class: "s" }, sub))))));
  }

  function shell(root, title) {
    const body = h("div");
    root.replaceChildren(h("div", { class: "head" }, h("button", { class: "act", onclick: () => { tool = null; render(root); } }, "‹ lab"), h("h1", null, title)), body);
    return body;
  }

  const views = {
    // ------------------------------------------------ decodificador
    dec(b) {
      const f = field("pegá texto, base64, hex, una url o un jwt", "", true), o = out();
      const show = (t, ok = true) => o.replaceChildren(h("div", { class: "card" }, h("div", { class: "row" }, h("div", { class: "grow label", style: "margin:0" }, ok ? "resultado" : "error"), btn("copiar", "", () => copy(t))), h("pre", { class: "mono sel", style: `white-space:pre-wrap;word-break:break-all;margin:8px 0 0;color:${ok ? "var(--text)" : "var(--danger)"}` }, t)));
      const b64d = t => { const c = t.trim().replace(/\s/g, "").replace(/-/g, "+").replace(/_/g, "/"); const bin = atob(c.padEnd(Math.ceil(c.length / 4) * 4, "=")); return new TextDecoder().decode(Uint8Array.from(bin, x => x.charCodeAt(0))); };
      const ops = [
        ["base64 →", () => { try { show(b64d(f.value)); } catch { show("no es base64 válido", false); } }],
        ["→ base64", () => show(btoa(String.fromCharCode(...new TextEncoder().encode(f.value))))],
        ["hex →", () => { const c = f.value.replace(/0x/g, "").replace(/[^0-9a-f]/gi, ""); c.length % 2 ? show("hex inválido", false) : show(new TextDecoder().decode(Uint8Array.from(c.match(/../g) || [], x => parseInt(x, 16)))); }],
        ["→ hex", () => show([...new TextEncoder().encode(f.value)].map(x => x.toString(16).padStart(2, "0")).join(" "))],
        ["url →", () => { try { show(decodeURIComponent(f.value)); } catch { show("codificación inválida", false); } }],
        ["→ url", () => show(encodeURIComponent(f.value))],
      ];
      const jwt = () => {
        const p = f.value.trim().replace(/^Bearer\s+/i, "").split(".");
        try {
          const hd = JSON.parse(b64d(p[0])), pl = JSON.parse(b64d(p[1])), now = Date.now() / 1000, n = [];
          if (/^none$/i.test(hd.alg)) n.push([3, "alg \"none\": sin firma, cualquiera puede falsificarlo"]); else n.push([0, "firma " + hd.alg]);
          if (!p[2]) n.push([3, "no trae firma"]);
          if (pl.exp) n.push(pl.exp < now ? [2, "vencido el " + new Date(pl.exp * 1000).toLocaleString("es-AR")] : [0, "vence el " + new Date(pl.exp * 1000).toLocaleString("es-AR")]); else n.push([2, "no tiene vencimiento (exp)"]);
          for (const k of ["password", "pass", "secret", "pwd"]) if (k in pl) n.push([3, `el payload trae "${k}": los jwt no están cifrados`]);
          o.replaceChildren(h("div", { class: "card" }, n.map(([l, t]) => note(l, t))), h("div", { class: "grid2", style: "margin-top:10px" },
            h("div", { class: "card" }, h("div", { class: "label", style: "margin-top:0" }, "header"), h("pre", { class: "mono sel", style: "margin:0;white-space:pre-wrap" }, JSON.stringify(hd, null, 2))),
            h("div", { class: "card" }, h("div", { class: "label", style: "margin-top:0" }, "payload"), h("pre", { class: "mono sel", style: "margin:0;white-space:pre-wrap" }, JSON.stringify(pl, null, 2)))));
        } catch { show("no es un jwt válido (header.payload.firma)", false); }
      };
      b.append(f, h("div", { class: "btns", style: "margin-top:10px" }, ops.map(([t, fn]) => btn(t, "t", fn)), btn("jwt", "p", jwt)), o);
    },

    // ------------------------------------------------ hashes
    hash(b) {
      const f = field("texto a hashear", "", true), o = out(), file = h("input", { type: "file", style: "display:none" });
      const algs = [["SHA-1", "sha-1"], ["SHA-256", "sha-256"], ["SHA-512", "sha-512"]];
      const hex = buf => [...new Uint8Array(buf)].map(x => x.toString(16).padStart(2, "0")).join("");
      async function run(bytes, title) {
        const rows = [["md5", md5(bytes)]];
        for (const [a, n] of algs) rows.push([n, hex(await crypto.subtle.digest(a, bytes))]);
        o.replaceChildren(h("div", { class: "card" }, title ? h("div", { class: "t", style: "margin-bottom:8px" }, title) : null, kv(rows)));
      }
      file.onchange = async () => { const fl = file.files[0]; if (!fl) return; busy(o, "calculando…"); run(new Uint8Array(await fl.arrayBuffer()), `${fl.name} · ${Apex.fmtBytes(fl.size)}`); };
      const id = field("pegá un hash para identificar o comparar"), id2 = field("otro hash (opcional)"), r2 = out();
      const ident = t => /^\$2[aby]\$/.test(t) ? "bcrypt" : t.startsWith("$argon2") ? "argon2" : /^[0-9a-f]+$/i.test(t) ? ({ 32: "md5 o ntlm", 40: "sha-1", 64: "sha-256", 96: "sha-384", 128: "sha-512" }[t.length] || null) : null;
      b.append(f, h("div", { class: "btns", style: "margin-top:10px" }, btn("hashear texto", "p", () => run(new TextEncoder().encode(f.value))), btn("elegir archivo", "t", () => file.click())), file, o,
        label("identificar o comparar"), id, h("div", { style: "height:8px" }), id2,
        h("div", { class: "btns", style: "margin-top:10px" }, btn("analizar", "t", () => { const a = id.value.trim(), c = id2.value.trim(); const k = ident(a); r2.replaceChildren(note(k ? 0 : 2, k ? "parece " + k : "formato no reconocido"), c ? (a.toLowerCase() === c.toLowerCase() ? note(0, "coinciden: es el mismo contenido") : note(3, "no coinciden")) : null, k && /md5|sha-1/.test(k) ? note(2, "md5 y sha-1 están rotos para firmas: usá sha-256") : null); })), r2);
    },

    // ------------------------------------------------ ejecutable
    exe(b) {
      const o = out();
      b.append(h("div", { class: "card center" }, h("div", { class: "t" }, "revisá un .exe, .msi o .dll antes de abrirlo"), h("div", { class: "s" }, "firma digital, quién lo publica, hashes y link a virustotal (sin subir el archivo)"),
        h("div", { class: "btns c", style: "margin-top:12px" }, btn("elegir archivo", "p", async () => {
          const p = await Apex.invoke("pick_file").catch(() => null); if (!p) return;
          busy(o, "leyendo el archivo…");
          try {
            const r = await ps("fileinfo", [p]);
            const lvl = r.status === "Valid" ? 0 : r.status === "NotSigned" ? 2 : 3;
            o.replaceChildren(h("div", { class: "card" + (lvl >= 3 ? " bad" : lvl === 2 ? " warn" : " ok") },
              note(lvl, r.status === "Valid" ? `firmado por ${r.signer}` : r.status === "NotSigned" ? "sin firma digital: no se puede saber quién lo hizo" : `firma inválida (${r.status}): puede estar modificado`),
              Apex.daysSince(r.created) < 3 ? note(1, "archivo creado hace menos de 3 días") : null,
              h("div", { style: "height:10px" }),
              kv([["archivo", r.name], ["tamaño", Apex.fmtBytes(r.size)], ["empresa", r.company || "—"], ["producto", r.product || "—"], ["descripción", r.desc || "—"], ["versión", r.version || "—"], ["sha-256", r.sha256], ["md5", r.md5], ["ruta", r.path]]),
              h("div", { class: "btns", style: "margin-top:12px" }, btn("buscar en virustotal", "t", () => Apex.openUri("https://www.virustotal.com/gui/file/" + r.sha256)), btn("copiar sha-256", "", () => copy(r.sha256)))));
          } catch (e) { fail(o, e); }
        }))), o);
    },

    // ------------------------------------------------ tls
    tls(b) {
      const f = field("dominio, ej: apextech.com.ar"), o = out();
      const go = async () => {
        const host = f.value.trim().replace(/^https?:\/\//, "").split("/")[0]; if (!host) return;
        busy(o, "conectando…");
        try { o.replaceChildren(tlsView(await Tls.check(host))); } catch (e) { fail(o, e); }
      };
      f.onkeydown = e => e.key === "Enter" && go();
      b.append(f, h("div", { class: "btns", style: "margin-top:10px" }, btn("revisar", "p", go)), o);
    },

    // ------------------------------------------------ cabeceras
    headers(b) {
      const f = field("sitio, ej: apextech.com.ar"), o = out();
      const go = async () => {
        if (!f.value.trim()) return; busy(o, "pidiendo el sitio…");
        try {
          const r = await Checks.headers(f.value.trim());
          const c = r.grade === "A" ? Apex.P.primary : /[BC]/.test(r.grade) ? Apex.P.accent : Apex.P.danger;
          o.replaceChildren(h("div", { class: "card row", style: "gap:20px" }, ring(r.score / 100, c, r.grade, r.score + "/100", 120), h("div", { class: "grow" }, h("div", { class: "t sel" }, r.url), r.redirects.map(x => h("div", { class: "s" }, x)))),
            h("div", { class: "grid2", style: "margin-top:10px" }, r.items.map(it => h("div", { class: "card" + (it.ok === 3 ? " bad" : it.ok === 2 ? " warn" : "") }, note(it.ok, it.name), h("div", { class: "s sel", style: "margin-left:24px" }, it.value || "falta"), h("div", { class: "s", style: "margin-left:24px" }, it.tip)))));
        } catch (e) { fail(o, e); }
      };
      f.onkeydown = e => e.key === "Enter" && go();
      b.append(f, h("div", { class: "btns", style: "margin-top:10px" }, btn("analizar", "p", go)), o);
    },

    // ------------------------------------------------ dns
    dns(b) {
      const f = field("dominio, ej: apextech.com.ar"), o = out();
      const go = async () => {
        if (!f.value.trim()) return; busy(o, "consultando dns…");
        try {
          const r = await Checks.dns(f.value.trim());
          o.replaceChildren(h("div", { class: "card" }, h("div", { class: "label", style: "margin-top:0" }, "análisis"), r.checks.map(([l, t]) => note(l, t))),
            ...["A", "AAAA", "CNAME", "MX", "NS", "TXT", "DMARC", "CAA"].map(t => { const rs = r.records.filter(x => x.type === t); return rs.length ? h("div", null, label(t.toLowerCase() + " · " + rs.length), h("div", { class: "card" }, kv(rs.map(x => ["ttl " + x.ttl, x.data])))) : null; }),
            h("div", { class: "s center", style: "margin-top:10px" }, "consulta por dns sobre https (cloudflare)"));
        } catch (e) { fail(o, e); }
      };
      f.onkeydown = e => e.key === "Enter" && go();
      b.append(f, h("div", { class: "btns", style: "margin-top:10px" }, btn("consultar", "p", go)), o);
    },

    // ------------------------------------------------ whois
    whois(b) {
      const f = field("dominio o ip"), o = out();
      const go = async () => {
        const q = f.value.trim().toLowerCase().replace(/^https?:\/\//, "").split("/")[0]; if (!q) return;
        busy(o, "consultando rdap…");
        try {
          const ip = /^[\d.]+$|:/.test(q);
          let r = await http(`https://rdap.org/${ip ? "ip" : "domain"}/${q}`, { headers: { Accept: "application/rdap+json" } });
          if (r.status !== 200 && q.endsWith(".ar")) r = await http(`https://rdap.nic.ar/domain/${q}`);
          if (r.status !== 200) throw new Error("sin datos para " + q);
          const j = JSON.parse(r.text), rows = [];
          if (ip) { rows.push(["red", j.name || "?"], ["rango", `${j.startAddress} – ${j.endAddress}`]); if (j.country) rows.push(["país", j.country]); }
          else { rows.push(["dominio", (j.ldhName || q).toLowerCase()]); if (j.status) rows.push(["estado", j.status.join(", ")]); }
          let reg = null;
          for (const e of j.events || []) { const k = { registration: "registrado", expiration: "vence", "last changed": "modificado" }[e.eventAction]; if (k) { rows.push([k, (e.eventDate || "").slice(0, 10)]); if (k === "registrado") reg = e.eventDate; } }
          for (const e of j.entities || []) { const fn = (e.vcardArray?.[1] || []).find(v => v[0] === "fn"); if (fn && (e.roles || []).some(r => ["registrar", "registrant"].includes(r) || ip)) rows.push([e.roles.includes("registrar") ? "registrador" : e.roles[0], fn[3]]); }
          if (j.nameservers) rows.push(["servidores dns", j.nameservers.map(n => (n.ldhName || "").toLowerCase()).join("\n")]);
          const days = reg ? Apex.daysSince(reg) : -1;
          o.replaceChildren(h("div", { class: "card" }, kv(rows)), days >= 0 && days < 60 ? h("div", { class: "card bad", style: "margin-top:10px" }, note(3, `dominio registrado hace ${days} días: típico de sitios de phishing`)) : null);
        } catch (e) { fail(o, e); }
      };
      f.onkeydown = e => e.key === "Enter" && go();
      b.append(f, h("div", { class: "btns", style: "margin-top:10px" }, btn("consultar", "p", go)), o);
    },

    // ------------------------------------------------ subredes
    subnet(b) {
      const f = field("ej: 192.168.1.10/24 o 10.0.0.1/255.0.0.0", "192.168.1.10/24"), o = out();
      const go = () => { try { o.replaceChildren(h("div", { class: "card" }, kv(Checks.subnet(f.value)))); } catch { o.replaceChildren(note(3, "formato inválido: usá ip/prefijo")); } };
      f.oninput = go;
      b.append(f, o); go();
    },

    // ------------------------------------------------ puertos
    ports(b) {
      const f = field("ip de tu red, ej: 192.168.1.1", "192.168.1.1"), o = out();
      b.append(f, h("div", { class: "s", style: "margin-top:6px" }, "solo direcciones privadas: es para auditar tus equipos (router, cámaras, otras pcs)"),
        h("div", { class: "btns", style: "margin-top:10px" }, btn(`escanear ${Object.keys(Checks.PORTS).length} puertos`, "p", async () => {
          const ip = f.value.trim();
          if (!Apex.isPrivateIp(ip)) { Apex.flash("solo ips privadas de tu red", true); return; }
          busy(o, "escaneando " + ip + "…");
          try {
            const open = await ps("ports", [ip, Object.keys(Checks.PORTS).join(",")]);
            const list = (Array.isArray(open) ? open : open != null ? [open] : []).sort((a, c) => a - c);
            o.replaceChildren(list.length ? h("div", { class: "grid2" }, list.map(p => { const [svc, lvl, n] = Checks.PORTS[p] || ["?", 0, ""]; return h("div", { class: "card" + (lvl >= 3 ? " bad" : lvl === 2 ? " warn" : "") }, h("div", { class: "row" }, h("div", { class: "grow" }, h("div", { class: "t" }, `${p} · ${svc}`), h("div", { class: "s" }, n || "abierto")), lvl >= 3 ? h("span", { class: "tag c-bad" }, "riesgo") : null)); }))
              : h("div", { class: "empty" }, "ningún puerto de la lista abierto (o el equipo no existe)"));
          } catch (e) { fail(o, e); }
        })), o);
    },

    // ------------------------------------------------ ping
    ping(b) {
      const f = field("dominio o ip", "8.8.8.8"), o = out();
      b.append(f, h("div", { class: "btns", style: "margin-top:10px" }, btn("hacer ping", "p", async () => {
        busy(o, "midiendo…");
        try {
          const r = await ps("ping", [f.value.trim()]); const l = Array.isArray(r) ? r : r ? [r] : [];
          const ok = l.filter(x => x.ip), ms = ok.map(x => x.ms);
          o.replaceChildren(h("div", { class: "card" }, kv([["respuestas", `${ok.length} de 4${ok.length < 4 ? " · " + (4 - ok.length) * 25 + "% perdido" : ""}`, ok.length < 4 ? Apex.P.accent : null], ["ip", ok[0]?.ip || "—"],
            ["latencia", ms.length ? `mín ${Math.min(...ms)} · prom ${Math.round(ms.reduce((a, c) => a + c, 0) / ms.length)} · máx ${Math.max(...ms)} ms` : "sin respuesta"]])),
            h("div", { class: "s center", style: "margin-top:8px" }, "menos de 30 ms es excelente · más de 150 ms se nota en videollamadas"));
        } catch (e) { fail(o, e); }
      })), o);
    },

    // ------------------------------------------------ traceroute
    trace(b) {
      const f = field("dominio o ip", "google.com"), o = out();
      b.append(f, h("div", { class: "btns", style: "margin-top:10px" }, btn("trazar ruta", "p", async () => {
        busy(o, "trazando (puede tardar 30 s)…");
        try {
          const lines = await ps("trace", [f.value.trim()]);
          const hops = (Array.isArray(lines) ? lines : []).map(l => l.match(/^\s*(\d+)\s+(.*)$/)).filter(Boolean).map(m => {
            const ms = [...m[2].matchAll(/<?(\d+)\s*ms/g)].map(x => +x[1]); const ip = (m[2].match(/(\d+\.\d+\.\d+\.\d+)\s*$/) || [])[1];
            return { n: +m[1], ms, ip };
          });
          await Geo.load();
          o.replaceChildren(h("div", { class: "card" }, h("table", { class: "table" }, h("tr", null, h("th", null, "#"), h("th", null, "ip"), h("th", null, "país"), h("th", null, "ms")),
            hops.map(x => h("tr", null, h("td", { class: "mono" }, x.n), h("td", { class: "mono sel" }, x.ip || "*"), h("td", null, x.ip ? (Apex.isPrivateIp(x.ip) ? "red local" : World.flag(Geo.country(x.ip)) + " " + World.name(Geo.country(x.ip))) : ""), h("td", { class: "mono" }, x.ms.length ? Math.min(...x.ms) : "*"))))),
            h("div", { class: "s center", style: "margin-top:8px" }, "cada fila es un router por el que pasan tus datos · los * no responden (normal)"));
        } catch (e) { fail(o, e); }
      })), o);
    },

    // ------------------------------------------------ velocidad
    speed(b) {
      const o = out(), r = h("div", { class: "center" });
      b.append(h("div", { class: "card center" }, r, h("div", { class: "btns c", style: "margin-top:10px" }, btn("medir", "p", async () => {
        r.replaceChildren(loading("midiendo latencia…"));
        try {
          const lat = await Apex.invoke("latency", { n: 6 }); const l = lat.slice(1).sort((a, c) => a - c);
          r.replaceChildren(loading("midiendo bajada…"));
          const d = await Apex.invoke("speed_down", { bytes: 50000000 }); const down = d.bytes * 8 / d.secs / 1e6;
          r.replaceChildren(loading("midiendo subida…"));
          const u = await Apex.invoke("speed_up", { bytes: 10000000 }); const up = u.bytes * 8 / u.secs / 1e6;
          r.replaceChildren(ring(Math.min(1, down / 500), Apex.P.primary, down.toFixed(0), "mbps bajada", 150, 11));
          o.replaceChildren(h("div", { class: "card" }, kv([["bajada", down.toFixed(1) + " mbps"], ["subida", up.toFixed(1) + " mbps"], ["latencia", l[0] + " ms"], ["variación", (l[l.length - 1] - l[0]) + " ms"], ["datos usados", Apex.fmtBytes(d.bytes + u.bytes)]])));
        } catch (e) { r.replaceChildren(); fail(o, e); }
      })), h("div", { class: "s", style: "margin-top:8px" }, "mide contra cloudflare")), o);
    },

    // ------------------------------------------------ dns manipulado
    dnschk(b) {
      const o = out();
      b.append(h("div", { class: "card center" }, h("div", { class: "t" }, "¿la red te redirige a sitios falsos?"), h("div", { class: "s" }, "compara el dns de esta red con un dns seguro (dns sobre https)"),
        h("div", { class: "btns c", style: "margin-top:12px" }, btn("revisar esta red", "p", async () => {
          busy(o, "comparando respuestas…");
          try { const r = await Checks.dnsCheck(); const worst = Math.max(...r.checks.map(c => c[0]));
            o.replaceChildren(h("div", { class: "card" + (worst >= 3 ? " bad" : "") }, h("div", { style: `font-size:20px;color:${col(worst)};margin-bottom:8px` }, worst >= 3 ? "red sospechosa" : worst === 2 ? "revisar" : "dns confiable"), kv([["dns en uso", r.servers.join("\n") || "?"]]), h("div", { style: "height:8px" }), r.checks.map(([l, t]) => note(l, t))));
          } catch (e) { fail(o, e); }
        }))), o);
    },

    // ------------------------------------------------ vulnerabilidades
    async kev(b) {
      const o = out(); let filter = "mias";
      const chips = h("div", { class: "btns" });
      b.append(h("div", { class: "s" }, "catálogo de cisa (ee.uu.) de fallas que ya se usan en ataques reales, cruzado con los programas de tu pc"), chips, o);
      busy(o, "cargando el catálogo…");
      let data;
      try { data = await Checks.kev(false); } catch (e) { return fail(o, e); }
      const progs = (Shield.data()?.programs || []).map(p => p.n.toLowerCase());
      const match = v => { const pr = v.product.toLowerCase(), ve = v.vendorProject.toLowerCase();
        if (ve === "microsoft" && /windows|win32k|smb|kernel|defender|edge|office|outlook|exchange/.test(pr)) return "afecta a windows/microsoft: mantené windows update al día";
        if (pr.length >= 4) { const p = progs.find(x => x.includes(pr) || (ve.length > 3 && x.includes(ve) && x.includes(pr.split(" ")[0]))); if (p) return "tenés instalado: " + p; }
        return null; };
      const paint = () => {
        chips.replaceChildren(...[["mias", "te afectan"], ["nuevas", "últimas"], ["ransom", "ransomware"]].map(([k, l]) => h("button", { class: "chip" + (filter === k ? " on" : ""), onclick: () => { filter = k; paint(); } }, l)));
        const all = data.vulnerabilities.map(v => ({ ...v, m: match(v) }));
        const list = (filter === "mias" ? all.filter(v => v.m) : filter === "ransom" ? all.filter(v => v.knownRansomwareCampaignUse === "Known") : all).slice(0, 50);
        o.replaceChildren(h("div", { class: "s" }, `${data.vulnerabilities.length} vulnerabilidades en el catálogo${progs.length ? "" : " · abrí el escudo una vez para cruzarlas con tus programas"}`),
          list.length ? h("div", { class: "grid2", style: "margin-top:8px" }, list.map(v => h("div", { class: "card click" + (v.m ? " warn" : ""), onclick: () => Apex.openUri("https://nvd.nist.gov/vuln/detail/" + v.cveID) },
            h("div", { class: "row" }, h("div", { class: "grow mono c-ok" }, v.cveID), v.knownRansomwareCampaignUse === "Known" ? h("span", { class: "tag c-bad" }, "ransomware") : null, h("span", { class: "s" }, v.dateAdded)),
            h("div", { class: "t", style: "margin-top:6px" }, `${v.vendorProject} · ${v.product}`), h("div", { class: "s" }, v.vulnerabilityName), v.m ? h("div", { class: "s c-warn" }, "→ " + v.m) : null)))
            : h("div", { class: "empty" }, filter === "mias" ? "ninguna coincide con tus programas" : "sin resultados"));
      };
      paint();
    },

    // ------------------------------------------------ quiz
    quiz(b) {
      const Q = Checks.QUIZ; let order = Q.map((_, i) => i).sort(() => Math.random() - 0.5), i = 0, score = 0;
      const box = h("div"); b.append(box);
      const paint = () => {
        if (i >= order.length) {
          const pct = score / order.length;
          box.replaceChildren(h("div", { class: "card center" }, ring(pct, pct >= 0.8 ? Apex.P.primary : pct >= 0.5 ? Apex.P.accent : Apex.P.danger, `${score}/${order.length}`, "aciertos", 140), h("div", { style: "font-size:20px;margin-top:10px" }, pct >= 0.9 ? "ojo de netrunner" : pct >= 0.7 ? "muy bien" : pct >= 0.5 ? "vas bien, seguí practicando" : "cuidado: repasá las explicaciones"),
            h("div", { class: "btns c", style: "margin-top:12px" }, btn("jugar de nuevo", "p", () => { order.sort(() => Math.random() - 0.5); i = 0; score = 0; paint(); }))));
          return;
        }
        const q = Q[order[i]]; const res = h("div");
        const ans = says => {
          const right = says === q.scam; if (right) score++;
          btns.remove();
          res.replaceChildren(h("div", { class: "card " + (right ? "ok" : "bad"), style: "margin-top:10px" }, h("div", { style: `font-size:20px;color:${right ? Apex.P.primary : Apex.P.danger}` }, right ? "¡bien!" : "no"), h("div", { class: "s" }, q.scam ? "es una estafa" : "es real"), h("div", { style: "margin-top:8px" }, q.why)),
            h("div", { class: "btns c", style: "margin-top:10px" }, btn(i + 1 < order.length ? "siguiente →" : "ver resultado", "p", () => { i++; paint(); })));
        };
        const btns = h("div", { class: "btns c", style: "margin-top:14px" }, btn("es estafa", "d", () => ans(true)), btn("es real", "t", () => ans(false)));
        box.replaceChildren(h("div", { class: "s center" }, `${i + 1} de ${order.length} · ${score} aciertos`),
          h("div", { class: "card", style: "margin-top:10px" }, h("div", { class: "row" }, h("span", { class: "tag c-sec" }, q.ch), h("span", { class: "s grow ell" }, q.from)), h("div", { style: "font-size:15px;margin-top:12px;line-height:1.6" }, q.body)), btns, res);
      };
      paint();
    },

    // ------------------------------------------------ machetes
    cheats(b) {
      b.append(h("div", { class: "grid2" }, Checks.CHEATS.map(([t, rows]) => h("div", { class: "card" }, h("div", { class: "t", style: "margin-bottom:8px" }, t),
        rows.map(([k, v]) => h("div", { style: "padding:5px 0" }, h("div", { class: "mono c-ok sel", style: "font-size:12.5px" }, k), h("div", { class: "s" }, v)))))),
        h("div", { class: "s center", style: "margin-top:10px" }, "nmap y escaneos de puertos: solo en tus equipos o con permiso por escrito"));
    },
  };

  function renderTool(root) {
    const t = TOOLS.find(x => x[0] === tool);
    const body = shell(root, t ? t[2] : "");
    views[tool](body);
  }

  /** Vista del certificado (la usa también la auditoría). */
  function tlsView(r) {
    const leaf = r.chain[0]; const days = leaf ? Math.floor((new Date(leaf.to) - Date.now()) / 86400000) : -1;
    const ok = r.trusted && r.hostOk && days > 0;
    const c = !ok ? Apex.P.danger : days < 15 ? Apex.P.accent : Apex.P.primary;
    return h("div", null,
      h("div", { class: "card row", style: "gap:20px" }, ring(Math.max(0, Math.min(1, days / 90)), c, String(days), "días", 120),
        h("div", { class: "grow" }, h("div", { style: `font-size:18px;color:${c}` }, ok ? "certificado válido" : "certificado con problemas"),
          note(r.trusted ? 0 : 3, r.trusted ? "cadena confiable para windows" : "no confiable: " + r.errs), note(r.hostOk ? 0 : 3, r.hostOk ? "corresponde a " + r.host : "NO corresponde a " + r.host),
          note(/tls1[23]|tls12|tls13/i.test(r.protocol) ? 0 : 3, "protocolo " + r.protocol))),
      h("div", { class: "grid2", style: "margin-top:10px" }, r.chain.map((x, i) => h("div", { class: "card" }, h("div", { class: "label", style: "margin-top:0" }, i === 0 ? "certificado del sitio" : i === r.chain.length - 1 ? "raíz" : "intermedio " + i),
        kv([["para", x.subject], ["emisor", x.issuer], ["desde", x.from.slice(0, 10)], ["hasta", x.to.slice(0, 10)], ["clave", `${x.key}${x.bits ? " " + x.bits + " bits" : ""}`], ["firma", x.alg], ...(x.sans.length ? [["dominios", x.sans.join(" ").replace(/DNS Name=|Nombre DNS=/g, "").slice(0, 300)]] : []), ["sha-256", x.sha256]])))));
  }

  /** md5 en js (para comparar con hashes viejos; no se usa para seguridad). */
  function md5(bytes) {
    const K = new Uint32Array(64), S = [7, 12, 17, 22, 5, 9, 14, 20, 4, 11, 16, 23, 6, 10, 15, 21];
    for (let i = 0; i < 64; i++) K[i] = Math.floor(Math.abs(Math.sin(i + 1)) * 4294967296);
    const n = bytes.length, len = ((n + 8) >> 6) + 1 << 6, m = new Uint8Array(len);
    m.set(bytes); m[n] = 0x80; const dv = new DataView(m.buffer);
    dv.setUint32(len - 8, (n * 8) >>> 0, true); dv.setUint32(len - 4, Math.floor(n / 0x20000000), true);
    let a0 = 0x67452301, b0 = 0xefcdab89, c0 = 0x98badcfe, d0 = 0x10325476;
    for (let o = 0; o < len; o += 64) {
      let A = a0, B = b0, C = c0, D = d0;
      for (let i = 0; i < 64; i++) {
        let F, g;
        if (i < 16) { F = (B & C) | (~B & D); g = i; } else if (i < 32) { F = (D & B) | (~D & C); g = (5 * i + 1) % 16; }
        else if (i < 48) { F = B ^ C ^ D; g = (3 * i + 5) % 16; } else { F = C ^ (B | ~D); g = (7 * i) % 16; }
        F = (F + A + K[i] + dv.getUint32(o + g * 4, true)) >>> 0;
        A = D; D = C; C = B;
        const sh = S[(i >> 4) * 4 + (i % 4)];
        B = (B + ((F << sh) | (F >>> (32 - sh)))) >>> 0;
      }
      a0 = (a0 + A) >>> 0; b0 = (b0 + B) >>> 0; c0 = (c0 + C) >>> 0; d0 = (d0 + D) >>> 0;
    }
    return [a0, b0, c0, d0].map(v => [0, 8, 16, 24].map(s => ((v >>> s) & 255).toString(16).padStart(2, "0")).join("")).join("");
  }

  return { render, open: (root, id) => { tool = id; renderTool(root); }, reset: () => tool = null, tlsView, md5 };
})();
