// Contenido de la academia · tramo básico (para personas que no saben de informática).
// Lenguaje simple, ejemplos de todos los días. "spot" = simulador ¿es estafa? (mensajes inventados, marcas ficticias).
"use strict";
AcademyData.push({
  id: "b1", tier: 0, ord: 1, t: "cómo funciona todo", kana: "入門", ic: "globe",
  d: "la compu, el celular, internet y las cuentas explicados sin palabras raras",
  lessons: [
    {
      id: "e1", t: "la compu y el celular por dentro", min: 5,
      body: `Una computadora y un celular son lo mismo por dentro: una máquina que sigue instrucciones muy rápido.

Tienen tres partes que conviene conocer:
- **El sistema operativo**: el programa principal que maneja todo. En la compu suele ser Windows o macOS; en el celular, Android o iPhone (iOS). Es como el encargado de un edificio: decide quién entra y qué puede hacer cada uno.
- **Las aplicaciones** (apps o programas): WhatsApp, el navegador, el juego, la app del banco. Cada una pide permiso al sistema para usar cosas como la cámara o tus fotos.
- **Tus datos**: fotos, mensajes, documentos, contraseñas guardadas. Es lo que más vale y lo que más buscan los delincuentes.

Cuando aparece "actualización disponible", es el fabricante arreglando cosas. Muchas veces esos arreglos tapan agujeros por donde podría entrar alguien. Por eso actualizar es una de las cosas más importantes que podés hacer, aunque no veas ningún cambio.

> No hace falta saber programar para protegerte. Hace falta entender qué tenés, quién puede tocarlo y qué hacer si algo raro pasa.`,
      key: ["sistema operativo = el encargado", "apps piden permisos", "tus datos son lo valioso"],
      quiz: [
        { q: "¿qué es el sistema operativo?", o: ["un antivirus", "el programa principal que maneja todo el equipo", "una app de mensajes", "el cargador"], a: 1, e: "Windows, Android o iOS son sistemas operativos: el 'encargado' que hace funcionar todo lo demás." },
        { q: "te aparece 'actualización disponible' en el celular. ¿qué conviene?", o: ["ignorarla para siempre", "instalarla: suele tapar agujeros de seguridad", "desinstalar apps", "apagar el celular"], a: 1, e: "las actualizaciones arreglan fallas que los delincuentes conocen. instalarlas es de lo más efectivo que hay." },
        { q: "¿qué es lo que más buscan los delincuentes en tu celular?", o: ["la batería", "tus datos: cuentas, fotos, mensajes, acceso al banco", "el fondo de pantalla", "los juegos"], a: 1, e: "con tus datos pueden robarte plata, hacerse pasar por vos o extorsionarte." },
        { q: "una linterna te pide permiso para ver tus contactos. ¿qué pensás?", o: ["es normal", "es raro: una linterna no necesita tus contactos", "hay que aceptar todo", "es una actualización"], a: 1, e: "cada permiso tiene que tener sentido con lo que hace la app. si no lo tiene, desconfiá." },
      ],
    },
    {
      id: "e2", t: "internet, el wifi y la nube", min: 6,
      body: `**Internet** es una red gigante de computadoras conectadas en todo el mundo. Cuando abrís una página, tu celular le pide información a otra computadora (un servidor) que puede estar en cualquier país, y ella te la manda.

**El wifi** es la forma de conectarte sin cables a la red de tu casa, del trabajo o de un bar. El aparato que reparte el wifi se llama **router** (el "módem" que te dejó la empresa de internet).

Cosas a tener en cuenta:
- **El wifi de tu casa** tiene que tener contraseña, y no la que vino de fábrica en la etiqueta si podés cambiarla. Cualquiera conectado a tu wifi está "adentro de tu casa" digital.
- **Wifi público** (bar, aeropuerto, plaza): sirve para mirar cosas, pero evitá entrar al banco o escribir contraseñas importantes ahí. Si podés, usá tus datos móviles para eso.
- **El candadito** en la barra del navegador significa que lo que mandás viaja cifrado (como en un sobre cerrado). No significa que la página sea buena: una página trucha también puede tenerlo.

**La nube** no es algo mágico: son computadoras de otras empresas (Google, Apple, Microsoft) donde se guardan tus fotos o archivos. Es cómodo y sirve de copia de seguridad, pero entonces tu cuenta de Google o de Apple pasa a ser la llave de todo: protegela bien.`,
      key: ["internet = computadoras que se hablan", "wifi público: nada de bancos", "la nube = la compu de otro"],
      quiz: [
        { q: "estás en el wifi gratis de un bar. ¿qué conviene NO hacer?", o: ["mirar el clima", "entrar al home banking", "leer noticias", "ver un video"], a: 1, e: "en redes públicas alguien podría espiar o armar una red falsa. para el banco, mejor tus datos móviles." },
        { q: "¿qué significa el candadito en la barra del navegador?", o: ["que la página es segura y honesta", "que la conexión va cifrada", "que tiene antivirus", "que es del gobierno"], a: 1, e: "solo protege el viaje de los datos. las páginas falsas también pueden tenerlo." },
        { q: "¿qué es 'la nube'?", o: ["el clima", "computadoras de empresas donde se guardan tus archivos", "un virus", "un tipo de wifi"], a: 1, e: "tus fotos 'en la nube' están en servidores de Google, Apple u otra empresa, protegidas por tu cuenta." },
        { q: "¿por qué importa la contraseña del wifi de tu casa?", o: ["no importa", "quien se conecta queda 'adentro' de tu red y puede ver tus equipos", "para que ande más rápido", "lo pide la ley"], a: 1, e: "un vecino o un desconocido en tu wifi puede intentar entrar a la cámara, la tele o la compu." },
      ],
    },
    {
      id: "e3", t: "navegar sin miedo: links y descargas", min: 6,
      body: `La mayoría de los problemas empiezan con **un clic**: un link en un mensaje o un archivo descargado.

Antes de tocar un link:
- **¿Lo esperabas?** Si no pediste nada y te llega "tu paquete está retenido" o "ganaste un premio", sospechá.
- **Mirá la dirección**: lo importante es lo que está justo antes de .com o .com.ar. "bancolitoral.com.ar" es una cosa; "bancolitoral.com.ar-verificacion.top" es otra muy distinta.
- **Ante la duda, no toques**: abrí la app oficial o escribí vos la dirección.

Descargas:
- Bajá apps **solo de la tienda oficial** (Google Play o App Store). Las apps que vienen como archivo (.apk) por WhatsApp o desde páginas raras son la forma más común de meter programas espía en Android.
- En la compu, desconfiá de archivos .exe, .zip o "documentos" que piden "habilitar contenido".
- Si una página dice "tu celular tiene virus, tocá acá", es mentira: es publicidad engañosa para que instales algo.

Si ya tocaste algo raro: no pongas datos, cerrá la página, y si pusiste una contraseña, cambiala ya desde la app oficial.`,
      key: ["¿lo esperabas? si no, sospechá", "mirá lo que va antes del .com", "apps solo de la tienda oficial"],
      quiz: [
        { q: "te llega por SMS: 'tu paquete está retenido, pagá $1.200 acá' con un link. no esperabas nada. ¿qué hacés?", o: ["pagás, es poco", "no tocás el link: es una estafa típica", "respondés el SMS", "lo reenviás a tus contactos"], a: 1, e: "los avisos de paquetes falsos son de las estafas más comunes. si esperás algo, revisalo en la página oficial del correo." },
        { q: "¿cuál de estas direcciones es la del banco de verdad?", o: ["bancolitoral.com.ar", "bancolitoral.com.ar-seguro.top", "banco-litoral-ayuda.xyz", "bancolitoral.verificar-cuenta.com"], a: 0, e: "en las otras, el dominio real es lo que termina en .top, .xyz o verificar-cuenta.com: páginas de los estafadores." },
        { q: "un amigo te manda por WhatsApp 'instalá esta app' como un archivo .apk. ¿qué conviene?", o: ["instalarla", "no instalarla y preguntarle por otro medio: puede ser un engaño o su cuenta robada", "instalarla y después borrarla", "reenviarla"], a: 1, e: "los .apk fuera de Google Play son la vía más común de meter programas espía. y si le robaron la cuenta, no es tu amigo el que escribe." },
        { q: "una página te muestra '¡tu celular tiene 5 virus! tocá para limpiar'. ¿qué es?", o: ["un aviso real de Android", "publicidad engañosa para que instales algo", "un antivirus gratis", "un error de la batería"], a: 1, e: "las páginas web no pueden revisar tu celular. es un truco para asustarte." },
      ],
    },
    {
      id: "e4", t: "tus cuentas y tus datos", min: 6,
      body: `Una **cuenta** es tu lugar en un servicio: tu Gmail, tu Instagram, tu Mercado Pago. Para entrar usás una **contraseña** y, si está activado, un segundo paso (un código que te llega o una app).

Tres reglas que te salvan de la mayoría de los robos de cuentas:
1. **Una contraseña distinta para cada cuenta.** Si se filtra una (pasa todo el tiempo con sitios grandes), no te abren las demás.
2. **Activá la verificación en dos pasos** en el mail, WhatsApp, redes y bancos. Aunque alguien sepa tu contraseña, sin tu celular no entra.
3. **Los códigos que te llegan por SMS o WhatsApp no se le pasan a nadie.** Nunca. Ni al "banco", ni a "soporte", ni a un "amigo".

Para acordarte de todas, usá un **gestor de contraseñas** (el de Google o de Apple ya viene en el celular) o una frase larga que solo vos entiendas: "mi perro Toto come fideos los martes" es mucho mejor que "Toto123".

**Tu mail es la llave maestra**: con él se recuperan todas las demás cuentas. Si alguien entra a tu mail, puede resetear todo. Es la primera cuenta que tenés que proteger.

> Cuidá también lo que publicás: tu fecha de nacimiento, el nombre de tu mascota o tu escuela son respuestas típicas de preguntas de seguridad.`,
      key: ["una contraseña por cuenta", "verificación en dos pasos siempre", "los códigos no se pasan"],
      quiz: [
        { q: "¿cuál es la cuenta más importante para proteger?", o: ["la del juego", "el mail: con él se recuperan las demás", "la del delivery", "la del streaming"], a: 1, e: "quien controla tu mail puede pedir 'olvidé mi contraseña' en todas tus otras cuentas." },
        { q: "¿para qué sirve la verificación en dos pasos?", o: ["para tener dos cuentas", "para que, aunque sepan tu contraseña, no puedan entrar sin tu celular", "para que el celular ande más rápido", "para recibir publicidad"], a: 1, e: "agrega una segunda llave que solo tenés vos." },
        { q: "te escribe 'soporte' y te pide el código de 6 números que te acaba de llegar. ¿qué hacés?", o: ["se lo pasás", "no se lo pasás a nadie: con ese código entran a tu cuenta", "le pasás la mitad", "le pedís que espere"], a: 1, e: "ese código es la llave de tu cuenta. ningún soporte real te lo pide." },
        { q: "¿qué contraseña es mejor?", o: ["Toto123", "12345678", "mi perro Toto come fideos los martes", "contraseña"], a: 2, e: "las frases largas son difíciles de adivinar y fáciles de recordar." },
      ],
    },
  ],
});

AcademyData.push({
  id: "b2", tier: 0, ord: 3, t: "tu celular seguro", kana: "携帯", ic: "shield",
  d: "bloqueo, permisos, WhatsApp a salvo y qué hacer si te roban el celular",
  lessons: [
    {
      id: "e5", t: "bloqueo y actualizaciones", min: 5,
      body: `Tu celular tiene tu vida adentro: fotos, chats, banco, mail. Lo primero es que nadie pueda usarlo si lo agarra.

**Bloqueo de pantalla**:
- Usá un **PIN de 6 números o más**, o una contraseña, junto con la huella o la cara.
- Evitá el patrón (el dibujo con el dedo): se adivina mirando las marcas en la pantalla o espiando por arriba del hombro.
- Que se bloquee solo en poco tiempo (30 segundos o 1 minuto).
- Ocultá el contenido de las notificaciones en la pantalla bloqueada: si no, cualquiera ve los códigos que te llegan.

**Actualizaciones**: en Ajustes buscá "actualización de software" y "actualización de seguridad de Google Play". Instalalas. Si tu celular ya no recibe actualizaciones desde hace años, es más fácil de atacar: tenelo en cuenta para el próximo.

**Copia de seguridad**: activá la copia de fotos y de WhatsApp en la nube. Si se rompe, se pierde o te lo roban, no perdés todo.`,
      key: ["PIN de 6+ con huella", "ocultá notificaciones bloqueado", "actualizá y hacé copias"],
      quiz: [
        { q: "¿qué bloqueo es más seguro?", o: ["sin bloqueo", "patrón con el dedo", "PIN de 6 números o más con huella", "deslizar para abrir"], a: 2, e: "el patrón se adivina por las marcas y espiando. un PIN largo con huella es mucho más seguro y cómodo." },
        { q: "¿por qué ocultar el contenido de las notificaciones con el celular bloqueado?", o: ["para ahorrar batería", "para que nadie vea los códigos y mensajes que te llegan", "porque lo pide WhatsApp", "no sirve"], a: 1, e: "si alguien tiene tu celular un minuto, puede leer el código de tu banco en la pantalla bloqueada." },
        { q: "¿para qué sirve la copia de seguridad?", o: ["para que ande rápido", "para no perder fotos y chats si el celular se rompe o lo roban", "para tener más espacio", "para el antivirus"], a: 1, e: "con copia, cambiás de celular y recuperás todo." },
        { q: "tu celular no recibe actualizaciones desde hace 4 años. eso significa que…", o: ["está perfecto", "tiene fallas conocidas sin arreglar: es más fácil de atacar", "va a durar más", "no pasa nada"], a: 1, e: "cuando el fabricante deja de actualizar, los agujeros nuevos quedan abiertos." },
      ],
    },
    {
      id: "e6", t: "apps y permisos", min: 5,
      body: `Cada app que instalás pide **permisos**: cámara, micrófono, ubicación, contactos, fotos, SMS. Un permiso es como darle una llave de una habitación de tu casa.

La pregunta es siempre: **¿tiene sentido?**
- Un mapa necesita tu ubicación: sí.
- Una calculadora que pide tus contactos o leer tus SMS: no.
- Un juego que pide el micrófono todo el tiempo: raro.

Permisos especialmente delicados:
- **Accesibilidad**: permite ver y tocar todo lo que pasa en la pantalla. Los programas espía y los que roban bancos lo piden con excusas. Solo dáselo a apps que realmente conocés.
- **Leer SMS / notificaciones**: con eso pueden ver los códigos de tus cuentas.
- **Instalar apps desconocidas**: dejalo apagado.

En Ajustes › Aplicaciones (o Privacidad › Administrador de permisos) podés ver qué app tiene cada permiso y sacarlo. Cada tanto, **desinstalá las apps que no usás**: menos apps, menos riesgo.

> Las reseñas y la cantidad de descargas ayudan, pero no alcanzan: hubo apps con millones de descargas que escondían algo. Mirá siempre qué piden.`,
      key: ["¿el permiso tiene sentido?", "accesibilidad y SMS: muy delicados", "borrá lo que no usás"],
      quiz: [
        { q: "una app de 'limpiador de memoria' te pide el permiso de accesibilidad. ¿qué hacés?", o: ["se lo das", "no se lo das: con eso puede ver y tocar todo en tu pantalla", "se lo das un rato", "la recomendás"], a: 1, e: "accesibilidad es el permiso favorito del malware bancario. un limpiador no lo necesita." },
        { q: "¿cuál de estos pedidos tiene sentido?", o: ["calculadora que pide tus contactos", "linterna que pide tus SMS", "app de mapas que pide tu ubicación", "juego que pide leer notificaciones"], a: 2, e: "un mapa sin ubicación no sirve. los otros no tienen relación con lo que hacen." },
        { q: "¿dónde ves y sacás los permisos de una app?", o: ["en la galería", "en Ajustes › Aplicaciones (o el administrador de permisos)", "en WhatsApp", "no se puede"], a: 1, e: "desde ahí podés revisar app por app o permiso por permiso." },
        { q: "¿por qué conviene desinstalar las apps que no usás?", o: ["no conviene", "cada app es una puerta más: menos apps, menos riesgo", "para cambiar el fondo", "porque lo pide Google"], a: 1, e: "una app olvidada puede tener fallas o cambiar de dueño y volverse maliciosa." },
      ],
    },
    {
      id: "e7", t: "whatsapp a salvo", min: 6,
      body: `Robar cuentas de WhatsApp es de las estafas más comunes. El truco casi siempre es el mismo: **conseguir el código de 6 números** que WhatsApp te manda por SMS cuando alguien intenta registrar tu número en otro celular.

Cómo te lo piden:
- "Hola, te mandé un código por error, ¿me lo pasás?"
- "Soy de WhatsApp / del soporte, necesito verificar tu cuenta."
- "Estoy votando en un concurso, ¿me ayudás con el código que te llegó?"

Con ese código, se quedan con tu WhatsApp y les escriben a tus contactos pidiendo plata a tu nombre.

Cómo blindarlo:
- **Activá la verificación en dos pasos**: WhatsApp › Ajustes › Cuenta › Verificación en dos pasos. Elegí un PIN de 6 números y agregá tu mail. Aunque alguien consiga el código del SMS, sin ese PIN no puede entrar.
- **Nunca pases códigos.**
- Revisá en Ajustes › **Dispositivos vinculados** que no haya computadoras o tablets que no reconocés.

Si un contacto te pide plata por WhatsApp, aunque sea su foto y su nombre: **llamalo por teléfono** antes de transferir. Si "cambió de número" y te escribe desde uno nuevo, más razón para desconfiar.`,
      key: ["el código de 6 números no se pasa", "verificación en dos pasos con PIN", "pedido de plata = llamá antes"],
      quiz: [
        { q: "un contacto te escribe: 'te llegó un código mío por error, ¿me lo mandás?'. ¿qué pasa si se lo mandás?", o: ["nada", "se pueden quedar con tu WhatsApp", "te llega un premio", "se borra el chat"], a: 1, e: "ese código registra TU número en el celular de otro. y probablemente a ese contacto ya le robaron la cuenta." },
        { q: "¿dónde se activa la verificación en dos pasos de WhatsApp?", o: ["en la galería", "en Ajustes › Cuenta › Verificación en dos pasos", "en el chat", "no existe"], a: 1, e: "te pide un PIN de 6 números que vas a necesitar para registrar tu número en otro celular." },
        { q: "tu tía te escribe desde un número nuevo: 'cambié de celu, necesito que me transfieras hoy'. ¿qué hacés?", o: ["transferís", "la llamás al número de siempre antes de hacer nada", "le pedís el CBU", "le mandás la mitad"], a: 1, e: "es el 'cuento del tío' digital. una llamada al número que ya conocés lo desarma." },
        { q: "en 'dispositivos vinculados' aparece una computadora que no es tuya. ¿qué significa?", o: ["nada", "alguien puede estar leyendo tus chats: cerrá esa sesión", "es WhatsApp Web oficial", "es una actualización"], a: 1, e: "WhatsApp Web abierto en otra compu ve todos tus mensajes. cerrala desde ahí mismo." },
      ],
    },
    {
      id: "e8", t: "si te roban o perdés el celular", min: 5,
      body: `Pasa. Lo importante es actuar rápido y en orden.

**Antes (hacelo hoy):**
- Activá **"Encontrar mi dispositivo"** (Android) o **"Buscar mi iPhone"**.
- Anotá el **IMEI** de tu celular en un lugar seguro: lo ves marcando *#06#. Sirve para bloquear el equipo.
- Que tenga bloqueo de pantalla y copia de seguridad (lección anterior).
- Activá la verificación en dos pasos en el mail, WhatsApp y bancos.

**Después del robo, en este orden:**
1. **Bancos y billeteras virtuales**: llamá o entrá desde otra compu y bloqueá. Es lo más urgente.
2. **Tu compañía de teléfono**: pedí bloquear la línea (así no pueden recibir tus SMS con códigos) y el equipo por IMEI. Después pedís un chip nuevo con tu mismo número.
3. **Encontrar mi dispositivo**: desde otra compu, bloquealo y, si no lo vas a recuperar, borralo a distancia.
4. **Tu mail**: cambiá la contraseña y cerrá las sesiones abiertas.
5. **WhatsApp**: cuando tengas el chip nuevo, registrá tu número en otro celular; eso cierra la sesión en el robado.
6. **Avisá a tus contactos** que no respondan pedidos de plata desde tu número.

Hacé la denuncia policial: la piden la compañía y el seguro, si tenés.`,
      key: ["hoy: encontrar mi dispositivo + IMEI (*#06#)", "1.º bancos · 2.º línea · 3.º borrar", "avisá a tus contactos"],
      quiz: [
        { q: "te roban el celular. ¿qué es lo más urgente?", o: ["comprar otro", "bloquear bancos y billeteras virtuales", "cambiar el fondo de pantalla", "esperar"], a: 1, e: "si tienen acceso a la app del banco o a tus SMS, cada minuto cuenta." },
        { q: "¿cómo ves el IMEI de tu celular?", o: ["marcando *#06#", "en WhatsApp", "en la galería", "no se puede"], a: 0, e: "anotalo hoy. con ese número la compañía puede bloquear el equipo." },
        { q: "¿por qué pedir a la compañía que bloquee la línea?", o: ["para no pagar", "para que no reciban tus SMS con códigos de tus cuentas", "para cambiar de plan", "no hace falta"], a: 1, e: "con tu chip pueden recibir los códigos de verificación y entrar a tus cuentas." },
        { q: "¿para qué sirve 'Encontrar mi dispositivo'?", o: ["para jugar", "para ubicarlo, bloquearlo o borrarlo a distancia", "para cargar más rápido", "para sacar fotos"], a: 1, e: "si no lo vas a recuperar, borrarlo protege tus datos." },
      ],
    },
  ],
});

AcademyData.push({
  id: "b3", tier: 0, ord: 4, t: "estafas y plata", kana: "詐欺", ic: "bell",
  d: "las estafas más comunes, comprar online y usar billeteras virtuales sin miedo",
  lessons: [
    {
      id: "e9", t: "las estafas más comunes", min: 7,
      body: `Casi todas las estafas usan los mismos trucos: **apuro, miedo o premio**, y un pedido que no harías en frío (pasar un código, transferir, instalar algo).

Las más comunes:
- **"Cambié de número"**: un "familiar" escribe desde un número nuevo y pide plata urgente.
- **Falso soporte del banco**: te llaman o escriben diciendo que hay "un movimiento sospechoso" y te piden códigos, la clave o que vayas al cajero a "anular" algo.
- **Compras y ventas**: el "comprador" te manda un comprobante falso de pago, o te pide que "verifiques tu cuenta" en un link para cobrar.
- **Trabajos fáciles**: "ganá plata dando likes" o "completando tareas". Al principio te pagan poquito y después te piden que deposites para "desbloquear" ganancias.
- **Préstamos o premios**: te ofrecen un préstamo o un premio, pero primero tenés que pagar un "gasto de gestión".
- **Inversiones milagro**: ganancias seguras, muy altas, en poco tiempo. No existen.
- **"Te transferí por error"**: te llega plata y te piden que la devuelvas a otra cuenta. Puede ser plata robada.

La regla de oro: **cortá, respirá y verificá por otro camino** (llamando al número oficial o a la persona al número de siempre). Ningún banco, empresa o persona honesta se enoja porque verifiques.

> Probá el simulador de abajo: vas a ver mensajes inventados y decidir cuáles son estafa.`,
      key: ["apuro, miedo o premio = alerta", "nadie honesto pide códigos ni adelantos", "cortá y verificá por otro camino"],
      quiz: [
        { q: "te ofrecen trabajo desde casa: 'ganá $50.000 por día dando likes'. al principio te pagan y después te piden depositar para retirar. ¿qué es?", o: ["un trabajo real", "una estafa de tareas", "un préstamo", "un sorteo"], a: 1, e: "te pagan poco al principio para ganar confianza y después se quedan con todo lo que deposites." },
        { q: "te ofrecen un préstamo aprobado, pero tenés que pagar primero $8.000 de 'gastos'. ¿qué pasa?", o: ["es normal", "es una estafa: nadie serio cobra por adelantado para prestar", "te dan más plata", "es un regalo"], a: 1, e: "el 'adelanto de gastos' es el clásico: pagás y el préstamo nunca llega." },
        { q: "te llega una transferencia 'por error' y te piden devolverla a OTRA cuenta. ¿qué conviene?", o: ["devolverla rápido a esa cuenta", "no mover nada y consultar con tu banco", "gastarla", "dividirla"], a: 1, e: "puede ser plata robada que usan para limpiarla a través tuyo. tu banco te dice cómo proceder." },
        { q: "¿cuál es la regla de oro ante un mensaje sospechoso?", o: ["responder rápido", "cortar y verificar por otro camino", "reenviarlo", "pagar para que dejen de molestar"], a: 1, e: "el apuro es el arma del estafador. verificar desarma casi todo." },
      ],
      spot: [
        { canal: "whatsapp", de: "+54 9 11 3••• 8821", texto: "Hola ma! Cambié de número, este es el nuevo. Agendalo 😘 Necesito un favor urgente, tengo que pagar algo hoy y no me anda el home banking, ¿me transferís $180.000? Te lo devuelvo mañana", estafa: true, senales: ["número nuevo que no conocés", "apuro y plata", "excusa para no usar su propia cuenta"], e: "Es el 'cuento del tío' digital. Llamá al número de siempre antes de transferir." },
        { canal: "sms", de: "CorreoYa", texto: "CorreoYa: su envío #AR83721 está retenido por falta de pago de $1.350. Regularice en: correoya-envios.top/pago", estafa: true, senales: ["link que termina en .top", "no esperabas nada", "pago chico para que no lo pienses"], e: "Los avisos de paquetes retenidos con link son de las estafas más comunes. Si esperás algo, revisalo en la página oficial." },
        { canal: "whatsapp", de: "Juli (amiga)", texto: "Che, ¿mañana a las 20 en lo de Caro? Llevo helado", estafa: false, senales: [], e: "Mensaje normal de alguien que conocés, sin pedidos raros." },
        { canal: "llamada", de: "Banco Litoral (llamada)", texto: "\"Le hablamos del área de seguridad de Banco Litoral. Detectamos una compra sospechosa. Para anularla le va a llegar un código, necesito que me lo dicte.\"", estafa: true, senales: ["te llaman ellos", "te piden un código", "miedo a una compra que no hiciste"], e: "Ningún banco te pide códigos por teléfono. Cortá y llamá vos al número que está atrás de tu tarjeta." },
        { canal: "mail", de: "MercadoCompra <no-reply@mercadocompra.com.ar>", texto: "Tu compra 'Auriculares inalámbricos' está en camino. Podés ver el seguimiento desde la app.", estafa: false, senales: [], e: "Confirma algo que compraste, no pide datos ni tiene apuro, y te manda a la app. Igual, ante la duda, revisá desde la app oficial." },
        { canal: "whatsapp", de: "Comprador · Marketplace", texto: "Ya te pagué la bici, mirá el comprobante 👇 [imagen] El sistema retiene el pago hasta que verifiques tu cuenta acá: mercadocompra-cobros.com/verificar", estafa: true, senales: ["un comprobante en imagen no prueba nada", "link raro para 'cobrar'", "te apuran a entregar"], e: "Fijate en tu cuenta si la plata entró. Para cobrar nunca hace falta 'verificar' en un link." },
        { canal: "sms", de: "+54 9 351 •••", texto: "Tu código de verificación de WhatsApp es 482-913. No compartas este código con nadie.", estafa: false, senales: ["solo si lo pediste vos"], e: "Es un SMS real de verificación. Pero si no lo pediste, alguien intenta registrar tu número: no se lo pases a nadie y activá la verificación en dos pasos." },
        { canal: "whatsapp", de: "Trabajo Remoto RRHH", texto: "¡Felicitaciones! Fuiste seleccionado/a para un trabajo desde casa. Ganá entre $40.000 y $90.000 por día dando 'me gusta' a videos. Escribime para empezar hoy 💸", estafa: true, senales: ["no te postulaste a nada", "plata fácil y rápida", "dar likes no es un trabajo"], e: "Es la estafa de tareas: primero te pagan poquito y después te hacen depositar." },
      ],
    },
    {
      id: "e10", t: "comprar online seguro", min: 5,
      body: `Comprar por internet es cómodo y casi siempre sale bien. Para que siga así:

- **Precio demasiado bueno = sospecha.** Un celular nuevo a la mitad de precio en una página que no conocés suele ser una página falsa que se lleva tu plata o los datos de tu tarjeta.
- **Usá sitios y vendedores conocidos**, y mirá la reputación y los comentarios del vendedor.
- **Pagá dentro de la plataforma** (el botón de pago del sitio). Si te piden "transferime directo así te hago descuento", perdés la protección del sitio.
- **Escribí vos la dirección** de la tienda o usá su app, en vez de entrar desde una publicidad.
- **Tarjeta**: si podés, usá una tarjeta virtual o con límite bajo para compras online, y activá los avisos de consumo del banco para ver cada compra al instante.
- **Vendiendo**: no entregues nada hasta ver la plata acreditada **en tu cuenta** (no en una captura de pantalla). Los comprobantes falsos son facilísimos de hacer.

Si algo salió mal, avisá rápido al banco (para desconocer la compra) y al sitio donde compraste.`,
      key: ["muy barato = sospecha", "pagá dentro de la plataforma", "vendiendo: mirá tu cuenta, no la captura"],
      quiz: [
        { q: "una página que no conocés vende zapatillas originales al 70% de descuento. ¿qué pensás?", o: ["oportunidad única", "muy probablemente es una página falsa", "es un error del precio a favor tuyo", "es una liquidación oficial"], a: 1, e: "las tiendas falsas atraen con precios imposibles y se quedan con tu plata o tus datos." },
        { q: "un vendedor te dice 'transferime directo y te hago un 10% menos'. ¿qué perdés?", o: ["nada", "la protección del sitio si algo sale mal", "el envío", "los puntos"], a: 1, e: "fuera de la plataforma, si no te mandan nada, no tenés a quién reclamar." },
        { q: "estás vendiendo y el comprador te manda la captura de una transferencia. ¿entregás?", o: ["sí", "no hasta ver la plata acreditada en tu propia cuenta", "sí si la captura se ve bien", "le pedís otra captura"], a: 1, e: "una captura se falsifica en segundos. lo único que vale es lo que ves en tu cuenta." },
        { q: "¿qué ayuda a detectar rápido una compra que no hiciste?", o: ["nada", "activar los avisos de consumo del banco", "cambiar el PIN del celular", "borrar el historial"], a: 1, e: "con avisos, ves cada compra al instante y podés reaccionar enseguida." },
      ],
    },
    {
      id: "e11", t: "billeteras virtuales y bancos", min: 5,
      body: `Las apps de bancos y billeteras virtuales son seguras **si las usás bien**. Los robos casi siempre vienen de que alguien consiguió tu clave o tus códigos, no de que "hackearon al banco".

Reglas:
- **Instalá la app oficial** desde la tienda (Google Play o App Store), no desde un link.
- **Nunca le pases a nadie** tu clave, el código que te llega, la clave del token ni los números de tu tarjeta (incluido el código de seguridad de atrás).
- **El banco nunca te pide** que vayas al cajero a "anular", "recibir" ni "validar" nada. Si alguien te guía por teléfono frente al cajero, es una estafa.
- **CVU, CBU y alias** sirven para RECIBIR plata. Compartirlos está bien. Pero antes de transferir vos, revisá que el nombre del titular que aparece sea el que esperás.
- **Activá** la verificación en dos pasos, el bloqueo con huella de la app y los avisos de movimientos.
- **Préstamos que no pediste**: si te aparece un préstamo acreditado que no pediste, puede ser que alguien entró a tu cuenta. Avisá al banco ya.

> Si dudás de un mensaje del banco, entrá vos a la app o llamá al número oficial. Nunca uses el número o link que vino en el mensaje.`,
      key: ["claves y códigos: nunca", "el banco no te guía en el cajero", "antes de transferir, mirá el titular"],
      quiz: [
        { q: "te llaman y te guían para que vayas al cajero a 'recibir un reintegro'. ¿qué es?", o: ["un beneficio del banco", "una estafa: en el cajero te hacen transferir o sacar un préstamo", "un sorteo", "un trámite normal"], a: 1, e: "ningún reintegro se cobra con instrucciones telefónicas en el cajero." },
        { q: "¿está bien pasar tu alias o CVU para que te paguen?", o: ["no, nunca", "sí: sirven para recibir plata", "solo a familiares", "solo de noche"], a: 1, e: "el alias y el CVU son para recibir. lo que nunca se pasa son claves, códigos y datos de la tarjeta." },
        { q: "vas a transferir a un alias. ¿qué conviene revisar antes de confirmar?", o: ["el color de la app", "que el nombre del titular sea el que esperás", "la hora", "nada"], a: 1, e: "si el nombre no coincide, frená: puede ser un alias de un estafador." },
        { q: "te aparece un préstamo acreditado que vos no pediste. ¿qué puede significar?", o: ["un regalo", "que alguien entró a tu cuenta: avisá al banco ya", "un error que hay que gastar", "nada"], a: 1, e: "un truco común es sacar un préstamo a tu nombre y después transferirse la plata." },
      ],
    },
    {
      id: "e12", t: "privacidad y redes sociales", min: 5,
      body: `Lo que publicás queda, se copia y se puede usar. No se trata de no usar redes, sino de **pensar quién lo ve**.

- **Perfil privado** si no necesitás que sea público, y revisá quién puede ver tus historias y tu lista de amigos.
- **No publiques en el momento** que te vas de vacaciones o dónde estás exactamente: avisa que tu casa está sola o dónde encontrarte.
- **Cuidá a los chicos**: evitá fotos con uniforme del colegio, nombres completos o lugares que frecuentan.
- **Datos de seguridad**: fecha de nacimiento, nombre de tu primera mascota, tu calle. Son respuestas de preguntas de recuperación.
- **Cuentas falsas**: si un "conocido" te agrega de nuevo con una cuenta nueva y te pide algo, puede ser un clon. Verificalo por otro lado.
- **Fotos y videos íntimos**: una vez enviados, perdés el control. Si alguien te extorsiona con algo así, no pagues, guardá las pruebas y pedí ayuda; denunciarlo es tu derecho.
- **Apps y juegos "graciosos"** que piden acceso a tu cuenta para "ver cómo serías de viejo" o "quién te visita": muchas se quedan con tus datos.

Revisá cada tanto el **chequeo de privacidad** que tienen Google, Instagram, Facebook y TikTok en sus ajustes.`,
      key: ["pensá quién lo ve", "las vacaciones, al volver", "cuentas clonadas: verificá"],
      quiz: [
        { q: "¿cuándo conviene publicar las fotos de tus vacaciones?", o: ["en el momento, con ubicación", "a la vuelta", "antes de salir", "nunca se puede"], a: 1, e: "publicar en el momento avisa que tu casa está sola." },
        { q: "una cuenta nueva con la foto de tu primo te agrega y te pide plata prestada. ¿qué hacés?", o: ["se la das", "lo verificás por otro medio: puede ser una cuenta clonada", "le pedís el CBU", "lo bloqueás sin decir nada a nadie"], a: 1, e: "clonan perfiles con fotos públicas. avisale también a tu primo." },
        { q: "¿por qué no conviene publicar el nombre de tu primera mascota?", o: ["por respeto", "es una respuesta típica de preguntas de seguridad", "lo prohíbe la red", "no importa"], a: 1, e: "con esos datos alguien podría intentar recuperar tus cuentas." },
        { q: "alguien te extorsiona con una foto íntima. ¿qué conviene?", o: ["pagar en silencio", "no pagar, guardar pruebas y pedir ayuda o denunciar", "borrar todo y no decir nada", "responder con insultos"], a: 1, e: "pagar no garantiza nada y suele traer más pedidos. pedir ayuda es lo que funciona." },
      ],
    },
  ],
});

// el tramo básico también usa la lección de phishing de "fundamentos" con su propio simulador
const AcademySpotF3 = [
  { canal: "mail", de: "Servicio de Cuentas <seguridad@bancolitoral-alertas.com>", texto: "Estimado cliente: detectamos un acceso inusual. Su cuenta será suspendida en 24 horas. Verifique sus datos aquí: bancolitoral-alertas.com/validar", estafa: true, senales: ["dominio que no es el del banco", "amenaza y plazo corto", "link para 'verificar datos'"], e: "El dominio real del banco sería bancolitoral.com.ar. Los bancos no suspenden cuentas por mail con links." },
  { canal: "mail", de: "Streamix <info@streamix.com>", texto: "Tu resumen del mes: viste 12 películas. Mirá lo nuevo de diciembre en la app.", estafa: false, senales: [], e: "Informativo, sin pedidos ni apuro, y te manda a la app." },
  { canal: "sms", de: "ARCA-Tramites", texto: "Tiene una deuda pendiente que generará embargo. Regularice hoy en: arca-deudas.online", estafa: true, senales: ["miedo (embargo)", "dominio .online que no es del Estado", "SMS con link"], e: "Los organismos públicos usan dominios .gob.ar y no avisan embargos por SMS con links." },
  { canal: "mail", de: "Soporte Técnico <helpdesk@micros0ft-soporte.net>", texto: "Su licencia de Windows venció. Para evitar perder sus archivos, llame al 0800 o instale AnyDesk para que un técnico lo ayude.", estafa: true, senales: ["dominio con 0 en vez de o", "miedo a perder archivos", "te pide instalar acceso remoto"], e: "Nadie legítimo te pide instalar un programa de acceso remoto por un mail no pedido." },
  { canal: "mail", de: "Juan Pérez (tu contador)", texto: "Te adjunto la factura de noviembre. Cualquier cosa me avisás. — adjunto: factura_noviembre.pdf", estafa: false, senales: ["solo si lo esperabas"], e: "Parece normal si esperabas esa factura. Si no la esperabas o viene como .zip o .exe, preguntale por otro medio." },
  { canal: "whatsapp", de: "Sorteos Oficiales 🎁", texto: "¡Ganaste un celular de última generación en el sorteo aniversario! Para el envío pagá $4.990 en: premio-aniversario.club", estafa: true, senales: ["no participaste de nada", "premio que hay que pagar", "dominio raro"], e: "Si ganás algo de verdad, no tenés que pagar para recibirlo." },
];
