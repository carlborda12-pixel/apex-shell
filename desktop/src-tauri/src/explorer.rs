//! Modo interfaz con el Explorador escondido en segundo plano (como RetroBar).
//!
//! Sin el Explorador, Windows no muestra las ventanas de las apps modernas (Seguridad de Windows,
//! Configuración, Tienda, Xbox…), ni las notificaciones modernas, ni algunas asociaciones de links.
//! Por eso el Explorador sigue corriendo, pero se esconden su barra de tareas y su escritorio, y Apex
//! dibuja los suyos encima. La barra de Apex se registra como "barra de aplicación" (AppBar) para que
//! Windows le reserve el lugar y las ventanas maximizadas no la tapen.
#![allow(non_snake_case)]

use std::ffi::c_void;
use std::sync::atomic::{AtomicBool, AtomicIsize, Ordering};
use std::sync::Mutex;
use std::time::Duration;
use windows::core::BOOL;
use windows::Win32::Foundation::{HWND, LPARAM, RECT};
use windows::Win32::UI::Shell::{SHAppBarMessage, ABE_TOP, ABM_GETSTATE, ABM_NEW, ABM_QUERYPOS, ABM_REMOVE, ABM_SETPOS, ABM_SETSTATE, APPBARDATA};
use windows::Win32::UI::WindowsAndMessaging::{
    EnumWindows, GetClassNameW, GetWindowThreadProcessId, IsWindowVisible, ShowWindowAsync, SW_HIDE, SW_SHOWNA, WM_APP,
};

static OVERLAY: AtomicBool = AtomicBool::new(false);
static PREV_STATE: AtomicIsize = AtomicIsize::new(-1);
static HIDDEN: Mutex<Vec<isize>> = Mutex::new(Vec::new());
static APPBARS: Mutex<Vec<isize>> = Mutex::new(Vec::new());
const ABS_AUTOHIDE: isize = 1;

/// ¿Apex corre encima del Explorador (modo compatible)?
pub fn overlay() -> bool {
    OVERLAY.load(Ordering::Relaxed)
}

pub fn set_overlay(v: bool) {
    OVERLAY.store(v, Ordering::Relaxed);
}

fn hwnd(h: isize) -> HWND {
    HWND(h as *mut c_void)
}

unsafe extern "system" fn collect(h: HWND, l: LPARAM) -> BOOL {
    let v = &mut *(l.0 as *mut Vec<isize>);
    v.push(h.0 as isize);
    BOOL(1)
}

fn class_of(h: isize) -> String {
    let mut buf = [0u16; 128];
    let n = unsafe { GetClassNameW(hwnd(h), &mut buf) }.max(0) as usize;
    String::from_utf16_lossy(&buf[..n])
}

fn pid_of(h: isize) -> u32 {
    let mut pid = 0u32;
    unsafe {
        GetWindowThreadProcessId(hwnd(h), Some(&mut pid));
    }
    pid
}

/// Ventanas de primer nivel de esas clases que NO son de Apex.
pub fn windows_of(classes: &[&str]) -> Vec<isize> {
    let mut all: Vec<isize> = Vec::new();
    unsafe {
        let _ = EnumWindows(Some(collect), LPARAM(&mut all as *mut Vec<isize> as isize));
    }
    let me = std::process::id();
    all.into_iter().filter(|h| classes.contains(&class_of(*h).as_str()) && pid_of(*h) != me).collect()
}

/// Barra de tareas del Explorador (la principal), si está corriendo.
pub fn explorer_tray() -> Option<isize> {
    windows_of(&["Shell_TrayWnd"]).into_iter().next()
}

/// Espera a que el Explorador tenga su barra (hasta `secs` segundos).
pub fn wait_for_explorer(secs: u64) -> bool {
    for _ in 0..(secs * 4) {
        if explorer_tray().is_some() {
            return true;
        }
        std::thread::sleep(Duration::from_millis(250));
    }
    false
}

/// Esconde la barra de tareas y el escritorio del Explorador. Se llama seguido: si el Explorador
/// los vuelve a mostrar (por ejemplo al reiniciarse), se vuelven a esconder.
pub fn hide() {
    let trays = windows_of(&["Shell_TrayWnd", "Shell_SecondaryTrayWnd"]);
    if trays.is_empty() {
        return;
    }
    // ocultar automáticamente: así la barra escondida no reserva lugar en la pantalla
    if PREV_STATE.load(Ordering::Relaxed) == -1 {
        let mut abd = APPBARDATA { cbSize: std::mem::size_of::<APPBARDATA>() as u32, hWnd: hwnd(trays[0]), ..Default::default() };
        let prev = unsafe { SHAppBarMessage(ABM_GETSTATE, &mut abd) } as isize;
        PREV_STATE.store(prev, Ordering::Relaxed);
        abd.lParam = LPARAM(ABS_AUTOHIDE | (prev & 2));
        unsafe {
            SHAppBarMessage(ABM_SETSTATE, &mut abd);
        }
    }
    let mut hidden = HIDDEN.lock().unwrap();
    for h in trays.into_iter().chain(windows_of(&["Progman", "WorkerW"])) {
        unsafe {
            if IsWindowVisible(hwnd(h)).as_bool() {
                let _ = ShowWindowAsync(hwnd(h), SW_HIDE);
                if !hidden.contains(&h) {
                    hidden.push(h);
                }
            }
        }
    }
}

/// Devuelve todo como estaba: barra del Explorador visible, su estado anterior y su escritorio.
pub fn show() {
    remove_appbars();
    let prev = PREV_STATE.swap(-1, Ordering::Relaxed);
    if let Some(t) = explorer_tray() {
        if prev >= 0 {
            let mut abd = APPBARDATA { cbSize: std::mem::size_of::<APPBARDATA>() as u32, hWnd: hwnd(t), lParam: LPARAM(prev), ..Default::default() };
            unsafe {
                SHAppBarMessage(ABM_SETSTATE, &mut abd);
            }
        }
    }
    let list: Vec<isize> = std::mem::take(&mut *HIDDEN.lock().unwrap());
    for h in list.into_iter().chain(windows_of(&["Shell_TrayWnd", "Shell_SecondaryTrayWnd", "Progman"])) {
        unsafe {
            let _ = ShowWindowAsync(hwnd(h), SW_SHOWNA);
        }
    }
}

/// Reserva el lugar de una barra de Apex arriba de la pantalla (las ventanas maximizadas no la tapan).
pub fn appbar(h: isize, r: RECT) {
    let mut abd = APPBARDATA { cbSize: std::mem::size_of::<APPBARDATA>() as u32, hWnd: hwnd(h), uCallbackMessage: WM_APP + 77, ..Default::default() };
    {
        let mut list = APPBARS.lock().unwrap();
        if !list.contains(&h) {
            unsafe {
                SHAppBarMessage(ABM_NEW, &mut abd);
            }
            list.push(h);
        }
    }
    let height = r.bottom - r.top;
    abd.uEdge = ABE_TOP;
    abd.rc = r;
    unsafe {
        SHAppBarMessage(ABM_QUERYPOS, &mut abd);
        abd.rc.bottom = abd.rc.top + height;
        SHAppBarMessage(ABM_SETPOS, &mut abd);
    }
}

pub fn remove_appbars() {
    let list: Vec<isize> = std::mem::take(&mut *APPBARS.lock().unwrap());
    for h in list {
        let mut abd = APPBARDATA { cbSize: std::mem::size_of::<APPBARDATA>() as u32, hWnd: hwnd(h), ..Default::default() };
        unsafe {
            SHAppBarMessage(ABM_REMOVE, &mut abd);
        }
    }
}
