//! Monitor de red en segundo plano (cada 1 s, sin PowerShell).
//!
//! Cada conexión se identifica en el momento en que aparece: ruta, nombre (también los procesos del
//! sistema o elevados, por la lista de procesos de Windows), proceso padre, línea de comando, sha256 y
//! firma Authenticode. Los programas se agrupan por ruta + hash (no por PID, que Windows reutiliza).
//! Cada destino lleva país y ASN (bases sin conexión: ip-location-db e iptoasn).
//! Se guarda un historial programa → destino y se avisa solo de lo nuevo: un programa que nunca había
//! usado la red, o un país / ASN nuevo para un programa conocido.

use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet, VecDeque};
use std::io::Read;
use std::net::IpAddr;
use std::path::PathBuf;
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};
use tauri::{AppHandle, Manager};
use windows::Win32::Foundation::{CloseHandle, FILETIME, UNICODE_STRING};
use windows::Win32::System::Diagnostics::ToolHelp::{CreateToolhelp32Snapshot, Process32FirstW, Process32NextW, PROCESSENTRY32W, TH32CS_SNAPPROCESS};
use windows::Win32::System::Threading::{GetProcessTimes, OpenProcess, PROCESS_QUERY_LIMITED_INFORMATION};

// ---------------------------------------------------------------- bases de país y ASN

struct Geo {
    v4: Vec<u32>,
    v4c: Vec<u8>,
    codes: Vec<String>,
}

struct Asn {
    names: Vec<(u32, String)>,
    v4: Vec<u32>,
    v4i: Vec<u32>,
    v6: Vec<u64>,
    v6i: Vec<u32>,
}

static GEO: OnceLock<Option<Geo>> = OnceLock::new();
static ASN: OnceLock<Option<Asn>> = OnceLock::new();

fn gunzip(b: &[u8]) -> Option<Vec<u8>> {
    let mut out = Vec::new();
    flate2::read::GzDecoder::new(b).read_to_end(&mut out).ok()?;
    Some(out)
}

fn varint(b: &[u8], o: &mut usize) -> Option<u64> {
    let (mut v, mut shift) = (0u64, 0u32);
    loop {
        let x = *b.get(*o)?;
        *o += 1;
        v |= ((x & 0x7f) as u64) << shift;
        if x & 0x80 == 0 {
            return Some(v);
        }
        shift += 7;
        if shift > 63 {
            return None;
        }
    }
}

fn be32(b: &[u8], o: &mut usize) -> Option<u32> {
    let s = b.get(*o..*o + 4)?;
    *o += 4;
    Some(u32::from_be_bytes([s[0], s[1], s[2], s[3]]))
}

fn asset(app: &AppHandle, name: &str) -> Option<Vec<u8>> {
    app.asset_resolver().get(name.to_string()).map(|a| a.bytes().to_vec())
}

fn load_geo(app: &AppHandle) -> Option<Geo> {
    let raw = gunzip(&asset(app, "data/geo.bin")?)?;
    let mut o = 4;
    let nc = u16::from_be_bytes([raw[o], raw[o + 1]]) as usize;
    o += 2;
    let mut codes = Vec::with_capacity(nc);
    for _ in 0..nc {
        codes.push(String::from_utf8_lossy(raw.get(o..o + 2)?).to_string());
        o += 2;
    }
    let n = be32(&raw, &mut o)? as usize;
    let mut v4 = Vec::with_capacity(n);
    let mut prev = 0u64;
    for _ in 0..n {
        prev += varint(&raw, &mut o)?;
        v4.push(prev as u32);
    }
    let v4c = raw.get(o..o + n)?.to_vec();
    Some(Geo { v4, v4c, codes })
}

fn load_asn(app: &AppHandle) -> Option<Asn> {
    let raw = gunzip(&asset(app, "data/asn.bin")?)?;
    if raw.get(0..4)? != b"APXA" {
        return None;
    }
    let mut o = 4;
    let nn = be32(&raw, &mut o)? as usize;
    let mut names = Vec::with_capacity(nn);
    for _ in 0..nn {
        let a = varint(&raw, &mut o)? as u32;
        let l = varint(&raw, &mut o)? as usize;
        names.push((a, String::from_utf8_lossy(raw.get(o..o + l)?).to_string()));
        o += l;
    }
    let n4 = be32(&raw, &mut o)? as usize;
    let (mut v4, mut prev) = (Vec::with_capacity(n4), 0u64);
    for _ in 0..n4 {
        prev += varint(&raw, &mut o)?;
        v4.push(prev as u32);
    }
    let mut v4i = Vec::with_capacity(n4);
    for _ in 0..n4 {
        v4i.push(varint(&raw, &mut o)? as u32);
    }
    let n6 = be32(&raw, &mut o)? as usize;
    let (mut v6, mut prev) = (Vec::with_capacity(n6), 0u64);
    for _ in 0..n6 {
        prev = prev.wrapping_add(varint(&raw, &mut o)?);
        v6.push(prev);
    }
    let mut v6i = Vec::with_capacity(n6);
    for _ in 0..n6 {
        v6i.push(varint(&raw, &mut o)? as u32);
    }
    Some(Asn { names, v4, v4i, v6, v6i })
}

fn find<T: Ord + Copy>(v: &[T], x: T) -> Option<usize> {
    match v.binary_search(&x) {
        Ok(i) => Some(i),
        Err(0) => None,
        Err(i) => Some(i - 1),
    }
}

/// País (código de 2 letras) de una IP pública v4; "" si no se sabe.
pub fn country(ip: &IpAddr) -> String {
    let Some(Some(g)) = GEO.get() else { return String::new() };
    let v = match ip {
        IpAddr::V4(a) => u32::from(*a),
        IpAddr::V6(a) => match a.to_ipv4_mapped() {
            Some(m) => u32::from(m),
            None => return String::new(),
        },
    };
    find(&g.v4, v).and_then(|i| g.codes.get(g.v4c[i] as usize)).cloned().unwrap_or_default()
}

/// (número de ASN, nombre) de una IP pública; (0, "") si no se sabe.
pub fn asn(ip: &IpAddr) -> (u32, String) {
    let Some(Some(a)) = ASN.get() else { return (0, String::new()) };
    let idx = match ip {
        IpAddr::V4(x) => find(&a.v4, u32::from(*x)).map(|i| a.v4i[i]),
        IpAddr::V6(x) => match x.to_ipv4_mapped() {
            Some(m) => find(&a.v4, u32::from(m)).map(|i| a.v4i[i]),
            None => find(&a.v6, (u128::from(*x) >> 64) as u64).map(|i| a.v6i[i]),
        },
    }
    .unwrap_or(0) as usize;
    if idx == 0 {
        return (0, String::new());
    }
    a.names.get(idx - 1).cloned().unwrap_or((0, String::new()))
}

fn is_public(ip: &IpAddr) -> bool {
    match ip {
        IpAddr::V4(a) => !(a.is_private() || a.is_loopback() || a.is_link_local() || a.is_unspecified() || a.is_multicast() || a.octets()[0] == 100 && (a.octets()[1] & 0xc0) == 64),
        IpAddr::V6(a) => match a.to_ipv4_mapped() {
            Some(m) => is_public(&IpAddr::V4(m)),
            None => !(a.is_loopback() || a.is_unspecified() || (a.segments()[0] & 0xfe00) == 0xfc00 || (a.segments()[0] & 0xffc0) == 0xfe80 || a.is_multicast()),
        },
    }
}

// ---------------------------------------------------------------- identidad de cada proceso

#[derive(Clone, Serialize, Default)]
pub struct ProcInfo {
    pub pid: u32,
    pub name: String,
    pub path: String,
    pub ppid: u32,
    pub parent: String,
    pub cmdline: String,
    pub started: u64,
    /// true si Windows no dejó leer la ruta (proceso del sistema o elevado y Apex sin administrador)
    pub limited: bool,
}

#[derive(Clone, Serialize, Default)]
pub struct FileInfo {
    pub sha256: String,
    /// "Valid", "NotSigned", "HashMismatch", "NotTrusted"…; "" = todavía revisando
    pub sig: String,
    pub signer: String,
}

static PROCS: Mutex<Option<HashMap<u32, ProcInfo>>> = Mutex::new(None);
static FILES: Mutex<Option<HashMap<String, FileInfo>>> = Mutex::new(None);
static PENDING_FILES: Mutex<Vec<String>> = Mutex::new(Vec::new());

fn ft(f: FILETIME) -> u64 {
    ((f.dwHighDateTime as u64) << 32) | f.dwLowDateTime as u64
}

fn snapshot() -> HashMap<u32, (u32, String)> {
    let mut m = HashMap::new();
    unsafe {
        let Ok(snap) = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0) else { return m };
        let mut pe = PROCESSENTRY32W { dwSize: std::mem::size_of::<PROCESSENTRY32W>() as u32, ..Default::default() };
        let mut ok = Process32FirstW(snap, &mut pe).is_ok();
        while ok {
            let len = pe.szExeFile.iter().position(|&c| c == 0).unwrap_or(pe.szExeFile.len());
            m.insert(pe.th32ProcessID, (pe.th32ParentProcessID, String::from_utf16_lossy(&pe.szExeFile[..len])));
            ok = Process32NextW(snap, &mut pe).is_ok();
        }
        let _ = CloseHandle(snap);
    }
    m
}

/// Línea de comando de otro proceso (funciona con permisos limitados para procesos del mismo usuario).
fn cmdline_of(h: windows::Win32::Foundation::HANDLE) -> String {
    use windows::Wdk::System::Threading::{NtQueryInformationProcess, PROCESSINFOCLASS};
    let mut buf = vec![0u8; 8192];
    for _ in 0..2 {
        let mut need = 0u32;
        let st = unsafe { NtQueryInformationProcess(h, PROCESSINFOCLASS(60), buf.as_mut_ptr() as *mut _, buf.len() as u32, &mut need) };
        if st.is_ok() {
            let us = unsafe { &*(buf.as_ptr() as *const UNICODE_STRING) };
            if us.Buffer.is_null() || us.Length == 0 {
                return String::new();
            }
            let s = unsafe { std::slice::from_raw_parts(us.Buffer.0, (us.Length / 2) as usize) };
            return String::from_utf16_lossy(s).chars().take(1000).collect();
        }
        if need as usize > buf.len() && need < 1 << 20 {
            buf = vec![0u8; need as usize + 64];
        } else {
            break;
        }
    }
    String::new()
}

/// Identidad de un proceso, leída una sola vez mientras el proceso existe.
fn identify(pid: u32, snap: &mut Option<HashMap<u32, (u32, String)>>) -> ProcInfo {
    if let Some(p) = PROCS.lock().unwrap().get_or_insert_with(HashMap::new).get(&pid) {
        return p.clone();
    }
    let sn = snap.get_or_insert_with(snapshot);
    let (ppid, sname) = sn.get(&pid).cloned().unwrap_or((0, String::new()));
    let parent = sn.get(&ppid).map(|x| x.1.clone()).unwrap_or_default();
    let mut info = ProcInfo { pid, ppid, parent, name: sname, ..Default::default() };
    if pid == 4 {
        info.name = "System".into();
    } else if pid > 4 {
        unsafe {
            match OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid) {
                Ok(h) => {
                    info.path = crate::shell::exe_of(pid);
                    info.cmdline = cmdline_of(h);
                    let (mut c, mut e, mut k, mut u) = (FILETIME::default(), FILETIME::default(), FILETIME::default(), FILETIME::default());
                    if GetProcessTimes(h, &mut c, &mut e, &mut k, &mut u).is_ok() {
                        info.started = ft(c);
                    }
                    let _ = CloseHandle(h);
                }
                Err(_) => info.limited = true,
            }
        }
        if info.path.is_empty() {
            info.limited = true;
        }
        if info.name.is_empty() {
            info.name = std::path::Path::new(&info.path).file_name().map(|s| s.to_string_lossy().to_string()).unwrap_or_else(|| format!("pid {pid}"));
        }
    }
    if !info.path.is_empty() {
        let mut f = FILES.lock().unwrap();
        let map = f.get_or_insert_with(HashMap::new);
        if !map.contains_key(&info.path) {
            map.insert(info.path.clone(), FileInfo::default());
            PENDING_FILES.lock().unwrap().push(info.path.clone());
        }
    }
    PROCS.lock().unwrap().get_or_insert_with(HashMap::new).insert(pid, info.clone());
    info
}

fn file_info(path: &str) -> FileInfo {
    FILES.lock().unwrap().get_or_insert_with(HashMap::new).get(path).cloned().unwrap_or_default()
}

/// Hash y firma de los programas nuevos (hilo aparte: un .exe grande tarda en leerse).
fn file_worker() {
    std::thread::spawn(|| loop {
        std::thread::sleep(Duration::from_secs(2));
        let todo: Vec<String> = std::mem::take(&mut *PENDING_FILES.lock().unwrap());
        if todo.is_empty() {
            continue;
        }
        for p in &todo {
            let sha = crate::procs::file_sha256(p).unwrap_or_default();
            if let Some(m) = FILES.lock().unwrap().as_mut() {
                if let Some(f) = m.get_mut(p) {
                    f.sha256 = sha;
                }
            }
        }
        for chunk in todo.chunks(25) {
            let out = crate::ps::run("sigs", &[chunk.join("|")]).unwrap_or_default();
            let v: serde_json::Value = serde_json::from_str(&out).unwrap_or(serde_json::Value::Null);
            if let Some(m) = FILES.lock().unwrap().as_mut() {
                for p in chunk {
                    if let Some(f) = m.get_mut(p) {
                        f.sig = v[p.as_str()]["status"].as_str().unwrap_or("?").to_string();
                        f.signer = v[p.as_str()]["signer"].as_str().unwrap_or("").to_string();
                    }
                }
            }
        }
    });
}

// ---------------------------------------------------------------- conexiones en vivo

#[derive(Clone, Serialize)]
pub struct Live {
    pub pid: u32,
    pub key: String,
    pub ra: String,
    pub rp: u16,
    pub lp: u16,
    pub cc: String,
    pub asn: u32,
    pub org: String,
    /// primera vez que Apex vio esta conexión (ms)
    pub since: u64,
}

#[derive(Clone, Serialize)]
pub struct Program {
    pub key: String,
    pub name: String,
    pub path: String,
    pub sha256: String,
    pub sig: String,
    pub signer: String,
    pub limited: bool,
    pub pids: Vec<ProcInfo>,
}

static LIVE: Mutex<Vec<Live>> = Mutex::new(Vec::new());
static SEEN_CONN: Mutex<Option<HashMap<(u32, u16, String, u16), u64>>> = Mutex::new(None);

fn now_ms() -> u64 {
    std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_millis() as u64).unwrap_or(0)
}

/// Clave de un programa: ruta + hash (o nombre si Windows no dejó leer la ruta).
fn key_of(p: &ProcInfo) -> String {
    if p.path.is_empty() {
        return format!("?:{}", p.name.to_lowercase());
    }
    let f = file_info(&p.path);
    if f.sha256.is_empty() {
        p.path.to_lowercase()
    } else {
        format!("{}#{}", p.path.to_lowercase(), &f.sha256[..16])
    }
}

/// Conexiones de ahora + los programas involucrados.
pub fn live() -> (Vec<Live>, Vec<Program>) {
    let l = LIVE.lock().unwrap().clone();
    let procs = PROCS.lock().unwrap().clone().unwrap_or_default();
    let mut progs: HashMap<String, Program> = HashMap::new();
    for c in &l {
        let Some(p) = procs.get(&c.pid) else { continue };
        let pr = progs.entry(c.key.clone()).or_insert_with(|| {
            let f = file_info(&p.path);
            Program { key: c.key.clone(), name: p.name.clone(), path: p.path.clone(), sha256: f.sha256, sig: f.sig, signer: f.signer, limited: p.limited, pids: Vec::new() }
        });
        if !pr.pids.iter().any(|x| x.pid == p.pid) {
            pr.pids.push(p.clone());
        }
    }
    (l, progs.into_values().collect())
}

// ---------------------------------------------------------------- historial y alertas

#[derive(Clone, Serialize, Deserialize)]
pub struct Rec {
    pub key: String,
    pub name: String,
    pub path: String,
    pub cc: String,
    pub asn: u32,
    pub org: String,
    pub port: u16,
    pub ip: String,
    pub first: u64,
    pub last: u64,
    pub count: u64,
}

#[derive(Serialize, Deserialize, Default)]
struct Store {
    learn_until: u64,
    recs: Vec<Rec>,
}

static HIST: Mutex<Option<Store>> = Mutex::new(None);
static DIRTY: Mutex<bool> = Mutex::new(false);
static ALERTS: Mutex<VecDeque<Instant>> = Mutex::new(VecDeque::new());
const LEARN_MS: u64 = 24 * 3600 * 1000;

fn hist_path(app: &AppHandle) -> Option<PathBuf> {
    app.path().app_data_dir().ok().map(|d| d.join("netlog.json"))
}

fn load_hist(app: &AppHandle) {
    let s: Store = hist_path(app).and_then(|p| std::fs::read_to_string(p).ok()).and_then(|s| serde_json::from_str(&s).ok()).unwrap_or_default();
    let mut s = s;
    if s.learn_until == 0 {
        s.learn_until = now_ms() + LEARN_MS;
    }
    *HIST.lock().unwrap() = Some(s);
}

fn save_hist(app: &AppHandle) {
    if !std::mem::take(&mut *DIRTY.lock().unwrap()) {
        return;
    }
    let json = {
        let mut g = HIST.lock().unwrap();
        let Some(s) = g.as_mut() else { return };
        if s.recs.len() > 20000 {
            s.recs.sort_by(|a, b| b.last.cmp(&a.last));
            s.recs.truncate(15000);
        }
        serde_json::to_string(&*s).unwrap_or_default()
    };
    if let Some(p) = hist_path(app) {
        let tmp = p.with_extension("json.tmp");
        if std::fs::write(&tmp, json).is_ok() {
            let _ = std::fs::rename(&tmp, &p);
        }
    }
}

pub fn history() -> (u64, Vec<Rec>) {
    let g = HIST.lock().unwrap();
    match g.as_ref() {
        Some(s) => {
            let mut v = s.recs.clone();
            v.sort_by(|a, b| b.last.cmp(&a.last));
            v.truncate(3000);
            (s.learn_until, v)
        }
        None => (0, Vec::new()),
    }
}

pub fn clear_history() {
    if let Some(s) = HIST.lock().unwrap().as_mut() {
        s.recs.clear();
        s.learn_until = now_ms() + LEARN_MS;
    }
    *DIRTY.lock().unwrap() = true;
}

fn alert(app: &AppHandle, title: &str, text: &str) {
    {
        // como mucho 5 avisos por minuto: lo importante no se pierde entre ruido
        let mut a = ALERTS.lock().unwrap();
        while a.front().map(|t| t.elapsed() > Duration::from_secs(60)).unwrap_or(false) {
            a.pop_front();
        }
        if a.len() >= 5 {
            return;
        }
        a.push_back(Instant::now());
    }
    crate::notices::push(app, "red", title, text, "vigilancia");
}

fn allowed(app: &AppHandle) -> (bool, Vec<String>) {
    let v: serde_json::Value = app
        .path()
        .app_data_dir()
        .ok()
        .and_then(|d| std::fs::read_to_string(d.join("watch.json")).ok())
        .and_then(|s| serde_json::from_str(&s).ok())
        .unwrap_or(serde_json::Value::Null);
    let on = v["netnew"].as_bool().unwrap_or(true);
    let list = v["allow"].as_array().map(|a| a.iter().filter_map(|x| x.as_str().map(|s| s.to_lowercase())).collect()).unwrap_or_default();
    (on, list)
}

fn record(app: &AppHandle, c: &Live, p: &ProcInfo) {
    let now = now_ms();
    let mut alerts: Vec<(String, String)> = Vec::new();
    {
        let mut g = HIST.lock().unwrap();
        let Some(s) = g.as_mut() else { return };
        let learning = now < s.learn_until;
        let same = |r: &Rec| r.key == c.key;
        let known_prog = s.recs.iter().any(same);
        let known_dest = s.recs.iter().any(|r| r.key == c.key && r.cc == c.cc && r.asn == c.asn);
        if let Some(r) = s.recs.iter_mut().find(|r| r.key == c.key && r.cc == c.cc && r.asn == c.asn && r.port == c.rp) {
            r.last = now;
            r.count += 1;
            r.ip = c.ra.clone();
        } else {
            s.recs.push(Rec { key: c.key.clone(), name: p.name.clone(), path: p.path.clone(), cc: c.cc.clone(), asn: c.asn, org: c.org.clone(), port: c.rp, ip: c.ra.clone(), first: now, last: now, count: 1 });
            if !learning {
                let dest = format!("{} · {}{}", if c.cc.is_empty() { "??".into() } else { c.cc.clone() }, if c.org.is_empty() { c.ra.clone() } else { c.org.clone() }, if c.asn > 0 { format!(" (AS{})", c.asn) } else { String::new() });
                let f = file_info(&p.path);
                let firma = match f.sig.as_str() {
                    "Valid" => format!("firmado por {}", f.signer),
                    "NotSigned" => "SIN FIRMA".into(),
                    "" => "firma: revisando".into(),
                    x => format!("firma {x}"),
                };
                if !known_prog {
                    alerts.push((format!("programa nuevo en la red: {}", p.name), format!("{dest} · puerto {} · {firma} · {}", c.rp, if p.path.is_empty() { "ruta no disponible".into() } else { p.path.clone() })));
                } else if !known_dest {
                    alerts.push((format!("destino nuevo para {}", p.name), format!("{dest} · puerto {} · {firma}", c.rp)));
                }
            }
        }
    }
    *DIRTY.lock().unwrap() = true;
    if !alerts.is_empty() {
        let (on, allow) = allowed(app);
        if on && !allow.contains(&p.path.to_lowercase()) {
            for (t, x) in alerts {
                alert(app, &t, &x);
            }
        }
    }
}

// ---------------------------------------------------------------- bucle

pub fn start(app: AppHandle) {
    std::thread::spawn(move || {
        let _ = GEO.set(load_geo(&app));
        let _ = ASN.set(load_asn(&app));
        load_hist(&app);
        file_worker();
        let mut tick: u64 = 0;
        loop {
            let conns = crate::shell::conns();
            let mut snap: Option<HashMap<u32, (u32, String)>> = None;
            let now = now_ms();
            let mut live = Vec::with_capacity(conns.len());
            let mut current: HashSet<(u32, u16, String, u16)> = HashSet::new();
            let mut fresh: Vec<(Live, ProcInfo)> = Vec::new();
            {
                let mut seen = SEEN_CONN.lock().unwrap();
                let seen = seen.get_or_insert_with(HashMap::new);
                for c in conns {
                    let Ok(ip) = c.ra.parse::<IpAddr>() else { continue };
                    if !is_public(&ip) {
                        continue;
                    }
                    let p = identify(c.pid, &mut snap);
                    let id = (c.pid, c.lp, c.ra.clone(), c.rp);
                    current.insert(id.clone());
                    let is_new = !seen.contains_key(&id);
                    let since = *seen.entry(id).or_insert(now);
                    let (asn_n, org) = asn(&ip);
                    let l = Live { pid: c.pid, key: key_of(&p), ra: c.ra, rp: c.rp, lp: c.lp, cc: country(&ip), asn: asn_n, org, since };
                    if is_new {
                        fresh.push((l.clone(), p));
                    }
                    live.push(l);
                }
                seen.retain(|k, _| current.contains(k));
            }
            *LIVE.lock().unwrap() = live;
            for (l, p) in fresh {
                record(&app, &l, &p);
            }
            // procesos que ya terminaron: se olvidan (el PID se puede reutilizar)
            if tick % 30 == 0 {
                let alive = snapshot();
                if let Some(m) = PROCS.lock().unwrap().as_mut() {
                    m.retain(|pid, p| alive.get(pid).map(|(_, n)| n.eq_ignore_ascii_case(&p.name) || p.name.starts_with("pid ")).unwrap_or(false));
                }
            }
            if tick % 60 == 0 {
                save_hist(&app);
            }
            tick += 1;
            std::thread::sleep(Duration::from_secs(1));
        }
    });
}

// ---------------------------------------------------------------- superficie expuesta

#[derive(Serialize)]
pub struct Exposed {
    pub proto: String,
    pub addr: String,
    pub port: u16,
    pub scope: String,
    pub pid: u32,
    pub name: String,
    pub path: String,
}

/// Puertos abiertos esperando conexiones (TCP en escucha y UDP), a qué interfaz están atados y quién los abrió.
pub fn exposure() -> Vec<Exposed> {
    let mut snap: Option<HashMap<u32, (u32, String)>> = None;
    let mut out = Vec::new();
    let mut add = |proto: &str, ip: IpAddr, port: u16, pid: u32| {
        let p = identify(pid, &mut snap);
        let scope = if ip.is_loopback() {
            "solo esta pc"
        } else if ip.is_unspecified() {
            "toda la red"
        } else {
            "una red"
        };
        out.push(Exposed { proto: proto.into(), addr: ip.to_string(), port, scope: scope.into(), pid, name: p.name, path: p.path });
    };
    for (ip, port, pid) in crate::shell::listeners() {
        add("tcp", ip, port, pid);
    }
    for (ip, port, pid) in crate::shell::udp_listeners() {
        add("udp", ip, port, pid);
    }
    out.sort_by(|a, b| (a.scope != "toda la red", a.port).cmp(&(b.scope != "toda la red", b.port)));
    out.dedup_by(|a, b| a.proto == b.proto && a.port == b.port && a.addr == b.addr && a.pid == b.pid);
    out
}
