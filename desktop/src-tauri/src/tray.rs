//! Bandeja del sistema propia (solo en modo interfaz).
//!
//! Las apps ponen su ícono de bandeja con Shell_NotifyIcon, que busca la ventana "Shell_TrayWnd"
//! (la barra del Explorador) y le manda los datos con WM_COPYDATA. Sin el Explorador nadie los recibe:
//! acá creamos esa ventana, guardamos los íconos, se los pasamos a la barra de Apex y devolvemos
//! los clics a cada app como lo haría el Explorador. Los globos de aviso van al centro de notificaciones.
#![allow(non_snake_case)]

use crate::shell::{hicon_rgba_pub, Icon};
use serde::Serialize;
use std::ffi::c_void;
use std::sync::atomic::{AtomicIsize, Ordering};
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};
use tauri::{AppHandle, Emitter};
use windows::core::{w, PCWSTR};
use windows::Win32::Foundation::{HWND, LPARAM, LRESULT, POINT, WPARAM};
use windows::Win32::System::DataExchange::COPYDATASTRUCT;
use windows::Win32::System::LibraryLoader::GetModuleHandleW;
use windows::Win32::UI::WindowsAndMessaging::{
    AllowSetForegroundWindow, CreateWindowExW, GetCursorPos, DefWindowProcW, DispatchMessageW, GetMessageW, GetWindowThreadProcessId, IsWindow,
    PostMessageW, PostQuitMessage, RegisterClassExW, SendMessageTimeoutW, SetWindowPos, HWND_TOPMOST, SMTO_ABORTIFHUNG, SWP_NOACTIVATE, SWP_NOMOVE, SWP_NOSIZE, RegisterWindowMessageW, TranslateMessage, HICON, HWND_BROADCAST, MSG,
    WM_CLOSE, WM_CONTEXTMENU, WM_COPYDATA, WM_DESTROY, WM_LBUTTONDBLCLK, WM_LBUTTONDOWN, WM_LBUTTONUP, WM_RBUTTONDOWN, WM_RBUTTONUP,
    WNDCLASSEXW, WS_CHILD, WS_EX_TOOLWINDOW, WS_EX_TOPMOST, WS_POPUP,
};

const NIM_ADD: u32 = 0;
const NIM_MODIFY: u32 = 1;
const NIM_DELETE: u32 = 2;
const NIM_SETVERSION: u32 = 4;
const NIF_MESSAGE: u32 = 0x1;
const NIF_ICON: u32 = 0x2;
const NIF_TIP: u32 = 0x4;
const NIF_STATE: u32 = 0x8;
const NIF_INFO: u32 = 0x10;
const NIF_GUID: u32 = 0x20;
const NIS_HIDDEN: u32 = 0x1;
const NIN_SELECT: u32 = 0x400;
const SIGNATURE: u32 = 0x3475_3423;

struct TrayIcon {
    hwnd: isize,
    uid: u32,
    guid: Option<[u8; 16]>,
    callback: u32,
    version: u32,
    hicon: isize,
    tip: String,
    hidden: bool,
    icon: Option<Icon>,
    order: u64,
}

#[derive(Serialize, Clone)]
pub struct TrayItem {
    pub key: String,
    pub tip: String,
    pub icon: Option<Icon>,
}

#[derive(Serialize, Clone)]
pub struct Balloon {
    pub app: String,
    pub title: String,
    pub text: String,
}

static ICONS: Mutex<Vec<TrayIcon>> = Mutex::new(Vec::new());
static APP: OnceLock<AppHandle> = OnceLock::new();
static TRAY_HWND: AtomicIsize = AtomicIsize::new(0);
static ORDER: Mutex<u64> = Mutex::new(0);
static LAST_EMIT: Mutex<Option<Instant>> = Mutex::new(None);

fn key_of(t: &TrayIcon) -> String {
    match t.guid {
        Some(g) => g.iter().map(|b| format!("{b:02x}")).collect(),
        None => format!("{}-{}", t.hwnd, t.uid),
    }
}

fn read_u32(b: &[u8], off: usize) -> Option<u32> {
    b.get(off..off + 4).map(|s| u32::from_le_bytes([s[0], s[1], s[2], s[3]]))
}

fn read_wstr(b: &[u8], off: usize, chars: usize) -> String {
    let Some(s) = b.get(off..(off + chars * 2).min(b.len())) else { return String::new() };
    let v: Vec<u16> = s.chunks_exact(2).map(|c| u16::from_le_bytes([c[0], c[1]])).take_while(|&c| c != 0).collect();
    String::from_utf16_lossy(&v)
}

/// Avisa a la barra (a lo sumo ~5 veces por segundo: hay apps que animan su ícono).
fn emit() {
    let Some(app) = APP.get() else { return };
    {
        let mut last = LAST_EMIT.lock().unwrap();
        if let Some(t) = *last {
            if t.elapsed() < Duration::from_millis(200) {
                let app = app.clone();
                std::thread::spawn(move || {
                    std::thread::sleep(Duration::from_millis(220));
                    let _ = app.emit("tray", items());
                });
                return;
            }
        }
        *last = Some(Instant::now());
    }
    let _ = app.emit("tray", items());
}

pub fn items() -> Vec<TrayItem> {
    let g = ICONS.lock().unwrap();
    let mut v: Vec<&TrayIcon> = g.iter().filter(|t| !t.hidden && t.hicon != 0).collect();
    v.sort_by_key(|t| t.order);
    v.into_iter().map(|t| TrayItem { key: key_of(t), tip: t.tip.clone(), icon: t.icon.clone() }).collect()
}

/// Procesa un mensaje de Shell_NotifyIcon. Devuelve true si se aplicó.
fn handle(data: &[u8]) -> bool {
    if read_u32(data, 0) != Some(SIGNATURE) {
        return false;
    }
    let Some(msg) = read_u32(data, 4) else { return false };
    let n = &data[8.min(data.len())..];
    let (Some(cb), Some(hwnd), Some(uid), Some(flags)) = (read_u32(n, 0), read_u32(n, 4), read_u32(n, 8), read_u32(n, 12)) else { return false };
    // estructura vieja (antes de Windows 2000): tooltip de 64 caracteres y nada más
    let v1 = cb <= 152;
    let callback = read_u32(n, 16).unwrap_or(0);
    let hicon = read_u32(n, 20).unwrap_or(0) as i32 as isize;
    let tip = read_wstr(n, 24, if v1 { 64 } else { 128 });
    let (state, state_mask) = if v1 { (0, 0) } else { (read_u32(n, 280).unwrap_or(0), read_u32(n, 284).unwrap_or(0)) };
    let info = if v1 { String::new() } else { read_wstr(n, 288, 256) };
    let version = if v1 { 0 } else { read_u32(n, 800).unwrap_or(0) };
    let info_title = if v1 { String::new() } else { read_wstr(n, 804, 64) };
    let guid: Option<[u8; 16]> = if !v1 && flags & NIF_GUID != 0 { n.get(936..952).map(|s| s.try_into().unwrap()) } else { None };
    let hwnd = hwnd as i32 as isize;

    let mut changed = false;
    let mut balloon: Option<Balloon> = None;
    {
        let mut g = ICONS.lock().unwrap();
        let pos = g.iter().position(|t| match (guid, t.guid) {
            (Some(a), Some(b)) => a == b,
            _ => t.hwnd == hwnd && t.uid == uid,
        });
        match msg {
            NIM_ADD | NIM_MODIFY => {
                let idx = match pos {
                    Some(i) => i,
                    None => {
                        if msg == NIM_MODIFY {
                            return false;
                        }
                        let mut o = ORDER.lock().unwrap();
                        *o += 1;
                        g.push(TrayIcon { hwnd, uid, guid, callback: 0, version: 0, hicon: 0, tip: String::new(), hidden: false, icon: None, order: *o });
                        g.len() - 1
                    }
                };
                let t = &mut g[idx];
                if flags & NIF_MESSAGE != 0 {
                    t.callback = callback;
                }
                if flags & NIF_ICON != 0 && hicon != t.hicon {
                    t.hicon = hicon;
                    t.icon = if hicon != 0 { unsafe { hicon_rgba_pub(HICON(hicon as *mut c_void)) } } else { None };
                }
                if flags & NIF_TIP != 0 {
                    t.tip = tip.clone();
                }
                if flags & NIF_STATE != 0 && state_mask & NIS_HIDDEN != 0 {
                    t.hidden = state & NIS_HIDDEN != 0;
                }
                if flags & NIF_INFO != 0 && !info.trim().is_empty() {
                    let app = if t.tip.is_empty() { "aviso".to_string() } else { t.tip.lines().next().unwrap_or("").to_string() };
                    balloon = Some(Balloon { app, title: info_title.clone(), text: info.clone() });
                }
                changed = true;
            }
            NIM_DELETE => {
                if let Some(i) = pos {
                    g.remove(i);
                    changed = true;
                }
            }
            NIM_SETVERSION => {
                if let Some(i) = pos {
                    g[i].version = version;
                }
            }
            _ => return pos.is_some(),
        }
    }
    if changed {
        emit();
    }
    if let (Some(b), Some(app)) = (balloon, APP.get()) {
        crate::notices::push(app, &b.app, &b.title, &b.text, "bandeja");
    }
    true
}

unsafe extern "system" fn wndproc(hwnd: HWND, msg: u32, w: WPARAM, l: LPARAM) -> LRESULT {
    match msg {
        WM_COPYDATA => {
            let cds = l.0 as *const COPYDATASTRUCT;
            if cds.is_null() {
                return LRESULT(0);
            }
            let cds = &*cds;
            // 1 = ícono de bandeja; 0 = barra de apps (SHAppBarMessage); 3 = posición de un ícono
            // con el Explorador escondido detrás, todo se le reenvía: así siguen andando sus
            // notificaciones y las barras de otras apps (SHAppBarMessage), incluida la de Apex
            let mut fwd: usize = 0;
            if let Some(exp) = crate::explorer::explorer_tray() {
                let _ = SendMessageTimeoutW(HWND(exp as *mut c_void), WM_COPYDATA, w, l, SMTO_ABORTIFHUNG, 3000, Some(&mut fwd));
            }
            if cds.dwData == 1 && !cds.lpData.is_null() && cds.cbData >= 24 {
                let data = std::slice::from_raw_parts(cds.lpData as *const u8, cds.cbData as usize);
                return LRESULT(handle(data) as isize);
            }
            LRESULT(fwd as isize)
        }
        WM_DESTROY => {
            PostQuitMessage(0);
            LRESULT(0)
        }
        _ => DefWindowProcW(hwnd, msg, w, l),
    }
}

unsafe extern "system" fn defproc(hwnd: HWND, msg: u32, w: WPARAM, l: LPARAM) -> LRESULT {
    DefWindowProcW(hwnd, msg, w, l)
}

/// Crea la ventana "Shell_TrayWnd" en un hilo propio y les pide a las apps que vuelvan a poner sus íconos.
pub fn start(app: &AppHandle) {
    let _ = APP.set(app.clone());
    std::thread::spawn(|| unsafe {
        let Ok(module) = GetModuleHandleW(None) else { return };
        let hinst = windows::Win32::Foundation::HINSTANCE(module.0);
        let wc = WNDCLASSEXW {
            cbSize: std::mem::size_of::<WNDCLASSEXW>() as u32,
            lpfnWndProc: Some(wndproc),
            hInstance: hinst,
            lpszClassName: w!("Shell_TrayWnd"),
            ..Default::default()
        };
        RegisterClassExW(&wc);
        let wc2 = WNDCLASSEXW {
            cbSize: std::mem::size_of::<WNDCLASSEXW>() as u32,
            lpfnWndProc: Some(defproc),
            hInstance: hinst,
            lpszClassName: w!("TrayNotifyWnd"),
            ..Default::default()
        };
        RegisterClassExW(&wc2);
        let Ok(tray) = CreateWindowExW(WS_EX_TOOLWINDOW | WS_EX_TOPMOST, w!("Shell_TrayWnd"), PCWSTR::null(), WS_POPUP, 0, 0, 0, 0, None, None, Some(hinst), None)
        else {
            return;
        };
        let _ = CreateWindowExW(Default::default(), w!("TrayNotifyWnd"), PCWSTR::null(), WS_CHILD, 0, 0, 0, 0, Some(tray), None, Some(hinst), None);
        TRAY_HWND.store(tray.0 as isize, Ordering::Relaxed);
        // "la barra de tareas se creó": las apps que ya estaban abiertas vuelven a mandar su ícono
        let created = RegisterWindowMessageW(w!("TaskbarCreated"));
        let _ = PostMessageW(Some(HWND_BROADCAST), created, WPARAM(0), LPARAM(0));
        let mut msg = MSG::default();
        while GetMessageW(&mut msg, None, 0, 0).as_bool() {
            let _ = TranslateMessage(&msg);
            DispatchMessageW(&msg);
        }
        TRAY_HWND.store(0, Ordering::Relaxed);
    });
    // limpieza: íconos de apps que se cerraron sin avisar
    std::thread::spawn(|| loop {
        std::thread::sleep(Duration::from_secs(5));
        let before = ICONS.lock().unwrap().len();
        ICONS.lock().unwrap().retain(|t| unsafe { IsWindow(Some(HWND(t.hwnd as *mut c_void))).as_bool() });
        if ICONS.lock().unwrap().len() != before {
            emit();
        }
    });
}

/// La nuestra tiene que ser la primera "Shell_TrayWnd" que encuentran las apps (va arriba de todo).
pub fn keep_first() {
    let h = TRAY_HWND.load(Ordering::Relaxed);
    if h != 0 {
        unsafe {
            let _ = SetWindowPos(HWND(h as *mut c_void), Some(HWND_TOPMOST), 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE);
        }
    }
}

/// Antes de devolverle el control al Explorador hay que cerrar nuestra "Shell_TrayWnd":
/// si la encuentra, el Explorador cree que ya hay barra y no crea la suya.
pub fn stop() {
    let h = TRAY_HWND.load(Ordering::Relaxed);
    if h == 0 {
        return;
    }
    unsafe {
        let _ = PostMessageW(Some(HWND(h as *mut c_void)), WM_CLOSE, WPARAM(0), LPARAM(0));
    }
    for _ in 0..40 {
        if TRAY_HWND.load(Ordering::Relaxed) == 0 {
            break;
        }
        std::thread::sleep(Duration::from_millis(25));
    }
    if crate::explorer::overlay() {
        unsafe {
            let created = RegisterWindowMessageW(w!("TaskbarCreated"));
            let _ = PostMessageW(Some(HWND_BROADCAST), created, WPARAM(0), LPARAM(0));
        }
    }
}

fn mk(lo: u32, hi: u32) -> u32 {
    (lo & 0xffff) | ((hi & 0xffff) << 16)
}

/// Clic en un ícono de la barra de Apex → el mismo mensaje que le mandaría el Explorador a la app.
pub fn click(key: &str, button: &str) -> Result<(), String> {
    // la app ubica su menú donde está el mouse
    let mut pt = POINT::default();
    unsafe {
        let _ = GetCursorPos(&mut pt);
    }
    let (x, y) = (pt.x, pt.y);
    let (hwnd, uid, callback, version) = {
        let g = ICONS.lock().unwrap();
        let t = g.iter().find(|t| key_of(t) == key).ok_or("el ícono ya no está")?;
        (t.hwnd, t.uid, t.callback, t.version)
    };
    if callback == 0 {
        return Err("esta app no recibe clics en su ícono".into());
    }
    let hw = HWND(hwnd as *mut c_void);
    unsafe {
        let mut pid = 0u32;
        GetWindowThreadProcessId(hw, Some(&mut pid));
        // le damos permiso a la app para traer su ventana o su menú al frente
        let _ = AllowSetForegroundWindow(pid);
    }
    let msgs: &[u32] = match (button, version >= 4) {
        ("right", true) => &[WM_RBUTTONDOWN, WM_RBUTTONUP, WM_CONTEXTMENU],
        ("right", false) => &[WM_RBUTTONDOWN, WM_RBUTTONUP],
        ("double", _) => &[WM_LBUTTONDBLCLK, WM_LBUTTONUP],
        (_, true) => &[WM_LBUTTONDOWN, WM_LBUTTONUP, NIN_SELECT],
        (_, false) => &[WM_LBUTTONDOWN, WM_LBUTTONUP],
    };
    for &m in msgs {
        let (wp, lp) = if version >= 4 { (mk(x as u32, y as u32) as usize, mk(m, uid) as isize) } else { (uid as usize, m as isize) };
        unsafe {
            let _ = PostMessageW(Some(hw), callback, WPARAM(wp), LPARAM(lp));
        }
    }
    Ok(())
}
