package com.apextech.shell

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import org.json.JSONObject
import java.io.File
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max

// ============================================================================
// Mapa de conexiones por país · ticker de inteligencia
// ============================================================================

/** Mapa de puntos con arcos desde Posadas hacia los países a los que se conectan tus apps. */
class ConnMapView(ctx: Context) : View(ctx) {
    class Dest(val code: String, val hits: Int, val trackers: Int)

    var dests: List<Dest> = emptyList()
        set(v) { field = v; invalidate() }
    var selected: String? = null
        set(v) { field = v; invalidate() }
    var animate = true
    var onSelect: ((String) -> Unit)? = null

    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1).toFloat() }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.mono(ctx); textSize = ctx.sp(9.5f) * UiScale.f }
    private val path = Path()
    private val pos = FloatArray(2)
    private val pm = android.graphics.PathMeasure()
    private val home = -27.37f to -55.9f   // posadas

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        setMeasuredDimension(width, (width.toFloat() / WorldData.COLS * WorldData.ROWS * 1.18f).toInt())
    }

    private fun x(lon: Float) = (lon + 180f) / 360f * width
    private fun y(lat: Float) = (WorldData.LAT_TOP - lat) / (WorldData.LAT_TOP - WorldData.LAT_BOTTOM) * height

    override fun onDraw(c: Canvas) {
        val cw = width.toFloat() / WorldData.COLS; val rh = height.toFloat() / WorldData.ROWS
        val r = max(1.2f, minOf(cw, rh) * 0.28f)
        dot.color = withAlpha(T.p.primary, 0x38)
        for (row in 0 until WorldData.ROWS) for (col in 0 until WorldData.COLS)
            if (WorldData.land(col, row)) c.drawCircle((col + 0.5f) * cw, (row + 0.5f) * rh, r, dot)

        val ox = x(home.second); val oy = y(home.first)
        val now = System.currentTimeMillis()
        val maxHits = dests.maxOfOrNull { it.hits }?.coerceAtLeast(1) ?: 1
        for ((i, d) in dests.withIndex()) {
            val k = WorldData.countries[d.code] ?: continue
            val dx = x(k.lon); val dy = y(k.lat)
            val sel = d.code == selected
            val bad = d.trackers * 2 > d.hits
            val col = when { bad -> T.p.danger; d.code == "AR" -> T.p.primary; else -> T.p.secondary }
            val dist = hypot(dx - ox, dy - oy)
            path.reset(); path.moveTo(ox, oy)
            path.quadTo((ox + dx) / 2, minOf(oy, dy) - dist * 0.28f, dx, dy)
            arc.strokeWidth = context.dp(0.8f + 2.2f * (ln(1f + d.hits) / ln(1f + maxHits))).toFloat()
            arc.color = withAlpha(col, if (sel) 0xFF else if (selected == null) 0x99 else 0x33)
            c.drawPath(path, arc)
            if (animate && dist > 4) {
                pm.setPath(path, false)
                val ph = ((now + i * 377) % 2200L) / 2200f
                pm.getPosTan(pm.length * ph, pos, null)
                dot.color = col; c.drawCircle(pos[0], pos[1], context.dp(2f).toFloat(), dot)
            }
            dot.color = col; c.drawCircle(dx, dy, context.dp(if (sel) 4.5f else 3f).toFloat(), dot)
            if (sel || i < 5) {
                txt.color = if (sel) T.p.text else T.p.muted
                txt.textAlign = if (dx > width * 0.8f) Paint.Align.RIGHT else Paint.Align.LEFT
                c.drawText("${d.code} ${d.hits}", dx + (if (txt.textAlign == Paint.Align.RIGHT) -context.dp(6) else context.dp(6)), dy - context.dp(4), txt)
            }
        }
        // origen
        dot.color = T.p.primary; c.drawCircle(ox, oy, context.dp(4f).toFloat(), dot)
        if (animate) {
            val w = (now % 1800L) / 1800f
            ring.color = withAlpha(T.p.primary, ((1 - w) * 200).toInt())
            c.drawCircle(ox, oy, context.dp(4) + context.dp(14) * w, ring)
            postInvalidateDelayed(33)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            val hit = dests.mapNotNull { d -> WorldData.countries[d.code]?.let { d.code to hypot(x(it.lon) - e.x, y(it.lat) - e.y) } }.minByOrNull { it.second }
            if (hit != null && hit.second < context.dp(26)) { performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); onSelect?.invoke(hit.first) }
        }
        return true
    }
}

/** Línea que pasa novedades de seguridad en el inicio. Quieta en modo eco. */
class TickerView(ctx: Context) : View(ctx) {
    class Item(val text: String, val color: Int)

    private var items: List<Item> = emptyList()
    private var offset = 0f
    private var last = 0L
    private var idx = 0
    var animate = true
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.mono(ctx); textSize = ctx.sp(10.5f) * UiScale.f }
    private val line = Paint().apply { strokeWidth = ctx.dp(1).toFloat() }
    private val sep = "   ◆   "

    fun set(list: List<Item>) { items = list; if (idx >= list.size) idx = 0; invalidate() }

    fun push(it: Item) {
        if (items.firstOrNull()?.text == it.text) return
        items = (listOf(it) + items).take(16); invalidate()
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), context.dp(28))

    override fun onDraw(c: Canvas) {
        line.color = T.p.line
        c.drawLine(0f, 0f, width.toFloat(), 0f, line); c.drawLine(0f, height - 1f, width.toFloat(), height - 1f, line)
        if (items.isEmpty()) return
        val by = height / 2f - (p.descent() + p.ascent()) / 2
        if (!animate) {
            val it = items[idx % items.size]
            p.color = it.color; p.textAlign = Paint.Align.CENTER
            val t = if (p.measureText(it.text) > width - context.dp(16)) it.text.take((it.text.length * (width - context.dp(24)) / p.measureText(it.text)).toInt()) + "…" else it.text
            c.drawText(t, width / 2f, by, p)
            removeCallbacks(next); postDelayed(next, 5000)
            return
        }
        p.textAlign = Paint.Align.LEFT
        val now = System.currentTimeMillis()
        if (last != 0L) offset -= (now - last) * context.dp(32) / 1000f
        last = now
        var x = offset
        var total = 0f
        for (it in items) total += p.measureText(it.text) + p.measureText(sep)
        if (-offset > total) offset += total
        x = offset
        while (x < width) {
            for (it in items) {
                p.color = it.color; c.drawText(it.text, x, by, p); x += p.measureText(it.text)
                p.color = T.p.line; c.drawText(sep, x, by, p); x += p.measureText(sep)
                if (x > width) break
            }
            if (total <= 0f) break
        }
        postInvalidateDelayed(33)
    }

    private val next = Runnable { idx++; invalidate() }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(next); last = 0L }
}

/** Arma los mensajes del ticker con lo que ya sabe apex (sin pedidos de red). */
object TickerFeed {
    @Volatile private var kevCache: List<String> = emptyList()
    @Volatile private var kevAt = 0L

    /** Vulnerabilidades agregadas al catálogo en los últimos 10 días (del archivo ya descargado). */
    private fun recentKev(ctx: Context): List<String> {
        if (System.currentTimeMillis() - kevAt < 6 * 3600_000L) return kevCache
        kevAt = System.currentTimeMillis()
        val f = File(ctx.filesDir, "kev.json")
        if (!f.exists()) return emptyList()
        kevCache = try {
            val arr = JSONObject(f.readText()).getJSONArray("vulnerabilities")
            val limit = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(System.currentTimeMillis() - 10 * 86_400_000L))
            (0 until arr.length()).map { arr.getJSONObject(it) }.filter { it.optString("dateAdded") >= limit }.sortedByDescending { it.optString("dateAdded") }
                .take(4).map { "${it.optString("cveID").lowercase()} · ${it.optString("vendorProject").lowercase()} ${it.optString("product").lowercase()} · explotada" }
        } catch (e: Exception) { emptyList() }
        return kevCache
    }

    fun build(a: MainActivity, done: (List<TickerView.Item>) -> Unit) {
        val p = a.prefs
        BG.execute {
            val out = ArrayList<TickerView.Item>()
            val evs = Watchdog.events(p).filter { System.currentTimeMillis() - it.t < 86_400_000L }
            for (e in evs.take(2)) out += TickerView.Item("⚠ ${e.title}", T.p.danger)
            val st = SiteMonitor.state(p)
            for (s in SiteMonitor.sites(p)) {
                val x = st[s.url] ?: continue
                out += if (!x.up) TickerView.Item("▼ ${s.name} caído", T.p.danger) else TickerView.Item("▲ ${s.name} en línea · ${x.ms} ms", T.p.primary)
                if (x.certDays in 0..20) out += TickerView.Item("cert de ${s.name} vence en ${x.certDays} d", T.p.accent)
            }
            if (FwStore.running) {
                out += TickerView.Item("firewall · ${"%,d".format(FwStore.total).replace(',', '.')} consultas · ${FwStore.blockedTotal} bloqueadas · ${FwStore.countries.size} países", T.p.secondary)
                FwStore.recent(200).filter { it.blocked }.distinctBy { it.domain }.take(3).forEach { out += TickerView.Item("⛔ ${it.domain} · ${it.app}", T.p.danger) }
                FwStore.countries.values.filter { it.code != "AR" }.sortedByDescending { it.hits }.take(2).forEach { c ->
                    out += TickerView.Item("◎ ${c.hits} conexiones a ${WorldData.name(c.code)}", T.p.secondary)
                }
            } else out += TickerView.Item("firewall apagado · mantené el reloj para opciones", T.p.muted)
            for (k in recentKev(a)) out += TickerView.Item(k, T.p.accent)
            Weather.cached(p)?.let { w -> out += TickerView.Item("${Weather.CITY} ${w.temp.toInt()}° · lluvia ${w.rain}%", T.p.text) }
            val bat = SysStats.bat(a)
            out += TickerView.Item("batería ${bat.level}%${if (bat.charging) " · cargando" else ""} · ${SysStats.netLabel(a)}", T.p.muted)
            if (AlarmService.armed) out.add(0, TickerView.Item("alarma antirrobo armada", T.p.danger))
            MAIN.post { done(out) }
        }
    }

    fun fromEntry(e: FwStore.Entry): TickerView.Item? = when {
        e.blocked && e.why == "rastreador" -> TickerView.Item("⛔ rastreador ${e.domain} · ${e.app}", T.p.danger)
        e.blocked -> TickerView.Item("⛔ ${e.domain} · ${e.why}", T.p.danger)
        e.firstCountry && e.country.isNotEmpty() -> TickerView.Item("◎ primera conexión a ${WorldData.name(e.country)} · ${e.app}", T.p.secondary)
        else -> null
    }
}
