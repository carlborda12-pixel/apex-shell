// Apex Deck · ApexTech
// Escudo del PC, conexiones por país, lab de seguridad, auditoría de sistemas,
// monitor y lanzador (Alt+Espacio). La interfaz es html/js; acá solo hay comandos
// fijos y el manejo de ventanas, bandeja y atajos.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod net;
mod ps;

use std::fs;
use std::path::PathBuf;
use tauri::menu::{Menu, MenuItem};
use tauri::tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
use tauri::{AppHandle, Emitter, Manager, WebviewUrl, WebviewWindowBuilder, WindowEvent};
use tauri_plugin_dialog::DialogExt;
use tauri_plugin_global_shortcut::{Code, GlobalShortcutExt, Modifiers, Shortcut, ShortcutState};
use tauri_plugin_notification::NotificationExt;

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

#[tauri::command]
fn notify(app: AppHandle, title: String, body: String) -> Result<(), String> {
    app.notification().builder().title(title).body(body).show().map_err(|e| e.to_string())
}

#[tauri::command]
async fn pick_file(app: AppHandle) -> Option<String> {
    app.dialog().file().blocking_pick_file().and_then(|p| p.into_path().ok()).map(|p| p.to_string_lossy().to_string())
}

/// Abre una app del menú inicio, una página de ajustes de windows o un link web.
#[tauri::command]
fn open_target(kind: String, target: String) -> Result<(), String> {
    let arg = match kind.as_str() {
        "app" => format!("shell:AppsFolder\\{target}"),
        "uri" => {
            let t = target.to_ascii_lowercase();
            let ok = ["https://", "http://", "ms-settings:", "windowsdefender:", "ms-availablenetworks:"].iter().any(|p| t.starts_with(p));
            if !ok {
                return Err("destino no permitido".into());
            }
            target
        }
        _ => return Err("tipo desconocido".into()),
    };
    std::process::Command::new("explorer.exe").arg(arg).spawn().map(|_| ()).map_err(|e| e.to_string())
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
fn store_get(app: AppHandle, key: String) -> Result<Option<String>, String> {
    let p = store_path(&app, &key)?;
    Ok(fs::read_to_string(p).ok())
}

#[tauri::command]
fn store_set(app: AppHandle, key: String, value: String) -> Result<(), String> {
    let p = store_path(&app, &key)?;
    fs::write(p, value).map_err(|e| e.to_string())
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
fn hide_launcher(app: AppHandle) {
    if let Some(l) = app.get_webview_window("launcher") {
        let _ = l.hide();
    }
}

#[tauri::command]
fn quit_app(app: AppHandle) {
    app.exit(0);
}

// ---------------------------------------------------------------- ventanas

fn toggle_launcher(app: &AppHandle) {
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
    let alt_space = Shortcut::new(Some(Modifiers::ALT), Code::Space);
    tauri::Builder::default()
        .plugin(tauri_plugin_single_instance::init(|app, _args, _cwd| show_main(app.clone(), None)))
        .plugin(tauri_plugin_notification::init())
        .plugin(tauri_plugin_dialog::init())
        .plugin(
            tauri_plugin_global_shortcut::Builder::new()
                .with_handler(move |app, shortcut, event| {
                    if shortcut == &alt_space && event.state() == ShortcutState::Pressed {
                        toggle_launcher(app);
                    }
                })
                .build(),
        )
        .setup(move |app| {
            // lanzador: ventana chica sin bordes, siempre arriba, oculta hasta Alt+Espacio
            WebviewWindowBuilder::new(app, "launcher", WebviewUrl::App("launcher.html".into()))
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

            // bandeja del sistema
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
        .on_window_event(|window, event| {
            // cerrar la ventana principal la manda a la bandeja (el monitor sigue andando)
            if let WindowEvent::CloseRequested { api, .. } = event {
                if window.label() == "main" {
                    api.prevent_close();
                    let _ = window.hide();
                }
            }
        })
        .invoke_handler(tauri::generate_handler![
            run_ps, http, speed_down, speed_up, latency, notify, pick_file, open_target, autostart, store_get, store_set, show_main,
            hide_launcher, quit_app
        ])
        .run(tauri::generate_context!())
        .expect("no se pudo iniciar apex deck");
}
