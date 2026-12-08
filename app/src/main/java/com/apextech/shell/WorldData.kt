package com.apextech.shell

import android.content.Context
import android.util.Base64
import java.io.DataInputStream
import java.util.zip.GZIPInputStream

// ============================================================================
// Datos del mapa de conexiones. Generado a partir de:
// - ip -> país: ip-location-db / geo-whois-asn-country (CC0) con estadísticas de nro.net (CC BY 4.0)
// - contorno de la tierra y centros de países: world-atlas / Natural Earth (dominio público)
// - nombres en español: i18n-iso-countries (MIT)
// Todo queda dentro de la app: ninguna ip se envía a otro servicio.
// ============================================================================

object WorldData {
    const val COLS = 128
    const val ROWS = 50
    const val LAT_TOP = 80f
    const val LAT_BOTTOM = -58f

    /** Puntos de tierra (1 bit por celda, fila por fila). */
    val mask: ByteArray by lazy { Base64.decode(MASK, Base64.NO_WRAP) }

    fun land(col: Int, row: Int): Boolean {
        val i = row * COLS + col
        return (mask[i / 8].toInt() shr (7 - i % 8)) and 1 == 1
    }

    class Country(val code: String, val lat: Float, val lon: Float, val name: String)

    val countries: Map<String, Country> by lazy {
        COUNTRIES.joinToString("").split(';').associate { l ->
            val p = l.split('|', limit = 4)
            p[0] to Country(p[0], p[1].toFloat(), p[2].toFloat(), p[3].lowercase())
        }
    }

    fun name(code: String) = countries[code]?.name ?: if (code == "??") "desconocido" else code.lowercase()

    /** Bandera con indicadores regionales (se ve como emoji en android). */
    fun flag(code: String): String = if (code.length != 2 || !code.all { it in 'A'..'Z' }) "◌"
        else String(Character.toChars(0x1F1E6 + (code[0] - 'A'))) + String(Character.toChars(0x1F1E6 + (code[1] - 'A')))

    private const val MASK = "AAAAlfn//4AOAAAACAAAAAAAA0kAH/+AAAAGAH+AYAAAAAxquA//AAAAEAf/7AAAA+Ag8n8H/gAA4AD/////gH//////////+AGAIAAAAAAn////7wfA4A93////////B////hwDgAA8/////////AOD//wOAAAAPP//////+kABAH//h8AAAh3//////4HAAAA//+/wAAUf///////BgAAAH///4AADf///////wAAAAA///pgAA////////+AAAAAP///AAAD375////+AAAAAD//+AAAHi8Gf///+IAAAAA///AAABwe/3///+AAAAAAP//gAAAYQP9////RAAAAAB//wAAAD8Af////hgAAAAAP/4AAAB/2P////4gAAAAAB/AAAAA///7///+AAAAAAAHgYAAAf//fP///gAAAAAAA4AAAAP//7+P//wAAAAIAAGIgAAD//+/g+fAAAAAAAAA+IAAA///3wPDwAAAAAAAABwAAAP//9wDAeAAAAAAAAAEIAAD///gAQHggAAAAAAAAlwAAf///AGAQAAAAAAAAAD+AAD///wAgQSAAAAAAAAA/8AAAf/4AAKMAAAAAAAAAP/AAAH/8AABHMAAAAAAAAH/8AAB/+AAAJsQAAAAAAAB//4AAP/AAADBDwAAAAAAAP//AAB/wAAAMAcAAAAAAAD//gAAf8AAAAIAgAAAAAAAf/4AAH/EAAAAOgAAAAAAAH/8AAD/xAAAAPMAAAAAAAAf/AAA/4wAAAH/ABAAAAAAH/wAAH8IAAAH/4IAAAAAAB/wAAB/iAAAD//AAAAAAAAf4AAAfwAAAA//wAAAAAAAH8AAAD4AAAAH/+AAAAAAAB/AAAA8AAAAB9/AAAAAAAA+gAAAAAAAAAQHwEAAAAAAPwAAAAAAAAAAA4AgAAAAADwAAAAAAAAAAAAAIAAAAAA4AAAAAAAAAAAAgEAAAAAAcAAAAAAAAAAAAAGAAAAAAHAAAAAAAAAAAAAAAAAAAABgAAAAAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="

    private val COUNTRIES = arrayOf(
        "AU|-25.3|134.5|Australia;CN|36.6|103.8|China;JP|36.7|138.0|Japón;TH|15.1|101.0|Tailandia;PL|52.1|19.4|Polonia;IN|22.9|79.6|India;MY|3.6|114.7|Malasia;KR|36.5|127.9|República de Corea;SG|1.4|103.8|Singapur;HK|22.4|114.1|Hong Kong;TW|23.8|121.0|Taiwán;US|39.5|-98.5|Estados Unidos;KH|12.7|104.9|Camboya;PH|16.0|121.4|Filipinas;VN|16.7|106.3|Vietnam;NL|52.3|5.6|Países Bajos;IE|53.2|-8.1|Irlanda;DE|51.1|10.4|Alemania;BH|26.0|50.5|Bahrein;IT|43.5|12.1|Italia;ZA|-29.0|25.2|Sudáfrica;ID|-2.5|118.0|Indonesia;AE|23.9|54.3|Emiratos Árabes Unidos;CH|46.8|8.2|Suiza;ES|40.4|-3.6|España;IL|31.5|35.0|Israel;CA|56.1|-106.3|Canadá;NZ|-41.3|174.0|Nueva Zelanda;MX|23.9|-102.5|México;BR|-10.8|-53.1|Brasil;AR|-35.2|-65.2|Argentina;FR|46.6|2.5|Francia;SE|62.8|16.7|Suecia;GB|52.8|-1.6|Reino Unido;PS|31.9|35.2|Palestina;SA|24.1|44.5|Arabia Saudita;CL|-33.5|-70.7|Chile;GR|39.5|22.6|Grecia;AT|47.6|14.1|Austria;BE|50.6|4.6|Bélgica;LT|55.3|23.9|Lituania;FI|64.5|26.3|Finlandia;RU|61.5|100.0|Rusia;TR|39.0|35.4|Turquía;LV|56.9|24.9|Letonia;EE|58.7|25.8|Estonia;GE|42.2|43.5|Georgia;RO|45.9|25.0|Rumanía;AQ|-79.4|-47.8|Antártida;AM|40.3|44.9|Armenia;UA|49.2|31.3|Ucrania;CZ|49.7|15.3|República Checa;KZ|48.2|67.3|Kazajistán;DK|56.2|9.4|Dinamarca;SC|-4.7|55.5|Seychelles;BG|42.8|25.2|Bulgaria;IQ|33.0|43.7|Iraq;LU|49.8|6.1|Luxemburgo;VA|41.9|12.4|Santa Sede;CY|34.9|33.0|Chipre;RS|44.2|20.8|Serbia;IS|65.0|-18.6|Islandia;HR|45.2|16.4|Croacia;OM|20.6|56.1|Omán;IR|32.6|54.3|Irán;SK|48.7|19.5|Eslovaquia;UZ|41.8|63.1|Uzbekistán;CO|3.9|-73.1|Colombia;EC|-1.4|-78.4|Ecuador;GT|15.7|-90.4|Guatemala;PA|8.5|-80.1|Panamá;PE|-9.2|-74.4|Perú;NO|61.0|9.0|Noruega;SI|46.1|14.8|Eslovenia;HU|47.2|19.4|Hungría;JO|31.2|36.8|Jordania;MD|47.2|28.5|Moldavia;PT|39.7|-8.0|Portugal;QA|25.3|51.2|Catar;SY|35.0|38.5|República Árabe Siria;LB|33.9|35.9|Líbano;GP|16.2|-61.5|Guadalupe;GH|8.0|-1.2|Ghana;CW|12.2|-69.0|Curaçao;MK|41.6|21.7|Macedonia del Norte;TJ|38.5|71.0|Tayikistán;LI|47.1|9.5|Liechtenstein;JE|49.2|-2.1|Jersey;BA|44.2|17.8|Bosnia y Herzegovina;AZ|40.3|47.7|Azerbaiyán;BY|53.5|28.0|Bielorrusia;CI|7.6|-5.6|Costa de Marfil;KG|41.5|74.5|Kirguistán;LA|18.5|103.7|República Democrática Popular de Lao;BN|4.5|114.6|Brunei Darussalam;NP|28.2|83.9|Nepal;EG|26.5|29.9|Egipto;PK|29.9|69.3|Pakistán;IM|54.2|-4.5|Isla de Man;GG|49.5|-2.6|Guernsey;MT|35.9|14.4|Malta;GI|36.1|-5.3|Gibraltar;LY|27.0|18.0|Libia;YE|15.9|47.5|Yemen;DO|18.9|-70.5|República Dominicana;KE|0.6|37.8|Kenia;VE|7.1|-66.2|Venezuela;UY|-32.8|-56.0|Uruguay;LK|7.6|80.7|Sri Lanka;SZ|-26.6|31.5|Esuatini;CD|-2.9|23.6|Congo (República Democrática del);VI|17.7|-64.8|Islas Vírgenes de los Estados Unidos;VG|18.4|-64.6|Islas Vírgenes británicas;KW|29.3|47.6|Kuwait;BT|27.4|90.4|Bután;SM|43.9|12.5|San Marino;AL|41.1|20.0|Albania;PM|46.9|-56.3|San Pedro y Miquelón;ZW|-19.0|29.9|Zimbabue;MZ|-17.3|35.5|Mozambique;CR|10.0|-84.2|Costa Rica;NG|9.6|8.1|Nigeria;AO|-12.3|17.6|Angola;FO|62.2|-6.9|Islas Feroe;GL|74.7|-41.4|Groenlandia;MC|43.8|7.4|Mónaco;NU|-19.0|-169.9|Niue;PG|-6",
        ".6|144.2|Papua Nueva Guinea;FM|6.9|158.2|Micronesia;BD|23.9|90.2|Bangladesh;MN|46.8|103.1|Mongolia;TL|-8.8|125.9|Timor-Leste;SB|-9.6|160.2|Islas Salomón;VU|-15.2|166.8|Vanuatu;FJ|-17.7|178.1|Fiji;GU|13.4|144.8|Guam;CK|-21.2|-159.8|Islas Cook;TO|-21.2|-175.2|Tonga;MO|22.2|113.5|Macao;JM|18.2|-77.3|Jamaica;AF|33.8|66.0|Afganistán;GD|12.1|-61.7|Granada;PR|18.2|-66.5|Puerto Rico;BS|24.7|-78.0|Bahamas;KN|17.3|-62.7|Saint Kitts y Nevis;AG|17.1|-61.8|Antigua y Barbuda;BL|17.9|-62.8|Saint Barthélemy;MF|18.1|-63.1|Saint Martin (francesa);VC|13.3|-61.2|San Vicente y las Granadinas;MH|7.1|171.2|Islas Marshall;DM|15.4|-61.4|Dominica;KY|19.3|-81.3|Islas Caimán;MA|29.8|-8.5|Marruecos;ME|42.8|19.2|Montenegro;BB|13.2|-59.6|Barbados;LC|13.9|-61.0|Santa Lucía;PY|-23.2|-58.4|Paraguay;MV|4.2|73.5|Maldivas;NC|-21.3|165.5|Nueva Caledonia;WF|-14.3|-178.1|Wallis y Futuna;KP|40.2|127.2|República Popular Democrática de Corea;TM|39.1|59.4|Turkmenistán;AD|42.5|1.6|Andorra;PW|7.5|134.6|Palau;BZ|17.2|-88.7|Belice;HN|14.8|-86.6|Honduras;MQ|14.6|-61.0|Martinica;MM|21.2|96.5|Myanmar;DZ|28.2|2.6|Argelia;SV|13.7|-88.9|El Salvador;TT|10.4|-61.3|Trinidad y Tobago;CV|15.1|-23.6|Cabo Verde;BW|-22.2|23.8|Botswana;BO|-16.7|-64.7|Bolivia;CM|5.7|12.7|Camerún;XK|42.6|20.9|Kosovo;NI|12.8|-85.0|Nicaragua;LR|6.5|-9.3|Liberia;TZ|-6.3|34.8|Tanzania;ZM|-13.5|27.8|Zambia;TN|34.1|9.5|Túnez;MG|-19.4|46.7|Madagascar;NA|-22.1|17.2|Namibia;SD|16.0|29.9|Sudán;MW|-13.2|34.3|Malaui;MU|-20.3|57.6|Mauricio;ML|17.3|-3.5|Malí;BJ|9.6|2.3|Benin;RW|-2.0|29.9|Ruanda;CG|-0.8|15.2|Congo;UG|1.3|32.4|Uganda;GM|13.4|-15.4|Gambia;LS|-29.6|28.2|Lesoto;GN|10.4|-10.9|Guinea;BF|12.3|-1.8|Burkina Faso;SO|4.8|45.7|Somalia;SL|8.6|-11.8|Sierra Leona;NE|17.4|9.4|Níger;CF|6.6|20.5|República Centroafricana;TG|8.5|1.0|Togo;GS|-54.4|-36.7|Georgia del Sur y las Islas Sandwich del Sur;GA|-0.6|11.8|Gabón;SS|7.3|30.2|Sudán del Sur;BI|-3.4|29.9|Burundi;GQ|1.6|10.5|Guinea Ecuatorial;SN|14.4|-14.5|Senegal;MR|20.3|-10.3|Mauritania;DJ|11.7|42.6|Yibuti;RE|-21.1|55.5|Reunión;YT|-12.8|45.2|Mayotte;TD|15.3|18.6|Chad;SH|-16.0|-5.7|Santa Helena, Ascensión y Tristán de Acuña;NR|-0.5|166.9|Nauru;WS|-13.6|-172.4|Samoa;PF|-17.7|-149.4|Polinesia Francesa;BM|32.3|-64.8|Bermudas;SR|4.1|-55.9|Suriname;ET|8.6|39.6|Etiopía;MP|15.2|145.7|Islas Marianas del Norte;PN|-24.4|-128.3|Pitcairn;NF|-29.1|167.9|Isla Norfolk;FK|-51.7|-58.8|Islas Malvinas;MS|16.7|-62.2|Montserrat;TV|-8.5|179.2|Tuvalu;AI|18.2|-63.1|Anguila;AX|60.2|19.9|Islas Åland;SX|18.1|-63.1|Sint Maarten (neerlandesa);TC|21.8|-71.7|Islas Turcas y Caicos;AS|-14.3|-170.7|Samoa Americana;KI|1.9|173.0|Kiribati;HT|18.9|-72.7|Haití;IO|-7.3|72.4|Territorio Británico del Océano Índico;ER|15.4|38.8|Eritrea;KM|-11.7|43.3|Comoras;TF|-49.3|69.5|Tierras Australes Francesas;CU|21.6|-78.9|Cuba;GW|12.1|-14.9|Guinea Bissau;ST|0.2|6.6|Santo Tomé y Príncipe;AW|12.5|-70.0|Aruba;EH|24.2|-12.2|Sahara Occidental;GY|4.8|-59.0|Guyana;HM|-53.1|73.5|Heard e Islas McDonald"
    )
}

/** Busca el país de una ip v4 sin conexión (base de ~340 mil rangos, 390 kb comprimida). */
object GeoIp {
    @Volatile private var starts: IntArray? = null
    @Volatile private var idx: ByteArray? = null
    @Volatile private var codes: Array<String> = emptyArray()

    fun ready() = starts != null

    @Synchronized
    fun load(ctx: Context) {
        if (starts != null) return
        DataInputStream(GZIPInputStream(ctx.resources.openRawResource(R.raw.geo).buffered(), 65536)).use { d ->
            val magic = ByteArray(4); d.readFully(magic)
            val nc = d.readUnsignedShort()
            codes = Array(nc) { val b = ByteArray(2); d.readFully(b); String(b, Charsets.US_ASCII) }
            val n = d.readInt()
            val s = IntArray(n)
            var prev = 0L
            for (i in 0 until n) {
                var v = 0L; var shift = 0
                while (true) { val b = d.readUnsignedByte(); v = v or ((b and 0x7F).toLong() shl shift); if (b and 0x80 == 0) break; shift += 7 }
                prev += v
                s[i] = (prev - 0x80000000L).toInt()   // se guarda desplazado para comparar como entero con signo
            }
            val ix = ByteArray(n); d.readFully(ix)
            idx = ix; starts = s
        }
    }

    /** Código de país de dos letras, o "??". */
    fun country(ip: ByteArray): String {
        val s = starts ?: return "??"; val ix = idx ?: return "??"
        if (ip.size != 4) return "??"
        val v = ((((ip[0].toLong() and 0xFF) shl 24) or ((ip[1].toLong() and 0xFF) shl 16) or ((ip[2].toLong() and 0xFF) shl 8) or (ip[3].toLong() and 0xFF)) - 0x80000000L).toInt()
        var lo = 0; var hi = s.size - 1; var ans = 0
        while (lo <= hi) { val m = (lo + hi) ushr 1; if (s[m] <= v) { ans = m; lo = m + 1 } else hi = m - 1 }
        return codes.getOrElse(ix[ans].toInt() and 0xFF) { "??" }
    }

    /** Las ips privadas o reservadas no tienen país. */
    fun isPrivate(ip: ByteArray): Boolean {
        val a = ip[0].toInt() and 0xFF; val b = ip[1].toInt() and 0xFF
        return a == 10 || a == 127 || a == 0 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 100 && b in 64..127) || (a == 169 && b == 254) || a >= 224
    }
}
