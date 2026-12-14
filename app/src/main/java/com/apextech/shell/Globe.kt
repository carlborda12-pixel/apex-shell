package com.apextech.shell

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Inicio "globo": la Tierra completa en puntos, girando despacio, con el día y la noche en tiempo real
 * y arcos desde Posadas a los países con los que hablan tus apps (datos del firewall del escudo).
 * Se puede girar con el dedo. Los puntos se dibujan agrupados (seis drawPoints por cuadro) y en
 * modo eco o sin animación queda quieto.
 */
class GlobeView(ctx: Context) : View(ctx) {
    class Dest(val code: String, val hits: Int, val trackers: Int)
    private class Shot(val code: String, val color: Int, val t0: Long)
    private class Arc(val code: String, val color: Int, val sp: FloatArray, val cp: FloatArray, val sl: FloatArray, val cl: FloatArray, val h: FloatArray)

    var dests: List<Dest> = emptyList()
        set(v) { field = v; buildArcs(); invalidate() }
    var animate = true
        set(v) { field = v; lastFrame = 0; invalidate() }
    var fwOn = false
    var status = ""
    var onTap: ((String?) -> Unit)? = null
    /**
     * Modo escudo (pantalla de bloqueo): la "A" de ApexTech gigante detrás, una cúpula verde alrededor del globo,
     * los bloqueos del firewall chocando contra la cúpula y la barra verde del logo abajo.
     */
    var shield = false
    private class Hit(val ang: Float, val t0: Long)
    private val hits = ArrayList<Hit>()
    /** Un bloqueo del firewall: una línea roja que viene de afuera y choca contra la cúpula. */
    fun hit(seed: String, at: Long = System.currentTimeMillis()) {
        hits.add(Hit(((seed.hashCode() and 0xffff) / 65535f) * 2f * PI.toFloat(), at)); while (hits.size > 8) hits.removeAt(0)
        if (animate) invalidate()
    }
    private val aPath = Path().apply { moveTo(413f, 40f); lineTo(698f, 610f); lineTo(583f, 610f); lineTo(413f, 268f); lineTo(242f, 610f); lineTo(128f, 610f); close() }
    private val brand = 0xFF2EE08E.toInt()
    private val bone = 0xFFF4F4F0.toInt()
    private val domeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1.6f).toFloat(); pathEffect = android.graphics.DashPathEffect(floatArrayOf(ctx.dp(13).toFloat(), ctx.dp(7).toFloat()), 0f) }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG)
    private var ringFor = 0
    private val hitP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1.3f).toFloat(); pathEffect = android.graphics.DashPathEffect(floatArrayOf(ctx.dp(3).toFloat(), ctx.dp(3).toFloat()), 0f) }

    /** Milisegundos entre cuadros: 66 (15 por segundo) alcanza porque gira despacio. */
    var frameMs = 66L
    var onLong: (() -> Unit)? = null

    private val home = -27.37f to -55.9f
    private val tilt = Math.toRadians(-14.0)
    private var lon0 = Math.toRadians(-55.9 + 25)   // arranca con Posadas a la vista
    /** Gira el globo para que esa longitud quede al centro (para dibujarlo quieto, como en el fondo de bloqueo). */
    fun centerOn(lon: Double) { lon0 = Math.toRadians(lon); invalidate() }
    private var lastFrame = 0L
    private var dragUntil = 0L
    private val spinPerMs = 2 * PI / 120_000.0       // una vuelta cada 2 minutos

    // puntos de tierra: seno y coseno de latitud y longitud
    private val sp: FloatArray; private val cp: FloatArray; private val sl: FloatArray; private val cl: FloatArray
    init {
        val la = ArrayList<Float>(); val lo = ArrayList<Float>()
        for (row in 0 until WorldData.ROWS) for (col in 0 until WorldData.COLS) if (WorldData.land(col, row)) {
            la += WorldData.LAT_TOP - (row + 0.5f) / WorldData.ROWS * (WorldData.LAT_TOP - WorldData.LAT_BOTTOM)
            lo += (col + 0.5f) / WorldData.COLS * 360f - 180f
        }
        val n = la.size
        sp = FloatArray(n); cp = FloatArray(n); sl = FloatArray(n); cl = FloatArray(n)
        for (i in 0 until n) { val p = Math.toRadians(la[i].toDouble()); val l = Math.toRadians(lo[i].toDouble()); sp[i] = sin(p).toFloat(); cp[i] = cos(p).toFloat(); sl[i] = sin(l).toFloat(); cl[i] = cos(l).toFloat() }
    }
    private val buckets = Array(6) { FloatArray(sp.size * 2) }
    private val counts = IntArray(6)

    private val pts = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1).toFloat() }
    private val arcP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = ctx.dp(1.4f).toFloat() }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hud = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.mono(ctx); textSize = ctx.sp(8.5f) * UiScale.f; letterSpacing = 0.08f }
    private val lbl = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.mono(ctx); textSize = ctx.sp(9f) * UiScale.f }
    private val path = Path()
    private var arcs: List<Arc> = emptyList()
    private val shots = ArrayList<Shot>()
    private var glowFor = 0

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        if (shield) { setMeasuredDimension(width, (min(width, context.dp(430)) * 1.06f).toInt() + context.dp(18)); return }
        setMeasuredDimension(width, min(width, context.dp(430)) + context.dp(18))
    }

    private val cx get() = width / 2f
    private val cy get() = if (shield) context.dp(18) + (height - context.dp(18)) * 0.47f else context.dp(18) + (height - context.dp(18)) / 2f
    private val radius get() = if (shield) min(width, height - context.dp(18)) / 2f * 0.6f else (min(width, height - context.dp(18)) / 2f) * 0.86f

    // -------------------------------------------------------------- arcos (círculo máximo con altura)
    private fun buildArcs() {
        arcs = dests.take(12).mapNotNull { d ->
            val k = WorldData.countries[d.code] ?: return@mapNotNull null
            if (d.code == "AR") return@mapNotNull null
            val col = if (d.trackers * 2 > d.hits) T.p.danger else T.p.secondary
            val n = 32
            val a = vec(home.first, home.second); val b = vec(k.lat, k.lon)
            val ang = acos((a[0] * b[0] + a[1] * b[1] + a[2] * b[2]).coerceIn(-1.0, 1.0))
            if (ang < 0.02) return@mapNotNull null
            val s = FloatArray(n + 1); val c = FloatArray(n + 1); val s2 = FloatArray(n + 1); val c2 = FloatArray(n + 1); val hh = FloatArray(n + 1)
            for (i in 0..n) {
                val t = i / n.toDouble()
                val k1 = sin((1 - t) * ang) / sin(ang); val k2 = sin(t * ang) / sin(ang)
                val x = k1 * a[0] + k2 * b[0]; val y = k1 * a[1] + k2 * b[1]; val z = k1 * a[2] + k2 * b[2]
                val len = sqrt(x * x + y * y + z * z)
                val lat = asin(z / len); val lon = atan2(y, x)
                s[i] = sin(lat).toFloat(); c[i] = cos(lat).toFloat(); s2[i] = sin(lon).toFloat(); c2[i] = cos(lon).toFloat()
                hh[i] = (1 + 0.16 * sin(PI * t) * min(ang, 1.6)).toFloat()
            }
            Arc(d.code, col, s, c, s2, c2, hh)
        }
    }
    private fun vec(lat: Float, lon: Float): DoubleArray { val p = Math.toRadians(lat.toDouble()); val l = Math.toRadians(lon.toDouble()); return doubleArrayOf(cos(p) * cos(l), cos(p) * sin(l), sin(p)) }

    fun pulse(code: String, color: Int) {
        if (code.isEmpty() || code == "AR" || arcs.none { it.code == code }) return
        shots.add(Shot(code, color, System.currentTimeMillis())); if (shots.size > 20) shots.removeAt(0)
        if (animate) invalidate()
    }

    // -------------------------------------------------------------- proyección
    private var sL0 = 0f; private var cL0 = 1f; private val sT = sin(tilt).toFloat(); private val cT = cos(tilt).toFloat()
    private val out = FloatArray(3)
    /** Proyección ortográfica: x, y en pantalla y z (>0 = cara visible). */
    private fun proj(sPhi: Float, cPhi: Float, sLam: Float, cLam: Float, h: Float = 1f) {
        val sd = sLam * cL0 - cLam * sL0; val cd = cLam * cL0 + sLam * sL0
        val x = cPhi * sd; val y = cT * sPhi - sT * cPhi * cd; val z = sT * sPhi + cT * cPhi * cd
        out[0] = cx + radius * x * h; out[1] = cy - radius * y * h; out[2] = z
    }

    override fun onDraw(c: Canvas) {
        val now = System.currentTimeMillis()
        if (animate && now > dragUntil) { if (lastFrame != 0L) lon0 -= (now - lastFrame) * spinPerMs }
        lastFrame = now
        sL0 = sin(lon0).toFloat(); cL0 = cos(lon0).toFloat()
        val R = radius

        // atmósfera
        if (glowFor != width * 31 + height + T.p.primary) {
            glowFor = width * 31 + height + T.p.primary
            glow.shader = RadialGradient(cx, cy, R * 1.2f, intArrayOf(withAlpha(T.p.primary, 0x26), withAlpha(T.p.primary, 0x26), 0), floatArrayOf(0f, 0.8f, 1f), Shader.TileMode.CLAMP)
        }
        if (shield) {
            val sA = R * 2.9f / 570f
            c.save(); c.translate(cx - 413f * sA, cy - R * 1.62f - 40f * sA); c.scale(sA, sA)
            dot.color = withAlpha(bone, 0x0D); c.drawPath(aPath, dot)
            line.color = withAlpha(bone, 0x6B); val lw = line.strokeWidth; line.strokeWidth = context.dp(1.2f) / sA; c.drawPath(aPath, line); line.strokeWidth = lw
            c.restore()
        }
        c.drawCircle(cx, cy, R * 1.2f, glow)
        dot.color = withAlpha(T.p.surface, 0xF2); c.drawCircle(cx, cy, R, dot)

        // paralelos y meridianos
        line.color = withAlpha(T.p.secondary, 0x1E)
        for (lat in listOf(-60, -30, 0, 30, 60)) graticule(c, lat.toDouble(), null)
        for (lon in -180 until 180 step 30) graticule(c, null, lon.toDouble())

        // tierra con día y noche
        val (decl, slon) = sun()
        val sd = sin(Math.toRadians(decl.toDouble())).toFloat(); val cdd = cos(Math.toRadians(decl.toDouble())).toFloat()
        val ss = sin(Math.toRadians(slon.toDouble())).toFloat(); val cs = cos(Math.toRadians(slon.toDouble())).toFloat()
        counts.fill(0)
        for (i in sp.indices) {
            proj(sp[i], cp[i], sl[i], cl[i]); if (out[2] <= 0f) continue
            val cz = sp[i] * sd + cp[i] * cdd * (cl[i] * cs + sl[i] * ss)
            val light = if (cz > 0.12f) 0 else if (cz > -0.12f) 1 else 2
            val b = light * 2 + if (out[2] > 0.45f) 0 else 1
            val k = counts[b]; buckets[b][k] = out[0]; buckets[b][k + 1] = out[1]; counts[b] = k + 2
        }
        val base = R / 75f
        for (b in 0 until 6) {
            if (counts[b] == 0) continue
            val front = b % 2 == 0
            pts.color = when (b / 2) { 0 -> withAlpha(T.p.primary, if (front) 0xB0 else 0x55); 1 -> withAlpha(T.p.accent, if (front) 0x80 else 0x40); else -> withAlpha(T.p.primary, if (front) 0x34 else 0x1C) }
            pts.strokeWidth = base * if (front) 2.2f else 1.5f
            c.drawPoints(buckets[b], 0, counts[b], pts)
        }
        line.color = withAlpha(T.p.primary, 0x70); c.drawCircle(cx, cy, R, line)

        // arcos
        for ((ai, a) in arcs.withIndex()) {
            path.reset(); var pen = false
            for (i in a.sp.indices) {
                proj(a.sp[i], a.cp[i], a.sl[i], a.cl[i], a.h[i])
                val vis = out[2] > -0.08f || hypot(out[0] - cx, out[1] - cy) > R
                if (!vis) { pen = false; continue }
                if (pen) path.lineTo(out[0], out[1]) else path.moveTo(out[0], out[1]); pen = true
            }
            arcP.color = withAlpha(a.color, 0xB0); c.drawPath(path, arcP)
            proj(a.sp.last(), a.cp.last(), a.sl.last(), a.cl.last())
            if (out[2] > 0f) {
                dot.color = a.color; c.drawCircle(out[0], out[1], context.dp(2.8f).toFloat(), dot)
                if (ai < 5) { lbl.color = T.p.text; c.drawText(a.code, out[0] + context.dp(5), out[1] - context.dp(4), lbl) }
            }
            if (animate) {
                val t = ((now + ai * 433) % 2600L) / 2600f; val i = (t * (a.sp.size - 1)).toInt()
                proj(a.sp[i], a.cp[i], a.sl[i], a.cl[i], a.h[i])
                if (out[2] > -0.08f) { dot.color = withAlpha(a.color, 0xDD); c.drawCircle(out[0], out[1], context.dp(1.7f).toFloat(), dot) }
            }
        }
        // conexiones nuevas
        val it = shots.iterator()
        while (it.hasNext()) {
            val s = it.next(); val t = (now - s.t0) / 1200f
            if (t >= 1f) { it.remove(); continue }
            val a = arcs.firstOrNull { it.code == s.code } ?: continue
            val i = (t * (a.sp.size - 1)).toInt()
            proj(a.sp[i], a.cp[i], a.sl[i], a.cl[i], a.h[i])
            if (out[2] > -0.08f) { dot.color = withAlpha(s.color, 0x50); c.drawCircle(out[0], out[1], context.dp(5.5f).toFloat(), dot); dot.color = s.color; c.drawCircle(out[0], out[1], context.dp(2.3f).toFloat(), dot) }
        }

        // posadas
        val hp = Math.toRadians(home.first.toDouble()); val hl = Math.toRadians(home.second.toDouble())
        proj(sin(hp).toFloat(), cos(hp).toFloat(), sin(hl).toFloat(), cos(hl).toFloat())
        if (out[2] > 0f) {
            dot.color = T.p.primary; c.drawCircle(out[0], out[1], context.dp(3.8f).toFloat(), dot)
            val w = if (animate) (now % 2000L) / 2000f else 0.4f
            line.color = withAlpha(T.p.primary, ((1 - w) * 220).toInt()); c.drawCircle(out[0], out[1], context.dp(5) + context.dp(14) * w, line)
        }

        if (shield) drawShield(c, now, R)

        // textos
        if (shield) { if (animate && isShown) postInvalidateDelayed(frameMs); return }
        hud.textAlign = Paint.Align.LEFT; hud.color = T.p.muted
        c.drawText("GLOBE.LIVE // 地球", 0f, context.dp(10).toFloat(), hud)
        hud.textAlign = Paint.Align.RIGHT; hud.color = if (fwOn) T.p.primary else T.p.muted
        c.drawText(if (fwOn) "● fw on" else "○ fw off", width.toFloat(), context.dp(10).toFloat(), hud)
        if (status.isNotEmpty()) { hud.textAlign = Paint.Align.CENTER; hud.color = if (dests.any { it.trackers * 2 > it.hits }) T.p.danger else T.p.muted; c.drawText(status, cx, height - context.dp(2).toFloat(), hud) }

        if (animate && isShown) postInvalidateDelayed(frameMs)
    }

    private fun drawShield(c: Canvas, now: Long, R: Float) {
        val d2 = R * 1.1f
        if (ringFor != width * 31 + height) {
            ringFor = width * 31 + height
            ring.shader = RadialGradient(cx, cy, d2 + context.dp(6), intArrayOf(0, 0, withAlpha(brand, 0x1A), 0), floatArrayOf(0f, R / (d2 + context.dp(6)), 0.9f, 1f), Shader.TileMode.CLAMP)
        }
        c.drawCircle(cx, cy, d2 + context.dp(6), ring)
        domeP.color = withAlpha(brand, 0xD8); domeP.setShadowLayer(context.dp(6).toFloat(), 0f, 0f, brand)
        c.save(); c.rotate(((now / 120L) % 360L).toFloat() * if (animate) 1f else 0f, cx, cy); c.drawCircle(cx, cy, d2, domeP); c.restore()
        dot.color = withAlpha(brand, 0x8C)
        for (i in 0 until 24) { val a = i / 24.0 * 2 * PI; c.drawCircle(cx + (cos(a) * d2).toFloat(), cy + (sin(a) * d2).toFloat(), context.dp(1.2f).toFloat(), dot) }
        // bloqueos de los últimos 10 minutos: líneas rojas que chocan contra la cúpula
        val it = hits.iterator()
        while (it.hasNext()) {
            val h = it.next(); val age = now - h.t0
            if (age > 600_000L) { it.remove(); continue }
            val fade = (1f - age / 600_000f).coerceIn(0.25f, 1f)
            val grow = if (age < 1200L) age / 1200f else 1f
            val ca = cos(h.ang); val sa = sin(h.ang)
            val r0 = d2 * 1.36f; val r1 = r0 - (r0 - d2) * grow
            hitP.color = withAlpha(T.p.danger, (0xCC * fade).toInt())
            c.drawLine(cx + ca * r0, cy + sa * r0, cx + ca * r1, cy + sa * r1, hitP)
            if (grow >= 1f) {
                val pulse = if (age < 2400L) 1f + (2400L - age) / 2400f else 1f
                dot.color = withAlpha(T.p.danger, (0x5A * fade).toInt()); c.drawCircle(cx + ca * d2, cy + sa * d2, context.dp(6) * pulse, dot)
                dot.color = withAlpha(T.p.danger, (0xFF * fade).toInt()); c.drawCircle(cx + ca * d2, cy + sa * d2, context.dp(2.4f).toFloat(), dot)
            }
        }
        // la barra verde del logo, abajo
        dot.color = brand; dot.setShadowLayer(context.dp(10).toFloat(), 0f, 0f, brand)
        val bw = R * 0.48f; val by = cy + d2 + context.dp(14)
        c.drawRect(cx - bw / 2, by, cx + bw / 2, by + R * 0.095f, dot)
        dot.clearShadowLayer()
    }

    private fun graticule(c: Canvas, lat: Double?, lon: Double?) {
        path.reset(); var pen = false
        for (i in 0..72) {
            val la = lat ?: (-90.0 + i * 2.5); val lo = lon ?: (-180.0 + i * 5.0)
            val p = Math.toRadians(la); val l = Math.toRadians(lo)
            proj(sin(p).toFloat(), cos(p).toFloat(), sin(l).toFloat(), cos(l).toFloat())
            if (out[2] < 0f) { pen = false; continue }
            if (pen) path.lineTo(out[0], out[1]) else path.moveTo(out[0], out[1]); pen = true
        }
        c.drawPath(path, line)
    }

    private var sunMin = -1L
    private var sunPos = 0f to 0f
    /** Posición del sol: se recalcula una vez por minuto. */
    private fun sun(): Pair<Float, Float> {
        val m = System.currentTimeMillis() / 60000
        if (m != sunMin) { sunMin = m; sunPos = sunNow() }
        return sunPos
    }
    private fun sunNow(): Pair<Float, Float> {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val hours = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60f
        val decl = 23.44f * sin(2 * PI.toFloat() / 365f * (cal.get(Calendar.DAY_OF_YEAR) - 81))
        var lon = (12f - hours) * 15f; if (lon < -180) lon += 360f; if (lon > 180) lon -= 360f
        return decl to lon
    }

    // -------------------------------------------------------------- toques: tocar, girar con el dedo, mantener
    private var downX = 0f; private var downY = 0f; private var lastX = 0f; private var moved = false; private var downAt = 0L
    private val longPress = Runnable { if (!moved) { onLong?.invoke(); downAt = 0 } }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; lastX = e.x; moved = false; downAt = System.currentTimeMillis(); postDelayed(longPress, 550); parent?.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_MOVE -> {
                if (!moved && abs(e.x - downX) > context.dp(8)) moved = true
                if (!moved && abs(e.y - downY) > context.dp(12)) { parent?.requestDisallowInterceptTouchEvent(false); removeCallbacks(longPress); return false }
                if (moved) { removeCallbacks(longPress); lon0 -= (e.x - lastX) / radius; lastX = e.x; dragUntil = System.currentTimeMillis() + 3000; invalidate() }
            }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(longPress); downAt = 0 }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                if (moved) { dragUntil = System.currentTimeMillis() + 2500; return true }
                if (downAt == 0L) return true
                var best: String? = null; var bd = context.dp(26).toFloat()
                for (a in arcs) { proj(a.sp.last(), a.cp.last(), a.sl.last(), a.cl.last()); if (out[2] > 0f) { val d = hypot(out[0] - e.x, out[1] - e.y); if (d < bd) { bd = d; best = a.code } } }
                performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                onTap?.invoke(best)
            }
        }
        return true
    }
}
