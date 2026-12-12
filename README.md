# Apex Shell v3.5 · launcher orbital para Android

Launcher para Android 10 o superior con estética netrunner/cyberpunk: reloj orbital, íconos circulares teñidos con el tema y un escudo de seguridad propio. Solo cambia la interfaz: no toca el sistema ni necesita root.

Hecho por **ApexTech** · Posadas, Misiones.

## Apartados

La barra flotante de abajo tiene cinco apartados propios:

- **Inicio:** reloj orbital con anillos de RAM, batería y almacenamiento; clima de Posadas; registro de las últimas notificaciones; reproductor y dock.
  - 3 toques en el reloj activan el modo pánico.
  - Mantener apretado el reloj abre el menú rápido.
- **Apps:** grilla de íconos circulares con filtros, búsqueda instantánea, calculadora y comandos (`/ayuda` los lista).
- **Notis:** línea de tiempo propia con respuesta rápida, filtros por tipo, control multimedia y aviso de phishing.
- **Control:** linterna, no molestar, wifi, bluetooth, datos, VPN, rotación y modo eco; brillo, volumen, monitor del sistema y gráfico de red.
- **Escudo:** puntaje de seguridad y ocho módulos:
  - auditoría de privacidad
  - estado del dispositivo
  - apps espía y de origen dudoso
  - escáner de red
  - bóveda (apps ocultas y notas cifradas)
  - generador de claves y control de filtraciones
  - verificador de links
  - registro de accesos

## Protección activa

- **Firewall DNS:** una VPN local que no manda datos a ningún servidor de ApexTech.
  - Ves a qué dominios se conecta cada app, en vivo o agrupado por app.
  - Bloquea rastreadores y publicidad, los dominios que elijas y el internet de las apps que marques.
- **Vigilante de cambios:** revisa cada 15 minutos aunque no abras Apex y avisa si:
  - una app obtiene accesibilidad, acceso a notificaciones o permisos de administrador
  - se instala un certificado de usuario (posible espionaje de conexiones)
  - cambia la SIM (posible robo de línea)
  - se activa la depuración USB
  - se instala una app desde fuera de la tienda
- **Alarma antirrobo:** suena al máximo volumen si mueven o desenchufan el teléfono, aunque esté en silencio, y solo se apaga con tu PIN.
- **Monitor de mis sistemas:** revisa cada hora si tus sitios están en línea, la latencia y cuánto le queda al certificado. Avisa si se cae alguno o si un certificado está por vencer.
- **Mapa de conexiones:** un mapa del mundo con arcos desde Posadas hacia los países a los que se conectan tus apps.
  - Se puede filtrar por app y ver los dominios de cada país.
  - El país se calcula dentro del teléfono con una base de datos incluida, sin enviar IPs a nadie.
- **QR seguro:** analiza cualquier QR (links, wifi, teléfonos) antes de abrirlo, contra estafas con QR falsos.
- **Autenticador 2FA:** códigos de verificación (TOTP) cifrados en la bóveda y protegidos con el PIN.
- **Analizador de APK:** tocás un `.apk` en Descargas y elegís Apex. Te muestra permisos, firma, riesgo y si la firma no coincide con la app instalada (copia modificada).

## Inicio

- **Ticker de novedades:** una línea al pie del inicio que va pasando:
  - bloqueos del firewall
  - primeras conexiones a un país
  - estado de tus sistemas y certificados por vencer
  - vulnerabilidades explotadas de los últimos días
  - alertas del vigilante
  - clima y batería

- **Constelación** (estilo por defecto): tu teléfono en el centro, con la batería alrededor.
  - Alrededor aparecen tu wifi y sus equipos, tus sistemas monitoreados, las apps más activas y las amenazas bloqueadas.
  - Las líneas laten con el tráfico del firewall. Tocás una estrella y te lleva a su detalle.
  - El estilo orbital clásico sigue disponible desde el menú del reloj.

- **Widgets de Android** en el inicio.
- **Modo foco:** pausa las apps que distraen. Sus avisos esperan y abrirlas pide 5 segundos de pausa.
- **Perfiles personal/trabajo:** cada uno con su dock y sus apps ocultas. Pueden cambiar solos por horario.

Todo se maneja manteniendo apretado el reloj del inicio.

## Auditar mis sistemas

Tus sistemas muestran un **QR firmado por ApexTech**. Apex lo escanea desde el escudo o con `/auditar` y hace un análisis externo de seguridad, que tarda unos 30 segundos:

- certificado, cabeceras y DNS
- archivos que no deberían ser públicos (`.env`, `.git`, backups). Se comparan contra una línea base para no dar falsas alarmas en sitios React o Vercel
- CORS y claves secretas en el código que baja el navegador
- **Supabase:** cuenta las filas de las tablas visibles sin login (sin descargarlas), y revisa los buckets que se pueden listar y si el registro de cuentas está abierto
- versiones con vulnerabilidades explotadas (CISA KEV)

Da una nota de la A a la F, cómo corregir cada hallazgo, un historial cifrado por sistema y un informe en PDF para el cliente.

Apex rechaza los QR sin firma válida o vencidos, así que no se puede usar contra sitios ajenos. Para generarlos, mirá [`tools/apex-audit-qr`](tools/apex-audit-qr/LEEME.md).

## Laboratorio

Dentro del escudo hay un **laboratorio** con 19 herramientas para estudiar y auditar, todas defensivas:

- **Análisis:**
  - decodificador (base64, hex, url y jwt)
  - hashes de texto y archivos
  - certificados tls
  - cabeceras http con nota de la A a la F
  - dns y seguridad del mail (spf, dmarc, caa, dnssec)
  - calculadora de subredes
  - puertos de un equipo de tu red (solo ips privadas)
  - ping, traceroute, whois (rdap) y test de velocidad
  - detector de dns manipulado
- **Apps:**
  - explorador de permisos, componentes exportados y firma
  - tráfico por app del día, separando el de segundo plano
- **Entorno:**
  - detector de rastreadores bluetooth (airtag, smarttag, tile, chipolo y tags de google)
  - vulnerabilidades explotadas del catálogo cisa kev, cruzadas con tus apps
- **Práctica:**
  - quiz de phishing con casos argentinos
  - machetes que se pueden guardar en la bóveda

También se abren con comandos: `/lab`, `/tls`, `/dns`, `/cve`.

## Seguridad

- **PIN propio** de 6 dígitos (PBKDF2). Tras 5 errores se bloquea 30 s.
- **Bóveda cifrada** con AES-256-GCM usando una clave del Android Keystore, que no sale del teléfono.
- **Apps bloqueadas** con PIN. Las apps ocultas solo se ven dentro de la bóveda.
- **Foto del intruso:** después de 3 PIN fallidos saca una foto con la cámara frontal, la guarda cifrada y la anota en el registro.
- **Modo pánico:** oculta notis, control, escudo y las apps bloqueadas. Se sale con PIN.
- **Modo invitado:** pantalla con solo las apps que elegís. Se sale con PIN.
- **Anti-phishing:** analiza links y mensajes de las notificaciones sin conexión. Detecta suplantación de bancos y marcas argentinas, acortadores, dominios raros y más.
- **Claves filtradas:** consulta Have I Been Pwned con k-anonimato. Solo viajan los primeros 5 caracteres del hash SHA-1, nunca la clave.
- **Wifi inseguro:** avisa en el inicio si la red es abierta o WEP.

## Temas

Hay cuatro paletas: **netrunner**, **orbital**, **arasaka** y **night city**. Al cambiar de tema se puede regenerar el fondo orbital de la pantalla de bloqueo.

## Rendimiento

- Sin blur y con una sola librería (el lector de QR de Google, que usa la cámara del sistema): el APK pesa muy poco.
- Las animaciones usan solo transparencia, escala y desplazamiento, que resuelve la GPU.
- El anillo del reloj gira como una capa ya dibujada.
- Todo se actualiza solo mientras está en pantalla.
- **Modo eco** apaga los giros y efectos. Se activa solo con el ahorro de batería, o siempre en teléfonos con menos de 3 GB de RAM.
- En tablets el contenido se centra y limita el ancho, el dock tiene 6 lugares y la pantalla gira.

## Apex Deck (PC con Windows 10/11)

La versión de escritorio está en `desktop/` (Tauri 2: Rust + HTML/JS, ~10 MB, sin Electron).

- **Escudo del PC**: Defender, firewall, actualizaciones, UAC, BitLocker, escritorio remoto, SMB1, puertos abiertos, programas que arrancan solos y tareas programadas (con firma digital), certificados raíz agregados.
- **Conexiones y mapa**: qué programa habla con qué país, en vivo; un clic le corta internet a un programa (regla del firewall de Windows).
- **Laboratorio**: las mismas 16 herramientas que en el celular, más análisis de ejecutables.
- **Mis sistemas**: auditoría con el código firmado (pegado o desde una imagen del QR), informe en PDF y monitor horario con avisos.
- **Lanzador**: Alt+Espacio desde cualquier lado: apps, comandos con `/`, búsqueda web con `?` y calculadora.
- **Modo interfaz** (Ajustes → interfaz de Windows): Apex se pone encima del Explorador, que sigue corriendo escondido (así funcionan las apps modernas, Seguridad de Windows, Configuración y las notificaciones). Escritorio con saludo, reloj, mini panel con los archivos de tu escritorio de Windows, mapa de conexiones, escudo, sistemas y apps fijadas; panel superior estilo Kali con menú de aplicaciones por categorías numeradas (ventanas abiertas, red, volumen, batería, calendario, apagado) y la tecla Windows abre el inicio de Apex. Sin animaciones de fondo: en reposo no consume CPU.
  - Volver: Ctrl+Alt+Shift+E, mantener Shift al iniciar sesión, o desinstalar. Si Apex falla, el Explorador vuelve solo.

Se compila solo en GitHub Actions (`.github/workflows/deck.yml`) y se publica como `ApexDeck-…-setup.exe` en Releases.

### Academia (Apex Deck)

Ruta de ciberseguridad para cualquiera, en Apex Deck y en Apex Shell (mismos archivos): tramo básico (no hace falta saber de informática: cómo funciona todo, fundamentos, celular seguro, estafas y plata, con simulador de estafas), intermedio (terminal, redes, criptografía, web, defensa) y avanzado (hacking ético, forense y malware, vulnerabilidades a fondo, operaciones avanzadas). 13 niveles, 54 lecciones con quiz, glosario tocable, repaso y una terminal linux simulada (`desktop/src/js/term.js`) con 17 laboratorios tipo CTF. La terminal no ejecuta nada en la PC: todo pasa en memoria.

## Vincular el celular con la PC

En Apex Deck: Ajustes → vincular celular → aparece un QR. En Apex Shell: escudo → pc vinculada → escanear.
Desde el celular: abrir links en la PC, pasar texto al portapapeles (ida y vuelta), bloquear la PC, ver el estado de tus sistemas y los avisos,
y "compartir → Apex Shell" manda links, texto o archivos (hasta 15 MB) a la PC. Desde la PC se mandan links o texto al celular.
Solo funciona en la red local (puerto 47321, regla de firewall para redes privadas); todo va cifrado con AES-256-GCM con la clave del QR,
con hora y número único contra repeticiones. "Clave nueva" desvincula.

## Cómo compilarlo

### Opción A — Android Studio
1. Abrí la carpeta `ApexShell` en Android Studio (Ladybug o más nuevo).
2. Esperá la sincronización de Gradle.
3. Conectá el teléfono con depuración USB y dale **Run**.

### Opción B — GitHub (sin instalar nada)
1. Subí la carpeta a un repo de GitHub, en la rama `main`.
2. La acción `.github/workflows/build.yml` compila sola.
3. Descargá el APK desde **Releases** (o desde **Actions → la última ejecución → Artifacts**).
4. Instalalo en el teléfono. Tenés que permitir "instalar apps desconocidas".

### Fijarlo como launcher
Abrí Apex Shell y escribí `/home`, o andá a Ajustes de Android → Apps → Apps predeterminadas → App de inicio.

## Firma propia y Play Store

Sin configuración, el release se firma con la clave de debug: sirve para instalarlo directo, no para la Play Store.

1. Creá tu clave una sola vez y guardala bien:
   ```
   keytool -genkeypair -v -keystore apextech.jks -alias apexshell -keyalg RSA -keysize 4096 -validity 10000
   ```
2. **Local:** creá `keystore.properties` en la raíz (no lo subas al repo):
   ```
   storeFile=/ruta/a/apextech.jks
   storePassword=...
   keyAlias=apexshell
   keyPassword=...
   ```
3. **GitHub:** cargá estos secretos en el repo:
   - `APEX_KEYSTORE_BASE64`: el resultado de `base64 -w0 apextech.jks`
   - `APEX_KEYSTORE_PASSWORD`
   - `APEX_KEY_ALIAS`
   - `APEX_KEY_PASSWORD`
4. La acción genera también el `.aab`, que es lo que se sube a la Play Store.

## Permisos

| Permiso | Para qué | Cuándo se pide |
|---|---|---|
| Acceso a notificaciones | Apartado notis, badges, anti-phishing, multimedia | Lo activás en ajustes |
| QUERY_ALL_PACKAGES | Auditoría y detector de apps espía | Al instalar |
| Cámara | Foto del intruso | Al activar la función |
| Ubicación | Leer el nombre y la seguridad del wifi (Android lo exige) | Al tocar el botón en Red |
| WRITE_SETTINGS | Brillo y rotación desde Control | Lo activás en ajustes |
| Contactos | Buscar contactos | Con `/contactos` |
| Internet | Clima, claves filtradas y herramientas del lab | Al instalar |
| Acceso al uso | Tráfico por app (lab) | Lo activás en ajustes |
| Dispositivos cercanos | Detector de rastreadores (lab) | Al usar la función |

Para publicarla en la Play Store, Google va a pedir justificar QUERY_ALL_PACKAGES, REQUEST_DELETE_PACKAGES y el acceso a notificaciones. Para uso propio o por APK no hace falta.

## Límites de Android

- **Pantalla de bloqueo:** un launcher solo puede cambiar su fondo, no reemplazarla.
- **Wifi, bluetooth y datos:** desde Android 10 una app no puede prenderlos directamente, así que se abre el panel del sistema.
- **Modo invitado:** no puede bloquear la cortina de notificaciones del sistema. Para invitados frecuentes conviene el usuario invitado de Android.
- **Escáner de red:** muestra IPs, puertos abiertos y tipo de equipo. Android no deja ver las MAC.
- **Detector de apps espía:** es heurístico (permisos, origen y antigüedad). No reemplaza un antivirus.
