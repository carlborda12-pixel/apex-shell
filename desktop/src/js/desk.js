// Escritorio del modo interfaz. Nada se anima: el mapa se redibuja cada minuto y el reloj cada 10 s.
// El escudo se revisa al arrancar (si la última revisión tiene más de 6 h) y el monitor de sistemas cada hora.
"use strict";
(() => {
  const { h, icon, ring, label, btn, invoke, store } = Apex;
  Apex.applyPalette(Apex.pref.get("palette", "netrunner"));
  const $ = id => document.getElementById(id);
  const map = new ConnMap({ still: true, mini: true });
  $("map").append(map.c);
  const seen = new Map(), feed = []; let primed = false;

  function tick() {
    const d = new Date(), t = d.toLocaleTimeString("es-AR", { hour: "2-digit", minute: "2-digit", hour12: false }).split(":");
    $("clock").replaceChildren(t[0], h("span", null, ":"), t[1]);
    $("greet").textContent = Apex.greeting(d);
    $("date").textContent = d.toLocaleDateString("es-AR", { weekday: "long", day: "2-digit", month: "long" }).toLowerCase();
  }

  async function conns() {
    const raw = await invoke("net_conns").catch(() => []);
    const by = new Map();
    for (const c of raw || []) {
      const cc = Apex.isPrivateIp(c.ra) ? null : Geo.country(c.ra); if (!cc) continue;
      const x = by.get(cc) || { code: cc, hits: 0, apps: new Set() }; x.hits++; x.apps.add(c.name); by.set(cc, x);
      if (!seen.has(cc)) { seen.set(cc, Date.now()); if (primed) feed.unshift([`◎ ${World.flag(cc)} primera conexión a ${World.name(cc)} · ${c.name}`, Apex.P.secondary]); }
    }
    primed = true;
    const list = [...by.values()].sort((a, b) => b.hits - a.hits);
    map.set(list.map(x => ({ code: x.code, hits: x.hits })));
    feed.splice(6);
    $("feed").replaceChildren(
      h("div", null, h("b", { style: `color:${Apex.P.primary}` }, `${raw?.length || 0} conexiones`), ` · ${list.length} países · ${list.slice(0, 6).map(x => World.flag(x.code)).join(" ")}`),
      ...feed.map(([t, c]) => h("div", { style: `color:${c}` }, t)));
  }

  const pins = () => { try { return JSON.parse(localStorage.getItem("apx_pins") || "[]"); } catch { return []; } };
  async function side() {
    const sum = await store.get("shieldsum", null), sites = await store.get("sites", []), st = await store.get("monstate", {});
    const sc = sum?.score, col = sc == null ? Apex.P.muted : sc >= 80 ? Apex.P.primary : sc >= 55 ? Apex.P.accent : Apex.P.danger;
    const ps = pins();
    $("side").replaceChildren(
      h("div", { class: "card row click", onclick: () => invoke("show_main", { page: "shield" }) }, ring((sc ?? 0) / 100, col, sc == null ? "--" : String(sc), "escudo", 78, 6),
        h("div", { class: "grow" }, h("div", { class: "t" }, sc == null ? "revisando tu pc…" : sc >= 80 ? "protección alta" : sc >= 55 ? "protección media" : "protección baja"),
          h("div", { class: "s" }, sum ? `${sum.issues} puntos para corregir · ${Apex.fmtDate(sum.at)}` : "la primera revisión tarda unos segundos"))),
      label("mis sistemas"),
      h("div", { class: "card" }, sites.length ? sites.slice(0, 6).map(s => { const x = st[s.url]; const c = !x ? Apex.P.muted : !x.up ? Apex.P.danger : x.cert != null && x.cert < 14 ? Apex.P.accent : Apex.P.primary;
        return h("div", { class: "site" }, h("div", { class: "d", style: `background:${c}` }), h("span", { class: "ell" }, s.name), h("span", { class: "m" }, !x ? "--" : x.up ? x.ms + " ms" : "caído")); })
        : h("div", { class: "s" }, "agregalos en apex deck → mis sistemas")),
      label("accesos"),
      h("div", { class: "card" }, ps.length ? h("div", { class: "apps" }, ps.slice(0, 12).map(p => h("div", { class: "app", title: p.n, onclick: () => Apex.openApp(p.id).catch(e => Apex.flash(String(e), true)) },
        h("div", { class: "gl" }, p.n.trim()[0].toUpperCase()), h("div", { class: "n" }, p.n))))
        : h("div", { class: "s" }, "abrí el inicio (tecla windows), elegí una app y apretá ctrl+enter para fijarla acá y en la barra")),
      h("div", { class: "btns" }, btn("panel de apex", "t", () => invoke("show_main", { page: "home" })), btn("archivos", "", () => invoke("open_target", { kind: "sys", target: "files" }))));
  }

  // ------------------------------------------------------------ lo que había en el escritorio de windows
  const ficons = new Map(); let files = [], fsel = null, ffilter = "";
  const fgrid = h("div", { class: "fg" }), fcount = h("span", { class: "grow" });
  const fq = h("input", { placeholder: "filtrar…", oninput: () => { ffilter = fq.value.trim().toLowerCase(); paintFiles(); } });
  $("files").append(h("div", { class: "fh" }, h("span", { class: "b" }, "┌──("), h("span", { class: "u" }, "escritorio"), h("span", { class: "b" }, ")"), fcount, fq,
    h("button", { title: "abrir la carpeta del escritorio", onclick: () => invoke("open_target", { kind: "sys", target: "desktop" }) }, "carpeta")), fgrid);
  function ficon(it) {
    const k = it.path + "|" + it.mtime, ic = ficons.get(k);
    if (ic) { const c = h("canvas", { width: ic.w, height: ic.h }); c.getContext("2d").putImageData(ic.img, 0, 0); return c; }
    if (ic === undefined) {
      ficons.set(k, null);
      invoke("desktop_icon", { path: it.path }).then(r => { if (!r) return; const raw = Uint8ClampedArray.from(atob(r.rgba), c => c.charCodeAt(0)); ficons.set(k, { w: r.w, h: r.h, img: new ImageData(raw, r.w, r.h) }); paintFiles(); }).catch(() => { });
    }
    return h("div", { class: "gl" }, it.dir ? "dir" : (it.ext || "?").slice(0, 4));
  }
  function paintFiles() {
    const list = files.filter(f => !ffilter || f.name.toLowerCase().includes(ffilter));
    fcount.textContent = `${files.length} elementos`;
    fgrid.replaceChildren(...(list.length ? list.map(it => h("div", {
      class: "fi" + (fsel === it.path ? " on" : ""), title: `${it.name}${it.dir ? " · carpeta" : it.size ? " · " + Apex.fmtBytes(it.size) : ""}`,
      onclick: () => { fsel = it.path; paintFiles(); },
      ondblclick: () => invoke("desktop_open", { path: it.path }).catch(e => Apex.flash(String(e), true)),
    }, ficon(it), h("div", { class: "n" }, it.name))) : [h("div", { class: "empty" }, files.length ? "nada coincide" : "tu escritorio de windows está vacío")]));
  }
  async function loadFiles() {
    try { const r = await invoke("desktop_items"); if (JSON.stringify(r) !== JSON.stringify(files)) { files = r || []; paintFiles(); } } catch { }
  }
  document.addEventListener("keydown", e => { if (e.key === "Enter" && fsel && document.activeElement !== fq) invoke("desktop_open", { path: fsel }).catch(err => Apex.flash(String(err), true)); });

  async function shieldIfStale() {
    const sum = await store.get("shieldsum", null);
    if (!sum || Date.now() - sum.at > 6 * 3600000) { await Shield.scan(true); side(); }
  }

  window.addEventListener("storage", e => { if (e.key === "apx_pins") side(); if (e.key === "apx_p_name") tick(); if (e.key === "apx_p_palette") { Apex.applyPalette(Apex.pref.get("palette", "netrunner")); side(); conns(); } });
  document.addEventListener("contextmenu", e => e.preventDefault());
  tick(); side(); paintFiles(); loadFiles(); setInterval(loadFiles, 20000);
  Geo.load().then(conns);
  setInterval(tick, 10000); setInterval(conns, 60000); setInterval(side, 120000);
  setTimeout(shieldIfStale, 90000); setInterval(shieldIfStale, 3600000);
  Systems.startMonitor();
})();
