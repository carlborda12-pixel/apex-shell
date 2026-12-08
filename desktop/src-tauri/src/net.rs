//! Pedidos http hechos desde Rust: la interfaz no puede consultar otros sitios por
//! las reglas de CORS del navegador, y así además controlamos redirecciones y tamaños.

use base64::Engine;
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::time::{Duration, Instant};

#[derive(Deserialize)]
pub struct HttpReq {
    pub url: String,
    pub method: Option<String>,
    pub headers: Option<HashMap<String, String>>,
    pub body: Option<String>,
    pub follow: Option<bool>,
    pub max: Option<usize>,
    pub timeout: Option<u64>,
}

#[derive(Serialize)]
pub struct HttpRes {
    pub status: u16,
    pub url: String,
    pub headers: HashMap<String, Vec<String>>,
    /// cuerpo en base64 (puede ser binario)
    pub body: String,
    pub ms: u64,
}

const UA: &str = "ApexDeck/1.0 (Windows; ApexTech)";

fn client(follow: bool, timeout: u64) -> Result<reqwest::Client, String> {
    reqwest::Client::builder()
        .redirect(if follow { reqwest::redirect::Policy::limited(8) } else { reqwest::redirect::Policy::none() })
        .timeout(Duration::from_secs(timeout.clamp(2, 60)))
        .connect_timeout(Duration::from_secs(8))
        .user_agent(UA)
        .build()
        .map_err(|e| e.to_string())
}

pub async fn http(req: HttpReq) -> Result<HttpRes, String> {
    let lower = req.url.to_ascii_lowercase();
    if !(lower.starts_with("https://") || lower.starts_with("http://")) {
        return Err("solo http y https".into());
    }
    let c = client(req.follow.unwrap_or(true), req.timeout.unwrap_or(12))?;
    let method = reqwest::Method::from_bytes(req.method.as_deref().unwrap_or("GET").to_ascii_uppercase().as_bytes()).map_err(|e| e.to_string())?;
    let mut rb = c.request(method, &req.url);
    if let Some(h) = &req.headers {
        for (k, v) in h {
            rb = rb.header(k.as_str(), v.as_str());
        }
    }
    if let Some(b) = req.body {
        rb = rb.body(b);
    }
    let t0 = Instant::now();
    let mut resp = rb.send().await.map_err(|e| {
        if e.is_timeout() { "tiempo de espera agotado".to_string() } else if e.is_connect() { "no se pudo conectar".to_string() } else { e.to_string() }
    })?;
    let ms = t0.elapsed().as_millis() as u64;
    let status = resp.status().as_u16();
    let url = resp.url().to_string();
    let mut headers: HashMap<String, Vec<String>> = HashMap::new();
    for (k, v) in resp.headers() {
        headers.entry(k.as_str().to_ascii_lowercase()).or_default().push(String::from_utf8_lossy(v.as_bytes()).to_string());
    }
    let max = req.max.unwrap_or(512 * 1024).min(8 * 1024 * 1024);
    let mut body: Vec<u8> = Vec::new();
    while body.len() < max {
        match resp.chunk().await {
            Ok(Some(ch)) => body.extend_from_slice(&ch[..ch.len().min(max - body.len())]),
            _ => break,
        }
    }
    Ok(HttpRes { status, url, headers, body: base64::engine::general_purpose::STANDARD.encode(&body), ms })
}

#[derive(Serialize)]
pub struct Speed {
    pub bytes: u64,
    pub secs: f64,
}

/// Descarga hasta `bytes` o 10 segundos y mide.
pub async fn speed_down(bytes: u64) -> Result<Speed, String> {
    let c = client(true, 30)?;
    let t0 = Instant::now();
    let mut resp = c.get(format!("https://speed.cloudflare.com/__down?bytes={}", bytes.min(100_000_000))).send().await.map_err(|e| e.to_string())?;
    let mut got = 0u64;
    while let Ok(Some(ch)) = resp.chunk().await {
        got += ch.len() as u64;
        if t0.elapsed() > Duration::from_secs(10) {
            break;
        }
    }
    Ok(Speed { bytes: got, secs: t0.elapsed().as_secs_f64() })
}

/// Sube `bytes` al azar y mide.
pub async fn speed_up(bytes: u64) -> Result<Speed, String> {
    use rand::RngCore;
    let mut data = vec![0u8; bytes.min(20_000_000) as usize];
    rand::thread_rng().fill_bytes(&mut data);
    let n = data.len() as u64;
    let c = client(true, 30)?;
    let t0 = Instant::now();
    c.post("https://speed.cloudflare.com/__up").body(data).send().await.map_err(|e| e.to_string())?;
    Ok(Speed { bytes: n, secs: t0.elapsed().as_secs_f64() })
}

/// Latencia: varios pedidos chicos, devuelve los milisegundos de cada uno.
pub async fn latency(n: u32) -> Result<Vec<u64>, String> {
    let c = client(true, 10)?;
    let mut out = Vec::new();
    for _ in 0..n.clamp(2, 10) {
        let t0 = Instant::now();
        let r = c.get("https://speed.cloudflare.com/__down?bytes=0").send().await.map_err(|e| e.to_string())?;
        let _ = r.bytes().await;
        out.push(t0.elapsed().as_millis() as u64);
    }
    Ok(out)
}
