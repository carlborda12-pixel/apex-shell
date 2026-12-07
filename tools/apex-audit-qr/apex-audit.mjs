// Apex Shell · QR de auditoría firmado (ApexTech)
//
// Genera el enlace apexshell://audit que lee Apex Shell. Va firmado con la
// clave privada de ApexTech (ECDSA P-256): Apex solo audita sistemas cuyo QR
// tenga una firma válida y no esté vencido.
//
// Uso en un sistema (servidor, nunca en el navegador):
//   import { firmarAuditoria } from "./apex-audit.mjs";
//   const enlace = firmarAuditoria({ url: "https://mi-sistema.com", nombre: "VESA Core OS" });
//   // mostrar `enlace` como QR en el panel de admin
//
// La clave privada se lee de la variable de entorno APEX_AUDIT_PRIVATE_KEY (PEM).

import { createPrivateKey, randomBytes, sign } from "node:crypto";

const b64url = (buf) => Buffer.from(buf).toString("base64").replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");

export function firmarAuditoria({ url, nombre = "", supabase = "", minutos = 10, clave = process.env.APEX_AUDIT_PRIVATE_KEY }) {
  if (!clave) throw new Error("falta APEX_AUDIT_PRIVATE_KEY");
  const u = new URL(url);
  if (u.protocol !== "https:") throw new Error("la url tiene que ser https");
  const ahora = Math.floor(Date.now() / 1000);
  const datos = {
    v: 1,
    t: u.origin,
    n: String(nombre).slice(0, 60),
    ...(supabase ? { sb: new URL(supabase).origin } : {}),
    iat: ahora,
    exp: ahora + Math.max(1, Math.min(minutos, 60 * 24 * 30)) * 60,
    nonce: b64url(randomBytes(9)),
  };
  const json = Buffer.from(JSON.stringify(datos), "utf8");
  const firma = sign("sha256", json, createPrivateKey(clave.replace(/\\n/g, "\n")));
  return `apexshell://audit?d=${b64url(json)}&s=${b64url(firma)}`;
}
