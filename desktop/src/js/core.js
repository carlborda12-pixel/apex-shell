// Apex Deck · núcleo: comandos, http, guardado, helpers de interfaz.
"use strict";

// replaceChildren/append convierten null en el texto "null": los ignoramos (permite `cond ? x : null`).
for (const fn of ["replaceChildren", "append"]) {
  const orig = Element.prototype[fn];
  Element.prototype[fn] = function (...k) { return orig.apply(this, k.flat(Infinity).filter(x => x != null && x !== false)); };
}

const Apex = (() => {
  const T = window.__TAURI__;
  const invoke = (cmd, args) => T ? T.core.invoke(cmd, args) : Promise.reject(new Error("sin backend"));

  // ------------------------------------------------------------ backend
  async function ps(name, args = []) {
    const out = await invoke("run_ps", { name, args: args.map(String) });
    const t = (out || "").trim();
    if (!t) return null;
    try { return JSON.parse(t); } catch { return t; }
  }

  async function http(url, o = {}) {
    const r = await invoke("http", { req: { url, method: o.method || "GET", headers: o.headers || null, body: o.body || null, follow: o.follow !== false, max: o.max || 512 * 1024, timeout: o.timeout || 12 } });
    const bytes = Uint8Array.from(atob(r.body), c => c.charCodeAt(0));
    r.bytes = bytes;
    r.text = new TextDecoder("utf-8", { fatal: false }).decode(bytes);
    r.h = n => (r.headers[n] || [])[0] || null;
    return r;
  }

  const store = {
    async get(key, def = null) { try { const v = await invoke("store_get", { key }); return v == null ? def : JSON.parse(v); } catch { const v = localStorage.getItem("apx_" + key); return v == null ? def : JSON.parse(v); } },
    async set(key, val) { const s = JSON.stringify(val); try { await invoke("store_set", { key, value: s }); } catch { localStorage.setItem("apx_" + key, s); } },
  };
  const pref = {
    get(k, d) { const v = localStorage.getItem("apx_p_" + k); return v == null ? d : JSON.parse(v); },
    set(k, v) { localStorage.setItem("apx_p_" + k, JSON.stringify(v)); },
  };

  const notify = (title, body) => invoke("notify", { title, body }).catch(() => {});
  const openUri = uri => invoke("open_target", { kind: "uri", target: uri }).catch(e => flash(String(e), true));
  const openApp = (id, name) => invoke("open_target", { kind: "app", target: id, name: name || null });

  // ------------------------------------------------------------ paletas (las mismas del celu)
  const PALETTES = {
    netrunner: { label: "netrunner", bg: "#020806", surface: "#04100C", primary: "#00FFB2", secondary: "#00A8FF", accent: "#E6FF3D", danger: "#FF3B5C", text: "#E4FFF5", muted: "#5C7D72" },
    orbital: { label: "orbital", bg: "#05060B", surface: "#0A0E1A", primary: "#2DF6FF", secondary: "#FF2E88", accent: "#F9F002", danger: "#FF3B5C", text: "#E8F7FF", muted: "#6B7C93" },
    arasaka: { label: "arasaka", bg: "#070304", surface: "#140709", primary: "#FF2A3D", secondary: "#FF8A3D", accent: "#F2F2F2", danger: "#FFD23D", text: "#FFECEC", muted: "#8A6468" },
    nightcity: { label: "night city", bg: "#07040D", surface: "#110A1C", primary: "#FCE700", secondary: "#B45CFF", accent: "#00F0FF", danger: "#FF3B5C", text: "#FFFBE6", muted: "#7E7393" },
  };
  const alpha = (hex, a) => { const n = parseInt(hex.slice(1), 16); return `rgba(${n >> 16 & 255},${n >> 8 & 255},${n & 255},${a})`; };
  for (const p of Object.values(PALETTES)) { p.line = alpha(p.primary, 0.16); p.line2 = alpha(p.primary, 0.3); }
  let P = PALETTES[pref.get("palette", "netrunner")] || PALETTES.netrunner;
  function applyMotion() { document.documentElement.classList.toggle("still", pref.get("motion", true) === false); }
  function applyPalette(id) {
    P = PALETTES[id] || PALETTES.netrunner; pref.set("palette", id);
    const r = document.documentElement.style;
    for (const k of ["bg", "surface", "primary", "secondary", "accent", "danger", "text", "muted", "line"]) r.setProperty("--" + k, P[k]);
    r.setProperty("--line2", P.line2);
  }
  const col = lvl => lvl >= 3 ? P.danger : lvl === 2 ? P.accent : lvl === 1 ? P.secondary : P.primary;

  // ------------------------------------------------------------ dom
  function h(tag, attrs, ...kids) {
    const e = document.createElement(tag);
    if (attrs) for (const [k, v] of Object.entries(attrs)) {
      if (v == null || v === false) continue;
      if (k === "class") e.className = v;
      else if (k === "style") e.style.cssText = v;
      else if (k.startsWith("on")) e.addEventListener(k.slice(2), v);
      else e.setAttribute(k, v === true ? "" : v);
    }
    for (const k of kids.flat()) if (k != null && k !== false) e.append(k instanceof Node ? k : document.createTextNode(String(k)));
    return e;
  }
  const svgNS = "http://www.w3.org/2000/svg";
  function s(tag, attrs, ...kids) { const e = document.createElementNS(svgNS, tag); for (const [k, v] of Object.entries(attrs || {})) e.setAttribute(k, v); for (const k of kids.flat()) if (k) e.append(k); return e; }

  const ICONS = {
    cap: "M2 9l10-5 10 5-10 5zM6 11.2V16c0 1.5 3 3 6 3s6-1.5 6-3v-4.8M22 9v6",
    star: "M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1L3.2 9.5l6.1-.9z",
    play: "M7 4.5l12 7.5-12 7.5z",
    home: "M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z",
    term: "M3 5h18v14H3zM7 9.5l3 2.5-3 2.5M12.5 15h5",
    bell: "M6 16V11a6 6 0 0 1 12 0v5l2 2H4zM10 20a2 2 0 0 0 4 0",
    wifi: "M2 9a15 15 0 0 1 20 0M5 12.5a10 10 0 0 1 14 0M8.5 16a5 5 0 0 1 7 0M12 19.5v.01",
    sliders: "M4 7h10M18 7h2M4 17h4M12 17h8M14 5v4M8 15v4",
    sun: "M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8zM12 2v2M12 20v2M2 12h2M20 12h2M5 5l1.5 1.5M17.5 17.5L19 19M5 19l1.5-1.5M17.5 6.5L19 5",
    bt: "M7 7l10 10-5 4V3l5 4L7 17",
    camera: "M3 8h4l2-3h6l2 3h4v11H3zM12 10a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7z",
    plane: "M2 13l9-2V5a1.5 1.5 0 0 1 3 0v6l8 2v2l-8-1v4l2 2v1l-3.5-1-3.5 1v-1l2-2v-4l-9 1z",
    folder: "M3 6h6l2 2h10v11H3z",
    vol: "M4 9h4l5-4v14l-5-4H4zM16 9.5a3.5 3.5 0 0 1 0 5M18.5 7a7 7 0 0 1 0 10",
    mute: "M4 9h4l5-4v14l-5-4H4zM16.5 9.5l5 5M21.5 9.5l-5 5",
    batt: "M3 8h15v8H3zM20 11v2M6 11h6v2H6z",
    shield: "M12 3l8 3v6c0 4.5-3.4 8.3-8 9-4.6-.7-8-4.5-8-9V6z",
    globe: "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM3 12h18M12 3c2.5 2.6 3.7 5.6 3.7 9s-1.2 6.4-3.7 9c-2.5-2.6-3.7-5.6-3.7-9S9.5 5.6 12 3z",
    flask: "M9 3h6M10 3v6L4.5 18.5A1.7 1.7 0 0 0 6 21h12a1.7 1.7 0 0 0 1.5-2.5L14 9V3M7.5 15h9",
    radar: "M12 3a9 9 0 1 0 9 9M12 7a5 5 0 1 0 5 5M12 12l7-7",
    gear: "M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6zM19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-2.9 1.2V21a2 2 0 1 1-4 0v-.1A1.7 1.7 0 0 0 7 19.7l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1A1.7 1.7 0 0 0 3 14H3a2 2 0 1 1 0-4h.1A1.7 1.7 0 0 0 4.3 7l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1A1.7 1.7 0 0 0 10 3V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 2.9 1.2l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1A1.7 1.7 0 0 0 21 10h0a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z",
    lock: "M6 11h12v10H6zM8 11V7a4 4 0 0 1 8 0v4",
    warn: "M12 3l10 18H2zM12 10v5M12 18v.1",
    check: "M5 12l5 5 9-10",
    x: "M6 6l12 12M18 6L6 18",
    bug: "M8 8a4 4 0 0 1 8 0v8a4 4 0 0 1-8 0zM4 12h4M16 12h4M5 6l3 2M19 6l-3 2M5 19l3-2M19 19l-3-2",
    plug: "M9 2v6M15 2v6M6 8h12v3a6 6 0 0 1-12 0zM12 17v5",
    cpu: "M7 7h10v10H7zM9 3v4M15 3v4M9 17v4M15 17v4M3 9h4M3 15h4M17 9h4M17 15h4",
    user: "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4 21a8 8 0 0 1 16 0",
    eye: "M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12zM12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z",
    scan: "M4 8V4h4M20 8V4h-4M4 16v4h4M20 16v4h-4M4 12h16",
    file: "M6 3h8l4 4v14H6zM14 3v4h4",
    search: "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-4-4",
    clock: "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM12 7v5l3 2",
    power: "M12 3v9M6.3 6.3a8 8 0 1 0 11.4 0",
    list: "M8 6h13M8 12h13M8 18h13M3 6h.1M3 12h.1M3 18h.1",
  };
  const icon = (n, size = 18) => s("svg", { viewBox: "0 0 24 24", width: size, height: size, fill: "none", stroke: "currentColor", "stroke-width": "1.8", "stroke-linecap": "round", "stroke-linejoin": "round" }, s("path", { d: ICONS[n] || ICONS.x }));

  /** Anillo de progreso con texto al centro. */
  function ring(p, color, text, sub = "", size = 120, stroke = 9) {
    const r = (size - stroke) / 2, c = 2 * Math.PI * r;
    const arc = s("circle", { cx: size / 2, cy: size / 2, r, fill: "none", stroke: color, "stroke-width": stroke, "stroke-linecap": "round", "stroke-dasharray": c, "stroke-dashoffset": c, transform: `rotate(-90 ${size / 2} ${size / 2})`, style: "transition: stroke-dashoffset 1s ease" });
    const svg = s("svg", { width: size, height: size, viewBox: `0 0 ${size} ${size}` },
      s("circle", { cx: size / 2, cy: size / 2, r, fill: "none", stroke: "var(--line)", "stroke-width": stroke }), arc,
      s("text", { x: "50%", y: sub ? "47%" : "52%", "text-anchor": "middle", "dominant-baseline": "middle", fill: "var(--text)", "font-family": "jb", "font-size": size * 0.24, "font-weight": 700 }, document.createTextNode(text)),
      sub ? s("text", { x: "50%", y: "66%", "text-anchor": "middle", fill: "var(--muted)", "font-family": "jb", "font-size": Math.max(10, size * 0.09) }, document.createTextNode(sub)) : null);
    requestAnimationFrame(() => requestAnimationFrame(() => arc.setAttribute("stroke-dashoffset", c * (1 - Math.max(0, Math.min(1, p))))));
    return svg;
  }

  const note = (lvl, text) => h("div", { class: "note" }, h("i", { style: `color:${col(lvl)}` }, lvl === 0 ? "✓" : lvl >= 3 ? "✕" : "!"), h("span", null, text));
  const kv = rows => h("div", { class: "kv" }, rows.flatMap(([k, v, c]) => [h("div", { class: "k" }, k), h("div", { class: "v", style: c ? `color:${c}` : null }, v)]));
  const loading = (msg = "analizando…") => h("div", { class: "center" }, h("div", { class: "spin" }), h("div", { class: "s" }, msg));
  const label = t => h("div", { class: "label" }, t);
  const btn = (t, kind, fn) => h("button", { class: "act " + (kind || ""), onclick: fn }, t);
  /** Saludo según la hora: buenos días (5 a 12), buenas tardes (12 a 20), buenas noches. */
  function greeting(d = new Date()) {
    const hr = d.getHours(), s = hr >= 5 && hr < 12 ? "buenos días" : hr >= 12 && hr < 20 ? "buenas tardes" : "buenas noches";
    const raw = (pref.get("name", "") || localStorage.getItem("apx_user") || "").trim();
    const name = raw ? raw.charAt(0).toUpperCase() + raw.slice(1) : "";
    return name ? `${s}, ${name}` : s;
  }

  /** Título de página como prompt de kali:  ┌──(usuario㉿apex)-[~/página]  └─$ página */
  const head = (title, kana, ...extra) => {
    const user = (localStorage.getItem("apx_user") || "apex").toLowerCase().replace(/[^a-z0-9._-]/g, "") || "apex";
    const path = "~/" + String(title).toLowerCase().normalize("NFD").replace(/[\u0300-\u036f]/g, "").replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "");
    return h("div", { class: "head kali" },
      h("div", { class: "pr" },
        h("div", { class: "l1" }, h("span", { class: "b" }, "┌──("), h("span", { class: "u" }, user + "㉿apex"), h("span", { class: "b" }, ")-["), h("span", { class: "p" }, path), h("span", { class: "b" }, "]")),
        h("div", { class: "l2" }, h("span", { class: "b" }, "└─"), h("span", { class: "u" }, "$ "), h("h1", null, title), h("span", { class: "kana" }, kana))),
      h("div", { class: "grow" }), ...extra);
  };

  let flashT = 0;
  /** Los errores también quedan guardados (las ventanas chicas como la barra no tienen lugar para mostrarlos):
   *  el escritorio los muestra fijos y Ajustes guarda los últimos. */
  function logError(msg) {
    try {
      const e = { msg: String(msg).slice(0, 600), at: Date.now(), from: location.pathname.replace(/^\//, "").replace(".html", "") || "index" };
      const log = JSON.parse(localStorage.getItem("apx_errlog") || "[]"); log.unshift(e);
      localStorage.setItem("apx_errlog", JSON.stringify(log.slice(0, 30))); localStorage.setItem("apx_lasterr", JSON.stringify(e));
    } catch { }
  }
  function flash(msg, err = false) {
    if (err) logError(msg);
    const f = document.getElementById("flash"); if (!f) return;
    f.textContent = msg; f.className = "show" + (err ? " err" : "");
    clearTimeout(flashT); flashT = setTimeout(() => f.className = "", 2600);
  }
  function sheet(title, body) {
    const sh = document.getElementById("sheet");
    sh.replaceChildren(h("div", { class: "box", onclick: e => e.stopPropagation() }, h("button", { class: "x", title: "cerrar (esc)", onclick: closeSheet }, "×"), h("h3", null, title), body));
    sh.className = "show"; sh.onclick = () => sh.className = "";
  }
  const closeSheet = () => { const sh = document.getElementById("sheet"); if (sh) sh.className = ""; };
  // Esc cierra el cuadro de diálogo; además tiene una × visible
  document.addEventListener("keydown", e => { if (e.key === "Escape") closeSheet(); });
  async function copy(t) { try { await navigator.clipboard.writeText(t); flash("> copiado"); } catch { flash("no se pudo copiar", true); } }

  const fmtBytes = b => b >= 1 << 30 ? (b / (1 << 30)).toFixed(1) + " gb" : b >= 1 << 20 ? (b / (1 << 20)).toFixed(1) + " mb" : b >= 1024 ? Math.round(b / 1024) + " kb" : b + " b";
  const fmtDate = t => new Date(t).toLocaleString("es-AR", { day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit", hour12: false });
  const daysSince = iso => Math.floor((Date.now() - new Date(iso).getTime()) / 86400000);
  const sleep = ms => new Promise(r => setTimeout(r, ms));
  const isPrivateIp = ip => /^(10\.|127\.|0\.|169\.254\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.|100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.)/.test(ip) || ip === "localhost";

  applyMotion();
  return { applyMotion, greeting, alpha, T, invoke, ps, http, store, pref, notify, openUri, openApp, PALETTES, get P() { return P; }, applyPalette, col, h, s, icon, ring, note, kv, loading, label, btn, head, flash, sheet, closeSheet, copy, fmtBytes, fmtDate, daysSince, sleep, isPrivateIp };
})();
