// Barra de tareas del modo interfaz. Se actualiza solo cuando Windows avisa que algo cambió;
// el resto (red, volumen, batería) se lee cada 20 s y el reloj cada 10 s.
"use strict";
(() => {
  const { h, icon, invoke } = Apex;
  Apex.applyPalette(Apex.pref.get("palette", "netrunner"));
  const $ = id => document.getElementById(id);
  const icons = new Map(), pending = new Set();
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
        icons.set(k, { w: r.w, h: r.h, img: new ImageData(raw, r.w, r.h) }); paintTasks();
      }).catch(() => { });
    }
    return glyph(t.title);
  }
  function paintTasks() {
    $("tasks").replaceChildren(...tasks.map(t => h("button", {
      class: "tk" + (t.active && !t.min ? " on" : "") + (t.min ? " min" : ""), title: t.title,
      onclick: () => invoke("shell_window", { action: "activate", hwnd: t.hwnd }),
      onauxclick: e => { if (e.button === 1) invoke("shell_window", { action: "close", hwnd: t.hwnd }); },
      oncontextmenu: e => { e.preventDefault(); taskMenu(t, e.currentTarget); },
    }, iconEl(t), h("span", { class: "nm" }, t.title))));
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
  function chip(dotLvl, text, title, onclick, extra) {
    return h("button", { title, onclick, ...extra }, dotLvl == null ? null : h("div", { class: "dot", style: `background:${levelCol(dotLvl)}` }), text);
  }
  function paintTray() {
    const sl = shield == null ? null : shield.score >= 80 ? 0 : shield.score >= 55 ? 2 : 3;
    const ml = !mon.total ? null : mon.up < mon.total ? 3 : 0;
    const volTxt = sys.vol < 0 ? "--" : sys.mute ? "mudo" : sys.vol + "%";
    const items = [
      chip(sl, shield == null ? "escudo" : String(shield.score), "escudo del pc", () => Apex.invoke("show_main", { page: "shield" })),
      mon.total ? chip(ml, `${mon.up}/${mon.total}`, "mis sistemas en línea", () => Apex.invoke("show_main", { page: "systems" })) : null,
      chip(sys.online ? 0 : 3, sys.online ? "red" : "sin red", sys.online ? "conectado a internet" : "sin internet", () => Apex.openUri("ms-settings:network")),
      chip(null, [icon(sys.mute ? "mute" : "vol"), volTxt], "volumen (rueda del mouse para cambiar)", e => volumeMenu(e.currentTarget), { onwheel: e => wheel(e) }),
      sys.battery >= 0 ? chip(sys.battery < 15 && !sys.ac ? 3 : sys.battery < 30 && !sys.ac ? 2 : null, [icon(sys.ac ? "plug" : "batt"), sys.battery + "%"], sys.ac ? "cargando" : "batería", () => Apex.openUri("ms-settings:batterysaver")) : null,
      h("button", { id: "clock", onclick: e => calendar(e.currentTarget) }, h("b", null, ""), h("span", null, "")),
      h("button", { title: "apagar, reiniciar, bloquear", onclick: e => powerMenu(e.currentTarget) }, icon("power")),
    ];
    $("tray").replaceChildren(...items); tickClock();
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
    openPanel(anchor, 190, [h("div", { class: "ttl ell" }, t.title.toLowerCase().slice(0, 40)),
      item("eye", "traer al frente", () => invoke("shell_window", { action: "activate", hwnd: t.hwnd })),
      item("list", "minimizar", () => invoke("shell_window", { action: "minimize", hwnd: t.hwnd })),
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

  // ------------------------------------------------------------ menú de aplicaciones (estilo whisker de kali)
  const loadApps = async () => {
    let apps = []; try { apps = JSON.parse(localStorage.getItem("apx_apps") || "[]"); } catch { }
    if (!apps.length || Date.now() - (+localStorage.getItem("apx_apps_at") || 0) > 86400000) {
      try { const r = await Apex.ps("apps"); apps = (Array.isArray(r) ? r : []).filter(a => a.n && a.id && !/uninstall|desinstalar|readme|léame|help/i.test(a.n));
        localStorage.setItem("apx_apps", JSON.stringify(apps)); localStorage.setItem("apx_apps_at", Date.now()); } catch { }
    }
    return apps.sort((a, b) => a.n.localeCompare(b.n, "es"));
  };
  const SYS = [["archivos", "folder", "files"], ["terminal", "term", "terminal"], ["administrador de tareas", "cpu", "taskmgr"], ["panel de control", "gear", "control"]];
  async function startMenu() {
    if (panel.classList.contains("wk")) return closePanel();
    const apps = await loadApps(), items = h("div", { class: "items" }), cats = h("div", { class: "cats" });
    const run = fn => () => { closePanel(); fn(); };
    const appRow = a => h("button", { class: "row2", onclick: run(() => Apex.openApp(a.id, a.n).catch(e => Apex.flash(String(e), true))) }, glyph(a.n), h("span", { class: "nm" }, a.n));
    const toolRow = x => h("button", { class: "row2", onclick: run(() => invoke("show_main", { page: x.to })) }, icon(x.ic), h("span", { class: "nm" }, x.n), x.cat ? h("span", { class: "c" }, x.cat.slice(0, 2)) : null);
    const sysRow = ([n, ic, t]) => h("button", { class: "row2", onclick: run(() => invoke("open_target", { kind: "sys", target: t })) }, icon(ic), h("span", { class: "nm" }, n));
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
  if (Apex.T) Apex.T.event.listen("tasks", e => { tasks = e.payload || []; paintTasks(); });
  invoke("shell_tasks").then(t => { tasks = t || []; paintTasks(); }).catch(() => { });
  paintPins(); paintTray(); refreshSys(); refreshStore();
  setInterval(tickClock, 10000); setInterval(refreshSys, 20000); setInterval(refreshStore, 60000);
  document.addEventListener("contextmenu", e => e.preventDefault());
})();
