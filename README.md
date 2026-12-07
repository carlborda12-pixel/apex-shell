# Apex Shell v2.1 · launcher para Android estilo terminal

Launcher que reemplaza la pantalla de inicio con una estética de "celular hacker": íconos teñidos del color del tema, lluvia Matrix, glitch y animaciones. Está hecho sin librerías (ni AndroidX ni Material) para que sea liviano.

- Android 10 o más nuevo (minSdk 29, targetSdk 35)
- Kotlin, solo con el framework de Android
- Fuente JetBrains Mono incluida (licencia en `FONT_LICENSE.txt`)

## Qué trae

**Pantalla de inicio**
- Reloj grande con brillo y glitch RGB cada tanto. Tocarlo abre las alarmas; mantenerlo apretado cambia el tema con un barrido de color.
- Panel de sistema con datos reales: RAM, almacenamiento, red (wifi / datos / +vpn) y uptime.
- Batería en formato `[########--]`, cantidad de apps y avisos pendientes.
- Dock con 4 apps fijas. Por defecto toma teléfono, mensajes, cámara y navegador.
- Lluvia Matrix de fondo.
- Deslizar hacia arriba abre las apps. Deslizar hacia abajo abre las notificaciones. Mantener apretado un espacio vacío abre el menú.

**Cajón de apps**
- Grilla con íconos dentro de un marco tipo visor, teñidos del color del tema:
  - Android 13+: usa el ícono monocromático oficial de cada app.
  - Si la app no lo tiene: usa el primer plano del ícono con un filtro "holograma".
  - Si hay un pack de íconos elegido (Nova/ADW), usa ese.
- Carpetas automáticas: `/social /media /juegos /tools /otros`.
- Búsqueda difusa: `wsp` encuentra whatsapp. Los íconos se reacomodan animados y el primer resultado brilla; con Enter se abre.
- El buscador también hace otras cosas:
  - Calculadora: `2*3+1`. Tocás el resultado y se copia.
  - Contactos: escribís un nombre y aparecen debajo, si das el permiso.
  - Web: `?texto`.
  - Comandos: `/ayuda` los lista todos.
- Arrastrar hacia abajo desde arriba de la grilla cierra el cajón.

**Menú de cada app (mantener apretado el ícono)**
- Abrir, fijar en el dock, renombrar, ocultar, info y desinstalar.
- Bloquear con huella / PIN: al tocar la app pide autenticación y muestra "acceso concedido" o "acceso denegado" con vibración.

**Funciones de sistema**
- **Teñir Android con el tema** (`/fondo`): genera un fondo con el color del tema para la pantalla y el bloqueo. En Android 12+ el sistema toma ese color para Ajustes, teclado, notificaciones y menús.
- **Avisos**: un punto sobre los íconos con notificaciones sin leer. Hay que habilitarlo una vez en `/avisos`.
- **Vibración** al tocar y **sonidos de terminal**. Los sonidos están apagados por defecto.
- **Modo eco**: apaga la lluvia y el glitch. Se activa solo con el ahorro de batería, o a mano con `/eco`.

**Ajustes** (mantener apretado `apex//shell` arriba, o `/ajustes`)
- Tema (matrix, ámbar, cyan, rojo, violeta), efectos, packs de íconos y columnas.
- Permisos, apps ocultas y bloqueadas.
- Exportar e importar la configuración en `.json`.

## Pantallas y tablets

Las reglas están en `Layout` (`Util.kt`) y se recalculan al girar la pantalla, al usar pantalla dividida o al plegar un plegable.

| | teléfono chico (<360dp) | teléfono | tablet (lado corto ≥ 600dp) |
|---|---|---|---|
| reloj | 48sp | 48–64sp según el ancho | 88–104sp |
| íconos | 90% | 100% | 118% |
| columnas | 4 | 4 (5–6 en pantallas anchas) | 8–10, con ancho máximo de 980dp centrado |
| dock | 4 apps | 4 apps | 6 apps |
| giro | vertical (se puede activar el giro en ajustes) | ídem | gira siempre |
| menús y ajustes | ancho completo | ancho completo | 520–560dp centrados |

- **Pantallas bajas** (menos de 600dp de alto): modo compacto. Reloj más chico, panel en una línea y sin texto de ayuda.
- **Carpetas:** si no entran, la fila se desplaza de costado.
- **Lluvia en tablets:** tiene un tope de 40 columnas, así no consume más que en un teléfono.

**Perfil liviano automático:** en la primera ejecución, si el equipo tiene menos de 3 GB de RAM o Android lo marca como de baja memoria, arranca en modo eco. Lo mismo pasa si las animaciones del sistema están desactivadas en Opciones de desarrollador.

## Rendimiento

- Íconos procesados una sola vez y guardados en memoria. Los monocromáticos ocupan 1 byte por píxel.
- El teñido lo hace la GPU al dibujar: cambiar de tema no reprocesa nada.
- Animaciones solo de transparencia, escala y posición.
- Lluvia a ~22 cuadros por segundo y solo con el inicio visible.
- Reloj por evento del sistema (1 vez por minuto) y batería solo cuando cambia.
- Lista de apps en segundo plano; se recarga solo al instalar o desinstalar algo.
- R8 + recorte de recursos. Sin librerías, el APK queda en unos cientos de KB.

## Cómo compilarlo

### Opción A — Android Studio
1. Abrí la carpeta `ApexShell` en Android Studio (Ladybug o más nuevo).
2. Esperá la sincronización de Gradle.
3. Conectá el teléfono con depuración USB y dale **Run**.

### Opción B — GitHub (sin instalar nada)
1. Subí la carpeta a un repo de GitHub, en la rama `main`.
2. La acción `.github/workflows/build.yml` compila sola.
3. Descargá el APK desde **Actions → la última ejecución → Artifacts → apex-shell**.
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

Para publicarla, la Play Store va a pedir justificar dos permisos:
- `REQUEST_DELETE_PACKAGES`: es un launcher con opción de desinstalar.
- `READ_CONTACTS`: búsqueda de contactos, opcional.

## Límites conocidos

- El bloqueo de apps protege la apertura **desde el launcher**. Si la app se abre desde una notificación o desde recientes, no lo pide. Para bloqueo total haría falta un servicio de accesibilidad.
- Deslizar hacia abajo para abrir notificaciones usa una API interna. Algunos fabricantes la bloquean; en ese caso no pasa nada.
- La pantalla de bloqueo solo se puede cambiar con el fondo de pantalla (sin root).
- El teñido de todo el sistema depende de Android 12+ y de que el fabricante respete el color del fondo. Samsung y Pixel lo hacen.

ApexTech · Posadas, Misiones
