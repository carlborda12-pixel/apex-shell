// Academia: ruta de ciberseguridad de cero a avanzado con lecciones, quiz, repaso y terminal propia con laboratorios.
// Contenido en academy-data*.js, escenarios en academy-labs.js y la terminal en term.js. El progreso se guarda en el store "academy".
"use strict";
const Academy = (() => {
  const { h, icon, btn, head } = Apex;
  let view = { v: "home" }, st = null, root = null, term = null;

  // ------------------------------------------------------------ tramos: básico (para cualquiera), intermedio y avanzado
  const TIERS = [
    { n: "básico", code: "B", d: "para cualquiera · no hace falta saber de informática" },
    { n: "intermedio", code: "I", d: "para quien ya usa la compu con soltura y quiere entender cómo funciona por dentro" },
    { n: "avanzado", code: "A", d: "para quien quiere dedicarse: ataque, defensa e investigación" },
  ];
  AcademyData.sort((a, b) => (a.tier ?? 1) - (b.tier ?? 1) || (a.ord ?? 9) - (b.ord ?? 9));
  { const cnt = [0, 0, 0]; for (const m of AcademyData) { const t = m.tier ?? 1; m.tier = t; m.n = TIERS[t].code + (++cnt[t]); } }
  // simulador de la lección de phishing y nivel de cada laboratorio según la lección que lo usa
  { const f3 = AcademyData.flatMap(m => m.lessons).find(l => l.id === "f3"); if (f3 && typeof AcademySpotF3 !== "undefined") f3.spot = AcademySpotF3; }
  for (const m of AcademyData) for (const l of m.lessons) if (l.lab) { const lb = AcademyLabs.get(l.lab); if (lb && !lb.lvSet) { lb.lv = m.n; lb.lvSet = true; } }
  // glosario: una expresión por palabra (las que tienen mayúsculas distinguen mayúsculas)
  const GLOSS = (typeof AcademyGlossary === "undefined" ? [] : AcademyGlossary).map(([k, text, al = []]) => {
    const alts = [k, ...al].sort((a, b) => b.length - a.length).map(x => x.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"));
    return { k, text, re: new RegExp(`(?<![\\p{L}\\p{N}])(?:${alts.join("|")})(?![\\p{L}\\p{N}])`, /[A-Z]/.test(k) ? "u" : "iu") };
  });

  // ------------------------------------------------------------ progreso
  const blank = () => ({ done: {}, labs: {}, spots: {}, xp: 0, days: [], wrong: [], free: false, start: null });
  async function load() { if (!st) { st = { ...blank(), ...(await Apex.store.get("academy", {})) }; if (st.start == null && Object.keys(st.done).length) st.start = 0; } return st; }
  const save = () => Apex.store.set("academy", st);
  function addXp(n) {
    if (n <= 0) return; const before = rank().i; st.xp += n;
    const d = new Date().toISOString().slice(0, 10); if (!st.days.includes(d)) st.days = [...st.days.slice(-60), d];
    save(); if (rank().i > before) Apex.flash(`> subiste de rango: ${rank().n}`);
  }
  const RANKS = [[0, "novato"], [400, "aprendiz"], [1200, "operador"], [2400, "analista"], [3800, "pentester"], [5400, "especialista"], [7200, "élite"]];
  function rank(xp = st?.xp || 0) {
    let i = 0; while (i + 1 < RANKS.length && xp >= RANKS[i + 1][0]) i++;
    const next = RANKS[i + 1]; return { i, n: RANKS[i][1], from: RANKS[i][0], to: next ? next[0] : null, next: next ? next[1] : null };
  }
  function streak() {
    const set = new Set(st.days); let n = 0; const d = new Date();
    if (!set.has(d.toISOString().slice(0, 10))) d.setDate(d.getDate() - 1);
    while (set.has(d.toISOString().slice(0, 10))) { n++; d.setDate(d.getDate() - 1); }
    return n;
  }
  const lessons = () => AcademyData.flatMap(m => m.lessons.map(l => ({ ...l, mod: m })));
  const modDone = m => m.lessons.filter(l => st.done[l.id]).length;
  const labDone = id => { const l = AcademyLabs.get(id); return l && (st.labs[id]?.goals || []).length >= l.goals.length && l.goals.length > 0; };
  const enough = m => modDone(m) >= Math.ceil(m.lessons.length * 0.75);
  function unlocked(i) {
    if (st.free || i === 0) return true;
    const m = AcademyData[i], prev = AcademyData[i - 1];
    if (prev.tier !== m.tier) return m.tier <= (st.start ?? 0) || AcademyData.filter(x => x.tier === prev.tier).every(enough);
    return enough(prev);
  }
  function total() { const ls = lessons(); return { done: ls.filter(l => st.done[l.id]).length, all: ls.length }; }

  // ------------------------------------------------------------ texto con formato mínimo
  /** Subraya la primera aparición de cada palabra del glosario; al tocarla, muestra qué significa. */
  function linkGlossary(div) {
    const texts = () => { const out = [], w = document.createTreeWalker(div, NodeFilter.SHOW_TEXT, { acceptNode: n => n.parentElement.closest("pre,code,.gl") ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT }); while (w.nextNode()) out.push(w.currentNode); return out; };
    let nodes = texts(), count = 0;
    for (const g of GLOSS) {
      if (count >= 14) break;
      for (const node of nodes) {
        const m = g.re.exec(node.nodeValue); if (!m) continue;
        const after = node.splitText(m.index); after.nodeValue = after.nodeValue.slice(m[0].length);
        after.parentNode.insertBefore(h("span", { class: "gl", "data-k": g.k, role: "button", tabindex: "0" }, m[0]), after);
        count++; nodes = texts(); break;
      }
    }
    div.addEventListener("click", e => {
      const t = e.target.closest(".gl"); if (!t) return;
      const g = GLOSS.find(x => x.k === t.dataset.k); if (g) Apex.sheet(g.k, h("div", { class: "ac-body" }, h("p", null, g.text), h("div", { class: "s" }, "glosario de la academia")));
    });
    return div;
  }

  function md(src) {
    const esc = s => s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
    const inline = s => esc(s).replace(/`([^`]+)`/g, "<code>$1</code>").replace(/\*\*([^*]+)\*\*/g, "<b>$1</b>");
    function block(ls) {
      let html = "", text = [], list = null;
      const flushText = () => { if (text.length) { html += `<p>${text.map(inline).join("<br>")}</p>`; text = []; } };
      const flushList = () => { if (list) { html += `<${list.tag}>` + list.items.map(it => `<li>${it.h}${it.sub.length ? "<ul>" + it.sub.map(x => `<li>${x}</li>`).join("") + "</ul>" : ""}</li>`).join("") + `</${list.tag}>`; list = null; } };
      for (const l of ls) {
        const m = l.match(/^(\s*)(- |\d+\. )(.*)$/);
        if (m) {
          flushText();
          if (m[1].length >= 2 && list?.items.length) list.items[list.items.length - 1].sub.push(inline(m[3]));
          else { const tag = m[2] === "- " ? "ul" : "ol"; if (!list || list.tag !== tag) { flushList(); list = { tag, items: [] }; } list.items.push({ h: inline(m[3]), sub: [] }); }
        } else { flushList(); text.push(l); }
      }
      flushText(); flushList(); return html;
    }
    const out = [];
    src.split(/\n```\n?/).forEach((b, i) => {
      if (i % 2) { out.push(`<pre>${esc(b.replace(/\n$/, ""))}</pre>`); return; }
      for (const para of b.split(/\n\n+/)) {
        const p = para.replace(/^\n+|\s+$/g, ""); if (!p) continue;
        out.push(p.startsWith("> ") ? `<div class="ac-call">${inline(p.slice(2))}</div>` : block(p.split("\n")));
      }
    });
    const d = h("div", { class: "ac-body" }); d.innerHTML = out.join(""); return d;
  }

  // ------------------------------------------------------------ vistas
  function go(v) { view = v; paint(); document.getElementById("main").scrollTop = 0; }
  async function render(r) { root = r; await load(); paint(); }
  function open(arg) { view = arg === "term" ? { v: "term", lab: "libre" } : arg === "review" ? { v: "review" } : { v: "home" }; }

  function paint() {
    if (!root || !st) return;
    if (term && view.v !== "term") { term.dispose(); term = null; }
    const v = view.v;
    if (v === "lesson") return lessonView(view.id);
    if (v === "quiz") return quizView(view);
    if (v === "term") return termView(view.lab);
    if (v === "review") return reviewView();
    if (v === "spot") return spotView(view);
    homeView();
  }

  function statsCard() {
    const r = rank(), t = total(), s = streak();
    const pct = r.to ? (st.xp - r.from) / (r.to - r.from) : 1;
    return h("div", { class: "card ac-stats" },
      h("div", { class: "ac-rank" }, h("div", { class: "ico" }, icon("cap", 22)), h("div", null, h("div", { class: "s" }, "rango"), h("div", { class: "t" }, r.n))),
      h("div", { class: "grow" },
        h("div", { class: "row", style: "justify-content:space-between" }, h("span", { class: "s mono" }, `${st.xp} xp`), h("span", { class: "s mono" }, r.to ? `${r.to - st.xp} xp para ${r.next}` : "rango máximo")),
        h("div", { class: "bar", style: "margin-top:6px" }, h("i", { style: `width:${Math.max(2, pct * 100)}%` }))),
      h("div", { class: "ac-num" }, h("b", null, `${t.done}/${t.all}`), h("span", { class: "s" }, "lecciones")),
      h("div", { class: "ac-num" }, h("b", null, String(AcademyLabs.all.filter(l => labDone(l.id)).length) + "/" + AcademyLabs.all.filter(l => !l.free).length), h("span", { class: "s" }, "labs")),
      h("div", { class: "ac-num" }, h("b", null, s ? `${s}🔥` : "0"), h("span", { class: "s" }, s === 1 ? "día seguido" : "días seguidos")));
  }

  function tabs(active) {
    return h("div", { class: "btns", style: "margin:14px 0 4px" }, [["home", "ruta"], ["term", "terminal"], ["review", "repaso"]].map(([id, t]) =>
      h("button", { class: "chip" + (active === id ? " on" : ""), onclick: () => go(id === "term" ? { v: "term", lab: view.lab || "libre" } : { v: id }) }, t)));
  }

  function nextLesson() {
    const ok = l => !st.done[l.id] && unlocked(AcademyData.indexOf(l.mod));
    return lessons().find(l => l.mod.tier >= (st.start ?? 0) && ok(l)) || lessons().find(ok);
  }

  function homeView() {
    const nx = nextLesson();
    const ask = st.start == null ? h("div", { class: "card ac-ask" },
      h("div", { class: "t" }, "¿cuánto sabés de informática?"),
      h("div", { class: "s", style: "margin:4px 0 12px" }, "así arrancás donde te sirve. lo podés cambiar cuando quieras con la ruta libre."),
      h("div", { class: "ac-ask-opts" }, [[0, "casi nada", "uso el celular y poco más · empiezo por lo básico"], [1, "me defiendo", "uso la compu con soltura · abro también el intermedio"], [2, "bastante", "trabajo o estudio algo de esto · abro todo"]].map(([v, t, d]) =>
        h("button", { class: "ac-opt", onclick: () => { st.start = v; save(); paint(); } }, h("span", { class: "k" }, String(v + 1)), h("span", null, h("b", null, t), h("span", { class: "s", style: "display:block" }, d)))))) : null;
    root.replaceChildren(head("academia", "学院", h("span", { class: "tag c-ok" }, "para cualquiera")),
      h("div", { class: "s", style: "margin:-8px 0 12px" }, "no hace falta saber de informática: empezá por el básico y avanzá a tu ritmo hasta el avanzado · lecciones cortas, quiz, simulador de estafas y terminal con laboratorios · todo funciona sin internet"),
      ask, statsCard(), tabs("home"),
      nx ? h("div", { class: "card row ac-next click", onclick: () => go({ v: "lesson", id: nx.id }) },
        h("div", { class: "ico" }, icon("play", 18)), h("div", { class: "grow" }, h("div", { class: "s" }, `seguí por acá · nivel ${nx.mod.n}`), h("div", { class: "t" }, nx.t)), btn("empezar", "t", () => go({ v: "lesson", id: nx.id })))
        : h("div", { class: "card" }, h("div", { class: "t" }, "terminaste todas las lecciones 🎉"), h("div", { class: "s" }, "repasá con el modo repaso o completá los laboratorios que falten")),
      ...AcademyData.flatMap((m, i) => [i === 0 || AcademyData[i - 1].tier !== m.tier ? h("div", { class: "ac-tier" }, h("b", null, TIERS[m.tier].n), h("span", null, TIERS[m.tier].d)) : null, modCard(m, i)]),
      h("div", { class: "row", style: "justify-content:center;margin-top:16px;gap:10px" },
        h("label", { class: "s click", style: "display:flex;gap:6px;align-items:center" }, h("input", { type: "checkbox", checked: st.free || null, onchange: e => { st.free = e.target.checked; save(); paint(); } }), "ruta libre (abrir todos los niveles)"),
        btn("reiniciar progreso", "", () => Apex.sheet("¿reiniciar la academia?", h("div", null, h("div", { class: "s" }, "se borran xp, lecciones y laboratorios completados."),
          h("div", { class: "btns c", style: "margin-top:14px" }, btn("reiniciar", "d", () => { st = blank(); save(); Apex.closeSheet(); paint(); }), btn("cancelar", "", Apex.closeSheet)))))));
  }

  function modCard(m, i) {
    const open = unlocked(i), d = modDone(m), n = m.lessons.length;
    const labs = [...new Set(m.lessons.map(l => l.lab).filter(Boolean))];
    return h("div", { class: "card ac-mod" + (open ? "" : " locked") },
      h("div", { class: "row" },
        h("div", { class: "ac-lv" }, h("b", null, m.n), h("span", null, m.kana)),
        h("div", { class: "grow" }, h("div", { class: "t" }, `nivel ${m.n} · ${m.t}`), h("div", { class: "s" }, open ? m.d : AcademyData[i - 1].tier !== m.tier ? `se abre al completar el tramo ${TIERS[AcademyData[i - 1].tier].n} (3/4 de cada nivel)` : `se abre al completar 3/4 del nivel ${AcademyData[i - 1].n}`)),
        h("div", { class: "s mono" }, `${d}/${n}`), open ? null : h("span", { class: "c-mut" }, icon("lock", 16))),
      h("div", { class: "bar", style: "margin:10px 0 6px" }, h("i", { style: `width:${Math.max(2, d * 100 / n)}%` })),
      open ? h("div", { class: "ac-ls" }, m.lessons.map(l => {
        const done = st.done[l.id];
        return h("button", { class: "ac-l" + (done ? " done" : ""), onclick: () => go({ v: "lesson", id: l.id }) },
          h("span", { class: "dot" }, done ? "✓" : "·"), h("span", { class: "grow" }, l.t), l.lab ? h("span", { class: "tag " + (labDone(l.lab) ? "c-ok" : "c-sec"), title: "tiene laboratorio" }, labDone(l.lab) ? "lab ✓" : "lab") : null,
          h("span", { class: "s mono" }, done ? `${done.score}/${l.quiz.length}` : `${l.min} min`));
      })) : null);
  }

  function lessonView(id) {
    const all = lessons(), i = all.findIndex(l => l.id === id), l = all[i];
    if (!l) return go({ v: "home" });
    const done = st.done[l.id], next = all[i + 1], prev = all[i - 1];
    root.replaceChildren(
      h("div", { class: "ac-wrap" },
        h("div", { class: "head" }, h("button", { class: "act", onclick: () => go({ v: "home" }) }, "‹ academia"), h("h1", null, l.t)),
        h("div", { class: "s mono", style: "margin-bottom:10px" }, `nivel ${l.mod.n} · ${l.mod.t} · ${l.min} min de lectura${done ? ` · quiz ${done.score}/${l.quiz.length}` : ""}`),
        linkGlossary(md(l.body)),
        h("div", { class: "ac-keys" }, h("div", { class: "s" }, "para llevarte"), ...l.key.map(k => h("span", { class: "chip" }, k))),
        h("div", { class: "btns c", style: "margin-top:20px" },
          btn(done ? "repetir el quiz" : "hacer el quiz", "t", () => go({ v: "quiz", id: l.id, i: 0, ok: 0, picked: null, order: shuffle(l.quiz.map((_, j) => j)) })),
          l.spot ? btn(st.spots[l.id] != null ? `simulador ✓ ${st.spots[l.id]}/${l.spot.length}` : "simulador: ¿es estafa?", st.spots[l.id] != null ? "" : "t", () => go({ v: "spot", id: l.id, i: 0, ok: 0, picked: null })) : null,
          l.lab ? btn(labDone(l.lab) ? "laboratorio ✓" : "abrir laboratorio", labDone(l.lab) ? "" : "t", () => go({ v: "term", lab: l.lab })) : null),
        h("div", { class: "row", style: "justify-content:space-between;margin-top:22px" },
          prev ? btn("‹ " + prev.t, "", () => go({ v: "lesson", id: prev.id })) : h("span"),
          next ? btn(next.t + " ›", "", () => unlocked(AcademyData.indexOf(next.mod)) ? go({ v: "lesson", id: next.id }) : Apex.flash("ese nivel todavía está cerrado: completá el quiz de esta lección", true)) : h("span"))));
  }

  function shuffle(a) { a = [...a]; for (let i = a.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1)); [a[i], a[j]] = [a[j], a[i]]; } return a; }

  // ------------------------------------------------------------ quiz (por lección o repaso)
  function quizView(q) {
    const items = q.items || lessons().find(l => l.id === q.id).quiz.map((x, j) => ({ ...x, lid: q.id, qi: j }));
    const order = q.order; const k = order[q.i]; const it = items[k];
    if (q.i >= order.length) return quizEnd(q, items);
    const opts = q.optOrder?.[q.i] || (q.optOrder = { ...(q.optOrder || {}), [q.i]: shuffle(it.o.map((_, j) => j)) })[q.i];
    const answered = q.picked != null;
    root.replaceChildren(
      h("div", { class: "ac-wrap" },
        h("div", { class: "head" }, h("button", { class: "act", onclick: () => go(q.items ? { v: "review" } : { v: "lesson", id: q.id }) }, "‹ volver"), h("h1", null, q.items ? "repaso" : "quiz")),
        h("div", { class: "row", style: "justify-content:space-between" }, h("span", { class: "s mono" }, `pregunta ${q.i + 1} de ${order.length}`), h("span", { class: "s mono" }, `${q.ok} correctas`)),
        h("div", { class: "bar", style: "margin:8px 0 18px" }, h("i", { style: `width:${q.i * 100 / order.length}%` })),
        h("div", { class: "ac-q" }, it.q),
        h("div", { class: "ac-opts" }, opts.map((j, n) => h("button", {
          class: "ac-opt" + (answered ? (j === it.a ? " ok" : j === q.picked ? " bad" : " dim") : ""), disabled: answered || null,
          onclick: () => { q.picked = j; if (j === it.a) q.ok++; else st.wrong = [...st.wrong.filter(w => !(w[0] === it.lid && w[1] === it.qi)), [it.lid, it.qi]].slice(-60); if (j === it.a && q.items) st.wrong = st.wrong.filter(w => !(w[0] === it.lid && w[1] === it.qi)); quizView(q); },
        }, h("span", { class: "k" }, "abcd"[n]), h("span", null, it.o[j])))),
        answered ? h("div", { class: "ac-exp " + (q.picked === it.a ? "ok" : "bad") }, h("b", null, q.picked === it.a ? "✓ correcto. " : "✕ no. "), it.e) : null,
        answered ? h("div", { class: "btns c", style: "margin-top:16px" }, btn(q.i + 1 < order.length ? "siguiente" : "ver resultado", "t", () => { q.i++; q.picked = null; quizView(q); })) : null));
  }

  function quizEnd(q, items) {
    const n = q.order.length, ok = q.ok, pass = ok >= Math.ceil(n * 0.75);
    let gained = 0;
    if (!q.items) {
      const prev = st.done[q.id];
      if (pass) {
        const best = Math.max(prev?.score || 0, ok);
        gained = (prev ? 0 : 20) + 15 * (best - (prev?.score || 0));
        st.done[q.id] = { score: best, at: Date.now() };
      }
    } else gained = ok * 5;
    addXp(gained); save();
    const l = !q.items && lessons().find(x => x.id === q.id);
    root.replaceChildren(
      h("div", { class: "head" }, h("button", { class: "act", onclick: () => go({ v: "home" }) }, "‹ academia"), h("h1", null, "resultado")),
      h("div", { class: "ac-wrap center" },
        h("div", { class: "ac-score " + (pass ? "ok" : "bad") }, `${ok}/${n}`),
        h("div", { class: "t", style: "margin-top:8px" }, q.items ? "repaso terminado" : pass ? "¡lección aprobada!" : "casi: necesitás " + Math.ceil(n * 0.75) + " correctas"),
        h("div", { class: "s", style: "margin-top:4px" }, gained ? `+${gained} xp` : pass ? "ya tenías este puntaje" : "releé la lección y volvé a intentar"),
        h("div", { class: "btns c", style: "margin-top:18px" },
          !pass && l ? btn("releer la lección", "", () => go({ v: "lesson", id: l.id })) : null,
          btn("otra vez", pass ? "" : "t", () => go({ ...q, i: 0, ok: 0, picked: null, optOrder: null, order: shuffle(q.order) })),
          l?.lab && pass ? btn("ir al laboratorio", "t", () => go({ v: "term", lab: l.lab })) : null,
          pass && !q.items ? (() => { const nx = nextLesson(); return nx ? btn("siguiente lección ›", l?.lab ? "" : "t", () => go({ v: "lesson", id: nx.id })) : null; })() : null)));
  }

  // ------------------------------------------------------------ simulador ¿es estafa?
  const CANAL = { whatsapp: "whatsapp", sms: "sms", mail: "correo", llamada: "llamada" };
  function spotView(q) {
    const l = lessons().find(x => x.id === q.id); if (!l?.spot) return go({ v: "home" });
    const items = l.spot;
    if (q.i >= items.length) return spotEnd(q, l);
    const it = items[q.i], answered = q.picked != null, right = answered && q.picked === it.estafa;
    const pick = v => { q.picked = v; if (v === it.estafa) q.ok++; spotView(q); };
    root.replaceChildren(h("div", { class: "ac-wrap" },
      h("div", { class: "head" }, h("button", { class: "act", onclick: () => go({ v: "lesson", id: l.id }) }, "‹ volver"), h("h1", null, "¿es estafa?")),
      h("div", { class: "row", style: "justify-content:space-between" }, h("span", { class: "s mono" }, `mensaje ${q.i + 1} de ${items.length}`), h("span", { class: "s mono" }, `${q.ok} bien`)),
      h("div", { class: "bar", style: "margin:8px 0 16px" }, h("i", { style: `width:${q.i * 100 / items.length}%` })),
      h("div", { class: "spot spot-" + it.canal },
        h("div", { class: "spot-top" }, h("span", { class: "tag" }, CANAL[it.canal] || it.canal), h("span", { class: "spot-from" }, it.de)),
        h("div", { class: "spot-msg" }, it.texto)),
      h("div", { class: "s", style: "margin:6px 0 14px;text-align:center" }, "mensaje inventado para practicar · las marcas son ficticias"),
      !answered ? h("div", { class: "spot-btns" },
        h("button", { class: "ac-opt spot-bad", onclick: () => pick(true) }, h("span", { class: "k" }, "🚩"), h("span", null, "es estafa")),
        h("button", { class: "ac-opt spot-ok", onclick: () => pick(false) }, h("span", { class: "k" }, "✓"), h("span", null, "parece legítimo")))
        : h("div", null,
          h("div", { class: "ac-exp " + (right ? "ok" : "bad") }, h("b", null, right ? "✓ bien visto. " : "✕ esta vez no. "), it.estafa ? "Era una estafa. " : "Era un mensaje normal. ", it.e),
          it.senales.length ? h("div", { class: "ac-keys", style: "border:0;padding-top:10px" }, h("div", { class: "s" }, it.estafa ? "señales de alerta" : "a tener en cuenta"), ...it.senales.map(x => h("span", { class: "chip" }, x))) : null,
          h("div", { class: "btns c", style: "margin-top:14px" }, btn(q.i + 1 < items.length ? "siguiente" : "ver resultado", "t", () => { q.i++; q.picked = null; spotView(q); })))));
  }
  function spotEnd(q, l) {
    const n = l.spot.length, prev = st.spots[l.id] ?? 0, best = Math.max(prev, q.ok);
    const gained = 10 * (best - prev); st.spots[l.id] = best; addXp(gained); save();
    root.replaceChildren(h("div", { class: "ac-wrap center" },
      h("div", { class: "ac-score " + (q.ok >= n * 0.75 ? "ok" : "bad") }, `${q.ok}/${n}`),
      h("div", { class: "t", style: "margin-top:8px" }, q.ok === n ? "¡no te engaña nadie!" : q.ok >= n * 0.75 ? "muy bien" : "casi: repasá las señales y probá de nuevo"),
      h("div", { class: "s", style: "margin-top:4px" }, gained ? `+${gained} xp` : "ya tenías este puntaje"),
      h("div", { class: "btns c", style: "margin-top:18px" }, btn("otra vez", "", () => go({ v: "spot", id: l.id, i: 0, ok: 0, picked: null })), btn("volver a la lección", "t", () => go({ v: "lesson", id: l.id })))));
  }

  function reviewView() {
    const doneLessons = lessons().filter(l => st.done[l.id]);
    const pool = doneLessons.flatMap(l => l.quiz.map((x, j) => ({ ...x, lid: l.id, qi: j })));
    const wrong = st.wrong.map(([lid, qi]) => pool.find(p => p.lid === lid && p.qi === qi)).filter(Boolean);
    root.replaceChildren(head("academia", "学院"), statsCard(), tabs("review"),
      h("div", { class: "card", style: "margin-top:10px" },
        h("div", { class: "t" }, "repaso"),
        h("div", { class: "s", style: "margin:4px 0 12px" }, pool.length ? `10 preguntas al azar de las ${doneLessons.length} lecciones que aprobaste. primero salen las que erraste (${wrong.length} pendientes). +5 xp por acierto.` : "todavía no aprobaste ninguna lección. el repaso usa las preguntas de las lecciones aprobadas."),
        pool.length ? btn("empezar repaso", "t", () => {
          const rest = shuffle(pool.filter(p => !wrong.includes(p)));
          const items = [...shuffle(wrong), ...rest].slice(0, 10);
          go({ v: "quiz", items, i: 0, ok: 0, picked: null, order: items.map((_, j) => j) });
        }) : btn("ir a la primera lección", "t", () => go({ v: "lesson", id: lessons()[0].id }))),
      h("div", { class: "card", style: "margin-top:10px" }, h("div", { class: "t" }, "glosario rápido"),
        h("div", { class: "ac-gloss" }, lessons().filter(l => st.done[l.id]).flatMap(l => l.key.map(k => h("span", { class: "chip", title: l.t }, k))))));
  }

  // ------------------------------------------------------------ terminal + laboratorio
  function termView(labId) {
    const lab = AcademyLabs.get(labId) || AcademyLabs.get("libre");
    const prog = st.labs[lab.id] || (st.labs[lab.id] = { goals: [] });
    const goalsBox = h("div", { class: "ac-goals" }), hintBox = h("div");
    let hintN = 0;
    const paintGoals = () => goalsBox.replaceChildren(...(lab.goals.length ? lab.goals.map((g, i) => h("div", { class: "ac-goal" + (prog.goals.includes(i) ? " done" : "") }, h("span", { class: "dot" }, prog.goals.includes(i) ? "✓" : String(i + 1)), h("span", null, g.t))) : [h("div", { class: "s" }, "sin objetivos: practicá libremente")]));
    const select = h("select", { class: "field", onchange: e => go({ v: "term", lab: e.target.value }) },
      AcademyLabs.all.map(l => h("option", { value: l.id, selected: l.id === lab.id || null }, `${l.lv} · ${l.t}${labDone(l.id) ? " ✓" : ""}`)));
    const tbox = h("div", { class: "term" });
    root.replaceChildren(head("academia", "学院"), tabs("term"),
      h("div", { class: "ac-lab" },
        h("div", { class: "ac-side card" },
          select,
          h("div", { class: "t", style: "margin-top:12px" }, lab.t, lab.xp ? h("span", { class: "s" }, ` · ${lab.xp} xp`) : null),
          h("div", { class: "s", style: "margin:6px 0 12px;line-height:1.5" }, lab.brief),
          h("div", { class: "s mono", style: "margin-bottom:6px" }, "objetivos"), goalsBox,
          hintBox,
          h("div", { class: "btns", style: "margin-top:12px" },
            lab.hints.length ? btn("pista", "", () => showHint()) : null,
            btn("reiniciar", "", () => go({ v: "term", lab: lab.id }))),
          h("div", { class: "s", style: "margin-top:12px;line-height:1.5" }, "las banderas tienen la forma APX{…}. para entregar una bandera o una respuesta escribí ", h("code", null, "flag lo-que-encontraste"), ".")),
        tbox));
    paintGoals();
    function showHint() {
      if (hintN >= lab.hints.length) { hintBox.replaceChildren(h("div", { class: "ac-hint" }, "no hay más pistas: " + lab.hints[lab.hints.length - 1])); return; }
      hintBox.replaceChildren(h("div", { class: "ac-hint" }, h("b", null, `pista ${hintN + 1}/${lab.hints.length}: `), lab.hints[hintN])); hintN++;
      return lab.hints[hintN - 1];
    }
    term = Terminal(tbox, lab, {
      onSpecial: async (kind, text, T) => {
        if (kind === "goals") { lab.goals.forEach((g, i) => T.line(`${prog.goals.includes(i) ? "[✓]" : "[ ]"} ${g.t}`, prog.goals.includes(i) ? "ok" : "")); if (!lab.goals.length) T.line("terminal libre: no hay objetivos", "dim"); }
        else if (kind === "hint") { const x = showHint(); T.line(x ? "pista: " + x : "no hay más pistas", "dim"); }
        else if (kind === "reset") go({ v: "term", lab: lab.id });
        else if (kind === "flag") {
          const v = (text || "").trim(); if (!v) { T.line("uso: flag APX{...}  ·  o  ·  flag <respuesta>", "err"); return; }
          let hit = -1;
          for (let i = 0; i < lab.goals.length; i++) {
            const g = lab.goals[i]; if (prog.goals.includes(i)) continue;
            if (g.flag && v === g.flag) { hit = i; break; }
            if (g.answer && g.answer.some(a => a.toLowerCase() === v.toLowerCase())) { hit = i; break; }
            if (g.answerFn && await g.answerFn(T.S, v)) { hit = i; break; }
          }
          if (hit >= 0) complete(hit, T);
          else if (lab.goals.some((g, i) => prog.goals.includes(i) && (g.flag === v || g.answer?.some(a => a.toLowerCase() === v.toLowerCase())))) T.line("esa ya la entregaste ✓", "dim");
          else T.line(AcademyLabs.flagRe.test(v) ? "✕ bandera incorrecta" : "✕ respuesta incorrecta", "err");
        }
      },
      after: T => lab.goals.forEach((g, i) => { if (g.check && !prog.goals.includes(i)) { try { if (g.check(T.S)) complete(i, T); } catch { } } }),
    });
    function complete(i, T) {
      prog.goals = [...new Set([...prog.goals, i])]; st.labs[lab.id] = prog;
      const per = Math.round(lab.xp / Math.max(1, lab.goals.length));
      T.line(`✓ objetivo cumplido: ${lab.goals[i].t}  (+${per} xp)`, "ok"); addXp(per);
      if (prog.goals.length >= lab.goals.length) { prog.at = Date.now(); T.line(`★ laboratorio completo: ${lab.t}`, "ok"); Apex.flash(`> laboratorio completo: ${lab.t}`); }
      save(); paintGoals();
    }
  }

  // ------------------------------------------------------------ componente de terminal
  function Terminal(box, lab, hooks) {
    const out = h("div", { class: "tout" });
    const pl1 = h("div", { class: "pl1" }), pre = h("span", { class: "pl2" });
    const inp = h("input", { class: "tin", spellcheck: "false", autocomplete: "off", autocapitalize: "off" });
    const inLine = h("div", { class: "tline" }, pre, inp);
    box.replaceChildren(out, pl1, inLine);
    // en el celular: barra de teclas que el teclado táctil no tiene a mano
    if (window.APEX_MOBILE) {
      const put = t => { const a = inp.selectionStart ?? inp.value.length, b = inp.selectionEnd ?? a; inp.value = inp.value.slice(0, a) + t + inp.value.slice(b); inp.setSelectionRange(a + t.length, a + t.length); inp.focus(); };
      const key = (lbl, fn, cls = "") => h("button", { class: "tk " + cls, onmousedown: e => e.preventDefault(), ontouchstart: e => { e.preventDefault(); fn(); }, onclick: fn }, lbl);
      const histMove = d => inp.dispatchEvent(new KeyboardEvent("keydown", { key: d < 0 ? "ArrowUp" : "ArrowDown", bubbles: true }));
      box.after(h("div", { class: "tkeys" },
        key("tab", () => { if (!T.S.ask) complete(); inp.focus(); }, "w"), key("↑", () => histMove(-1)), key("↓", () => histMove(1)),
        ...["|", "/", "-", "~", ".", "*", "'", ">", "$"].map(c => key(c, () => put(c))),
        ...["ls -la", "cd ", "cat ", "grep ", "sudo ", "flag "].map(c => key(c.trim(), () => put(c), "w")),
        key("⏎", () => submit(), "go")));
    }
    let hi = -1, draft = "", busy = false, n = 0;
    const T = { S: null, line };
    function line(text, cls = "") {
      if (text == null) return;
      const d = h("div", { class: "tl " + cls }); d.textContent = text; out.append(d); n++;
      if (n > 1500) { out.firstChild?.remove(); n--; }
    }
    const print = (text, kind) => {
      if (kind === "clear") { out.replaceChildren(); n = 0; return; }
      if (["goals", "hint", "flag", "reset"].includes(kind)) { queue.push([kind, text]); return; }
      line(text, kind || "");
    };
    let queue = [];
    T.S = new Term.Session(lab, print);
    function promptParts() {
      if (T.S.ask) { pl1.textContent = ""; pre.textContent = T.S.ask.label; inp.type = T.S.ask.secret ? "password" : "text"; return; }
      const p = T.S.prompt(); inp.type = "text";
      pl1.replaceChildren(h("span", { class: "b" }, "┌──("), h("span", { class: p.root ? "r" : "u" }, `${p.user}㉿${p.host}`), h("span", { class: "b" }, ")-["), h("span", { class: "w" }, p.path), h("span", { class: "b" }, "]"));
      pre.replaceChildren(h("span", { class: "b" }, "└─"), h("span", { class: p.root ? "r" : "u" }, p.root ? "# " : "$ "));
    }
    async function submit() {
      if (busy) return; const v = inp.value; inp.value = ""; hi = -1;
      if (T.S.ask) line(T.S.ask.label + (T.S.ask.secret ? "" : v), "dim");
      else { const p = T.S.prompt(); line(`┌──(${p.user}㉿${p.host})-[${p.path}]`, "pr"); line(`└─${p.root ? "#" : "$"} ${v}`, "pr2"); }
      busy = true; inLine.classList.add("busy");
      try { await T.S.run(v); } catch (e) { line(String(e.message || e), "err"); }
      for (const [k, t] of queue.splice(0)) await hooks.onSpecial(k, t, T);
      hooks.after(T);
      busy = false; inLine.classList.remove("busy"); promptParts(); box.scrollTop = box.scrollHeight; inp.focus();
    }
    function complete() {
      const v = inp.value, parts = v.split(/\s+/), last = parts[parts.length - 1];
      if (parts.length === 1) { const c = Term.COMMANDS().filter(x => x.startsWith(last)); if (c.length === 1) inp.value = c[0] + " "; else if (c.length) line(c.join("  "), "dim"); return; }
      const slash = last.lastIndexOf("/"), dirPart = slash >= 0 ? last.slice(0, slash + 1) : "", base = last.slice(slash + 1);
      const d = T.S.node(dirPart || "."); if (!d?.d) return;
      const hits = [...d.kids.keys()].filter(k => k.startsWith(base) && (base.startsWith(".") || !k.startsWith("."))).sort();
      if (hits.length === 1) { const x = d.kids.get(hits[0]); parts[parts.length - 1] = dirPart + hits[0] + (x.d ? "/" : " "); inp.value = parts.join(" "); }
      else if (hits.length > 1) {
        let common = hits[0]; for (const k of hits) while (!k.startsWith(common)) common = common.slice(0, -1);
        if (common.length > base.length) { parts[parts.length - 1] = dirPart + common; inp.value = parts.join(" "); } else line(hits.join("  "), "dim");
      }
    }
    inp.addEventListener("keydown", e => {
      if (e.key === "Enter") { e.preventDefault(); submit(); }
      else if (e.key === "Tab") { e.preventDefault(); if (!T.S.ask) complete(); }
      else if (e.key === "ArrowUp" && !T.S.ask) { e.preventDefault(); const hs = T.S.hist; if (!hs.length) return; if (hi < 0) { draft = inp.value; hi = hs.length; } hi = Math.max(0, hi - 1); inp.value = hs[hi]; }
      else if (e.key === "ArrowDown" && !T.S.ask) { e.preventDefault(); const hs = T.S.hist; if (hi < 0) return; hi++; if (hi >= hs.length) { hi = -1; inp.value = draft; } else inp.value = hs[hi]; }
      else if (e.key === "l" && e.ctrlKey) { e.preventDefault(); out.replaceChildren(); n = 0; }
      else if (e.key === "c" && e.ctrlKey && !getSelection().toString()) { e.preventDefault(); line((T.S.ask ? T.S.ask.label : "$ ") + inp.value + "^C", "dim"); inp.value = ""; T.S.ask = null; promptParts(); }
      e.stopPropagation();
    });
    box.addEventListener("mouseup", () => { if (!getSelection().toString()) inp.focus(); });
    line("apex terminal de práctica · linux simulado: nada se ejecuta en tu pc", "dim");
    line(lab.free ? "escribí help para ver las órdenes" : `laboratorio: ${lab.t} · escribí objetivos, pista o help`, "dim");
    (async () => {
      if (lab.prepare) await lab.prepare({ hosts: T.S.hosts });
      promptParts(); if (!window.APEX_MOBILE) setTimeout(() => inp.focus(), 30);
    })();
    return { dispose() { }, T };
  }

  // teclas en el quiz: a-d o 1-4 eligen, enter sigue
  addEventListener("keydown", e => {
    if (view.v !== "quiz" || !root?.isConnected || e.target.matches?.("input,textarea,select")) return;
    if (view.picked == null) { const n = "abcd".indexOf(e.key.toLowerCase()), m = "1234".indexOf(e.key); const i = n >= 0 ? n : m; if (i >= 0) root.querySelectorAll(".ac-opt")[i]?.click(); }
    else if (e.key === "Enter") root.querySelector(".ac-exp + .btns .act")?.click();
  });

  /** Botón atrás del celular: true si navegó dentro de la academia. */
  function back() {
    if (!root || view.v === "home") return false;
    if (view.v === "quiz" && view.id) go({ v: "lesson", id: view.id }); else go({ v: "home" });
    return true;
  }

  return { render, open, back, reset: () => { view = { v: "home" }; }, progress: async () => { await load(); return { ...total(), xp: st.xp, rank: rank().n }; } };
})();
