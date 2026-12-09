//! Vigilancia en tiempo real (mientras Apex esté abierto, en cualquier modo):
//! - programas nuevos que se agregan al inicio de Windows
//! - puertos nuevos abiertos a la red
//! - USB y discos externos conectados (y si traen autorun o ejecutables en la raíz)
//! - programas sin firma digital que se conectan a internet
//! Todo es lectura local; las alertas van al centro de notificaciones.
use serde::Deserialize;
use std::collections::{HashMap, HashSet};
use std::path::PathBuf;
use std::time::Duration;
use tauri::{AppHandle, Manager};
use windows::core::HSTRING;
use windows::Win32::Storage::FileSystem::{GetDriveTypeW, GetLogicalDrives};

#[derive(Deserialize)]
#[serde(default)]
struct Cfg {
    startup: bool,
    ports: bool,
    usb: bool,
    unsigned: bool,
    allow: Vec<String>,
}

impl Default for Cfg {
    fn default() -> Self {
        Cfg { startup: true, ports: true, usb: true, unsigned: true, allow: Vec::new() }
    }
}

fn cfg(dir: &Option<PathBuf>) -> Cfg {
    dir.as_ref().and_then(|d| std::fs::read_to_string(d.join("watch.json")).ok()).and_then(|s| serde_json::from_str(&s).ok()).unwrap_or_default()
}

fn alert(app: &AppHandle, title: &str, text: &str) {
    crate::notices::push(app, "vigilancia", title, text, "vigilancia");
}

fn startup_entries() -> HashMap<String, String> {
    use winreg::enums::{HKEY_CURRENT_USER, HKEY_LOCAL_MACHINE, KEY_READ};
    use winreg::RegKey;
    let mut m = HashMap::new();
    let keys = [
        (HKEY_CURRENT_USER, r"Software\Microsoft\Windows\CurrentVersion\Run", "usuario"),
        (HKEY_LOCAL_MACHINE, r"SOFTWARE\Microsoft\Windows\CurrentVersion\Run", "equipo"),
        (HKEY_LOCAL_MACHINE, r"SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion\Run", "equipo 32 bits"),
        (HKEY_CURRENT_USER, r"Software\Microsoft\Windows\CurrentVersion\RunOnce", "una vez"),
    ];
    for (root, path, loc) in keys {
        if let Ok(k) = RegKey::predef(root).open_subkey_with_flags(path, KEY_READ) {
            for (name, val) in k.enum_values().flatten() {
                m.insert(format!("{loc}|{name}"), val.to_string());
            }
        }
    }
    for dir in [std::env::var("APPDATA").ok().map(|a| PathBuf::from(a).join(r"Microsoft\Windows\Start Menu\Programs\Startup")), std::env::var("PROGRAMDATA").ok().map(|a| PathBuf::from(a).join(r"Microsoft\Windows\Start Menu\Programs\StartUp"))].into_iter().flatten() {
        if let Ok(rd) = std::fs::read_dir(&dir) {
            for e in rd.flatten() {
                let n = e.file_name().to_string_lossy().to_string();
                if !n.eq_ignore_ascii_case("desktop.ini") {
                    m.insert(format!("carpeta inicio|{n}"), e.path().to_string_lossy().to_string());
                }
            }
        }
    }
    m
}

fn usb_note(letter: char) -> String {
    let root = PathBuf::from(format!("{letter}:\\"));
    let mut notes = Vec::new();
    if root.join("autorun.inf").exists() {
        notes.push("trae autorun.inf (no lo abras sin revisar)".to_string());
    }
    if let Ok(rd) = std::fs::read_dir(&root) {
        let exe = rd
            .flatten()
            .filter(|e| {
                let n = e.file_name().to_string_lossy().to_ascii_lowercase();
                [".exe", ".scr", ".bat", ".cmd", ".vbs", ".js", ".lnk", ".ps1"].iter().any(|x| n.ends_with(x))
            })
            .count();
        if exe > 0 {
            notes.push(format!("{exe} ejecutable(s) o acceso(s) directo(s) en la raíz"));
        }
    }
    if notes.is_empty() {
        "sin autorun ni ejecutables en la raíz".into()
    } else {
        notes.join(" · ")
    }
}

pub fn start(app: AppHandle) {
    std::thread::spawn(move || {
        let dir = app.path().app_data_dir().ok();
        let mut tick: u64 = 0;
        let mut drives = unsafe { GetLogicalDrives() };
        let mut ports: Option<HashSet<(u16, String)>> = None;
        let mut startup: Option<HashMap<String, String>> = None;
        let mut checked: HashSet<String> = HashSet::new();
        loop {
            let c = cfg(&dir);
            // USB: cada 5 s
            let now = unsafe { GetLogicalDrives() };
            if c.usb {
                for i in 0..26 {
                    let bit = 1u32 << i;
                    if now & bit != 0 && drives & bit == 0 {
                        let letter = (b'A' + i as u8) as char;
                        let kind = unsafe { GetDriveTypeW(&HSTRING::from(format!("{letter}:\\"))) };
                        if kind == 2 || kind == 3 {
                            let what = if kind == 2 { "usb / disco extraíble" } else { "disco" };
                            alert(&app, &format!("{what} conectado: {letter}:"), &usb_note(letter));
                        }
                    }
                }
            }
            drives = now;
            // puertos: cada 10 s
            if tick % 2 == 0 && c.ports {
                let cur: HashSet<(u16, String)> = crate::shell::listeners()
                    .into_iter()
                    .filter(|(ip, port, pid)| !ip.is_loopback() && !(*pid == std::process::id() && *port == crate::link::PORT))
                    .map(|(_, port, pid)| {
                        let exe = crate::shell::exe_of(pid);
                        let name = std::path::Path::new(&exe).file_name().map(|s| s.to_string_lossy().to_string()).unwrap_or_else(|| if pid == 4 { "System".into() } else { format!("pid {pid}") });
                        (port, name)
                    })
                    .collect();
                if let Some(prev) = &ports {
                    for (port, name) in cur.difference(prev).take(5) {
                        alert(&app, &format!("puerto {port} abierto a la red"), &format!("{name} empezó a aceptar conexiones de otros equipos"));
                    }
                }
                ports = Some(cur);
            }
            // inicio de windows: cada 30 s
            if tick % 6 == 0 && c.startup {
                let cur = startup_entries();
                if let Some(prev) = &startup {
                    for (k, v) in cur.iter().filter(|(k, v)| prev.get(*k) != Some(*v)).take(5) {
                        let (loc, name) = k.split_once('|').unwrap_or(("", k));
                        if name.eq_ignore_ascii_case("ApexDeck") {
                            continue;
                        }
                        alert(&app, &format!("programa nuevo al inicio de windows: {name}"), &format!("{loc} · {v}"));
                    }
                }
                startup = Some(cur);
            }
            // programas sin firma conectados a internet: cada 30 s, cada programa se revisa una sola vez
            if tick % 6 == 3 && c.unsigned {
                let mut fresh: HashMap<String, String> = HashMap::new();
                for cn in crate::shell::conns() {
                    if cn.path.is_empty() || checked.contains(&cn.path) || c.allow.iter().any(|a| a.eq_ignore_ascii_case(&cn.path)) {
                        continue;
                    }
                    fresh.entry(cn.path.clone()).or_insert(cn.ra.clone());
                }
                if !fresh.is_empty() {
                    let list: Vec<String> = fresh.keys().take(25).cloned().collect();
                    if let Ok(out) = crate::ps::run("sigs", &[list.join("|")]) {
                        if let Ok(v) = serde_json::from_str::<serde_json::Value>(&out) {
                            for p in &list {
                                checked.insert(p.clone());
                                let st = v[p.as_str()]["status"].as_str().unwrap_or("");
                                if st == "NotSigned" || st == "HashMismatch" || st == "NotTrusted" {
                                    let name = std::path::Path::new(p).file_name().map(|s| s.to_string_lossy().to_string()).unwrap_or_default();
                                    let why = if st == "NotSigned" { "sin firma digital" } else { "firma inválida" };
                                    alert(&app, &format!("{name} ({why}) se conectó a internet"), &format!("{} → {}", p, fresh.get(p).cloned().unwrap_or_default()));
                                }
                            }
                        }
                    }
                }
            }
            tick += 1;
            std::thread::sleep(Duration::from_secs(5));
        }
    });
}
