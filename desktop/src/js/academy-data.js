// Contenido de la academia · niveles 0 a 3.
// Formato del texto: párrafos separados por línea en blanco, "- " viñetas, ```bloques```, `código`, **negrita**, "> " recuadro.
"use strict";
const AcademyData = [];

AcademyData.push({
  id: "m0", tier: 0, ord: 2, n: "00", t: "fundamentos", kana: "基礎", ic: "shield",
  d: "qué es la seguridad, contraseñas, phishing y los hábitos que frenan la mayoría de los ataques",
  lessons: [
    {
      id: "f1", t: "¿qué es la ciberseguridad?", min: 6,
      body: `La ciberseguridad es proteger **información y sistemas** para que solo la usen quienes deben, como deben y cuando lo necesitan.

Todo se resume en tres propiedades, la **tríada CIA**:
- **Confidencialidad**: solo quien está autorizado puede ver la información. La rompe una filtración de datos.
- **Integridad**: la información no se modifica sin permiso. La rompe alguien que cambia el CBU de una factura.
- **Disponibilidad**: el sistema funciona cuando se lo necesita. La rompe un ransomware o un ataque de denegación de servicio.

Cuatro palabras que se confunden siempre:
- **Activo**: lo que querés proteger (datos de clientes, la web, tu notebook).
- **Vulnerabilidad**: una debilidad (un programa sin actualizar, una contraseña "123456").
- **Amenaza**: quién o qué podría aprovecharla (un delincuente, un empleado descuidado, un corte de luz).
- **Riesgo**: la probabilidad de que pase **por** el daño que causaría. Se gestiona: se reduce, se transfiere (un seguro), se evita o se acepta.

Un **exploit** es el código o la técnica concreta que aprovecha una vulnerabilidad. Un **ataque** es usarlo.

> La seguridad perfecta no existe. El objetivo es que atacarte sea más caro que lo que vale lo que tenés, y detectar rápido cuando algo pasa.`,
      key: ["confidencialidad · integridad · disponibilidad", "riesgo = probabilidad × impacto", "vulnerabilidad ≠ amenaza ≠ exploit"],
      quiz: [
        { q: "un atacante cambia el monto de una transferencia antes de que llegue al banco. ¿qué propiedad rompe?", o: ["confidencialidad", "integridad", "disponibilidad", "autenticidad"], a: 1, e: "modificar datos sin autorización ataca la integridad. nadie 'vio' algo secreto ni se cayó un servicio." },
        { q: "tu web tiene un plugin de wordpress sin actualizar con un fallo conocido. ese plugin es…", o: ["una amenaza", "un riesgo", "una vulnerabilidad", "un exploit"], a: 2, e: "es una debilidad del sistema: una vulnerabilidad. la amenaza es quien podría aprovecharla, y el exploit el código que lo hace." },
        { q: "contratar un seguro contra ciberataques es una forma de…", o: ["evitar el riesgo", "transferir el riesgo", "aceptar el riesgo", "eliminar la vulnerabilidad"], a: 1, e: "el riesgo sigue existiendo, pero parte del costo pasa a otro (la aseguradora)." },
        { q: "un ransomware cifra los archivos de un hospital y no pueden atender. ¿qué propiedad se ve más afectada?", o: ["disponibilidad", "confidencialidad", "integridad", "ninguna"], a: 0, e: "el sistema deja de estar disponible. muchos ransomware además roban datos antes (confidencialidad), por eso se llama 'doble extorsión'." },
      ],
    },
    {
      id: "f2", t: "contraseñas y doble factor", min: 7,
      body: `La mayoría de las cuentas robadas no se "hackean": se entra con una contraseña filtrada o adivinada.

Cómo atacan las contraseñas:
- **Relleno de credenciales** (credential stuffing): toman usuario+contraseña filtrados de un sitio y los prueban en otros. Funciona porque la gente las repite.
- **Fuerza bruta y diccionario**: prueban millones de combinaciones o listas de contraseñas comunes. Contra un hash robado, una computadora con buena placa de video prueba miles de millones por segundo si el hash es rápido.
- **Rociado** (password spraying): una contraseña común ("Verano2025!") contra miles de usuarios, para no bloquear ninguna cuenta.

Qué hace fuerte a una contraseña: **el largo** pesa más que los símbolos. "caballo correcto batería grapa" es más difícil de adivinar que "P@ssw0rd1". Lo ideal: un **gestor de contraseñas** (Bitwarden, KeePassXC, el de tu navegador) que genere una distinta y larga para cada sitio.

**Doble factor (MFA)**: algo que sabés (contraseña) + algo que tenés (celular, llave) o algo que sos (huella). De más débil a más fuerte:
- SMS: mejor que nada, pero vulnerable al robo de la línea (SIM swapping).
- App de códigos (TOTP) o notificación push: buena; cuidado con aceptar avisos que no pediste ("fatiga de MFA").
- **Llave física FIDO2 o passkey**: resiste el phishing porque está atada al dominio real del sitio.

> Revisá si tu correo apareció en filtraciones en haveibeenpwned.com y cambiá las contraseñas repetidas primero.`,
      key: ["el largo gana", "una contraseña distinta por sitio (gestor)", "passkeys y llaves físicas resisten el phishing"],
      quiz: [
        { q: "¿cuál es más difícil de adivinar?", o: ["P@ssw0rd!", "Carlos1990", "mate-lluvia-tornillo-faro", "Qwerty123$"], a: 2, e: "cuatro palabras al azar suman mucho largo y no están en diccionarios de contraseñas comunes. las otras siguen patrones que los diccionarios ya incluyen." },
        { q: "un sitio de foros se filtra y al otro día entran a tu mail con la misma contraseña. ¿cómo se llama el ataque?", o: ["fuerza bruta", "relleno de credenciales", "phishing", "keylogger"], a: 1, e: "probaron en tu mail la combinación filtrada de otro sitio. se evita con contraseñas únicas por sitio." },
        { q: "¿qué segundo factor resiste mejor una página de login falsa?", o: ["código por SMS", "código de una app autenticadora", "llave física FIDO2 / passkey", "pregunta secreta"], a: 2, e: "la llave firma solo para el dominio real: en una página falsa no responde. los códigos SMS o de app se pueden tipear en el sitio falso." },
        { q: "te llegan diez notificaciones de 'aprobar inicio de sesión' que no pediste. ¿qué hacés?", o: ["aprobar una para que paren", "rechazar y cambiar la contraseña: alguien ya la tiene", "ignorarlas", "desinstalar la app"], a: 1, e: "si te piden aprobar, es porque alguien escribió bien tu contraseña. es la 'fatiga de MFA': buscan que aceptes por cansancio." },
      ],
    },
    {
      id: "f3", t: "phishing e ingeniería social", min: 7,
      body: `La **ingeniería social** ataca a las personas en vez de a las máquinas: engaña para que hagas algo (entrar una contraseña, pagar, instalar un programa).

Variantes:
- **Phishing**: correo masivo que imita a un banco, a Mercado Libre, a AFIP/ARCA, a un servicio de streaming.
- **Spear phishing**: dirigido a vos, con datos tuyos (tu jefe, tu cliente, un pedido real).
- **Smishing / vishing**: por SMS o WhatsApp / por llamada ("soy del banco, te dicto un código").
- **BEC** (compromiso de correo empresarial): "cambiamos de cuenta bancaria, pagá esta factura acá".

Señales:
- **Urgencia o miedo**: "tu cuenta se bloquea en 24 h", "tenés una deuda".
- **Remitente o dominio raro**: mercadolibre-ayuda.com, paypa1.com, bancogalicia.com.ar.verificar.xyz. El dominio real es lo que está justo antes del primer "/" (y antes de .com / .com.ar), no lo que aparece al principio.
- **Pedido inusual**: un código que te llegó por SMS, una transferencia, instalar "AnyDesk para ayudarte".
- **Adjuntos** .zip, .html, .iso o documentos de Office que piden "habilitar contenido".

Qué hacer: no hagas clic desde el mensaje; entrá escribiendo la dirección vos o desde la app oficial. **Verificá por otro canal** (llamá al número que ya conocés). Un banco nunca te pide códigos ni contraseñas.

> El código que te llega por SMS es la llave de tu cuenta. Nadie legítimo te lo va a pedir.`,
      key: ["urgencia + pedido raro = sospecha", "mirá el dominio real", "verificá por otro canal"],
      quiz: [
        { q: "¿cuál es el dominio real de https://www.mercadolibre.com.ar.soporte-cuentas.net/login ?", o: ["mercadolibre.com.ar", "soporte-cuentas.net", "www.mercadolibre.com", "login"], a: 1, e: "el dominio se lee de derecha a izquierda hasta la primera barra: termina en soporte-cuentas.net. todo lo de antes es un subdominio que eligió el atacante." },
        { q: "un 'proveedor' te avisa por mail que cambió de CBU y que pagues la factura del mes a la cuenta nueva. ¿qué hacés?", o: ["pagás, el mail es del dominio correcto", "llamás al proveedor al número de siempre para confirmar", "respondés el mail preguntando si es cierto", "pagás la mitad"], a: 1, e: "es el clásico fraude BEC. si le robaron el correo, responder el mail le contesta al atacante. se verifica por otro canal." },
        { q: "te llama 'el banco' y te pide el código que te acaba de llegar por SMS para 'cancelar una compra'. eso es…", o: ["un procedimiento normal", "vishing: con ese código entran a tu cuenta", "una verificación de identidad", "un error del banco"], a: 1, e: "el código autoriza el acceso. quien te lo pide por teléfono lo quiere usar." },
        { q: "¿qué adjunto debería despertarte más sospecha en un mail inesperado de 'factura'?", o: ["un .pdf de un cliente que esperabas", "un .zip con un .js adentro", "una imagen .jpg", "un .txt"], a: 1, e: "los scripts (.js, .vbs) y los archivos comprimidos o .iso se usan para meter malware saltando filtros." },
      ],
    },
    {
      id: "f4", t: "actualizaciones, copias y ransomware", min: 6,
      body: `Dos hábitos frenan la mayoría de los desastres: **actualizar** y **tener copias**.

**Actualizaciones**: cuando sale un parche, los atacantes lo comparan con la versión vieja y en días (a veces horas) tienen un exploit. Una vulnerabilidad de **día cero** (0-day) es la que se explota antes de que exista parche; son caras y raras. La gran mayoría de los ataques usan fallas **ya conocidas y parcheadas** que nadie instaló. El catálogo KEV de CISA (está en el laboratorio de Apex) lista las que se están explotando de verdad.

**Ransomware**: cifra tus archivos y pide un rescate; muchos además roban los datos y amenazan con publicarlos. Entra casi siempre por:
- phishing con adjunto,
- escritorio remoto (RDP) expuesto a internet con contraseña débil,
- VPN o firewall sin actualizar.

**Regla de copias 3-2-1**: **3** copias de tus datos, en **2** medios distintos, **1** fuera del lugar (y si puede, desconectada o inmutable). Una copia en un disco que queda siempre enchufado también se cifra.

> Una copia que nunca probaste restaurar no es una copia: es una esperanza.

**Mínimo privilegio** en casa: usá una cuenta de usuario normal para el día a día y la de administrador solo cuando hace falta. Mucho malware falla si no tiene permisos de admin.`,
      key: ["la mayoría explota fallas ya parcheadas", "3 copias · 2 medios · 1 afuera", "probá restaurar"],
      quiz: [
        { q: "un 0-day es…", o: ["una vulnerabilidad que se explota antes de que exista parche", "un virus que se activa a las 0 h", "un parche de emergencia", "una falla que tiene 0 de gravedad"], a: 0, e: "el fabricante tuvo 'cero días' para arreglarla cuando ya se estaba usando." },
        { q: "tenés tus fotos en la notebook y una copia en un disco externo siempre conectado. llega un ransomware. ¿qué pasa?", o: ["se salva el disco externo", "se cifran las dos: el disco está conectado", "se cifra solo el disco", "nada, el antivirus lo frena"], a: 1, e: "el ransomware cifra todo lo que puede alcanzar, incluidas unidades conectadas y carpetas de red. por eso una copia tiene que estar desconectada o ser inmutable." },
        { q: "¿qué significa el '1' de la regla 3-2-1?", o: ["una copia por día", "una copia fuera del lugar", "un solo disco", "una contraseña"], a: 1, e: "una copia en otro lugar te salva de incendios, robos y ataques que alcanzan todo lo local." },
        { q: "¿por qué conviene usar una cuenta sin permisos de administrador para el día a día?", o: ["es más rápida", "limita lo que puede hacer un programa malicioso que ejecutes", "windows lo obliga", "ahorra espacio"], a: 1, e: "mínimo privilegio: si algo se ejecuta con tu usuario, no puede instalarse en el sistema ni tocar lo de otros sin pedir permiso." },
      ],
    },
  ],
});

AcademyData.push({
  id: "m1", tier: 1, ord: 1, n: "01", t: "la terminal", kana: "端末", ic: "term",
  d: "moverte por linux, buscar, filtrar, permisos y procesos: la base de todo lo que sigue",
  lessons: [
    {
      id: "t1", t: "primeros pasos en linux", min: 8, lab: "primeros",
      body: `Casi todos los servidores del mundo usan linux, y casi todas las herramientas de seguridad se manejan desde la terminal. No hace falta memorizar: hace falta entender cómo se piensa.

En linux todo cuelga de una sola raíz, **/**:
- **/home/usuario**: tus archivos (se abrevia **~**).
- **/etc**: configuración (usuarios, servicios).
- **/var/log**: registros de lo que pasa.
- **/tmp**: temporales, cualquiera puede escribir.
- **/root**: la carpeta del administrador.

Las primeras órdenes:
\`\`\`
pwd              # ¿dónde estoy?
ls               # ¿qué hay acá?
ls -la           # todo, con detalles y ocultos
cd /etc          # ir a una carpeta
cd ..            # subir una
cd ~             # volver a casa
cat archivo.txt  # ver un archivo
\`\`\`

**Rutas absolutas** empiezan con / (/home/carlos/notas.txt) y funcionan desde cualquier lado. **Relativas** parten de donde estás (notas.txt, ../otra/carpeta).

Los archivos que empiezan con punto (**.bashrc**, **.ssh**) están **ocultos**: ls no los muestra, ls -a sí. Ahí suele haber configuración… y a veces secretos.

> En los laboratorios, las banderas tienen la forma APX{...}. Cuando encuentres una, escribí: flag APX{...}`,
      key: ["/ raíz · ~ tu casa · .. arriba", "ls -la muestra ocultos", "tab completa nombres"],
      quiz: [
        { q: "estás en /home/carlos/docs. ¿a dónde te lleva cd ../fotos ?", o: ["/fotos", "/home/carlos/fotos", "/home/carlos/docs/fotos", "/home/fotos"], a: 1, e: ".. sube a /home/carlos y desde ahí entra a fotos." },
        { q: "¿qué orden muestra los archivos ocultos?", o: ["ls -h", "ls -a", "cat -a", "show hidden"], a: 1, e: "-a (all) incluye los que empiezan con punto. -l agrega permisos, dueño y tamaño." },
        { q: "¿en qué carpeta esperás encontrar la configuración del sistema?", o: ["/home", "/tmp", "/etc", "/var/log"], a: 2, e: "/etc guarda la configuración: usuarios (/etc/passwd), servicios, red." },
        { q: "¿cuál es una ruta absoluta?", o: ["docs/notas.txt", "../notas.txt", "/home/carlos/notas.txt", "~notas"], a: 2, e: "empieza en la raíz /. funciona igual estés donde estés." },
      ],
    },
    {
      id: "t2", t: "buscar y filtrar", min: 9, lab: "aguja",
      body: `El trabajo real en seguridad es encontrar **una línea importante entre millones**. Para eso se combinan herramientas chicas.

**grep** busca texto:
\`\`\`
grep "Failed" auth.log          # líneas que contienen Failed
grep -i "error" app.log         # sin importar mayúsculas
grep -v "200" access.log        # las que NO contienen 200
grep -rn "password" /var/www    # recursivo, con número de línea
\`\`\`

**find** busca archivos:
\`\`\`
find / -name "*.bak" 2>/dev/null     # por nombre
find /home -type f -user carlos      # archivos de un usuario
\`\`\`

El **2>/dev/null** tira a la basura los mensajes de error ("Permiso denegado"), que son muchos cuando recorrés todo el disco.

La **tubería** \`|\` pasa la salida de una orden a la siguiente. Esta línea es un clásico de análisis de logs: **qué IP aparece más veces**:
\`\`\`
cat access.log | awk '{print $1}' | sort | uniq -c | sort -nr | head
\`\`\`
awk saca la primera columna, sort ordena, uniq -c cuenta repetidos (por eso va después de sort), sort -nr ordena de mayor a menor y head muestra los primeros.

Guardar resultados: \`> archivo\` sobrescribe, \`>> archivo\` agrega al final.`,
      key: ["grep = texto · find = archivos", "a | b encadena", "sort | uniq -c | sort -nr cuenta"],
      quiz: [
        { q: "¿qué hace grep -v 'GET' access.log ?", o: ["muestra las líneas con GET", "muestra las líneas sin GET", "cuenta los GET", "borra los GET"], a: 1, e: "-v invierte la búsqueda: muestra lo que NO coincide." },
        { q: "¿por qué uniq -c va después de sort?", o: ["por costumbre", "uniq solo junta repetidos que están uno al lado del otro", "sort cuenta y uniq ordena", "no hace falta"], a: 1, e: "uniq compara cada línea con la anterior. si las repetidas no están juntas, las cuenta por separado." },
        { q: "¿para qué sirve 2>/dev/null ?", o: ["guarda el resultado", "oculta los mensajes de error", "corre en segundo plano", "borra el archivo"], a: 1, e: "2 es la salida de errores. /dev/null es un 'agujero negro' que descarta todo lo que recibe." },
        { q: "querés encontrar todos los archivos .conf dentro de /etc. ¿qué usás?", o: ["grep .conf /etc", "find /etc -name '*.conf'", "ls /etc | cat", "cat /etc/*.conf"], a: 1, e: "find recorre carpetas buscando por nombre. grep buscaría el texto '.conf' dentro de archivos." },
      ],
    },
    {
      id: "t3", t: "usuarios y permisos", min: 9, lab: "permisos",
      body: `Linux decide quién puede hacer qué con **permisos**. Mirá una línea de ls -l:

\`\`\`
-rwxr-x---  1 carlos devs  2048  script.sh
\`\`\`
- el primer carácter: **-** archivo, **d** carpeta.
- después tres grupos de tres: **dueño** (rwx), **grupo** (r-x), **otros** (---).
- **r** leer, **w** escribir, **x** ejecutar (en una carpeta, x es poder entrar).

En número cada letra vale **r=4, w=2, x=1** y se suman por grupo:
- **755** = rwxr-xr-x: programas y carpetas públicas.
- **644** = rw-r--r--: archivos normales.
- **600** = rw-------: secretos (claves SSH, contraseñas). SSH se niega a usar una clave privada que otros pueden leer.
- **777** = todos pueden todo: casi siempre es un error.

\`\`\`
chmod 600 id_rsa       # solo el dueño lee y escribe
chmod u+x script.sh    # agrega ejecución para el dueño
\`\`\`

**root** (uid 0) es el administrador: ignora los permisos. **sudo** permite ejecutar algo como root si el archivo /etc/sudoers lo autoriza; \`sudo -l\` te dice qué podés.

/etc/passwd lista los usuarios (lo puede leer cualquiera). Los hashes de contraseñas están en **/etc/shadow**, que solo lee root.

Bits especiales: **SUID** (la s en rw**s**r-xr-x) hace que un programa corra con los permisos de su dueño. Si el dueño es root y el programa permite ejecutar otras cosas, es una puerta a root. Lo vas a usar en el nivel 6.`,
      key: ["r=4 w=2 x=1 · dueño/grupo/otros", "600 para secretos", "/etc/shadow solo root"],
      quiz: [
        { q: "¿qué permisos tiene un archivo con modo 640?", o: ["rw-r-----", "rwxr--r--", "rw-rw-r--", "r--r-----"], a: 0, e: "6 = 4+2 = rw- (dueño), 4 = r-- (grupo), 0 = --- (otros)." },
        { q: "tu clave privada SSH tiene permisos 644. ¿qué pasa?", o: ["funciona igual", "ssh la rechaza porque otros pueden leerla", "se borra", "se cifra sola"], a: 1, e: "ssh exige que la clave privada no sea legible por otros. se arregla con chmod 600." },
        { q: "¿dónde están los hashes de las contraseñas en linux?", o: ["/etc/passwd", "/etc/shadow", "/home/usuario/.pass", "/var/log/auth.log"], a: 1, e: "antes estaban en /etc/passwd; se movieron a /etc/shadow, que solo root puede leer." },
        { q: "un programa tiene permisos rwsr-xr-x y su dueño es root. ¿qué significa la s?", o: ["que es seguro", "que corre con permisos de root aunque lo ejecute otro usuario", "que está sincronizado", "que es un script"], a: 1, e: "es el bit SUID. por eso un programa SUID de root mal elegido puede servir para escalar privilegios." },
      ],
    },
    {
      id: "t4", t: "procesos, servicios y tareas", min: 7,
      body: `Un **proceso** es un programa en ejecución. Cada uno tiene un número (**PID**), un usuario y un padre.

\`\`\`
ps aux               # todos los procesos con usuario y % de CPU
kill 1234            # pide al proceso 1234 que termine
kill -9 1234         # lo mata sin preguntar
\`\`\`

Un **servicio** (o demonio) es un proceso que corre en segundo plano: el servidor web, SSH, la base de datos. En linux moderno se manejan con systemd: \`systemctl status ssh\`.

**cron** ejecuta tareas programadas. Cada línea de un crontab tiene cinco campos de tiempo y la orden:
\`\`\`
*/5 * * * *  /usr/local/bin/backup.sh
# min hora día mes día-de-semana
\`\`\`
Eso corre cada 5 minutos. \`crontab -l\` lista tus tareas.

¿Por qué importa en seguridad? Porque el malware quiere **persistir**: volver a arrancar después de un reinicio. Los lugares favoritos son justamente cron, servicios nuevos, el ~/.bashrc y, en Windows, las claves Run del registro y las tareas programadas (lo que vigila la sección "vigilancia" de Apex).

Un proceso con un nombre raro, en /tmp o en una carpeta oculta, gastando 99 % de CPU suele ser un **minero de criptomonedas**. Lo vas a cazar en el nivel 5.`,
      key: ["ps aux · kill", "cron = persistencia favorita", "proceso desde /tmp = sospechoso"],
      quiz: [
        { q: "¿qué significa '0 3 * * *' en un crontab?", o: ["cada 3 minutos", "todos los días a las 3:00", "el día 3 de cada mes", "3 veces por hora"], a: 1, e: "minuto 0, hora 3, cualquier día, cualquier mes, cualquier día de la semana." },
        { q: "¿por qué el malware se agrega a cron o a servicios?", o: ["para ir más rápido", "para volver a ejecutarse después de un reinicio (persistencia)", "para ocultar su red", "porque lo exige linux"], a: 1, e: "sin persistencia, un reinicio lo borra de memoria. por eso al limpiar hay que matar el proceso Y sacar la tarea." },
        { q: "¿qué orden muestra todos los procesos con su usuario?", o: ["ls -p", "ps aux", "top -u", "who"], a: 1, e: "ps aux: a = de todos los usuarios, u = formato con usuario y recursos, x = también los sin terminal." },
        { q: "matás un proceso sospechoso y a los 5 minutos vuelve. lo más probable es que…", o: ["sea un error de linux", "haya una tarea programada que lo relanza", "el kill no funciona", "sea otro proceso"], a: 1, e: "hay persistencia: una línea de cron o un servicio lo vuelve a lanzar. hay que encontrar y quitar eso." },
      ],
    },
  ],
});

AcademyData.push({
  id: "m2", tier: 1, ord: 2, n: "02", t: "redes", kana: "網", ic: "globe",
  d: "ip, puertos, dns y http: cómo hablan las máquinas y cómo se mira eso",
  lessons: [
    {
      id: "r1", t: "ip, puertos y protocolos", min: 9,
      body: `Una **dirección IP** identifica a un equipo en una red. En IPv4 son cuatro números de 0 a 255: 192.168.1.34.

- **Privadas** (no salen a internet): 10.x.x.x, 172.16-31.x.x, 192.168.x.x. Tu router hace **NAT**: todos los equipos de tu casa salen con una sola IP pública.
- **Máscara**: /24 significa que los primeros 24 bits (tres números) son la red. 192.168.1.0/24 va de .1 a .254.
- **127.0.0.1** (localhost) es la propia máquina.

Una IP es la dirección del edificio; el **puerto** es el número de departamento: dice a qué programa va la conexión. Hay 65535. Los conocidos:

\`\`\`
22  ssh        53  dns        80  http       443 https
21  ftp        25  smtp       3389 rdp (escritorio remoto)
445 smb (carpetas compartidas de windows)  3306 mysql
\`\`\`

**TCP** es confiable: antes de hablar hace el **saludo de tres pasos** (SYN → SYN-ACK → ACK), numera los paquetes y reenvía los perdidos. Lo usan web, correo, ssh. **UDP** manda y no confirma: más rápido, lo usan DNS, video y juegos.

Un puerto "abierto" significa que un programa está **escuchando** ahí. Cada puerto abierto es una puerta: si el programa tiene una falla, es por donde entran. Por eso la sección "superficie expuesta" de Apex muestra cuáles tenés y si los ve toda la red o solo tu PC.`,
      key: ["10. · 172.16-31. · 192.168. = privadas", "puerto = qué programa", "TCP saluda (SYN, SYN-ACK, ACK) · UDP no"],
      quiz: [
        { q: "¿cuál de estas IP es privada?", o: ["8.8.8.8", "172.20.4.1", "200.45.13.10", "1.1.1.1"], a: 1, e: "172.16.0.0 a 172.31.255.255 es un rango privado. las otras son públicas." },
        { q: "un servidor tiene el puerto 3389 abierto a internet. ¿qué servicio es y por qué preocupa?", o: ["dns, nada grave", "escritorio remoto: es una de las entradas más usadas por el ransomware", "web segura", "correo"], a: 1, e: "RDP expuesto con contraseñas débiles o sin parchear es una puerta de entrada clásica." },
        { q: "¿cuál es el orden del saludo TCP?", o: ["ACK, SYN, FIN", "SYN, SYN-ACK, ACK", "HELLO, OK, GO", "SYN, ACK, RST"], a: 1, e: "el cliente pide (SYN), el servidor acepta (SYN-ACK) y el cliente confirma (ACK)." },
        { q: "¿cuántos equipos caben en 192.168.1.0/24?", o: ["24", "254 utilizables", "65534", "1"], a: 1, e: "quedan 8 bits para equipos: 256 direcciones, menos la de red (.0) y la de difusión (.255)." },
      ],
    },
    {
      id: "r2", t: "dns: la guía de teléfonos", min: 8, lab: "dns",
      body: `Las máquinas hablan con IPs; las personas usamos nombres. **DNS** traduce uno al otro.

Cuando escribís apextech.com.ar tu PC le pregunta a un **resolver** (el de tu proveedor, 1.1.1.1, 8.8.8.8), que consulta a los servidores raíz, después a los de .ar y por último a los **servidores autoritativos** del dominio. La respuesta se guarda un rato (el **TTL**).

Registros que tenés que conocer:
- **A** / **AAAA**: nombre → IPv4 / IPv6.
- **CNAME**: un nombre que apunta a otro (www → el dominio principal).
- **MX**: qué servidores reciben el correo del dominio.
- **NS**: qué servidores son los autoritativos.
- **TXT**: texto libre. Ahí viven **SPF** (quién puede mandar mails por tu dominio), **DMARC** (qué hacer con los que fallan) y verificaciones de Google y otros.

\`\`\`
dig ejemplo.com A
dig ejemplo.com MX +short
dig _dmarc.ejemplo.com TXT
\`\`\`

Ataques y riesgos:
- **Envenenamiento** o resolver malicioso: te devuelven una IP falsa. Apex tiene un control "¿dns manipulado?" que compara respuestas.
- **Secuestro del dominio**: le roban la cuenta del registrador y cambian los NS.
- **Subdominio colgado**: un CNAME que apunta a un servicio que ya diste de baja; otro lo registra y sirve contenido en tu nombre.
- Sin SPF/DMARC, cualquiera puede mandar correos que parecen tuyos.

Para el reconocimiento, DNS es oro: los registros cuentan qué proveedores usa una empresa (correo, nube, CDN).`,
      key: ["A=ip · MX=correo · TXT=spf/dmarc · NS=autoritativo", "dig nombre tipo", "sin dmarc te pueden suplantar"],
      quiz: [
        { q: "¿qué registro dice a qué servidores se entrega el correo de un dominio?", o: ["A", "MX", "NS", "CNAME"], a: 1, e: "MX (mail exchanger) lista los servidores de correo con su prioridad." },
        { q: "¿dónde se publica la política SPF de un dominio?", o: ["en un registro TXT", "en el MX", "en el certificado TLS", "en robots.txt"], a: 0, e: "SPF y DMARC son registros TXT con un formato definido (v=spf1…, v=DMARC1…)." },
        { q: "diste de baja una app en un hosting, pero dejaste 'promo.tuempresa.com CNAME tuapp.hosting.com'. ¿qué riesgo hay?", o: ["ninguno", "alguien registra tuapp en el hosting y controla promo.tuempresa.com", "se cae el dominio principal", "se borran los mails"], a: 1, e: "es una toma de subdominio (subdomain takeover): el nombre sigue apuntando a un recurso que otro puede reclamar." },
        { q: "¿qué es el TTL de un registro DNS?", o: ["cuánto tiempo puede guardarse en caché la respuesta", "el tipo de registro", "la cantidad de servidores", "el cifrado"], a: 0, e: "time to live: los resolvers guardan la respuesta ese tiempo antes de volver a preguntar." },
      ],
    },
    {
      id: "r3", t: "http y https por dentro", min: 9, lab: "http",
      body: `Cada vez que abrís una web, tu navegador manda un **pedido HTTP** y recibe una **respuesta**. Son texto:

\`\`\`
GET /productos?id=7 HTTP/1.1
Host: tienda.com
Cookie: sesion=a8f3...

HTTP/1.1 200 OK
Content-Type: text/html
Set-Cookie: sesion=a8f3...; HttpOnly; Secure
\`\`\`

**Métodos**: GET (leer), POST (enviar datos), PUT/PATCH (modificar), DELETE (borrar).

**Códigos**: 2xx bien (200), 3xx redirección (301, 302), 4xx error del cliente (401 sin autenticar, 403 prohibido, 404 no existe), 5xx error del servidor (500). Un 500 al mandar una comilla suele ser señal de inyección.

**Cabeceras de seguridad** que una web debería mandar:
- **Strict-Transport-Security**: "usá siempre https conmigo".
- **Content-Security-Policy**: de dónde se puede cargar código; frena mucho XSS.
- **X-Frame-Options** o frame-ancestors: que no te metan en un iframe (clickjacking).
- **X-Content-Type-Options: nosniff**.

Y las que **no** debería mandar: Server: Apache/2.4.29 o X-Powered-By: PHP/5.6 regalan versiones viejas para buscar fallas.

**HTTPS** es HTTP dentro de TLS: cifra y verifica que hablás con el dominio correcto. Protege el viaje, **no** que el sitio sea bueno: un sitio de phishing también tiene candado.

Para mirar sin navegador: \`curl -i\` muestra cabeceras y cuerpo, \`curl -I\` solo cabeceras. Y siempre mirá **/robots.txt**: lo que una web le pide a Google que no indexe a veces es justo lo interesante.`,
      key: ["GET lee · POST envía", "2xx ok · 4xx cliente · 5xx servidor", "candado ≠ sitio confiable"],
      quiz: [
        { q: "una API te responde 401. ¿qué significa?", o: ["no existe", "no estás autenticado", "error del servidor", "todo bien"], a: 1, e: "401 = falta autenticación (o es inválida). 403 = estás autenticado pero no tenés permiso." },
        { q: "¿qué cabecera le dice al navegador que use siempre https con ese sitio?", o: ["Content-Security-Policy", "Strict-Transport-Security", "X-Powered-By", "Cache-Control"], a: 1, e: "HSTS evita que alguien te baje a http en una red insegura." },
        { q: "un sitio tiene candado verde (https). eso garantiza que…", o: ["el sitio es legítimo", "la conexión está cifrada con ese dominio", "no tiene virus", "lo revisó Google"], a: 1, e: "el certificado prueba el dominio, no las intenciones. el phishing también usa https." },
        { q: "¿por qué es un problema la cabecera 'X-Powered-By: PHP/5.6.40'?", o: ["hace lenta la web", "revela una versión vieja con fallas conocidas", "rompe el https", "no es un problema"], a: 1, e: "le ahorra al atacante el trabajo de averiguar qué versión usás y buscar sus CVE." },
      ],
    },
    {
      id: "r4", t: "escanear con nmap", min: 8, lab: "nmap",
      body: `**nmap** es la herramienta clásica para responder: ¿qué equipos hay, qué puertos tienen abiertos y qué programas escuchan ahí?

\`\`\`
nmap -sn 10.10.0.0/24      # descubrir equipos vivos (sin puertos)
nmap 10.10.0.20            # los 1000 puertos más comunes
nmap -sV 10.10.0.20        # además, la versión de cada servicio
nmap -p- 10.10.0.20        # los 65535 puertos
nmap -p 22,80,443 host     # solo esos
\`\`\`

Por defecto nmap mira **solo los 1000 puertos más comunes**. Un servicio en el 31337 pasa desapercibido si no usás -p-. Los administradores a veces "esconden" servicios en puertos raros; no es seguridad, es oscuridad.

Estados: **open** (alguien escucha), **closed** (el equipo responde que no hay nada), **filtered** (un firewall no deja saber).

Con -sV obtenés versiones (OpenSSH 7.2p2, Apache 2.4.18). Esa versión se busca en bases de vulnerabilidades (CVE). Ese es el puente entre escanear y atacar… o entre escanear y **parchar**.

> Escanear redes que no son tuyas o para las que no tenés autorización escrita puede ser delito. Practicá en tu red, en laboratorios como este, o en plataformas hechas para eso.

En tu propia red, escanearte es una de las mejores prácticas: descubrís la cámara IP con el puerto de administración abierto o el viejo NAS que nadie actualizó.`,
      key: ["-sn equipos · -sV versiones · -p- todos", "por defecto solo 1000 puertos", "solo con autorización"],
      quiz: [
        { q: "escaneás con nmap sin opciones y no ves un servicio en el puerto 40000. ¿por qué?", o: ["está cerrado", "nmap por defecto revisa solo los 1000 puertos más comunes", "nmap no ve puertos altos", "el firewall lo bloquea siempre"], a: 1, e: "hay que pedir -p- (todos) o -p 40000 para verlo." },
        { q: "¿qué opción muestra la versión del programa que escucha en cada puerto?", o: ["-sn", "-sV", "-p-", "-O"], a: 1, e: "-sV (service version) interroga al servicio. -O intenta adivinar el sistema operativo." },
        { q: "un puerto aparece como 'filtered'. significa que…", o: ["está abierto", "está cerrado", "un firewall no deja saber si hay algo", "está roto"], a: 2, e: "los paquetes no obtienen respuesta (o reciben un rechazo de firewall), así que nmap no puede afirmar nada." },
        { q: "¿cuándo está bien escanear una red?", o: ["siempre que no rompas nada", "si es tuya o tenés autorización escrita", "si es una empresa grande", "de noche"], a: 1, e: "sin autorización, aunque 'solo mires', puede considerarse acceso o intento de acceso indebido." },
      ],
    },
  ],
});

AcademyData.push({
  id: "m3", tier: 1, ord: 3, n: "03", t: "criptografía", kana: "暗号", ic: "lock",
  d: "codificar, resumir y cifrar: qué protege cada cosa y qué no",
  lessons: [
    {
      id: "c1", t: "codificar no es cifrar", min: 6, lab: "capas",
      body: `Tres cosas que parecen iguales y no lo son:

- **Codificar** cambia la forma de los datos para transportarlos. **No tiene clave**: cualquiera lo revierte. Base64, hexadecimal, URL encoding (%20).
- **Resumir (hash)** produce una huella de largo fijo. No se puede volver atrás. Sirve para verificar.
- **Cifrar** transforma con una **clave**. Sin la clave no se puede leer.

**Base64** usa 64 caracteres (A-Z, a-z, 0-9, + y /) y a veces termina con = o ==. Se reconoce fácil:
\`\`\`
echo "hola" | base64          # aG9sYQo=
echo "aG9sYQo=" | base64 -d   # hola
\`\`\`
**Hexadecimal** usa 0-9 y a-f, dos caracteres por byte: "hola" = 686f6c61.

Errores reales que vas a ver:
- Contraseñas "protegidas" en base64 en archivos de configuración.
- Tokens en cookies que son solo base64 de {"usuario":"carlos","admin":false}: los cambiás y listo.
- Malware que esconde sus comandos en varias capas de base64 para que no los detecte un filtro de texto.

> Si algo se "descifra" sin ninguna clave, nunca estuvo cifrado.`,
      key: ["codificar: sin clave, reversible", "hash: huella, no vuelve", "cifrar: necesita clave"],
      quiz: [
        { q: "encontrás en un config: password=c3VwZXJzZWNyZXRv. ¿qué es?", o: ["un hash irreversible", "una contraseña cifrada con AES", "base64: se decodifica sin clave", "un número"], a: 2, e: "el alfabeto y el largo delatan base64. decodificado dice 'supersecreto'." },
        { q: "¿cuál de estas operaciones necesita una clave?", o: ["base64", "hexadecimal", "AES", "url encoding"], a: 2, e: "AES es cifrado simétrico: sin la clave no hay forma práctica de leer el contenido." },
        { q: "una cookie de sesión es eyJ1c2VyIjoiY2FybG9zIiwiYWRtaW4iOmZhbHNlfQ== . ¿qué deberías probar?", o: ["nada, está cifrada", "decodificarla: es base64 de un JSON, quizás se puede modificar", "borrarla", "mandarla por mail"], a: 1, e: "es {\"user\":\"carlos\",\"admin\":false}. si el servidor no la firma, cambiar false por true sería una escalada." },
        { q: "¿cuántos caracteres hex ocupa un byte?", o: ["1", "2", "4", "8"], a: 1, e: "un byte va de 00 a ff: dos dígitos hexadecimales." },
      ],
    },
    {
      id: "c2", t: "hashes y contraseñas", min: 9, lab: "hashes",
      body: `Un **hash** es una función que convierte cualquier dato en una huella de largo fijo. Cambiás un solo carácter y la huella cambia por completo. No se puede "deshacer".

\`\`\`
sha256sum instalador.exe
# 9f86d081884c7d65...  instalador.exe
\`\`\`

Usos:
- **Integridad**: comparás el hash de lo que bajaste con el que publica el fabricante. Apex lo hace con sus propias actualizaciones.
- **Identificar archivos**: los antivirus y VirusTotal buscan malware por su sha256.
- **Guardar contraseñas**: el sistema guarda el hash, no la contraseña. Al iniciar sesión calcula el hash de lo que escribiste y compara.

Algoritmos: **MD5** (32 hex) y **SHA-1** (40 hex) están rotos para colisiones: no los uses para seguridad. **SHA-256** (64 hex) sí sirve para integridad.

Pero para **contraseñas** un hash rápido es malo: si roban la base, prueban miles de millones de candidatas por segundo. Por eso:
- **Sal** (salt): un valor al azar distinto por usuario que se mezcla con la contraseña. Dos personas con "123456" quedan con hashes distintos y las **tablas arcoíris** (hashes precalculados) dejan de servir.
- **Funciones lentas a propósito**: **bcrypt**, **scrypt**, **Argon2**. Cada intento cuesta milisegundos, y el ataque se vuelve impráctico.

Romper hashes débiles es lo que hace **john** o **hashcat**: toman un diccionario, calculan el hash de cada palabra y comparan. Si tu contraseña está en una lista de filtraciones, cae en segundos.`,
      key: ["md5/sha1 rotos · sha256 ok para integridad", "contraseñas: bcrypt/argon2 + sal", "diccionario vence hashes rápidos"],
      quiz: [
        { q: "un hash de 32 caracteres hexadecimales probablemente es…", o: ["SHA-256", "MD5", "bcrypt", "AES"], a: 1, e: "MD5 produce 128 bits = 32 hex. SHA-1 da 40 y SHA-256 da 64." },
        { q: "¿para qué sirve la sal en un hash de contraseña?", o: ["para cifrarla", "para que contraseñas iguales den hashes distintos y no sirvan tablas precalculadas", "para hacerla más corta", "para poder revertirla"], a: 1, e: "con sal, el atacante tiene que atacar cada hash por separado." },
        { q: "¿por qué bcrypt es mejor que sha256 para guardar contraseñas?", o: ["es más nuevo", "es lento a propósito y lleva sal: cada intento de adivinar cuesta mucho más", "es más corto", "no se puede romper nunca"], a: 1, e: "sha256 es rápido, bueno para integridad pero malo para contraseñas. bcrypt se puede 'encarecer' con el factor de costo." },
        { q: "bajás un programa y su sha256 no coincide con el publicado. ¿qué hacés?", o: ["lo instalás igual", "no lo ejecutás: el archivo fue alterado o está dañado", "le cambiás el nombre", "lo comprimís"], a: 1, e: "un hash distinto significa que no es el mismo archivo. puede ser una descarga rota o un instalador modificado." },
      ],
    },
    {
      id: "c3", t: "cifrado simétrico y asimétrico", min: 8,
      body: `**Simétrico**: la misma clave cifra y descifra. Es rápido y se usa para todos los datos. El estándar es **AES** (128 o 256 bits), en modos que además verifican que nadie tocó el mensaje, como **AES-GCM** (el que usa Apex para hablar con tu celular). También está **ChaCha20-Poly1305**, muy usado en celulares.

El problema del simétrico: ¿cómo le hacés llegar la clave al otro sin que la intercepten?

**Asimétrico**: cada uno tiene **dos claves**: una **pública** (la regalás) y una **privada** (no sale nunca de tu equipo). Lo que se cifra con la pública solo lo abre la privada. Algoritmos: **RSA** y curvas elípticas (**ECC**: X25519, Ed25519). Es lento, así que se usa para:
- **Intercambiar** una clave simétrica de forma segura (Diffie-Hellman / ECDH).
- **Firmar**: con tu privada firmás; cualquiera verifica con tu pública que lo hiciste vos y que no cambió. Así se firman los programas de Windows (Authenticode), las actualizaciones y los correos.

En la práctica se combinan: el asimétrico arregla el encuentro y la identidad, el simétrico cifra los datos.

Errores típicos:
- Clave escrita en el código fuente (y subida a GitHub).
- Inventar tu propio cifrado. No lo hagas: usá librerías probadas.
- Reusar el **nonce** (número único) en AES-GCM: rompe la seguridad.

> Las computadoras cuánticas amenazan a RSA y ECC a futuro. Ya existen algoritmos "post-cuánticos" estandarizados (ML-KEM), y los navegadores los están incorporando.`,
      key: ["simétrico: una clave, rápido (AES)", "asimétrico: pública/privada (RSA, ECC)", "firma = privada · verificación = pública"],
      quiz: [
        { q: "querés mandarle a Ana un mensaje que solo ella pueda leer. ¿con qué clave lo cifrás?", o: ["tu clave privada", "la clave pública de Ana", "la clave privada de Ana", "tu clave pública"], a: 1, e: "lo que se cifra con la pública de Ana solo lo abre la privada de Ana, que solo tiene ella." },
        { q: "¿para qué sirve una firma digital?", o: ["para ocultar el contenido", "para probar quién lo hizo y que no se modificó", "para comprimir", "para acelerar"], a: 1, e: "la firma no oculta nada: da autenticidad e integridad." },
        { q: "¿por qué no se cifra todo con RSA directamente?", o: ["es inseguro", "es mucho más lento: se usa para intercambiar una clave simétrica", "no existe", "solo sirve para texto"], a: 1, e: "por eso los protocolos son híbridos: asimétrico para la clave, simétrico (AES) para los datos." },
        { q: "un desarrollador deja la clave de cifrado de la base en el código de un repo público. ¿qué tan grave es?", o: ["no importa, está cifrado", "muy grave: con la clave cualquiera descifra todo", "solo si el repo es grande", "depende del lenguaje"], a: 1, e: "la seguridad del cifrado está en la clave. publicarla equivale a no cifrar." },
      ],
    },
    {
      id: "c4", t: "tls y certificados", min: 7,
      body: `**TLS** es lo que pone la s en https (y protege también correo, VPNs y apps). En el **saludo TLS**:
1. El cliente propone versiones y algoritmos.
2. El servidor manda su **certificado**: su clave pública + su dominio, firmado por una **autoridad certificante** (CA).
3. El cliente verifica la cadena hasta una CA raíz en la que confía (las trae el sistema operativo).
4. Acuerdan una clave simétrica con ECDH y desde ahí todo va cifrado con AES o ChaCha20.

Qué revisa tu navegador del certificado:
- que el **dominio** coincida,
- que no esté **vencido**,
- que lo firme una CA de confianza y no esté revocado.

Versiones: **TLS 1.2** y **1.3** están bien; SSL, TLS 1.0 y 1.1 están obsoletos. TLS 1.3 además siempre usa **secreto hacia adelante**: robar la clave del servidor mañana no descifra lo grabado hoy.

Problemas comunes (los mide la auditoría de Apex):
- certificado por vencer (Let's Encrypt dura 90 días y se renueva solo… si está bien configurado),
- el sitio sigue aceptando http sin redirigir,
- falta HSTS,
- en una red corporativa, un "proxy" que inspecciona TLS con su propia CA instalada en las PCs.

> Si tu navegador te avisa de un certificado inválido en un sitio que siempre anduvo, no le des "continuar": alguien puede estar en el medio.`,
      key: ["certificado = clave pública + dominio + firma de CA", "TLS 1.2/1.3 sí · 1.0/1.1 no", "error de certificado = posible intermediario"],
      quiz: [
        { q: "¿qué prueba el certificado de un sitio?", o: ["que el sitio es honesto", "que la clave pública pertenece a ese dominio", "que no tiene malware", "que paga impuestos"], a: 1, e: "una CA verificó el control del dominio y firmó esa asociación." },
        { q: "¿qué versiones de TLS se consideran seguras hoy?", o: ["SSL 3.0 y TLS 1.0", "TLS 1.1", "TLS 1.2 y 1.3", "todas"], a: 2, e: "1.0 y 1.1 fueron deprecadas formalmente; los navegadores ya no las aceptan." },
        { q: "en el wifi de un bar, el banco de siempre muestra 'el certificado no es válido'. ¿qué hacés?", o: ["continuar igual", "no entrar: puede haber alguien interceptando", "reiniciar el navegador y continuar", "desactivar el antivirus"], a: 1, e: "es la señal clásica de un ataque de intermediario (man-in-the-middle)." },
        { q: "¿qué aporta el 'secreto hacia adelante' (forward secrecy)?", o: ["que el sitio cargue más rápido", "que robar la clave privada del servidor no permita descifrar sesiones pasadas", "que el certificado dure más", "nada"], a: 1, e: "cada sesión usa claves efímeras que se descartan." },
      ],
    },
  ],
});
