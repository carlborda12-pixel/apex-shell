// Mapa de puntos del mundo con arcos desde Posadas hacia cada país.
"use strict";
class ConnMap {
  constructor(opts = {}) {
    this.c = Apex.h("canvas", { style: "width:100%;cursor:pointer" });
    this.dests = []; this.sel = null; this.onSelect = opts.onSelect || null; this.mini = !!opts.mini; this.still = !!opts.still || Apex.pref.get("motion", true) === false; this.last = 0;
    this.home = [-27.37, -55.9];
    this.c.addEventListener("click", e => this.click(e));
    this.loop = this.loop.bind(this);
    this.ro = new ResizeObserver(() => { this.size(); if (this.still) this.draw(0); }); this.ro.observe(this.c);
    // quieto = se dibuja solo cuando cambian los datos (para el escritorio: cero consumo en reposo)
    if (!this.still) requestAnimationFrame(this.loop);
  }
  size() {
    const w = this.c.clientWidth || 600, dpr = window.devicePixelRatio || 1;
    const hgt = w / World.COLS * World.ROWS * 1.18;
    if (w === this.w && dpr === this.dpr && this.bg) return;
    this.c.style.height = hgt + "px";
    this.c.width = w * dpr; this.c.height = hgt * dpr; this.dpr = dpr; this.w = w; this.hh = hgt;
    this.bg = null;
  }
  /** Los ~2.500 puntos de tierra se dibujan una sola vez en una capa aparte; cada cuadro solo la copia. */
  land() {
    const key = Apex.P.primary + this.w;
    if (this.bg && this.bgKey === key) return this.bg;
    const b = document.createElement("canvas"); b.width = this.c.width; b.height = this.c.height;
    const g = b.getContext("2d"); g.setTransform(this.dpr, 0, 0, this.dpr, 0, 0);
    const cw = this.w / World.COLS, rh = this.hh / World.ROWS, r = Math.max(1, Math.min(cw, rh) * 0.28);
    g.fillStyle = Apex.alpha(Apex.P.primary, 0.22); g.beginPath();
    for (let row = 0; row < World.ROWS; row++) for (let col = 0; col < World.COLS; col++)
      if (World.land(col, row)) { const x = (col + 0.5) * cw, y = (row + 0.5) * rh; g.moveTo(x + r, y); g.arc(x, y, r, 0, 6.283); }
    g.fill();
    this.bg = b; this.bgKey = key; return b;
  }
  set(dests) { this.dests = dests; if (this.still && this.w) this.draw(0); }
  x(lon) { return (lon + 180) / 360 * this.w; }
  y(lat) { return (World.TOP - lat) / (World.TOP - World.BOTTOM) * this.hh; }
  loop(t) {
    if (!this.c.isConnected) { this.ro.disconnect(); return; }
    // 30 cuadros por segundo alcanzan para los arcos y es la mitad de trabajo
    if (t - this.last >= 33) { this.last = t; this.draw(t); }
    requestAnimationFrame(this.loop);
  }
  draw(t) {
    if (!this.w) this.size();
    const g = this.c.getContext("2d"), P = Apex.P;
    g.setTransform(this.dpr, 0, 0, this.dpr, 0, 0);
    g.setTransform(1, 0, 0, 1, 0, 0); g.clearRect(0, 0, this.c.width, this.c.height); g.drawImage(this.land(), 0, 0);
    g.setTransform(this.dpr, 0, 0, this.dpr, 0, 0);
    const ox = this.x(this.home[1]), oy = this.y(this.home[0]);
    const max = Math.max(1, ...this.dests.map(d => d.hits));
    this.dests.forEach((d, i) => {
      const k = World.C[d.code]; if (!k) return;
      const dx = this.x(k[1]), dy = this.y(k[0]);
      const sel = d.code === this.sel, bad = d.bad;
      const color = bad ? P.danger : d.code === "AR" ? P.primary : P.secondary;
      const dist = Math.hypot(dx - ox, dy - oy);
      const cx = (ox + dx) / 2, cy = Math.min(oy, dy) - dist * 0.28;
      g.lineWidth = 0.8 + 2.4 * Math.log(1 + d.hits) / Math.log(1 + max);
      g.strokeStyle = Apex.alpha(color, sel ? 1 : this.sel ? 0.25 : 0.6);
      g.beginPath(); g.moveTo(ox, oy); g.quadraticCurveTo(cx, cy, dx, dy); g.stroke();
      if (dist > 4 && !this.still) {
        const p = ((t + i * 377) % 2200) / 2200, q = 1 - p;
        g.fillStyle = color; g.beginPath();
        g.arc(q * q * ox + 2 * q * p * cx + p * p * dx, q * q * oy + 2 * q * p * cy + p * p * dy, 2.2, 0, 6.283); g.fill();
      }
      g.fillStyle = color; g.beginPath(); g.arc(dx, dy, sel ? 5 : 3.2, 0, 6.283); g.fill();
      if (!this.mini && (sel || i < 6)) {
        g.font = "11px jb"; g.fillStyle = sel ? P.text : P.muted; g.textAlign = dx > this.w * 0.85 ? "right" : "left";
        g.fillText(`${d.code} ${d.hits}`, dx + (g.textAlign === "right" ? -7 : 7), dy - 5);
      }
    });
    g.fillStyle = P.primary; g.beginPath(); g.arc(ox, oy, 4.5, 0, 6.283); g.fill();
    if (!this.still) { const w = (t % 1800) / 1800; g.strokeStyle = Apex.alpha(P.primary, 1 - w); g.lineWidth = 1; g.beginPath(); g.arc(ox, oy, 4 + 16 * w, 0, 6.283); g.stroke(); }
  }
  click(e) {
    const b = this.c.getBoundingClientRect(), mx = e.clientX - b.left, my = e.clientY - b.top;
    let best = null, bd = 28;
    for (const d of this.dests) { const k = World.C[d.code]; if (!k) continue; const dd = Math.hypot(this.x(k[1]) - mx, this.y(k[0]) - my); if (dd < bd) { bd = dd; best = d.code; } }
    if (best && this.onSelect) { this.sel = best; this.onSelect(best); }
  }
}
