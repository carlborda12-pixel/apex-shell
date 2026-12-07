# QR de auditoría para Apex Shell

Tus sistemas muestran un QR firmado. Apex Shell lo escanea y hace un análisis externo de seguridad del sistema.

## Cómo funciona la firma

- ApexTech tiene una clave privada, que va en `APEX_AUDIT_PRIVATE_KEY`, y Apex Shell trae la pública.
- El QR lleva la dirección del sistema, su nombre y la fecha de vencimiento, firmados con ECDSA P-256.
- Apex rechaza los QR sin firma, con firma de otra clave o vencidos. Así nadie puede usar la app contra un sitio ajeno.

**La clave privada nunca va en el código del navegador ni en el repo.** Guardala solo como variable de entorno del servidor: en Vercel, en Settings → Environment Variables.

## En un sistema (Vercel / Node)

```js
import { firmarAuditoria } from "./apex-audit.mjs";

// en una ruta de API protegida, solo para admins:
const enlace = firmarAuditoria({
  url: "https://mi-sistema.com",
  nombre: "VESA Core OS",
  supabase: "https://xxxx.supabase.co", // opcional
  minutos: 10,
});
// devolvés `enlace` y el panel lo dibuja como QR
```

## Desde la terminal

```bash
APEX_AUDIT_PRIVATE_KEY="$(cat apex-audit-privada.pem)" node firmar-qr.mjs https://mi-sistema.com "Mi sistema" 10
```
