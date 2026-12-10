//! Vincular el celular (Apex Shell) con la PC.
//!
//! Apex Deck escucha en la red local (puerto 47321, solo redes privadas por la regla del firewall).
//! El celular se vincula escaneando un QR que lleva una clave de 32 bytes al azar. Cada pedido y cada
//! respuesta van cifrados con AES-256-GCM con esa clave, con hora (±2 min) y número único: alguien en
//! la misma wifi sin la clave no puede leer ni mandar nada, ni repetir un pedido grabado.

use aes_gcm::aead::{Aead, KeyInit, OsRng, Payload};
use aes_gcm::{AeadCore, Aes256Gcm, Key, Nonce};
use base64::Engine;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::collections::VecDeque;
use std::io::{Read, Write};
use std::net::{TcpListener, TcpStream, UdpSocket};
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Mutex;
use std::time::Duration;
use tauri::{AppHandle, Emitter, Manager};

pub const PORT: u16 = 47321;
const AAD: &[u8] = b"apexdeck1";
const MAX_BODY: usize = 16 * 1024 * 1024;

#[derive(Serialize, Deserialize, Default, Clone)]
struct Cfg {
    enabled: bool,
    key: String,
    #[serde(default)]
    last_seen: u64,
    #[serde(default)]
    device: String,
}

#[derive(Serialize, Clone)]
pub struct Status {
    pub enabled: bool,
    pub ip: String,
    pub port: u16,
    pub qr: String,
    pub device: String,
    pub last_seen: u64,
    pub running: bool,
}

static RUNNING: AtomicBool = AtomicBool::new(false);
static ACTIVE_CONNS: std::sync::atomic::AtomicUsize = std::sync::atomic::AtomicUsize::new(0);

/// Solo se atienden equipos de la red local (10.x, 172.16-31.x, 192.168.x, link-local).
fn is_lan(ip: std::net::IpAddr) -> bool {
    match ip {
        std::net::IpAddr::V4(v) => v.is_private() || v.is_link_local(),
        std::net::IpAddr::V6(v) => v.to_ipv4_mapped().map(|m| m.is_private() || m.is_link_local()).unwrap_or(false) || (v.segments()[0] & 0xfe00) == 0xfc00,
    }
}
static SEEN: Mutex<VecDeque<[u8; 12]>> = Mutex::new(VecDeque::new());
static INBOX: Mutex<Vec<Value>> = Mutex::new(Vec::new());

fn now_ms() -> u64 {
    std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_millis() as u64).unwrap_or(0)
}

fn cfg_path(app: &AppHandle) -> Option<PathBuf> {
    app.path().app_data_dir().ok().map(|d| d.join("link.json"))
}

fn load(app: &AppHandle) -> Cfg {
    cfg_path(app).and_then(|p| std::fs::read_to_string(p).ok()).and_then(|s| serde_json::from_str(&s).ok()).unwrap_or_default()
}

fn save(app: &AppHandle, c: &Cfg) {
    if let Some(p) = cfg_path(app) {
        if let Some(d) = p.parent() {
            let _ = std::fs::create_dir_all(d);
        }
        let _ = std::fs::write(p, serde_json::to_string(c).unwrap_or_default());
    }
}

fn b64u() -> base64::engine::GeneralPurpose {
    base64::engine::general_purpose::URL_SAFE_NO_PAD
}

fn new_key() -> String {
    b64u().encode(Aes256Gcm::generate_key(OsRng))
}

/// IP de esta PC en la red local (no manda nada: solo pregunta qué interfaz usaría).
pub fn local_ip() -> String {
    UdpSocket::bind("0.0.0.0:0")
        .and_then(|s| {
            s.connect("8.8.8.8:80")?;
            s.local_addr()
        })
        .map(|a| a.ip().to_string())
        .unwrap_or_else(|_| "127.0.0.1".into())
}

fn pc_name() -> String {
    std::env::var("COMPUTERNAME").unwrap_or_else(|_| "pc".into())
}

pub fn status(app: &AppHandle) -> Status {
    let c = load(app);
    let ip = local_ip();
    let qr = if c.enabled && !c.key.is_empty() {
        format!("apexdeck://pair?h={ip}&p={PORT}&k={}&n={}", c.key, pc_name().replace(|ch: char| !ch.is_ascii_alphanumeric() && ch != '-', ""))
    } else {
        String::new()
    };
    Status { enabled: c.enabled, ip, port: PORT, qr, device: c.device, last_seen: c.last_seen, running: RUNNING.load(Ordering::Relaxed) }
}

/// Activa la vinculación: crea la clave si hace falta, abre el puerto en el firewall (pide permiso una vez) y escucha.
pub fn enable(app: &AppHandle, on: bool) -> Result<Status, String> {
    let mut c = load(app);
    c.enabled = on;
    if on && c.key.is_empty() {
        c.key = new_key();
    }
    save(app, &c);
    if on {
        let _ = crate::ps::run("linkfw", &[]);
        start(app.clone());
    }
    Ok(status(app))
}

/// Clave nueva: el celular vinculado deja de funcionar hasta que escanee el QR otra vez.
pub fn reset(app: &AppHandle) -> Status {
    let mut c = load(app);
    c.key = new_key();
    c.device = String::new();
    c.last_seen = 0;
    save(app, &c);
    status(app)
}

/// Algo para mandar al celular (link o texto): lo recoge la próxima vez que pregunte.
pub fn send_to_phone(kind: &str, value: &str) {
    let mut q = INBOX.lock().unwrap();
    q.push(json!({ "kind": kind, "value": value.chars().take(8000).collect::<String>(), "at": now_ms() }));
    if q.len() > 50 {
        q.remove(0);
    }
}

fn cipher(key_b64: &str) -> Option<Aes256Gcm> {
    let k = b64u().decode(key_b64).ok()?;
    (k.len() == 32).then(|| Aes256Gcm::new(Key::<Aes256Gcm>::from_slice(&k)))
}

fn seal(c: &Aes256Gcm, v: &Value) -> String {
    let nonce = Aes256Gcm::generate_nonce(&mut OsRng);
    let ct = c.encrypt(&nonce, Payload { msg: v.to_string().as_bytes(), aad: AAD }).unwrap_or_default();
    let mut out = nonce.to_vec();
    out.extend(ct);
    base64::engine::general_purpose::STANDARD.encode(out)
}

fn open(c: &Aes256Gcm, body: &str) -> Result<Value, &'static str> {
    let raw = base64::engine::general_purpose::STANDARD.decode(body.trim()).map_err(|_| "formato")?;
    if raw.len() < 12 + 16 {
        return Err("formato");
    }
    let (n, ct) = raw.split_at(12);
    let pt = c.decrypt(Nonce::from_slice(n), Payload { msg: ct, aad: AAD }).map_err(|_| "clave")?;
    let mut nn = [0u8; 12];
    nn.copy_from_slice(n);
    {
        let mut seen = SEEN.lock().unwrap();
        if seen.contains(&nn) {
            return Err("repetido");
        }
        seen.push_back(nn);
        if seen.len() > 2048 {
            seen.pop_front();
        }
    }
    let v: Value = serde_json::from_slice(&pt).map_err(|_| "formato")?;
    let t = v["t"].as_u64().unwrap_or(0);
    if now_ms().abs_diff(t) > 120_000 {
        return Err("hora");
    }
    Ok(v)
}

fn respond(s: &mut TcpStream, code: &str, body: &str) {
    let _ = write!(s, "HTTP/1.1 {code}\r\nContent-Type: text/plain\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}", body.len());
    let _ = s.flush();
}

fn read_request(s: &mut TcpStream) -> Option<String> {
    let mut buf = Vec::new();
    let mut chunk = [0u8; 8192];
    let head_end;
    loop {
        let n = s.read(&mut chunk).ok()?;
        if n == 0 {
            return None;
        }
        buf.extend_from_slice(&chunk[..n]);
        if let Some(i) = buf.windows(4).position(|w| w == b"\r\n\r\n") {
            head_end = i + 4;
            break;
        }
        if buf.len() > 16384 {
            return None;
        }
    }
    let head = String::from_utf8_lossy(&buf[..head_end]).to_string();
    if !head.starts_with("POST /apex ") {
        return None;
    }
    // un navegador siempre manda Origin o Referer: la app del celular nunca. Se corta sin responder.
    let lower = head.to_ascii_lowercase();
    if lower.contains("\r\norigin:") || lower.contains("\r\nreferer:") || lower.contains("\r\nsec-fetch-") {
        return None;
    }
    let len: usize = head
        .lines()
        .find_map(|l| l.to_ascii_lowercase().strip_prefix("content-length:").map(|v| v.trim().parse().unwrap_or(0)))
        .unwrap_or(0);
    if len > MAX_BODY {
        return None;
    }
    let mut body = buf[head_end..].to_vec();
    while body.len() < len {
        let n = s.read(&mut chunk).ok()?;
        if n == 0 {
            break;
        }
        body.extend_from_slice(&chunk[..n]);
    }
    body.truncate(len);
    String::from_utf8(body).ok()
}

fn store_json(app: &AppHandle, key: &str) -> Value {
    app.path()
        .app_data_dir()
        .ok()
        .and_then(|d| std::fs::read_to_string(d.join(format!("{key}.json"))).ok())
        .and_then(|s| serde_json::from_str(&s).ok())
        .unwrap_or(Value::Null)
}

fn safe_name(n: &str) -> String {
    let s: String = n.chars().filter(|c| c.is_alphanumeric() || " ._-()".contains(*c)).take(120).collect();
    let s = s.trim().trim_start_matches('.').to_string();
    if s.is_empty() {
        "archivo".into()
    } else {
        s
    }
}

fn handle(app: &AppHandle, v: &Value) -> Result<Value, String> {
    let a = &v["a"];
    let from = v["d"].as_str().unwrap_or("celular").chars().take(40).collect::<String>();
    match v["c"].as_str().unwrap_or("") {
        "hello" => Ok(json!({ "name": pc_name(), "version": app.package_info().version.to_string(), "shell": crate::shell::active() })),
        "status" => {
            let sites = store_json(app, "sites");
            let st = store_json(app, "monstate");
            let list: Vec<Value> = sites
                .as_array()
                .cloned()
                .unwrap_or_default()
                .iter()
                .map(|s| {
                    let u = s["url"].as_str().unwrap_or("");
                    json!({ "name": s["name"], "url": u, "up": st[u]["up"], "ms": st[u]["ms"], "cert": st[u]["cert"] })
                })
                .collect();
            let notices: Vec<Value> = crate::notices::list().into_iter().take(15).map(|n| json!({ "app": n.app, "title": n.title, "text": n.text, "at": n.at })).collect();
            let sys = crate::shell::sys();
            Ok(json!({ "pc": pc_name(), "shield": store_json(app, "shieldsum"), "sites": list, "notices": notices,
                "battery": sys.battery, "ac": sys.ac, "online": sys.online }))
        }
        "open" => {
            let url = a["url"].as_str().unwrap_or("");
            if !(url.starts_with("https://") || url.starts_with("http://")) || url.len() > 4000 {
                return Err("solo links http o https".into());
            }
            crate::shell::shell_open(url, "")?;
            crate::notices::push(app, &from, "link abierto desde el celular", url, "celular");
            Ok(json!(true))
        }
        "clip_set" => {
            let t = a["text"].as_str().unwrap_or("");
            crate::ps::run("clipset", &[t.chars().take(100_000).collect()])?;
            crate::notices::push(app, &from, "texto copiado al portapapeles", &t.chars().take(200).collect::<String>(), "celular");
            Ok(json!(true))
        }
        "clip_get" => {
            let r = crate::ps::run("clipget", &[])?;
            Ok(serde_json::from_str::<Value>(&r).unwrap_or(json!(r)))
        }
        "notify" => {
            crate::notices::push(app, &from, a["title"].as_str().unwrap_or("mensaje del celular"), a["text"].as_str().unwrap_or(""), "celular");
            Ok(json!(true))
        }
        "lock" => crate::shell::power("lock").map(|_| json!(true)),
        "file" => {
            let name = safe_name(a["name"].as_str().unwrap_or("archivo"));
            let data = base64::engine::general_purpose::STANDARD.decode(a["b64"].as_str().unwrap_or("")).map_err(|_| "archivo dañado".to_string())?;
            let dir = std::env::var("USERPROFILE").map(PathBuf::from).unwrap_or_default().join("Downloads").join("Desde el celular");
            std::fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
            let mut p = dir.join(&name);
            let mut i = 1;
            while p.exists() {
                p = dir.join(format!("({i}) {name}"));
                i += 1;
            }
            std::fs::write(&p, data).map_err(|e| e.to_string())?;
            crate::notices::push(app, &from, "archivo recibido del celular", &p.to_string_lossy(), "celular");
            Ok(json!(p.to_string_lossy()))
        }
        "inbox" => Ok(json!(std::mem::take(&mut *INBOX.lock().unwrap()))),
        other => Err(format!("pedido desconocido: {other}")),
    }
}

fn serve(app: AppHandle, mut s: TcpStream) {
    let _ = s.set_read_timeout(Some(Duration::from_secs(20)));
    let _ = s.set_write_timeout(Some(Duration::from_secs(20)));
    let Some(body) = read_request(&mut s) else {
        respond(&mut s, "400 Bad Request", "");
        return;
    };
    let mut c = load(&app);
    let Some(ciph) = (c.enabled).then(|| cipher(&c.key)).flatten() else {
        respond(&mut s, "403 Forbidden", "");
        return;
    };
    match open(&ciph, &body) {
        Err(e) => respond(&mut s, "403 Forbidden", e),
        Ok(v) => {
            let r = match handle(&app, &v) {
                Ok(x) => json!({ "ok": true, "r": x }),
                Err(e) => json!({ "ok": false, "e": e }),
            };
            c.last_seen = now_ms();
            if let Some(d) = v["d"].as_str() {
                c.device = d.chars().take(40).collect();
            }
            save(&app, &c);
            let _ = app.emit("link-seen", c.last_seen);
            respond(&mut s, "200 OK", &seal(&ciph, &r));
        }
    }
}

/// Escucha en la red local (una sola vez por sesión de Apex).
pub fn start(app: AppHandle) {
    if !load(&app).enabled || RUNNING.swap(true, Ordering::Relaxed) {
        return;
    }
    std::thread::spawn(move || {
        let Ok(l) = TcpListener::bind(("0.0.0.0", PORT)) else {
            RUNNING.store(false, Ordering::Relaxed);
            crate::notices::push(&app, "apex deck", "no se pudo activar la vinculación", &format!("el puerto {PORT} está ocupado"), "apex");
            return;
        };
        for s in l.incoming().flatten() {
            // fuera de la red local, desactivado o demasiadas conexiones a la vez: se corta sin responder
            let lan = s.peer_addr().map(|p| is_lan(p.ip())).unwrap_or(false);
            if !lan || !load(&app).enabled || ACTIVE_CONNS.load(Ordering::Relaxed) >= 6 {
                let _ = s.shutdown(std::net::Shutdown::Both);
                continue;
            }
            ACTIVE_CONNS.fetch_add(1, Ordering::Relaxed);
            let a = app.clone();
            std::thread::spawn(move || {
                serve(a, s);
                ACTIVE_CONNS.fetch_sub(1, Ordering::Relaxed);
            });
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn roundtrip() {
        let k = new_key();
        let c = cipher(&k).unwrap();
        let v = json!({ "t": now_ms(), "c": "hello" });
        let sealed = seal(&c, &v);
        assert_eq!(open(&c, &sealed).unwrap()["c"], "hello");
        assert!(open(&c, &sealed).is_err(), "repetido");
    }
}
