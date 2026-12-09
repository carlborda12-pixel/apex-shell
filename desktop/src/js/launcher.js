// Lanzador (Alt+Espacio): apps del menú inicio, comandos y búsqueda web.
"use strict";
(() => {
  const { h } = Apex;
  Apex.applyPalette(Apex.pref.get("palette", "netrunner"));
  const q = document.getElementById("q"), res = document.getElementById("res"), hint = document.getElementById("hint");
  let apps = JSON.parse(localStorage.getItem("apx_apps") || "[]"), appsAt = +localStorage.getItem("apx_apps_at") || 0, sel = 0, items = [];
  const usage = JSON.parse(localStorage.getItem("apx_usage") || "{}");
  const CMDS = [
    ["escudo", "estado de seguridad del pc", () => main("shield")], ["conexiones", "qué programa habla con qué país", () => main("conns")],
    ["lab", "laboratorio de seguridad", () => main("lab")], ["sistemas", "auditar y monitorear tus sistemas", () => main("systems")],
    ["tls", "revisar el certificado de un sitio", () => main("lab:tls")], ["dns", "dns y seguridad del mail", () => main("lab:dns")],
    ["whois", "quién registró un dominio", () => main("lab:whois")], ["ping", "latencia a un equipo", () => main("lab:ping")],
    ["velocidad", "test de velocidad", () => main("lab:speed")], ["exe", "analizar un ejecutable", () => main("lab:exe")],
    ["bloquear", "bloquear la pc (win+l)", () => Apex.ps("lock").then(hide)], ["ajustes", "ajustes de apex deck", () => main("settings")],
    ["windows update", "buscar actualizaciones", () => uri("ms-settings:windowsupdate")], ["seguridad", "seguridad de windows", () => uri("windowsdefender:")],
    ["wifi", "redes disponibles y conexión", () => shellOn ? (Apex.invoke("bar_open", { panel: "net" }), hide()) : uri("ms-availablenetworks:")],
    ["batería", "carga y tiempo restante", () => shellOn ? (Apex.invoke("bar_open", { panel: "battery" }), hide()) : uri("ms-settings:batterysaver")], ["actualizar apps", "volver a leer el menú inicio", () => loadApps(true)],
    ["archivos", "explorador de archivos (win+e)", () => sys("files")], ["administrador de tareas", "procesos y rendimiento", () => sys("taskmgr")],
    ["terminal", "consola de comandos", () => sys("terminal")], ["panel de control", "configuración clásica", () => sys("control")],
    ["configuración", "configuración de windows", () => uri("ms-settings:")],
    ["suspender", "suspender la pc", () => power("sleep")], ["reiniciar", "reiniciar la pc", () => power("restart")],
    ["apagar", "apagar la pc", () => power("shutdown")], ["cerrar sesión", "salir de tu usuario", () => power("logoff")],
  ];
  const sys = t => Apex.invoke("open_target", { kind: "sys", target: t }).then(hide).catch(e => Apex.flash(String(e), true));
  const power = a => { hide(); Apex.invoke("shell_power", { action: a }); };
  let shellOn = false;
  Apex.invoke("shell_status").then(st => {
    shellOn = !!st.active;
    if (st.active) CMDS.push(["volver a windows", "salir del modo interfaz y abrir el explorador", () => Apex.invoke("shell_disable")]);
    else CMDS.push(["interfaz", "usar apex como interfaz de windows", () => main("settings")]);
  }).catch(() => { });
  const pinsGet = () => { try { return JSON.parse(localStorage.getItem("apx_pins") || "[]"); } catch { return []; } };
  function pin(a) {
    const ps = pinsGet(), on = ps.some(p => p.id === a.id);
    localStorage.setItem("apx_pins", JSON.stringify(on ? ps.filter(p => p.id !== a.id) : [...ps, { id: a.id, n: a.n }].slice(0, 16)));
    paint();
  }
  const norm = s => s.toLowerCase().normalize("NFD").replace(/[̀-ͯ]/g, "");
  const hide = () => Apex.invoke("hide_launcher");
  const main = page => Apex.invoke("show_main", { page });
  const uri = u => Apex.openUri(u).then(hide);
  function score(name, query) {
    const n = norm(name), qq = norm(query);
    if (!qq) return 1;
    if (n.startsWith(qq)) return 100 - n.length / 100;
    const words = n.split(/[\s\-_.]+/);
    if (words.some(w => w.startsWith(qq))) return 80;
    if (words.map(w => w[0]).join("").startsWith(qq)) return 60;
    if (n.includes(qq)) return 50;
    let i = 0; for (const ch of n) if (ch === qq[i]) i++;
    return i === qq.length ? 20 : 0;
  }
  /** Calculadora sin eval (la política de seguridad de la app no lo permite). */
  function calc(s) {
    if (!/^[\d\s.+\-*/()%^,]+$/.test(s) || !/\d\s*[+\-*/%^]/.test(s)) return null;
    const t = s.replace(/,/g, ".").match(/\d+(\.\d+)?|[+\-*/%^()]/g) || []; let i = 0;
    const peek = () => t[i], take = () => t[i++];
    const num = () => { const x = take(); if (x === "(") { const v = add(); if (take() !== ")") throw 0; return v; } if (x === "-") return -pow(); if (x === "+") return pow(); const v = parseFloat(x); if (isNaN(v)) throw 0; return v; };
    const pow = () => { let v = num(); while (peek() === "^") { take(); v = v ** pow(); } return v; };
    const mul = () => { let v = pow(); while ("*/%".includes(peek() || "x")) { const o = take(), r = pow(); v = o === "*" ? v * r : o === "/" ? v / r : v % r; } return v; };
    const add = () => { let v = mul(); while ("+-".includes(peek() || "x")) { const o = take(), r = mul(); v = o === "+" ? v + r : v - r; } return v; };
    try { const v = add(); return i === t.length && Number.isFinite(v) ? +v.toFixed(10) : null; } catch { return null; }
  }
  function paint() {
    const t = q.value.trim(); items = [];
    if (t.startsWith("/")) { const c = t.slice(1); items = CMDS.map(x => [score(x[0], c), x]).filter(x => x[0] > 0).sort((a, b) => b[0] - a[0]).map(([, x]) => ({ k: "/", n: x[0], d: x[1], run: x[2] })); }
    else if (t.startsWith("?")) { const w = t.slice(1).trim(); if (w) items = [{ k: "?", n: "buscar en la web: " + w, d: "navegador", run: () => uri("https://www.google.com/search?q=" + encodeURIComponent(w)) }]; }
    else {
      const v = calc(t); if (v != null) items.push({ k: "=", n: String(v).replace(".", ","), d: "enter para copiar", run: () => navigator.clipboard.writeText(String(v)).then(hide) });
      items.push(...apps.map(a => [score(a.n, t) + Math.min(30, (usage[a.id] || 0) * 2), a]).filter(x => x[0] > 0).sort((a, b) => b[0] - a[0]).slice(0, 40)
        .map(([, a]) => ({ k: a.n[0].toUpperCase(), n: a.n, d: (pinsGet().some(p => p.id === a.id) ? "fijada · " : "") + (usage[a.id] ? `${usage[a.id]}×` : ""), app: a, run: () => { usage[a.id] = (usage[a.id] || 0) + 1; localStorage.setItem("apx_usage", JSON.stringify(usage)); Apex.openApp(a.id, a.n).then(hide).catch(e => Apex.flash(String(e), true)); } })));
      if (t && !items.length) items.push({ k: "?", n: "buscar en la web: " + t, d: "enter", run: () => uri("https://www.google.com/search?q=" + encodeURIComponent(t)) });
    }
    sel = Math.min(sel, Math.max(0, items.length - 1));
    res.replaceChildren(...items.map((it, i) => h("div", { class: "it" + (i === sel ? " on" : ""), onmouseenter: () => { sel = i; mark(); }, onclick: () => it.run() }, h("div", { class: "k" }, it.k), h("div", { class: "n" }, it.n), h("div", { class: "d" }, it.d))));
    hint.textContent = apps.length ? `${apps.length} apps` : "leyendo apps…";
  }
  function mark() { [...res.children].forEach((c, i) => c.classList.toggle("on", i === sel)); res.children[sel]?.scrollIntoView({ block: "nearest" }); }
  async function loadApps(force) {
    if (!force && apps.length && Date.now() - appsAt < 86400000) return;
    try { const r = await Apex.ps("apps"); apps = (Array.isArray(r) ? r : []).filter(a => a.n && a.id && !/uninstall|desinstalar|readme|léame|help/i.test(a.n)); appsAt = Date.now();
      localStorage.setItem("apx_apps", JSON.stringify(apps)); localStorage.setItem("apx_apps_at", appsAt); paint(); } catch { }
  }
  q.addEventListener("input", () => { sel = 0; paint(); });
  q.addEventListener("keydown", e => {
    if (e.key === "ArrowDown") { sel = Math.min(sel + 1, items.length - 1); mark(); e.preventDefault(); }
    else if (e.key === "ArrowUp") { sel = Math.max(sel - 1, 0); mark(); e.preventDefault(); }
    else if (e.key === "Enter" && e.ctrlKey) { if (items[sel]?.app) pin(items[sel].app); }
    else if (e.key === "Enter") { items[sel]?.run(); }
    else if (e.key === "Escape") hide();
  });
  window.addEventListener("blur", () => setTimeout(() => { if (!document.hasFocus()) hide(); }, 120));
  if (Apex.T) Apex.T.event.listen("launcher-open", () => { Apex.applyPalette(Apex.pref.get("palette", "netrunner")); q.value = ""; sel = 0; paint(); setTimeout(() => q.focus(), 30); loadApps(false); });
  paint(); q.focus(); loadApps(false);
})();
