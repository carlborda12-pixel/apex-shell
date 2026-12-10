//! Modo interfaz: Apex Deck reemplaza al Explorador de Windows.
//! Barra de tareas, escritorio y menú inicio propios, sin animaciones de fondo.
//!
//! Red de seguridad (nunca te deja con la pantalla vacía):
//! - mantener Shift al iniciar sesión vuelve al Explorador;
//! - Ctrl+Alt+Shift+E vuelve al Explorador en cualquier momento;
//! - si Apex se cierra por un error, se restaura el Explorador solo;
//! - desinstalar Apex Deck borra el cambio del registro.
#![allow(non_snake_case, clippy::missing_safety_doc)]

use base64::Engine;
use serde::Serialize;
use std::collections::HashMap;
use std::ffi::c_void;
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};
use std::os::windows::process::CommandExt;
use std::sync::atomic::{AtomicBool, AtomicIsize, Ordering};
use std::sync::{Mutex, OnceLock};
use std::time::Duration;
use tauri::{AppHandle, Emitter, Manager, PhysicalPosition, PhysicalSize};
use windows::core::{BOOL, HSTRING, PCWSTR, PWSTR};
use windows::Win32::Foundation::{CloseHandle, HWND, LPARAM, LRESULT, RECT, WPARAM};
use windows::Win32::Graphics::Dwm::{DwmGetWindowAttribute, DWMWA_CLOAKED, DWMWA_EXTENDED_FRAME_BOUNDS};
use windows::Win32::Graphics::Gdi::{
    CreateCompatibleDC, DeleteDC, DeleteObject, EnumDisplayMonitors, GetDIBits, GetMonitorInfoW, GetObjectW, MonitorFromWindow, BITMAP, BITMAPINFO,
    BITMAPINFOHEADER, BI_RGB, DIB_RGB_COLORS, HDC, HMONITOR, MONITORINFO, MONITOR_DEFAULTTONEAREST,
};
use windows::Win32::Media::Audio::Endpoints::IAudioEndpointVolume;
use windows::Win32::Media::Audio::{eConsole, eRender, IMMDeviceEnumerator, MMDeviceEnumerator};
use windows::Win32::NetworkManagement::IpHelper::{
    GetExtendedTcpTable, MIB_TCP6ROW_OWNER_PID, MIB_TCP6TABLE_OWNER_PID, MIB_TCPROW_OWNER_PID, MIB_TCPTABLE_OWNER_PID,
    TCP_TABLE_OWNER_PID_CONNECTIONS,
};
use windows::Win32::Networking::NetworkListManager::{
    INetworkListManager, NetworkListManager, NLM_CONNECTIVITY_IPV4_INTERNET, NLM_CONNECTIVITY_IPV6_INTERNET,
};
use windows::Win32::Networking::WinSock::{AF_INET, AF_INET6};
use windows::Win32::Storage::FileSystem::FILE_FLAGS_AND_ATTRIBUTES;
use windows::Win32::System::Com::{CoCreateInstance, CoInitializeEx, CoTaskMemFree, CLSCTX_ALL, COINIT_MULTITHREADED};
use windows::Win32::System::LibraryLoader::GetModuleHandleW;
use windows::Win32::System::Power::{GetSystemPowerStatus, SYSTEM_POWER_STATUS};
use windows::Win32::System::Threading::{OpenProcess, QueryFullProcessImageNameW, PROCESS_NAME_WIN32, PROCESS_QUERY_LIMITED_INFORMATION};
use windows::Win32::UI::Input::KeyboardAndMouse::{GetAsyncKeyState, VK_CONTROL, VK_LWIN, VK_RWIN, VK_SHIFT};
use windows::Win32::UI::Shell::{
    ApplicationActivationManager, IApplicationActivationManager, AO_NONE, FOLDERID_CommonPrograms, FOLDERID_Programs,
    FOLDERID_Desktop, FOLDERID_PublicDesktop, SHGetFileInfoW, SHGetKnownFolderPath, ShellExecuteExW, KF_FLAG_DEFAULT, SEE_MASK_FLAG_NO_UI, SEE_MASK_NOASYNC, SHELLEXECUTEINFOW, SHFILEINFOW, SHGFI_ICON,
    SHGFI_LARGEICON,
};
use windows::Win32::UI::WindowsAndMessaging::{
    CallNextHookEx, DestroyIcon, DispatchMessageW, EnumWindows, FindWindowW, GetClassLongPtrW, GetForegroundWindow, GetIconInfo, GetMessageW,
    GetSystemMetrics, GetWindow, GetWindowLongPtrW, GetWindowTextLengthW, GetWindowTextW, GetWindowRect, GetWindowThreadProcessId, IsIconic, IsZoomed,
    IsWindowVisible, PostMessageW, SendMessageTimeoutW, SetForegroundWindow, SetWindowPos, SetWindowsHookExW, ShowWindowAsync,
    SystemParametersInfoW, TranslateMessage, GCLP_HICON, GCLP_HICONSM, GWL_EXSTYLE, GW_OWNER, HICON, HWND_BOTTOM, ICONINFO,
    ICON_BIG, ICON_SMALL, ICON_SMALL2, KBDLLHOOKSTRUCT, MSG, SMTO_ABORTIFHUNG, SM_CXSCREEN, SM_CYSCREEN, SPIF_SENDCHANGE,
    SPI_SETWORKAREA, SPI_GETMINIMIZEDMETRICS, SPI_SETMINIMIZEDMETRICS, MINIMIZEDMETRICS, MINIMIZEDMETRICS_ARRANGE, ARW_HIDE, SYSTEM_PARAMETERS_INFO_UPDATE_FLAGS, SW_SHOWMINNOACTIVE, SWP_NOACTIVATE, SWP_NOMOVE, SWP_NOSIZE, SW_MAXIMIZE, SW_MINIMIZE, SW_RESTORE, SW_SHOWNOACTIVATE, SW_SHOWNORMAL, SWP_ASYNCWINDOWPOS, SWP_NOZORDER, WH_KEYBOARD_LL, WM_CLOSE,
    WM_GETICON, WM_KEYDOWN, WM_SYSKEYDOWN, WS_EX_APPWINDOW, WS_EX_NOACTIVATE, WS_EX_TOOLWINDOW,
};

/// Alto de la barra en píxeles lógicos.
pub const BAR_H: f64 = 44.0;
const NO_WINDOW: u32 = 0x0800_0000;
const WINLOGON: &str = r"HKCU\Software\Microsoft\Windows NT\CurrentVersion\Winlogon";

static APP: OnceLock<AppHandle> = OnceLock::new();
static ACTIVE: AtomicBool = AtomicBool::new(false);
static OWN: Mutex<Vec<isize>> = Mutex::new(Vec::new());
static LAST_FG: AtomicIsize = AtomicIsize::new(0);
static DESK_SHOWN: Mutex<Vec<isize>> = Mutex::new(Vec::new());
static EXE: Mutex<Option<HashMap<u32, String>>> = Mutex::new(None);

pub fn active() -> bool {
    ACTIVE.load(Ordering::Relaxed)
}

fn hwnd(h: isize) -> HWND {
    HWND(h as *mut c_void)
}

fn wide(s: &str) -> HSTRING {
    HSTRING::from(s)
}

// ---------------------------------------------------------------- registro y red de seguridad

fn reg(args: &[&str]) -> bool {
    std::process::Command::new("reg.exe").args(args).creation_flags(NO_WINDOW).output().map(|o| o.status.success()).unwrap_or(false)
}

const RUN: &str = r"HKCU\Software\Microsoft\Windows\CurrentVersion\Run";

fn query(key: &str, value: &str) -> String {
    std::process::Command::new("reg.exe")
        .args(["query", key, "/v", value])
        .creation_flags(NO_WINDOW)
        .output()
        .ok()
        .filter(|o| o.status.success())
        .map(|o| String::from_utf8_lossy(&o.stdout).to_ascii_lowercase())
        .unwrap_or_default()
}

/// Apex queda como interfaz desde el próximo inicio de sesión (solo para este usuario).
/// Arranca con Windows encima del Explorador (ya no lo reemplaza: así funcionan las apps modernas).
pub fn register() -> Result<(), String> {
    let exe = std::env::current_exe().map_err(|e| e.to_string())?.to_string_lossy().to_string();
    let val = format!("\"{exe}\" --shell");
    // versiones anteriores reemplazaban al Explorador: eso se deshace
    reg(&["delete", WINLOGON, "/v", "Shell", "/f"]);
    if reg(&["add", RUN, "/v", "ApexDeck", "/t", "REG_SZ", "/d", &val, "/f"]) {
        Ok(())
    } else {
        Err("no se pudo escribir el registro".into())
    }
}

/// Si una versión anterior dejó a Apex en lugar del Explorador, se pasa al modo nuevo.
pub fn migrate_from_replace() {
    if query(WINLOGON, "Shell").contains("--shell") {
        let _ = register();
    }
}

pub fn unregister() {
    reg(&["delete", WINLOGON, "/v", "Shell", "/f"]);
    if query(RUN, "ApexDeck").contains("--shell") {
        reg(&["delete", RUN, "/v", "ApexDeck", "/f"]);
    }
}

pub fn registered() -> bool {
    query(RUN, "ApexDeck").contains("--shell") || query(WINLOGON, "Shell").contains("--shell")
}

/// Vuelve a la interfaz normal de Windows: borra el cambio y abre el Explorador.
pub fn restore_explorer() {
    crate::tray::stop();
    unregister();
    if crate::explorer::overlay() {
        // el Explorador siguió corriendo: solo se vuelve a mostrar su barra y su escritorio
        crate::explorer::show();
        return;
    }
    full_work_area();
    if active() {
        // ventanas de archivos abiertas sin barra: se cierran para que el Explorador arranque como interfaz
        let _ = std::process::Command::new("taskkill.exe").args(["/f", "/im", "explorer.exe"]).creation_flags(NO_WINDOW).output();
    }
    let _ = std::process::Command::new("explorer.exe").spawn();
}

/// Ante cualquier error grave, el Explorador vuelve solo.
pub fn install_panic_guard() {
    let prev = std::panic::take_hook();
    std::panic::set_hook(Box::new(move |info| {
        if active() {
            restore_explorer();
        }
        prev(info);
    }));
}

/// Shift apretado al iniciar sesión = arrancar con el Explorador de siempre.
pub fn shift_held() -> bool {
    unsafe { (GetAsyncKeyState(VK_SHIFT.0 as i32) as u16 & 0x8000) != 0 }
}

/// ¿Está la barra de tareas del Explorador? (una ventana de archivos sola no cuenta)
pub fn explorer_shell_running() -> bool {
    crate::explorer::explorer_tray().is_some()
}

/// Se marca antes de crear las ventanas: si algo falla al arrancar, igual vuelve el Explorador.
pub fn mark_active() {
    ACTIVE.store(true, Ordering::Relaxed);
}

/// Probar ya, sin cerrar sesión: reinicia Apex como interfaz (el Explorador sigue, escondido).
pub fn switch_now(app: &AppHandle) -> Result<(), String> {
    register()?;
    let exe = std::env::current_exe().map_err(|e| e.to_string())?;
    // la instancia nueva arranca cuando esta ya cerró (una sola instancia a la vez)
    let line = format!("/c ping -n 3 127.0.0.1 >nul & start \"\" \"{}\" --shell", exe.to_string_lossy());
    std::process::Command::new("cmd.exe").raw_arg(line).creation_flags(NO_WINDOW).spawn().map_err(|e| e.to_string())?;
    app.exit(0);
    Ok(())
}

// ---------------------------------------------------------------- pantalla y área de trabajo

fn screen() -> (i32, i32) {
    unsafe { (GetSystemMetrics(SM_CXSCREEN), GetSystemMetrics(SM_CYSCREEN)) }
}

#[derive(Clone, PartialEq, Debug)]
pub struct Mon {
    pub rect: RECT,
    pub primary: bool,
}

unsafe extern "system" fn mon_cb(h: HMONITOR, _dc: HDC, _r: *mut RECT, l: LPARAM) -> BOOL {
    let v = &mut *(l.0 as *mut Vec<Mon>);
    let mut mi = MONITORINFO { cbSize: std::mem::size_of::<MONITORINFO>() as u32, ..Default::default() };
    if GetMonitorInfoW(h, &mut mi).as_bool() {
        v.push(Mon { rect: mi.rcMonitor, primary: mi.dwFlags & 1 != 0 });
    }
    BOOL(1)
}

/// Monitores conectados, el principal primero.
pub fn monitors() -> Vec<Mon> {
    let mut v: Vec<Mon> = Vec::new();
    unsafe {
        let _ = EnumDisplayMonitors(None, None, Some(mon_cb), LPARAM(&mut v as *mut Vec<Mon> as isize));
    }
    v.sort_by_key(|m| (!m.primary, m.rect.left, m.rect.top));
    if v.is_empty() {
        let (w, h) = screen();
        v.push(Mon { rect: RECT { left: 0, top: 0, right: w, bottom: h }, primary: true });
    }
    v
}

fn suffix(i: usize) -> String {
    if i == 0 {
        String::new()
    } else {
        format!("-{i}")
    }
}

static WORK: Mutex<Vec<RECT>> = Mutex::new(Vec::new());

/// Área de trabajo de cada monitor = monitor menos la barra (arriba, como el panel de kali).
fn set_work_areas(rects: Vec<RECT>) {
    {
        // solo se avisa a Windows si cambió (abrir un menú de la barra no mueve las ventanas)
        let mut last = WORK.lock().unwrap();
        if *last == rects {
            return;
        }
        *last = rects.clone();
    }
    for mut r in rects {
        unsafe {
            let _ = SystemParametersInfoW(SPI_SETWORKAREA, 0, Some(&mut r as *mut RECT as *mut c_void), SPIF_SENDCHANGE);
        }
    }
}

pub fn full_work_area() {
    set_work_areas(monitors().into_iter().map(|m| m.rect).collect());
}

static PANELS: Mutex<Vec<(String, u32)>> = Mutex::new(Vec::new());

fn panel_of(label: &str) -> u32 {
    PANELS.lock().unwrap().iter().find(|(l, _)| l == label).map(|(_, p)| *p).unwrap_or(0)
}

/// Crea (o cierra) la barra y el escritorio de cada monitor. No se llama desde comandos:
/// crear ventanas desde el hilo principal dentro de un comando puede trabar todo en Windows.
pub fn ensure_windows(app: &AppHandle) {
    let mons = monitors();
    for i in 1..mons.len() {
        let s = suffix(i);
        if app.get_webview_window(&format!("bar{s}")).is_none() {
            if let Ok(w) = tauri::WebviewWindowBuilder::new(app, format!("bar{s}"), tauri::WebviewUrl::App(format!("bar.html?m={i}").into()))
                .title("Apex barra")
                .decorations(false)
                .always_on_top(true)
                .skip_taskbar(true)
                .resizable(false)
                .shadow(false)
                .focused(false)
                .transparent(true)
                .build()
            {
                remember_own(&w);
            }
        }
        if app.get_webview_window(&format!("desk{s}")).is_none() {
            if let Ok(w) = tauri::WebviewWindowBuilder::new(app, format!("desk{s}"), tauri::WebviewUrl::App(format!("desk.html?m={i}").into()))
                .title("Apex escritorio")
                .decorations(false)
                .skip_taskbar(true)
                .resizable(false)
                .shadow(false)
                .focused(false)
                .background_color(tauri::window::Color(2, 8, 6, 255))
                .build()
            {
                remember_own(&w);
            }
        }
    }
    // monitores que se desconectaron
    for i in mons.len()..8 {
        let s = suffix(i);
        for l in [format!("bar{s}"), format!("desk{s}")] {
            if let Some(w) = app.get_webview_window(&l) {
                let _ = w.destroy();
            }
        }
    }
}

/// Acomoda barra (arriba, siempre visible) y escritorio (atrás de todo) en cada monitor.
pub fn layout(app: &AppHandle) {
    let mons = monitors();
    let mut work = Vec::new();
    for (i, m) in mons.iter().enumerate() {
        let s = suffix(i);
        let (x, y, w, h) = (m.rect.left, m.rect.top, m.rect.right - m.rect.left, m.rect.bottom - m.rect.top);
        let bar = app.get_webview_window(&format!("bar{s}"));
        let scale = bar.as_ref().and_then(|b| b.scale_factor().ok()).unwrap_or(1.0);
        let bh = (BAR_H * scale).round() as i32;
        let extra = (panel_of(&format!("bar{s}")) as f64 * scale).round() as i32;
        if let Some(b) = bar {
            let _ = b.set_position(PhysicalPosition::new(x, y));
            let _ = b.set_size(PhysicalSize::new(w as u32, (bh + extra) as u32));
            if crate::explorer::overlay() {
                if let Ok(hw) = b.hwnd() {
                    crate::explorer::appbar(hw.0 as isize, RECT { left: m.rect.left, top: m.rect.top, right: m.rect.right, bottom: m.rect.top + bh });
                }
            }
        }
        if let Some(d) = app.get_webview_window(&format!("desk{s}")) {
            let _ = d.set_position(PhysicalPosition::new(x, y + bh));
            let _ = d.set_size(PhysicalSize::new(w as u32, (h - bh) as u32));
            send_to_back(&d);
        }
        work.push(RECT { left: m.rect.left, top: m.rect.top + bh, right: m.rect.right, bottom: m.rect.bottom });
    }
    if !crate::explorer::overlay() {
        set_work_areas(work);
    }
}

pub fn send_to_back(w: &tauri::WebviewWindow) {
    if let Ok(h) = w.hwnd() {
        unsafe {
            let _ = SetWindowPos(hwnd(h.0 as isize), Some(HWND_BOTTOM), 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE);
        }
    }
}

/// La barra crece hacia abajo para mostrar un menú (apagado, ventana) y después vuelve.
pub fn bar_panel(app: &AppHandle, label: &str, px: u32) {
    {
        let mut p = PANELS.lock().unwrap();
        p.retain(|(l, _)| l != label);
        p.push((label.to_string(), px.min(640)));
    }
    layout(app);
}

pub fn remember_own(w: &tauri::WebviewWindow) {
    if let Ok(h) = w.hwnd() {
        OWN.lock().unwrap().push(h.0 as isize);
    }
}

// ---------------------------------------------------------------- ventanas abiertas

#[derive(Serialize, Clone, PartialEq)]
pub struct Task {
    pub hwnd: isize,
    pub title: String,
    pub exe: String,
    pub active: bool,
    pub min: bool,
    pub ws: u8,
}

// ---------------------------------------------------------------- espacios de trabajo (1 a 4, como en kali)
// Cada ventana pertenece al espacio donde apareció. Cambiar de espacio minimiza las ventanas del resto
// y devuelve las que este espacio tenía abiertas.
static WS_CUR: std::sync::atomic::AtomicU8 = std::sync::atomic::AtomicU8::new(1);
static WS_OF: Mutex<Option<HashMap<isize, u8>>> = Mutex::new(None);
static WS_PARKED: Mutex<Vec<isize>> = Mutex::new(Vec::new());

pub fn ws_current() -> u8 {
    WS_CUR.load(Ordering::Relaxed)
}

fn ws_of(h: isize) -> u8 {
    let cur = ws_current();
    *WS_OF.lock().unwrap().get_or_insert_with(HashMap::new).entry(h).or_insert(cur)
}

pub fn ws_switch(app: &AppHandle, n: u8) {
    let n = n.clamp(1, 4);
    let cur = ws_current();
    if n == cur {
        return;
    }
    let all = tasks();
    let mut parked = WS_PARKED.lock().unwrap();
    for t in all.iter().filter(|t| t.ws == cur && !t.min) {
        unsafe {
            let _ = ShowWindowAsync(hwnd(t.hwnd), SW_MINIMIZE);
        }
        parked.push(t.hwnd);
    }
    WS_CUR.store(n, Ordering::Relaxed);
    let back: Vec<isize> = all.iter().filter(|t| t.ws == n && parked.contains(&t.hwnd)).map(|t| t.hwnd).collect();
    for h in &back {
        unsafe {
            let _ = ShowWindowAsync(hwnd(*h), SW_SHOWNOACTIVATE);
        }
    }
    parked.retain(|h| !back.contains(h));
    if let Some(h) = back.first() {
        unsafe {
            let _ = SetForegroundWindow(hwnd(*h));
        }
    }
    drop(parked);
    let _ = app.emit("workspace", n);
}

/// Mueve una ventana a otro espacio (si no es el actual, se minimiza y vuelve al entrar a ese espacio).
pub fn ws_move(h: isize, n: u8) {
    let n = n.clamp(1, 4);
    WS_OF.lock().unwrap().get_or_insert_with(HashMap::new).insert(h, n);
    if n != ws_current() {
        unsafe {
            let _ = ShowWindowAsync(hwnd(h), SW_MINIMIZE);
        }
        WS_PARKED.lock().unwrap().push(h);
    }
}

unsafe extern "system" fn collect(h: HWND, l: LPARAM) -> BOOL {
    let v = &mut *(l.0 as *mut Vec<isize>);
    v.push(h.0 as isize);
    BOOL(1)
}

pub(crate) fn exe_of(pid: u32) -> String {
    let mut g = EXE.lock().unwrap();
    let map = g.get_or_insert_with(HashMap::new);
    if let Some(p) = map.get(&pid) {
        return p.clone();
    }
    let path = unsafe {
        match OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid) {
            Ok(hp) => {
                let mut buf = [0u16; 1024];
                let mut n = buf.len() as u32;
                let ok = QueryFullProcessImageNameW(hp, PROCESS_NAME_WIN32, PWSTR(buf.as_mut_ptr()), &mut n).is_ok();
                let _ = CloseHandle(hp);
                if ok {
                    String::from_utf16_lossy(&buf[..n as usize])
                } else {
                    String::new()
                }
            }
            Err(_) => String::new(),
        }
    };
    if map.len() > 400 {
        map.clear();
    }
    map.insert(pid, path.clone());
    path
}

fn is_task(h: HWND, own: &[isize]) -> bool {
    unsafe {
        if !IsWindowVisible(h).as_bool() || own.contains(&(h.0 as isize)) {
            return false;
        }
        let ex = GetWindowLongPtrW(h, GWL_EXSTYLE) as u32;
        let owned = GetWindow(h, GW_OWNER).map(|o| !o.is_invalid()).unwrap_or(false);
        if ex & WS_EX_APPWINDOW.0 == 0 && (owned || ex & WS_EX_TOOLWINDOW.0 != 0 || ex & WS_EX_NOACTIVATE.0 != 0) {
            return false;
        }
        let mut cloaked: u32 = 0;
        if DwmGetWindowAttribute(h, DWMWA_CLOAKED, &mut cloaked as *mut u32 as *mut c_void, 4).is_ok() && cloaked != 0 {
            return false;
        }
        GetWindowTextLengthW(h) > 0
    }
}

pub fn tasks() -> Vec<Task> {
    let mut hs: Vec<isize> = Vec::new();
    unsafe {
        let _ = EnumWindows(Some(collect), LPARAM(&mut hs as *mut Vec<isize> as isize));
    }
    let own = OWN.lock().unwrap().clone();
    let fg = unsafe { GetForegroundWindow() }.0 as isize;
    if fg != 0 && !own.contains(&fg) {
        LAST_FG.store(fg, Ordering::Relaxed);
    }
    let last = LAST_FG.load(Ordering::Relaxed);
    hs.into_iter()
        .filter(|h| is_task(hwnd(*h), &own))
        .map(|h| unsafe {
            let hw = hwnd(h);
            let n = GetWindowTextLengthW(hw).max(0) as usize;
            let mut buf = vec![0u16; n + 1];
            let got = GetWindowTextW(hw, &mut buf).max(0) as usize;
            let mut pid = 0u32;
            GetWindowThreadProcessId(hw, Some(&mut pid));
            Task { hwnd: h, title: String::from_utf16_lossy(&buf[..got]), exe: exe_of(pid), active: h == last, min: IsIconic(hw).as_bool(), ws: ws_of(h) }
        })
        .collect()
}

/// Clic en la barra: trae la ventana, o la minimiza si ya estaba adelante.
pub fn activate(h: isize) {
    let hw = hwnd(h);
    unsafe {
        let min = IsIconic(hw).as_bool();
        if LAST_FG.load(Ordering::Relaxed) == h && !min {
            let _ = ShowWindowAsync(hw, SW_MINIMIZE);
            LAST_FG.store(0, Ordering::Relaxed);
            return;
        }
        if min {
            let _ = ShowWindowAsync(hw, SW_RESTORE);
        }
        let _ = SetForegroundWindow(hw);
    }
    LAST_FG.store(h, Ordering::Relaxed);
}

pub fn minimize(h: isize) {
    unsafe {
        let _ = ShowWindowAsync(hwnd(h), SW_MINIMIZE);
    }
}

pub fn close(h: isize) {
    unsafe {
        let _ = PostMessageW(Some(hwnd(h)), WM_CLOSE, WPARAM(0), LPARAM(0));
    }
}

/// Win+D: minimiza todo; la segunda vez devuelve lo que estaba abierto.
pub fn toggle_desktop() {
    let mut shown = DESK_SHOWN.lock().unwrap();
    if shown.is_empty() {
        let cur = ws_current();
        for t in tasks().into_iter().filter(|t| !t.min && t.ws == cur) {
            minimize(t.hwnd);
            shown.push(t.hwnd);
        }
    } else {
        for h in shown.drain(..).rev() {
            unsafe {
                let _ = ShowWindowAsync(hwnd(h), SW_RESTORE);
            }
        }
    }
}

/// Juegos y videos en pantalla completa: la barra de ese monitor se esconde mientras tanto.
static FS_HIDDEN: Mutex<Vec<String>> = Mutex::new(Vec::new());

fn fullscreen_check(app: &AppHandle) {
    let fg = unsafe { GetForegroundWindow() };
    let own = OWN.lock().unwrap().clone();
    let mut fs_rect: Option<RECT> = None;
    if !fg.is_invalid() && !own.contains(&(fg.0 as isize)) {
        let cls = {
            let mut buf = [0u16; 64];
            let n = unsafe { windows::Win32::UI::WindowsAndMessaging::GetClassNameW(fg, &mut buf) }.max(0) as usize;
            String::from_utf16_lossy(&buf[..n])
        };
        if cls != "Progman" && cls != "WorkerW" {
            let mut r = RECT::default();
            unsafe {
                let _ = GetWindowRect(fg, &mut r);
            }
            fs_rect = Some(r);
        }
    }
    let mut hidden = FS_HIDDEN.lock().unwrap();
    for (i, m) in monitors().iter().enumerate() {
        let label = format!("bar{}", suffix(i));
        let full = fs_rect.map(|r| r.left <= m.rect.left && r.top <= m.rect.top && r.right >= m.rect.right && r.bottom >= m.rect.bottom).unwrap_or(false);
        let is_hidden = hidden.contains(&label);
        if let Some(b) = app.get_webview_window(&label) {
            if let Ok(hw) = b.hwnd() {
                let h = hwnd(hw.0 as isize);
                if full && !is_hidden {
                    unsafe {
                        let _ = ShowWindowAsync(h, windows::Win32::UI::WindowsAndMessaging::SW_HIDE);
                    }
                    hidden.push(label);
                } else if !full && is_hidden {
                    unsafe {
                        let _ = ShowWindowAsync(h, windows::Win32::UI::WindowsAndMessaging::SW_SHOWNA);
                    }
                    hidden.retain(|l| l != &label);
                }
            }
        }
    }
}

/// Revisa las ventanas abiertas ~2 veces por segundo y avisa a la barra solo si algo cambió.
pub fn start_watch(app: AppHandle) {
    std::thread::spawn(move || {
        let mut last: Vec<Task> = Vec::new();
        let mut mons = monitors();
        let mut n: u64 = 0;
        loop {
            n += 1;
            if n % 4 == 0 {
                if crate::explorer::overlay() {
                    crate::explorer::hide();
                    crate::tray::keep_first();
                }
                fullscreen_check(&app);
            }
            let t = tasks();
            if t != last {
                let _ = app.emit_filter("tasks", &t, |tg| matches!(tg, tauri::EventTarget::WebviewWindow { label } if label.starts_with("bar")));
                if !t.is_empty() {
                    DESK_SHOWN.lock().unwrap().retain(|h| t.iter().any(|x| x.hwnd == *h && x.min));
                }
                last = t;
            }
            let m = monitors();
            if m != mons {
                mons = m;
                ensure_windows(&app);
                layout(&app);
            }
            std::thread::sleep(Duration::from_millis(450));
        }
    });
}

// ---------------------------------------------------------------- íconos

#[derive(Serialize, Clone)]
pub struct Icon {
    pub w: i32,
    pub h: i32,
    pub rgba: String,
}

unsafe fn hicon_rgba(hi: HICON) -> Option<Icon> {
    let mut ii = ICONINFO::default();
    GetIconInfo(hi, &mut ii).ok()?;
    let res = (|| unsafe {
        if ii.hbmColor.is_invalid() {
            return None;
        }
        let mut bm = BITMAP::default();
        if GetObjectW(ii.hbmColor.into(), std::mem::size_of::<BITMAP>() as i32, Some(&mut bm as *mut BITMAP as *mut c_void)) == 0 {
            return None;
        }
        let (w, h) = (bm.bmWidth, bm.bmHeight);
        if w <= 0 || h <= 0 || w > 256 || h > 256 {
            return None;
        }
        let dc = CreateCompatibleDC(None);
        let mut bi = BITMAPINFO::default();
        bi.bmiHeader.biSize = std::mem::size_of::<BITMAPINFOHEADER>() as u32;
        bi.bmiHeader.biWidth = w;
        bi.bmiHeader.biHeight = -h;
        bi.bmiHeader.biPlanes = 1;
        bi.bmiHeader.biBitCount = 32;
        bi.bmiHeader.biCompression = BI_RGB.0;
        let mut px = vec![0u8; (w * h * 4) as usize];
        let mut ok = GetDIBits(dc, ii.hbmColor, 0, h as u32, Some(px.as_mut_ptr() as *mut c_void), &mut bi, DIB_RGB_COLORS) != 0;
        if ok && px.chunks(4).all(|p| p[3] == 0) && !ii.hbmMask.is_invalid() {
            // ícono viejo sin transparencia: se usa la máscara
            let mut m = vec![0u8; px.len()];
            let mut bi2 = bi;
            if GetDIBits(dc, ii.hbmMask, 0, h as u32, Some(m.as_mut_ptr() as *mut c_void), &mut bi2, DIB_RGB_COLORS) != 0 {
                for (p, q) in px.chunks_mut(4).zip(m.chunks(4)) {
                    p[3] = if q[0] == 0 { 255 } else { 0 };
                }
            } else {
                ok = false;
            }
        }
        let _ = DeleteDC(dc);
        if !ok {
            return None;
        }
        for p in px.chunks_mut(4) {
            p.swap(0, 2);
        }
        Some(Icon { w, h, rgba: base64::engine::general_purpose::STANDARD.encode(&px) })
    })();
    if !ii.hbmColor.is_invalid() {
        let _ = DeleteObject(ii.hbmColor.into());
    }
    if !ii.hbmMask.is_invalid() {
        let _ = DeleteObject(ii.hbmMask.into());
    }
    res
}

pub unsafe fn hicon_rgba_pub(hi: HICON) -> Option<Icon> {
    hicon_rgba(hi)
}

/// Ícono de una ventana (o de su programa), en píxeles RGBA. La barra lo guarda en caché.
pub fn icon(h: isize, exe: &str) -> Option<Icon> {
    unsafe {
        let hw = hwnd(h);
        let mut r: usize = 0;
        for kind in [ICON_BIG, ICON_SMALL2, ICON_SMALL] {
            let _ = SendMessageTimeoutW(hw, WM_GETICON, WPARAM(kind as usize), LPARAM(0), SMTO_ABORTIFHUNG, 60, Some(&mut r));
            if r != 0 {
                break;
            }
        }
        if r == 0 {
            r = GetClassLongPtrW(hw, GCLP_HICON);
        }
        if r == 0 {
            r = GetClassLongPtrW(hw, GCLP_HICONSM);
        }
        if r != 0 {
            if let Some(i) = hicon_rgba(HICON(r as *mut c_void)) {
                return Some(i);
            }
        }
        if !exe.is_empty() {
            return file_icon(exe);
        }
        None
    }
}

/// Ícono que Windows muestra para un archivo, carpeta o acceso directo.
pub fn file_icon(path: &str) -> Option<Icon> {
    unsafe {
        let mut fi = SHFILEINFOW::default();
        let p = wide(path);
        let got = SHGetFileInfoW(&p, FILE_FLAGS_AND_ATTRIBUTES(0), Some(&mut fi), std::mem::size_of::<SHFILEINFOW>() as u32, SHGFI_ICON | SHGFI_LARGEICON);
        if got != 0 && !fi.hIcon.is_invalid() {
            let out = hicon_rgba(fi.hIcon);
            let _ = DestroyIcon(fi.hIcon);
            return out;
        }
        None
    }
}

// ---------------------------------------------------------------- tu escritorio de siempre

fn known(id: &windows::core::GUID) -> Option<std::path::PathBuf> {
    unsafe {
        let p = SHGetKnownFolderPath(id, KF_FLAG_DEFAULT, None).ok()?;
        let s = p.to_string().ok();
        CoTaskMemFree(Some(p.0 as *const c_void));
        s.map(std::path::PathBuf::from)
    }
}

/// Carpetas del escritorio: la tuya (aunque esté en OneDrive) y la pública.
pub fn desktop_dirs() -> Vec<std::path::PathBuf> {
    [known(&FOLDERID_Desktop), known(&FOLDERID_PublicDesktop)].into_iter().flatten().filter(|p| p.is_dir()).collect()
}

#[derive(Serialize)]
pub struct DeskItem {
    pub name: String,
    pub path: String,
    pub dir: bool,
    pub ext: String,
    pub size: u64,
    pub mtime: u64,
}

/// Lo que había en el escritorio de Windows (sin ocultos ni archivos del sistema).
pub fn desktop_items() -> Vec<DeskItem> {
    use std::os::windows::fs::MetadataExt;
    let mut out = Vec::new();
    for dir in desktop_dirs() {
        let Ok(rd) = std::fs::read_dir(&dir) else { continue };
        for e in rd.flatten() {
            let Ok(md) = e.metadata() else { continue };
            if md.file_attributes() & 0x6 != 0 {
                continue; // oculto o del sistema (desktop.ini)
            }
            let path = e.path();
            let file = e.file_name().to_string_lossy().to_string();
            let ext = path.extension().map(|x| x.to_string_lossy().to_ascii_lowercase()).unwrap_or_default();
            let name = if matches!(ext.as_str(), "lnk" | "url") { path.file_stem().map(|x| x.to_string_lossy().to_string()).unwrap_or(file) } else { file };
            let mtime = md.modified().ok().and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok()).map(|d| d.as_secs()).unwrap_or(0);
            out.push(DeskItem { name, path: path.to_string_lossy().to_string(), dir: md.is_dir(), ext, size: md.len(), mtime });
        }
    }
    out.sort_by(|a, b| b.dir.cmp(&a.dir).then(a.name.to_lowercase().cmp(&b.name.to_lowercase())));
    out
}

/// Abre algo del escritorio (solo rutas que estén dentro de las carpetas del escritorio).
pub fn open_desktop_item(path: &str) -> Result<(), String> {
    let p = std::fs::canonicalize(path).map_err(|_| "no existe".to_string())?;
    let ok = desktop_dirs().iter().filter_map(|d| std::fs::canonicalize(d).ok()).any(|d| p.starts_with(&d));
    if !ok {
        return Err("solo se abren cosas del escritorio".into());
    }
    if p.is_dir() {
        return shell_open("explorer.exe", path);
    }
    shell_open(path, "")
}

// ---------------------------------------------------------------- abrir cosas

/// Abre algo con el shell de Windows (funciona aunque el Explorador no esté corriendo).
/// Sin ventanas de error de Windows: el error vuelve como texto para mostrarlo en Apex.
pub fn shell_open(file: &str, params: &str) -> Result<(), String> {
    let f = wide(file);
    let p = wide(params);
    let verb = wide("open");
    let mut info = SHELLEXECUTEINFOW {
        cbSize: std::mem::size_of::<SHELLEXECUTEINFOW>() as u32,
        fMask: SEE_MASK_FLAG_NO_UI | SEE_MASK_NOASYNC,
        lpVerb: PCWSTR(verb.as_ptr()),
        lpFile: PCWSTR(f.as_ptr()),
        lpParameters: if params.is_empty() { PCWSTR::null() } else { PCWSTR(p.as_ptr()) },
        nShow: SW_SHOWNORMAL.0,
        ..Default::default()
    };
    unsafe { ShellExecuteExW(&mut info) }.map_err(|e| e.message().to_string())
}

/// Abre una app del menú inicio. Sin el Explorador algunas apps no abren por el camino normal,
/// así que se prueban varios en orden y se devuelve qué falló en cada uno.
pub fn open_app(id: &str, name: &str) -> Result<(), String> {
    let mut errs: Vec<String> = Vec::new();
    // 1. apps de la tienda / empaquetadas: activación directa
    if id.contains('!') {
        match activate_packaged(id) {
            Ok(()) => return Ok(()),
            Err(e) => errs.push(format!("activación: {e}")),
        }
    }
    // 2. ruta con carpeta conocida: {GUID}\carpeta\programa.exe
    if let Some(path) = known_path(id) {
        if path.exists() {
            match shell_open(&path.to_string_lossy(), "") {
                Ok(()) => return Ok(()),
                Err(e) => errs.push(format!("programa: {e}")),
            }
        }
    }
    // 3. acceso directo del menú inicio con el mismo nombre
    if !name.is_empty() {
        if let Some(lnk) = find_shortcut(name) {
            match shell_open(&lnk.to_string_lossy(), "") {
                Ok(()) => return Ok(()),
                Err(e) => errs.push(format!("acceso directo: {e}")),
            }
        }
    }
    // 4. el camino normal del shell
    match shell_open(&format!("shell:AppsFolder\\{id}"), "") {
        Ok(()) => return Ok(()),
        Err(e) => errs.push(format!("shell: {e}")),
    }
    // 5. último recurso: el Explorador como ayudante (abre la app y se cierra; no vuelve a ser la interfaz)
    match std::process::Command::new("explorer.exe").arg(format!("shell:AppsFolder\\{id}")).spawn() {
        Ok(_) => Ok(()),
        Err(e) => {
            errs.push(format!("explorador: {e}"));
            Err(format!("no se pudo abrir {} · {}", if name.is_empty() { id } else { name }, errs.join(" · ")))
        }
    }
}

fn activate_packaged(aumid: &str) -> Result<(), String> {
    unsafe {
        let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
        let m: IApplicationActivationManager = CoCreateInstance(&ApplicationActivationManager, None, CLSCTX_ALL).map_err(|e| e.message().to_string())?;
        m.ActivateApplication(&wide(aumid), PCWSTR::null(), AO_NONE).map(|_| ()).map_err(|e| e.message().to_string())
    }
}

/// "{6D809377-...}\\Carpeta\\app.exe" → "C:\\Program Files\\Carpeta\\app.exe"
fn known_path(id: &str) -> Option<std::path::PathBuf> {
    let rest = id.strip_prefix('{')?;
    let (g, tail) = rest.split_once('}')?;
    let guid = windows::core::GUID::try_from(g).ok()?;
    let base = known(&guid)?;
    Some(base.join(tail.trim_start_matches('\\')))
}

/// Busca en las carpetas del menú inicio un acceso directo con ese nombre.
fn find_shortcut(name: &str) -> Option<std::path::PathBuf> {
    let want = name.to_lowercase();
    fn walk(dir: &std::path::Path, want: &str, depth: u8) -> Option<std::path::PathBuf> {
        let rd = std::fs::read_dir(dir).ok()?;
        let mut subdirs = Vec::new();
        for e in rd.flatten() {
            let p = e.path();
            if p.is_dir() {
                if depth < 4 {
                    subdirs.push(p);
                }
            } else if p.extension().map(|x| x.eq_ignore_ascii_case("lnk") || x.eq_ignore_ascii_case("url")).unwrap_or(false)
                && p.file_stem().map(|s| s.to_string_lossy().to_lowercase() == want).unwrap_or(false)
            {
                return Some(p);
            }
        }
        subdirs.into_iter().find_map(|d| walk(&d, want, depth + 1))
    }
    [known(&FOLDERID_Programs), known(&FOLDERID_CommonPrograms)].into_iter().flatten().find_map(|d| walk(&d, &want, 0))
}

/// Accesos del sistema que el lanzador puede abrir (lista fija).
pub fn open_sys(name: &str) -> Result<(), String> {
    match name {
        "files" => {
            let home = std::env::var("USERPROFILE").unwrap_or_else(|_| "C:\\".into());
            shell_open("explorer.exe", &home)
        }
        "taskmgr" => shell_open("taskmgr.exe", ""),
        "terminal" => shell_open("wt.exe", "").or_else(|_| shell_open("cmd.exe", "")),
        "control" => shell_open("control.exe", ""),
        "desktop" => match desktop_dirs().first() {
            Some(d) => shell_open("explorer.exe", &d.to_string_lossy()),
            None => Err("no se encontró la carpeta del escritorio".into()),
        },
        _ => Err("acceso desconocido".into()),
    }
}

pub fn power(action: &str) -> Result<(), String> {
    let run = |args: &[&str]| {
        std::process::Command::new("shutdown.exe").args(args).creation_flags(NO_WINDOW).spawn().map(|_| ()).map_err(|e| e.to_string())
    };
    match action {
        "shutdown" => run(&["/s", "/t", "0"]),
        "restart" => run(&["/r", "/t", "0"]),
        "logoff" => run(&["/l"]),
        "lock" => crate::ps::run("lock", &[]).map(|_| ()),
        "sleep" => crate::ps::run("sleep", &[]).map(|_| ()),
        _ => Err("acción desconocida".into()),
    }
}

// ---------------------------------------------------------------- acomodar ventanas (Win+flechas)

fn work_of(h: HWND) -> Option<RECT> {
    unsafe {
        let mon = MonitorFromWindow(h, MONITOR_DEFAULTTONEAREST);
        let mut mi = MONITORINFO { cbSize: std::mem::size_of::<MONITORINFO>() as u32, ..Default::default() };
        GetMonitorInfoW(mon, &mut mi).as_bool().then_some(mi.rcWork)
    }
}

/// Windows 10/11 dibuja un borde invisible alrededor de las ventanas: se compensa para que queden pegadas.
fn place(h: HWND, r: RECT) {
    unsafe {
        let mut wr = RECT::default();
        let mut fr = RECT::default();
        let _ = GetWindowRect(h, &mut wr);
        let ok = DwmGetWindowAttribute(h, DWMWA_EXTENDED_FRAME_BOUNDS, &mut fr as *mut RECT as *mut c_void, std::mem::size_of::<RECT>() as u32).is_ok();
        let (l, t, rr, b) = if ok { (fr.left - wr.left, fr.top - wr.top, wr.right - fr.right, wr.bottom - fr.bottom) } else { (0, 0, 0, 0) };
        if IsZoomed(h).as_bool() {
            let _ = ShowWindowAsync(h, SW_RESTORE);
        }
        let _ = SetWindowPos(h, None, r.left - l, r.top - t, (r.right - r.left) + l + rr, (r.bottom - r.top) + t + b, SWP_NOZORDER | SWP_NOACTIVATE | SWP_ASYNCWINDOWPOS);
    }
}

pub fn snap(dir: u32, shift: bool) {
    let h = unsafe { GetForegroundWindow() };
    if h.is_invalid() || OWN.lock().unwrap().contains(&(h.0 as isize)) {
        return;
    }
    let Some(w) = work_of(h) else { return };
    let half = (w.right - w.left) / 2;
    unsafe {
        match (dir, shift) {
            (0x25, false) => place(h, RECT { right: w.left + half, ..w }),
            (0x27, false) => place(h, RECT { left: w.left + half, ..w }),
            (0x26, false) => {
                let _ = ShowWindowAsync(h, SW_MAXIMIZE);
            }
            (0x28, false) => {
                let _ = ShowWindowAsync(h, if IsZoomed(h).as_bool() { SW_RESTORE } else { SW_MINIMIZE });
            }
            // Win+Shift+←/→: pasar la ventana al otro monitor
            (0x25 | 0x27, true) => {
                let mons = monitors();
                if mons.len() < 2 {
                    return;
                }
                let mut cur = RECT::default();
                let _ = GetWindowRect(h, &mut cur);
                let cx = (cur.left + cur.right) / 2;
                let idx = mons.iter().position(|m| cx >= m.rect.left && cx < m.rect.right).unwrap_or(0);
                let mut order: Vec<usize> = (0..mons.len()).collect();
                order.sort_by_key(|&i| mons[i].rect.left);
                let pos = order.iter().position(|&i| i == idx).unwrap_or(0);
                let next = if dir == 0x27 { order[(pos + 1) % order.len()] } else { order[(pos + order.len() - 1) % order.len()] };
                let (a, b) = (&mons[idx].rect, &mons[next].rect);
                let zoomed = IsZoomed(h).as_bool();
                if zoomed {
                    let _ = ShowWindowAsync(h, SW_RESTORE);
                }
                let nl = b.left + (cur.left - a.left).clamp(0, (b.right - b.left - 100).max(0));
                let nt = b.top + (cur.top - a.top).clamp(0, (b.bottom - b.top - 100).max(0));
                let _ = SetWindowPos(h, None, nl, nt, cur.right - cur.left, cur.bottom - cur.top, SWP_NOZORDER | SWP_NOACTIVATE | SWP_ASYNCWINDOWPOS);
                if zoomed {
                    let _ = ShowWindowAsync(h, SW_MAXIMIZE);
                }
            }
            _ => {}
        }
    }
}

// ---------------------------------------------------------------- captura de pantalla

/// Guarda una captura de todas las pantallas en Imágenes\\Capturas de Apex y la copia al portapapeles.
pub fn capture() -> Result<String, String> {
    let r = crate::ps::run("capture", &[])?;
    let path: String = serde_json::from_str(&r).unwrap_or(r);
    if let Some(a) = APP.get() {
        crate::notices::push(a, "captura", "captura guardada y copiada", &path, "apex");
    }
    Ok(path)
}

fn capture_async() {
    std::thread::spawn(|| {
        let _ = capture();
    });
}

// ---------------------------------------------------------------- tecla Windows

static WIN_DOWN: AtomicBool = AtomicBool::new(false);
static WIN_ALONE: AtomicBool = AtomicBool::new(false);

unsafe extern "system" fn kb_proc(code: i32, w: WPARAM, l: LPARAM) -> LRESULT {
    if code >= 0 && (*(l.0 as *const KBDLLHOOKSTRUCT)).flags.0 & 0x10 == 0 {
        let k = &*(l.0 as *const KBDLLHOOKSTRUCT);
        let vk = k.vkCode;
        let msg = w.0 as u32;
        let down = msg == WM_KEYDOWN || msg == WM_SYSKEYDOWN;
        let is_win = vk == VK_LWIN.0 as u32 || vk == VK_RWIN.0 as u32;
        let overlay = crate::explorer::overlay();
        if vk == 0x2C && !overlay && !WIN_DOWN.load(Ordering::Relaxed) {
            // Imprimir pantalla
            if down {
                capture_async();
            }
            return LRESULT(1);
        }
        if is_win {
            if down {
                if !WIN_DOWN.swap(true, Ordering::Relaxed) {
                    WIN_ALONE.store(true, Ordering::Relaxed);
                }
            } else {
                WIN_DOWN.store(false, Ordering::Relaxed);
                if WIN_ALONE.swap(false, Ordering::Relaxed) {
                    if overlay {
                        // una tecla "fantasma" entre apretar y soltar Windows: el menú inicio de Windows no se abre
                        mask_key();
                    }
                    if let Some(a) = APP.get() {
                        let a = a.clone();
                        std::thread::spawn(move || start_menu(&a));
                    }
                }
            }
        } else if WIN_DOWN.load(Ordering::Relaxed) {
            if down {
                WIN_ALONE.store(false, Ordering::Relaxed);
            }
            let shift = (GetAsyncKeyState(VK_SHIFT.0 as i32) as u16 & 0x8000) != 0;
            let ctrl = (GetAsyncKeyState(VK_CONTROL.0 as i32) as u16 & 0x8000) != 0;
            if ctrl && (vk == 0x25 || vk == 0x27 || (0x31..=0x34).contains(&vk)) {
                if down {
                    if let Some(a) = APP.get() {
                        let a = a.clone();
                        let cur = ws_current();
                        let n = match vk {
                            0x25 => if cur > 1 { cur - 1 } else { 4 },
                            0x27 => if cur < 4 { cur + 1 } else { 1 },
                            d => (d - 0x30) as u8,
                        };
                        std::thread::spawn(move || ws_switch(&a, n));
                    }
                }
                return LRESULT(1);
            }
            if overlay {
                // Win+D, Win+E, Win+flechas, Win+Shift+S… los maneja Windows
                return CallNextHookEx(None, code, w, l);
            }
            if shift && vk == 0x53 {
                if down {
                    capture_async();
                }
                return LRESULT(1);
            } // Win+Shift+S
            let mine = match vk {
                0x44 => {
                    if down {
                        std::thread::spawn(toggle_desktop);
                    }
                    true
                } // Win+D
                0x45 => {
                    if down {
                        std::thread::spawn(|| {
                            let _ = open_sys("files");
                        });
                    }
                    true
                } // Win+E
                0x25..=0x28 => {
                    if down {
                        std::thread::spawn(move || snap(vk, shift));
                    }
                    true
                } // Win+flechas
                _ => false,
            };
            if mine {
                return LRESULT(1);
            }
        }
    }
    CallNextHookEx(None, code, w, l)
}

fn mask_key() {
    use windows::Win32::UI::Input::KeyboardAndMouse::{SendInput, INPUT, INPUT_0, INPUT_KEYBOARD, KEYBDINPUT, KEYEVENTF_KEYUP, VIRTUAL_KEY};
    let key = |up: bool| INPUT {
        r#type: INPUT_KEYBOARD,
        Anonymous: INPUT_0 { ki: KEYBDINPUT { wVk: VIRTUAL_KEY(0xE8), dwFlags: if up { KEYEVENTF_KEYUP } else { Default::default() }, ..Default::default() } },
    };
    unsafe {
        SendInput(&[key(false), key(true)], std::mem::size_of::<INPUT>() as i32);
    }
}

/// Tecla Windows: abre (o cierra) el menú de aplicaciones de la barra.
pub fn start_menu(app: &AppHandle) {
    if let Some(b) = app.get_webview_window("bar") {
        let _ = b.set_focus();
    }
    let _ = app.emit_to("bar", "start-menu", ());
}

fn start_key_hook() {
    std::thread::spawn(|| unsafe {
        let module = GetModuleHandleW(None).ok();
        let hinst = module.map(|m| windows::Win32::Foundation::HINSTANCE(m.0));
        if SetWindowsHookExW(WH_KEYBOARD_LL, Some(kb_proc), hinst, 0).is_err() {
            return;
        }
        let mut msg = MSG::default();
        while GetMessageW(&mut msg, None, 0, 0).as_bool() {
            let _ = TranslateMessage(&msg);
            DispatchMessageW(&msg);
        }
    });
}

#[link(name = "user32")]
extern "system" {
    // sin documentar pero estable desde Windows 95: lo usan todos los shells alternativos
    fn SetShellWindow(hwnd: *mut c_void) -> i32;
}

/// Sin el Explorador, Windows deja las ventanas minimizadas como rectángulos negros abajo a la izquierda.
/// El Explorador le pide a Windows que las esconda (ARW_HIDE); acá hacemos lo mismo, solo para esta sesión.
fn hide_minimized() {
    unsafe {
        let mut mm = MINIMIZEDMETRICS { cbSize: std::mem::size_of::<MINIMIZEDMETRICS>() as u32, ..Default::default() };
        let p = Some(&mut mm as *mut MINIMIZEDMETRICS as *mut c_void);
        let _ = SystemParametersInfoW(SPI_GETMINIMIZEDMETRICS, mm.cbSize, p, SYSTEM_PARAMETERS_INFO_UPDATE_FLAGS(0));
        mm.iArrange = MINIMIZEDMETRICS_ARRANGE(mm.iArrange.0 | ARW_HIDE);
        let _ = SystemParametersInfoW(SPI_SETMINIMIZEDMETRICS, mm.cbSize, p, SYSTEM_PARAMETERS_INFO_UPDATE_FLAGS(0));
    }
    // las que ya estaban minimizadas se vuelven a minimizar para que se escondan
    for t in tasks().into_iter().filter(|t| t.min) {
        unsafe {
            let _ = ShowWindowAsync(hwnd(t.hwnd), SW_SHOWMINNOACTIVE);
        }
    }
}

/// El escritorio de Apex pasa a ser "la ventana del shell": algunas apps la buscan para abrirse.
pub fn set_shell_window(w: &tauri::WebviewWindow) {
    if let Ok(h) = w.hwnd() {
        unsafe {
            SetShellWindow(h.0 as *mut c_void);
        }
    }
}

/// Arranca el modo interfaz: barra, escritorio, tecla Windows y programas de inicio.
pub fn start(app: &AppHandle) {
    ACTIVE.store(true, Ordering::Relaxed);
    let _ = APP.set(app.clone());
    let overlay = crate::explorer::overlay();
    if overlay {
        crate::explorer::hide();
    } else {
        hide_minimized();
        if let Some(d) = app.get_webview_window("desk") {
            set_shell_window(&d);
        }
    }
    start_key_hook();
    ensure_windows(app);
    layout(app);
    crate::tray::start(app);
    start_watch(app.clone());
    if overlay {
        // con el Explorador corriendo, él mismo abre los programas de inicio
        return;
    }
    // los programas que arrancan con Windows los lanza el Explorador; sin él, los lanzamos nosotros
    let marker = app.path().app_data_dir().ok().map(|d| d.join("inicio-sesion.txt"));
    let boot = boot_id();
    let already = marker.as_ref().and_then(|m| std::fs::read_to_string(m).ok()).map(|s| s.trim() == boot).unwrap_or(false);
    if !already {
        if let Some(m) = marker {
            let _ = std::fs::write(m, &boot);
        }
        std::thread::spawn(|| {
            std::thread::sleep(Duration::from_secs(3));
            let _ = crate::ps::run("startup", &[]);
        });
    }
}

/// Identifica este inicio de sesión (hora de arranque redondeada) para no lanzar dos veces lo mismo.
fn boot_id() -> String {
    let up = unsafe { windows::Win32::System::SystemInformation::GetTickCount64() } / 1000;
    let now = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
    format!("{}", (now - up) / 120)
}

// ---------------------------------------------------------------- estado del sistema (barra)

#[derive(Serialize)]
pub struct Sys {
    pub online: bool,
    pub battery: i32,
    pub secs: i64,
    pub ac: bool,
    pub vol: i32,
    pub mute: bool,
}

fn endpoint() -> windows::core::Result<IAudioEndpointVolume> {
    unsafe {
        let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
        let en: IMMDeviceEnumerator = CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL)?;
        let dev = en.GetDefaultAudioEndpoint(eRender, eConsole)?;
        dev.Activate::<IAudioEndpointVolume>(CLSCTX_ALL, None)
    }
}

pub fn sys() -> Sys {
    let mut s = SYSTEM_POWER_STATUS::default();
    unsafe {
        let _ = GetSystemPowerStatus(&mut s);
    }
    let battery = if s.BatteryFlag & 128 != 0 || s.BatteryLifePercent == 255 { -1 } else { s.BatteryLifePercent as i32 };
    let online = unsafe {
        let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
        let r: windows::core::Result<INetworkListManager> = CoCreateInstance(&NetworkListManager, None, CLSCTX_ALL);
        r.and_then(|n| n.GetConnectivity())
            .map(|c| c.0 & (NLM_CONNECTIVITY_IPV4_INTERNET.0 | NLM_CONNECTIVITY_IPV6_INTERNET.0) != 0)
            .unwrap_or(true)
    };
    let (vol, mute) = endpoint()
        .and_then(|v| unsafe { Ok(((v.GetMasterVolumeLevelScalar()? * 100.0).round() as i32, v.GetMute()?.as_bool())) })
        .unwrap_or((-1, false));
    let secs = if s.BatteryLifeTime == u32::MAX { -1 } else { s.BatteryLifeTime as i64 };
    Sys { online, battery, secs, ac: s.ACLineStatus == 1, vol, mute }
}

pub fn set_volume(vol: Option<i32>, mute: Option<bool>) -> Result<(), String> {
    let v = endpoint().map_err(|e| e.to_string())?;
    unsafe {
        if let Some(x) = vol {
            v.SetMasterVolumeLevelScalar(x.clamp(0, 100) as f32 / 100.0, std::ptr::null()).map_err(|e| e.to_string())?;
        }
        if let Some(m) = mute {
            v.SetMute(m, std::ptr::null()).map_err(|e| e.to_string())?;
        }
    }
    Ok(())
}

// ---------------------------------------------------------------- conexiones (sin PowerShell)

#[derive(Serialize)]
pub struct Conn {
    pub ra: String,
    pub rp: u16,
    pub lp: u16,
    pub pid: u32,
    pub name: String,
    pub path: String,
    pub desc: String,
}

fn table(af: u32) -> Vec<u32> {
    table_of(af, TCP_TABLE_OWNER_PID_CONNECTIONS)
}

fn table_of(af: u32, class: windows::Win32::NetworkManagement::IpHelper::TCP_TABLE_CLASS) -> Vec<u32> {
    let mut size: u32 = 0;
    unsafe {
        let _ = GetExtendedTcpTable(None, &mut size, false, af, class, 0);
    }
    if size == 0 {
        return Vec::new();
    }
    let mut buf = vec![0u32; size as usize / 4 + 512];
    let mut size = (buf.len() * 4) as u32;
    let r = unsafe { GetExtendedTcpTable(Some(buf.as_mut_ptr() as *mut c_void), &mut size, false, af, class, 0) };
    if r != 0 {
        return Vec::new();
    }
    buf
}

/// Conexiones TCP establecidas hacia afuera, con el programa dueño de cada una.
pub fn conns() -> Vec<Conn> {
    let mut out: Vec<Conn> = Vec::new();
    let mut add = |ip: IpAddr, port: u16, lp: u16, pid: u32| {
        if ip.is_loopback() || ip.is_unspecified() {
            return;
        }
        let path = if pid == 4 { String::new() } else { exe_of(pid) };
        let name = if pid == 4 {
            "System".to_string()
        } else {
            std::path::Path::new(&path).file_stem().map(|s| s.to_string_lossy().to_string()).unwrap_or_else(|| format!("proceso {pid}"))
        };
        out.push(Conn { ra: ip.to_string(), rp: port, lp, pid, desc: name.clone(), name, path });
    };
    let b4 = table(AF_INET.0 as u32);
    if !b4.is_empty() {
        unsafe {
            let t = &*(b4.as_ptr() as *const MIB_TCPTABLE_OWNER_PID);
            let rows: &[MIB_TCPROW_OWNER_PID] = std::slice::from_raw_parts(t.table.as_ptr(), t.dwNumEntries as usize);
            for r in rows.iter().filter(|r| r.dwState == 5) {
                add(IpAddr::V4(Ipv4Addr::from(u32::from_be(r.dwRemoteAddr))), u16::from_be(r.dwRemotePort as u16), u16::from_be(r.dwLocalPort as u16), r.dwOwningPid);
            }
        }
    }
    let b6 = table(AF_INET6.0 as u32);
    if !b6.is_empty() {
        unsafe {
            let t = &*(b6.as_ptr() as *const MIB_TCP6TABLE_OWNER_PID);
            let rows: &[MIB_TCP6ROW_OWNER_PID] = std::slice::from_raw_parts(t.table.as_ptr(), t.dwNumEntries as usize);
            for r in rows.iter().filter(|r| r.dwState == 5) {
                let v6 = Ipv6Addr::from(r.ucRemoteAddr);
                let ip = v6.to_ipv4_mapped().map(IpAddr::V4).unwrap_or(IpAddr::V6(v6));
                add(ip, u16::from_be(r.dwRemotePort as u16), u16::from_be(r.dwLocalPort as u16), r.dwOwningPid);
            }
        }
    }
    out
}

/// Puertos TCP escuchando: (dirección local, puerto, pid).
pub fn listeners() -> Vec<(IpAddr, u16, u32)> {
    use windows::Win32::NetworkManagement::IpHelper::TCP_TABLE_OWNER_PID_LISTENER;
    let mut out = Vec::new();
    let b4 = table_of(AF_INET.0 as u32, TCP_TABLE_OWNER_PID_LISTENER);
    if !b4.is_empty() {
        unsafe {
            let t = &*(b4.as_ptr() as *const MIB_TCPTABLE_OWNER_PID);
            for r in std::slice::from_raw_parts(t.table.as_ptr(), t.dwNumEntries as usize) {
                out.push((IpAddr::V4(Ipv4Addr::from(u32::from_be(r.dwLocalAddr))), u16::from_be(r.dwLocalPort as u16), r.dwOwningPid));
            }
        }
    }
    let b6 = table_of(AF_INET6.0 as u32, TCP_TABLE_OWNER_PID_LISTENER);
    if !b6.is_empty() {
        unsafe {
            let t = &*(b6.as_ptr() as *const MIB_TCP6TABLE_OWNER_PID);
            for r in std::slice::from_raw_parts(t.table.as_ptr(), t.dwNumEntries as usize) {
                out.push((IpAddr::V6(Ipv6Addr::from(r.ucLocalAddr)), u16::from_be(r.dwLocalPort as u16), r.dwOwningPid));
            }
        }
    }
    out
}

/// Puertos UDP abiertos: (dirección local, puerto, pid).
pub fn udp_listeners() -> Vec<(IpAddr, u16, u32)> {
    use windows::Win32::NetworkManagement::IpHelper::{GetExtendedUdpTable, MIB_UDP6TABLE_OWNER_PID, MIB_UDPTABLE_OWNER_PID, UDP_TABLE_OWNER_PID};
    fn tbl(af: u32) -> Vec<u32> {
        let mut size: u32 = 0;
        unsafe {
            let _ = GetExtendedUdpTable(None, &mut size, false, af, UDP_TABLE_OWNER_PID, 0);
        }
        if size == 0 {
            return Vec::new();
        }
        let mut buf = vec![0u32; size as usize / 4 + 512];
        let mut size = (buf.len() * 4) as u32;
        let r = unsafe { GetExtendedUdpTable(Some(buf.as_mut_ptr() as *mut c_void), &mut size, false, af, UDP_TABLE_OWNER_PID, 0) };
        if r != 0 {
            return Vec::new();
        }
        buf
    }
    let mut out = Vec::new();
    let b4 = tbl(AF_INET.0 as u32);
    if !b4.is_empty() {
        unsafe {
            let t = &*(b4.as_ptr() as *const MIB_UDPTABLE_OWNER_PID);
            for r in std::slice::from_raw_parts(t.table.as_ptr(), t.dwNumEntries as usize) {
                out.push((IpAddr::V4(Ipv4Addr::from(u32::from_be(r.dwLocalAddr))), u16::from_be(r.dwLocalPort as u16), r.dwOwningPid));
            }
        }
    }
    let b6 = tbl(AF_INET6.0 as u32);
    if !b6.is_empty() {
        unsafe {
            let t = &*(b6.as_ptr() as *const MIB_UDP6TABLE_OWNER_PID);
            for r in std::slice::from_raw_parts(t.table.as_ptr(), t.dwNumEntries as usize) {
                out.push((IpAddr::V6(Ipv6Addr::from(r.ucLocalAddr)), u16::from_be(r.dwLocalPort as u16), r.dwOwningPid));
            }
        }
    }
    out
}
