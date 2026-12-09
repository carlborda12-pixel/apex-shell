// Escudo del PC: lee la configuración de seguridad de Windows y la puntúa.
"use strict";
const Shield = (() => {
  const { h, icon, ring, note, label, btn, head, loading, col } = Apex;
  let data = null, checks = null, busy = false, at = 0, sigs = {};

  const REMOTE = /anydesk|teamviewer|rustdesk|ultraviewer|supremo|splashtop|logmein|screenconnect|connectwise|ammyy|remotepc|aeroadmin|zoho assist|getscreen|remote utilities|dwservice|parsec/i;
  const RISKY_PORTS = { 21: "ftp sin cifrar", 23: "telnet sin cifrar", 135: "rpc de windows", 139: "netbios", 445: "smb (carpetas compartidas)", 3389: "escritorio remoto", 5900: "vnc", 5985: "winrm", 3306: "mysql", 1433: "sql server", 6379: "redis", 27017: "mongodb" };

  /** Cada control: [nivel 0 ok · 1 info · 2 revisar · 3 grave, título, detalle, arreglo?, acción?] */
  function evaluate(d) {
    const c = [];
    const add = (lvl, area, title, detail, fix, action) => c.push({ lvl, area, title, detail, fix, action });
    const df = d.defender;
    const otherAv = (d.av || []).filter(a => !/defender/i.test(a.name || ""));
    if (df) {
      if (!df.rt && !otherAv.length) add(3, "antivirus", "la protección en tiempo real está apagada", "windows defender no revisa archivos al abrirlos", "prendela en seguridad de windows", ["abrir seguridad", "windowsdefender:"]);
      else if (df.rt) add(0, "antivirus", "windows defender activo", `firmas de hace ${df.age} día${df.age === 1 ? "" : "s"}`);
      if (df.age > 7) add(2, "antivirus", "las firmas del antivirus están viejas", `${df.age} días sin actualizar`, "buscá actualizaciones", ["windows update", "ms-settings:windowsupdate"]);
      if (df.tamper === false) add(1, "antivirus", "protección contra alteraciones apagada", "un malware podría apagar el antivirus", "prendela en seguridad de windows → virus y amenazas", ["abrir seguridad", "windowsdefender:"]);
    } else if (otherAv.length) add(0, "antivirus", `antivirus: ${otherAv.map(a => a.name).join(", ")}`, "defender queda en segundo plano");
    else add(2, "antivirus", "no se pudo leer el estado del antivirus", "", "revisalo en seguridad de windows", ["abrir seguridad", "windowsdefender:"]);

    const fw = d.firewall || [];
    const off = fw.filter(p => !p.on).map(p => p.name.toLowerCase());
    if (!fw.length) add(1, "red", "no se pudo leer el firewall", "");
    else if (off.length) add(off.includes("public") ? 3 : 2, "red", `firewall apagado en: ${off.join(", ")}`, "", "prendelo en todos los perfiles", ["abrir firewall", "windowsdefender://network"]);
    else add(0, "red", "firewall de windows activo en todos los perfiles", "");

    if (d.hotfix) {
      const days = Apex.daysSince(d.hotfix.date);
      if (days > 60) add(3, "sistema", `sin actualizaciones hace ${days} días`, `última: ${d.hotfix.id} (${d.hotfix.date})`, "actualizá windows", ["windows update", "ms-settings:windowsupdate"]);
      else if (days > 35) add(2, "sistema", `última actualización hace ${days} días`, d.hotfix.id, "buscá actualizaciones", ["windows update", "ms-settings:windowsupdate"]);
      else add(0, "sistema", "windows actualizado", `${d.hotfix.id} · hace ${days} días`);
    }
    if (d.os) { const build = +d.os.build; if (/windows 10/i.test(d.os.caption) && build < 19045) add(2, "sistema", "versión de windows 10 sin soporte", d.os.caption); }
    if (d.os && /windows 10/i.test(d.os.caption)) add(1, "sistema", "windows 10 ya no recibe actualizaciones gratis", "el soporte terminó en octubre de 2025", "pasá a windows 11 o activá las actualizaciones extendidas (esu)", ["windows update", "ms-settings:windowsupdate"]);

    if (d.uac) {
      if (d.uac.lua === 0) add(3, "cuentas", "el control de cuentas (uac) está apagado", "cualquier programa puede cambiar el sistema sin preguntar", "prendelo en panel de control → cuentas de usuario");
      else if (d.uac.prompt === 0) add(2, "cuentas", "uac en el nivel más bajo", "los programas se elevan sin avisar");
      else add(0, "cuentas", "control de cuentas activo", "");
    }
    const me = String(d.user || "").toLowerCase();
    if (d.isAdmin || (me && (d.admins || []).some(a => String(a).toLowerCase().split("\\").pop() === me))) add(1, "cuentas", `tu cuenta (${d.user}) es administradora`, "lo ideal es usar una cuenta estándar para el día a día");
    if ((d.admins || []).length > 2) add(1, "cuentas", `${d.admins.length} cuentas administradoras`, d.admins.join(" · "), "revisá que las reconozcas todas");
    if (d.guest) add(2, "cuentas", "la cuenta invitado está activa", "", "desactivala");
    if (d.autologon === "1") add(3, "cuentas", "inicio de sesión automático activado", "la contraseña puede estar guardada en el registro", "desactivalo con netplwiz");

    if (d.bitlocker === 1) add(0, "disco", "disco cifrado con bitlocker", "");
    else if (d.bitlocker === 2 || d.bitlocker === 0) add(2, "disco", "el disco del sistema no está cifrado", "si te roban la pc pueden leer todos tus archivos", "activá bitlocker o el cifrado de dispositivo", ["abrir cifrado", "ms-settings:deviceencryption"]);
    if (d.secureboot === 0) add(2, "disco", "arranque seguro (secure boot) apagado", "", "activalo desde la bios/uefi");
    else if (d.secureboot === 1) add(0, "disco", "arranque seguro activo", "");

    if (d.rdp === 0) add(2, "red", "escritorio remoto habilitado", "cualquiera en la red puede intentar entrar", "desactivalo si no lo usás", ["abrir ajustes", "ms-settings:remotedesktop"]);
    if (d.smb1) add(3, "red", "smb v1 instalado", "protocolo viejo usado por wannacry", "quitalo en características de windows");
    const proxy = d.proxy || {};
    if (proxy.on === 1 || proxy.pac) add(2, "red", "hay un proxy configurado", proxy.server || proxy.pac, "si no lo pusiste vos, puede estar espiando tu navegación", ["ajustes de proxy", "ms-settings:network-proxy"]);
    const hosts = (d.hosts || []).filter(l => !/^(127\.0\.0\.1|::1)\s+localhost/i.test(l));
    if (hosts.length) add(hosts.some(l => /bank|banco|mercadopago|google|microsoft|paypal|facebook|afip|arca/i.test(l)) ? 3 : 1, "red", `archivo hosts modificado (${hosts.length} línea${hosts.length > 1 ? "s" : ""})`, hosts.slice(0, 3).join(" · "), "si redirige bancos o sitios conocidos, es malware");
    if ((d.rootca || []).length) add(3, "red", `${d.rootca.length} certificado${d.rootca.length > 1 ? "s" : ""} raíz agregado${d.rootca.length > 1 ? "s" : ""} por el usuario`, d.rootca.map(x => x.s).join(" · ").slice(0, 160), "permiten espiar conexiones cifradas; si no los reconocés, borralos (certmgr.msc)");

    const remote = (d.programs || []).filter(p => REMOTE.test(p.n));
    if (remote.length) add(2, "programas", `acceso remoto instalado: ${remote.map(p => p.n).slice(0, 3).join(", ")}`, "es la herramienta favorita de las estafas de \"soporte técnico\"", "si no lo usás, desinstalalo; nunca des el código a quien te llama", ["apps instaladas", "ms-settings:appsfeatures"]);

    const exposed = (d.listen || []).filter(l => RISKY_PORTS[l.port] && (l.addr === "0.0.0.0" || l.addr === "::"));
    for (const l of exposed.slice(0, 5)) add(l.port === 445 || l.port === 135 || l.port === 139 ? 1 : 2, "red", `puerto ${l.port} abierto a la red · ${RISKY_PORTS[l.port]}`, `programa: ${l.name || "sistema"}`, "si no lo necesitás, cerralo o limitá el acceso en el firewall");

    const sus = (d.startup || []).filter(x => /\\appdata\\local\\temp|\\temp\\|\\users\\public\\|\.vbs|\.js\b|powershell.*-enc|mshta|rundll32.*,/i.test(x.cmd));
    for (const x of sus.slice(0, 4)) add(3, "arranque", `arranque sospechoso: ${x.name}`, x.cmd.slice(0, 140), "revisalo: los malware suelen arrancar desde carpetas temporales o con scripts");
    const susTasks = (d.tasks || []).filter(x => /\\appdata\\|\\temp\\|\\users\\public\\|powershell.*(-enc|-w hidden)|mshta|wscript|cscript/i.test(x.exec));
    for (const x of susTasks.slice(0, 4)) add(2, "arranque", `tarea programada para revisar: ${x.name}`, x.exec.slice(0, 140), "si no la reconocés, desactivala en el programador de tareas");
    return c;
  }

  function score(c) {
    const pen = { 0: 0, 1: 2, 2: 8, 3: 18 };
    return Math.max(0, Math.min(100, 100 - c.reduce((s, x) => s + pen[x.lvl], 0)));
  }

  async function scan(force = false) {
    if (busy || (!force && data && Date.now() - at < 120000)) return;
    busy = true;
    try { data = await Apex.ps("shield"); checks = evaluate(data || {}); at = Date.now(); Apex.store.set("shieldsum", { score: score(checks), issues: checks.filter(x => x.lvl >= 2).length, at, top: checks.filter(x => x.lvl >= 2).sort((a, b) => b.lvl - a.lvl).slice(0, 5).map(x => ({ t: x.title, lvl: x.lvl })) }); }
    catch (e) { Apex.flash("no se pudo leer el sistema: " + e, true); }
    busy = false;
  }

  async function checkSigs() {
    const paths = [...new Set((data?.startup || []).map(x => (x.cmd.match(/^"([^"]+\.exe)"/i) || x.cmd.match(/^([^"\s]+\.exe)/i) || [])[1]).filter(Boolean))].slice(0, 40);
    if (!paths.length) return;
    try { sigs = await Apex.ps("sigs", [paths.join("|")]) || {}; } catch { sigs = {}; }
  }

  function card(x) {
    return h("div", { class: "card" + (x.lvl >= 3 ? " bad" : x.lvl === 2 ? " warn" : "") },
      h("div", { class: "row" },
        h("div", { class: "ico", style: `color:${col(x.lvl === 1 ? 1 : x.lvl)}` }, icon(x.lvl === 0 ? "check" : x.lvl >= 2 ? "warn" : "eye")),
        h("div", { class: "grow" }, h("div", { class: "t" }, x.title), x.detail ? h("div", { class: "s sel" }, x.detail) : null,
          x.fix && x.lvl > 0 ? h("div", { class: "s", style: `color:${col(x.lvl)}` }, "→ " + x.fix) : null),
        x.action && x.lvl > 0 ? btn(x.action[0], "t", () => Apex.openUri(x.action[1])) : null));
  }

  async function render(root) {
    root.replaceChildren(head("escudo del pc", "防御", btn(busy ? "analizando…" : "analizar de nuevo", "t", async () => { await scan(true); render(root); })));
    if (!checks) { root.append(loading("leyendo la configuración de windows…")); await scan(); if (!checks) return; return render(root); }
    const sc = score(checks), color = sc >= 80 ? Apex.P.primary : sc >= 55 ? Apex.P.accent : Apex.P.danger;
    const bad = checks.filter(x => x.lvl >= 2);
    root.append(h("div", { class: "card row", style: "gap:22px;padding:18px 22px" }, ring(sc / 100, color, String(sc), "/100", 128, 10),
      h("div", { class: "grow" },
        h("div", { class: "s", style: `color:${color};letter-spacing:.2em` }, sc >= 80 ? "protección alta" : sc >= 55 ? "protección media" : "protección baja"),
        h("div", { style: "font-size:20px;margin-top:6px" }, bad.length ? `${bad.length} punto${bad.length > 1 ? "s" : ""} para corregir` : "tu pc está bien configurada"),
        h("div", { class: "s" }, `${data.os?.caption || "windows"} · build ${data.os?.build || "?"} · ${checks.filter(x => x.lvl === 0).length} controles ok`),
        h("div", { class: "s" }, `revisado ${Apex.fmtDate(at)} · ${data.isAdmin ? "con permisos de administrador" : "sin elevar: algunos datos pueden faltar"}`))));
    for (const area of ["antivirus", "sistema", "red", "cuentas", "disco", "programas", "arranque"]) {
      const list = checks.filter(x => x.area === area).sort((a, b) => b.lvl - a.lvl);
      if (!list.length) continue;
      root.append(label(area), h("div", { class: "grid2" }, list.map(card)));
    }
    // programas que arrancan solos, con su firma digital
    root.append(label(`arrancan con windows · ${(data.startup || []).length}`));
    const tb = h("table", { class: "table" }, h("tr", null, h("th", null, "programa"), h("th", null, "firma"), h("th", null, "dónde")));
    const sigCell = new Map();
    for (const x of data.startup || []) {
      const exe = (x.cmd.match(/^"([^"]+\.exe)"/i) || x.cmd.match(/^([^"\s]+\.exe)/i) || [])[1];
      const cell = h("td", { class: "s" }, "…");
      if (exe) sigCell.set(exe, cell); else cell.textContent = "—";
      tb.append(h("tr", null, h("td", null, h("div", { class: "t ell", style: "max-width:320px" }, x.name), h("div", { class: "s ell sel", style: "max-width:420px" }, x.cmd)), cell, h("td", { class: "s" }, x.loc)));
    }
    if (!(data.startup || []).length) tb.append(h("tr", null, h("td", { colspan: 3, class: "empty" }, "nada arranca solo")));
    root.append(h("div", { class: "card" }, tb));
    if ((data.tasks || []).length) {
      root.append(label(`tareas programadas de terceros · ${data.tasks.length}`));
      root.append(h("div", { class: "card" }, h("table", { class: "table" }, data.tasks.slice(0, 40).map(t => h("tr", null, h("td", null, h("div", { class: "t" }, t.name), h("div", { class: "s ell sel", style: "max-width:640px" }, t.exec)))))));
    }
    root.append(label(`puertos escuchando · ${(data.listen || []).length}`));
    root.append(h("div", { class: "card" }, h("table", { class: "table" }, h("tr", null, h("th", null, "puerto"), h("th", null, "dirección"), h("th", null, "programa"), h("th", null, "")),
      (data.listen || []).map(l => h("tr", null, h("td", { class: "mono" }, l.port), h("td", { class: "s" }, l.addr === "0.0.0.0" || l.addr === "::" ? "toda la red" : l.addr.startsWith("127.") || l.addr === "::1" ? "solo esta pc" : l.addr),
        h("td", null, l.name || "sistema"), h("td", { class: "s", style: RISKY_PORTS[l.port] ? `color:${Apex.P.accent}` : "" }, RISKY_PORTS[l.port] || ""))))));
    checkSigs().then(() => {
      for (const [exe, cell] of sigCell) {
        const s = sigs[exe];
        if (!s) { cell.textContent = "?"; continue; }
        cell.textContent = s.status === "Valid" ? "✓ " + (s.signer || "firmado") : s.status === "NotSigned" ? "sin firma" : s.status.toLowerCase();
        cell.style.color = s.status === "Valid" ? Apex.P.primary : Apex.P.accent;
      }
    });
  }

  return { render, scan, score: () => checks ? score(checks) : null, issues: () => checks ? checks.filter(x => x.lvl >= 2).length : null, data: () => data };
})();
