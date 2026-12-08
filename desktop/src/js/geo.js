// Ubicación por país de una ip v4, sin conexión (misma base que el apk: ip-location-db cc0 + nro.net cc by 4.0).
"use strict";
const Geo = (() => {
  let starts = null, idx = null, codes = [];
  let loading = null;
  async function load() {
    if (starts) return;
    if (loading) return loading;
    loading = (async () => {
      const res = await fetch("data/geo.bin");
      const raw = new Uint8Array(await new Response(res.body.pipeThrough(new DecompressionStream("gzip"))).arrayBuffer());
      const dv = new DataView(raw.buffer);
      let o = 4;
      const nc = dv.getUint16(o); o += 2;
      for (let i = 0; i < nc; i++) { codes.push(String.fromCharCode(raw[o], raw[o + 1])); o += 2; }
      const n = dv.getUint32(o); o += 4;
      const s = new Uint32Array(n);
      let prev = 0;
      for (let i = 0; i < n; i++) {
        let v = 0, shift = 0, b;
        do { b = raw[o++]; v += (b & 0x7f) * Math.pow(2, shift); shift += 7; } while (b & 0x80);
        prev += v; s[i] = prev;
      }
      idx = raw.subarray(o, o + n); starts = s;
    })();
    return loading;
  }
  function country(ip) {
    if (!starts || !/^\d+\.\d+\.\d+\.\d+$/.test(ip)) return "??";
    const p = ip.split(".").map(Number);
    const v = ((p[0] * 16777216) + (p[1] << 16) + (p[2] << 8) + p[3]) >>> 0;
    let lo = 0, hi = starts.length - 1, ans = 0;
    while (lo <= hi) { const m = (lo + hi) >>> 1; if (starts[m] <= v) { ans = m; lo = m + 1; } else hi = m - 1; }
    return codes[idx[ans]] || "??";
  }
  return { load, country, ready: () => !!starts };
})();
