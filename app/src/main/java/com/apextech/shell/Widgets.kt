package com.apextech.shell

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.max
import kotlin.math.sin

// ============================================================================
// Texto con glitch RGB y efecto desencriptado (reloj y títulos)
// ============================================================================
class HackText @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val ghost = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private var finalText = ""
    private var shown = ""
    private var scrambleAnim: ValueAnimator? = null
    private var glitchAnim: ValueAnimator? = null
    private var gTick = -1

    init {
        paint.typeface = Fonts.sans(ctx)
        paint.textSize = ctx.sp(64f)
        ghost.typeface = paint.typeface
        ghost.textSize = paint.textSize
        paint.color = T.p.text
    }

    fun setTypeface(tf: Typeface) { paint.typeface = tf; ghost.typeface = tf; requestLayout(); invalidate() }
    fun setTextSizePx(px: Float) { if (paint.textSize != px) { paint.textSize = px; ghost.textSize = px; requestLayout(); invalidate() } }
    fun setColor(c: Int) { paint.color = c; invalidate() }

    fun setText(t: String) {
        finalText = t
        contentDescription = t
        if (scrambleAnim?.isRunning != true) { shown = t; invalidate() }
    }

    fun scramble(duration: Long = 550, delay: Long = 0) {
        scrambleAnim?.cancel()
        shown = Glyphs.scramble(finalText, 0f, 0, 12)
        invalidate()
        scrambleAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            startDelay = delay
            addUpdateListener { a -> shown = Glyphs.scramble(finalText, a.animatedFraction, (a.currentPlayTime / 45).toInt(), 12); invalidate() }
            onEnd { shown = finalText; invalidate() }
            start()
        }
    }

    fun glitch(duration: Long = 300) {
        if (glitchAnim?.isRunning == true) return
        glitchAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            addUpdateListener { a -> val t = (a.currentPlayTime / 40).toInt(); if (t != gTick) { gTick = t; invalidate() } }
            onEnd { gTick = -1; invalidate() }
            start()
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        val fm = paint.fontMetrics
        val height = (fm.descent - fm.ascent).toInt() + dp(4)
        val width = if (MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED) paint.measureText(finalText).toInt() + dp(16) else MeasureSpec.getSize(w)
        setMeasuredDimension(width, resolveSize(height, h))
    }

    private fun rnd(n: Int): Float = (Glyphs.hash(gTick, n, 9) % 1000) / 500f - 1f

    override fun onDraw(c: Canvas) {
        val fm = paint.fontMetrics
        val cx = width / 2f
        val base = height / 2f - (fm.ascent + fm.descent) / 2f
        if (gTick < 0) {
            // desfase cromático sutil permanente (estética cyberpunk, costo nulo)
            ghost.color = withAlpha(T.p.secondary, 0x55); c.drawText(shown, cx - dp(1.5f), base, ghost)
            ghost.color = withAlpha(T.p.primary, 0x55); c.drawText(shown, cx + dp(1.5f), base, ghost)
            c.drawText(shown, cx, base, paint)
            return
        }
        val dx = rnd(1) * dp(6)
        val sh = height * 0.3f
        val s1 = abs(rnd(2)) * (height - sh)
        val s2 = abs(rnd(3)) * (height - sh)
        ghost.color = withAlpha(T.p.secondary, 0xD0)
        c.save(); c.clipRect(0f, s1, width.toFloat(), s1 + sh); c.drawText(shown, cx + dx, base, ghost); c.restore()
        ghost.color = withAlpha(T.p.primary, 0xD0)
        c.save(); c.clipRect(0f, s2, width.toFloat(), s2 + sh); c.drawText(shown, cx - dx, base, ghost); c.restore()
        c.save(); c.translate(rnd(4) * dp(2), 0f); c.skew(rnd(5) * 0.08f, 0f); c.drawText(shown, cx, base, paint); c.restore()
    }
}

// ============================================================================
// Anillo de progreso (medidores, puntaje, riesgo)
// ============================================================================
class RingView(ctx: Context) : View(ctx) {
    var progress = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    var color = T.p.primary
        set(v) { field = v; invalidate() }
    var color2 = 0
    var strokeDp = 8f
    var text = ""
        set(v) { field = v; invalidate() }
    var sub = ""
        set(v) { field = v; invalidate() }
    var textSizeSp = 0f
    var ticks = 0
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = ctx.dp(2).toFloat() }
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Fonts.sans(ctx) }
    private val sp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Fonts.mono(ctx); letterSpacing = 0.15f }
    private val r = RectF()
    private var anim: ValueAnimator? = null

    fun animateTo(p: Float, dur: Long = 1100, from: Float = 0f) {
        anim?.cancel()
        progress = from
        anim = ValueAnimator.ofFloat(from, p).apply {
            duration = dur
            interpolator = Interp.decel
            addUpdateListener { progress = it.animatedValue as Float }
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        val sw = dp(strokeDp).toFloat()
        val pad = sw / 2 + dp(4)
        val tickSpace = if (ticks > 0) dp(9).toFloat() else 0f
        r.set(pad + tickSpace, pad + tickSpace, width - pad - tickSpace, height - pad - tickSpace)
        if (ticks > 0) {
            tick.color = withAlpha(color, 0x40)
            val cx = width / 2f; val cy = height / 2f; val ro = min(cx, cy) - dp(2)
            for (i in 0 until ticks) {
                val a = Math.toRadians(i * 360.0 / ticks).toFloat()
                c.drawLine(cx + ro * sin(a), cy - ro * cos(a), cx + (ro - dp(6)) * sin(a), cy - (ro - dp(6)) * cos(a), tick)
            }
        }
        track.strokeWidth = sw
        track.color = withAlpha(color, 0x22)
        c.drawOval(r, track)
        arc.strokeWidth = sw
        if (color2 != 0) {
            arc.shader = SweepGradient(width / 2f, height / 2f, intArrayOf(color2, color, color2), floatArrayOf(0f, 0.5f, 1f))
        } else { arc.shader = null; arc.color = color }
        arc.setShadowLayer(dp(5).toFloat(), 0f, 0f, withAlpha(color, 0xAA))
        if (progress > 0f) c.drawArc(r, -90f, 360f * progress, false, arc)
        if (text.isNotEmpty()) {
            tp.textSize = if (textSizeSp > 0) context.sp(textSizeSp) else r.width() / 3.6f
            tp.color = T.p.text
            val y = height / 2f - (tp.descent() + tp.ascent()) / 2f - if (sub.isNotEmpty()) dp(5) else 0
            c.drawText(text, width / 2f, y, tp)
            if (sub.isNotEmpty()) {
                sp.textSize = context.sp(8f)
                sp.color = T.p.muted
                c.drawText(sub, width / 2f, y + dp(14), sp)
            }
        }
    }
}

/** Varios arcos concéntricos (reloj HUD y monitor). */
class RingStack(ctx: Context) : View(ctx) {
    class Arc(var progress: Float, val color: Int, val widthDp: Float, val radius: Float)
    val arcs = ArrayList<Arc>()
    var center = ""
    var centerSub = ""
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Fonts.sans(ctx) }
    private val sp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Fonts.mono(ctx); letterSpacing = 0.15f }
    private val rect = RectF()
    private var shown = 1f

    fun reveal() {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1200
            interpolator = Interp.decel
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val R = min(cx, cy)
        for (a in arcs) {
            val rr = R * a.radius
            rect.set(cx - rr, cy - rr, cx + rr, cy + rr)
            p.strokeWidth = dp(a.widthDp).toFloat()
            p.color = withAlpha(a.color, 0x24); p.clearShadowLayer()
            c.drawOval(rect, p)
            p.color = a.color
            p.setShadowLayer(dp(5).toFloat(), 0f, 0f, withAlpha(a.color, 0xAA))
            c.drawArc(rect, -90f, 360f * a.progress * shown, false, p)
        }
        if (center.isNotEmpty()) {
            tp.textSize = R / 4.2f; tp.color = T.p.text
            val y = cy - (tp.descent() + tp.ascent()) / 2f - dp(5)
            c.drawText(center, cx, y, tp)
            sp.textSize = context.sp(8f); sp.color = T.p.muted
            c.drawText(centerSub, cx, y + dp(14), sp)
        }
    }
}

/** Anillo de marcas que gira despacio: se dibuja una vez y la GPU solo lo rota. */
class TickRing(ctx: Context) : View(ctx) {
    var count = 60
    var labels = true
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Fonts.mono(ctx) }
    private var spin: ObjectAnimator? = null

    fun startSpin() {
        if (spin?.isRunning == true) return
        spin = ObjectAnimator.ofFloat(this, View.ROTATION, rotation, rotation + 360f).apply {
            duration = 90_000
            interpolator = LinearInterpolator()
            repeatCount = ValueAnimator.INFINITE
            start()
        }
    }
    fun stopSpin() { spin?.cancel(); spin = null }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val R = min(cx, cy) - dp(12)
        tp.textSize = context.sp(8f)
        for (i in 0 until count) {
            val a = Math.toRadians(i * 360.0 / count).toFloat()
            val major = i % 5 == 0
            val quarter = i % (count / 4) == 0
            p.color = when { quarter -> T.p.accent; major -> withAlpha(T.p.primary, 0x99); else -> withAlpha(T.p.primary, 0x50) }
            p.strokeWidth = dp(if (major) 2f else 1f).toFloat()
            val len = dp(if (major) 12 else 6)
            c.drawLine(cx + R * sin(a), cy - R * cos(a), cx + (R - len) * sin(a), cy - (R - len) * cos(a), p)
            if (labels && quarter) {
                tp.color = if (i == 0) T.p.accent else withAlpha(T.p.primary, 0x99)
                val lr = R + dp(8)
                c.drawText(((i * 60 / count)).toString().padStart(2, '0'), cx + lr * sin(a), cy - lr * cos(a) + dp(3), tp)
            }
        }
    }
}

/** Reloj orbital: marcas giratorias + arcos de RAM, batería y almacenamiento + hora con glitch. */
class OrbitalClock(ctx: Context) : FrameLayout(ctx) {
    val ticks = TickRing(ctx)
    val arcs = RingStack(ctx)
    val time = HackText(ctx)
    val date = ctx.text("", 10f, T.p.muted, mono = true, spacing = 0.25f, center = true)
    val values = ctx.text("", 10f, T.p.text, mono = true, center = true)
    private val ram = RingStack.Arc(0f, T.p.primary, 5f, 0.76f)
    private val bat = RingStack.Arc(0f, T.p.secondary, 3f, 0.68f)
    private val rom = RingStack.Arc(0f, T.p.accent, 2f, 0.62f)

    init {
        arcs.arcs += listOf(ram, bat, rom)
        addView(ticks, flp())
        addView(arcs, flp())
        val center = ctx.vbox(Gravity.CENTER_HORIZONTAL)
        center.addView(time, lp(WRAP, WRAP))
        center.addView(date, lp(WRAP, WRAP).m(t = dp(4)))
        center.addView(values, lp(WRAP, WRAP).m(t = dp(8)))
        addView(center, flp(WRAP, WRAP, Gravity.CENTER))
        time.setTypeface(Fonts.sans(ctx))
    }

    fun setSizeDp(s: Int) {
        layoutParams = (layoutParams ?: LinearLayout.LayoutParams(dp(s), dp(s))).also { it.width = dp(s); it.height = dp(s) }
        time.setTextSizePx(dp(s).toFloat() * 0.21f)
    }

    fun setData(ramP: Float, batP: Float, romP: Float) {
        ram.progress = ramP; bat.progress = batP; rom.progress = romP
        values.text = spans(
            "ram ${(ramP * 100).toInt()}" to T.p.primary, " · " to T.p.muted,
            "bat ${(batP * 100).toInt()}" to T.p.secondary, " · " to T.p.muted,
            "rom ${(romP * 100).toInt()}" to T.p.accent
        )
        arcs.invalidate()
    }
}

// ============================================================================
// Gráfico de red en vivo
// ============================================================================
class Sparkline(ctx: Context) : View(ctx) {
    private val values = FloatArray(60)
    private var count = 0
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1.6f).toFloat(); strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    fun push(v: Float) {
        System.arraycopy(values, 1, values, 0, values.size - 1)
        values[values.size - 1] = v
        if (count < values.size) count++
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        line.shader = LinearGradient(0f, 0f, w.toFloat(), 0f, T.p.secondary, T.p.primary, Shader.TileMode.CLAMP)
        fill.color = withAlpha(T.p.primary, 0x14)
    }

    override fun onDraw(c: Canvas) {
        val mx = max(values.maxOrNull() ?: 1f, 1f)
        val n = values.size
        path.reset()
        for (i in 0 until n) {
            val x = i * width / (n - 1f)
            val y = height - dp(2) - values[i] / mx * (height - dp(6))
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        c.drawPath(path, line)
        path.lineTo(width.toFloat(), height.toFloat()); path.lineTo(0f, height.toFloat()); path.close()
        c.drawPath(path, fill)
    }
}

// ============================================================================
// Radar del escáner de red
// ============================================================================
class RadarView(ctx: Context) : FrameLayout(ctx) {
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1).toFloat() }
    private val sweep = object : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val l = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = ctx.dp(2).toFloat() }
        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = height / 2f; val R = min(cx, cy)
            p.shader = SweepGradient(cx, cy, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, withAlpha(T.p.primary, 0x70)), floatArrayOf(0f, 0.82f, 1f))
            c.save(); c.rotate(-90f, cx, cy); c.drawCircle(cx, cy, R, p); c.restore()
            l.color = T.p.primary
            l.setShadowLayer(dp(6).toFloat(), 0f, 0f, T.p.primary)
            c.drawLine(cx, cy, cx, cy - R, l)
        }
    }
    private var spin: ObjectAnimator? = null

    init {
        setWillNotDraw(false)
        addView(sweep, flp())
        sweep.alpha = 0f
    }

    fun scanning(on: Boolean) {
        if (on) {
            sweep.anim(200).alpha(1f).start()
            if (spin == null) spin = ObjectAnimator.ofFloat(sweep, View.ROTATION, 0f, 360f).apply {
                duration = 2200; interpolator = LinearInterpolator(); repeatCount = ValueAnimator.INFINITE; start()
            }
        } else {
            spin?.cancel(); spin = null
            sweep.anim(400).alpha(0f).start()
        }
    }

    fun clearBlips() { for (i in childCount - 1 downTo 1) removeViewAt(i) }

    /** Agrega un dispositivo; su posición sale de un hash de la IP (estable entre escaneos). */
    fun addBlip(key: String, iconRes: Int, warn: Boolean) {
        val h = Glyphs.hash(key.hashCode(), 7, 3)
        val ang = (h % 360) * Math.PI / 180
        val rad = 0.32f + (h / 360 % 60) / 100f
        val size = dp(30)
        val color = if (warn) T.p.accent else T.p.primary
        val v = ImageView(context).apply {
            setImageResource(iconRes)
            setColorFilter(color)
            background = Bg.circle(context, T.p.bg, color)
            setPadding(dp(7), dp(7), dp(7), dp(7))
            elevation = 0f
        }
        addView(v, flp(size, size))
        post {
            val cx = width / 2f; val cy = height / 2f; val R = min(cx, cy)
            v.x = cx + (R * rad * cos(ang)).toFloat() - size / 2f
            v.y = cy + (R * rad * sin(ang)).toFloat() - size / 2f
            v.scaleX = .2f; v.scaleY = .2f; v.alpha = 0f
            v.anim(380, Interp.over).scaleX(1f).scaleY(1f).alpha(1f).start()
        }
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val R = min(cx, cy) - dp(2)
        ring.color = withAlpha(T.p.primary, 0x2A)
        for (k in 1..4) c.drawCircle(cx, cy, R * k / 4f, ring)
        ring.color = withAlpha(T.p.primary, 0x14)
        c.drawLine(cx - R, cy, cx + R, cy, ring); c.drawLine(cx, cy - R, cx, cy + R, ring)
        ring.style = Paint.Style.FILL; ring.color = T.p.primary
        c.drawCircle(cx, cy, dp(5).toFloat(), ring)
        ring.style = Paint.Style.STROKE
    }
}

// ============================================================================
// Ícono de app circular con "satélite", aviso, candado y animaciones propias
// ============================================================================
class AppTile(ctx: Context) : View(ctx) {
    var app: AppEntry? = null
        private set
    var showLabel = true
    var tintIcons = true
    var scale = 1f
        set(v) { if (field != v) { field = v; requestLayout(); invalidate() } }
    var hot = false
        set(v) { if (field != v) { field = v; invalidate() } }

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val lockP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.mono(ctx) }
    private val iconR = RectF()
    private var hlStart = -1
    private var hlEnd = -1
    private var ring2 = 0f
    private var ringAnim: ValueAnimator? = null
    private var deny = false
    private var labelCache: CharSequence = ""
    private var labelKey = ""
    private var lastPalette: Palette? = null
    private var shaderKey = ""

    init {
        isClickable = true
        isLongClickable = true
        isHapticFeedbackEnabled = false
    }

    private val d get() = dp(60 * scale).toFloat()
    private val top get() = dp(6).toFloat()

    fun bind(a: AppEntry) {
        app = a
        contentDescription = a.label + if (a.locked) ", bloqueada" else ""
        labelKey = ""
        invalidate()
    }

    fun setHighlight(start: Int, end: Int) { if (start != hlStart || end != hlEnd) { hlStart = start; hlEnd = end; invalidate() } }

    fun pulse() {
        ringAnim?.cancel()
        ringAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 450; interpolator = Interp.decel
            addUpdateListener { ring2 = it.animatedValue as Float; invalidate() }
            onEnd { ring2 = 0f; invalidate() }
            start()
        }
    }

    fun denyFx() {
        deny = true; invalidate()
        ObjectAnimator.ofFloat(this, View.TRANSLATION_X, 0f, 14f, -14f, 9f, -9f, 4f, 0f).setDuration(380).start()
        postDelayed({ deny = false; invalidate() }, 650)
    }

    override fun onMeasure(ws: Int, hs: Int) {
        val w = if (MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED) dp(88) else MeasureSpec.getSize(ws)
        val h = (d + top * 2 + if (showLabel) dp(22) else 0).toInt()
        setMeasuredDimension(w, h)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        val s = if (isPressed) 0.9f else 1f
        if (scaleX != s) animate().scaleX(s).scaleY(s).setStartDelay(0).setDuration(110).setInterpolator(Interp.decel).start()
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val a = app ?: return
        val p = T.p
        val cx = width / 2f
        val r = d / 2f
        val cy = top + r
        pivotX = cx; pivotY = cy
        val key = "${p.ordinal}-$width-$scale"
        if (key != shaderKey) {
            shaderKey = key
            lastPalette = p
            bg.shader = RadialGradient(cx, cy - r * 0.2f, r, withAlpha(p.primary, 0x26), withAlpha(p.primary, 0x05), Shader.TileMode.CLAMP)
        }
        c.drawCircle(cx, cy, r, bg)

        ring.strokeWidth = dp(1).toFloat()
        ring.color = when { deny -> p.danger; hot || isPressed -> p.primary; else -> p.lineStrong }
        if (hot) ring.setShadowLayer(dp(8).toFloat(), 0f, 0f, p.primary) else ring.clearShadowLayer()
        c.drawCircle(cx, cy, r, ring)

        // ícono
        val bmp = a.icon
        val isz = dp(26 * scale).toFloat()
        iconR.set(cx - isz / 2, cy - isz / 2, cx + isz / 2, cy + isz / 2)
        if (bmp != null && !bmp.isRecycled) {
            if (bmp.config == Bitmap.Config.ALPHA_8) { icon.colorFilter = null; icon.color = if (deny) p.danger else p.primary }
            else { icon.color = Color.WHITE; icon.colorFilter = if (tintIcons) p.iconFilter else null }
            c.drawBitmap(bmp, null, iconR, icon)
        }

        // satélite o aviso
        val sa = Math.toRadians(-50.0)
        val sx = cx + (r * cos(sa)).toFloat(); val sy = cy + (r * sin(sa)).toFloat()
        if (a.badge > 0) {
            dot.color = p.bg; c.drawCircle(sx, sy, dp(6).toFloat(), dot)
            dot.color = p.secondary; dot.setShadowLayer(dp(5).toFloat(), 0f, 0f, p.secondary)
            c.drawCircle(sx, sy, dp(4.5f).toFloat(), dot); dot.clearShadowLayer()
        } else {
            dot.color = p.primary; dot.setShadowLayer(dp(4).toFloat(), 0f, 0f, p.primary)
            c.drawCircle(cx + ((r - dp(4)) * cos(sa)).toFloat(), cy + ((r - dp(4)) * sin(sa)).toFloat(), dp(2.5f).toFloat(), dot)
            dot.clearShadowLayer()
        }

        // candado
        if (a.locked) {
            val la = Math.toRadians(45.0)
            val lx = cx + (r * cos(la)).toFloat(); val ly = cy + (r * sin(la)).toFloat()
            dot.color = p.bg; c.drawCircle(lx, ly, dp(11).toFloat(), dot)
            lockP.color = p.accent; lockP.strokeWidth = dp(1).toFloat()
            c.drawCircle(lx, ly, dp(11).toFloat(), lockP)
            lockP.strokeWidth = dp(1.4f).toFloat()
            val w = dp(8).toFloat(); val h = dp(6).toFloat()
            c.drawRoundRect(lx - w / 2, ly - h / 2 + dp(2), lx + w / 2, ly + h / 2 + dp(2), dp(1).toFloat(), dp(1).toFloat(), lockP)
            c.drawArc(lx - dp(2.6f), ly - dp(5), lx + dp(2.6f), ly + dp(1), 180f, 180f, false, lockP)
        }

        if (ring2 > 0f) {
            ring.clearShadowLayer()
            ring.color = withAlpha(p.primary, ((1 - ring2) * 255).toInt())
            ring.strokeWidth = dp(2).toFloat()
            c.drawCircle(cx, cy, r + ring2 * dp(16), ring)
        }

        if (showLabel) {
            label.textSize = context.sp(10f)
            if (labelKey != a.display + width) {
                labelKey = a.display + width
                labelCache = TextUtils.ellipsize(a.display, label, (width - dp(6)).toFloat(), TextUtils.TruncateAt.END)
            }
            val t = labelCache
            val y = cy + r + dp(9) - label.ascent()
            var x = cx - label.measureText(t, 0, t.length) / 2f
            val canHl = hlStart in 0 until hlEnd && hlEnd <= t.length && t.length == a.display.length && a.norm.length == a.display.length
            label.color = p.muted
            if (!canHl) { c.drawText(t, 0, t.length, x, y, label); return }
            c.drawText(t, 0, hlStart, x, y, label); x += label.measureText(t, 0, hlStart)
            label.color = p.primary; c.drawText(t, hlStart, hlEnd, x, y, label); x += label.measureText(t, hlStart, hlEnd)
            label.color = p.muted; c.drawText(t, hlEnd, t.length, x, y, label)
        }
    }
}

/** Grilla con reacomodo animado (FLIP): al buscar, cada ícono viaja a su nuevo lugar. */
class TileGrid @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : ViewGroup(ctx, attrs) {
    var columnsPref = 0
        set(v) { if (field != v) { field = v; requestLayout() } }
    var tileScale = 1f
        set(v) { if (field != v) { field = v; requestLayout() } }
    var maxContentPx = Int.MAX_VALUE
    private val cellH get() = dp(98 * tileScale)
    private var order: List<AppTile> = emptyList()
    private var orderSet: Set<AppTile> = emptySet()
    private var flipFrom: HashMap<AppTile, PointF>? = null

    private fun content(w: Int) = min(w - paddingLeft - paddingRight, maxContentPx)
    private fun side(w: Int) = paddingLeft + (w - paddingLeft - paddingRight - content(w)) / 2
    private fun columns(w: Int) = if (columnsPref > 0) columnsPref else (content(w) / dp(90 * tileScale)).coerceIn(4, 9)

    fun setAll(tiles: Collection<AppTile>) {
        val want = tiles.toHashSet()
        for (i in childCount - 1 downTo 0) if (getChildAt(i) !in want) removeViewAt(i)
        for (t in tiles) if (t.parent !== this) { (t.parent as? ViewGroup)?.removeView(t); t.visibility = GONE; addView(t) }
        order = order.filter { it in want }
        orderSet = order.toHashSet()
    }

    fun show(next: List<AppTile>, animate: Boolean) {
        val nextSet = next.toHashSet()
        flipFrom = if (animate) HashMap<AppTile, PointF>().also { m ->
            for (v in order) if (v.visibility == VISIBLE) m[v] = PointF(v.left + v.translationX, v.top + v.translationY)
        } else null
        for (v in order) if (v !in nextSet) {
            if (animate && v.visibility == VISIBLE) {
                v.animate().cancel()
                v.animate().alpha(0f).scaleX(.6f).scaleY(.6f).setStartDelay(0).setDuration(150).setInterpolator(Interp.decel)
                    .withEndAction { if (v !in orderSet) reset(v, GONE) }.start()
            } else reset(v, GONE)
        }
        order = next
        orderSet = nextSet
        for (v in next) if (v.visibility != VISIBLE) { v.visibility = VISIBLE; if (!animate) reset(v, VISIBLE) }
        if (!animate) for (v in next) reset(v, VISIBLE)
        requestLayout()
    }

    private fun reset(v: View, vis: Int) {
        v.animate().cancel(); v.visibility = vis
        v.alpha = 1f; v.scaleX = 1f; v.scaleY = 1f; v.translationX = 0f; v.translationY = 0f
    }

    fun intro() {
        order.forEachIndexed { k, v ->
            v.animate().cancel()
            if (k < 24) {
                v.alpha = 0f; v.translationX = 0f; v.translationY = dp(22).toFloat(); v.scaleX = .85f; v.scaleY = .85f
                v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setStartDelay(k * 24L).setDuration(380).setInterpolator(Interp.over).start()
            } else reset(v, VISIBLE)
        }
    }

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val cols = columns(w)
        val cellW = content(w) / cols
        val cw = MeasureSpec.makeMeasureSpec(cellW, MeasureSpec.EXACTLY)
        val ch = MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) { val v = getChildAt(i); if (v.visibility != GONE) v.measure(cw, ch) }
        val rows = (order.size + cols - 1) / cols
        setMeasuredDimension(w, paddingTop + paddingBottom + rows * cellH)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val cols = columns(w)
        val cellW = content(w) / cols
        val left = side(w)
        val from = flipFrom
        flipFrom = null
        var appear = 0
        order.forEachIndexed { k, v ->
            val x = left + (k % cols) * cellW
            val y = paddingTop + (k / cols) * cellH
            v.layout(x, y, x + cellW, y + cellH)
            if (from == null) return@forEachIndexed
            val p = from[v]
            v.animate().cancel()
            if (p != null) {
                v.alpha = 1f; v.scaleX = 1f; v.scaleY = 1f
                v.translationX = p.x - x; v.translationY = p.y - y
                if (v.translationX != 0f || v.translationY != 0f)
                    v.animate().translationX(0f).translationY(0f).setStartDelay(0).setDuration(260).setInterpolator(Interp.decel).start()
            } else {
                v.translationX = 0f; v.translationY = 0f
                v.alpha = 0f; v.scaleX = .6f; v.scaleY = .6f
                v.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(min(appear++, 12) * 18L).setDuration(240).setInterpolator(Interp.over).start()
            }
        }
    }
}

// ============================================================================
// Barra de navegación flotante
// ============================================================================
class NavBar(ctx: Context) : FrameLayout(ctx) {
    class Item(val key: String, val label: String, val icon: Int)
    private val row = ctx.hbox(Gravity.CENTER)
    private val ind = View(ctx)
    private val views = LinkedHashMap<String, LinearLayout>()
    private val badges = HashMap<String, TextView>()
    var selected = ""
        private set
    var onSelect: ((String) -> Unit)? = null

    init {
        background = Bg.pill(ctx, withAlpha(T.p.surface, 0xF2), withAlpha(T.p.primary, 0x40))
        elevation = ctx.dp(8).toFloat()
        addView(row, flp(WRAP, MATCH, Gravity.CENTER))
        ind.background = Bg.pill(ctx, T.p.primary)
        addView(ind, flp(dp(18), dp(3), Gravity.BOTTOM).apply { bottomMargin = dp(6) })
        setPadding(dp(8), 0, dp(8), 0)
    }

    fun setItems(items: List<Item>) {
        row.removeAllViews(); views.clear(); badges.clear()
        for (it in items) {
            val cell = context.vbox(Gravity.CENTER_HORIZONTAL).apply { setPadding(0, dp(6), 0, dp(8)) }
            val wrap = FrameLayout(context)
            wrap.addView(context.icon(it.icon, T.p.muted, 21).apply { layoutParams = flp(dp(21), dp(21), Gravity.CENTER) }, flp(dp(34), dp(24)))
            val b = context.text("", 9f, Color.WHITE, mono = true, center = true).apply {
                background = Bg.pill(context, T.p.secondary); setPadding(dp(4), dp(1), dp(4), dp(1)); visibility = GONE; minWidth = dp(16)
            }
            wrap.addView(b, flp(WRAP, WRAP, Gravity.TOP or Gravity.END))
            badges[it.key] = b
            cell.addView(wrap)
            cell.addView(context.text(it.label, 10f, T.p.muted, mono = true, spacing = 0.04f, lines = 1).apply { setPadding(0, dp(3), 0, 0) })
            cell.setOnClickListener { _ -> onSelect?.invoke(it.key) }
            val cellW = minOf(dp(66), (resources.displayMetrics.widthPixels - dp(40)) / items.size.coerceAtLeast(1))
            row.addView(cell, lp(cellW, MATCH))
            views[it.key] = cell
        }
        if (selected.isNotEmpty()) select(selected, false)
    }

    fun select(key: String, animate: Boolean = true) {
        selected = key
        for ((k, v) in views) {
            val on = k == key
            val c = if (on) T.p.primary else T.p.muted
            ((v.getChildAt(0) as FrameLayout).getChildAt(0) as ImageView).setColorFilter(c)
            (v.getChildAt(1) as TextView).setTextColor(c)
            v.getChildAt(0).anim(220).translationY(if (on) -dp(2).toFloat() else 0f).start()
        }
        val cell = views[key] ?: return
        post {
            val x = row.left + cell.left + cell.width / 2f - dp(9)
            if (animate) ind.anim(420).translationX(x).start() else ind.translationX = x
        }
    }

    fun setBadge(key: String, n: Int) {
        val b = badges[key] ?: return
        b.visibility = if (n > 0) VISIBLE else GONE
        b.text = if (n > 99) "99+" else n.toString()
    }
}

// ============================================================================
// Barra deslizable (brillo, volumen, largo de clave)
// ============================================================================
class Slider(ctx: Context) : View(ctx) {
    var value = 0.5f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    var onChange: ((Float, Boolean) -> Unit)? = null
    var tint: Int? = null
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), dp(28))

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val pad = dp(10).toFloat()
        val v = ((e.x - pad) / (width - pad * 2)).coerceIn(0f, 1f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); value = v; onChange?.invoke(v, false) }
            MotionEvent.ACTION_MOVE -> { value = v; onChange?.invoke(v, false) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { value = v; onChange?.invoke(v, true) }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        val pad = dp(10).toFloat()
        val cy = height / 2f
        val th = dp(8).toFloat()
        r.set(pad, cy - th / 2, width - pad, cy + th / 2)
        track.color = withAlpha(T.p.primary, 0x1C)
        c.drawRoundRect(r, th / 2, th / 2, track)
        val x = pad + value * (width - pad * 2)
        val tc = tint
        if (tc != null) { fill.shader = null; fill.color = tc } else fill.shader = LinearGradient(pad, 0f, width - pad, 0f, T.p.secondary, T.p.primary, Shader.TileMode.CLAMP)
        r.right = x
        c.drawRoundRect(r, th / 2, th / 2, fill)
        thumb.style = Paint.Style.FILL; thumb.color = T.p.bg
        c.drawCircle(x, cy, dp(9).toFloat(), thumb)
        thumb.style = Paint.Style.STROKE; thumb.strokeWidth = dp(3).toFloat(); thumb.color = tc ?: T.p.primary
        thumb.setShadowLayer(dp(6).toFloat(), 0f, 0f, tc ?: T.p.primary)
        c.drawCircle(x, cy, dp(8).toFloat(), thumb)
        thumb.clearShadowLayer()
    }
}

// ============================================================================
// Teclado PIN orbital: los dígitos giran en círculo alrededor del candado
// ============================================================================
class RadialPad(ctx: Context) : FrameLayout(ctx) {
    var onDigit: ((Int) -> Unit)? = null
    val ring = RingView(ctx).apply { strokeDp = 3f }
    val dots = ctx.hbox(Gravity.CENTER)
    val lockIcon = ctx.icon(R.drawable.ic_lock, T.p.primary, 22)
    private val keys = ArrayList<TextView>()
    private val orbit = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1).toFloat() }
    var length = 6
        set(v) { field = v; setFilled(0) }

    init {
        setWillNotDraw(false)
        addView(ring, flp(dp(124), dp(124), Gravity.CENTER))
        val center = ctx.vbox(Gravity.CENTER_HORIZONTAL)
        center.addView(lockIcon)
        center.addView(dots, lp(WRAP, WRAP).m(t = dp(10)))
        addView(center, flp(WRAP, WRAP, Gravity.CENTER))
        for (d in listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 0)) {
            val k = ctx.text(d.toString(), 20f, T.p.text, center = true).apply {
                background = Bg.circle(context, withAlpha(T.p.primary, 0x10), withAlpha(T.p.primary, 0x5A))
                setOnClickListener { v -> hit(v as TextView); onDigit?.invoke(d) }
            }
            keys += k
            addView(k, flp(dp(58), dp(58)))
        }
        setFilled(0)
    }

    private fun hit(v: TextView) {
        v.background = Bg.circle(context, T.p.primary, T.p.primary)
        v.setTextColor(Color.BLACK)
        v.postDelayed({
            v.background = Bg.circle(context, withAlpha(T.p.primary, 0x10), withAlpha(T.p.primary, 0x5A))
            v.setTextColor(T.p.text)
        }, 140)
    }

    fun setFilled(n: Int, color: Int = T.p.primary) {
        dots.removeAllViews()
        for (i in 0 until length) {
            val on = i < n
            dots.addView(View(context).apply { background = Bg.circle(context, if (on) color else Color.TRANSPARENT, if (on) color else T.p.muted, 2f) },
                lp(dp(10), dp(10)).m(l = dp(4), r = dp(4)))
        }
        ring.color = color
        ring.progress = n / length.toFloat()
    }

    override fun onMeasure(w: Int, h: Int) {
        val s = min(MeasureSpec.getSize(w), dp(320))
        super.onMeasure(MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        val cx = (r - l) / 2f; val cy = (b - t) / 2f
        val R = min(cx, cy) - dp(34)
        keys.forEachIndexed { i, k ->
            val a = Math.toRadians(i * 36.0 - 90)
            val x = (cx + R * cos(a)).toInt(); val y = (cy + R * sin(a)).toInt()
            k.layout(x - k.measuredWidth / 2, y - k.measuredHeight / 2, x + k.measuredWidth / 2, y + k.measuredHeight / 2)
        }
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val R = min(cx, cy) - dp(34)
        orbit.color = withAlpha(T.p.primary, 0x22); orbit.pathEffect = null
        c.drawCircle(cx, cy, R, orbit)
        orbit.color = withAlpha(T.p.secondary, 0x30)
        orbit.pathEffect = android.graphics.DashPathEffect(floatArrayOf(dp(3).toFloat(), dp(7).toFloat()), 0f)
        c.drawCircle(cx, cy, R + dp(40), orbit)
        orbit.pathEffect = null
    }

    fun shake() = ObjectAnimator.ofFloat(this, View.TRANSLATION_X, 0f, 18f, -18f, 12f, -12f, 5f, 0f).setDuration(420).start()
}

// ============================================================================
// Animación de carga: marcas que se encienden + arco + pulso
// ============================================================================
class ChargeView(ctx: Context) : View(ctx) {
    var level = 0f
        set(v) { field = v; invalidate() }
    private var shown = 0f
    private var pulse = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val rect = RectF()
    private var anims = ArrayList<ValueAnimator>()

    fun play() {
        stop()
        anims += ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1600; interpolator = Interp.decel
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }
            start()
        }
        anims += ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1400; repeatCount = 4
            addUpdateListener { pulse = it.animatedValue as Float; invalidate() }
            start()
        }
    }
    fun stop() { anims.forEach { it.cancel() }; anims.clear() }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val R = min(cx, cy) - dp(6)
        val lit = (level * shown * 72).toInt()
        for (i in 0 until 72) {
            val a = Math.toRadians(i * 5.0).toFloat()
            val major = i % 6 == 0
            p.color = if (i < lit) T.p.primary else withAlpha(T.p.primary, 0x30)
            p.strokeWidth = dp(if (major) 2.5f else 1.5f).toFloat()
            val len = dp(if (major) 16 else 10)
            c.drawLine(cx + R * sin(a), cy - R * cos(a), cx + (R - len) * sin(a), cy - (R - len) * cos(a), p)
        }
        val ar = R - dp(30)
        rect.set(cx - ar, cy - ar, cx + ar, cy + ar)
        arc.strokeWidth = dp(10).toFloat()
        arc.shader = null; arc.color = withAlpha(T.p.primary, 0x1C)
        c.drawOval(rect, arc)
        arc.shader = SweepGradient(cx, cy, intArrayOf(T.p.secondary, T.p.primary, T.p.secondary), floatArrayOf(0f, 0.5f, 1f))
        arc.setShadowLayer(dp(10).toFloat(), 0f, 0f, T.p.primary)
        c.save(); c.rotate(-90f, cx, cy)
        c.drawArc(rect, 0f, 360f * level * shown, false, arc)
        c.restore()
        arc.clearShadowLayer()
        if (pulse > 0f) {
            arc.shader = null; arc.strokeWidth = dp(1.5f).toFloat()
            arc.color = withAlpha(T.p.secondary, ((1 - pulse) * 180).toInt())
            val pr = ar - dp(18) + pulse * dp(30)
            c.drawCircle(cx, cy, pr, arc)
        }
    }
}
