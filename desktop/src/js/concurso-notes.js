/* Concurso SIDE · áreas, apuntes de repaso y checklist del día del examen. */
window.CAREAS = [
  { id: "int",   name: "Sistema de inteligencia", short: "Inteligencia", ic: "◉", w: 7 },
  { id: "con",   name: "Constitución e instituciones", short: "Constitución", ic: "§", w: 8 },
  { id: "his",   name: "Historia argentina", short: "Historia arg.", ic: "⌛", w: 7 },
  { id: "geoar", name: "Geografía argentina", short: "Geografía arg.", ic: "◭", w: 5 },
  { id: "mundo", name: "Mundo y organismos internacionales", short: "Mundo", ic: "◍", w: 5 },
  { id: "univ",  name: "Historia universal", short: "Historia univ.", ic: "⏳", w: 3 },
  { id: "act",   name: "Actualidad 2025-2026", short: "Actualidad", ic: "◷", w: 3 },
  { id: "eco",   name: "Economía y Estado", short: "Economía", ic: "$", w: 3 },
  { id: "log",   name: "Razonamiento lógico-matemático", short: "Lógica", ic: "∑", w: 4 },
  { id: "ver",   name: "Lengua y comprensión", short: "Lengua", ic: "¶", w: 3 },
  { id: "tec",   name: "Tecnología y ciberseguridad", short: "Tecnología", ic: "⌘", w: 1 },
  { id: "eti",   name: "Ética pública y derechos humanos", short: "Ética", ic: "⚖", w: 1 },
  { id: "mias",  name: "Mis preguntas", short: "Mías", ic: "+", w: 0 }
];

window.CNOTES = {
int: `
<h3>La ley y sus reformas</h3>
<ul>
<li><b>Ley 25.520</b> (2001): Ley de Inteligencia Nacional. Define inteligencia, contrainteligencia, inteligencia criminal e inteligencia estratégica militar.</li>
<li><b>Ley 27.126</b> (2015): creó la <b>AFI</b> en reemplazo de la Secretaría de Inteligencia.</li>
<li><b>DNU 614/2024</b> (15/7/2024): disolvió la AFI y restableció la <b>SIDE</b> (depende de la Presidencia). Creó SIA, ASN, AFC y DAI.</li>
<li><b>DNU 941/2025</b> (firmado 31/12/2025, publicado 2/1/2026): reforma de ~40 artículos. La SIDE es el órgano superior y rector.</li>
<li><b>Decreto 1021/2026</b>: estatuto del personal y carrera del Cuerpo de Inteligencia de la Nación (rige desde el 1/1/2027).</li>
<li><b>Resolución 941/2026</b>: reglamento del Concurso Público de Ingreso 2027 y del Curso Básico de Ingreso (CBI) de la <b>ENI</b>.</li>
</ul>
<h3>Estructura después del DNU 941/2025</h3>
<ul>
<li><b>SIDE</b>, con cuatro órganos: <b>SIA</b> (inteligencia exterior), <b>ANC</b> (Agencia Nacional de Contrainteligencia), <b>AFC</b> (Agencia Federal de <b>Ciber</b>inteligencia, antes «de Ciberseguridad») e <b>IGI</b> (Inspectoría General de Inteligencia).</li>
<li>También integran el sistema la <b>DNIC</b> (inteligencia criminal, área de Seguridad) y la <b>DGIEMCO</b> (Estado Mayor Conjunto), que absorbió a la disuelta DNIEM.</li>
<li>La <b>ciberseguridad</b> pasó al <b>Centro Nacional de Ciberseguridad</b> (Jefatura de Gabinete).</li>
<li>Nace la <b>Comunidad de Inteligencia Nacional</b>: suma áreas de inteligencia de FF.AA., fuerzas federales, la <b>UIF</b> y, por convenio, provincias.</li>
<li>Todas las actividades de inteligencia son <b>encubiertas</b> (art. 2° bis). El personal puede <b>aprehender en flagrancia</b> y debe avisar de inmediato a la fuerza competente.</li>
</ul>
<h3>Límites y control (núcleo de la ley)</h3>
<ul>
<li><b>Prohibido</b>: tareas represivas o policiales (salvo requerimiento judicial), reunir datos por raza, religión, opinión política o pertenencia lícita a organizaciones, influir en la política o la opinión pública, revelar información sin orden judicial. La reforma mantiene estas prohibiciones con algunas excepciones.</li>
<li><b>Comunicaciones</b>: inviolables. Interceptarlas requiere <b>orden judicial</b>; caduca a los 60 días (prorrogable).</li>
<li><b>Control</b>: Comisión Bicameral de Fiscalización de los Organismos y Actividades de Inteligencia (informe anual de la SIDE). Los DNU, en cambio, los revisa la Comisión Bicameral Permanente (Ley 26.122).</li>
<li>Titular de la SIDE: <b>Cristian Auguadra</b> desde el 3/12/2025 (antes, Sergio Neiffert).</li>
</ul>
<h3>Doctrina básica</h3>
<ul>
<li><b>Ciclo</b>: dirección → obtención → procesamiento → análisis → difusión (y vuelta a empezar).</li>
<li><b>Fuentes</b>: HUMINT (personas), SIGINT (señales: COMINT/ELINT), GEOINT/IMINT (imágenes), OSINT (abiertas), MASINT (mediciones).</li>
<li><b>Niveles</b>: estratégico, operacional, táctico. <b>Necesidad de saber</b> y compartimentación.</li>
<li><b>Clasificación</b>: Estrictamente Secreto y Confidencial · Secreto · Confidencial · Reservado · Público.</li>
<li><b>Sesgos</b>: confirmación, anclaje, disponibilidad. Herramienta: análisis de hipótesis en competencia.</li>
</ul>
<h3>El concurso</h3>
<ul>
<li>Inscripción del 3 al 30/11/2026 (más de 100.000 inscriptos). Etapas eliminatorias: <b>1)</b> conocimientos generales (escrito, anónimo) · <b>2)</b> física, psicológica, psicotécnica y de contrainteligencia (apto/no apto, reservada) · <b>3)</b> idoneidad técnica por perfil · <b>4)</b> coloquio ante tribunal de tres funcionarios.</li>
<li>Desempate: coloquio → idoneidad → conocimientos generales. Aprobar todo no garantiza vacante: entra el orden de mérito.</li>
</ul>`,

con: `
<h3>Datos clave</h3>
<ul>
<li>Sancionada en <b>1853</b>; reformas: 1860, 1866, 1898, 1957 y <b>1994</b> (Pacto de Olivos). Forma: <b>representativa, republicana y federal</b> (art. 1).</li>
<li>Primera parte: declaraciones, derechos y garantías (arts. 14, 14 bis, 16 idoneidad, 18 debido proceso e inviolabilidad, 19 acciones privadas y legalidad, 31 supremacía, 36 defensa de la democracia y ética pública, 37 sufragio, 39 iniciativa popular, 40 consulta popular, 43 amparo/hábeas data/hábeas corpus).</li>
</ul>
<h3>Poder Legislativo</h3>
<ul>
<li><b>Diputados</b>: 25 años, 4 de ciudadanía; 4 años de mandato; renovación por mitades cada 2 años. Cámara de origen de contribuciones y reclutamiento de tropas; acusa en juicio político (2/3).</li>
<li><b>Senado</b>: 3 por distrito (2 mayoría, 1 minoría) = 72; 30 años, 6 de ciudadanía; 6 años; renovación por tercios. Lo preside el vicepresidente. Juzga en juicio político (2/3). Origen de la ley de coparticipación. Acuerdo para jueces y embajadores.</li>
<li>Sesiones ordinarias: 1/3 al 30/11.</li>
</ul>
<h3>Poder Ejecutivo</h3>
<ul>
<li>Presidente: 4 años, una reelección consecutiva. Mismos requisitos que senador + nativo o hijo de nativo.</li>
<li>Elección directa con balotaje: gana con +45%, o 40% y 10 puntos de ventaja.</li>
<li>Jefe de Gabinete (1994): ejerce la administración general; envía el presupuesto; informa al Congreso; removible por moción de censura (mayoría absoluta de cada Cámara).</li>
<li><b>DNU</b> (art. 99 inc. 3): nunca en materia <b>penal, tributaria, electoral ni de partidos</b>. Control: Comisión Bicameral Permanente (Ley 26.122).</li>
<li>Acefalía (Ley 20.972): presidente provisional del Senado → presidente de Diputados → presidente de la Corte.</li>
</ul>
<h3>Poder Judicial y órganos de control</h3>
<ul>
<li>Corte: el presidente nombra con acuerdo del Senado (2/3 presentes). Jueces inferiores: terna del Consejo de la Magistratura (art. 114). Remoción de inferiores: Jurado de Enjuiciamiento (art. 115).</li>
<li>Ministerio Público (art. 120): independiente, con autonomía funcional y autarquía financiera.</li>
<li>Auditoría General (art. 85): asiste al Congreso; la preside la oposición. Defensor del Pueblo (art. 86): 5 años, designado con 2/3.</li>
</ul>
<h3>Federalismo</h3>
<ul>
<li>Las provincias conservan el poder no delegado (art. 121) y el dominio originario de los recursos naturales (art. 124). CABA autónoma (art. 129).</li>
<li>Estado de sitio: Congreso (conmoción interior); en receso, el presidente; ataque exterior: presidente con acuerdo del Senado. Intervención federal: Congreso (en receso, presidente).</li>
</ul>`,

his: `
<h3>Independencia y organización</h3>
<ul>
<li>1776 Virreinato del Río de la Plata · 1806-07 invasiones inglesas · <b>25/5/1810</b> Primera Junta (Saavedra; secretarios Moreno y Paso).</li>
<li>1812 bandera (Belgrano, Rosario) · 1813 Asamblea del Año XIII (libertad de vientres, Himno) · <b>9/7/1816</b> Independencia (Tucumán).</li>
<li>1817 Cruce de los Andes, Chacabuco; 1818 Maipú · 1826 Rivadavia primer presidente · 1833 ocupación británica de Malvinas.</li>
<li>Rosas: suma del poder público (1835) · 1845 Vuelta de Obligado (Día de la Soberanía) · <b>1852 Caseros</b> · <b>1853 Constitución</b> · 1861 Pavón · 1862 Mitre presidente.</li>
</ul>
<h3>Estado moderno</h3>
<ul>
<li>Sarmiento (1868-74), Avellaneda (1874-80), <b>1880 federalización de Buenos Aires</b>, Roca (1880-86 y 1898-1904), <b>1884 Ley 1420</b>.</li>
<li>1890 Revolución del Parque · 1891 UCR (Alem) · <b>1912 Ley Sáenz Peña</b> · 1916 Yrigoyen.</li>
</ul>
<h3>Siglo XX</h3>
<ul>
<li>Golpes: <b>1930</b>, 1943, 1955, 1962, 1966, <b>1976</b>.</li>
<li>17/10/1945 · Perón 1946 · <b>1947 voto femenino</b> (Ley 13.010; se votó en 1951) · Constitución de 1949 (derogada) · 1955 Revolución Libertadora.</li>
<li>Frondizi, Illia, Onganía (1969 Cordobazo) · 1973 regreso de Perón (muere el 1/7/1974) · <b>24/3/1976</b> golpe.</li>
<li><b>Malvinas: 2/4 al 14/6/1982</b> · <b>10/12/1983</b> Alfonsín · CONADEP y «Nunca Más» (1984) · Juicio a las Juntas (1985).</li>
<li>Menem (1989-99): Convertibilidad (1991) · atentados Embajada de Israel (1992) y <b>AMIA (18/7/1994)</b> · reforma constitucional 1994.</li>
<li>De la Rúa y la crisis de 2001 · Duhalde (2002) · N. Kirchner (2003-07) · C. Fernández (2007-15) · Macri (2015-19) · A. Fernández (2019-23) · <b>Milei desde el 10/12/2023</b>.</li>
</ul>`,

geoar: `
<ul>
<li><b>23 provincias + CABA</b>. Superficie continental ≈ 2,78 millones de km² (8° del mundo). ~46 millones de habitantes (Censo 2022).</li>
<li>Más alto: <b>Aconcagua</b> (Mendoza, ~6.960 m). Más bajo: Laguna del Carbón (Santa Cruz, −105 m).</li>
<li>Límites: Chile (el más largo), Bolivia, Paraguay, Brasil, Uruguay. <b>Misiones</b>: Paraguay y Brasil.</li>
<li>Capitales que se confunden: Chubut → <b>Rawson</b> · Río Negro → <b>Viedma</b> · La Pampa → Santa Rosa · Santa Cruz → Río Gallegos · Entre Ríos → Paraná · Chaco → Resistencia · Buenos Aires → La Plata · Catamarca → San Fernando del Valle de Catamarca.</li>
<li>Recursos: <b>Vaca Muerta</b> (Neuquén, shale) · <b>litio</b> (Jujuy, Salta, Catamarca) · Acuífero Guaraní (con Brasil, Paraguay y Uruguay).</li>
<li>Represas: Yacyretá (con Paraguay, río Paraná, Ituzaingó) · Salto Grande (con Uruguay).</li>
<li>Paisajes: Iguazú (patrimonio 1984) · Iberá (Corrientes) · Perito Moreno (Santa Cruz) · Península Valdés (Chubut).</li>
<li>Vientos: Zonda (Cuyo, cálido y seco) · Pampero (frío, del sudoeste) · Sudestada (Río de la Plata).</li>
<li>Antártida: Tratado Antártico (1959), la Argentina es firmante original.</li>
</ul>`,

mundo: `
<ul>
<li><b>ONU</b> (1945, Nueva York): 193 miembros. Consejo de Seguridad: 15 miembros, 5 permanentes con veto (EE.UU., Rusia, China, Francia, Reino Unido). Guterres termina el 31/12/2026.</li>
<li><b>OTAN</b> (1949, sede Bruselas): art. 5 defensa colectiva. <b>UE</b>: 27 miembros. <b>Mercosur</b>: Tratado de Asunción (1991).</li>
<li><b>OEA</b> (Bogotá 1948, sede Washington). <b>CPI</b> y <b>CIJ</b> en La Haya. <b>Interpol</b> en Lyon. FMI y Banco Mundial: Bretton Woods (1944). OMC (1995, Ginebra). OIEA (Viena; dirige el argentino Rafael Grossi desde 2019).</li>
<li>Servicios: CIA (exterior EE.UU.), NSA (señales), FBI · MI6 (exterior UK), MI5 (interior), GCHQ (señales) · Mossad (exterior Israel), Shin Bet (interior) · Cinco Ojos: EE.UU., UK, Canadá, Australia, Nueva Zelanda.</li>
<li>Capitales trampa: Australia → Canberra · Canadá → Ottawa · Turquía → Ankara · Suiza → Berna · Kazajistán → Astaná · Nigeria → Abuya · Bolivia → Sucre (constitucional) / La Paz (gobierno).</li>
<li>Pasos clave: Ormuz (petróleo), Suez, Panamá, Malaca, Bósforo, Gibraltar, Drake.</li>
<li>India es el país más poblado desde 2023. Rusia invadió Ucrania el 24/2/2022.</li>
</ul>`,

univ: `
<ul>
<li>1453 caída de Constantinopla · 1492 llegada a América · 1648 Paz de Westfalia (Estados soberanos) · s. XVIII Revolución Industrial (Inglaterra).</li>
<li>1776 independencia de EE.UU. · <b>1789 Revolución Francesa</b>.</li>
<li><b>1914-1918</b> Primera Guerra (Sarajevo; Versalles 1919) · 1917 Revolución Rusa · 1929 crisis.</li>
<li><b>1939-1945</b> Segunda Guerra (Polonia; Pearl Harbor 1941; Día D 6/6/1944; Hiroshima y Nagasaki). Enigma y Bletchley Park.</li>
<li>Guerra Fría: Plan Marshall · 1959 Revolución Cubana · 1961 Muro de Berlín · 1962 crisis de los misiles · <b>1989 cae el Muro</b> · 1991 fin de la URSS.</li>
<li>1948 Declaración Universal de DD.HH. (10/12) · 1994 Mandela presidente · 11/9/2001 atentados en EE.UU.</li>
</ul>`,

act: `
<p class="muted">Actualizado al 19/12/2026. Antes del examen leé los titulares del día: pueden preguntar algo de esta semana.</p>
<ul>
<li>Presidente: <b>Javier Milei</b> (desde 10/12/2023). Vice: Victoria Villarruel.</li>
<li>Jefe de Gabinete: <b>Diego Santilli</b> (desde 30/6/2026; antes Posse, Francos y Adorni).</li>
<li>Defensa: <b>Carlos Presti</b> (primer militar desde 1983) · Seguridad Nacional: <b>Alejandra Monteoliva</b> · Justicia: <b>Juan Bautista Mahiques</b>.</li>
<li>SIDE: <b>Cristian Auguadra</b> (desde 3/12/2025).</li>
<li>Elecciones legislativas 26/10/2025: ganó La Libertad Avanza.</li>
<li>Mundial 2026 (EE.UU., México, Canadá; 48 selecciones): <b>España</b> 1-0 a Argentina en el alargue (19/7, Ferran Torres).</li>
<li>Chile: <b>José Antonio Kast</b> (desde 11/3/2026) · Brasil: <b>Lula</b> reelecto (25/10/2026, cuarto mandato) · EE.UU.: <b>Donald Trump</b> (desde 20/1/2025).</li>
<li>Papa <b>León XIV</b> (desde mayo de 2025) · Nobel de la Paz 2025: <b>María Corina Machado</b>.</li>
<li>ONU: Guterres se va el 31/12/2026; a mediados de diciembre el Consejo de Seguridad no había elegido sucesor.</li>
</ul>`,

eco: `
<ul>
<li><b>PBI</b>: valor de bienes y servicios finales producidos. <b>Recesión</b>: caída 2 trimestres seguidos.</li>
<li><b>Inflación</b>: suba generalizada y sostenida de precios; la mide el <b>INDEC</b> (IPC).</li>
<li><b>BCRA</b> (1935): emite moneda y busca preservar su valor.</li>
<li><b>Superávit fiscal</b>: ingresos &gt; gastos (primario: sin intereses). <b>Balanza comercial</b>: exportaciones − importaciones.</li>
<li>Presupuesto: lo aprueba el Congreso; lo envía el jefe de Gabinete. Coparticipación: reparto Nación-provincias (origen: Senado).</li>
<li>IVA general 21%. <b>ARCA</b> reemplazó a la AFIP (2024). <b>UIF</b>: lavado de activos y financiamiento del terrorismo.</li>
<li><b>Ley Bases 27.742</b> (2024) creó el <b>RIGI</b>. Riesgo país: sobretasa frente a bonos de EE.UU. (en puntos básicos).</li>
</ul>`,

log: `
<h3>Series</h3>
<ul><li>Mirá las <b>diferencias</b> entre términos; si no cierran, probá <b>cocientes</b>; si tampoco, buscá dos series <b>alternadas</b>.</li></ul>
<h3>Porcentajes</h3>
<ul>
<li>Aumento de x% → multiplicá por (1 + x/100). Descuento → por (1 − x/100).</li>
<li>Para volver al original: dividí (si 6.400 es el 80%, el original es 6.400 ÷ 0,8).</li>
<li>+10% y luego −10% NO vuelve al mismo valor: queda 0,99.</li>
</ul>
<h3>Proporciones</h3>
<ul><li>Directa: más cantidad, más precio. Inversa: más obreros, menos días. Trabajo conjunto: sumá las fracciones por hora.</li></ul>
<h3>Lógica</h3>
<ul>
<li>«Si P entonces Q» equivale a «si no Q entonces no P» (contrarrecíproco). No equivale a «si Q entonces P» ni a «si no P entonces no Q».</li>
<li>Negar «todos son…» = «al menos uno no es…». Negar «ninguno» = «al menos uno sí».</li>
<li>«Algunos» no permite encadenar conclusiones: Todos A son B + algunos B son C ⇏ algunos A son C.</li>
</ul>`,

ver: `
<ul>
<li><b>sino</b> (contraposición) / <b>si no</b> (condición). <b>porque</b> (causa) / <b>por qué</b> (pregunta) / <b>porqué</b> (sustantivo).</li>
<li><b>hay</b> (haber) / <b>ahí</b> (lugar) / <b>ay</b> (queja). <b>a ver</b> (mirar) / <b>haber</b> (verbo).</li>
<li>Tildes: agudas con tilde si terminan en n, s o vocal; graves con tilde si NO terminan en n, s o vocal; esdrújulas siempre (exámenes).</li>
<li>Voz pasiva: ser + participio + «por» (agente).</li>
<li>Comprensión: buscá la idea principal (lo que sostiene todo el texto), no un detalle. Desconfiá de opciones con «siempre», «nunca», «todos».</li>
</ul>`,

tec: `
<ul>
<li>Phishing, ingeniería social, ransomware, DDoS/botnets, zero-day, deepfakes.</li>
<li>Defensas: 2FA, contraseñas únicas y largas, actualizaciones, copias de seguridad desconectadas.</li>
<li>https = conexión cifrada (no garantiza que el sitio sea legítimo). Asimétrica: clave pública (se comparte) / privada (nunca).</li>
<li>Metadatos: quién, cuándo, dónde, con qué; valiosos aun sin el contenido.</li>
<li>Leyes: 25.326 datos personales (2000) · 26.388 delitos informáticos (2008) · 27.411 Convenio de Budapest (2017).</li>
</ul>`,

eti: `
<ul>
<li><b>Ley 25.188</b> (1999) ética pública: probidad, declaraciones juradas, conflictos de intereses (excusarse), prohibición de regalos con motivo de la función.</li>
<li><b>Ley 27.275</b> (2016) acceso a la información pública, con excepciones (defensa, política exterior, inteligencia).</li>
<li>Art. 36 CN: defensa de la democracia y mandato de ley de ética.</li>
<li>Tratados con jerarquía constitucional: art. 75 inc. 22 (p. ej., Pacto de San José de Costa Rica). Lesa humanidad: imprescriptible.</li>
<li>Corrupción: Convención Interamericana (Ley 24.759) y Convención de la ONU (2003).</li>
<li>Deber de <b>reserva</b>: la información clasificada se protege aun después de dejar el cargo.</li>
</ul>`
};

window.CCHECK = [
  "Leí el instructivo de la ENI completo (horario, plataforma, duración, reglas)",
  "Tengo el DNI a mano",
  "Probé el enlace y el usuario de la plataforma antes del día",
  "Navegador actualizado (Chrome o el que pidan) y sin extensiones raras",
  "Cámara y micrófono probados, si los piden",
  "Internet estable; plan B: datos del celular compartidos",
  "Computadora cargada y con el cargador enchufado",
  "Notificaciones, WhatsApp y actualizaciones automáticas apagadas",
  "Lugar silencioso, con buena luz y escritorio despejado",
  "Avisé en casa que no me interrumpan",
  "Me conecto 20 minutos antes",
  "Dormí bien y comí algo liviano",
  "Agua a mano"
];

window.CTIPS = [
  "Leé el enunciado completo y fijate si pide la opción correcta o la INCORRECTA.",
  "Descartá primero las opciones absurdas; con dos que quedan, elegí la más precisa.",
  "Desconfiá de «siempre», «nunca», «todos» y «ninguno».",
  "No te trabes: si una tarda, marcala, seguí y volvé al final.",
  "Mirá el reloj a la mitad del tiempo: tenés que llevar la mitad de las preguntas.",
  "Antes de enviar, revisá que no quede ninguna sin responder (si no restan puntos las erradas).",
  "Ante un dato de actualidad que no sabés, elegí la opción más reciente y coherente con el contexto."
];
