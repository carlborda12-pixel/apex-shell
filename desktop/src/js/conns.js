// Conexiones en vivo: qué programa habla con qué país, y cortarle internet a uno.
"use strict";
const Conns = (() => {
  const { h, icon, note, label, btn, head, loading } = Apex;
  let list = [], seen = new Map(), timer = 0, sel = null, appFilter = null, rules = [], firstCountry = [];
  const listeners = new Set();

  /** Una lectura de conexiones; acumula por proceso y país durante la sesión. */
  async function poll() {
    await Geo.load();
    const raw = await Apex.invoke("net_conns").catch(() => Apex.ps("conns").catch(() => null));
    list = Array.isArray(raw) ? raw : raw ? [raw] : [];
    for (const c of list) {
      c.cc = c.ra.includes(":") ? "??" : Apex.isPrivateIp(c.ra) ? "LAN" : Geo.country(c.ra);
      const key = `${c.name}|${c.ra}`;
      if (!seen.has(key)) {
        seen.set(key, { name: c.name, desc: c.desc, path: c.path, ra: c.ra, rp: c.rp, cc: c.cc, first: Date.now() });
        if (c.cc !== "LAN" && c.cc !== "??" && ![...seen.values()].some(v => v !== seen.get(key) && v.cc === c.cc)) firstCountry.push({ cc: c.cc, app: c.desc || c.name, t: Date.now() });
      }
      seen.get(key).last = Date.now();
    }
    listeners.forEach(f => f());
  }

  // con la ventana oculta (en la bandeja o detrás de la barra) no se consulta nada
  function start() { if (!timer && document.visibilityState !== "hidden") { poll(); timer = setInterval(poll, 5000); } }
  function stop() { clearInterval(timer); timer = 0; }

  function byCountry() {
    const m = new Map();
    for (const v of seen.values()) {
      if (v.cc === "LAN") continue;
      if (appFilter && v.name !== appFilter) continue;
      const c = m.get(v.cc) || { code: v.cc, hits: 0, apps: new Map(), ips: new Set() };
      c.hits++; c.apps.set(v.desc || v.name, (c.apps.get(v.desc || v.name) || 0) + 1); c.ips.add(v.ra);
      m.set(v.cc, c);
    }
    return [...m.values()].sort((a, b) => b.hits - a.hits);
  }
  function byApp() {
    const m = new Map();
    for (const v of seen.values()) {
      const a = m.get(v.name) || { name: v.name, desc: v.desc, path: v.path, hits: 0, live: 0, countries: new Set() };
      a.hits++; if (v.cc !== "LAN") a.countries.add(v.cc); if (Date.now() - v.last < 7000) a.live++;
      m.set(v.name, a);
    }
    return [...m.values()].sort((a, b) => b.live - a.live || b.hits - a.hits);
  }

  async function loadRules() { const r = await Apex.ps("rules").catch(() => []); rules = Array.isArray(r) ? r : r ? [r] : []; }

  async function block(app) {
    if (!app.path) { Apex.flash("no se conoce la ruta de ese programa (es del sistema)", true); return; }
    Apex.flash("> windows te va a pedir permiso de administrador");
    const r = await Apex.ps("block", [app.path, app.desc || app.name]).catch(e => String(e));
    if (r === true) { Apex.flash(`> ${app.desc || app.name} sin internet`); await loadRules(); }
    else Apex.flash(r === "cancelado" ? "cancelado" : "no se pudo crear la regla", true);
  }
  async function unblock(rule) {
    const r = await Apex.ps("unblock", [rule]).catch(() => false);
    if (r === true) { Apex.flash("> regla quitada"); await loadRules(); } else Apex.flash("no se pudo quitar", true);
  }

  function render(root) {
    const map = new ConnMap({ onSelect: code => { sel = code; paintDetail(); } });
    const stats = h("div", { class: "s" });
    const chips = h("div", { class: "btns" });
    const detail = h("div");
    const countries = h("div", { class: "card" });
    const apps = h("div", { class: "card" });
    const rulesBox = h("div");
    root.replaceChildren(head("conexiones", "接続", h("span", { class: "tag c-ok" }, "en vivo")),
      h("div", { class: "s", style: "margin:-8px 0 12px" }, "lo que tu pc está hablando con internet ahora · el país se calcula en la pc, sin enviar ips a nadie"),
      chips, h("div", { class: "card", style: "margin-top:10px;padding:10px" }, map.c), h("div", { style: "margin-top:6px" }, stats), detail,
      h("div", { class: "grid2", style: "margin-top:8px" }, h("div", null, label("países"), countries), h("div", null, label("programas"), apps)),
      label("programas sin internet (firewall de windows)"), rulesBox,
      h("div", { class: "s center", style: "margin-top:16px" }, "el país es el del servidor: con cdns (cloudflare, akamai) suele marcar el más cercano, no la sede de la empresa"));

    function paintDetail() {
      detail.replaceChildren();
      if (!sel) return;
      const c = byCountry().find(x => x.code === sel); if (!c) return;
      detail.append(h("div", { class: "card", style: "margin-top:10px" },
        h("div", { class: "row" }, h("div", { style: "font-size:22px" }, World.flag(sel)), h("div", { class: "grow" }, h("div", { class: "t" }, World.name(sel)), h("div", { class: "s" }, `${c.hits} conexiones · ${c.ips.size} servidores`)), btn("cerrar", "", () => { sel = null; map.sel = null; paintDetail(); })),
        h("div", { class: "s", style: "margin-top:8px" }, [...c.apps.entries()].sort((a, b) => b[1] - a[1]).map(([a, n]) => `${a} (${n})`).join(" · ")),
        h("div", { class: "s sel", style: "margin-top:4px" }, [...c.ips].slice(0, 12).join("  "))));
    }

    function paint() {
      const cs = byCountry(), as = byApp();
      const total = cs.reduce((s, c) => s + c.hits, 0) || 1;
      const abroad = cs.filter(c => c.code !== "AR").reduce((s, c) => s + c.hits, 0);
      stats.textContent = `${cs.length} países · ${seen.size} conexiones vistas · ${Math.round(abroad * 100 / total)}% fuera de argentina · ${list.length} activas ahora`;
      map.set(cs.map(c => ({ code: c.code, hits: c.hits })));
      chips.replaceChildren(h("button", { class: "chip" + (appFilter ? "" : " on"), onclick: () => { appFilter = null; paint(); } }, "todas"),
        ...as.slice(0, 8).map(a => h("button", { class: "chip" + (appFilter === a.name ? " on" : ""), onclick: () => { appFilter = a.name; paint(); } }, a.desc || a.name)));
      countries.replaceChildren(...(cs.length ? cs.slice(0, 20).map(c => h("div", { class: "row", style: "padding:6px 2px;cursor:pointer", onclick: () => { sel = c.code; map.sel = c.code; paintDetail(); } },
        h("div", { style: "width:26px;font-size:17px" }, World.flag(c.code)),
        h("div", { class: "grow" }, h("div", { class: "t ell" }, World.name(c.code)), h("div", { class: "bar", style: "margin-top:5px" }, h("i", { style: `width:${Math.max(3, c.hits * 100 / cs[0].hits)}%;background:${c.code === "AR" ? Apex.P.primary : Apex.P.secondary}` }))),
        h("div", { class: "s", style: "width:44px;text-align:right" }, Math.round(c.hits * 100 / total) + "%"))) : [h("div", { class: "empty" }, "esperando conexiones…")]));
      apps.replaceChildren(...(as.length ? as.slice(0, 18).map(a => h("div", { class: "row", style: "padding:6px 2px" },
        h("div", { class: "ico", style: `color:${a.live ? Apex.P.primary : Apex.P.muted};width:32px;height:32px` }, icon("cpu", 15)),
        h("div", { class: "grow" }, h("div", { class: "t ell" }, a.desc || a.name), h("div", { class: "s ell" }, `${a.live} activas · ${a.countries.size} países · ${[...a.countries].slice(0, 6).map(World.flag).join(" ")}`)),
        a.path ? btn("sin internet", "d", () => block(a)) : null)) : [h("div", { class: "empty" }, "…")]));
      if (sel) paintDetail();
    }
    async function paintRules() {
      await loadRules();
      rulesBox.replaceChildren(rules.length ? h("div", { class: "card" }, rules.map(r => h("div", { class: "row", style: "padding:6px 0" }, h("div", { class: "grow" }, h("div", { class: "t" }, r.rule.replace("ApexDeck: bloquear ", "")), h("div", { class: "s ell sel" }, r.path)), btn("devolver internet", "t", async () => { await unblock(r.rule); paintRules(); }))))
        : h("div", { class: "empty" }, "ningún programa bloqueado · usá \"sin internet\" en la lista de programas"));
    }
    listeners.clear(); listeners.add(paint);
    paint(); paintRules(); start();
  }

  return { render, start, stop, poll, byCountry, byApp, takeFirstCountries: () => firstCountry.splice(0), count: () => seen.size };
})();
