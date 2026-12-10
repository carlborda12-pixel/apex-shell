// Conexiones: qué programa habla con quién (país + ASN), qué puertos tiene abiertos tu pc y el historial.
// Los datos los junta el motor de la app cada 1 s en segundo plano (ver netmon.rs); esta pantalla solo los muestra.
"use strict";
const Conns = (() => {
  const { h, icon, label, btn, head, invoke } = Apex;
  let tab = "live", data = { conns: [], programs: [] }, rules = [], timer = 0, sel = null, firsts = [], seenCC = new Set();
  const verify = new Map(); // clave de programa → { at, name }
  const listeners = new Set();

  // programas que usan muchas otras apps: bloquearlos rompe cosas
  const SHARED = ["msedgewebview2.exe", "backgroundtaskhost.exe", "svchost.exe", "runtimebroker.exe", "dllhost.exe", "explorer.exe", "searchhost.exe", "searchapp.exe",
    "shellexperiencehost.exe", "startmenuexperiencehost.exe", "applicationframehost.exe", "wwahost.exe", "system", "lsass.exe", "services.exe", "sihost.exe", "taskhostw.exe",
    "smartscreen.exe", "msmpeng.exe", "mpdefendercoreservice.exe", "apex-deck.exe", "wudfhost.exe", "spoolsv.exe"];

  const dest = c => `${c.cc || "??"} · ${c.org || c.ra}${c.asn ? " (AS" + c.asn + ")" : ""}`;
  const isStore = p => /\\windowsapps\\/i.test(p.path || "");
  const ruleOf = p => rules.find(r => (r.path && p.path && r.path.toLowerCase() === p.path.toLowerCase()) || r.rule.toLowerCase() === ("apexdeck: bloquear " + p.name.replace(/\.exe$/i, "").replace(/[^\w .-]/g, "")).toLowerCase());

  async function poll() {
    try { data = await invoke("net_live"); } catch { return; }
    for (const c of data.conns) if (c.cc && !seenCC.has(c.cc)) {
      seenCC.add(c.cc);
      const p = data.programs.find(x => x.key === c.key);
      if (seenCC.size > 1) firsts.push({ cc: c.cc, app: p?.name || "?", t: Date.now() });
    }
    listeners.forEach(f => f());
  }
  function start() { if (!timer && document.visibilityState !== "hidden") { poll(); timer = setInterval(poll, 2000); } }
  function stop() { clearInterval(timer); timer = 0; }
  function byCountry() {
    const m = new Map();
    for (const c of data.conns) { if (!c.cc) continue; const x = m.get(c.cc) || { code: c.cc, hits: 0 }; x.hits++; m.set(c.cc, x); }
    return [...m.values()].sort((a, b) => b.hits - a.hits);
  }
  async function loadRules() { const r = await Apex.ps("rules").catch(() => []); rules = Array.isArray(r) ? r : r ? [r] : []; }

  // ------------------------------------------------------------ bloquear / permitir
  async function doBlock(p) {
    Apex.flash("> windows te va a pedir permiso de administrador");
    const name = p.name.replace(/\.exe$/i, "");
    const r = await Apex.ps(isStore(p) ? "blockpkg" : "block", [p.path, name]).catch(e => String(e));
    if (r === true) {
      Apex.flash(`> ${name}: regla creada, verificando…`);
      verify.set(p.key, { at: Date.now(), name });
      await loadRules(); listeners.forEach(f => f());
    } else Apex.flash(r === "cancelado" ? "cancelado" : "no se pudo crear la regla: " + r, true);
  }
  function block(p) {
    if (!p.path) return Apex.flash("windows no deja ver la ruta de este proceso (es del sistema): no se puede bloquear desde acá", true);
    const base = (p.path.split("\\").pop() || "").toLowerCase();
    if (SHARED.includes(base)) {
      Apex.sheet(`¿cortarle internet a ${p.name}?`, h("div", null,
        h("div", { class: "nbox warn" }, `${p.name} lo usan muchas otras apps y partes de windows (navegador integrado, actualizaciones, la tienda, widgets…). si lo bloqueás, esas cosas dejan de andar sin avisar.`),
        h("div", { class: "btns c", style: "margin-top:14px" }, btn("bloquear igual", "d", () => { Apex.closeSheet(); doBlock(p); }), btn("cancelar", "", Apex.closeSheet))));
      return;
    }
    doBlock(p);
  }
  async function unblock(rule) {
    const r = await Apex.ps("unblock", [rule.rule]).catch(() => false);
    if (r === true) { Apex.flash("> internet permitido de nuevo"); await loadRules(); listeners.forEach(f => f()); } else Apex.flash("no se pudo quitar la regla", true);
  }
  /** ¿El bloqueo funciona? Si aparecen conexiones nuevas del programa después de la regla, no. */
  function verifyState(p) {
    const v = verify.get(p.key); if (!v) return null;
    const after = data.conns.filter(c => c.key === p.key && c.since > v.at + 3000);
    if (after.length) return { bad: true, text: `⚠ el bloqueo no funciona: ${after.length} conexiones nuevas después de la regla` };
    if (Date.now() - v.at > 20000) return { bad: false, text: "✓ verificado: sin conexiones nuevas desde el bloqueo" };
    return { bad: false, text: "verificando… (las conexiones que ya estaban abiertas pueden seguir hasta que se cierren)" };
  }

  // ------------------------------------------------------------ vistas
  const sigTag = p => !p.path ? h("span", { class: "tag c-mut", title: "abrí apex como administrador para ver los procesos del sistema" }, "sistema")
    : p.sig === "Valid" ? h("span", { class: "tag c-ok", title: p.signer }, "firmado") : p.sig === "NotSigned" ? h("span", { class: "tag c-warn" }, "sin firma")
    : !p.sig ? h("span", { class: "tag c-mut" }, "revisando") : h("span", { class: "tag c-bad" }, "firma " + p.sig.toLowerCase());

  function programRow(p) {
    const cs = data.conns.filter(c => c.key === p.key);
    const groups = new Map(); for (const c of cs) { const k = dest(c); groups.set(k, (groups.get(k) || 0) + 1); }
    const rule = ruleOf(p), vs = verifyState(p);
    return h("div", { class: "card prog" + (vs?.bad ? " bad" : "") },
      h("div", { class: "row" },
        h("div", { class: "grow click", onclick: () => detail(p) }, h("div", { class: "t ell" }, p.name, " ", sigTag(p)),
          h("div", { class: "s ell mono" }, p.path || "proceso del sistema o elevado: windows no deja leer la ruta sin administrador")),
        h("div", { class: "s mono", style: "white-space:nowrap" }, `${cs.length} ⇅`),
        rule ? h("div", { class: "row", style: "gap:6px" }, h("span", { class: "tag c-bad" }, "bloqueado"), btn("permitir", "", () => unblock(rule)))
          : p.path ? btn("cortar internet", "", () => block(p)) : null),
      h("div", { class: "dests" }, [...groups].sort((a, b) => b[1] - a[1]).slice(0, 6).map(([k, n]) => h("span", { class: "dest" }, `${World.flag(k.slice(0, 2))} ${k}${n > 1 ? " ×" + n : ""}`))),
      vs ? h("div", { class: "s " + (vs.bad ? "c-bad" : "c-ok"), style: "margin-top:6px" }, vs.text) : null);
  }

  function detail(p) {
    const cs = data.conns.filter(c => c.key === p.key).sort((a, b) => b.since - a.since);
    Apex.sheet(p.name, h("div", null,
      Apex.kv([["ruta", p.path || "no disponible (proceso del sistema o elevado)"], ["sha256", p.sha256 || (p.path ? "calculando…" : "—")],
        ["firma", p.sig === "Valid" ? `válida · ${p.signer}` : p.sig === "NotSigned" ? "sin firma digital" : p.sig ? p.sig : p.path ? "revisando…" : "—"],
        ["tipo", isStore(p) ? "app de la tienda (se bloquea por su paquete)" : "programa de escritorio"]]),
      label(`procesos · ${p.pids.length}`),
      h("div", { class: "card", style: "max-height:170px;overflow:auto" }, p.pids.map(x => h("div", { style: "padding:4px 0;border-bottom:1px solid var(--line)" },
        h("div", { class: "s mono" }, `pid ${x.pid} · padre: ${x.parent || "?"} (${x.ppid})`), x.cmdline ? h("div", { class: "s mono sel ell", title: x.cmdline }, x.cmdline) : null))),
      label(`conexiones ahora · ${cs.length}`),
      h("div", { class: "card", style: "max-height:200px;overflow:auto" }, cs.slice(0, 40).map(c => h("div", { class: "s mono sel", style: "padding:2px 0" },
        `${World.flag(c.cc)} ${dest(c)} · ${c.ra}:${c.rp} · desde ${new Date(c.since).toLocaleTimeString("es-AR", { hour12: false })}`))),
      h("div", { class: "btns", style: "margin-top:12px" },
        p.path ? btn("abrir ubicación", "t", () => invoke("proc_reveal", { path: p.path }).catch(e => Apex.flash(String(e), true))) : null,
        p.sha256 ? btn("buscar en virustotal", "t", () => Apex.openUri("https://www.virustotal.com/gui/file/" + p.sha256)) : null,
        btn("ver historial", "", () => { Apex.closeSheet(); tab = "hist"; sel = p.key; render(document.getElementById("page")); }))));
  }

  function liveView(box, map, stats) {
    const progs = [...data.programs].sort((a, b) => data.conns.filter(c => c.key === b.key).length - data.conns.filter(c => c.key === a.key).length);
    const cs = byCountry(), orgs = new Set(data.conns.map(c => c.org).filter(Boolean));
    map.set(cs.map(c => ({ code: c.code, hits: c.hits })));
    stats.textContent = `${data.conns.length} conexiones · ${progs.length} programas · ${cs.length} países · ${orgs.size} redes (asn)`;
    const blockedNotLive = rules.filter(r => !progs.some(p => ruleOf(p) === r));
    box.replaceChildren(...progs.map(programRow), ...(progs.length ? [] : [h("div", { class: "empty" }, "esperando conexiones…")]),
      blockedNotLive.length ? label("bloqueados (sin conexiones ahora)") : null,
      ...blockedNotLive.map(r => h("div", { class: "card row" }, h("div", { class: "grow" }, h("div", { class: "t" }, r.rule.replace("ApexDeck: bloquear ", "")), h("div", { class: "s ell mono" }, r.path || "app de la tienda (por paquete)")),
        h("span", { class: "tag c-bad" }, "bloqueado"), btn("permitir", "", () => unblock(r)))));
  }

  async function exposureView(box) {
    box.replaceChildren(h("div", { class: "s" }, "leyendo puertos…"));
    let list = [];
    try { list = await invoke("net_exposure"); } catch (e) { box.replaceChildren(h("div", { class: "nbox bad" }, String(e))); return; }
    const net = list.filter(x => x.scope !== "solo esta pc");
    box.replaceChildren(
      h("div", { class: "nbox " + (net.length ? "warn" : "ok") }, net.length ? `${net.length} puertos aceptan conexiones de otros equipos de la red. que estén abiertos no significa que alguien entre: lo decide el firewall (con la red como "pública", windows bloquea casi todo).` : "ningún puerto abierto a la red: todo escucha solo dentro de esta pc."),
      h("div", { class: "phead s mono xp" }, h("span", null, "proto"), h("span", null, "puerto"), h("span", null, "interfaz"), h("span", null, "alcance"), h("span", null, "programa")),
      h("div", { class: "card", style: "padding:4px" }, list.map(x => h("div", { class: "prow xp", title: x.path || "" },
        h("span", { class: "mono s" }, x.proto), h("span", { class: "mono" }, String(x.port)), h("span", { class: "mono s" }, x.addr),
        h("span", { class: "tag " + (x.scope === "toda la red" ? "c-warn" : x.scope === "una red" ? "c-sec" : "c-mut") }, x.scope),
        h("span", { class: "ell" }, `${x.name}${x.pid ? " · " + x.pid : ""}`)))),
      h("div", { class: "s", style: "margin-top:10px" }, "0.0.0.0 o :: = escucha en todas las redes de la pc · 127.0.0.1 o ::1 = solo programas de esta pc · una ip concreta = solo esa red"),
      h("div", { class: "btns", style: "margin-top:10px" }, btn("actualizar", "t", () => exposureView(box))));
  }

  async function historyView(box) {
    const hst = await invoke("net_history").catch(() => ({ learn_until: 0, recs: [] }));
    const q = h("input", { class: "field", placeholder: "filtrar por programa, país, red o puerto", value: sel && hst.recs.find(r => r.key === sel)?.name || "" });
    const list = h("div");
    const paint = () => {
      const t = q.value.trim().toLowerCase();
      const recs = hst.recs.filter(r => !t || `${r.name} ${r.cc} ${r.org} ${r.asn} ${r.port} ${r.path}`.toLowerCase().includes(t));
      const by = new Map(); for (const r of recs) { const a = by.get(r.key) || []; a.push(r); by.set(r.key, a); }
      list.replaceChildren(...[...by].slice(0, 80).map(([k, rs]) => h("div", { class: "card" },
        h("div", { class: "t ell" }, rs[0].name, h("span", { class: "s" }, ` · ${rs.length} destinos · visto por primera vez ${Apex.fmtDate(Math.min(...rs.map(r => r.first)))}`)),
        h("div", { class: "s ell mono" }, rs[0].path || "ruta no disponible"),
        h("div", { style: "margin-top:6px" }, rs.sort((a, b) => b.last - a.last).slice(0, 12).map(r => h("div", { class: "hrow s mono" },
          h("span", null, `${World.flag(r.cc)} ${r.cc || "??"} · ${r.org || r.ip}${r.asn ? " (AS" + r.asn + ")" : ""} · :${r.port}`),
          h("span", null, `${r.count}× · ${Apex.fmtDate(r.first)} → ${Apex.fmtDate(r.last)}`))))))
        , ...(by.size ? [] : [h("div", { class: "empty" }, "sin registros todavía")]));
    };
    q.oninput = paint;
    const learning = hst.learn_until > Date.now();
    box.replaceChildren(
      h("div", { class: "nbox " + (learning ? "warn" : "ok") }, learning
        ? `aprendiendo qué es normal en tu pc hasta ${Apex.fmtDate(hst.learn_until)}. después avisa solo de lo nuevo: un programa que nunca había usado internet, o un país o red (asn) nuevos para un programa conocido.`
        : "avisa solo de lo nuevo: un programa que nunca había usado internet, o un país o red (asn) nuevos para un programa conocido."),
      h("div", { class: "row", style: "gap:10px;margin:10px 0" }, h("div", { class: "grow" }, q),
        btn("borrar historial", "", () => Apex.sheet("¿borrar el historial de red?", h("div", null, h("div", { class: "s" }, "se borra todo lo registrado y vuelve a aprender lo normal durante 24 horas."),
          h("div", { class: "btns c", style: "margin-top:14px" }, btn("borrar", "d", async () => { await invoke("net_history_clear"); Apex.closeSheet(); historyView(box); }), btn("cancelar", "", Apex.closeSheet)))))),
      h("div", { class: "s", style: "margin-bottom:8px" }, `${hst.recs.length} combinaciones programa → destino registradas`), list);
    paint(); sel = null;
  }

  function render(root) {
    const tabs = h("div", { class: "btns" }, [["live", "en vivo"], ["exp", "superficie expuesta"], ["hist", "historial"]].map(([id, t]) =>
      h("button", { class: "chip" + (tab === id ? " on" : ""), onclick: () => { tab = id; render(root); } }, t)));
    const box = h("div", { style: "margin-top:12px" });
    const map = new ConnMap({ onSelect: () => { } }), stats = h("div", { class: "s", style: "margin-top:6px" });
    root.replaceChildren(head("conexiones", "接続", h("span", { class: "tag c-ok" }, "cada 1 s")),
      h("div", { class: "s", style: "margin:-8px 0 12px" }, "país y red (asn) se calculan en la pc, sin enviar ips a nadie · agrupado por programa (ruta + hash), no por pid"),
      tabs, tab === "live" ? h("div", { class: "card", style: "margin-top:10px;padding:10px" }, map.c) : null, tab === "live" ? stats : null, box);
    listeners.clear();
    if (tab === "live") { const paint = () => liveView(box, map, stats); listeners.add(paint); paint(); loadRules().then(paint); start(); }
    else if (tab === "exp") exposureView(box);
    else historyView(box);
  }

  return { render, start, stop, poll, byCountry, byApp: () => data.programs, takeFirstCountries: () => firsts.splice(0), count: () => data.conns.length };
})();
