// Apex Deck · ApexTech
// Escudo del PC, conexiones por país, lab de seguridad, auditoría de sistemas,
// monitor y lanzador (Alt+Espacio). La interfaz es html/js; acá solo hay comandos
// fijos y el manejo de ventanas, bandeja y atajos.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod net;
mod notices;
mod ps;
mod shell;
mod tray;
mod update;
mod procs;
mod watch;
mod link;
mod explorer;
mod netmon;

use std::fs;
use std::path::PathBuf;
use tauri::menu::{Menu, MenuItem};
use tauri::tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
use tauri::{AppHandle, Emitter, Manager, RunEvent, WebviewUrl, WebviewWindowBuilder, WindowEvent};
use tauri_plugin_dialog::DialogExt;
use tauri_plugin_global_shortcut::{Code, GlobalShortcutExt, Modifiers, Shortcut, ShortcutState};

// ---------------------------------------------------------------- comandos

#[tauri::command]
async fn run_ps(name: String, args: Vec<String>) -> Result<String, String> {
    tauri::async_runtime::spawn_blocking(move || ps::run(&name, &args)).await.map_err(|e| e.to_string())?
}

#[tauri::command]
async fn http(req: net::HttpReq) -> Result<net::HttpRes, String> {
    net::http(req).await
}

#[tauri::command]
async fn speed_down(bytes: u64) -> Result<net::Speed, String> {
    net::speed_down(bytes).await
}

#[tauri::command]
async fn speed_up(bytes: u64) -> Result<net::Speed, String> {
    net::speed_up(bytes).await
}

#[tauri::command]
async fn latency(n: u32) -> Result<Vec<u64>, String> {
    net::latency(n).await
}

/// Avisos de Apex: van al centro de notificaciones (y a Windows si el Explorador es la interfaz).
#[tauri::command]
fn notify(app: AppHandle, title: String, body: String) {
    notices::push(&app, "apex deck", &title, &body, "apex");
}

#[tauri::command]
fn notices_list() -> Vec<notices::Notice> {
    notices::list()
}

#[tauri::command]
fn notices_clear(id: Option<u64>) {
    notices::clear(id);
}

#[tauri::command]
fn shell_ws(app: AppHandle, action: String, n: u8, hwnd: Option<isize>) -> u8 {
    match (action.as_str(), hwnd) {
        ("move", Some(h)) => shell::ws_move(h, n),
        ("switch", _) => {
            let a = app.clone();
            std::thread::spawn(move || shell::ws_switch(&a, n));
        }
        _ => {}
    }
    shell::ws_current()
}

#[tauri::command]
async fn capture() -> Result<String, String> {
    tauri::async_runtime::spawn_blocking(shell::capture).await.map_err(|e| e.to_string())?
}

#[tauri::command]
async fn update_check(app: AppHandle) -> Result<Option<update::Update>, String> {
    update::check(&app.package_info().version.to_string()).await
}

/// Instala la versión nueva: Apex se cierra, se instala en silencio y vuelve a abrir solo.
#[tauri::command]
async fn update_install(app: AppHandle, u: update::Update) -> Result<(), String> {
    update::install(u, shell::active()).await?;
    if shell::active() {
        shell::full_work_area();
        tray::stop();
    }
    app.exit(0);
    Ok(())
}

#[tauri::command]
async fn procs_list() -> Result<Vec<procs::Proc>, String> {
    tauri::async_runtime::spawn_blocking(procs::list).await.map_err(|e| e.to_string())
}

#[tauri::command]
fn proc_kill(pid: u32, name: String) -> Result<(), String> {
    procs::kill(pid, &name)
}

/// Abre el explorador de archivos con el programa seleccionado.
#[tauri::command]
async fn proc_reveal(path: String) -> Result<(), String> {
    if !std::path::Path::new(&path).is_file() {
        return Err("no se encontró el archivo".into());
    }
    tauri::async_runtime::spawn_blocking(move || shell::shell_open("explorer.exe", &format!("/select,\"{path}\""))).await.map_err(|e| e.to_string())?
}

#[tauri::command]
async fn file_sha256(path: String) -> Result<String, String> {
    tauri::async_runtime::spawn_blocking(move || procs::file_sha256(&path)).await.map_err(|e| e.to_string())?
}

#[tauri::command]
fn link_status(app: AppHandle) -> link::Status {
    link::status(&app)
}

#[tauri::command]
async fn link_enable(app: AppHandle, on: bool) -> Result<link::Status, String> {
    tauri::async_runtime::spawn_blocking(move || link::enable(&app, on)).await.map_err(|e| e.to_string())?
}

#[tauri::command]
fn link_reset(app: AppHandle) -> link::Status {
    link::reset(&app)
}

#[tauri::command]
fn link_send(kind: String, value: String) {
    link::send_to_phone(&kind, &value);
}

#[derive(serde::Serialize)]
struct NetLive {
    conns: Vec<netmon::Live>,
    programs: Vec<netmon::Program>,
}

#[tauri::command]
fn net_live() -> NetLive {
    let (conns, programs) = netmon::live();
    NetLive { conns, programs }
}

#[derive(serde::Serialize)]
struct NetHistory {
    learn_until: u64,
    recs: Vec<netmon::Rec>,
}

#[tauri::command]
fn net_history() -> NetHistory {
    let (learn_until, recs) = netmon::history();
    NetHistory { learn_until, recs }
}

#[tauri::command]
fn net_history_clear() {
    netmon::clear_history();
}

#[tauri::command]
async fn net_exposure() -> Result<Vec<netmon::Exposed>, String> {
    tauri::async_runtime::spawn_blocking(netmon::exposure).await.map_err(|e| e.to_string())
}

#[tauri::command]
fn tray_items() -> Vec<tray::TrayItem> {
    tray::items()
}

#[tauri::command]
fn tray_click(key: String, button: String) -> Result<(), String> {
    tray::click(&key, &button)
}

#[tauri::command]
async fn pick_file(app: AppHandle) -> Option<String> {
    app.dialog().file().blocking_pick_file().and_then(|p| p.into_path().ok()).map(|p| p.to_string_lossy().to_string())
}

/// Abre una app del menú inicio, una página de ajustes de windows, un link web o un acceso del sistema.
/// Usa el shell de Windows directamente, así funciona también sin el Explorador.
#[tauri::command]
async fn open_target(kind: String, target: String, name: Option<String>) -> Result<(), String> {
    tauri::async_runtime::spawn_blocking(move || open_target_sync(&kind, target, name.unwrap_or_default())).await.map_err(|e| e.to_string())?
}

fn open_target_sync(kind: &str, target: String, name: String) -> Result<(), String> {
    match kind {
        "app" => shell::open_app(&target, &name),
        "sys" => shell::open_sys(&target),
        "uri" => {
            let t = target.to_ascii_lowercase();
            let ok = ["https://", "http://", "ms-settings:", "windowsdefender:", "ms-availablenetworks:"].iter().any(|p| t.starts_with(p));
            if !ok {
                return Err("destino no permitido".into());
            }
            shell::shell_open(&target, "")
        }
        _ => Err("tipo desconocido".into()),
    }
}

/// Arranque con windows: usa la ruta real del ejecutable.
#[tauri::command]
async fn autostart(mode: String) -> Result<String, String> {
    let exe = std::env::current_exe().map_err(|e| e.to_string())?.to_string_lossy().to_string();
    tauri::async_runtime::spawn_blocking(move || ps::run("autostart", &[exe, mode])).await.map_err(|e| e.to_string())?
}

fn store_path(app: &AppHandle, key: &str) -> Result<PathBuf, String> {
    if key.is_empty() || !key.chars().all(|c| c.is_ascii_alphanumeric() || c == '_' || c == '-') {
        return Err("clave inválida".into());
    }
    let dir = app.path().app_data_dir().map_err(|e| e.to_string())?;
    fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
    Ok(dir.join(format!("{key}.json")))
}

/// Guardado simple en la carpeta de datos de la app (historial, catálogo de cve, sistemas).
#[tauri::command]
async fn store_get(app: AppHandle, key: String) -> Result<Option<String>, String> {
    let p = store_path(&app, &key)?;
    tauri::async_runtime::spawn_blocking(move || fs::read_to_string(p).ok()).await.map_err(|e| e.to_string())
}

#[tauri::command]
async fn store_set(app: AppHandle, key: String, value: String) -> Result<(), String> {
    let p = store_path(&app, &key)?;
    // se escribe a un archivo temporal y se renombra: si se corta la luz no queda un json a medias
    tauri::async_runtime::spawn_blocking(move || {
        let tmp = p.with_extension("json.tmp");
        fs::write(&tmp, value).and_then(|_| fs::rename(&tmp, &p)).map_err(|e| e.to_string())
    })
    .await
    .map_err(|e| e.to_string())?
}

#[tauri::command]
fn show_main(app: AppHandle, page: Option<String>) {
    if let Some(l) = app.get_webview_window("launcher") {
        let _ = l.hide();
    }
    if let Some(w) = app.get_webview_window("main") {
        let _ = w.unminimize();
        let _ = w.show();
        let _ = w.set_focus();
    }
    if let Some(p) = page {
        let _ = app.emit_to("main", "goto", p);
    }
}

#[tauri::command]
fn launcher_toggle(app: AppHandle) {
    toggle_launcher(&app);
}

#[tauri::command]
fn hide_launcher(app: AppHandle) {
    if let Some(l) = app.get_webview_window("launcher") {
        let _ = l.hide();
    }
}

/// Salir. En modo interfaz, salir siempre devuelve el Explorador de Windows.
#[tauri::command]
fn quit_app(app: AppHandle) {
    if shell::active() {
        shell::restore_explorer();
    }
    app.exit(0);
}

// ---------------------------------------------------------------- modo interfaz

#[tauri::command]
fn shell_tasks() -> Vec<shell::Task> {
    shell::tasks()
}

#[tauri::command]
async fn shell_icon(hwnd: isize, exe: String) -> Option<shell::Icon> {
    tauri::async_runtime::spawn_blocking(move || shell::icon(hwnd, &exe)).await.ok().flatten()
}

#[tauri::command]
fn shell_window(action: String, hwnd: isize) {
    match action.as_str() {
        "activate" => shell::activate(hwnd),
        "minimize" => shell::minimize(hwnd),
        "close" => shell::close(hwnd),
        _ => {}
    }
}

#[tauri::command]
async fn shell_desktop() {
    let _ = tauri::async_runtime::spawn_blocking(shell::toggle_desktop).await;
}

#[tauri::command]
fn shell_bar_panel(app: AppHandle, window: tauri::WebviewWindow, px: u32) {
    shell::bar_panel(&app, window.label(), px);
}

#[tauri::command]
async fn shell_sys() -> Result<shell::Sys, String> {
    tauri::async_runtime::spawn_blocking(shell::sys).await.map_err(|e| e.to_string())
}

#[tauri::command]
async fn shell_volume(vol: Option<i32>, mute: Option<bool>) -> Result<(), String> {
    tauri::async_runtime::spawn_blocking(move || shell::set_volume(vol, mute)).await.map_err(|e| e.to_string())?
}

#[tauri::command]
async fn shell_power(action: String) -> Result<(), String> {
    tauri::async_runtime::spawn_blocking(move || shell::power(&action)).await.map_err(|e| e.to_string())?
}

#[derive(serde::Serialize)]
struct ShellStatus {
    active: bool,
    registered: bool,
}

#[tauri::command]
async fn shell_status() -> ShellStatus {
    let registered = tauri::async_runtime::spawn_blocking(shell::registered).await.unwrap_or(false);
    ShellStatus { active: shell::active(), registered }
}

/// now = true: cambia ya (cierra el Explorador); false: desde el próximo inicio de sesión.
#[tauri::command]
async fn shell_enable(app: AppHandle, now: bool) -> Result<(), String> {
    tauri::async_runtime::spawn_blocking(move || if now { shell::switch_now(&app) } else { shell::register() }).await.map_err(|e| e.to_string())?
}

#[tauri::command]
async fn shell_disable(app: AppHandle) {
    let _ = tauri::async_runtime::spawn_blocking(move || {
        if shell::active() {
            shell::restore_explorer();
            app.exit(0);
        } else {
            shell::unregister();
        }
    })
    .await;
}

/// Archivos, carpetas y accesos directos que había en el escritorio de Windows.
#[tauri::command]
async fn desktop_items() -> Result<Vec<shell::DeskItem>, String> {
    tauri::async_runtime::spawn_blocking(shell::desktop_items).await.map_err(|e| e.to_string())
}

#[tauri::command]
async fn desktop_icon(path: String) -> Option<shell::Icon> {
    tauri::async_runtime::spawn_blocking(move || shell::file_icon(&path)).await.ok().flatten()
}

#[tauri::command]
async fn desktop_open(path: String) -> Result<(), String> {
    tauri::async_runtime::spawn_blocking(move || shell::open_desktop_item(&path)).await.map_err(|e| e.to_string())?
}

/// Abre un panel de la barra (red, batería, escudo…) desde otra ventana, por ejemplo el lanzador.
#[tauri::command]
fn bar_open(app: AppHandle, panel: String) {
    if let Some(b) = app.get_webview_window("bar") {
        let _ = b.set_focus();
    }
    let _ = app.emit_to("bar", "open-panel", panel);
}

/// Conexiones de red leídas directo de Windows (sin abrir PowerShell).
#[tauri::command]
async fn net_conns() -> Result<Vec<shell::Conn>, String> {
    tauri::async_runtime::spawn_blocking(shell::conns).await.map_err(|e| e.to_string())
}

// ---------------------------------------------------------------- ventanas

pub(crate) fn toggle_launcher(app: &AppHandle) {
    if let Some(l) = app.get_webview_window("launcher") {
        if l.is_visible().unwrap_or(false) {
            let _ = l.hide();
        } else {
            let _ = l.center();
            let _ = l.show();
            let _ = l.set_focus();
            let _ = app.emit_to("launcher", "launcher-open", ());
        }
    }
}

fn main() {
    shell::install_panic_guard();
    // modo interfaz: Windows arranca Apex en lugar del Explorador
    let shell_mode = std::env::args().any(|a| a == "--shell");
    if shell_mode && shell::shift_held() {
        // Shift al iniciar sesión: volver al Windows de siempre
        shell::restore_explorer();
        return;
    }
    if shell_mode {
        // versiones anteriores reemplazaban al Explorador: ahora corre escondido detrás de Apex
        if !shell::explorer_shell_running() {
            shell::migrate_from_replace();
            let _ = std::process::Command::new("explorer.exe").spawn();
        }
        explorer::set_overlay(explorer::wait_for_explorer(25));
        shell::mark_active();
    }

    let alt_space = Shortcut::new(Some(Modifiers::ALT), Code::Space);
    let rescue = Shortcut::new(Some(Modifiers::CONTROL | Modifiers::ALT | Modifiers::SHIFT), Code::KeyE);
    let app = tauri::Builder::default()
        .plugin(tauri_plugin_single_instance::init(|app, args, _cwd| {
            if !args.iter().any(|a| a == "--shell") {
                show_main(app.clone(), None)
            }
        }))
        .plugin(tauri_plugin_notification::init())
        .plugin(tauri_plugin_dialog::init())
        .plugin(
            tauri_plugin_global_shortcut::Builder::new()
                .with_handler(move |app, shortcut, event| {
                    if event.state() != ShortcutState::Pressed {
                        return;
                    }
                    if shortcut == &alt_space {
                        toggle_launcher(app);
                    } else if shortcut == &rescue && shell::active() {
                        shell::restore_explorer();
                        app.exit(0);
                    }
                })
                .build(),
        )
        .setup(move |app| {
            // lanzador: ventana chica sin bordes, siempre arriba, oculta hasta Alt+Espacio (o la tecla Windows)
            let launcher = WebviewWindowBuilder::new(app, "launcher", WebviewUrl::App("launcher.html".into()))
                .title("Apex")
                .inner_size(680.0, 460.0)
                .decorations(false)
                .always_on_top(true)
                .skip_taskbar(true)
                .resizable(false)
                .visible(false)
                .center()
                .build()?;
            if let Err(e) = app.global_shortcut().register(alt_space) {
                eprintln!("no se pudo registrar Alt+Espacio: {e}");
            }
            watch::start(app.handle().clone());
            link::start(app.handle().clone());
            netmon::start(app.handle().clone());

            if shell_mode {
                let _ = app.global_shortcut().register(rescue);
                if let Some(w) = app.get_webview_window("main") {
                    let _ = w.hide();
                }
                let desk = WebviewWindowBuilder::new(app, "desk", WebviewUrl::App("desk.html".into()))
                    .title("Apex escritorio")
                    .decorations(false)
                    .skip_taskbar(true)
                    .resizable(false)
                    .shadow(false)
                    .focused(false)
                    .background_color(tauri::window::Color(2, 8, 6, 255))
                    .build()?;
                let bar = WebviewWindowBuilder::new(app, "bar", WebviewUrl::App("bar.html".into()))
                    .title("Apex barra")
                    .inner_size(1200.0, shell::BAR_H)
                    .decorations(false)
                    .always_on_top(true)
                    .skip_taskbar(true)
                    .resizable(false)
                    .shadow(false)
                    .focused(false)
                    .transparent(true)
                    .build()?;
                for w in [&launcher, &desk, &bar] {
                    shell::remember_own(w);
                }
                shell::start(app.handle());
                return Ok(());
            }

            // bandeja del sistema (solo con el Explorador: sin él no hay bandeja)
            let open = MenuItem::with_id(app, "open", "Abrir Apex Deck", true, None::<&str>)?;
            let launch = MenuItem::with_id(app, "launcher", "Lanzador (Alt+Espacio)", true, None::<&str>)?;
            let quit = MenuItem::with_id(app, "quit", "Salir", true, None::<&str>)?;
            let menu = Menu::with_items(app, &[&open, &launch, &quit])?;
            let mut tray = TrayIconBuilder::new().menu(&menu).tooltip("Apex Deck").show_menu_on_left_click(false);
            if let Some(icon) = app.default_window_icon() {
                tray = tray.icon(icon.clone());
            }
            tray.on_menu_event(|app, event| match event.id.as_ref() {
                "open" => show_main(app.clone(), None),
                "launcher" => toggle_launcher(app),
                "quit" => app.exit(0),
                _ => {}
            })
            .on_tray_icon_event(|tray, event| {
                if let TrayIconEvent::Click { button: MouseButton::Left, button_state: MouseButtonState::Up, .. } = event {
                    show_main(tray.app_handle().clone(), None);
                }
            })
            .build(app)?;

            // arranque con windows: empieza oculta en la bandeja
            if std::env::args().any(|a| a == "--hidden") {
                if let Some(w) = app.get_webview_window("main") {
                    let _ = w.hide();
                }
            }
            Ok(())
        })
        .on_window_event(|window, event| match event {
            // cerrar la ventana principal la manda a la bandeja (o a la barra); barra y escritorio no se cierran
            WindowEvent::CloseRequested { api, .. } => match window.label() {
                "main" => {
                    api.prevent_close();
                    let _ = window.hide();
                }
                l if l.starts_with("bar") || l.starts_with("desk") => api.prevent_close(),
                _ => {}
            },
            // el escritorio siempre queda atrás de todo
            WindowEvent::Focused(true) if window.label().starts_with("desk") => {
                if let Some(w) = window.app_handle().get_webview_window(window.label()) {
                    shell::send_to_back(&w);
                }
            }
            _ => {}
        })
        .invoke_handler(tauri::generate_handler![
            run_ps, http, speed_down, speed_up, latency, notify, pick_file, open_target, autostart, store_get, store_set, show_main,
            hide_launcher, launcher_toggle, quit_app, shell_tasks, shell_icon, shell_window, shell_desktop, shell_bar_panel, shell_sys, shell_volume,
            shell_power, shell_status, shell_enable, shell_disable, net_conns, desktop_items, desktop_icon, desktop_open, bar_open, notices_list, notices_clear, tray_items, tray_click, shell_ws, capture, update_check, update_install, procs_list, proc_kill, proc_reveal, file_sha256, link_status, link_enable, link_reset, link_send, net_live, net_history, net_history_clear, net_exposure
        ])
        .build(tauri::generate_context!())
        .expect("no se pudo iniciar apex deck");
    app.run(|_app, event| {
        if let RunEvent::Exit = event {
            if shell::active() {
                shell::full_work_area();
            }
        }
    });
}
