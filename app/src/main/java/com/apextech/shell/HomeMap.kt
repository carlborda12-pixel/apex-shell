package com.apextech.shell

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.view.MotionEvent
import android.view.View
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin

/**
 * Inicio "mapa": el mundo en puntos con el día y la noche en tiempo real, Posadas latiendo
 * y arcos hacia los países con los que hablan tus apps (datos del firewall del escudo).
 * Cada conexión nueva viaja por su arco. La capa de tierra se dibuja una vez por minuto en un
 * bitmap; cada cuadro solo pinta arcos y paquetes, y sin animación no se redibuja.
 */
class HomeMapView(ctx: Context) : View(ctx) {
    class Dest(val code: String, val hits: Int, val trackers: Int)
    private class Shot(val code: String, val color: Int, val t0: Long)

    var dests: List<Dest> = emptyList()
        set(v) { field = v; invalidate() }
    var animate = true
        set(v) { field = v; invalidate() }
    var fwOn = false
    var status = ""
    var onTap: ((String?) -> Unit)? = null
    var onLong: (() -> Unit)? = null

    private val home = -27.37f to -55.9f
    private val shots = ArrayList<Shot>()
    private var base: Bitmap? = null
    private var baseMinute = -1L
    private var basePalette = 0
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1).toFloat() }
    private val hud = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.mono(ctx); textSize = ctx.sp(8.5f) * UiScale.f; letterSpacing = 0.08f }
    private val lbl = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.mono(ctx); textSize = ctx.sp(9f) * UiScale.f }
    private val path = Path()
    private val pm = PathMeasure()
    private val pos = FloatArray(2)
    private val pad get() = context.dp(14).toFloat()

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        val mapH = (width - 2 * pad) / WorldData.COLS * WorldData.ROWS * 1.25f
        setMeasuredDimension(width, (mapH + pad * 2 + context.dp(26)).toInt())
    }

    private val mapTop get() = pad + context.dp(14)
    private val mapH get() = height - mapTop - pad - context.dp(12)
    private fun x(lon: Float) = pad + (lon + 180f) / 360f * (width - 2 * pad)
    private fun y(lat: Float) = mapTop + (WorldData.LAT_TOP - lat) / (WorldData.LAT_TOP - WorldData.LAT_BOTTOM) * mapH

    /** Posición del sol (aprox.): declinación por día del año y longitud por hora UTC. */
    private fun sun(): Pair<Float, Float> {
        val c = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val doy = c.get(Calendar.DAY_OF_YEAR)
        val hours = c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60f
        val decl = 23.44f * sin(2 * PI.toFloat() / 365f * (doy - 81))
        var lon = (12f - hours) * 15f
        if (lon < -180) lon += 360; if (lon > 180) lon -= 360
        return decl to lon
    }

    private fun buildBase() {
        if (width == 0 || height == 0) return
        val minute = System.currentTimeMillis() / 60000
        if (base != null && minute == baseMinute && basePalette == T.p.primary && base!!.width == width && base!!.height == height) return
        baseMinute = minute; basePalette = T.p.primary
        val bmp = base?.takeIf { it.width == width && it.height == height } ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(0)
        val c = Canvas(bmp)
        val cw = (width - 2 * pad) / WorldData.COLS; val rh = mapH / WorldData.ROWS
        val r = max(1.1f, minOf(cw, rh) * 0.3f)
        val (decl, slon) = sun()
        val sd = sin(Math.toRadians(decl.toDouble())); val cd = cos(Math.toRadians(decl.toDouble()))
        for (row in 0 until WorldData.ROWS) {
            val lat = WorldData.LAT_TOP - (row + 0.5f) / WorldData.ROWS * (WorldData.LAT_TOP - WorldData.LAT_BOTTOM)
            val sl = sin(Math.toRadians(lat.toDouble())); val cl = cos(Math.toRadians(lat.toDouble()))
            for (col in 0 until WorldData.COLS) {
                val lon = (col + 0.5f) / WorldData.COLS * 360f - 180f
                val cz = sl * sd + cl * cd * cos(Math.toRadians((lon - slon).toDouble()))
                val land = WorldData.land(col, row)
                val px = pad + (col + 0.5f) * cw; val py = mapTop + (row + 0.5f) * rh
                if (land) {
                    dot.color = when { cz > 0.12 -> withAlpha(T.p.primary, 0x66); cz > -0.12 -> withAlpha(T.p.accent, 0x40); else -> withAlpha(T.p.primary, 0x1C) }
                    c.drawCircle(px, py, r, dot)
                } else if (col % 2 == 0 && row % 2 == 0) {
                    dot.color = withAlpha(T.p.secondary, 0x0C); c.drawCircle(px, py, r * 0.55f, dot)
                }
            }
        }
        // sol
        val sx = x(slon); val sy = y(decl)
        dot.color = withAlpha(T.p.accent, 0x30); c.drawCircle(sx, sy, context.dp(9).toFloat(), dot)
        dot.color = T.p.accent; c.drawCircle(sx, sy, context.dp(2.5f).toFloat(), dot)
        // marco tipo hud: esquinas
        line.color = withAlpha(T.p.primary, 0x80)
        val k = context.dp(10).toFloat(); val l = 1f; val rr = width - 1f; val b = height - 1f
        for ((cx, cy, dx, dy) in listOf(floatArrayOf(l, l, 1f, 1f), floatArrayOf(rr, l, -1f, 1f), floatArrayOf(l, b, 1f, -1f), floatArrayOf(rr, b, -1f, -1f)).map { listOf(it[0], it[1], it[2], it[3]) }) {
            c.drawLine(cx, cy, cx + k * dx, cy, line); c.drawLine(cx, cy, cx, cy + k * dy, line)
        }
        base = bmp
    }

    fun pulse(code: String, color: Int) {
        if (code.isEmpty() || WorldData.countries[code] == null) return
        shots.add(Shot(code, color, System.currentTimeMillis()))
        if (shots.size > 24) shots.removeAt(0)
        if (!animate) return
        invalidate()
    }

    private fun arcPath(dx: Float, dy: Float): Path {
        val ox = x(home.second); val oy = y(home.first)
        val dist = hypot(dx - ox, dy - oy)
        path.reset(); path.moveTo(ox, oy)
        path.quadTo((ox + dx) / 2, minOf(oy, dy) - dist * 0.3f, dx, dy)
        return path
    }

    override fun onDraw(c: Canvas) {
        buildBase()
        base?.let { c.drawBitmap(it, 0f, 0f, null) }
        val now = System.currentTimeMillis()
        val ox = x(home.second); val oy = y(home.first)

        // barrido de radar
        if (animate) {
            val sw = (now % 9000L) / 9000f
            val sx = pad + sw * (width - 2 * pad)
            line.color = withAlpha(T.p.primary, 0x22); c.drawLine(sx, mapTop, sx, mapTop + mapH, line)
        }

        // arcos
        val maxHits = dests.maxOfOrNull { it.hits }?.coerceAtLeast(1) ?: 1
        for ((i, d) in dests.withIndex()) {
            val k = WorldData.countries[d.code] ?: continue
            val dx = x(k.lon); val dy = y(k.lat)
            val bad = d.trackers * 2 > d.hits
            val col = when { bad -> T.p.danger; d.code == "AR" -> T.p.primary; else -> T.p.secondary }
            val p = arcPath(dx, dy)
            arc.strokeWidth = context.dp(0.7f + 1.8f * (ln(1f + d.hits) / ln(1f + maxHits))).toFloat()
            arc.color = withAlpha(col, 0x70); c.drawPath(p, arc)
            if (animate && hypot(dx - ox, dy - oy) > 6) {
                pm.setPath(p, false); val ph = ((now + i * 431) % 2600L) / 2600f
                pm.getPosTan(pm.length * ph, pos, null); dot.color = withAlpha(col, 0xCC); c.drawCircle(pos[0], pos[1], context.dp(1.6f).toFloat(), dot)
            }
            dot.color = col; c.drawCircle(dx, dy, context.dp(2.6f).toFloat(), dot)
            if (i < 4 && hypot(dx - ox, dy - oy) > context.dp(18)) {
                lbl.color = T.p.text; lbl.textAlign = if (dx > width * 0.78f) Paint.Align.RIGHT else Paint.Align.LEFT
                c.drawText(d.code, dx + if (lbl.textAlign == Paint.Align.RIGHT) -context.dp(5) else context.dp(5), dy - context.dp(4), lbl)
            }
        }

        // conexiones nuevas: un paquete brillante que viaja por su arco
        val it = shots.iterator()
        while (it.hasNext()) {
            val s = it.next(); val t = (now - s.t0) / 1100f
            if (t >= 1f) { it.remove(); continue }
            val k = WorldData.countries[s.code] ?: continue
            val p = arcPath(x(k.lon), y(k.lat)); pm.setPath(p, false)
            pm.getPosTan(pm.length * t, pos, null)
            dot.color = withAlpha(s.color, 0x50); c.drawCircle(pos[0], pos[1], context.dp(5f).toFloat(), dot)
            dot.color = s.color; c.drawCircle(pos[0], pos[1], context.dp(2.2f).toFloat(), dot)
        }

        // posadas
        dot.color = T.p.primary; c.drawCircle(ox, oy, context.dp(3.5f).toFloat(), dot)
        if (animate) {
            val w = (now % 2000L) / 2000f
            line.color = withAlpha(T.p.primary, ((1 - w) * 210).toInt()); c.drawCircle(ox, oy, context.dp(4) + context.dp(16) * w, line)
        } else { line.color = withAlpha(T.p.primary, 0x60); c.drawCircle(ox, oy, context.dp(9).toFloat(), line) }

        // textos del hud
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        hud.textAlign = Paint.Align.LEFT; hud.color = T.p.muted
        c.drawText("GEO.LIVE // 地図", pad, pad + context.dp(4), hud)
        hud.textAlign = Paint.Align.RIGHT
        hud.color = if (fwOn) T.p.primary else T.p.muted
        c.drawText((if (fwOn) "● fw on" else "○ fw off") + "   utc %02d:%02d".format(utc.get(Calendar.HOUR_OF_DAY), utc.get(Calendar.MINUTE)), width - pad, pad + context.dp(4), hud)
        hud.textAlign = Paint.Align.LEFT; hud.color = T.p.muted
        c.drawText("posadas  -27.37  -55.90", pad, height - pad + context.dp(4), hud)
        hud.textAlign = Paint.Align.RIGHT; hud.color = if (dests.any { it.trackers * 2 > it.hits }) T.p.danger else T.p.muted
        c.drawText(status, width - pad, height - pad + context.dp(4), hud)

        if (animate && isShown) postInvalidateDelayed(40)
    }

    private var downAt = 0L
    private val longPress = Runnable { onLong?.invoke(); downAt = 0 }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downAt = System.currentTimeMillis(); postDelayed(longPress, 550) }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(longPress); downAt = 0 }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                if (downAt == 0L) return true
                val hit = dests.mapNotNull { d -> WorldData.countries[d.code]?.let { d.code to hypot(x(it.lon) - e.x, y(it.lat) - e.y) } }.minByOrNull { it.second }
                performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                onTap?.invoke(if (hit != null && hit.second < context.dp(26)) hit.first else null)
            }
        }
        return true
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); base?.recycle(); base = null }
}
