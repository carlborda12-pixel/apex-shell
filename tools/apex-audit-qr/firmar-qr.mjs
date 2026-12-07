// Genera un QR de auditoría desde la terminal.
//   APEX_AUDIT_PRIVATE_KEY="$(cat apex-audit-privada.pem)" node firmar-qr.mjs https://mi-sistema.com "Nombre" [minutos] [https://xxx.supabase.co]
// Si está instalado el paquete "qrcode" (npm i qrcode) también guarda auditoria-qr.png.

import { firmarAuditoria } from "./apex-audit.mjs";

const [url, nombre = "", minutos = "10", supabase = ""] = process.argv.slice(2);
if (!url) { console.error("uso: node firmar-qr.mjs <url https> [nombre] [minutos] [url supabase]"); process.exit(1); }
const enlace = firmarAuditoria({ url, nombre, minutos: Number(minutos), supabase });
console.log(enlace);
try {
  const QR = (await import("qrcode")).default;
  await QR.toFile("auditoria-qr.png", enlace, { errorCorrectionLevel: "M", margin: 2, width: 720 });
  console.log("QR guardado en auditoria-qr.png");
} catch { console.log("(instalá \"qrcode\" con npm para guardar la imagen)"); }
