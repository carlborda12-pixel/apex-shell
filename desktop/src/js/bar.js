// Barra de tareas del modo interfaz. Se actualiza solo cuando Windows avisa que algo cambió;
// el resto (red, volumen, batería) se lee cada 20 s y el reloj cada 10 s.
"use strict";
(() => {
  const { h, icon, invoke } = Apex;
  Apex.applyPalette(Apex.pref.get("palette", "netrunner"));
  const $ = id => document.getElementById(id);
  // en varias pantallas hay una barra por monitor; la principal (m=0) muestra los avisos emergentes
  const MON = +new URLSearchParams(location.search).get("m") || 0;
  const icons = new Map(), pending = new Set();
  let wsCur = 1, allTasks = [];
  let tasks = [], sys = { online: true, battery: -1, ac: true, vol: -1, mute: false }, shield = null, mon = { up: 0, total: 0 };

  // ------------------------------------------------------------ ventanas abiertas
  const keyOf = t => /applicationframehost\.exe$/i.test(t.exe) || !t.exe ? "w" + t.hwnd : t.exe.toLowerCase();
  function glyph(t) { return h("div", { class: "gl" }, (t || "?").trim()[0]?.toUpperCase() || "?"); }
  function iconEl(t) {
    const k = keyOf(t), ic = icons.get(k);
    if (ic) { const c = h("canvas", { width: ic.w, height: ic.h }); c.getContext("2d").putImageData(ic.img, 0, 0); return c; }
    if (!pending.has(k)) {
      pending.add(k);
      invoke("shell_icon", { hwnd: t.hwnd, exe: t.exe }).then(r => {
        if (!r) return;
        const raw = Uint8ClampedArray.from(atob(r.rgba), c => c.charCodeAt(0));
        icons.set(k, { w: r.w, h: r.h, img: new ImageData(raw, r.w, r.h) });
        for (const [hw, b] of btns) if (b._key === k) b.replaceChild(iconEl(b._t), b.firstChild);
      }).catch(() => { });
    }
    return glyph(t.title);
  }
  /** Un botón por ventana, reutilizado: si cambia el título solo se cambia el texto. */
  const btns = new Map();
  function taskBtn(t) {
    let b = btns.get(t.hwnd);
    if (!b) {
      b = h("button", { class: "tk",
        onclick: () => invoke("shell_window", { action: "activate", hwnd: t.hwnd }),
        onauxclick: e => { if (e.button === 1) invoke("shell_window", { action: "close", hwnd: t.hwnd }); },
        oncontextmenu: e => { e.preventDefault(); taskMenu(b._t, e.currentTarget); } }, iconEl(t), h("span", { class: "nm" }, t.title));
      b._key = keyOf(t); btns.set(t.hwnd, b);
    }
    if (!b._t || b._t.title !== t.title) { b.lastChild.textContent = t.title; b.title = t.title; }
    b._t = t;
    b.className = "tk" + (t.active && !t.min ? " on" : "") + (t.min ? " min" : "");
    return b;
  }
  function paintTasks() {
    const box = $("tasks"), live = new Set(tasks.map(t => t.hwnd));
    for (const hw of [...btns.keys()]) if (!live.has(hw)) { btns.get(hw).remove(); btns.delete(hw); }
    const want = tasks.map(taskBtn);
    // solo se reordena si cambió el orden
    if (want.length !== box.children.length || want.some((b, i) => box.children[i] !== b)) box.replaceChildren(...want);
  }

  // ------------------------------------------------------------ apps fijadas (se fijan desde el lanzador)
  const pins = () => { try { return JSON.parse(localStorage.getItem("apx_pins") || "[]"); } catch { return []; } };
  function paintPins() {
    $("pins").replaceChildren(...pins().map(p => h("button", { class: "pin", title: p.n, onclick: () => Apex.openApp(p.id, p.n).catch(e => Apex.flash(String(e), true)),
      oncontextmenu: e => { e.preventDefault(); localStorage.setItem("apx_pins", JSON.stringify(pins().filter(x => x.id !== p.id))); paintPins(); } }, glyph(p.n))));
  }
  window.addEventListener("storage", e => { if (e.key === "apx_pins") paintPins(); if (e.key === "apx_p_palette") { Apex.applyPalette(Apex.pref.get("palette", "netrunner")); paintTray(); } });

  // ------------------------------------------------------------ bandeja propia: escudo, sistemas, red, volumen, batería, reloj
  const levelCol = l => l === 0 ? Apex.P.primary : l === 2 ? Apex.P.accent : l === 3 ? Apex.P.danger : Apex.P.muted;
  function chip(dotLvl, text, title, onclick, extra, opt) {
    return h("button", { title, onclick, ...extra }, dotLvl == null ? null : h("div", { class: "dot", style: `background:${levelCol(dotLvl)}` }), h("span", { class: "tx" + (opt ? " opt" : "") }, text));
  }
  function paintTray() {
    const sl = shield == null ? null : shield.score >= 80 ? 0 : shield.score >= 55 ? 2 : 3;
    const ml = !mon.total ? null : mon.up < mon.total ? 3 : 0;
    const volTxt = sys.vol < 0 ? "--" : sys.mute ? "mudo" : sys.vol + "%";
    const items = [
      chip(sl, shield == null ? "escudo" : String(shield.score), "escudo del pc", e => shieldMenu(e.currentTarget), {}, true),
      chip(ml, mon.total ? `${mon.up}/${mon.total}` : "sistemas", "mis sistemas", e => sitesMenu(e.currentTarget), {}, true),
      chip(sys.online ? 0 : 3, sys.online ? "red" : "sin red", sys.online ? "conectado a internet" : "sin internet", e => netMenu(e.currentTarget), {}, true),
      chip(null, [icon(sys.mute ? "mute" : "vol"), volTxt], "volumen (rueda del mouse para cambiar)", e => volumeMenu(e.currentTarget), { onwheel: e => wheel(e) }),
      sys.battery >= 0 ? chip(sys.battery < 15 && !sys.ac ? 3 : sys.battery < 30 && !sys.ac ? 2 : null, [icon(sys.ac ? "plug" : "batt"), sys.battery + "%"], sys.ac ? "cargando" : "batería", e => batteryMenu(e.currentTarget)) : null,
      h("button", { id: "qsb", title: "ajustes rápidos: wifi, bluetooth, brillo, captura", onclick: e => quickMenu(e.currentTarget) }, icon("sliders")),
      h("button", { id: "bell", title: "notificaciones", onclick: e => noticesMenu(e.currentTarget), oncontextmenu: e => { e.preventDefault(); Apex.pref.set("dnd", !Apex.pref.get("dnd", false)); Apex.flash(Apex.pref.get("dnd", false) ? "no molestar: activado" : "no molestar: apagado"); paintTray(); } },
        icon(Apex.pref.get("dnd", false) ? "x" : "bell"), h("span", { class: "badge" }, "")),
      h("button", { id: "clock", onclick: e => calendar(e.currentTarget) }, h("b", null, ""), h("span", null, "")),
      h("button", { title: "apagar, reiniciar, bloquear", onclick: e => powerMenu(e.currentTarget) }, icon("power")),
    ];
    $("tray").replaceChildren(...items); tickClock(); paintBell();
  }
  function tickClock() {
    const c = $("clock"); if (!c) return; const d = new Date();
    c.children[0].textContent = d.toLocaleTimeString("es-AR", { hour: "2-digit", minute: "2-digit", hour12: false });
    c.children[1].textContent = d.toLocaleDateString("es-AR", { weekday: "short", day: "2-digit", month: "2-digit" }).replace(".", "");
  }
  let wheelT = 0;
  function wheel(e) {
    e.preventDefault(); if (sys.vol < 0) return;
    sys.vol = Math.max(0, Math.min(100, sys.vol + (e.deltaY < 0 ? 4 : -4))); sys.mute = false; paintTray();
    clearTimeout(wheelT); wheelT = setTimeout(() => invoke("shell_volume", { vol: sys.vol, mute: false }), 120);
  }
  async function refreshSys() { try { sys = await invoke("shell_sys"); paintTray(); } catch { } }
  async function refreshStore() {
    mon.st = null;
    shield = await Apex.store.get("shieldsum", null);
    const sites = await Apex.store.get("sites", []), st = await Apex.store.get("monstate", {});
    mon = { total: sites.length, up: sites.filter(s => st[s.url]?.up).length };
    paintTray();
  }

  // ------------------------------------------------------------ menús (la ventana crece hacia arriba mientras están abiertos)
  const panel = $("panel");
  async function openPanel(anchor, height, content, cls = "") {
    await invoke("shell_bar_panel", { px: height + 20 });
    panel.className = cls; panel.replaceChildren(...[].concat(content)); panel.classList.add("open");
    const r = anchor.getBoundingClientRect(), w = panel.offsetWidth;
    panel.style.left = (cls === "wk" ? 0 : Math.max(8, Math.min(window.innerWidth - w - 8, r.left + r.width / 2 - w / 2))) + "px";
  }
  function closePanel() { if (!panel.classList.contains("open")) return; panel.className = ""; invoke("shell_bar_panel", { px: 0 }); }
  document.addEventListener("mousedown", e => { if (!panel.contains(e.target) && !e.target.closest("#tray,#tasks,#start")) closePanel(); });
  window.addEventListener("blur", () => setTimeout(() => { if (!document.hasFocus()) closePanel(); }, 80));
  document.addEventListener("keydown", e => { if (e.key === "Escape") closePanel(); });
  const item = (ic, t, fn, cls = "") => h("button", { class: "it " + cls, onclick: () => { closePanel(); fn(); } }, icon(ic), t);

  function taskMenu(t, anchor) {
    openPanel(anchor, 230, [h("div", { class: "ttl ell" }, t.title.toLowerCase().slice(0, 40)),
      item("eye", "traer al frente", () => invoke("shell_window", { action: "activate", hwnd: t.hwnd })),
      item("list", "minimizar", () => invoke("shell_window", { action: "minimize", hwnd: t.hwnd })),
      h("div", { class: "wsmove" }, h("span", null, "mover a"), ...[1, 2, 3, 4].map(n => h("button", { class: "wsb" + (n === (t.ws || 1) ? " on" : ""), onclick: () => { closePanel(); invoke("shell_ws", { action: "move", n, hwnd: t.hwnd }); } }, String(n)))),
      h("div", { class: "sep" }), item("x", "cerrar ventana", () => invoke("shell_window", { action: "close", hwnd: t.hwnd }), "d")]);
  }
  function powerMenu(anchor) {
    const pw = a => () => invoke("shell_power", { action: a }).catch(e => Apex.flash(String(e), true));
    openPanel(anchor, 330, [h("div", { class: "ttl" }, "energía"),
      item("lock", "bloquear (win+l)", pw("lock")), item("clock", "suspender", pw("sleep")), item("user", "cerrar sesión", pw("logoff")),
      item("scan", "reiniciar", pw("restart")), item("power", "apagar", pw("shutdown"), "d"), h("div", { class: "sep" }),
      item("gear", "ajustes de apex", () => invoke("show_main", { page: "settings" })),
      item("home", "volver a la interfaz de windows", () => invoke("shell_disable"))]);
  }
  function volumeMenu(anchor) {
    if (sys.vol < 0) return;
    const lbl = h("span", { class: "mono" }, sys.vol + "%");
    const r = h("input", { type: "range", min: 0, max: 100, value: sys.vol });
    r.oninput = () => { lbl.textContent = r.value + "%"; sys.vol = +r.value; sys.mute = false; invoke("shell_volume", { vol: sys.vol, mute: false }); paintTray(); };
    openPanel(anchor, 130, [h("div", { class: "ttl" }, "volumen"), h("div", { style: "display:flex;gap:10px;align-items:center;padding:0 8px" }, r, lbl),
      item(sys.mute ? "vol" : "mute", sys.mute ? "activar sonido" : "silenciar", () => { sys.mute = !sys.mute; invoke("shell_volume", { mute: sys.mute }); paintTray(); })]);
  }
  function calendar(anchor) {
    const now = new Date(), y = now.getFullYear(), m = now.getMonth();
    const first = (new Date(y, m, 1).getDay() + 6) % 7, days = new Date(y, m + 1, 0).getDate(), prev = new Date(y, m, 0).getDate();
    const cells = ["l", "m", "m", "j", "v", "s", "d"].map(d => h("div", { class: "h" }, d));
    for (let i = 0; i < 42; i++) { const d = i - first + 1; cells.push(h("div", { class: d < 1 || d > days ? "o" : d === now.getDate() ? "t" : "" }, String(d < 1 ? prev + d : d > days ? d - days : d))); }
    openPanel(anchor, 320, [h("div", { class: "ttl" }, now.toLocaleDateString("es-AR", { weekday: "long", day: "numeric", month: "long", year: "numeric" }).toLowerCase()), h("div", { class: "cal" }, cells)]);
  }



  // ------------------------------------------------------------ bandeja: íconos de las otras apps
  let trayItems = [];
  const trayCache = new Map();
  function rgbaCanvas(ic) {
    let c = trayCache.get(ic.rgba);
    if (!c) {
      const raw = Uint8ClampedArray.from(atob(ic.rgba), ch => ch.charCodeAt(0));
      c = document.createElement("canvas"); c.width = ic.w; c.height = ic.h; c.getContext("2d").putImageData(new ImageData(raw, ic.w, ic.h), 0, 0);
      if (trayCache.size > 200) trayCache.clear(); trayCache.set(ic.rgba, c);
    }
    const out = document.createElement("canvas"); out.width = c.width; out.height = c.height; out.getContext("2d").drawImage(c, 0, 0); return out;
  }
  const trayClick = (t, button) => { closePanel(); invoke("tray_click", { key: t.key, button }).catch(e => Apex.flash(String(e), true)); };
  function paintSysTray() {
    $("systray").replaceChildren(...trayItems.map(t => h("button", { class: "ti", title: t.tip || "",
      onclick: () => trayClick(t, "left"), ondblclick: () => trayClick(t, "double"), oncontextmenu: e => { e.preventDefault(); trayClick(t, "right"); } },
      t.icon ? rgbaCanvas(t.icon) : glyph(t.tip))));
  }
  if (Apex.T) Apex.T.event.listen("tray", e => { trayItems = e.payload || []; paintSysTray(); });
  invoke("tray_items").then(r => { trayItems = r || []; paintSysTray(); }).catch(() => { });

  // ------------------------------------------------------------ centro de notificaciones
  let notices = [], unread = 0, toastT = 0;
  const ago = t => { const m = Math.round((Date.now() - t) / 60000); return m < 1 ? "recién" : m < 60 ? `hace ${m} min` : new Date(t).toLocaleTimeString("es-AR", { hour: "2-digit", minute: "2-digit", hour12: false }); };
  const noticeEl = (n, small) => h("div", { class: "nt" }, h("div", { class: "na" }, h("b", null, n.app), h("span", null, ago(n.at))),
    n.title ? h("div", { class: "nh" }, n.title) : null, h("div", { class: "nb" + (small ? " clip" : "") }, n.text),
    small ? null : h("button", { class: "nx", title: "borrar", onclick: () => { invoke("notices_clear", { id: n.id }); notices = notices.filter(x => x.id !== n.id); noticesMenu($("bell")); paintBell(); } }, "×"));
  function paintBell() { const b = $("bell"); if (b) b.lastChild.textContent = unread ? String(unread) : ""; b?.classList.toggle("has", unread > 0); }
  function noticesMenu(anchor) {
    unread = 0; paintBell(); clearTimeout(toastT);
    openPanel(anchor, Math.min(560, 110 + notices.length * 78), [h("div", { class: "ttl" }, `notificaciones · ${notices.length}`),
      h("div", { class: "nlist" }, notices.length ? notices.slice(0, 40).map(n => noticeEl(n)) : [h("div", { class: "s", style: "padding:8px" }, "sin notificaciones")]),
      notices.length ? h("div", { class: "sep" }) : null,
      notices.length ? item("x", "borrar todo", () => { invoke("notices_clear", { id: null }); notices = []; paintBell(); }) : null]);
  }
  function toast(n) {
    if (MON !== 0 || Apex.pref.get("dnd", false) || panel.classList.contains("open")) return;
    openPanel($("bell"), 120, [h("div", { class: "toast", onclick: () => noticesMenu($("bell")) }, noticeEl(n, true))], "toastp");
    clearTimeout(toastT); toastT = setTimeout(() => { if (panel.classList.contains("toastp")) closePanel(); }, 6000);
  }
  if (Apex.T) Apex.T.event.listen("notice", e => { notices.unshift(e.payload); notices = notices.slice(0, 100); unread++; paintBell(); toast(e.payload); });
  invoke("notices_list").then(r => { notices = r || []; paintBell(); }).catch(() => { });


  // ------------------------------------------------------------ espacios de trabajo 1 a 4 (como kali)
  function paintWs() {
    const used = new Set(allTasks.map(t => t.ws || 1));
    $("ws").replaceChildren(...[1, 2, 3, 4].map(n => h("button", { class: "wsb" + (n === wsCur ? " on" : "") + (used.has(n) ? " used" : ""), title: `espacio ${n} (win+ctrl+${n})`,
      onclick: () => invoke("shell_ws", { action: "switch", n, hwnd: null }) }, String(n))));
  }
  if (Apex.T) Apex.T.event.listen("workspace", e => { wsCur = +e.payload || 1; setTasks(allTasks); paintTasks(); });
  invoke("shell_ws", { action: "get", n: 1, hwnd: null }).then(n => { wsCur = n || 1; setTasks(allTasks); paintTasks(); }).catch(() => paintWs());

  // ------------------------------------------------------------ ajustes rápidos
  async function quickMenu(anchor) {
    const body = h("div", { class: "qs" }, h("div", { class: "s", style: "padding:8px" }, "leyendo…"));
    openPanel(anchor, 330, [h("div", { class: "ttl" }, "ajustes rápidos"), body]);
    const [bri, radios] = await Promise.all([Apex.ps("bright").catch(() => -1), Apex.ps("radios").catch(() => [])]);
    const rs = Array.isArray(radios) ? radios : [];
    const radio = kind => rs.find(r => r.kind === kind);
    const tile = (ic, name, on, fn, sub) => h("button", { class: "qt" + (on ? " on" : ""), onclick: fn }, icon(ic), h("span", null, name), sub ? h("small", null, sub) : null);
    const setRadio = async (kind, on) => { try { await Apex.ps("radios", [kind, on ? "On" : "Off"]); } catch (e) { Apex.flash(String(e), true); } quickMenu(anchor); };
    const wifi = radio("WiFi"), bt = radio("Bluetooth"), allOff = rs.length && rs.every(r => r.state !== "On");
    body.replaceChildren(
      h("div", { class: "qg" },
        wifi ? tile("wifi", "wifi", wifi.state === "On", () => setRadio("WiFi", wifi.state !== "On")) : null,
        bt ? tile("bt", "bluetooth", bt.state === "On", () => setRadio("Bluetooth", bt.state !== "On")) : null,
        rs.length ? tile("plane", "modo avión", allOff, async () => { for (const r of rs) await Apex.ps("radios", [r.kind, allOff ? "On" : "Off"]).catch(() => { }); quickMenu(anchor); }) : null,
        tile("camera", "captura", false, () => { closePanel(); setTimeout(() => invoke("capture").catch(e => Apex.flash(String(e), true)), 250); }, "win+shift+s"),
        tile("bell", "no molestar", Apex.pref.get("dnd", false), () => { Apex.pref.set("dnd", !Apex.pref.get("dnd", false)); paintTray(); quickMenu(anchor); }),
        tile("gear", "configuración", false, () => { closePanel(); Apex.openUri("ms-settings:"); })),
      bri >= 0 ? h("div", { class: "qb" }, icon("sun"), (() => { const r = h("input", { type: "range", min: 0, max: 100, value: bri }); let t = 0;
        r.oninput = () => { clearTimeout(t); t = setTimeout(() => Apex.ps("bright", [r.value]).catch(() => { }), 150); }; return r; })()) : h("div", { class: "s", style: "padding:6px 8px" }, "brillo: esta pantalla no permite cambiarlo desde windows"));
  }

  // ------------------------------------------------------------ paneles de la bandeja
  const row = (left, right, cls = "") => h("div", { class: "kvr " + cls }, h("span", null, left), h("b", null, right));
  function shieldMenu(anchor) {
    const sc = shield?.score;
    openPanel(anchor, 300, [h("div", { class: "ttl" }, "escudo del pc"),
      h("div", { class: "big", style: `color:${levelCol(sc == null ? null : sc >= 80 ? 0 : sc >= 55 ? 2 : 3)}` }, sc == null ? "--" : sc + "/100"),
      h("div", { class: "s" }, shield ? `${shield.issues} puntos para corregir · revisado ${Apex.fmtDate(shield.at)}` : "todavía no se revisó"),
      ...(shield?.top || []).slice(0, 4).map(x => h("div", { class: "iss" }, h("div", { class: "dot", style: `background:${levelCol(x.lvl)}` }), x.t)),
      h("div", { class: "sep" }), item("shield", "ver el escudo completo", () => invoke("show_main", { page: "shield" }))]);
  }
  async function sitesMenu(anchor) {
    const sites = await Apex.store.get("sites", []), st = await Apex.store.get("monstate", {});
    openPanel(anchor, 120 + Math.min(sites.length, 8) * 30, [h("div", { class: "ttl" }, "mis sistemas"),
      ...(sites.length ? sites.slice(0, 8).map(s => { const x = st[s.url]; return h("div", { class: "iss" }, h("div", { class: "dot", style: `background:${!x ? Apex.P.muted : x.up ? Apex.P.primary : Apex.P.danger}` }), h("span", { class: "grow" }, s.name), h("span", { class: "s" }, !x ? "--" : x.up ? x.ms + " ms" : "caído")); })
        : [h("div", { class: "s", style: "padding:4px 8px" }, "sin sistemas: agregalos con el + del escritorio")]),
      h("div", { class: "sep" }), item("radar", "abrir mis sistemas", () => invoke("show_main", { page: "systems" }))]);
  }
  function batteryMenu(anchor) {
    const t = sys.secs > 0 ? `${Math.floor(sys.secs / 3600)} h ${Math.round(sys.secs % 3600 / 60)} min` : sys.ac ? "enchufada" : "calculando…";
    openPanel(anchor, 200, [h("div", { class: "ttl" }, "batería"), h("div", { class: "big" }, sys.battery + "%"),
      h("div", { class: "bat" }, h("div", { style: `width:${sys.battery}%;background:${sys.battery < 15 ? Apex.P.danger : sys.battery < 30 ? Apex.P.accent : Apex.P.primary}` })),
      row(sys.ac ? "cargando" : "restante", t), h("div", { class: "sep" }), item("gear", "opciones de energía", () => Apex.openUri("ms-settings:powersleep"))]);
  }
  async function netMenu(anchor) {
    const body = h("div", null, h("div", { class: "s", style: "padding:6px 8px" }, "leyendo la red…"));
    openPanel(anchor, 470, [h("div", { class: "ttl" }, "red"), body]);
    let n; try { n = await Apex.ps("net"); } catch (e) { body.replaceChildren(h("div", { class: "s c-bad" }, String(e))); return; }
    if (!n) return;
    const connect = async (ssid, key) => {
      body.replaceChildren(h("div", { class: "s", style: "padding:6px 8px" }, `conectando a ${ssid}…`));
      try { const r = await Apex.ps("wifi", [ssid, key || ""]); Apex.flash(r?.ok ? `conectado a ${ssid}` : (r?.msg || "no se pudo conectar"), !r?.ok); } catch (e) { Apex.flash(String(e), true); }
      setTimeout(() => { refreshSys(); netMenu(anchor); }, 2500);
    };
    const ask = net => { const k = h("input", { class: "field", type: "password", placeholder: `clave de ${net.ssid}` });
      k.onkeydown = e => { if (e.key === "Enter") connect(net.ssid, k.value); };
      body.replaceChildren(h("div", { class: "s", style: "padding:4px 8px 8px" }, "red nueva: la clave se guarda en windows, no en apex"), k,
        h("div", { style: "display:flex;gap:6px;margin-top:8px" }, item("check", "conectar", () => connect(net.ssid, k.value)), item("x", "volver", () => netMenu(anchor)))); setTimeout(() => k.focus(), 30); };
    body.replaceChildren(
      row(n.wifi && n.ssid ? "wifi" : "conexión", n.ssid || n.name || (sys.online ? "conectado" : "sin red")),
      n.signal >= 0 ? row("señal", n.signal + "%") : null, n.ipv4 ? row("ip local", n.ipv4) : null, n.gw ? row("router", n.gw) : null,
      n.dns?.length ? row("dns", n.dns.slice(0, 2).join(" · ")) : null,
      n.networks?.length ? h("div", { class: "ttl", style: "margin-top:8px" }, "redes cercanas") : null,
      h("div", { class: "nets" }, (n.networks || []).map(w => h("button", { class: "it" + (w.ssid === n.ssid ? " on" : ""), onclick: () => w.ssid === n.ssid ? null : w.known || !w.secure ? connect(w.ssid) : ask(w) },
        h("span", { class: "sig" }, "▂▄▆█".slice(0, Math.max(1, Math.ceil(w.signal / 25)))), h("span", { class: "grow" }, w.ssid), h("span", { class: "s" }, w.ssid === n.ssid ? "conectado" : w.known ? "guardada" : w.secure ? "🔒" : "abierta")))),
      h("div", { class: "sep" }), item("gear", "configuración de red", () => Apex.openUri("ms-settings:network")));
  }
  if (Apex.T) Apex.T.event.listen("open-panel", e => {
    const map = { net: [netMenu, "red"], battery: [batteryMenu, "batería"], shield: [shieldMenu, "escudo"], sites: [sitesMenu, "sistemas"], power: [powerMenu, "apagar"] };
    const [fn, title] = map[e.payload] || []; if (!fn) return;
    const a = [...document.querySelectorAll("#tray button")].find(b => (b.title || "").includes(title) || b.textContent.includes(title)) || $("tray");
    fn(a);
  });

  // ------------------------------------------------------------ menú de aplicaciones (estilo whisker de kali)
  const loadApps = async () => {
    let apps = []; try { apps = JSON.parse(localStorage.getItem("apx_apps") || "[]"); } catch { }
    if (!apps.length || Date.now() - (+localStorage.getItem("apx_apps_at") || 0) > 86400000) {
      try { const r = await Apex.ps("apps"); apps = (Array.isArray(r) ? r : []).filter(a => a.n && a.id && !/uninstall|desinstalar|readme|léame|help/i.test(a.n));
        localStorage.setItem("apx_apps", JSON.stringify(apps)); localStorage.setItem("apx_apps_at", Date.now()); } catch { }
    }
    return apps.sort((a, b) => a.n.localeCompare(b.n, "es"));
  };
  const SYS = [["archivos", "folder", "files"], ["terminal", "term", "terminal"], ["administrador de tareas", "cpu", "taskmgr"], ["panel de control", "gear", "control"], ["captura de pantalla", "camera", "capture"]];
  async function startMenu() {
    if (panel.classList.contains("wk")) return closePanel();
    const apps = await loadApps(), items = h("div", { class: "items" }), cats = h("div", { class: "cats" });
    const run = fn => () => { closePanel(); fn(); };
    const appRow = a => h("button", { class: "row2", onclick: run(() => Apex.openApp(a.id, a.n).catch(e => Apex.flash(String(e), true))) }, glyph(a.n), h("span", { class: "nm" }, a.n));
    const toolRow = x => h("button", { class: "row2", onclick: run(() => invoke("show_main", { page: x.to })) }, icon(x.ic), h("span", { class: "nm" }, x.n), x.cat ? h("span", { class: "c" }, x.cat.slice(0, 2)) : null);
    const sysRow = ([n, ic, t]) => h("button", { class: "row2", onclick: run(() => t === "capture" ? setTimeout(() => invoke("capture"), 250) : invoke("open_target", { kind: "sys", target: t })) }, icon(ic), h("span", { class: "nm" }, n));
    const groups = [
      ["★", "favoritas", "eye", () => { const p = pins(); return p.length ? p.map(appRow) : [h("div", { class: "s", style: "padding:10px" }, "fijá apps con ctrl+enter en el lanzador (alt+espacio)")]; }],
      ["∗", "todas las apps", "list", () => apps.map(appRow)],
      ...ApexMenu.map(([num, cat, ic, list]) => [num, cat, ic, () => list.map(([n, ic2, to]) => toolRow({ n, ic: ic2, to }))]),
      ["··", "sistema", "cpu", () => SYS.map(sysRow)],
    ];
    const show = (g, row) => { for (const r of cats.children) r.classList.toggle("on", r === row); items.replaceChildren(...g[3]()); items.scrollTop = 0; };
    cats.replaceChildren(...groups.map(g => { const row = h("button", { class: "row2", onmouseenter: () => show(g, row), onclick: () => show(g, row) }, h("span", { class: "num" }, g[0]), h("span", { class: "nm" }, g[1])); return row; }));
    const q = h("input", { placeholder: "buscar apps y herramientas…", oninput: () => {
      const t = q.value.trim().toLowerCase(); if (!t) return show(groups[0], cats.children[0]);
      for (const r of cats.children) r.classList.remove("on");
      items.replaceChildren(...apps.filter(a => a.n.toLowerCase().includes(t)).slice(0, 30).map(appRow), ...ApexMenuItems.filter(x => (x.n + x.cat).toLowerCase().includes(t)).map(toolRow), ...SYS.filter(x => x[0].includes(t)).map(sysRow));
    }, onkeydown: e => { if (e.key === "Enter") items.querySelector(".row2")?.click(); if (e.key === "Escape") closePanel(); } });
    const user = (localStorage.getItem("apx_user") || "apex").toLowerCase();
    const pw = a => () => { closePanel(); invoke("shell_power", { action: a }).catch(e => Apex.flash(String(e), true)); };
    const bb = (ic, t, fn) => h("button", { title: t, onclick: fn }, icon(ic));
    await openPanel($("start"), 520, [
      h("div", { class: "top" }, h("div", { class: "who" }, h("span", { class: "b" }, "("), h("span", { class: "u" }, user + "㉿apex"), h("span", { class: "b" }, ")")), q),
      h("div", { class: "mid" }, items, cats),
      h("div", { class: "bot" }, h("div", { class: "grow" }, `${apps.length} apps · ${ApexMenuItems.length} herramientas`),
        bb("gear", "ajustes de apex", run(() => invoke("show_main", { page: "settings" }))), bb("lock", "bloquear", pw("lock")), bb("clock", "suspender", pw("sleep")),
        bb("user", "cerrar sesión", pw("logoff")), bb("scan", "reiniciar", pw("restart")), bb("power", "apagar", pw("shutdown")))], "wk");
    show(groups[pins().length ? 0 : 2], cats.children[pins().length ? 0 : 2]); setTimeout(() => q.focus(), 30);
  }

  // ------------------------------------------------------------ arranque
  $("start").onclick = () => startMenu();
  $("quick").replaceChildren(...SYS.slice(0, 2).map(([n, ic, t]) => h("button", { title: n, onclick: () => invoke("open_target", { kind: "sys", target: t }) }, icon(ic))),
    h("button", { title: "panel de apex", onclick: () => invoke("show_main", { page: "home" }) }, icon("shield")));
  if (Apex.T) Apex.T.event.listen("start-menu", () => startMenu());
  $("peek").onclick = () => invoke("shell_desktop");
  let pendingPaint = 0;
  const setTasks = list => { allTasks = list || []; tasks = allTasks.filter(t => (t.ws || 1) === wsCur); paintWs(); };
  if (Apex.T) Apex.T.event.listen("tasks", e => { setTasks(e.payload); if (!pendingPaint) pendingPaint = requestAnimationFrame(() => { pendingPaint = 0; paintTasks(); }); });
  invoke("shell_tasks").then(t => { setTasks(t); paintTasks(); }).catch(() => { });
  paintPins(); paintTray(); refreshSys(); refreshStore();
  setInterval(tickClock, 10000); setInterval(refreshSys, 20000); setInterval(refreshStore, 60000);
  document.addEventListener("contextmenu", e => e.preventDefault());
})();
