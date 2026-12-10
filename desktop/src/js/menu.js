// Menú de aplicaciones al estilo Kali: categorías numeradas con sus herramientas.
// Lo usan el panel de Apex Deck y el menú inicio del modo interfaz. Destino: página o "lab:<herramienta>".
"use strict";
const ApexMenu = [
  ["01", "estado del equipo", "shield", [["inicio", "home", "home"], ["escudo del pc", "shield", "shield"], ["conexiones por país", "globe", "conns"], ["procesos", "cpu", "procs"]]],
  ["02", "recopilación de información", "search", [["whois", "search", "lab:whois"], ["dns y mail", "globe", "lab:dns"], ["ping", "radar", "lab:ping"], ["traceroute", "radar", "lab:trace"], ["puertos de tu red", "radar", "lab:ports"], ["subredes ipv4", "list", "lab:subnet"]]],
  ["03", "análisis web", "lock", [["certificados tls", "lock", "lab:tls"], ["cabeceras http", "shield", "lab:headers"], ["auditar mis sistemas", "radar", "systems"]]],
  ["04", "análisis de vulnerabilidades", "bug", [["vulnerabilidades explotadas", "bug", "lab:kev"], ["analizar ejecutable", "bug", "lab:exe"], ["¿dns manipulado?", "warn", "lab:dnschk"]]],
  ["05", "criptografía", "file", [["decodificador", "list", "lab:dec"], ["hashes", "file", "lab:hash"]]],
  ["06", "red", "globe", [["test de velocidad", "power", "lab:speed"], ["conexiones en vivo", "globe", "conns"]]],
  ["07", "ingeniería social", "eye", [["quiz de phishing", "eye", "lab:quiz"]]],
  ["08", "monitoreo", "clock", [["mis sistemas", "radar", "systems"]]],
  ["09", "referencia", "list", [["machetes", "list", "lab:cheats"], ["laboratorio completo", "flask", "lab"]]],
  ["10", "academia", "cap", [["ruta de aprendizaje", "cap", "learn"], ["terminal de práctica", "term", "learn:term"], ["repaso", "star", "learn:review"]]],
];
/** Todas las herramientas en una lista plana (para buscar). */
const ApexMenuItems = ApexMenu.flatMap(([num, cat, , items]) => items.map(([n, ic, to]) => ({ n, ic, to, cat: `${num} - ${cat}` })))
  .filter((x, i, a) => a.findIndex(y => y.to === x.to) === i);
/** Prompt estilo terminal de kali para los títulos. */
const ApexPrompt = {
  user: () => (localStorage.getItem("apx_user") || "apex").toLowerCase().replace(/[^a-z0-9._-]/g, "") || "apex",
  path: t => "~/" + String(t).toLowerCase().normalize("NFD").replace(/[̀-ͯ]/g, "").replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, ""),
};
