# Datos y código de terceros

| Qué | Origen | Licencia |
|---|---|---|
| IP → país (`res/raw/geo.bin`) | [ip-location-db](https://github.com/sapics/ip-location-db) · geo-whois-asn-country | CC0 1.0 |
| Estadísticas de asignación de IPs incluidas en esa base | [Number Resource Organization (nro.net)](https://www.nro.net) | CC BY 4.0 |
| Contorno de la tierra y centros de países | [world-atlas](https://github.com/topojson/world-atlas) · Natural Earth | ISC · dominio público |
| Nombres de países en español | [i18n-iso-countries](https://github.com/michaelwittig/node-i18n-iso-countries) | MIT |
| Fuentes JetBrains Mono y Sora | ver `FONT_LICENSE.txt` | OFL 1.1 |
| Lector de QR | Google Play Services Code Scanner | Términos de Google APIs |

La ubicación por país se calcula dentro del teléfono: Apex no envía IPs a ningún servicio.

## Apex Deck (Windows, carpeta `desktop/`)

Usa los mismos datos de países y fuentes que la app de Android (`desktop/src/data/geo.bin`, `desktop/src/js/world.js`, `desktop/src/fonts`), con las mismas licencias de la tabla de arriba, y además:

| Qué | Origen | Licencia |
|---|---|---|
| Lector de QR desde imágenes (`desktop/src/vendor/jsQR.js`) | [jsQR](https://github.com/cozmo/jsQR) | Apache 2.0 (ver `jsQR.LICENSE.txt`) |
| Generador de QR para vincular el celular (`desktop/src/vendor/qrcode.js`) | [qrcode-generator](https://github.com/kazuhikoarase/qrcode-generator) de Kazuhiko Arase | MIT |
| IP → red / ASN (`desktop/src/data/asn.bin`) | [iptoasn.com](https://iptoasn.com) vía [ip-location-db](https://github.com/sapics/ip-location-db) · iptoasn-asn | PDDL 1.0 |
| Descompresión gzip | [flate2](https://github.com/rust-lang/flate2-rs) | MIT / Apache 2.0 |
| Marco de la app de escritorio | [Tauri](https://tauri.app) y sus plugins | MIT / Apache 2.0 |
| Vulnerabilidades explotadas | [CISA KEV](https://www.cisa.gov/known-exploited-vulnerabilities-catalog) (se descarga al usarla) | dominio público (gobierno de EE. UU.) |

Los países también se calculan en la PC: Apex Deck no envía IPs a ningún servicio.
