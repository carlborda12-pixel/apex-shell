// Apex Deck · panel, ajustes y navegación.
"use strict";
const Home = (() => {
  const { h, icon, ring, label, btn, head } = Apex;
  async function render(root) {
    const sc = Shield.score(), issues = Shield.issues();
    const sites = await Systems.sites(), st = await Systems.monState(), audits = await Apex.store.get("audits", []);
    const up = sites.filter(s => st[s.url]?.up).length;
    const now = new Date();
    const clock = h("div", { class: "mono", style: "font-size:56px;font-weight:700;letter-spacing:.04em;line-height:1" }, now.toLocaleTimeString("es-AR", { hour: "2-digit", minute: "2-digit", hour12: false }));
    const date = h("div", { class: "s", style: "letter-spacing:.2em" }, now.toLocaleDateString("es-AR", { weekday: "long", day: "2-digit", month: "long" }).toLowerCase());
    const map = new ConnMap({ mini: true });
    const cs = Conns.byCountry();
    map.set(cs.map(c => ({ code: c.code, hits: c.hits })));
    const ticker = h("div", { class: "ticker" });
    const tiles = [
      ["shield", "escudo del pc", sc == null ? "analizando…" : `${sc}/100 · ${issues ? issues + " para corregir" : "todo en orden"}`, sc == null ? 0 : sc >= 80 ? 0 : sc >= 55 ? 2 : 3, "shield"],
      ["globe", "conexiones", `${cs.length} países · ${Conns.count()} conexiones`, 0, "conns"],
      ["radar", "mis sistemas", sites.length ? `${up}/${sites.length} en línea` : "agregá tus sistemas", sites.length && up < sites.length ? 3 : 0, "systems"],
      ["flask", "laboratorio", "16 herramientas", 0, "lab"],
    ];
    root.replaceChildren(...[
      h("div", { class: "row", style: "gap:26px;align-items:flex-end;margin:6px 0 18px" }, h("div", null, clock, date), h("div", { class: "grow" }),
        h("div", { class: "s", style: "text-align:right" }, "alt+espacio abre el lanzador", h("br"), "apex deck · apextech")),
      h("div", { class: "grid2" },
        h("div", { class: "card row", style: "gap:20px;padding:18px" }, ring((sc ?? 0) / 100, sc == null ? Apex.P.muted : sc >= 80 ? Apex.P.primary : sc >= 55 ? Apex.P.accent : Apex.P.danger, sc == null ? "--" : String(sc), "escudo", 120),
          h("div", { class: "grow" }, h("div", { class: "t" }, sc == null ? "revisando tu pc…" : sc >= 80 ? "protección alta" : sc >= 55 ? "protección media" : "protección baja"),
            h("div", { class: "s" }, issues ? `${issues} puntos para corregir` : "sin puntos pendientes"), h("div", { class: "btns", style: "margin-top:10px" }, btn("ver escudo", "t", () => App.go("shield"))))),
        h("div", { class: "card", style: "padding:10px" }, map.c, h("div", { class: "s", style: "padding:6px 4px 0" }, cs.length ? `tu pc habló con ${cs.length} países · ${cs.slice(0, 5).map(c => World.flag(c.code)).join(" ")}` : "abrí conexiones para ver a qué países habla tu pc"))),
      h("div", { style: "margin-top:12px" }, ticker),
      label("accesos"),
      h("div", { class: "grid" }, tiles.map(([ic, t, s2, lvl, page]) => h("div", { class: "card click row" + (lvl >= 3 ? " bad" : lvl === 2 ? " warn" : ""), onclick: () => App.go(page) },
        h("div", { class: "ico", style: `color:${Apex.col(lvl)}` }, icon(ic)), h("div", { class: "grow" }, h("div", { class: "t" }, t), h("div", { class: "s ell" }, s2))))),
      audits.length ? label("últimas auditorías") : null,
      audits.length ? h("div", { class: "grid" }, audits.slice(0, 4).map(a => h("div", { class: "card row" }, h("div", { class: "mono", style: `font-size:26px;color:${/[AB]/.test(a.grade) ? Apex.P.primary : a.grade === "C" ? Apex.P.accent : Apex.P.danger}` }, a.grade), h("div", { class: "grow" }, h("div", { class: "t ell" }, a.name), h("div", { class: "s" }, Apex.fmtDate(a.at)))))) : null].filter(Boolean));
    // ticker con lo que ya sabemos (sin pedidos extra)
    const items = [];
    for (const c of Conns.takeFirstCountries().concat(Home._firsts || []).slice(-4)) items.push([`◎ primera conexión a ${World.name(c.cc)} · ${c.app}`, Apex.P.secondary]);
    for (const s of sites) { const x = st[s.url]; if (x) items.push(x.up ? [`▲ ${s.name} en línea · ${x.ms} ms`, Apex.P.primary] : [`▼ ${s.name} caído`, Apex.P.danger]); if (x?.cert != null && x.cert < 21) items.push([`cert de ${s.name} vence en ${x.cert} d`, Apex.P.accent]); }
    if (sc != null) items.push([`escudo ${sc}/100 · ${issues} puntos para corregir`, sc >= 80 ? Apex.P.primary : Apex.P.accent]);
    const kev = await Apex.store.get("kev", null);
    if (kev) { const lim = new Date(Date.now() - 10 * 86400000).toISOString().slice(0, 10); kev.vulnerabilities.filter(v => v.dateAdded >= lim).slice(0, 4).forEach(v => items.push([`${v.cveID.toLowerCase()} · ${v.vendorProject.toLowerCase()} ${v.product.toLowerCase()} · explotada`, Apex.P.accent])); }
    items.push([`${cs.length} países · ${Conns.count()} conexiones vistas desde que abriste apex deck`, Apex.P.muted]);
    const tk = h("div", { class: "tk", style: `animation-duration:${Math.max(30, items.length * 9)}s` }, items.map(([t, c]) => h("span", { style: `color:${c}` }, t + "   ◆")));
    ticker.append(tk);
    const tick = setInterval(() => { if (!clock.isConnected) return clearInterval(tick); clock.textContent = new Date().toLocaleTimeString("es-AR", { hour: "2-digit", minute: "2-digit", hour12: false }); }, 10000);
  }
  return { render };
})();

const Settings = (() => {
  const { h, label, btn, head, icon } = Apex;
  async function render(root) {
    let auto = null, sh = { active: false, registered: false };
    try { auto = await Apex.invoke("autostart", { mode: "status" }); } catch { }
    try { sh = await Apex.invoke("shell_status"); } catch { }
    const toggle = (t, on, fn) => h("div", { class: "card row click", onclick: fn }, h("div", { class: "grow t" }, t), h("span", { class: "tag " + (on ? "c-ok" : "c-mut") }, on ? "activado" : "apagado"));
    root.replaceChildren(head("ajustes", "設定"),
      label("tema"),
      h("div", { class: "grid" }, Object.entries(Apex.PALETTES).map(([id, p]) => h("div", { class: "card click row", style: Apex.pref.get("palette", "netrunner") === id ? `border-color:${p.primary}` : "", onclick: () => { Apex.applyPalette(id); render(root); } },
        h("div", { style: `width:34px;height:34px;border-radius:50%;background:${p.bg};border:2px solid ${p.primary};display:grid;place-items:center` }, h("div", { style: `width:12px;height:12px;border-radius:50%;background:${p.secondary}` })), h("div", { class: "t" }, p.label)))),
      label("interfaz de windows"),
      shellCard(sh, root),
      label("general"),
      h("div", { class: "grid2" },
        toggle("arrancar con windows (en la bandeja)", String(auto) === "true", async () => { try { await Apex.invoke("autostart", { mode: String(auto) === "true" ? "off" : "on" }); } catch (e) { Apex.flash(String(e), true); } render(root); }),
        toggle("avisos del monitor de sistemas", Apex.pref.get("monAlerts", true), () => { Apex.pref.set("monAlerts", !Apex.pref.get("monAlerts", true)); render(root); }),
        h("div", { class: "card" }, h("div", { class: "t" }, "lanzador"), h("div", { class: "s" }, "alt+espacio abre el buscador de apps y comandos desde cualquier lado")),
        h("div", { class: "card" }, h("div", { class: "t" }, "cerrar la ventana"), h("div", { class: "s" }, "apex deck sigue en la bandeja (al lado del reloj) para el monitor y el lanzador. para salir del todo: clic derecho en el ícono → salir"))),
      label("privacidad"),
      h("div", { class: "card" }, h("div", { class: "s", style: "line-height:1.8" }, "· los países de las conexiones se calculan en la pc, con una base incluida en la app", h("br"), "· apex deck no manda datos a apextech ni a nadie: solo consulta los sitios que vos revisás, cloudflare (dns y velocidad), rdap (whois) y cisa (vulnerabilidades)", h("br"), "· los informes y el historial quedan en tu carpeta de usuario")),
      label("acerca de"),
      h("div", { class: "card" }, h("div", { class: "t" }, "apex deck v1.1 · apextech · posadas, misiones"), h("div", { class: "s", style: "margin-top:6px;line-height:1.7" }, "países por ip: nro.net (cc by 4.0) · ip-location-db (cc0) · natural earth · i18n-iso-countries (mit) · jsqr (apache 2.0) · jetbrains mono y sora (ofl 1.1)"),
        h("div", { class: "btns", style: "margin-top:10px" }, btn("salir de apex deck", "d", () => Apex.invoke("quit_app")))));
  }
  function shellCard(sh, root) {
    const enable = () => Apex.sheet("usar apex como interfaz de windows", h("div", null,
      h("div", { class: "s", style: "line-height:1.75" }, "apex reemplaza al explorador: escritorio, barra de tareas y menú inicio (tecla windows) pasan a ser de apex. tus programas, archivos y configuraciones no se tocan, y los programas que arrancan con windows se siguen abriendo."),
      label("qué cambia"),
      h("div", { class: "s", style: "line-height:1.75" }, "· la tecla windows abre el inicio de apex · win+d muestra el escritorio · win+e abre archivos", h("br"),
        "· los íconos de bandeja de otras apps (discord, onedrive…) no se ven: abrilos desde el inicio", h("br"),
        "· las notificaciones de windows y el centro de actividades no aparecen"),
      label("si algo sale mal"),
      h("div", { class: "s", style: "line-height:1.75" }, "· ctrl+alt+shift+e vuelve al windows de siempre al instante", h("br"),
        "· mantené shift apretado al iniciar sesión para entrar con el explorador", h("br"),
        "· ctrl+shift+esc abre el administrador de tareas · si apex falla, el explorador vuelve solo · desinstalar apex también lo revierte"),
      h("div", { class: "btns c", style: "margin-top:16px" },
        btn("probar ahora", "p", () => { Apex.closeSheet(); Apex.flash("cambiando de interfaz…"); Apex.invoke("shell_enable", { now: true }).catch(e => Apex.flash(String(e), true)); }),
        btn("desde el próximo inicio de sesión", "t", async () => { Apex.closeSheet(); try { await Apex.invoke("shell_enable", { now: false }); Apex.flash("listo: al volver a iniciar sesión, apex es tu interfaz"); } catch (e) { Apex.flash(String(e), true); } render(root); }))));
    if (sh.active) return h("div", { class: "card row" }, h("div", { class: "grow" }, h("div", { class: "t" }, "apex es tu interfaz de windows"), h("div", { class: "s" }, "escritorio, barra y menú inicio de apex · ctrl+alt+shift+e para volver rápido")),
      btn("volver a la interfaz de windows", "d", () => Apex.invoke("shell_disable")));
    if (sh.registered) return h("div", { class: "card row" }, h("div", { class: "grow" }, h("div", { class: "t" }, "activado para el próximo inicio de sesión"), h("div", { class: "s" }, "cerrá sesión y volvé a entrar para usarlo")),
      btn("probar ahora", "p", () => Apex.invoke("shell_enable", { now: true }).catch(e => Apex.flash(String(e), true))), btn("cancelar", "", async () => { await Apex.invoke("shell_disable"); render(root); }));
    return h("div", { class: "card row click", onclick: enable }, h("div", { class: "ico c-ok" }, icon("home")), h("div", { class: "grow" }, h("div", { class: "t" }, "usar apex como interfaz de windows"),
      h("div", { class: "s" }, "escritorio, barra de tareas y menú inicio propios, en lugar del explorador")), h("span", { class: "tag c-mut" }, "apagado"));
  }
  return { render };
})();

const App = (() => {
  const { h, icon } = Apex;
  const PAGES = [["home", "inicio", "home", Home], ["shield", "escudo", "shield", Shield], ["conns", "conexiones", "globe", Conns], ["lab", "laboratorio", "flask", Lab], ["systems", "mis sistemas", "radar", Systems], ["settings", "ajustes", "gear", Settings]];
  const app = { page: "home" };
  function go(id) {
    app.page = id;
    for (const b of document.querySelectorAll("#nav button[data-p]")) b.classList.toggle("on", b.dataset.p === id);
    const page = document.getElementById("page");
    page.className = "page"; void page.offsetWidth; page.className = "page";
    if (id === "lab") Lab.reset(); if (id === "systems") Systems.reset();
    const P = PAGES.find(p => p[0] === id) || PAGES[0];
    P[3].render(page);
    document.getElementById("main").scrollTop = 0;
  }
  function init() {
    Apex.applyPalette(Apex.pref.get("palette", "netrunner"));
    const nav = document.getElementById("nav");
    nav.append(h("div", { class: "brand" }, "apex", h("span", null, "//"), "deck"),
      ...PAGES.map(([id, t, ic]) => h("button", { "data-p": id, onclick: () => go(id) }, icon(ic), t)),
      h("div", { class: "foot" }, h("b", null, "alt+espacio"), " lanzador", h("br"), "apextech · posadas"));
    if (Apex.T) Apex.T.event.listen("goto", e => { const [p, arg] = String(e.payload).split(":"); go(p); if (p === "lab" && arg) Lab.open(document.getElementById("page"), arg); });
    go("home");
    Shield.scan().then(() => { if (app.page === "home") go("home"); });
    Conns.start();
    document.addEventListener("visibilitychange", () => document.visibilityState === "hidden" ? Conns.stop() : Conns.start());
    Systems.startMonitor();
    Geo.load();
  }
  app.go = go; app.init = init;
  return app;
})();

document.addEventListener("DOMContentLoaded", App.init);
document.addEventListener("contextmenu", e => { if (!e.target.closest("input,textarea,.sel")) e.preventDefault(); });
