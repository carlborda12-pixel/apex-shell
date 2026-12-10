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
    const greet = h("div", { class: "mono", style: `font-size:18px;color:${Apex.P.primary};margin-bottom:8px` }, h("span", { style: `color:${Apex.P.secondary}` }, "└─$ "), Apex.greeting(now));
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
      ["cap", "academia", Home._ac ? `${Home._ac.done}/${Home._ac.all} lecciones · ${Home._ac.rank}` : "aprendé ciberseguridad desde cero", 0, "learn"],
    ];
    if (!Home._ac) Academy.progress().then(p => { Home._ac = p; }).catch(() => {});
    root.replaceChildren(...[
      h("div", { class: "row", style: "gap:26px;align-items:flex-end;margin:6px 0 18px" }, h("div", null, greet, clock, date), h("div", { class: "grow" }),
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
    Conns.takeFirstCountries();
    for (const s of sites) { const x = st[s.url]; if (x) items.push(x.up ? [`▲ ${s.name} en línea · ${x.ms} ms`, Apex.P.primary] : [`▼ ${s.name} caído`, Apex.P.danger]); if (x?.cert != null && x.cert < 21) items.push([`cert de ${s.name} vence en ${x.cert} d`, Apex.P.accent]); }
    if (sc != null) items.push([`escudo ${sc}/100 · ${issues} puntos para corregir`, sc >= 80 ? Apex.P.primary : Apex.P.accent]);
    const kev = await Apex.store.get("kev", null);
    if (kev) { const lim = new Date(Date.now() - 10 * 86400000).toISOString().slice(0, 10); kev.vulnerabilities.filter(v => v.dateAdded >= lim).slice(0, 4).forEach(v => items.push([`${v.cveID.toLowerCase()} · ${v.vendorProject.toLowerCase()} ${v.product.toLowerCase()} · explotada`, Apex.P.accent])); }
    items.push([`${cs.length} países · ${Conns.count()} conexiones activas ahora`, Apex.P.muted]);
    const tk = h("div", { class: "tk", style: `animation-duration:${Math.max(30, items.length * 9)}s` }, items.map(([t, c]) => h("span", { style: `color:${c}` }, t + "   ◆")));
    ticker.append(tk);
    const tick = setInterval(() => { if (!clock.isConnected) return clearInterval(tick); const d = new Date(); clock.textContent = d.toLocaleTimeString("es-AR", { hour: "2-digit", minute: "2-digit", hour12: false }); greet.lastChild.textContent = Apex.greeting(d); }, 10000);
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
      label("actualizaciones"),
      updateCard(root),
      label("vincular celular (apex shell)"),
      await linkCard(root),
      label("vigilancia en tiempo real"),
      await watchCard(root),
      label("interfaz de windows"),
      shellCard(sh, root),
      label("general"),
      h("div", { class: "card row", style: "margin-bottom:12px" }, h("div", { class: "grow" }, h("div", { class: "t" }, "tu nombre"), h("div", { class: "s" }, `para el saludo: "${Apex.greeting()}"`)),
        h("input", { class: "field", style: "max-width:220px", value: Apex.pref.get("name", ""), placeholder: localStorage.getItem("apx_user") || "carlos",
          onchange: e => { Apex.pref.set("name", e.target.value.trim()); render(root); } })),
      h("div", { class: "grid2" },
        toggle("arrancar con windows (en la bandeja)", String(auto) === "true", async () => { try { await Apex.invoke("autostart", { mode: String(auto) === "true" ? "off" : "on" }); } catch (e) { Apex.flash(String(e), true); } render(root); }),
        toggle("animaciones (mapa y ticker)", Apex.pref.get("motion", true), () => { Apex.pref.set("motion", !Apex.pref.get("motion", true)); Apex.applyMotion(); render(root); }),
        toggle("avisos del monitor de sistemas", Apex.pref.get("monAlerts", true), () => { Apex.pref.set("monAlerts", !Apex.pref.get("monAlerts", true)); render(root); }),
        h("div", { class: "card" }, h("div", { class: "t" }, "lanzador"), h("div", { class: "s" }, "alt+espacio abre el buscador de apps y comandos desde cualquier lado")),
        h("div", { class: "card" }, h("div", { class: "t" }, "cerrar la ventana"), h("div", { class: "s" }, "apex deck sigue en la bandeja (al lado del reloj) para el monitor y el lanzador. para salir del todo: clic derecho en el ícono → salir"))),
      ...(() => { let log = []; try { log = JSON.parse(localStorage.getItem("apx_errlog") || "[]"); } catch { }
        return log.length ? [h("div", { class: "row", style: "margin-top:18px" }, label(`últimos errores · ${log.length}`), h("div", { class: "grow" }),
          btn("copiar todo", "", () => Apex.copy(log.map(e => `${new Date(e.at).toLocaleString("es-AR", { hour12: false })} · ${e.from} · ${e.msg}`).join("\n"))),
          btn("borrar", "", () => { localStorage.removeItem("apx_errlog"); render(root); })),
          h("div", { class: "card" }, log.slice(0, 8).map(e => h("div", { class: "s sel", style: "padding:5px 0;border-bottom:1px solid var(--line)" }, h("span", { class: "c-bad" }, `${Apex.fmtDate(e.at)} · ${e.from} · `), e.msg)))] : []; })(),
      label("privacidad"),
      h("div", { class: "card" }, h("div", { class: "s", style: "line-height:1.8" }, "· los países de las conexiones se calculan en la pc, con una base incluida en la app", h("br"), "· apex deck no manda datos a apextech ni a nadie: solo consulta los sitios que vos revisás, cloudflare (dns y velocidad), rdap (whois) y cisa (vulnerabilidades)", h("br"), "· los informes y el historial quedan en tu carpeta de usuario")),
      label("acerca de"),
      h("div", { class: "card" }, h("div", { class: "t" }, "apex deck v1.8 · apextech · posadas, misiones"), h("div", { class: "s", style: "margin-top:6px;line-height:1.7" }, "países por ip: nro.net (cc by 4.0) · ip-location-db (cc0) · natural earth · i18n-iso-countries (mit) · jsqr (apache 2.0) · jetbrains mono y sora (ofl 1.1)"),
        h("div", { class: "btns", style: "margin-top:10px" }, btn("salir de apex deck", "d", () => Apex.invoke("quit_app")))));
  }
  /** QR dibujado en un canvas (sin servicios externos: la clave nunca sale de la pc). */
  function qrCanvas(text, px = 6) {
    const q = qrcode(0, "M"); q.addData(text); q.make();
    const n = q.getModuleCount(), m = 3, c = h("canvas", { width: (n + m * 2) * px, height: (n + m * 2) * px, style: "border-radius:12px;image-rendering:pixelated;max-width:100%" });
    const g = c.getContext("2d"); g.fillStyle = "#fff"; g.fillRect(0, 0, c.width, c.height); g.fillStyle = "#000";
    for (let r = 0; r < n; r++) for (let k = 0; k < n; k++) if (q.isDark(r, k)) g.fillRect((k + m) * px, (r + m) * px, px, px);
    return c;
  }
  async function linkCard(root) {
    let st = null; try { st = await Apex.invoke("link_status"); } catch { }
    if (!st) return h("div", { class: "card s" }, "no disponible");
    if (!st.enabled) return h("div", { class: "card row click", onclick: async () => { Apex.flash("activando… windows puede pedir permiso para el firewall"); try { await Apex.invoke("link_enable", { on: true }); } catch (e) { Apex.flash(String(e), true); } render(root); } },
      h("div", { class: "ico c-ok" }, icon("plug")), h("div", { class: "grow" }, h("div", { class: "t" }, "activar vinculación con el celular"),
        h("div", { class: "s" }, "abrir links, pasar texto y archivos, bloquear la pc y ver alertas desde apex shell. solo en tu red local, cifrado con una clave del qr")), h("span", { class: "tag c-mut" }, "apagado"));
    const seen = st.last_seen ? `último uso ${Apex.fmtDate(st.last_seen)}${st.device ? " · " + st.device.toLowerCase() : ""}` : "todavía no se conectó ningún celular";
    const send = h("input", { class: "field", placeholder: "link o texto para mandar al celular" });
    return h("div", { class: "card" }, h("div", { class: "row", style: "gap:22px;align-items:flex-start;flex-wrap:wrap" },
      h("div", { style: "background:#fff;border-radius:14px;padding:4px" }, qrCanvas(st.qr, 5)),
      h("div", { class: "grow", style: "min-width:240px" },
        h("div", { class: "t" }, "escaneá este qr con apex shell"), h("div", { class: "s", style: "margin-top:4px;line-height:1.7" }, "en el celular: escudo → pc vinculada → escanear", h("br"), `pc: ${st.ip}:${st.port} · ${st.running ? "escuchando" : "sin escuchar"}`, h("br"), seen,
          h("br"), "la red de la pc tiene que estar como privada en windows"),
        h("div", { class: "row", style: "gap:8px;margin-top:12px" }, h("div", { class: "grow" }, send),
          btn("mandar", "t", async () => { const v = send.value.trim(); if (!v) return; await Apex.invoke("link_send", { kind: /^https?:\/\//.test(v) ? "link" : "text", value: v }); send.value = ""; Apex.flash("listo: el celular lo recibe al abrir pc vinculada"); })),
        h("div", { class: "btns", style: "margin-top:12px" },
          btn("clave nueva (desvincula)", "", async () => { await Apex.invoke("link_reset"); Apex.flash("clave nueva: escaneá el qr otra vez"); render(root); }),
          btn("apagar", "d", async () => { await Apex.invoke("link_enable", { on: false }); render(root); })))));
  }
  async function watchCard(root) {
    const w = { startup: true, ports: true, usb: true, unsigned: true, netnew: true, allow: [], ...(await Apex.store.get("watch", {})) };
    const t = (k, name, sub) => h("div", { class: "card row click", onclick: async () => { w[k] = !w[k]; await Apex.store.set("watch", w); render(root); } },
      h("div", { class: "grow" }, h("div", { class: "t" }, name), h("div", { class: "s" }, sub)), h("span", { class: "tag " + (w[k] ? "c-ok" : "c-mut") }, w[k] ? "activado" : "apagado"));
    return h("div", null, h("div", { class: "grid2" },
      t("startup", "programas nuevos al inicio de windows", "te avisa si algo se agrega para arrancar solo"),
      t("ports", "puertos nuevos abiertos a la red", "un programa que empieza a aceptar conexiones de otros equipos"),
      t("usb", "usb y discos conectados", "y si traen autorun o ejecutables en la raíz"),
      t("unsigned", "programas sin firma que se conectan", "cada programa se revisa una vez; los confiables los marcás en procesos"),
      t("netnew", "red: programa o destino nuevo", "un programa que nunca había usado internet, o un país / red (asn) nuevos para uno conocido · después de 24 h aprendiendo")),
      w.allow.length ? h("div", { class: "s", style: "margin-top:8px" }, `confiables (sin aviso): ${w.allow.map(a => a.split("\\").pop()).join(" · ")}`) : null);
  }
  function updateCard(root) {
    const box = h("div", { class: "card row" });
    const paint = (u, msg) => box.replaceChildren(h("div", { class: "grow" }, h("div", { class: "t" }, u ? `versión ${u.version} disponible` : msg || "apex deck está al día"),
      h("div", { class: "s" }, u ? "se baja de github, se verifica con su sha256 y se instala sola; apex se cierra y vuelve a abrir en unos segundos" : "se revisa sola cada 6 horas")),
      u ? Apex.btn("instalar ahora", "p", async e => { e.target.textContent = "descargando…"; try { await Apex.invoke("update_install", { u }); } catch (err) { Apex.flash(String(err), true); e.target.textContent = "instalar ahora"; } })
        : Apex.btn("buscar ahora", "t", async e => { e.target.textContent = "buscando…"; try { App.update = await Apex.invoke("update_check"); paint(App.update); } catch (err) { paint(null, "no se pudo revisar: " + err); } }));
    paint(App.update);
    return box;
  }
  function shellCard(sh, root) {
    const enable = () => Apex.sheet("usar apex como interfaz de windows", h("div", null,
      h("div", { class: "s", style: "line-height:1.75" }, "el escritorio, la barra y el menú de aplicaciones (tecla windows) pasan a ser de apex. el explorador de windows sigue corriendo escondido detrás, así todo funciona igual: apps de la tienda, seguridad de windows, configuración, notificaciones y atajos. tus programas, archivos y configuraciones no se tocan."),
      label("qué cambia"),
      h("div", { class: "s", style: "line-height:1.75" }, "· la tecla windows abre el menú de apex · los demás atajos de windows (win+d, win+e, win+flechas, win+shift+s) funcionan como siempre", h("br"),
        "· los íconos de bandeja de tus apps aparecen en la barra de apex · win+ctrl+1…4 cambia de espacio de trabajo"),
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
  const PAGES = [["home", "inicio", "home", Home], ["shield", "escudo", "shield", Shield], ["conns", "conexiones", "globe", Conns], ["procs", "procesos", "cpu", Procs], ["lab", "laboratorio", "flask", Lab], ["learn", "academia", "cap", Academy], ["systems", "mis sistemas", "radar", Systems], ["settings", "ajustes", "gear", Settings]];
  const app = { page: "home" };
  /** Destino del menú: "shield", "lab", "lab:dns"… */
  function open(to) {
    const [p, arg] = String(to).split(":");
    if (p === "learn" && arg) Academy.open(arg);
    go(p); if (p === "lab" && arg) Lab.open(document.getElementById("page"), arg);
    closeMenu();
  }
  function go(id) {
    app.page = id;
    for (const b of document.querySelectorAll("#top .ws button")) b.classList.toggle("on", b.dataset.p === id);
    const page = document.getElementById("page");
    page.className = "page"; void page.offsetWidth; page.className = "page";
    if (id === "lab") Lab.reset(); if (id === "systems") Systems.reset();
    const P = PAGES.find(p => p[0] === id) || PAGES[0];
    P[3].render(page);
    document.getElementById("main").scrollTop = 0;
  }

  // ---------------------------------------------------------- menú de aplicaciones (categorías numeradas, submenú al pasar)
  const menu = () => document.getElementById("appmenu");
  function closeMenu() { menu().classList.remove("open"); document.getElementById("mbtn")?.classList.remove("on"); }
  function openMenu() {
    const m = menu(), sub = h("div", { class: "sub" });
    const show = (cat, row) => {
      for (const r of m.querySelectorAll(".cat")) r.classList.toggle("on", r === row);
      sub.replaceChildren(h("div", { class: "st" }, `${cat[0]} - ${cat[1]}`), ...cat[3].map(([n, ic, to]) => h("button", { class: "mi", onclick: () => open(to) }, icon(ic), n)));
    };
    const cats = ApexMenu.map(c => { const row = h("button", { class: "cat", onmouseenter: () => show(c, row), onclick: () => show(c, row) }, h("span", { class: "num" }, c[0]), icon(c[2]), h("span", { class: "grow" }, c[1]), h("span", { class: "ar" }, "›")); return row; });
    const q = h("input", { class: "field", placeholder: "buscar herramienta…", oninput: () => {
      const t = q.value.trim().toLowerCase(); if (!t) return show(ApexMenu[0], cats[0]);
      for (const r of cats) r.classList.remove("on");
      sub.replaceChildren(h("div", { class: "st" }, "resultados"), ...ApexMenuItems.filter(x => (x.n + " " + x.cat).toLowerCase().includes(t)).map(x => h("button", { class: "mi", onclick: () => open(x.to) }, icon(x.ic), x.n, h("span", { class: "c" }, x.cat))));
    }, onkeydown: e => { if (e.key === "Enter") sub.querySelector(".mi")?.click(); if (e.key === "Escape") closeMenu(); } });
    m.replaceChildren(h("div", { class: "cats" }, h("div", { class: "q" }, q), ...cats, h("div", { class: "sep" }), h("button", { class: "cat", onclick: () => open("settings") }, h("span", { class: "num" }, "··"), icon("gear"), h("span", { class: "grow" }, "ajustes"))), sub);
    show(ApexMenu[0], cats[0]); m.classList.add("open"); document.getElementById("mbtn").classList.add("on"); setTimeout(() => q.focus(), 20);
  }
  document.addEventListener("mousedown", e => { if (!e.target.closest("#appmenu,#mbtn")) closeMenu(); });
  document.addEventListener("keydown", e => { if (e.key === "Escape") closeMenu(); });

  function init() {
    Apex.applyPalette(Apex.pref.get("palette", "netrunner"));
    const clock = h("div", { class: "clk mono" });
    const tickC = () => { const d = new Date(); clock.textContent = d.toLocaleDateString("es-AR", { weekday: "short", day: "2-digit", month: "short" }).replace(/\./g, "") + "  " + d.toLocaleTimeString("es-AR", { hour: "2-digit", minute: "2-digit", hour12: false }); };
    tickC(); setInterval(tickC, 10000);
    const stat = h("div", { class: "st mono" });
    const tickS = () => { const sc = Shield.score(); stat.replaceChildren(h("span", { style: `color:${sc == null ? Apex.P.muted : sc >= 80 ? Apex.P.primary : sc >= 55 ? Apex.P.accent : Apex.P.danger}` }, "◉ " + (sc ?? "--")), "  ⇅ " + Conns.count()); };
    setInterval(tickS, 5000);
    document.getElementById("top").append(
      h("button", { id: "mbtn", class: "mbtn", onclick: () => menu().classList.contains("open") ? closeMenu() : openMenu() }, h("span", { class: "logo" }, "◢"), "aplicaciones", h("span", { class: "ar" }, "▾")),
      h("div", { class: "quick" }, [["shield", "shield", "escudo"], ["globe", "conns", "conexiones"], ["flask", "lab", "laboratorio"], ["radar", "systems", "mis sistemas"]].map(([ic, p, t]) => h("button", { title: t, onclick: () => go(p) }, icon(ic)))),
      h("div", { class: "ws" }, PAGES.map(([id, t], i) => h("button", { "data-p": id, title: t, onclick: () => go(id) }, h("b", null, String(i + 1)), h("span", null, t)))),
      h("div", { class: "grow" }), stat, clock);
    if (Apex.T) Apex.T.event.listen("goto", e => open(String(e.payload)));
    go("home");
    // la revisión del escudo (powershell, unos segundos) se hace recién cuando la ventana se ve
    const firstScan = () => Shield.scan().then(() => { tickS(); const u = Shield.data()?.user; if (u) localStorage.setItem("apx_user", u); if (app.page === "home") go("home"); });
    if (document.visibilityState !== "hidden") firstScan();
    else document.addEventListener("visibilitychange", function once() { if (document.visibilityState !== "hidden") { document.removeEventListener("visibilitychange", once); firstScan(); } });
    Conns.start();
    document.addEventListener("visibilitychange", () => document.visibilityState === "hidden" ? Conns.stop() : Conns.start());
    Systems.startMonitor();
    Geo.load();
    // actualizaciones: al rato de abrir y cada 6 h
    const upd = async () => { try { const u = await Apex.invoke("update_check"); App.update = u; if (u && localStorage.getItem("apx_upd_told") !== u.version) { localStorage.setItem("apx_upd_told", u.version); Apex.notify(`apex deck ${u.version} disponible`, "andá a ajustes → actualizar para instalarla"); } } catch { } };
    setTimeout(upd, 30000); setInterval(upd, 6 * 3600000);
  }
  app.go = go; app.open = open; app.init = init;
  return app;
})();

document.addEventListener("DOMContentLoaded", App.init);
document.addEventListener("contextmenu", e => { if (!e.target.closest("input,textarea,.sel")) e.preventDefault(); });
