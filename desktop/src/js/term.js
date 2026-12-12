// Terminal de práctica: un linux simulado en memoria (archivos, usuarios, permisos, procesos y una red de laboratorio).
// No ejecuta nada en tu pc: todo pasa dentro de este archivo. Lo usan los laboratorios de la academia.
"use strict";
const Term = (() => {
  // ------------------------------------------------------------ sistema de archivos
  const dir = (owner = "root", mode = 0o755) => ({ d: true, kids: new Map(), owner, group: owner, mode });
  const file = (c = "", owner = "root", mode = 0o644) => ({ d: false, c, owner, group: owner, mode });

  function norm(cwd, p, home) {
    if (p == null || p === "") return cwd;
    if (p === "~" || p.startsWith("~/")) p = home + p.slice(1);
    const parts = (p.startsWith("/") ? p : cwd + "/" + p).split("/");
    const out = [];
    for (const x of parts) { if (!x || x === ".") continue; if (x === "..") out.pop(); else out.push(x); }
    return "/" + out.join("/");
  }
  function getNode(fs, path) {
    let n = fs;
    for (const x of path.split("/").filter(Boolean)) { if (!n.d) return null; n = n.kids.get(x); if (!n) return null; }
    return n;
  }
  const parentOf = p => p.slice(0, p.lastIndexOf("/")) || "/";
  const baseOf = p => p.slice(p.lastIndexOf("/") + 1);
  /** Crea un archivo (y sus carpetas) en un sistema de archivos. o = { owner, mode, group } */
  function put(fs, path, content, o = {}) {
    const parts = path.split("/").filter(Boolean); let n = fs;
    for (let i = 0; i < parts.length - 1; i++) {
      if (!n.kids.has(parts[i])) n.kids.set(parts[i], dir(o.dirOwner || "root", o.dirMode || 0o755));
      n = n.kids.get(parts[i]);
    }
    const last = parts[parts.length - 1];
    if (content === null) { const d = dir(o.owner || "root", o.mode || 0o755); if (o.group) d.group = o.group; n.kids.set(last, d); return d; }
    const f = file(content, o.owner || "root", o.mode ?? 0o644); if (o.group) f.group = o.group; n.kids.set(last, f); return f;
  }

  function can(node, u, bit) { // bit: 4 leer, 2 escribir, 1 ejecutar/entrar
    if (!node) return false;
    if (u.name === "root") return bit !== 1 || node.d || (node.mode & 0o111) !== 0;
    if (node.owner === u.name) return (node.mode >> 6 & bit) !== 0;
    if ((u.groups || []).includes(node.group)) return (node.mode >> 3 & bit) !== 0;
    return (node.mode & bit) !== 0;
  }
  function modeStr(n) {
    const r = (v, s, sc) => (v & 4 ? "r" : "-") + (v & 2 ? "w" : "-") + (s ? (v & 1 ? sc : sc.toUpperCase()) : v & 1 ? "x" : "-");
    return (n.d ? "d" : "-") + r(n.mode >> 6 & 7, n.mode & 0o4000, "s") + r(n.mode >> 3 & 7, n.mode & 0o2000, "s") + r(n.mode & 7, n.mode & 0o1000, "t");
  }
  const sizeOf = n => n.d ? 4096 : new TextEncoder().encode(n.c).length;
  function glob(pat) { return new RegExp("^" + pat.replace(/[.+^${}()|[\]\\]/g, "\\$&").replace(/\*/g, ".*").replace(/\?/g, ".") + "$"); }

  // ------------------------------------------------------------ hashes
  const enc = s => new TextEncoder().encode(s);
  async function sha256(s) {
    if (globalThis.crypto?.subtle) { const b = await crypto.subtle.digest("SHA-256", enc(s)); return [...new Uint8Array(b)].map(x => x.toString(16).padStart(2, "0")).join(""); }
    return sha256js(enc(s));
  }
  /** sha256 en js puro, por si el navegador no tiene crypto.subtle (algunos webview fuera de https). */
  function sha256js(bytes) {
    const K = [0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5, 0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174, 0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da, 0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967, 0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85, 0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070, 0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3, 0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2];
    const H = [0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19];
    const l = bytes.length, n = ((l + 9 + 63) >> 6) << 6, m = new Uint8Array(n); m.set(bytes); m[l] = 0x80;
    const dv = new DataView(m.buffer); dv.setUint32(n - 4, l * 8 >>> 0); dv.setUint32(n - 8, Math.floor(l / 0x20000000));
    const w = new Uint32Array(64), rr = (x, k) => (x >>> k) | (x << (32 - k));
    for (let o = 0; o < n; o += 64) {
      for (let i = 0; i < 16; i++) w[i] = dv.getUint32(o + i * 4);
      for (let i = 16; i < 64; i++) { const s0 = rr(w[i - 15], 7) ^ rr(w[i - 15], 18) ^ (w[i - 15] >>> 3), s1 = rr(w[i - 2], 17) ^ rr(w[i - 2], 19) ^ (w[i - 2] >>> 10); w[i] = (w[i - 16] + s0 + w[i - 7] + s1) >>> 0; }
      let [a, b, c, d, e, f, g, h] = H;
      for (let i = 0; i < 64; i++) {
        const t1 = (h + (rr(e, 6) ^ rr(e, 11) ^ rr(e, 25)) + ((e & f) ^ (~e & g)) + K[i] + w[i]) >>> 0, t2 = ((rr(a, 2) ^ rr(a, 13) ^ rr(a, 22)) + ((a & b) ^ (a & c) ^ (b & c))) >>> 0;
        h = g; g = f; f = e; e = (d + t1) >>> 0; d = c; c = b; b = a; a = (t1 + t2) >>> 0;
      }
      H[0] = (H[0] + a) >>> 0; H[1] = (H[1] + b) >>> 0; H[2] = (H[2] + c) >>> 0; H[3] = (H[3] + d) >>> 0; H[4] = (H[4] + e) >>> 0; H[5] = (H[5] + f) >>> 0; H[6] = (H[6] + g) >>> 0; H[7] = (H[7] + h) >>> 0;
    }
    return H.map(x => x.toString(16).padStart(8, "0")).join("");
  }
  const md5 = s => Lab.md5(enc(s));
  const b64e = s => btoa(String.fromCharCode(...enc(s)));
  function b64d(s) { const bin = atob(s.replace(/\s+/g, "")); return new TextDecoder().decode(Uint8Array.from(bin, c => c.charCodeAt(0))); }

  // ------------------------------------------------------------ máquina base
  const WORDS = "123456 password 12345678 qwerty 123456789 12345 1234 111111 1234567 dragon 123123 baseball abc123 football monkey letmein 696969 shadow master 666666 qwertyuiop 123321 mustang 1234567890 michael 654321 superman 1qaz2wsx 7777777 121212 000000 qazwsx 123qwe killer trustno1 jordan jennifer zxcvbnm asdfgh hunter buster soccer harley batman andrew tigger sunshine iloveyou 2000 charlie robert thomas hockey ranger daniel starwars klaster 112233 george computer michelle jessica pepper 1111 zxcvbn 555555 11111111 131313 freedom 777777 pass maggie 159753 aaaaaa ginger princess joshua cheese amanda summer love ashley nicole chelsea biteme matthew access yankees 987654321 dallas austin thunder taylor matrix boca river argentina messi maradona posadas misiones mate asado tango futbol racing independiente sanlorenzo dulcedeleche contraseña clave admin admin123 root toor welcome welcome1 changeme secret p@ssw0rd Password1 verano2024 invierno2025 carlos123 nautica lancha".split(" ");

  /** Una máquina linux con lo básico. users: { nombre: { pass, uid, groups, sudo: [{ cmd, nopass }] } } */
  function machine(name, ip, users, extra = {}) {
    const fs = dir();
    for (const d of ["bin", "etc", "home", "tmp", "usr/bin", "usr/share/wordlists", "var/log", "var/www", "opt"]) put(fs, "/" + d, null, { mode: d === "tmp" ? 0o1777 : 0o755 });
    put(fs, "/root", null, { mode: 0o700 });
    put(fs, "/etc/hostname", name + "\n");
    put(fs, "/etc/os-release", 'PRETTY_NAME="Apex Linux (laboratorio)"\nID=apex\n');
    const pw = ["root:x:0:0:root:/root:/bin/bash"];
    let uid = 1000;
    for (const [u, info] of Object.entries(users)) {
      if (u === "root") continue;
      info.uid = info.uid || uid++;
      put(fs, "/home/" + u, null, { owner: u, mode: 0o750 });
      put(fs, `/home/${u}/.bashrc`, "# ~/.bashrc\nexport PS1='\\u@\\h:\\w\\$ '\n", { owner: u });
      pw.push(`${u}:x:${info.uid}:${info.uid}:${u}:/home/${u}:/bin/bash`);
    }
    pw.push("www-data:x:33:33:www-data:/var/www:/usr/sbin/nologin");
    put(fs, "/etc/passwd", pw.join("\n") + "\n");
    put(fs, "/etc/shadow", "root:$6$apx$noesreal:19700:0:99999:7:::\n", { mode: 0o640, group: "shadow" });
    put(fs, "/usr/share/wordlists/mini.txt", WORDS.join("\n") + "\n");
    for (const b of ["ls", "cat", "find", "grep", "bash", "sh", "base64", "python3", "nmap", "curl", "ssh"]) put(fs, "/usr/bin/" + b, "\x7fELF\x02\x01\x01 binario del sistema", { mode: 0o755 });
    users.root = users.root || { pass: "r00t-no-adivinable-" + Math.random(), uid: 0 };
    users.root.uid = 0;
    return { name, ip, fs, users, procs: extra.procs || [], ports: extra.ports || [], web: extra.web || null, cron: extra.cron || {}, fw: [], os: extra.os || "Linux 6.1" };
  }

  // ------------------------------------------------------------ interpretación de la línea
  function tokenize(line) {
    const out = []; let cur = null, q = null;
    const push = () => { if (cur) out.push(cur); cur = null; };
    for (let i = 0; i < line.length; i++) {
      const ch = line[i];
      if (q) { if (ch === q) { q = null; continue; } if (ch === "\\" && q === '"' && i + 1 < line.length) { cur.v += line[++i]; continue; } cur.v += ch; continue; }
      if (ch === "'" || ch === '"') { cur = cur || { v: "", q: false }; cur.q = true; if (ch === "'") cur.sq = true; q = ch; continue; }
      if (ch === "\\" && i + 1 < line.length) { cur = cur || { v: "", q: false }; cur.v += line[++i]; cur.q = true; continue; }
      if (/\s/.test(ch)) { push(); continue; }
      if (ch === "|" || ch === ";" || ch === ">" || ch === "<" || ch === "&") {
        push(); let op = ch;
        if ((ch === ">" || ch === "&" || ch === "|") && line[i + 1] === ch) { op += ch; i++; }
        out.push({ op }); continue;
      }
      if (ch === "2" && line[i + 1] === ">" && !cur) { out.push({ op: line[i + 2] === ">" ? "2>>" : "2>" }); i += line[i + 2] === ">" ? 2 : 1; continue; }
      cur = cur || { v: "", q: false }; cur.v += ch;
    }
    if (q) throw new Error("comilla sin cerrar");
    push(); return out;
  }

  // ------------------------------------------------------------ sesión
  class Session {
    /** lab: definición del laboratorio (ver academy-labs.js). print(texto, clase) muestra en pantalla. */
    constructor(lab, print) {
      this.lab = lab; this.print = print; this.hist = []; this.ask = null; this.flags = new Set(); this.events = [];
      const w = lab.world();
      this.hosts = w.hosts; this.dns = w.dns || {}; this.mx = w.mx || {}; this.txt = w.txt || {}; this.state = w.state || {};
      const start = lab.start || { host: Object.keys(this.hosts)[0], user: Object.keys(this.hosts[Object.keys(this.hosts)[0]].users).find(u => u !== "root") };
      this.stack = [{ host: this.hosts[start.host], user: start.user, cwd: start.cwd || "/home/" + start.user }];
    }
    get s() { return this.stack[this.stack.length - 1]; }
    get h() { return this.s.host; }
    get u() { return { name: this.s.user, ...this.h.users[this.s.user], groups: [this.s.user, ...(this.h.users[this.s.user]?.groups || [])] }; }
    get home() { return this.s.user === "root" ? "/root" : "/home/" + this.s.user; }
    prompt() {
      const p = this.s.cwd === this.home ? "~" : this.s.cwd.startsWith(this.home + "/") ? "~" + this.s.cwd.slice(this.home.length) : this.s.cwd;
      return { user: this.s.user, host: this.h.name, path: p, root: this.s.user === "root" };
    }
    resolve(p) { return norm(this.s.cwd, p, this.home); }
    node(p) { return getNode(this.h.fs, this.resolve(p)); }
    hostBy(x) {
      x = String(x || "").toLowerCase().replace(/\.$/, "");
      const ip = this.dns[x] || x;
      return Object.values(this.hosts).find(h => h.ip === ip || h.name.toLowerCase() === x) || null;
    }
    emit(ev) { this.events.push(ev); }

    /** Ejecuta una línea. Devuelve una promesa. */
    async run(line) {
      if (this.ask) { const a = this.ask; this.ask = null; await a.then(line); return; }
      line = line.trim(); if (!line) return;
      this.hist.push(line); if (this.hist.length > 300) this.hist.shift();
      let toks;
      try { toks = tokenize(line); } catch (e) { this.print("bash: " + e.message, "err"); return; }
      // separar por ; y &&
      const chains = []; let cur = [];
      for (const t of toks) { if (t.op === ";" || t.op === "&&") { chains.push([cur, t.op]); cur = []; } else cur.push(t); }
      chains.push([cur, null]);
      for (const [ts, op] of chains) {
        if (!ts.length) continue;
        const ok = await this.pipeline(ts);
        if (op === "&&" && !ok) break;
        if (this.ask) break;
      }
    }

    expand(t) {
      if (t.op) return [t];
      let v = t.v;
      if (!t.sq) v = v.replace(/\$([A-Z_]+)|\$\{([A-Z_]+)\}/g, (_, a, b) => ({ USER: this.s.user, HOME: this.home, PWD: this.s.cwd, HOSTNAME: this.h.name, SHELL: "/bin/bash" })[a || b] ?? "");
      if (!t.q && /[*?]/.test(v)) {
        const full = this.resolve(v), d = getNode(this.h.fs, parentOf(full)), re = glob(baseOf(full));
        if (d?.d) {
          const hits = [...d.kids.keys()].filter(k => re.test(k) && (!k.startsWith(".") || baseOf(full).startsWith("."))).sort();
          if (hits.length) { const pre = v.includes("/") ? v.slice(0, v.lastIndexOf("/") + 1) : ""; return hits.map(k => ({ v: pre + k })); }
        }
      }
      return [{ v }];
    }

    async pipeline(toks) {
      const stages = []; let cur = { args: [], out: null, append: false, quiet: false, inp: null };
      const all = toks.flatMap(t => this.expand(t));
      for (let i = 0; i < all.length; i++) {
        const t = all[i];
        if (t.op === "|") { stages.push(cur); cur = { args: [], out: null, append: false, quiet: false, inp: null }; }
        else if (t.op === ">" || t.op === ">>") { cur.out = all[++i]?.v; cur.append = t.op === ">>"; }
        else if (t.op === "2>" || t.op === "2>>") { const f = all[++i]?.v; cur.quiet = f === "/dev/null"; }
        else if (t.op === "<") cur.inp = all[++i]?.v;
        else if (t.op === "&") { /* segundo plano: se ignora */ }
        else if (t.op === "||") { this.print("bash: '||' no está soportado en esta terminal", "err"); return false; }
        else cur.args.push(t.v);
      }
      stages.push(cur);
      let stdin = "", ok = true;
      for (let i = 0; i < stages.length; i++) {
        const st = stages[i]; if (!st.args.length) { this.print("bash: error de sintaxis cerca de '|'", "err"); return false; }
        if (st.inp) { const n = this.node(st.inp); if (!n || n.d) { this.print(`bash: ${st.inp}: No existe el archivo o el directorio`, "err"); return false; } stdin = n.c; }
        const errs = [];
        const io = { stdin, err: m => errs.push(m), last: i === stages.length - 1 };
        let out;
        try { out = await this.exec(st.args, io); } catch (e) { errs.push(String(e.message || e)); out = ""; }
        if (out === false) { ok = false; out = ""; }
        if (errs.length) ok = false;
        if (!st.quiet) for (const e of errs) this.print(e, "err");
        out = out == null ? "" : String(out);
        if (st.out) {
          if (st.out === "/dev/null") { stdin = ""; continue; }
          const path = this.resolve(st.out), n = getNode(this.h.fs, path);
          if (n?.d) { this.print(`bash: ${st.out}: Es un directorio`, "err"); return false; }
          if (n ? !can(n, this.u, 2) : !can(getNode(this.h.fs, parentOf(path)), this.u, 2)) { this.print(`bash: ${st.out}: Permiso denegado`, "err"); return false; }
          if (!getNode(this.h.fs, parentOf(path))) { this.print(`bash: ${st.out}: No existe el archivo o el directorio`, "err"); return false; }
          if (n) n.c = st.append ? n.c + out : out; else put(this.h.fs, path, out, { owner: this.s.user });
          this.emit({ t: "write", path });
          stdin = "";
        } else stdin = out;
      }
      if (stdin) this.print(stdin.replace(/\n$/, ""));
      return ok;
    }

    async exec(args, io) {
      const [name, ...rest] = args;
      const base = name.includes("/") ? baseOf(name) : name;
      if (name.includes("/") && !COMMANDS[base]) {
        const n = this.node(name);
        if (!n) { io.err(`bash: ${name}: No existe el archivo o el directorio`); return false; }
        if (!can(n, this.u, 1)) { io.err(`bash: ${name}: Permiso denegado`); return false; }
        if (n.run) return n.run(this, rest, io);
        io.err(`bash: ${name}: no se puede ejecutar en esta terminal de práctica`); return false;
      }
      const fn = COMMANDS[base];
      if (!fn) { io.err(`${name}: no se encontró la orden · escribí "help" para ver las disponibles`); return false; }
      this.emit({ t: "cmd", name: base, args: rest });
      return fn.call(this, rest, io);
    }

    read(p, io, cmd) {
      const n = this.node(p);
      if (!n) { io.err(`${cmd}: ${p}: No existe el archivo o el directorio`); return null; }
      if (n.d) { io.err(`${cmd}: ${p}: Es un directorio`); return null; }
      if (!can(n, this.u, 4)) { io.err(`${cmd}: ${p}: Permiso denegado`); return null; }
      this.emit({ t: "read", path: this.resolve(p) });
      return n.c;
    }
    /** Texto de entrada: archivos indicados o lo que viene por la tubería. */
    input(files, io, cmd) {
      if (!files.length) return io.stdin;
      return files.map(f => this.read(f, io, cmd)).filter(x => x != null).join("");
    }
  }

  // ------------------------------------------------------------ órdenes
  const opts = (args, withVal = "") => { // separa -abc y valores de las letras que llevan valor
    const o = {}, rest = [];
    for (let i = 0; i < args.length; i++) {
      const a = args[i];
      if (a.startsWith("--")) { const [k, v] = a.slice(2).split("="); o[k] = v ?? true; }
      else if (a.startsWith("-") && a.length > 1 && !/^-\d+$/.test(a)) {
        for (let j = 1; j < a.length; j++) { const c = a[j]; if (withVal.includes(c)) { o[c] = a.slice(j + 1) || args[++i]; break; } o[c] = true; }
      } else rest.push(a);
    }
    return [o, rest];
  };
  const lines = s => s.replace(/\n$/, "").split("\n");
  const pad = (s, n) => String(s).padEnd(n);
  const lpad = (s, n) => String(s).padStart(n);
  const MON = ["ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic"];

  const COMMANDS = {
    help() {
      return [
        "órdenes de esta terminal de práctica (como en linux):",
        "  archivos   pwd ls cd cat less head tail touch mkdir rm cp mv file strings wc",
        "  buscar     find grep sort uniq cut awk tr rev",
        "  usuarios   whoami id sudo su chmod chown passwd",
        "  procesos   ps kill crontab",
        "  red        ip ifconfig ping nmap dig nslookup curl ssh ufw",
        "  cripto     base64 xxd md5sum sha256sum hashid john",
        "  otras      echo clear history uname hostname date man exit",
        "  del lab    objetivos  pista  flag <bandera>  reiniciar",
        "tubería: a | b · guardar: > y >> · ocultar errores: 2>/dev/null · ↑↓ historial · tab completa",
      ].join("\n");
    },
    man(a) { const c = a[0]; return c ? (MANS[c] || `no hay entrada de manual para ${c}`) : "¿qué página querés? ej: man grep"; },
    pwd() { return this.s.cwd; },
    whoami() { return this.s.user; },
    hostname() { return this.h.name; },
    uname(a) { return a.includes("-a") ? `Linux ${this.h.name} ${this.h.os.replace("Linux ", "")} x86_64 GNU/Linux` : "Linux"; },
    date() { return new Date().toString(); },
    id() { const u = this.u, g = u.groups; return `uid=${u.uid}(${u.name}) gid=${u.uid}(${u.name}) grupos=${g.map((x, i) => `${i ? 1000 + i * 7 : u.uid}(${x})`).join(",")}`; },
    clear() { this.print(null, "clear"); return ""; },
    history() { return this.hist.map((l, i) => `${lpad(i + 1, 5)}  ${l}`).join("\n"); },
    echo(a) { const n = a[0] === "-n"; const e = a.includes("-e"); let s = a.filter(x => x !== "-n" && x !== "-e").join(" "); if (e) s = s.replace(/\\n/g, "\n").replace(/\\t/g, "\t"); return n ? s : s + "\n"; },
    cd(a) {
      const p = this.resolve(a[0] || "~"), n = getNode(this.h.fs, p);
      if (!n) { this.print(`bash: cd: ${a[0]}: No existe el archivo o el directorio`, "err"); return false; }
      if (!n.d) { this.print(`bash: cd: ${a[0]}: No es un directorio`, "err"); return false; }
      if (!can(n, this.u, 1)) { this.print(`bash: cd: ${a[0]}: Permiso denegado`, "err"); return false; }
      this.s.cwd = p; this.emit({ t: "cd", path: p }); return "";
    },
    ls(args, io) {
      const [o, rest] = opts(args); const targets = rest.length ? rest : ["."]; const out = [];
      for (const t of targets) {
        const n = this.node(t);
        if (!n) { io.err(`ls: no se puede acceder a '${t}': No existe el archivo o el directorio`); continue; }
        let items;
        if (n.d) {
          if (!can(n, this.u, 4)) { io.err(`ls: no se puede abrir el directorio '${t}': Permiso denegado`); continue; }
          items = [...n.kids.entries()].filter(([k]) => o.a || !k.startsWith(".")).sort(([a], [b]) => a.localeCompare(b));
          if (o.a) items.unshift([".", n], ["..", n]);
          this.emit({ t: "ls", path: this.resolve(t) });
        } else items = [[t, n]];
        if (targets.length > 1 && n.d) out.push(t + ":");
        if (o.l) {
          const d = new Date();
          out.push(...items.map(([k, x]) => `${modeStr(x)} 1 ${pad(x.owner, 8)} ${pad(x.group, 8)} ${lpad(sizeOf(x), 6)} ${MON[d.getMonth()]} ${lpad(d.getDate(), 2)} 10:24 ${k}${x.d ? "/" : ""}`));
        } else out.push(items.map(([k, x]) => k + (x.d ? "/" : (x.mode & 0o111) && x !== n ? "*" : "")).join("  "));
      }
      return out.filter(x => x !== "").join("\n");
    },
    cat(a, io) { if (!a.length) return io.stdin; return a.map(f => this.read(f, io, "cat")).filter(x => x != null).join(""); },
    less(a, io) { return COMMANDS.cat.call(this, a, io); },
    more(a, io) { return COMMANDS.cat.call(this, a, io); },
    head(args, io) { const [o, r] = opts(args, "n"); const n = +(o.n || (args.find(x => /^-\d+$/.test(x)) || "-10").slice(1)); return lines(this.input(r.filter(x => !/^-\d+$/.test(x)), io, "head")).slice(0, n).join("\n"); },
    tail(args, io) { const [o, r] = opts(args, "n"); const n = +(o.n || (args.find(x => /^-\d+$/.test(x)) || "-10").slice(1)); return lines(this.input(r.filter(x => !/^-\d+$/.test(x)), io, "tail")).slice(-n).join("\n"); },
    wc(args, io) {
      const [o, r] = opts(args); const s = this.input(r, io, "wc");
      const l = (s.match(/\n/g) || []).length, w = s.split(/\s+/).filter(Boolean).length, c = enc(s).length;
      if (o.l) return String(l); if (o.w) return String(w); if (o.c) return String(c);
      return `${lpad(l, 7)} ${lpad(w, 7)} ${lpad(c, 7)}${r[0] ? " " + r[0] : ""}`;
    },
    touch(a, io) {
      for (const f of a) { const p = this.resolve(f); if (getNode(this.h.fs, p)) continue; if (!can(getNode(this.h.fs, parentOf(p)), this.u, 2)) { io.err(`touch: no se puede efectuar 'touch' sobre '${f}': Permiso denegado`); continue; } put(this.h.fs, p, "", { owner: this.s.user }); }
      return "";
    },
    mkdir(args, io) {
      const [, a] = opts(args);
      for (const f of a) { const p = this.resolve(f); if (getNode(this.h.fs, p)) { io.err(`mkdir: no se puede crear el directorio «${f}»: El archivo ya existe`); continue; } if (!can(getNode(this.h.fs, parentOf(p)), this.u, 2)) { io.err(`mkdir: no se puede crear el directorio «${f}»: Permiso denegado`); continue; } put(this.h.fs, p, null, { owner: this.s.user }); }
      return "";
    },
    rm(args, io) {
      const [o, a] = opts(args);
      for (const f of a) {
        const p = this.resolve(f), n = getNode(this.h.fs, p), par = getNode(this.h.fs, parentOf(p));
        if (!n) { if (!o.f) io.err(`rm: no se puede borrar '${f}': No existe el archivo o el directorio`); continue; }
        if (n.d && !o.r) { io.err(`rm: no se puede borrar '${f}': Es un directorio (usá rm -r)`); continue; }
        if (!can(par, this.u, 2) || (par.mode & 0o1000 && n.owner !== this.s.user && this.s.user !== "root")) { io.err(`rm: no se puede borrar '${f}': Permiso denegado`); continue; }
        par.kids.delete(baseOf(p)); this.emit({ t: "rm", path: p });
      }
      return "";
    },
    cp(args, io) {
      const [, a] = opts(args); if (a.length < 2) { io.err("cp: falta un operando"); return false; }
      const c = this.read(a[0], io, "cp"); if (c == null) return false;
      let dst = this.resolve(a[1]); if (getNode(this.h.fs, dst)?.d) dst += "/" + baseOf(this.resolve(a[0]));
      if (!can(getNode(this.h.fs, parentOf(dst)), this.u, 2)) { io.err(`cp: no se puede crear el fichero regular '${a[1]}': Permiso denegado`); return false; }
      put(this.h.fs, dst, c, { owner: this.s.user }); return "";
    },
    mv(args, io) {
      const [, a] = opts(args); if (a.length < 2) { io.err("mv: falta un operando"); return false; }
      const src = this.resolve(a[0]), n = getNode(this.h.fs, src); if (!n) { io.err(`mv: no se puede efectuar stat sobre '${a[0]}': No existe el archivo o el directorio`); return false; }
      let dst = this.resolve(a[1]); if (getNode(this.h.fs, dst)?.d) dst += "/" + baseOf(src);
      const sp = getNode(this.h.fs, parentOf(src)), dp = getNode(this.h.fs, parentOf(dst));
      if (!can(sp, this.u, 2) || !can(dp, this.u, 2)) { io.err(`mv: no se puede mover '${a[0]}': Permiso denegado`); return false; }
      sp.kids.delete(baseOf(src)); dp.kids.set(baseOf(dst), n); this.emit({ t: "mv", from: src, to: dst }); return "";
    },
    file(a, io) {
      return a.map(f => {
        const n = this.node(f); if (!n) return `${f}: cannot open (No existe el archivo o el directorio)`;
        if (n.d) return `${f}: directory`;
        const c = n.c;
        const t = c.startsWith("MZ") ? "PE32+ executable (GUI) x86-64, for MS Windows" : c.startsWith("\x7fELF") ? "ELF 64-bit LSB executable, x86-64, dynamically linked, stripped" : c.startsWith("\x89PNG") ? "PNG image data" : c.startsWith("PK\x03\x04") ? "Zip archive data" : c.startsWith("#!") ? `${c.slice(2, c.indexOf("\n")).trim()} script, ASCII text executable`
          : c.startsWith("-----BEGIN OPENSSH PRIVATE KEY") ? "OpenSSH private key" : !c ? "empty" : /[^\x09\x0a\x0d\x20-\x7e\u00a0-\uffff]/.test(c) ? "data" : "ASCII text";
        return `${f}: ${t}`;
      }).join("\n");
    },
    strings(args, io) {
      const [o, a] = opts(args, "n"); const min = +(o.n || 4); const s = this.input(a, io, "strings");
      return (s.match(new RegExp(`[\\x20-\\x7e]{${min},}`, "g")) || []).join("\n");
    },
    grep(args, io) {
      const [o, r] = opts(args, "e"); const pat = o.e || r.shift();
      if (pat == null) { io.err("Uso: grep [OPCIÓN]... PATRÓN [ARCHIVO]..."); return false; }
      let re; try { re = new RegExp(pat, o.i ? "i" : ""); } catch { re = new RegExp(pat.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"), o.i ? "i" : ""); }
      const test = l => re.test(l) !== !!o.v;
      const sources = [];
      if (o.r || o.R) {
        const walk = (p, n) => { if (n.d) { if (!can(n, this.u, 5)) { io.err(`grep: ${p}: Permiso denegado`); return; } for (const [k, x] of n.kids) walk(p === "/" ? "/" + k : p + "/" + k, x); } else if (can(n, this.u, 4)) sources.push([p, n.c]); else io.err(`grep: ${p}: Permiso denegado`); };
        for (const t of r.length ? r : ["."]) { const n = this.node(t); if (n) walk(t, n); }
      } else if (r.length) for (const f of r) { const c = this.read(f, io, "grep"); if (c != null) sources.push([f, c]); }
      else sources.push(["", io.stdin]);
      const multi = sources.length > 1 || o.r;
      const out = [];
      for (const [f, c] of sources) {
        const hits = lines(c).map((l, i) => [l, i + 1]).filter(([l]) => test(l));
        if (o.l) { if (hits.length) out.push(f); continue; }
        if (o.c) { out.push((multi ? f + ":" : "") + hits.length); continue; }
        for (const [l, i] of hits) out.push((multi ? f + ":" : "") + (o.n ? i + ":" : "") + l);
      }
      if (!out.length && !o.c) return false;
      return out.join("\n");
    },
    sort(args, io) {
      const [o, r] = opts(args, "kt"); let ls = lines(this.input(r, io, "sort")).filter(x => x !== "");
      const key = l => o.k ? (l.trim().split(o.t || /\s+/)[+o.k - 1] || "") : l;
      ls.sort((a, b) => o.n ? parseFloat(key(a)) - parseFloat(key(b)) : key(a).localeCompare(key(b)));
      if (o.r) ls.reverse(); if (o.u) ls = [...new Set(ls)];
      return ls.join("\n");
    },
    uniq(args, io) {
      const [o, r] = opts(args); const out = []; let prev = null, n = 0;
      const flush = () => { if (prev !== null) out.push(o.c ? `${lpad(n, 7)} ${prev}` : prev); };
      for (const l of lines(this.input(r, io, "uniq"))) { if (l === prev) n++; else { flush(); prev = l; n = 1; } }
      flush(); return out.join("\n");
    },
    cut(args, io) {
      const [o, r] = opts(args, "dfc"); const s = this.input(r, io, "cut"); const d = o.d ?? "\t";
      const pick = spec => { const set = []; for (const p of String(spec).split(",")) { const [a, b] = p.split("-"); const lo = +a || 1, hi = p.includes("-") ? (+b || 999) : lo; for (let i = lo; i <= hi; i++) set.push(i); } return set; };
      if (o.c) { const idx = pick(o.c); return lines(s).map(l => idx.map(i => l[i - 1] || "").join("")).join("\n"); }
      if (!o.f) { io.err("cut: debe especificar una lista de bytes, caracteres o campos"); return false; }
      const idx = pick(o.f); return lines(s).map(l => { const p = l.split(d); return p.length === 1 ? l : idx.filter(i => i <= p.length).map(i => p[i - 1]).join(d); }).join("\n");
    },
    awk(args, io) {
      const [o, r] = opts(args, "F"); const prog = r.shift() || "";
      const m = prog.match(/^\s*(?:\/(.+)\/\s*)?\{\s*print\s*(.*?)\s*\}\s*$/);
      if (!m) { io.err("awk: en esta terminal solo se soporta '{print $1, $3}' y '/patrón/ {print $2}'"); return false; }
      const re = m[1] ? new RegExp(m[1]) : null; const fields = m[2] ? m[2].split(",").map(x => x.trim()) : ["$0"];
      return lines(this.input(r, io, "awk")).filter(l => !re || re.test(l)).map(l => {
        const p = o.F ? l.split(o.F) : l.trim().split(/\s+/);
        return fields.map(f => f === "$0" ? l : f === "$NF" ? p[p.length - 1] : /^\$\(NF-(\d+)\)$/.test(f) ? (p[p.length - 1 - +f.match(/\d+/)[0]] ?? "") : f.startsWith("$") ? (p[+f.slice(1) - 1] ?? "") : f.replace(/^"|"$/g, "")).join(" ");
      }).join("\n");
    },
    tr(args, io) {
      const [o, r] = opts(args); const s = io.stdin;
      if (o.d) { const set = new Set(r[0]); return [...s].filter(c => !set.has(c)).join(""); }
      const ex = t => t.replace(/(.)-(.)/g, (_, a, b) => { let x = ""; for (let i = a.charCodeAt(0); i <= b.charCodeAt(0); i++) x += String.fromCharCode(i); return x; });
      const a = ex(r[0] || ""), b = ex(r[1] || ""); return [...s].map(c => { const i = a.indexOf(c); return i < 0 ? c : b[Math.min(i, b.length - 1)] ?? c; }).join("");
    },
    rev(a, io) { return lines(this.input(a, io, "rev")).map(l => [...l].reverse().join("")).join("\n"); },
    base64(args, io) {
      const [o, r] = opts(args); const s = this.input(r, io, "base64"); if (s == null) return false;
      if (o.d || o.decode) { try { return b64d(s); } catch { io.err("base64: entrada inválida"); return false; } }
      return b64e(s).replace(/(.{76})/g, "$1\n");
    },
    xxd(args, io) {
      const [o, r] = opts(args); const s = this.input(r, io, "xxd");
      if (o.r && o.p) { const hex = s.replace(/[^0-9a-f]/gi, ""); try { return new TextDecoder().decode(Uint8Array.from(hex.match(/../g) || [], x => parseInt(x, 16))); } catch { return false; } }
      const b = enc(s);
      if (o.p) return [...b].map(x => x.toString(16).padStart(2, "0")).join("").replace(/(.{60})/g, "$1\n");
      const out = [];
      for (let i = 0; i < b.length && i < 4096; i += 16) {
        const ch = [...b.slice(i, i + 16)];
        out.push(`${i.toString(16).padStart(8, "0")}: ${ch.map(x => x.toString(16).padStart(2, "0")).join("").replace(/(.{4})/g, "$1 ").padEnd(40)} ${ch.map(x => x >= 32 && x < 127 ? String.fromCharCode(x) : ".").join("")}`);
      }
      return out.join("\n");
    },
    async sha256sum(a, io) { if (!a.length) return (await sha256(io.stdin)) + "  -"; const out = []; for (const f of a) { const c = this.read(f, io, "sha256sum"); if (c != null) out.push(`${await sha256(c)}  ${f}`); } return out.join("\n"); },
    md5sum(a, io) { if (!a.length) return md5(io.stdin) + "  -"; return a.map(f => { const c = this.read(f, io, "md5sum"); return c == null ? null : `${md5(c)}  ${f}`; }).filter(Boolean).join("\n"); },
    hashid(a, io) {
      const h = (a[0] || io.stdin).trim(); if (!h) { io.err("uso: hashid <hash>"); return false; }
      const t = /^\$2[aby]\$/.test(h) ? ["bcrypt"] : h.startsWith("$6$") ? ["SHA-512 Crypt (linux /etc/shadow)"] : h.startsWith("$y$") ? ["yescrypt (linux /etc/shadow)"] : /^[a-f0-9]{32}$/i.test(h) ? ["MD5", "NTLM", "MD4"] : /^[a-f0-9]{40}$/i.test(h) ? ["SHA-1"] : /^[a-f0-9]{64}$/i.test(h) ? ["SHA-256", "SHA3-256"] : /^[a-f0-9]{128}$/i.test(h) ? ["SHA-512"] : [];
      return `Analizando '${h.slice(0, 70)}'\n` + (t.length ? t.map(x => "[+] " + x).join("\n") : "[+] Desconocido");
    },
    async john(args, io) {
      const [o, r] = opts(args);
      if (o.show) return (this.state.cracked || []).map(([u, p]) => `${u}:${p}`).join("\n") + `\n\n${(this.state.cracked || []).length} contraseñas descifradas`;
      const wl = o.wordlist; if (!wl || wl === true) { io.err("john: indicá un diccionario: john --wordlist=/usr/share/wordlists/mini.txt hashes.txt"); return false; }
      const words = this.read(wl, io, "john"); const hs = this.read(r[0] || "", io, "john"); if (words == null || hs == null) return false;
      const targets = lines(hs).filter(Boolean).map(l => { const p = l.split(":"); return p.length > 1 ? [p[0], p[1].trim()] : ["?", p[0].trim()]; });
      const fmt = String(o.format || "").toLowerCase(); const out = [`Usando diccionario ${wl}`, `Cargados ${targets.length} hashes`];
      const found = [];
      for (const w of lines(words)) {
        for (const [u, hh] of targets) {
          if (found.some(f => f[0] === u && f[2] === hh)) continue;
          const [salt, hash] = hh.includes("$") && !hh.startsWith("$") ? hh.split("$") : ["", hh];
          const cand = hash.length === 64 && fmt !== "raw-md5" ? await sha256(salt + w) : hash.length === 32 ? md5(salt + w) : null;
          if (cand && cand === hash.toLowerCase()) { found.push([u, w, hh]); out.push(`${pad(w, 16)} (${u})`); }
        }
      }
      this.state.cracked = [...(this.state.cracked || []), ...found.map(([u, w]) => [u, w])];
      out.push(`${found.length}g · sesión terminada · probadas ${lines(words).length} palabras`);
      if (!found.length) out.push("ninguna coincidencia: la contraseña no está en el diccionario");
      this.emit({ t: "cracked", n: found.length, users: found.map(f => f[0]) });
      return out.join("\n");
    },
    chmod(args, io) {
      const [, a] = [null, args.filter(x => x !== "-R")]; const spec = a.shift();
      for (const f of a) {
        const n = this.node(f); if (!n) { io.err(`chmod: no se puede acceder a '${f}': No existe el archivo o el directorio`); continue; }
        if (n.owner !== this.s.user && this.s.user !== "root") { io.err(`chmod: cambiando los permisos de '${f}': Operación no permitida`); continue; }
        if (/^[0-7]{3,4}$/.test(spec)) n.mode = parseInt(spec, 8);
        else {
          for (const part of spec.split(",")) {
            const m = part.match(/^([ugoa]*)([+\-=])([rwxst]*)$/); if (!m) { io.err(`chmod: modo inválido: '${spec}'`); return false; }
            const who = m[1] || "a"; let bits = 0;
            for (const c of m[3]) for (const w of who) { const sh = { u: 6, g: 3, o: 0, a: -1 }[w]; const v = { r: 4, w: 2, x: 1 }[c]; if (c === "s") bits |= w === "g" ? 0o2000 : 0o4000; else if (c === "t") bits |= 0o1000; else if (sh < 0) bits |= v << 6 | v << 3 | v; else bits |= v << sh; }
            if (m[2] === "+") n.mode |= bits; else if (m[2] === "-") n.mode &= ~bits; else { const mask = [...who].reduce((s, w) => s | (w === "u" ? 0o700 : w === "g" ? 0o070 : w === "o" ? 0o007 : 0o777), 0); n.mode = (n.mode & ~mask) | bits; }
          }
        }
        this.emit({ t: "chmod", path: this.resolve(f), mode: n.mode });
      }
      return "";
    },
    chown(a, io) {
      if (this.s.user !== "root") { io.err(`chown: cambiando el propietario de '${a[1]}': Operación no permitida`); return false; }
      const [own, grp] = a[0].split(":"); for (const f of a.slice(1)) { const n = this.node(f); if (n) { n.owner = own; if (grp) n.group = grp; } }
      return "";
    },
    passwd(a, io) { io.err("passwd: en el laboratorio las contraseñas no se cambian"); return false; },
    ps(args) {
      const all = args.some(a => /a|e/.test(a)); const procs = this.h.procs.filter(p => all || p.user === this.s.user);
      if (args.some(a => a.includes("u") || a === "aux")) return "USER         PID %CPU %MEM COMMAND\n" + procs.map(p => `${pad(p.user, 10)} ${lpad(p.pid, 5)} ${lpad(p.cpu.toFixed(1), 4)} ${lpad((p.mem || 0.3).toFixed(1), 4)} ${p.cmd}`).join("\n");
      return "    PID TTY          TIME CMD\n" + procs.map(p => `${lpad(p.pid, 7)} pts/0    00:00:0${Math.min(9, Math.round(p.cpu / 10))} ${p.cmd.split(" ")[0].split("/").pop()}`).join("\n");
    },
    kill(args, io) {
      const pids = args.filter(a => !a.startsWith("-")).map(Number);
      for (const pid of pids) {
        const i = this.h.procs.findIndex(p => p.pid === pid);
        if (i < 0) { io.err(`bash: kill: (${pid}) - No existe el proceso`); continue; }
        if (this.h.procs[i].user !== this.s.user && this.s.user !== "root") { io.err(`bash: kill: (${pid}) - Operación no permitida`); continue; }
        const [p] = this.h.procs.splice(i, 1); this.emit({ t: "kill", proc: p });
      }
      return "";
    },
    crontab(args, io) {
      const [o] = opts(args, "u"); const u = o.u || this.s.user;
      if (u !== this.s.user && this.s.user !== "root") { io.err("crontab: debe tener privilegios para usar -u"); return false; }
      if (o.r) { delete this.h.cron[u]; this.emit({ t: "cron-rm", user: u }); return ""; }
      if (o.l) { const c = this.h.cron[u]; if (!c?.length) { io.err(`no crontab for ${u}`); return false; } return c.join("\n"); }
      io.err("crontab: en esta terminal usá crontab -l (ver) o crontab -r (borrar)"); return false;
    },
    whatis(a) { return a.map(c => `${c} - ${(MANS[c] || "sin descripción").split("\n")[0]}`).join("\n"); },
    // ------------------------------------------------ usuarios y privilegios
    sudo(args, io) {
      const u = this.h.users[this.s.user] || {}; const rules = u.sudo || [];
      if (args[0] === "-l") {
        if (!rules.length) { io.err(`Lo siento, el usuario ${this.s.user} no puede ejecutar sudo en ${this.h.name}.`); return false; }
        return `El usuario ${this.s.user} puede ejecutar los siguientes comandos en ${this.h.name}:\n` + rules.map(r => `    (root) ${r.nopass ? "NOPASSWD: " : ""}${r.cmd === "ALL" ? "ALL" : r.cmd}`).join("\n");
      }
      if (!args.length) { io.err("uso: sudo <orden> · sudo -l para ver qué podés ejecutar"); return false; }
      if (this.s.user === "root") return this.exec(args, io);
      const cmd = args[0]; const full = cmd.includes("/") ? cmd : "/usr/bin/" + cmd;
      const rule = rules.find(r => r.cmd === "ALL" || r.cmd === full || r.cmd === cmd || baseOf(r.cmd) === cmd);
      if (!rule) { io.err(`Lo siento, el usuario ${this.s.user} no puede ejecutar '${args.join(" ")}' como root en ${this.h.name}.`); this.emit({ t: "sudo-deny" }); return false; }
      const go = async () => {
        this.stack.push({ host: this.h, user: "root", cwd: this.s.cwd, temp: true });
        try {
          const out = await this.exec(args, io);
          return out;
        } finally { if (this.s.temp) this.stack.pop(); }
      };
      if (rule.nopass) return go();
      this.ask = { label: `[sudo] contraseña para ${this.s.user}: `, secret: true, then: async pw => {
        if (pw !== u.pass) { this.print("Lo siento, intente de nuevo.\nsudo: 1 intento de contraseña incorrecto", "err"); return; }
        const e = []; const out = await go().catch(x => { e.push(String(x.message || x)); return ""; });
        for (const m of e) this.print(m, "err"); if (out) this.print(String(out).replace(/\n$/, ""));
      } };
      return "";
    },
    su(args, io) {
      const t = args.filter(a => a !== "-")[0] || "root";
      if (!this.h.users[t]) { io.err(`su: el usuario ${t} no existe`); return false; }
      if (this.s.user === "root") { this.stack.push({ host: this.h, user: t, cwd: t === "root" ? "/root" : "/home/" + t }); return ""; }
      this.ask = { label: "Contraseña: ", secret: true, then: pw => {
        if (pw !== this.h.users[t].pass) { this.print("su: Fallo de autenticación", "err"); return; }
        this.stack.push({ host: this.h, user: t, cwd: t === "root" ? "/root" : "/home/" + t }); this.emit({ t: "login", host: this.h.name, user: t });
      } };
      return "";
    },
    sh() { return COMMANDS.bash.call(this); },
    bash() {
      if (this.s.user === "root" && this.s.temp) { this.s.temp = false; this.s.cwd = "/root"; this.emit({ t: "root", host: this.h.name }); return "# shell de root abierta · escribí exit para volver"; }
      return "";
    },
    exit() {
      if (this.stack.length <= 1) { this.print("(no hay sesión para cerrar: esta es tu máquina)", "dim"); return ""; }
      const prev = this.stack.pop(); this.print(`cerrada la sesión de ${prev.user}@${prev.host.name}`, "dim"); return "";
    },
    logout() { return COMMANDS.exit.call(this); },
    // ------------------------------------------------ red
    ip(a) { return a[0] === "a" || a[0] === "addr" || !a.length ? `1: lo: <LOOPBACK,UP> mtu 65536\n    inet 127.0.0.1/8 scope host lo\n2: eth0: <BROADCAST,MULTICAST,UP> mtu 1500\n    inet ${this.h.ip}/24 brd ${this.h.ip.replace(/\.\d+$/, ".255")} scope global eth0` : `${this.h.ip.replace(/\.\d+$/, ".0")}/24 dev eth0 proto kernel scope link src ${this.h.ip}\ndefault via ${this.h.ip.replace(/\.\d+$/, ".1")} dev eth0`; },
    ifconfig() { return `eth0: flags=4163<UP,BROADCAST,RUNNING,MULTICAST>  mtu 1500\n        inet ${this.h.ip}  netmask 255.255.255.0  broadcast ${this.h.ip.replace(/\.\d+$/, ".255")}\nlo: flags=73<UP,LOOPBACK,RUNNING>  mtu 65536\n        inet 127.0.0.1  netmask 255.0.0.0`; },
    ping(args, io) {
      const t = args.filter(a => !a.startsWith("-") && !/^\d+$/.test(a) || /^\d+\.\d+\.\d+\.\d+$/.test(a)).pop();
      if (!t) { io.err("ping: falta el destino"); return false; }
      const h = this.hostBy(t); const ip = h?.ip || (/^\d+\.\d+\.\d+\.\d+$/.test(t) ? t : null);
      if (!ip) { io.err(`ping: ${t}: Nombre o servicio desconocido`); return false; }
      if (!h) return `PING ${t} (${ip}) 56(84) bytes de datos.\nDesde ${this.h.ip} icmp_seq=1 Destination Host Unreachable\n\n--- ${t} ping statistics ---\n4 paquetes transmitidos, 0 recibidos, 100% paquetes perdidos`;
      const ms = () => (0.3 + Math.random() * 2).toFixed(2);
      this.emit({ t: "ping", host: h.name });
      return `PING ${t} (${ip}) 56(84) bytes de datos.\n` + [1, 2, 3, 4].map(i => `64 bytes desde ${ip}: icmp_seq=${i} ttl=64 tiempo=${ms()} ms`).join("\n") + `\n\n--- ${t} ping statistics ---\n4 paquetes transmitidos, 4 recibidos, 0% paquetes perdidos`;
    },
    nmap(args, io) {
      const [o, r] = opts(args.filter(a => a !== "-Pn" && a !== "-v").map(a => a === "-sV" ? "-V" : a === "-sn" ? "-N" : a === "-sC" ? "-C" : a === "-p-" ? "-P" : a), "p");
      const t = r[0]; if (!t) { io.err("uso: nmap [-sV] [-p puertos] <ip|nombre|red/24>"); return false; }
      const head = "Starting Nmap 7.94 ( https://nmap.org ) en el laboratorio";
      if (/\/\d+$/.test(t) || o.N) {
        const pre = t.replace(/\.\d+\/\d+$/, ".").replace(/\/\d+$/, "");
        const live = Object.values(this.hosts).filter(h => h.ip.startsWith(pre.endsWith(".") ? pre : pre.replace(/\.\d+$/, ".")));
        this.emit({ t: "sweep", n: live.length });
        return head + "\n" + live.map(h => `Nmap scan report for ${h.name} (${h.ip})\nHost is up (0.00${Math.floor(Math.random() * 9) + 1}s latency).`).join("\n") + `\nNmap done: 256 IP addresses (${live.length} hosts up) scanned`;
      }
      const h = this.hostBy(t); if (!h) return `${head}\nNote: Host seems down. If it is really up, but blocking our ping probes, try -Pn\nNmap done: 1 IP address (0 hosts up) scanned`;
      let ports = h.ports.filter(p => !p.hidden || o.P);
      if (o.p) { const want = new Set(String(o.p).split(",").flatMap(x => { const [a, b] = x.split("-"); const out = []; for (let i = +a; i <= (+b || +a); i++) out.push(i); return out; })); ports = h.ports.filter(p => want.has(p.p)); }
      this.emit({ t: "scan", host: h.name, version: !!o.V, all: !!o.P });
      const rows = ports.map(p => `${pad(p.p + "/" + (p.proto || "tcp"), 9)} open  ${pad(p.svc, 13)}${o.V ? " " + (p.ver || "") : ""}`);
      return [head, `Nmap scan report for ${h.name} (${h.ip})`, "Host is up (0.0021s latency).", `Not shown: ${o.P ? 65535 - ports.length : 1000 - ports.filter(p => p.p < 10000).length} closed tcp ports (reset)`,
        `PORT      STATE ${o.V ? "SERVICE       VERSION" : "SERVICE"}`, ...rows, o.P ? "" : "(sin -p- solo se revisan los 1000 puertos más comunes)", "Nmap done: 1 IP address (1 host up) scanned"].filter(x => x !== "").join("\n");
    },
    dig(args, io) {
      const short = args.includes("+short"); const r = args.filter(a => !a.startsWith("+") && !a.startsWith("@"));
      const type = (r.find(a => /^(A|AAAA|MX|TXT|NS|CNAME|ANY)$/i.test(a)) || "A").toUpperCase(); const name = r.find(a => !/^(A|AAAA|MX|TXT|NS|CNAME|ANY)$/i.test(a));
      if (!name) { io.err("uso: dig <nombre> [A|MX|TXT|NS]"); return false; }
      const n = name.toLowerCase(); this.emit({ t: "dns", name: n, type });
      const ans = type === "A" ? (this.dns[n] ? [this.dns[n]] : []) : type === "MX" ? (this.mx[n] || []) : type === "TXT" ? (this.txt[n] || []).map(x => `"${x}"`) : type === "NS" ? (this.dns[n] || this.mx[n] ? ["ns1." + n.split(".").slice(-2).join(".") + "."] : []) : [];
      if (short) return ans.join("\n");
      return [`; <<>> DiG 9.18 <<>> ${name} ${type}`, `;; ->>HEADER<<- opcode: QUERY, status: ${ans.length || this.dns[n] || this.mx[n] || this.txt[n] ? "NOERROR" : "NXDOMAIN"}`, "", ";; ANSWER SECTION:",
        ...ans.map(a => `${n}.\t300\tIN\t${type}\t${a}`), "", ";; SERVER: 10.10.0.1#53 (resolver del laboratorio)"].join("\n");
    },
    nslookup(a, io) { const n = a[0]?.toLowerCase(); if (!n) { io.err("uso: nslookup <nombre>"); return false; } this.emit({ t: "dns", name: n, type: "A" }); return this.dns[n] ? `Server:\t\t10.10.0.1\n\nName:\t${n}\nAddress: ${this.dns[n]}` : `Server:\t\t10.10.0.1\n\n** server can't find ${n}: NXDOMAIN`; },
    async curl(args, io) {
      const [o, r] = opts(args, "XdHbo"); if (o.data) o.d = o.data; const url = r[0]; if (!url) { io.err("uso: curl [-i] [-X MÉTODO] [-d datos] [-H 'Cabecera: valor'] [-b 'cookie=valor'] <url>"); return false; }
      const m = url.match(/^(https?):\/\/([^/:?#]+)(?::(\d+))?([^#]*)$/i); if (!m) { io.err(`curl: (3) URL mal formada: ${url}`); return false; }
      const h = this.hostBy(m[2]); if (!h) { io.err(`curl: (6) No se pudo resolver el host: ${m[2]}`); return false; }
      if (!h.web) { io.err(`curl: (7) No se pudo conectar a ${m[2]} puerto ${m[3] || (m[1] === "https" ? 443 : 80)}: Conexión rechazada`); return false; }
      const [path, query] = (m[4] || "/").split("?"); const headers = {};
      for (const x of [].concat(o.H || [])) { const i = x.indexOf(":"); if (i > 0) headers[x.slice(0, i).trim().toLowerCase()] = x.slice(i + 1).trim(); }
      if (o.b) headers.cookie = o.b;
      const req = { method: (o.X || (o.d ? "POST" : o.I ? "HEAD" : "GET")).toUpperCase(), scheme: m[1], host: m[2], path: path || "/", query: new URLSearchParams(query || ""), body: o.d || "", form: new URLSearchParams(o.d || ""), headers, raw: url, port: +(m[3] || (m[1] === "https" ? 443 : 80)) };
      this.emit({ t: "http", host: h.name, req });
      const res = await h.web(req, this) || { status: 404, body: "<h1>404 no encontrado</h1>\n" };
      const hdr = { server: "nginx/1.24.0", "content-type": "text/html; charset=utf-8", ...(res.headers || {}) };
      const head = `HTTP/1.1 ${res.status} ${({ 200: "OK", 301: "Moved Permanently", 302: "Found", 401: "Unauthorized", 403: "Forbidden", 404: "Not Found", 500: "Internal Server Error" })[res.status] || ""}\n` + Object.entries(hdr).map(([k, v]) => `${k}: ${v}`).join("\n") + "\n";
      if (o.I) return head;
      if (o.o) { put(this.h.fs, this.resolve(o.o), res.body || "", { owner: this.s.user }); return `  % Total    Recibido\n100 ${lpad(enc(res.body || "").length, 6)}  guardado en ${o.o}`; }
      return (o.i ? head + "\n" : "") + (res.body || "");
    },
    ssh(args, io) {
      const t = args.filter(a => !a.startsWith("-")).pop(); if (!t || !t.includes("@")) { io.err("uso: ssh usuario@host"); return false; }
      const [user, host] = t.split("@"); const h = this.hostBy(host);
      if (!h) { io.err(`ssh: Could not resolve hostname ${host}: Name or service not known`); return false; }
      if (!h.ports.some(p => p.p === 22)) { io.err(`ssh: connect to host ${host} port 22: Connection refused`); return false; }
      this.ask = { label: `${user}@${host}'s password: `, secret: true, then: pw => {
        const u = h.users[user];
        if (!u || u.pass !== pw || u.nologin) { this.print("Permission denied, please try again.", "err"); this.emit({ t: "ssh-fail", host: h.name }); return; }
        this.stack.push({ host: h, user, cwd: user === "root" ? "/root" : "/home/" + user });
        this.print(`Welcome to Apex Linux (laboratorio) · ${h.name}\nÚltimo acceso: ${new Date(Date.now() - 864e5 * 3).toLocaleString("es-AR", { hour12: false })}`, "dim");
        this.emit({ t: "login", host: h.name, user });
      } };
      return "";
    },
    ufw(args, io) {
      if (this.s.user !== "root") { io.err("ERROR: Necesitás ser root para usar ufw (probá con sudo)"); return false; }
      if (args[0] === "status") return "Estado: activo\n\nHacia                      Acción      Desde\n-----                      ------      -----\n" + this.h.fw.map(r => `${pad("Anywhere", 26)} ${pad(r.action.toUpperCase(), 11)} ${r.from}`).join("\n");
      if ((args[0] === "deny" || args[0] === "allow") && args[1] === "from" && args[2]) { this.h.fw.push({ action: args[0], from: args[2] }); this.emit({ t: "fw", action: args[0], from: args[2] }); return "Regla añadida"; }
      io.err("uso: ufw deny from <ip> · ufw status"); return false;
    },
    // ------------------------------------------------ del laboratorio (se completan desde la academia)
    objetivos() { this.print(null, "goals"); return ""; },
    pista() { this.print(null, "hint"); return ""; },
    hint() { this.print(null, "hint"); return ""; },
    flag(a) { this.print(a.join(" "), "flag"); return ""; },
    submit(a) { this.print(a.join(" "), "flag"); return ""; },
    reiniciar() { this.print(null, "reset"); return ""; },
    reset() { this.print(null, "reset"); return ""; },
  };
  COMMANDS.find = function (args, io) {
    let i = 0; const roots = []; while (i < args.length && !args[i].startsWith("-")) roots.push(args[i++]);
    const f = {}; let exec = null;
    for (; i < args.length; i++) {
      const a = args[i];
      if (a === "-exec") { exec = []; i++; while (i < args.length && args[i] !== ";" && args[i] !== "\\;" && args[i] !== "+") exec.push(args[i++]); break; }
      f[a.slice(1)] = args[++i];
    }
    const out = [], u = this.u;
    const walk = (p, n, depth) => {
      let ok = true;
      if (f.name && !glob(f.name).test(baseOf(p) || "/")) ok = false;
      if (f.iname && !new RegExp(glob(f.iname).source, "i").test(baseOf(p))) ok = false;
      if (f.type && (f.type === "d") !== !!n.d) ok = false;
      if (f.user && n.owner !== f.user) ok = false;
      if (f.perm) { const want = parseInt(f.perm.replace(/^[-/]/, ""), 8); if (f.perm.startsWith("-") ? (n.mode & want) !== want : f.perm.startsWith("/") ? !(n.mode & want) : (n.mode & 0o7777) !== want) ok = false; }
      if (f.writable !== undefined) { }
      if (ok) out.push(p);
      if (n.d && (f.maxdepth === undefined || depth < +f.maxdepth)) {
        if (!can(n, u, 4) || !can(n, u, 1)) { io.err(`find: '${p}': Permiso denegado`); return; }
        for (const [k, x] of [...n.kids].sort(([a], [b]) => a.localeCompare(b))) walk((p === "/" ? "" : p) + "/" + k, x, depth + 1);
      }
    };
    for (const r of roots.length ? roots : ["."]) { const n = this.node(r); if (!n) { io.err(`find: '${r}': No existe el archivo o el directorio`); continue; } walk(r === "." ? "." : r.replace(/\/$/, "") || "/", n, 0); }
    this.emit({ t: "find", args, n: out.length });
    if (exec) {
      const sh = exec.some(x => /^\/?(bin\/)?(ba)?sh$/.test(x) || /\/bin\/(ba)?sh/.test(x));
      if (sh) {
        if (this.s.user === "root" && this.s.temp) { this.s.temp = false; this.s.cwd = "/root"; this.emit({ t: "root", host: this.h.name, via: "find" }); return "# (find ejecutó /bin/sh como root) · escribí exit para volver"; }
        return "$ (find abrió una shell con tu mismo usuario: no ganaste nada)";
      }
      return out.map(p => exec.map(x => x === "{}" ? p : x).join(" ")).join("\n");
    }
    return out.join("\n");
  };

  const MANS = {
    ls: "lista archivos de un directorio\n  -l  formato largo (permisos, dueño, tamaño)\n  -a  muestra también los ocultos (empiezan con punto)",
    cd: "cambia de directorio · cd .. sube uno · cd ~ va a tu carpeta personal · cd / va a la raíz",
    cat: "muestra el contenido de uno o más archivos",
    grep: "busca líneas que coinciden con un patrón (expresión regular)\n  -i ignora mayúsculas · -v las que NO coinciden · -n número de línea · -c cuenta · -r recursivo · -l solo nombres de archivo",
    find: "busca archivos recorriendo carpetas\n  -name '*.txt' por nombre · -type f|d · -user carlos · -perm -4000 (bit SUID) · -exec orden {} \\;\n  tip: agregá 2>/dev/null para ocultar los 'Permiso denegado'",
    chmod: "cambia permisos. número: 7=rwx 6=rw- 5=r-x 4=r-- 0=---, en orden dueño/grupo/otros. ej: chmod 600 clave · chmod u+x script.sh",
    sudo: "ejecuta una orden como root si /etc/sudoers te lo permite · sudo -l muestra qué podés ejecutar",
    nmap: "escanea hosts y puertos · nmap 10.10.0.0/24 (qué hosts hay) · nmap -sV ip (versiones) · nmap -p- ip (todos los puertos) · nmap -p 22,80 ip",
    curl: "hace pedidos http · -i muestra cabeceras · -I solo cabeceras · -X método · -d datos (POST) · -H cabecera · -b cookies",
    awk: "procesa columnas · awk '{print $1}' primera columna · awk -F: '{print $1}' separador ':' · $NF = última columna",
    john: "prueba contraseñas de un diccionario contra hashes · john --wordlist=diccionario.txt hashes.txt · john --show",
    base64: "codifica en base64 · -d decodifica. base64 NO es cifrado: cualquiera lo revierte",
    ssh: "abre una sesión remota · ssh usuario@host",
    ps: "lista procesos · ps aux muestra todos, con usuario y % de cpu",
    kill: "termina un proceso por su pid · kill -9 pid lo fuerza",
    crontab: "tareas programadas · crontab -l las lista · crontab -r las borra",
    strings: "extrae el texto legible de un archivo binario (dominios, rutas, mensajes)",
    sort: "ordena líneas · -n numérico · -r al revés · -u sin repetidos",
    uniq: "junta líneas repetidas consecutivas (usalo después de sort) · -c las cuenta",
    dig: "consulta dns · dig dominio A|MX|TXT|NS · +short solo la respuesta",
    ufw: "firewall simple · ufw deny from ip · ufw status",
  };

  return { Session, machine, put, getNode, modeStr, sha256, sha256js, md5, b64e, b64d, COMMANDS: () => Object.keys(COMMANDS), WORDS };
})();
