//! Monitor de procesos: CPU, memoria, ruta y acciones (terminar, ubicar).
use serde::Serialize;
use std::collections::HashMap;
use std::sync::Mutex;
use std::time::Instant;
use windows::Win32::Foundation::{CloseHandle, FILETIME};
use windows::Win32::System::Diagnostics::ToolHelp::{CreateToolhelp32Snapshot, Process32FirstW, Process32NextW, PROCESSENTRY32W, TH32CS_SNAPPROCESS};
use windows::Win32::System::ProcessStatus::{K32GetProcessMemoryInfo, PROCESS_MEMORY_COUNTERS};
use windows::Win32::System::Threading::{GetProcessTimes, OpenProcess, TerminateProcess, PROCESS_QUERY_LIMITED_INFORMATION, PROCESS_TERMINATE};

#[derive(Serialize)]
pub struct Proc {
    pub pid: u32,
    pub ppid: u32,
    pub name: String,
    pub path: String,
    pub cpu: f32,
    pub mem: u64,
    pub threads: u32,
}

static PREV: Mutex<Option<(Instant, HashMap<u32, u64>)>> = Mutex::new(None);

fn ft(f: FILETIME) -> u64 {
    ((f.dwHighDateTime as u64) << 32) | f.dwLowDateTime as u64
}

/// Lista de procesos. El % de CPU se calcula contra la lectura anterior (la página lee cada 2 s).
pub fn list() -> Vec<Proc> {
    let mut out = Vec::new();
    let now = Instant::now();
    let mut times: HashMap<u32, u64> = HashMap::new();
    let ncpu = std::thread::available_parallelism().map(|n| n.get()).unwrap_or(1) as f64;
    let prev = PREV.lock().unwrap().take();
    unsafe {
        let Ok(snap) = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0) else { return out };
        let mut pe = PROCESSENTRY32W { dwSize: std::mem::size_of::<PROCESSENTRY32W>() as u32, ..Default::default() };
        let mut ok = Process32FirstW(snap, &mut pe).is_ok();
        while ok {
            let pid = pe.th32ProcessID;
            let len = pe.szExeFile.iter().position(|&c| c == 0).unwrap_or(pe.szExeFile.len());
            let name = String::from_utf16_lossy(&pe.szExeFile[..len]);
            let (mut cpu, mut mem) = (0f32, 0u64);
            if pid != 0 {
                if let Ok(h) = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid) {
                    let (mut c, mut e, mut k, mut u) = (FILETIME::default(), FILETIME::default(), FILETIME::default(), FILETIME::default());
                    if GetProcessTimes(h, &mut c, &mut e, &mut k, &mut u).is_ok() {
                        let total = ft(k) + ft(u);
                        times.insert(pid, total);
                        if let Some((t0, ref m)) = prev {
                            if let Some(before) = m.get(&pid) {
                                let wall = now.duration_since(t0).as_secs_f64() * 10_000_000.0;
                                if wall > 0.0 {
                                    cpu = ((total.saturating_sub(*before)) as f64 / wall / ncpu * 100.0) as f32;
                                }
                            }
                        }
                    }
                    let mut pmc = PROCESS_MEMORY_COUNTERS { cb: std::mem::size_of::<PROCESS_MEMORY_COUNTERS>() as u32, ..Default::default() };
                    if K32GetProcessMemoryInfo(h, &mut pmc, pmc.cb).as_bool() {
                        mem = pmc.WorkingSetSize as u64;
                    }
                    let _ = CloseHandle(h);
                }
            }
            let path = if pid > 4 { crate::shell::exe_of(pid) } else { String::new() };
            out.push(Proc { pid, ppid: pe.th32ParentProcessID, name, path, cpu: (cpu * 10.0).round() / 10.0, mem, threads: pe.cntThreads });
            ok = Process32NextW(snap, &mut pe).is_ok();
        }
        let _ = CloseHandle(snap);
    }
    *PREV.lock().unwrap() = Some((now, times));
    out
}

/// Procesos que nunca se terminan desde Apex: cerrarlos cuelga o reinicia Windows.
const PROTECTED: [&str; 12] = [
    "system", "smss.exe", "csrss.exe", "wininit.exe", "winlogon.exe", "services.exe", "lsass.exe", "svchost.exe", "dwm.exe", "fontdrvhost.exe",
    "registry", "memory compression",
];

pub fn kill(pid: u32, name: &str) -> Result<(), String> {
    if pid <= 4 || pid == std::process::id() || PROTECTED.contains(&name.to_ascii_lowercase().as_str()) {
        return Err("ese proceso es del sistema: terminarlo cuelga o reinicia windows".into());
    }
    unsafe {
        let h = OpenProcess(PROCESS_TERMINATE, false, pid).map_err(|_| "sin permiso para terminarlo (probá abrir apex como administrador)".to_string())?;
        let r = TerminateProcess(h, 1).map_err(|e| e.message().to_string());
        let _ = CloseHandle(h);
        r
    }
}

/// sha256 de un archivo (para buscarlo en virustotal), hasta 300 MB.
pub fn file_sha256(path: &str) -> Result<String, String> {
    let md = std::fs::metadata(path).map_err(|e| e.to_string())?;
    if md.len() > 300 * 1024 * 1024 {
        return Err("archivo demasiado grande".into());
    }
    let b = std::fs::read(path).map_err(|e| e.to_string())?;
    Ok(crate::update::sha256_hex(&b))
}
