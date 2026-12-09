//! Actualización automática desde GitHub Releases (las versiones "deck-v…").
//! Solo se aceptan descargas del repositorio de ApexTech y el instalador se verifica con su sha256.

use serde::{Deserialize, Serialize};
use std::os::windows::process::CommandExt;

const API: &str = "https://api.github.com/repos/carlborda12-pixel/apex-shell/releases?per_page=30";
const DL_PREFIX: &str = "https://github.com/carlborda12-pixel/apex-shell/releases/download/";

#[derive(Serialize, Deserialize, Clone)]
pub struct Update {
    pub version: String,
    pub tag: String,
    pub url: String,
    pub sha_url: String,
    pub date: String,
}

fn parse(v: &str) -> (u32, u32, u32) {
    let mut it = v.trim_start_matches('v').split('.').map(|x| x.parse::<u32>().unwrap_or(0));
    (it.next().unwrap_or(0), it.next().unwrap_or(0), it.next().unwrap_or(0))
}

fn client() -> Result<reqwest::Client, String> {
    reqwest::Client::builder()
        .user_agent("ApexDeck-updater")
        .timeout(std::time::Duration::from_secs(60))
        .build()
        .map_err(|e| e.to_string())
}

/// Busca una versión más nueva que la instalada. None = ya está al día.
pub async fn check(current: &str) -> Result<Option<Update>, String> {
    let txt = client()?.get(API).send().await.map_err(|e| e.to_string())?.text().await.map_err(|e| e.to_string())?;
    let rels: serde_json::Value = serde_json::from_str(&txt).map_err(|e| e.to_string())?;
    let mut best: Option<Update> = None;
    for r in rels.as_array().cloned().unwrap_or_default() {
        let tag = r["tag_name"].as_str().unwrap_or("");
        if !tag.starts_with("deck-v") || r["draft"].as_bool().unwrap_or(false) {
            continue;
        }
        let ver = tag.trim_start_matches("deck-v").split("-build").next().unwrap_or("").to_string();
        let assets = r["assets"].as_array().cloned().unwrap_or_default();
        let find = |suffix: &str| {
            assets.iter().filter_map(|a| a["browser_download_url"].as_str()).find(|u| u.ends_with(suffix) && u.starts_with(DL_PREFIX)).map(String::from)
        };
        let (Some(url), Some(sha_url)) = (find("-setup.exe"), find("-setup.exe.sha256")) else { continue };
        if parse(&ver) > parse(current) && best.as_ref().map(|b| parse(&ver) > parse(&b.version)).unwrap_or(true) {
            best = Some(Update { version: ver, tag: tag.to_string(), url, sha_url, date: r["published_at"].as_str().unwrap_or("").to_string() });
        }
    }
    Ok(best)
}

/// Baja el instalador, lo verifica, lo ejecuta en silencio y vuelve a abrir Apex Deck.
pub async fn install(u: Update, shell_mode: bool) -> Result<(), String> {
    if !u.url.starts_with(DL_PREFIX) || !u.sha_url.starts_with(DL_PREFIX) {
        return Err("origen de la actualización no permitido".into());
    }
    let c = client()?;
    let sha_txt = c.get(&u.sha_url).send().await.map_err(|e| e.to_string())?.text().await.map_err(|e| e.to_string())?;
    let want = sha_txt.split_whitespace().next().unwrap_or("").to_ascii_lowercase();
    if want.len() != 64 {
        return Err("el archivo de verificación no es válido".into());
    }
    let bytes = c.get(&u.url).send().await.map_err(|e| e.to_string())?.bytes().await.map_err(|e| e.to_string())?;
    let got = sha256_hex(&bytes);
    if got != want {
        return Err("el instalador descargado no coincide con su sha256: no se instaló".into());
    }
    let path = std::env::temp_dir().join(format!("ApexDeck-{}-setup.exe", u.version));
    std::fs::write(&path, &bytes).map_err(|e| e.to_string())?;
    let exe = std::env::current_exe().map_err(|e| e.to_string())?;
    let flag = if shell_mode { "--shell" } else { "" };
    // espera a que Apex se cierre, instala sin preguntar y lo vuelve a abrir
    let line = format!(
        "/c ping -n 3 127.0.0.1 >nul & \"{}\" /S & start \"\" \"{}\" {}",
        path.to_string_lossy(),
        exe.to_string_lossy(),
        flag
    );
    std::process::Command::new("cmd.exe").raw_arg(line).creation_flags(0x0800_0000).spawn().map_err(|e| e.to_string())?;
    Ok(())
}

/// sha256 sin dependencias extra (FIPS 180-4).
pub fn sha256_hex(data: &[u8]) -> String {
    const K: [u32; 64] = [
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5, 0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3,
        0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174, 0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967, 0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13,
        0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85, 0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3, 0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208,
        0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
    ];
    let mut h: [u32; 8] = [0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19];
    let mut msg = data.to_vec();
    let bits = (data.len() as u64).wrapping_mul(8);
    msg.push(0x80);
    while msg.len() % 64 != 56 {
        msg.push(0);
    }
    msg.extend_from_slice(&bits.to_be_bytes());
    for chunk in msg.chunks(64) {
        let mut w = [0u32; 64];
        for i in 0..16 {
            w[i] = u32::from_be_bytes([chunk[4 * i], chunk[4 * i + 1], chunk[4 * i + 2], chunk[4 * i + 3]]);
        }
        for i in 16..64 {
            let s0 = w[i - 15].rotate_right(7) ^ w[i - 15].rotate_right(18) ^ (w[i - 15] >> 3);
            let s1 = w[i - 2].rotate_right(17) ^ w[i - 2].rotate_right(19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16].wrapping_add(s0).wrapping_add(w[i - 7]).wrapping_add(s1);
        }
        let mut v = h;
        for i in 0..64 {
            let s1 = v[4].rotate_right(6) ^ v[4].rotate_right(11) ^ v[4].rotate_right(25);
            let ch = (v[4] & v[5]) ^ (!v[4] & v[6]);
            let t1 = v[7].wrapping_add(s1).wrapping_add(ch).wrapping_add(K[i]).wrapping_add(w[i]);
            let s0 = v[0].rotate_right(2) ^ v[0].rotate_right(13) ^ v[0].rotate_right(22);
            let maj = (v[0] & v[1]) ^ (v[0] & v[2]) ^ (v[1] & v[2]);
            let t2 = s0.wrapping_add(maj);
            v = [t1.wrapping_add(t2), v[0], v[1], v[2], v[3].wrapping_add(t1), v[4], v[5], v[6]];
        }
        for i in 0..8 {
            h[i] = h[i].wrapping_add(v[i]);
        }
    }
    h.iter().map(|x| format!("{x:08x}")).collect()
}

#[cfg(test)]
mod tests {
    #[test]
    fn sha() {
        assert_eq!(super::sha256_hex(b""), "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
        assert_eq!(super::sha256_hex(b"abc"), "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }
    #[test]
    fn versions() {
        assert!(super::parse("1.10.0") > super::parse("1.9.3"));
        assert!(super::parse("1.5.0") > super::parse("1.4.9"));
    }
}
