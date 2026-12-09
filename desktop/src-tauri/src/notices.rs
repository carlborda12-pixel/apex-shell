//! Centro de notificaciones: avisos de la bandeja (globos de las apps) y alertas de Apex
//! (monitor de sistemas, vigilancia). En modo interfaz los muestra la barra; si no, también
//! salen como notificación de Windows.

use serde::Serialize;
use std::collections::VecDeque;
use std::sync::Mutex;
use tauri::{AppHandle, Emitter};
use tauri_plugin_notification::NotificationExt;

#[derive(Serialize, Clone)]
pub struct Notice {
    pub id: u64,
    pub at: u64,
    pub app: String,
    pub title: String,
    pub text: String,
    pub source: String,
}

static LIST: Mutex<VecDeque<Notice>> = Mutex::new(VecDeque::new());
static NEXT: Mutex<u64> = Mutex::new(1);

pub fn push(app: &AppHandle, from: &str, title: &str, text: &str, source: &str) {
    let id = {
        let mut n = NEXT.lock().unwrap();
        *n += 1;
        *n
    };
    let at = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_millis() as u64).unwrap_or(0);
    let n = Notice {
        id,
        at,
        app: from.chars().take(80).collect(),
        title: title.chars().take(120).collect(),
        text: text.chars().take(400).collect(),
        source: source.to_string(),
    };
    {
        let mut l = LIST.lock().unwrap();
        l.push_front(n.clone());
        l.truncate(100);
    }
    let _ = app.emit("notice", &n);
    if !crate::shell::active() {
        let t = if n.title.is_empty() { n.app.clone() } else { n.title.clone() };
        let _ = app.notification().builder().title(t).body(n.text.clone()).show();
    }
}

pub fn list() -> Vec<Notice> {
    LIST.lock().unwrap().iter().cloned().collect()
}

pub fn clear(id: Option<u64>) {
    let mut l = LIST.lock().unwrap();
    match id {
        Some(i) => l.retain(|n| n.id != i),
        None => l.clear(),
    }
}
