/* Concurso SIDE · Evaluación de Conocimientos Generales (ENI).
   Práctica por área, simulacro cronometrado, repaso de errores, fichas, apuntes, checklist y preguntas propias.
   El progreso se guarda en el celular (puente store_get / store_set). */
(function () {
  const EXAM = new Date(2026, 11, 22, 0, 0, 0);          // 22 de diciembre de 2026
  const KEY = "concurso_v1";
  const SIM_N = 50, SIM_MIN = 60, PASS = 7;
  const $ = (s, r = document) => r.querySelector(s);
  const esc = (t) => String(t).replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));
  const store = window.__TAURI__.core;

  let S = { st: {}, chk: {}, mine: [], sims: [], flash: {}, temario: "" };
  const save = () => { try { store.invoke("store_set", { key: KEY, value: JSON.stringify(S) }); } catch (e) {} };

  // ------------------------------------------------------------------ preguntas
  function hid(t) { let h = 5381; for (let i = 0; i < t.length; i++) h = ((h << 5) + h + t.charCodeAt(i)) | 0; return "q" + (h >>> 0).toString(36); }
  let ALL = [];
  function build() {
    ALL = (window.CQ || []).map((r) => ({ id: hid(r[1]), a: r[0], q: r[1], o: r[2], e: r[3] || "" }));
    S.mine.forEach((m) => ALL.push({ id: m.id, a: m.a || "mias", q: m.q, o: m.o, e: m.e || "", mine: true }));
  }
  const areaOf = (id) => window.CAREAS.find((x) => x.id === id) || { name: id, short: id, ic: "·" };
  const byArea = (a) => ALL.filter((q) => q.a === a);
  const shuffle = (arr) => { const a = arr.slice(); for (let i = a.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1)); [a[i], a[j]] = [a[j], a[i]]; } return a; };
  const stat = (id) => S.st[id] || (S.st[id] = { s: 0, r: 0, w: 0, k: 0 });
  function record(q, ok) { const s = stat(q.id); s.s++; if (ok) { s.r++; s.k++; } else { s.w++; s.k = 0; } }
  const isWeak = (q) => { const s = S.st[q.id]; return s && s.w > 0 && s.k < 2; };
  // primero las que nunca viste o erraste; después el resto
  function pick(pool, n) {
    const score = (q) => { const s = S.st[q.id]; if (!s) return 0; if (isWeak(q)) return 1; return 2 + s.r; };
    return shuffle(pool).sort((x, y) => score(x) - score(y)).slice(0, n);
  }
  function areaPct(a) {
    let r = 0, t = 0; byArea(a).forEach((q) => { const s = S.st[q.id]; if (s) { r += s.r; t += s.r + s.w; } });
    return t ? Math.round((r / t) * 100) : null;
  }
  const seenCount = (pool) => pool.filter((q) => S.st[q.id] && S.st[q.id].s > 0).length;

  // ------------------------------------------------------------------ navegación
  const page = () => $("#page");
  const stack = [];
  let timer = null;
  function go(view, arg, push = true) {
    if (push && cur) stack.push(cur);
    cur = { view, arg };
    clearInterval(timer); timer = null;
    VIEWS[view](arg);
    $("#main").scrollTop = 0;
  }
  let cur = null;
  window.apexBack = () => {
    if ($("#sheet").classList.contains("on")) { $("#sheet").classList.remove("on"); $("#sheet").innerHTML = ""; return true; }
    if (cur && cur.view === "sim" && simState && !simState.done) {
      ask("¿Salir del simulacro? Se pierde lo respondido.", () => { simState.done = true; clearInterval(timer); timer = null; const p = stack.pop() || { view: "home" }; cur = null; go(p.view, p.arg, false); cur = p; }, "Salir");
      return true;
    }
    if (!stack.length) return false;
    const p = stack.pop(); cur = null; go(p.view, p.arg, false); cur = p; return true;
  };
  // diálogo propio: el WebView de la app no muestra confirm()
  function ask(text, yes, yesLabel = "Sí") {
    const sh = $("#sheet");
    sh.innerHTML = `<div class="cz-dlg"><div class="card cz-pad"><p>${esc(text)}</p><div class="cz-row2"><button class="act ghost" id="dno">Cancelar</button><button class="act" id="dyes">${esc(yesLabel)}</button></div></div></div>`;
    sh.classList.add("on");
    const close = () => { sh.classList.remove("on"); sh.innerHTML = ""; };
    $("#dno").onclick = close;
    $("#dyes").onclick = () => { close(); yes(); };
  }
  function flash(t) { const f = $("#flash"); f.textContent = t; f.classList.add("on"); clearTimeout(flash.t); flash.t = setTimeout(() => f.classList.remove("on"), 1800); }

  function head(title, sub) {
    return `<div class="cz-head">${stack.length ? '<button class="cz-back" data-back>‹</button>' : ""}<div><h1>${esc(title)}</h1>${sub ? `<div class="muted mono cz-sub">${sub}</div>` : ""}</div></div>`;
  }
  function wire(root) {
    root.querySelectorAll("[data-back]").forEach((b) => (b.onclick = () => window.apexBack()));
    root.querySelectorAll("[data-go]").forEach((b) => (b.onclick = () => { const [v, a] = b.dataset.go.split(":"); go(v, a); }));
  }

  // ------------------------------------------------------------------ vistas
  const VIEWS = {};

  VIEWS.home = () => {
    const now = new Date();
    const days = Math.ceil((EXAM - new Date(now.getFullYear(), now.getMonth(), now.getDate())) / 86400000);
    const cd = days > 1 ? `faltan <b>${days} días</b>` : days === 1 ? "<b>es mañana</b>" : days === 0 ? "<b>es hoy</b> · ¡éxitos!" : "ya pasó · seguí practicando para la próxima etapa";
    const seen = seenCount(ALL), tot = ALL.length;
    let r = 0, t = 0; Object.values(S.st).forEach((s) => { r += s.r; t += s.r + s.w; });
    const pct = t ? Math.round((r / t) * 100) : 0;
    const best = S.sims.length ? Math.max(...S.sims.map((x) => x.score)) : null;
    const weak = ALL.filter(isWeak).length;
    const plan = planToday(days);
    page().innerHTML = `
      <div class="cz-hero card">
        <div class="mono cz-tag">SIDE · ESCUELA NACIONAL DE INTELIGENCIA</div>
        <h1>Conocimientos generales</h1>
        <div class="cz-cd mono">examen virtual · 22/12 · ${cd}</div>
        <div class="cz-kpis">
          <div><b>${seen}</b><span>de ${tot} vistas</span></div>
          <div><b>${t ? pct + "%" : "—"}</b><span>aciertos</span></div>
          <div><b>${best !== null ? best.toFixed(1) : "—"}</b><span>mejor simulacro</span></div>
        </div>
        <div class="cz-bar"><i style="width:${tot ? (seen / tot) * 100 : 0}%"></i></div>
      </div>
      ${plan ? `<div class="card cz-plan"><div class="mono cz-tag">PLAN DE HOY</div>${plan}</div>` : ""}
      <div class="cz-grid">
        <button class="cz-big pri" data-go="simintro"><span>⏱</span><b>Simulacro</b><i>${SIM_N} preguntas · ${SIM_MIN} min</i></button>
        <button class="cz-big" data-go="quick"><span>⚡</span><b>Práctica rápida</b><i>20 mezcladas</i></button>
        <button class="cz-big" data-go="areas"><span>▦</span><b>Por bloque</b><i>4 bloques + base</i></button>
        <button class="cz-big ${weak ? "warn" : ""}" data-go="errors"><span>↺</span><b>Mis errores</b><i>${weak ? weak + " para repasar" : "sin pendientes"}</i></button>
        <button class="cz-big" data-go="flash"><span>▢</span><b>Fichas</b><i>pregunta → respuesta</i></button>
        <button class="cz-big" data-go="notes"><span>¶</span><b>Apuntes</b><i>resúmenes por área</i></button>
        <button class="cz-big" data-go="check"><span>✓</span><b>Día del examen</b><i>checklist y consejos</i></button>
        <button class="cz-big" data-go="mine"><span>+</span><b>Mis preguntas</b><i>${S.mine.length ? S.mine.length + " cargadas" : "y temario oficial"}</i></button>
      </div>
      <p class="muted cz-foot">Organizado según los 4 bloques del temario. Si el instructivo de la ENI agrega temas, cargalos en «Mis preguntas». Nota mínima informada: 7/10.</p>`;
    wire(page());
  };

  function planToday(days) {
    const P = {
      3: ["con", "int", "eti", "tec", "Bloques 1 y 3 · práctica rápida al final"],
      2: ["geo", "mundo", "act", "ana", "dec", "Bloques 2 y 4 · repasá «Mis errores»"],
      1: ["Simulacro completo de 50", "ver", "log", "Checklist del día del examen"],
      0: ["Solo «Mis errores» y apuntes de Inteligencia y Actualidad · nada nuevo"]
    };
    const list = P[days] || (days > 3 ? ["Una área nueva por día + práctica rápida + repaso de errores"] : null);
    if (!list) return "";
    return '<div class="cz-chips">' + list.map((x) => {
      const a = window.CAREAS.find((c) => c.id === x);
      return a ? `<button class="chip" data-go="area:${a.id}">${a.ic} ${esc(a.short)}</button>` : `<span class="muted">${esc(x)}</span>`;
    }).join("") + "</div>";
  }

  VIEWS.areas = () => {
    page().innerHTML = head("Por bloque", "áreas agrupadas según el temario") + window.CBLOQUES.map((bl) => `<h3 class="cz-h3">${bl.id}. ${esc(bl.name)}</h3><div class="cz-list">` +
      window.CAREAS.filter((a) => a.b === bl.id && (a.id !== "mias" || S.mine.length)).map((a) => {
        const pool = byArea(a.id), p = areaPct(a.id), seen = seenCount(pool);
        return `<button class="cz-row" data-go="area:${a.id}"><span class="cz-ic">${a.ic}</span><span class="grow"><b>${esc(a.name)}</b><i class="mono">${seen}/${pool.length} vistas</i><span class="cz-bar sm"><i style="width:${pool.length ? (seen / pool.length) * 100 : 0}%"></i></span></span><span class="cz-pct ${p === null ? "" : p >= 70 ? "ok" : p >= 50 ? "mid" : "bad"}">${p === null ? "—" : p + "%"}</span></button>`;
      }).join("") + "</div>").join("");
    wire(page());
  };

  VIEWS.area = (id) => {
    const a = areaOf(id), pool = byArea(id), weak = pool.filter(isWeak).length;
    page().innerHTML = head(a.name, `${pool.length} preguntas · ${areaPct(id) ?? "—"}% aciertos`) + `
      <div class="cz-grid">
        <button class="cz-big pri" id="p10"><span>▶</span><b>Practicar 10</b><i>prioriza las que no viste</i></button>
        <button class="cz-big" id="pall"><span>∞</span><b>Todas</b><i>${pool.length} en orden aleatorio</i></button>
        ${window.CNOTES[id] ? `<button class="cz-big" data-go="note:${id}"><span>¶</span><b>Apuntes</b><i>resumen</i></button>` : ""}
        <button class="cz-big" data-go="flash:${id}"><span>▢</span><b>Fichas</b><i>repaso rápido</i></button>
        ${weak ? `<button class="cz-big warn" id="perr"><span>↺</span><b>Errores</b><i>${weak} pendientes</i></button>` : ""}
      </div>`;
    wire(page());
    $("#p10").onclick = () => go("quiz", { title: a.short, qs: pick(pool, 10) });
    $("#pall").onclick = () => go("quiz", { title: a.short, qs: shuffle(pool) });
    const e = $("#perr"); if (e) e.onclick = () => go("quiz", { title: a.short + " · errores", qs: shuffle(pool.filter(isWeak)) });
  };

  VIEWS.quick = () => {
    go("quiz", { title: "Práctica rápida", qs: pick(ALL, 20) }, false);
  };

  VIEWS.errors = () => {
    const qs = shuffle(ALL.filter(isWeak));
    if (!qs.length) { page().innerHTML = head("Mis errores") + '<div class="card cz-empty">Nada pendiente. Una pregunta sale de esta lista cuando la acertás dos veces seguidas.</div>'; wire(page()); return; }
    go("quiz", { title: "Mis errores", qs }, false);
  };

  // práctica con corrección inmediata
  VIEWS.quiz = (arg) => {
    let i = 0, ok = 0; const wrong = [];
    const qs = arg.qs;
    if (!qs.length) { page().innerHTML = head(arg.title) + '<div class="card cz-empty">No hay preguntas acá todavía.</div>'; wire(page()); return; }
    const show = () => {
      const q = qs[i], opts = shuffle(q.o.map((t, k) => ({ t, ok: k === 0 })));
      page().innerHTML = head(arg.title, `${i + 1} / ${qs.length} · ${esc(areaOf(q.a).short)}`) + `
        <div class="cz-bar"><i style="width:${(i / qs.length) * 100}%"></i></div>
        <div class="cz-q">${esc(q.q)}</div>
        <div class="cz-opts">${opts.map((o, k) => `<button class="cz-opt" data-k="${k}">${esc(o.t)}</button>`).join("")}</div>
        <div id="fb"></div>`;
      wire(page());
      page().querySelectorAll(".cz-opt").forEach((b) => (b.onclick = () => {
        const k = +b.dataset.k, good = opts[k].ok;
        page().querySelectorAll(".cz-opt").forEach((x, j) => { x.disabled = true; if (opts[j].ok) x.classList.add("ok"); });
        if (!good) { b.classList.add("bad"); wrong.push(q); } else ok++;
        record(q, good); save();
        $("#fb").innerHTML = `<div class="cz-fb ${good ? "ok" : "bad"}"><b>${good ? "¡Bien!" : "No era esa."}</b>${q.e ? `<p>${esc(q.e)}</p>` : ""}</div>
          <button class="act cz-next" id="nx">${i + 1 < qs.length ? "Siguiente ›" : "Ver resultado"}</button>`;
        $("#nx").onclick = () => { i++; i < qs.length ? show() : end(); };
        $("#nx").scrollIntoView({ behavior: "smooth", block: "nearest" });
      }));
    };
    const end = () => {
      const p = Math.round((ok / qs.length) * 100);
      page().innerHTML = head(arg.title, "resultado") + `
        <div class="card cz-res"><div class="cz-score ${p >= 70 ? "ok" : "bad"}">${ok}/${qs.length}</div><div class="mono muted">${p}% de aciertos</div></div>
        ${wrong.length ? `<h3 class="cz-h3">Para repasar</h3>${wrong.map(rev).join("")}` : '<div class="card cz-empty">¡Todas bien!</div>'}
        <div class="cz-row2"><button class="act" id="again">Otra tanda</button><button class="act ghost" data-back>Volver</button></div>`;
      wire(page());
      $("#again").onclick = () => { const pool = arg.qs; go("quiz", { title: arg.title, qs: shuffle(pool) }, false); };
    };
    show();
  };
  const rev = (q, picked) => `<div class="card cz-rev"><div class="mono muted cz-sub">${esc(areaOf(q.a).short)}</div><b>${esc(q.q)}</b>${picked ? `<div class="cz-mine bad">tu respuesta: ${esc(picked)}</div>` : ""}<div class="cz-ans">✓ ${esc(q.o[0])}</div>${q.e ? `<p class="muted">${esc(q.e)}</p>` : ""}</div>`;

  // ------------------------------------------------------------------ simulacro
  let simState = null;
  VIEWS.simintro = () => {
    const last = S.sims.slice(-5).reverse();
    page().innerHTML = head("Simulacro", "como el examen: sin ayuda hasta el final") + `
      <div class="card cz-pad">
        <p><b>${SIM_N} preguntas</b> repartidas según los 4 bloques del temario (marco legal, geopolítica, seguridad de la información y razonamiento). <b>${SIM_MIN} minutos</b>. Podés saltar y volver. Al final ves la nota sobre 10 y qué repasar.</p>
        <p class="muted">La cantidad de preguntas y el tiempo del examen real los informa el instructivo de la ENI.</p>
        <button class="act cz-next" id="start">Empezar</button>
      </div>
      ${last.length ? `<h3 class="cz-h3">Últimos simulacros</h3><div class="cz-list">${last.map((x) => `<div class="cz-row"><span class="grow mono">${new Date(x.t).toLocaleString("es-AR", { day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit" })}</span><span class="cz-pct ${x.score >= PASS ? "ok" : "bad"}">${x.score.toFixed(1)}</span></div>`).join("")}</div>` : ""}`;
    wire(page());
    $("#start").onclick = () => go("sim", null, false);
  };

  VIEWS.sim = () => {
    // reparto por peso de cada área
    const areas = window.CAREAS.filter((a) => a.w > 0);
    const wsum = areas.reduce((s, a) => s + a.w, 0);
    let qs = [];
    areas.forEach((a) => { qs = qs.concat(pick(byArea(a.id), Math.round((a.w / wsum) * SIM_N))); });
    qs = shuffle(qs).slice(0, SIM_N);
    simState = { qs: qs.map((q) => ({ q, opts: shuffle(q.o.map((t, k) => ({ t, ok: k === 0 }))), sel: -1 })), i: 0, end: Date.now() + SIM_MIN * 60000, done: false };
    renderSim();
    timer = setInterval(tickSim, 1000);
  };
  function tickSim() {
    const el = $("#clock"); if (!el || !simState) return;
    const left = Math.max(0, simState.end - Date.now());
    const m = Math.floor(left / 60000), s = Math.floor((left % 60000) / 1000);
    el.textContent = `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
    el.classList.toggle("bad", left < 5 * 60000);
    if (left <= 0) { flash("Se terminó el tiempo"); finishSim(); }
  }
  function renderSim() {
    const st = simState, it = st.qs[st.i];
    const answered = st.qs.filter((x) => x.sel >= 0).length;
    page().innerHTML = `
      <div class="cz-simbar"><span class="mono" id="clock">--:--</span><span class="mono muted">${answered}/${st.qs.length}</span><button class="act sm" id="send">Entregar</button></div>
      <div class="cz-dots">${st.qs.map((x, k) => `<button class="${k === st.i ? "on" : ""} ${x.sel >= 0 ? "done" : ""}" data-j="${k}">${k + 1}</button>`).join("")}</div>
      <div class="mono muted cz-sub">pregunta ${st.i + 1}</div>
      <div class="cz-q">${esc(it.q.q)}</div>
      <div class="cz-opts">${it.opts.map((o, k) => `<button class="cz-opt ${it.sel === k ? "sel" : ""}" data-k="${k}">${esc(o.t)}</button>`).join("")}</div>
      <div class="cz-row2"><button class="act ghost" id="prev" ${st.i ? "" : "disabled"}>‹ Anterior</button><button class="act" id="next">${st.i + 1 < st.qs.length ? "Siguiente ›" : "Revisar"}</button></div>`;
    tickSim();
    page().querySelectorAll(".cz-opt").forEach((b) => (b.onclick = () => { it.sel = +b.dataset.k; renderSim(); }));
    page().querySelectorAll(".cz-dots button").forEach((b) => (b.onclick = () => { st.i = +b.dataset.j; renderSim(); }));
    $("#prev").onclick = () => { if (st.i) { st.i--; renderSim(); } };
    $("#next").onclick = () => { if (st.i + 1 < st.qs.length) { st.i++; renderSim(); } else { const n = st.qs.findIndex((x) => x.sel < 0); if (n >= 0) { st.i = n; renderSim(); flash("Te falta responder la " + (n + 1)); } else confirmSend(); } };
    $("#send").onclick = confirmSend;
  }
  function confirmSend() {
    const left = simState.qs.filter((x) => x.sel < 0).length;
    ask(left ? `Te quedan ${left} sin responder. ¿Entregar igual?` : "¿Entregar el simulacro?", finishSim, "Entregar");
  }
  function finishSim() {
    if (!simState || simState.done) return;
    simState.done = true; clearInterval(timer); timer = null;
    cur = { view: "simintro" };   // "otro simulacro" / atrás vuelven a la presentación, no a un examen nuevo
    const st = simState; let ok = 0; const per = {};
    st.qs.forEach((x) => {
      const good = x.sel >= 0 && x.opts[x.sel].ok;
      if (good) ok++;
      record(x.q, good);
      const p = per[x.q.a] || (per[x.q.a] = { ok: 0, n: 0 }); p.n++; if (good) p.ok++;
    });
    const score = Math.round((ok / st.qs.length) * 100) / 10;
    S.sims.push({ t: Date.now(), score, ok, n: st.qs.length }); if (S.sims.length > 40) S.sims.shift();
    save();
    const used = Math.round((SIM_MIN * 60000 - Math.max(0, st.end - Date.now())) / 60000);
    const wrong = st.qs.filter((x) => !(x.sel >= 0 && x.opts[x.sel].ok));
    page().innerHTML = head("Resultado del simulacro", `${used} min usados`) + `
      <div class="card cz-res"><div class="cz-score ${score >= PASS ? "ok" : "bad"}">${score.toFixed(1)}</div><div class="mono muted">${ok}/${st.qs.length} correctas · ${score >= PASS ? "aprobado (≥ 7)" : "por debajo de 7"}</div></div>
      <h3 class="cz-h3">Por área</h3>
      <div class="cz-list">${Object.entries(per).sort((a, b) => a[1].ok / a[1].n - b[1].ok / b[1].n).map(([a, p]) => { const v = Math.round((p.ok / p.n) * 100); return `<button class="cz-row" data-go="area:${a}"><span class="cz-ic">${areaOf(a).ic}</span><span class="grow"><b>${esc(areaOf(a).short)}</b><i class="mono">${p.ok}/${p.n}</i></span><span class="cz-pct ${v >= 70 ? "ok" : v >= 50 ? "mid" : "bad"}">${v}%</span></button>`; }).join("")}</div>
      ${wrong.length ? `<h3 class="cz-h3">Las que fallaste (${wrong.length})</h3>${wrong.map((x) => rev(x.q, x.sel >= 0 ? x.opts[x.sel].t : "sin responder")).join("")}` : ""}
      <div class="cz-row2"><button class="act" data-go="simintro">Otro simulacro</button><button class="act ghost" id="home">Inicio</button></div>`;
    wire(page());
    $("#home").onclick = () => { stack.length = 0; cur = null; go("home", null, false); };
  }

  // ------------------------------------------------------------------ fichas
  VIEWS.flash = (id) => {
    const pool = shuffle(id ? byArea(id) : ALL).sort((x, y) => (S.flash[x.id] === "ok") - (S.flash[y.id] === "ok"));
    let i = 0, open = false;
    const show = () => {
      if (!pool.length) { page().innerHTML = head("Fichas") + '<div class="card cz-empty">Sin fichas.</div>'; wire(page()); return; }
      const q = pool[i % pool.length], known = Object.values(S.flash).filter((v) => v === "ok").length;
      page().innerHTML = head("Fichas" + (id ? " · " + areaOf(id).short : ""), `${(i % pool.length) + 1} / ${pool.length} · ${known} marcadas «la sé»`) + `
        <div class="card cz-card ${open ? "open" : ""}" id="cd">
          <div class="mono muted cz-sub">${esc(areaOf(q.a).short)}</div>
          <div class="cz-cq">${esc(q.q)}</div>
          ${open ? `<div class="cz-ca">${esc(q.o[0])}</div>${q.e ? `<p class="muted">${esc(q.e)}</p>` : ""}` : '<div class="muted mono cz-tap">tocá para ver la respuesta</div>'}
        </div>
        ${open ? '<div class="cz-row2"><button class="act ghost" id="rep">Repasar</button><button class="act" id="ok">La sé</button></div>' : ""}`;
      wire(page());
      $("#cd").onclick = () => { if (!open) { open = true; show(); } };
      if (open) {
        $("#rep").onclick = () => { S.flash[q.id] = "rep"; save(); open = false; i++; show(); };
        $("#ok").onclick = () => { S.flash[q.id] = "ok"; save(); open = false; i++; show(); };
      }
    };
    show();
  };

  // ------------------------------------------------------------------ apuntes
  VIEWS.notes = () => {
    page().innerHTML = head("Apuntes", "lo esencial de cada área") + '<div class="cz-list">' +
      window.CAREAS.filter((a) => window.CNOTES[a.id]).map((a) => `<button class="cz-row" data-go="note:${a.id}"><span class="cz-ic">${a.ic}</span><span class="grow"><b>${esc(a.name)}</b></span><span class="muted">›</span></button>`).join("") + "</div>";
    wire(page());
  };
  VIEWS.note = (id) => {
    const a = areaOf(id);
    page().innerHTML = head(a.name, "apunte") + `<div class="card cz-note sel">${window.CNOTES[id]}</div>
      <div class="cz-row2"><button class="act" id="pr">Practicar esta área</button></div>`;
    wire(page());
    $("#pr").onclick = () => go("quiz", { title: a.short, qs: pick(byArea(id), 10) });
  };

  // ------------------------------------------------------------------ día del examen
  VIEWS.check = () => {
    const done = window.CCHECK.filter((_, i) => S.chk[i]).length;
    page().innerHTML = head("Día del examen", `${done}/${window.CCHECK.length} listos`) + `
      <div class="card cz-pad">${window.CCHECK.map((t, i) => `<label class="cz-chk"><input type="checkbox" data-i="${i}" ${S.chk[i] ? "checked" : ""}><span>${esc(t)}</span></label>`).join("")}</div>
      <h3 class="cz-h3">Durante el examen</h3>
      <div class="card cz-pad"><ul class="cz-tips">${window.CTIPS.map((t) => `<li>${esc(t)}</li>`).join("")}</ul></div>`;
    wire(page());
    page().querySelectorAll("input[type=checkbox]").forEach((c) => (c.onchange = () => { S.chk[c.dataset.i] = c.checked; save(); VIEWS.check(); }));
  };

  // ------------------------------------------------------------------ mis preguntas y temario
  VIEWS.mine = () => {
    const opts = window.CAREAS.filter((a) => a.id !== "mias").map((a) => `<option value="${a.id}">${esc(a.short)}</option>`).join("");
    page().innerHTML = head("Mis preguntas", "sumá las tuyas · se mezclan con el resto") + `
      <div class="card cz-pad cz-form">
        <label>Tema<select id="ma"><option value="mias">Mías (general)</option>${opts}</select></label>
        <label>Pregunta<textarea id="mq" rows="2" placeholder="Escribí la pregunta"></textarea></label>
        <label>Respuesta correcta<input id="m0" placeholder="La correcta"></label>
        <label>Incorrectas<input id="m1" placeholder="Incorrecta 1"><input id="m2" placeholder="Incorrecta 2"><input id="m3" placeholder="Incorrecta 3"></label>
        <label>Explicación (opcional)<input id="me" placeholder="Por qué es así"></label>
        <button class="act cz-next" id="madd">Guardar pregunta</button>
      </div>
      ${S.mine.length ? `<h3 class="cz-h3">Cargadas (${S.mine.length})</h3>${S.mine.map((m, k) => `<div class="card cz-rev"><div class="mono muted cz-sub">${esc(areaOf(m.a).short)}</div><b>${esc(m.q)}</b><div class="cz-ans">✓ ${esc(m.o[0])}</div><button class="act ghost sm" data-del="${k}">Borrar</button></div>`).join("")}` : ""}
      <h3 class="cz-h3">Temario oficial</h3>
      <div class="card cz-pad cz-form"><textarea id="tm" rows="6" placeholder="Cuando llegue el instructivo de la ENI, pegá acá los temas para tenerlos a mano.">${esc(S.temario || "")}</textarea><button class="act ghost" id="tms">Guardar temario</button></div>`;
    wire(page());
    $("#madd").onclick = () => {
      const q = $("#mq").value.trim(), o = ["#m0", "#m1", "#m2", "#m3"].map((s) => $(s).value.trim());
      if (!q || o.some((x) => !x)) { flash("Completá la pregunta y las 4 opciones"); return; }
      if (new Set(o).size < 4) { flash("Las 4 opciones tienen que ser distintas"); return; }
      const a = $("#ma").value;
      S.mine.push({ id: "m" + Date.now().toString(36), a, q, o, e: $("#me").value.trim() });
      save(); build(); flash("Guardada"); VIEWS.mine();
    };
    page().querySelectorAll("[data-del]").forEach((b) => (b.onclick = () => ask("¿Borrar esta pregunta?", () => { S.mine.splice(+b.dataset.del, 1); save(); build(); VIEWS.mine(); }, "Borrar")));
    $("#tms").onclick = () => { S.temario = $("#tm").value; save(); flash("Temario guardado"); };
  };

  // ------------------------------------------------------------------ arranque
  window.Concurso = {
    start() {
      store.invoke("store_get", { key: KEY }).then((v) => {
        try { if (v) S = Object.assign(S, JSON.parse(v)); } catch (e) {}
      }).catch(() => {}).finally(() => { build(); go("home", null, false); });
    }
  };
})();
