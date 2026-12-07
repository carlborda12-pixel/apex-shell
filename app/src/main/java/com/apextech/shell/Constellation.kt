package com.apextech.shell

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Inicio "constelación": el teléfono en el centro y alrededor tus sistemas, tu red,
 * las apps más activas y las amenazas bloqueadas. Las líneas laten con el tráfico.
 * Todo es un solo View dibujado en canvas: sin vistas hijas, sin blur.
 */
class ConstellationView(ctx: Context) : View(ctx) {

    class Node(val key: String, val label: String, val color: Int, val kind: String, val parent: String? = null,
               val weight: Float = 1f, val warn: Boolean = false) {
        var x = 0f; var y = 0f; var r = 0f; var angle = 0f
    }

    private class Pulse(val key: String, val color: Int, val t0: Long, val inward: Boolean)

    private var nodes: List<Node> = emptyList()
    private val byKey = HashMap<String, Node>()
    private val pulses = ArrayList<Pulse>()
    var battery = 0f
    var charging = false
    var centerLabel = ""
    var animate = true
        set(v) { field = v; invalidate() }
    var onTap: ((Node?) -> Unit)? = null
    var onLong: (() -> Unit)? = null

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1).toFloat() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1).toFloat() }
    private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1).toFloat(); pathEffect = DashPathEffect(floatArrayOf(ctx.dp(2).toFloat(), ctx.dp(6).toFloat()), 0f) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1.6f).toFloat() }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.mono(ctx); textSize = ctx.sp(10f) * UiScale.f }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.monoBold(ctx); textSize = ctx.sp(11f) * UiScale.f; textAlign = Paint.Align.CENTER }
    private val arc = RectF()
    private var cx = 0f; private var cy = 0f; private var R = 0f
    private var downAt = 0L; private var downX = 0f; private var downY = 0f
    private var longFired = false
    private val longRun = Runnable { longFired = true; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); onLong?.invoke() }

    fun setNodes(list: List<Node>) {
        nodes = list; byKey.clear(); list.forEach { byKey[it.key] = it }
        place(); invalidate()
    }

    /** Un punto de luz que viaja por la línea de ese nodo (tráfico, aviso, bloqueo). */
    fun pulse(key: String, color: Int, inward: Boolean = true) {
        if (!animate || byKey[key] == null) return
        synchronized(pulses) { if (pulses.size < 24) pulses += Pulse(key, color, System.currentTimeMillis(), inward) }
        postInvalidateOnAnimation()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { place() }

    private fun place() {
        if (width == 0) return
        cx = width / 2f; cy = height / 2f
        R = min(width, height) / 2f - context.dp(30)
        val top = nodes.filter { it.parent == null }
        val n = top.size.coerceAtLeast(1)
        top.forEachIndexed { i, node ->
            node.angle = (-Math.PI / 2 + i * 2 * Math.PI / n + (if (n % 2 == 0) Math.PI / n else 0.0)).toFloat()
            val rr = R * 0.58f
            node.x = cx + cos(node.angle) * rr; node.y = cy + sin(node.angle) * rr
            node.r = context.dp(5f + 3f * node.weight.coerceIn(0f, 1f)).toFloat()
        }
        for (p in top) {
            val kids = nodes.filter { it.parent == p.key }
            val spread = (0.7f / kids.size.coerceAtLeast(1)).coerceAtMost(0.32f)
            kids.forEachIndexed { j, k ->
                k.angle = p.angle + (j - (kids.size - 1) / 2f) * spread * 1.4f
                val rr = R * 0.93f
                k.x = cx + cos(k.angle) * rr; k.y = cy + sin(k.angle) * rr
                k.r = context.dp(3.5f).toFloat()
            }
        }
    }

    override fun onDraw(c: Canvas) {
        val now = System.currentTimeMillis()
        val t = (now % 12_000L) / 12_000f
        // anillos de órbita
        ring.color = T.p.line
        c.drawCircle(cx, cy, R * 0.58f, ring)
        dash.color = withAlpha(T.p.primary, 0x40)
        c.save(); if (animate) c.rotate(t * 360f, cx, cy); c.drawCircle(cx, cy, R * 0.93f, dash); c.restore()

        // conexiones
        for (n in nodes) {
            val from = if (n.parent == null) null else byKey[n.parent]
            line.color = withAlpha(if (n.warn) T.p.danger else n.color, if (n.parent == null) 0x66 else 0x44)
            line.pathEffect = if (n.parent == null) null else dash.pathEffect
            c.drawLine(from?.x ?: cx, from?.y ?: cy, n.x, n.y, line)
        }
        line.pathEffect = null

        // pulsos que viajan por las líneas
        var active = false
        synchronized(pulses) {
            val it = pulses.iterator()
            while (it.hasNext()) {
                val p = it.next(); val n = byKey[p.key]
                val k = (now - p.t0) / 900f
                if (n == null || k >= 1f) { it.remove(); continue }
                active = true
                val from = n.parent?.let { byKey[it] }
                val sx = n.x; val sy = n.y; val ex = from?.x ?: cx; val ey = from?.y ?: cy
                val q = if (p.inward) k else 1 - k
                fill.color = p.color
                c.drawCircle(sx + (ex - sx) * q, sy + (ey - sy) * q, context.dp(2.6f).toFloat(), fill)
            }
        }

        // nodos y etiquetas
        for (n in nodes) {
            fill.color = T.p.bg
            c.drawCircle(n.x, n.y, n.r, fill)
            stroke.color = if (n.warn) T.p.danger else n.color
            c.drawCircle(n.x, n.y, n.r, stroke)
            fill.color = withAlpha(stroke.color, 0xCC)
            c.drawCircle(n.x, n.y, n.r * 0.45f, fill)
            if (n.warn && animate) {
                val w = (now % 1600L) / 1600f
                ring.color = withAlpha(T.p.danger, ((1 - w) * 160).toInt())
                c.drawCircle(n.x, n.y, n.r + context.dp(10) * w, ring)
                active = true
            }
            if (n.label.isEmpty()) continue
            val cosA = cos(n.angle)
            txt.color = if (n.warn) T.p.danger else if (n.parent == null) T.p.text else T.p.muted
            txt.textAlign = when { cosA > 0.35f -> Paint.Align.LEFT; cosA < -0.35f -> Paint.Align.RIGHT; else -> Paint.Align.CENTER }
            val off = n.r + context.dp(6)
            val lx = n.x + cosA * off
            val ly = n.y + sin(n.angle) * off + (if (txt.textAlign == Paint.Align.CENTER) (if (sin(n.angle) > 0) txt.textSize else -context.dp(3).toFloat()) else txt.textSize / 3)
            val label = if (n.label.length > 13) n.label.take(12) + "…" else n.label
            c.drawText(label, lx.coerceIn(context.dp(2).toFloat(), width - context.dp(2).toFloat()), ly, txt)
        }

        // centro: tu teléfono con la batería alrededor
        val cr = context.dp(24).toFloat()
        fill.color = T.p.bg; c.drawCircle(cx, cy, cr, fill)
        ring.color = T.p.lineStrong; c.drawCircle(cx, cy, cr, ring)
        stroke.color = if (battery < 0.2f && !charging) T.p.danger else T.p.primary
        stroke.strokeWidth = context.dp(3).toFloat()
        arc.set(cx - cr, cy - cr, cx + cr, cy + cr)
        c.drawArc(arc, -90f, 360f * battery.coerceIn(0f, 1f), false, stroke)
        stroke.strokeWidth = context.dp(1.6f).toFloat()
        big.color = T.p.text
        c.drawText(centerLabel, cx, cy + big.textSize / 3, big)

        if (animate) postInvalidateDelayed(if (active) 16 else 66)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downAt = System.currentTimeMillis(); downX = e.x; downY = e.y; longFired = false; postDelayed(longRun, 550) }
            MotionEvent.ACTION_MOVE -> if (hypot(e.x - downX, e.y - downY) > context.dp(12)) removeCallbacks(longRun)
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longRun)
                if (longFired) return true
                if (hypot(e.x - cx, e.y - cy) < context.dp(34)) { onTap?.invoke(null); return true }
                val hit = nodes.minByOrNull { hypot(it.x - e.x, it.y - e.y) }
                if (hit != null && hypot(hit.x - e.x, hit.y - e.y) < context.dp(30)) { performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); onTap?.invoke(hit) }
            }
            MotionEvent.ACTION_CANCEL -> removeCallbacks(longRun)
        }
        return true
    }

    @Suppress("unused") private fun angleOf(x: Float, y: Float) = atan2(y - cy, x - cx)
}

/** Arma los nodos de la constelación con lo que Apex ya sabe del teléfono. */
object ConstellationData {
    fun build(a: MainActivity): List<ConstellationView.Node> {
        val out = ArrayList<ConstellationView.Node>()
        // red: wifi actual y equipos del último escaneo
        val info = try { NetScan.info(a) } catch (e: Exception) { null }
        if (info != null) {
            val netLabel = if (info.wifi) (info.ssid ?: "wifi") else SysStats.netLabel(a)
            out += ConstellationView.Node("net", netLabel, if (info.insecure) T.p.accent else T.p.secondary, "net", warn = info.insecure)
            if (info.wifi) try {
                val j = org.json.JSONObject(a.prefs.sp.getString("net_last", "{}"))
                if (j.optString("ssid") == (info.ssid ?: "")) {
                    val arr = j.optJSONArray("d") ?: org.json.JSONArray()
                    for (i in 0 until minOf(arr.length(), 6)) {
                        val d = arr.getJSONObject(i)
                        out += ConstellationView.Node("dev:" + d.optString("ip"), if (d.optBoolean("w")) d.optString("n").take(10) else "", T.p.secondary, "dev", parent = "net", warn = d.optBoolean("w"))
                    }
                }
            } catch (e: Exception) { }
        }
        // sistemas que monitoreás
        val st = SiteMonitor.state(a.prefs)
        for (s in SiteMonitor.sites(a.prefs).take(4)) {
            val x = st[s.url]
            out += ConstellationView.Node("sys:" + s.url, s.name, if (x == null) T.p.muted else T.p.primary, "sys", warn = x != null && !x.up)
        }
        // apps más activas: por conexiones (firewall) o por avisos
        if (FwStore.running && FwStore.apps.isNotEmpty()) {
            val top = FwStore.apps.values.filter { it.uid > 1000 }.sortedByDescending { it.queries }.take(3)
            val max = top.firstOrNull()?.queries?.coerceAtLeast(1) ?: 1
            for (x in top) out += ConstellationView.Node("app:" + x.app, x.app, T.p.accent, "fwapp", weight = x.queries / max.toFloat())
        } else {
            val counts = NotifStore.list().groupingBy { it.pkg }.eachCount().entries.sortedByDescending { it.value }.take(3)
            val max = counts.firstOrNull()?.value?.coerceAtLeast(1) ?: 1
            for ((pkg, n) in counts) {
                val name = a.apps.firstOrNull { it.pkg == pkg }?.display ?: continue
                out += ConstellationView.Node("pkg:$pkg", "$name · $n", T.p.accent, "app", weight = n / max.toFloat())
            }
        }
        // amenazas bloqueadas por el firewall
        if (FwStore.running && FwStore.blockedTotal > 0)
            out += ConstellationView.Node("threat", "bloqueos · ${FwStore.blockedTotal}", T.p.danger, "threat", warn = false)
        // vigilante: cambios recientes
        val evs = Watchdog.events(a.prefs).count { System.currentTimeMillis() - it.t < 86_400_000L && it.sev >= 3 }
        if (evs > 0) out += ConstellationView.Node("watch", "alertas · $evs", T.p.danger, "watch", warn = true)
        if (out.none { it.parent == null }) out += ConstellationView.Node("hint", "escudo", T.p.muted, "hint")
        return out
    }
}
