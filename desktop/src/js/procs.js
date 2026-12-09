// Monitor de procesos: CPU, memoria, firma digital, conexiones por país y acciones.
"use strict";
const Procs = (() => {
  const { h, icon, label, btn, head, invoke, store } = Apex;
  let list = [], conns = [], timer = 0, sort = "cpu", filter = "", sigs = {}, sigBusy = false, lastSig = 0;
  const icons = new Map();

  async function loadSigs() {
    if (!Object.keys(sigs).length) sigs = await store.get("sigcache", {});
    if (sigBusy || Date.now() - lastSig < 10000) return;
    const todo = [...new Set(list.map(p => p.path).filter(p => p && !(p in sigs)))].slice(0, 30);
    if (!todo.length) return;
    sigBusy = true; lastSig = Date.now();
    try { const r = await Apex.ps("sigs", [todo.join("|")]) || {}; for (const p of todo) sigs[p] = r[p] || { status: "?", signer: "" }; await store.set("sigcache", sigs); } catch { }
    sigBusy = false;
  }
  function sigTag(path) {
    const s = sigs[path]; if (!path) return h("span", { class: "tag c-mut" }, "sistema");
    if (!s) return h("span", { class: "tag c-mut" }, "…");
    if (s.status === "Valid") return h("span", { class: "tag c-ok", title: s.signer }, "firmado");
    if (s.status === "NotSigned") return h("span", { class: "tag c-warn" }, "sin firma");
    if (s.status === "?") return h("span", { class: "tag c-mut" }, "?");
    return h("span", { class: "tag c-bad" }, "firma inválida");
  }
  function iconOf(p) {
    if (!p.path) return h("div", { class: "pgl" }, "⚙");
    const ic = icons.get(p.path);
    if (ic) { const c = h("canvas", { width: ic.w, height: ic.h }); c.getContext("2d").putImageData(ic.img, 0, 0); return c; }
    if (ic === undefined) { icons.set(p.path, null);
      invoke("desktop_icon", { path: p.path }).then(r => { if (r) { const raw = Uint8ClampedArray.from(atob(r.rgba), c => c.charCodeAt(0)); icons.set(p.path, { w: r.w, h: r.h, img: new ImageData(raw, r.w, r.h) }); } }).catch(() => { }); }
    return h("div", { class: "pgl" }, p.name[0]?.toUpperCase() || "?");
  }
  const mb = b => b > 1073741824 ? (b / 1073741824).toFixed(1) + " gb" : Math.round(b / 1048576) + " mb";

  async function poll(root) {
    if (App.page !== "procs" || document.visibilityState === "hidden") return;
    try { [list, conns] = await Promise.all([invoke("procs_list"), invoke("net_conns").catch(() => [])]); } catch (e) { Apex.flash(String(e), true); return; }
    loadSigs(); paint(root);
  }

  function paint(root) {
    const box = root.querySelector("#plist"); if (!box) return;
    const byPid = new Map(); for (const c of conns) { const a = byPid.get(c.pid) || []; a.push(c); byPid.set(c.pid, a); }
    const f = filter.toLowerCase();
    const rows = list.filter(p => !f || p.name.toLowerCase().includes(f) || p.path.toLowerCase().includes(f) || String(p.pid) === f)
      .sort((a, b) => sort === "cpu" ? b.cpu - a.cpu || b.mem - a.mem : sort === "mem" ? b.mem - a.mem : sort === "net" ? (byPid.get(b.pid)?.length || 0) - (byPid.get(a.pid)?.length || 0) : a.name.localeCompare(b.name));
    const cpuT = list.reduce((s, p) => s + p.cpu, 0), memT = list.reduce((s, p) => s + p.mem, 0);
    root.querySelector("#psum").textContent = `${list.length} procesos · cpu ${Math.min(100, cpuT).toFixed(0)}% · ${mb(memT)} en uso · ${conns.length} conexiones`;
    box.replaceChildren(...rows.slice(0, 160).map(p => {
      const cs = byPid.get(p.pid) || [], cc = [...new Set(cs.map(c => Apex.isPrivateIp(c.ra) ? null : Geo.country(c.ra)).filter(Boolean))];
      return h("div", { class: "prow", onclick: () => detail(p, cs, cc) }, iconOf(p),
        h("div", { class: "pn" }, h("div", { class: "t ell" }, p.name), h("div", { class: "s ell" }, p.path || "proceso del sistema")),
        h("div", { class: "pc mono", style: p.cpu > 25 ? `color:${Apex.P.danger}` : p.cpu > 5 ? `color:${Apex.P.accent}` : "" }, p.cpu.toFixed(1) + "%"),
        h("div", { class: "pm mono" }, mb(p.mem)),
        h("div", { class: "pnet mono" }, cs.length ? `${cs.length} ⇅ ${cc.slice(0, 4).map(World.flag).join("")}` : ""),
        h("div", { class: "psig" }, sigTag(p.path)));
    }));
  }

  async function detail(p, cs, cc) {
    const sha = h("span", { class: "sel mono" }, "—");
    const allow = (await store.get("watch", {})).allow || [];
    Apex.sheet(p.name, h("div", null,
      Apex.kv([["pid", String(p.pid)], ["proceso padre", String(p.ppid)], ["cpu", p.cpu.toFixed(1) + "%"], ["memoria", mb(p.mem)], ["hilos", String(p.threads)],
        ["firma", !p.path ? "proceso del sistema" : sigs[p.path]?.status === "Valid" ? `válida · ${sigs[p.path].signer}` : sigs[p.path]?.status === "NotSigned" ? "sin firma digital" : sigs[p.path] ? "inválida o no confiable" : "revisando…"], ["ruta", p.path || "—"]]),
      cs.length ? label(`conexiones · ${cs.length}`) : null,
      cs.length ? h("div", { class: "card", style: "max-height:160px;overflow:auto" }, cs.slice(0, 30).map(c => { const k = Apex.isPrivateIp(c.ra) ? null : Geo.country(c.ra); return h("div", { class: "s mono sel", style: "padding:2px 0" }, `${k ? World.flag(k) + " " + World.name(k) : "red local"} · ${c.ra}:${c.rp}`); })) : null,
      p.path ? h("div", { class: "s", style: "margin-top:10px" }, "sha256: ", sha) : null,
      h("div", { class: "btns", style: "margin-top:14px" },
        p.path ? btn("abrir ubicación", "t", () => invoke("proc_reveal", { path: p.path }).catch(e => Apex.flash(String(e), true))) : null,
        p.path ? btn("buscar en virustotal", "t", async () => { try { const s = await invoke("file_sha256", { path: p.path }); sha.textContent = s; Apex.openUri("https://www.virustotal.com/gui/file/" + s); } catch (e) { Apex.flash(String(e), true); } }) : null,
        p.path && cs.length ? btn("cortar internet", "", async () => { try { await Apex.ps("block", [p.path, p.name.replace(/\.exe$/i, "")]); Apex.flash(`sin internet: ${p.name}`); } catch (e) { Apex.flash(String(e), true); } }) : null,
        p.path ? btn(allow.includes(p.path) ? "dejar de confiar" : "confiar (no avisar)", "", async () => {
          const w = await store.get("watch", {}); const a = new Set(w.allow || []); a.has(p.path) ? a.delete(p.path) : a.add(p.path);
          await store.set("watch", { ...w, allow: [...a] }); Apex.closeSheet(); Apex.flash("listo"); }) : null,
        btn("terminar proceso", "d", () => {
          Apex.sheet("¿terminar " + p.name + "?", h("div", null, h("div", { class: "s" }, "se cierra al instante, sin guardar lo que tenga abierto."),
            h("div", { class: "btns c", style: "margin-top:14px" }, btn("terminar", "d", async () => { try { await invoke("proc_kill", { pid: p.pid, name: p.name }); Apex.closeSheet(); Apex.flash(p.name + " terminado"); } catch (e) { Apex.flash(String(e), true); } }), btn("cancelar", "", Apex.closeSheet))));
        }))));
  }

  function render(root) {
    clearInterval(timer);
    const q = h("input", { class: "field", placeholder: "buscar por nombre, ruta o pid", value: filter, oninput: () => { filter = q.value; paint(root); } });
    const sorter = (id, t) => btn(t, sort === id ? "p" : "", () => { sort = id; render(root); });
    root.replaceChildren(head("procesos", "進程"),
      h("div", { class: "row", style: "gap:10px;flex-wrap:wrap;margin-bottom:10px" }, h("div", { style: "flex:1;min-width:220px" }, q), sorter("cpu", "cpu"), sorter("mem", "memoria"), sorter("net", "red"), sorter("name", "nombre")),
      h("div", { id: "psum", class: "s", style: "margin-bottom:8px" }, "leyendo…"),
      h("div", { class: "phead s mono" }, h("span"), h("span", null, "programa"), h("span", null, "cpu"), h("span", null, "memoria"), h("span", null, "red"), h("span", null, "firma")),
      h("div", { id: "plist", class: "card", style: "padding:4px" }));
    poll(root); timer = setInterval(() => { if (!root.querySelector("#plist")) return clearInterval(timer); poll(root); }, 2000);
  }
  return { render };
})();
