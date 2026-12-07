package com.apextech.shell

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Reloj grande: brillo, efecto desencriptado y glitch RGB. Dibujado a mano, sin capas extra. */
class HackText @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val ghost = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private var finalText = ""
    private var shown = ""
    private var color = Color.GREEN
    private var scrambleAnim: ValueAnimator? = null
    private var glitchAnim: ValueAnimator? = null
    private var gTick = -1

    init {
        paint.typeface = Fonts.bold(ctx)
        paint.textSize = ctx.sp(64f)
        ghost.typeface = paint.typeface
        ghost.textSize = paint.textSize
    }

    fun setTextSizeSp(sp: Float) {
        val px = context.sp(sp)
        if (paint.textSize != px) { paint.textSize = px; ghost.textSize = px; requestLayout(); invalidate() }
    }

    fun setColor(c: Int) {
        color = c
        paint.color = c
        paint.setShadowLayer(dp(12).toFloat(), 0f, 0f, withAlpha(c, 0x88))
        invalidate()
    }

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
            addUpdateListener { a ->
                shown = Glyphs.scramble(finalText, a.animatedFraction, (a.currentPlayTime / 45).toInt(), 12)
                invalidate()
            }
            onEnd { shown = finalText; invalidate() }
            start()
        }
    }

    fun glitch(duration: Long = 280) {
        if (glitchAnim?.isRunning == true) return
        glitchAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            addUpdateListener { a ->
                val t = (a.currentPlayTime / 40).toInt()
                if (t != gTick) { gTick = t; invalidate() }
            }
            onEnd { gTick = -1; invalidate() }
            start()
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        val fm = paint.fontMetrics
        val height = (fm.descent - fm.ascent).toInt() + dp(8)
        setMeasuredDimension(MeasureSpec.getSize(w), resolveSize(height, h))
    }

    private fun rnd(n: Int): Float = (Glyphs.hash(gTick, n, 9) % 1000) / 500f - 1f

    override fun onDraw(c: Canvas) {
        val fm = paint.fontMetrics
        val cx = width / 2f
        val base = height / 2f - (fm.ascent + fm.descent) / 2f
        if (gTick < 0) { c.drawText(shown, cx, base, paint); return }
        val dx = rnd(1) * dp(5)
        val sh = height * 0.28f
        val s1 = abs(rnd(2)) * (height - sh)
        val s2 = abs(rnd(3)) * (height - sh)
        ghost.color = 0xCCFF2A55.toInt()
        c.save(); c.clipRect(0f, s1, width.toFloat(), s1 + sh); c.drawText(shown, cx + dx, base, ghost); c.restore()
        ghost.color = 0xCC00E5FF.toInt()
        c.save(); c.clipRect(0f, s2, width.toFloat(), s2 + sh); c.drawText(shown, cx - dx, base, ghost); c.restore()
        c.save()
        c.translate(rnd(4) * dp(2), 0f)
        c.skew(rnd(5) * 0.08f, 0f)
        c.drawText(shown, cx, base, paint)
        c.restore()
    }
}

/**
 * Lluvia tipo Matrix. ~300 glifos por cuadro a 22 fps, solo mientras está visible.
 * Se detiene sola en pausa, con el cajón abierto o en modo eco.
 */
class MatrixRainView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private var colX = FloatArray(0)
    private var speed = FloatArray(0)
    private var len = IntArray(0)
    private var off = FloatArray(0)
    private val cell = dp(16).toFloat()
    private var bright = Color.GREEN
    private var fg = Color.GREEN
    private var running = false
    private var level = 0f
    private var levelAnim: ValueAnimator? = null
    private val t0 = SystemClock.uptimeMillis()

    init { paint.textSize = ctx.sp(13f) }

    fun setPalette(p: Palette) { bright = p.bright; fg = p.fg; invalidate() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val d = resources.displayMetrics.density
        val colW = max(19 * d, w / 40f)   // tope de 40 columnas: en tablets no se multiplica el trabajo
        val n = max(1, (w / colW).toInt())
        val start = (w - (n - 1) * colW) / 2f
        colX = FloatArray(n) { start + it * colW }
        speed = FloatArray(n) { (0.06f + (Glyphs.hash(it, 1, 1) % 1000) / 1000f * 0.10f) * d }
        len = IntArray(n) { 8 + Glyphs.hash(it, 2, 2) % 12 }
        off = FloatArray(n) { (Glyphs.hash(it, 3, 3) % 2000) * d }
    }

    fun setRunning(on: Boolean, fade: Boolean = true) {
        if (on == running && levelAnim?.isRunning != true) return
        running = on
        levelAnim?.cancel()
        val target = if (on) 1f else 0f
        if (!fade) { level = target; invalidate(); return }
        levelAnim = ValueAnimator.ofFloat(level, target).apply {
            duration = if (on) 700 else 250
            addUpdateListener { level = it.animatedValue as Float }
            start()
        }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        if (level <= 0.01f || colX.isEmpty()) return
        val t = SystemClock.uptimeMillis() - t0
        val tick = (t / 110).toInt()
        val h = height
        for (i in colX.indices) {
            val l = len[i]
            val span = h + l * cell + cell * 6
            val head = ((t * speed[i] + off[i]) % span) - cell * 3
            val headRow = floor(head / cell).toInt()
            for (j in 0 until l) {
                val y = head - j * cell
                if (y < -cell || y > h + cell) continue
                val a = if (j == 0) 0.55f else 0.26f * (1f - j.toFloat() / l)
                paint.color = withAlpha(if (j == 0) bright else fg, (a * level * 255).toInt())
                val ch = Glyphs.hash(i, headRow - j, tick + if (j == 0) 7 else 0) % Glyphs.RAIN.size
                c.drawText(Glyphs.RAIN, ch, 1, colX[i], y, paint)
            }
        }
        if (running || level > 0.01f) postInvalidateDelayed(45)
    }
}

/** Un ícono de app con marco tipo visor, etiqueta, aviso, candado y animaciones propias. */
class TileView(ctx: Context) : View(ctx) {
    var app: AppEntry? = null
        private set
    var showLabel = true
    var tintIcons = true
    var hot = false
        set(v) { if (field != v) { field = v; invalidate() } }

    private var palette = Palette.MATRIX
    var scale = 1f
        set(v) { if (field != v) { field = v; dims(); requestLayout(); invalidate() } }
    private var box = 0f
    private var iconSize = 0f
    private var corner = 0f
    private var top = 0f
    private val boxRect = RectF()
    private val iconRect = RectF()
    private val cornerPts = FloatArray(32)

    private val bgPaint = Paint()
    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(2).toFloat(); strokeCap = Paint.Cap.SQUARE }
    private val hotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1).toFloat() }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.regular(ctx); textSize = ctx.sp(11f) }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1.5f).toFloat() }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(2).toFloat() }

    private var hlStart = -1
    private var hlEnd = -1
    private var labelCache: CharSequence = ""
    private var labelFor = ""
    private var labelWidth = -1
    private var ring = 0f
    private var ringAnim: ValueAnimator? = null
    private var deny = false

    init {
        isClickable = true
        isLongClickable = true
        isHapticFeedbackEnabled = false
        dims()
    }

    private fun dims() {
        box = dp(56 * scale).toFloat()
        iconSize = dp(40 * scale).toFloat()
        corner = dp(10 * scale).toFloat()
        top = dp(6 * scale).toFloat()
        labelPaint.textSize = context.sp(11f * scale.coerceAtMost(1.1f))
        labelWidth = -1
        if (width > 0) rects(width)
    }

    fun bind(a: AppEntry) {
        app = a
        contentDescription = a.label + if (a.locked) ", bloqueada" else ""
        labelWidth = -1
        invalidate()
    }

    fun setPalette(p: Palette) { palette = p; invalidate() }

    fun setHighlight(start: Int, end: Int) {
        if (start != hlStart || end != hlEnd) { hlStart = start; hlEnd = end; invalidate() }
    }

    fun pulse() {
        ringAnim?.cancel()
        ringAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            interpolator = Interp.decel
            addUpdateListener { ring = it.animatedValue as Float; invalidate() }
            onEnd { ring = 0f; invalidate() }
            start()
        }
    }

    fun denyFx() {
        deny = true
        invalidate()
        ObjectAnimator.ofFloat(this, View.TRANSLATION_X, 0f, 14f, -14f, 9f, -9f, 4f, 0f).setDuration(380).start()
        postDelayed({ deny = false; invalidate() }, 600)
    }

    override fun onMeasure(ws: Int, hs: Int) {
        val w = if (MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED) dp(88) else MeasureSpec.getSize(ws)
        setMeasuredDimension(w, dp((if (showLabel) 100 else 70) * scale))
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = rects(w)

    private fun rects(w: Int) {
        val cx = w / 2f
        boxRect.set(cx - box / 2, top, cx + box / 2, top + box)
        iconRect.set(cx - iconSize / 2, top + (box - iconSize) / 2, cx + iconSize / 2, top + (box + iconSize) / 2)
        val l = boxRect.left; val t = boxRect.top; val r = boxRect.right; val b = boxRect.bottom; val k = corner
        floatArrayOf(
            l, t, l + k, t, l, t, l, t + k,
            r, t, r - k, t, r, t, r, t + k,
            l, b, l + k, b, l, b, l, b - k,
            r, b, r - k, b, r, b, r, b - k
        ).copyInto(cornerPts)
        pivotX = cx
        pivotY = boxRect.centerY()
        labelWidth = -1
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        val s = if (isPressed) 0.9f else 1f
        if (scaleX != s) animate().scaleX(s).scaleY(s).setStartDelay(0).setDuration(110).setInterpolator(Interp.decel).start()
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val a = app ?: return
        val p = palette

        bgPaint.color = withAlpha(p.faint, 0x8C)
        c.drawRect(boxRect, bgPaint)

        cornerPaint.color = when {
            deny -> 0xFFFF3B3B.toInt()
            hot || isPressed -> p.bright
            else -> p.dim
        }
        c.drawLines(cornerPts, cornerPaint)

        if (hot) {
            hotPaint.color = p.bright
            hotPaint.setShadowLayer(dp(8).toFloat(), 0f, 0f, withAlpha(p.bright, 0xAA))
            c.drawRect(boxRect, hotPaint)
        }

        val bmp = a.icon
        if (bmp != null && !bmp.isRecycled) {
            if (bmp.config == Bitmap.Config.ALPHA_8) {
                iconPaint.colorFilter = null
                iconPaint.color = if (deny) 0xFFFF3B3B.toInt() else p.bright
            } else {
                iconPaint.color = Color.WHITE
                iconPaint.colorFilter = if (tintIcons) p.iconFilter else null
            }
            c.drawBitmap(bmp, null, iconRect, iconPaint)
        }

        if (a.locked) {
            lockPaint.color = p.bright
            val lx = boxRect.right - dp(13)
            val ly = boxRect.bottom - dp(12)
            val lw = dp(8).toFloat()
            val lh = dp(6).toFloat()
            c.drawRect(lx, ly, lx + lw, ly + lh, lockPaint)
            c.drawArc(lx + dp(1.5f), ly - dp(5), lx + lw - dp(1.5f), ly + dp(2), 180f, 180f, false, lockPaint)
        }

        if (a.badge > 0) {
            val bx = boxRect.right - dp(1)
            val by = boxRect.top + dp(1)
            dotPaint.color = withAlpha(p.bright, 0x55)
            c.drawCircle(bx, by, dp(7).toFloat(), dotPaint)
            dotPaint.color = p.bright
            c.drawCircle(bx, by, dp(4).toFloat(), dotPaint)
        }

        if (ring > 0f) {
            ringPaint.color = withAlpha(p.bright, ((1f - ring) * 255).toInt())
            val g = ring * dp(14)
            c.drawRect(boxRect.left - g, boxRect.top - g, boxRect.right + g, boxRect.bottom + g, ringPaint)
        }

        if (showLabel) drawLabel(c, a, p)
    }

    private fun drawLabel(c: Canvas, a: AppEntry, p: Palette) {
        if (labelWidth != width || labelFor != a.display) {
            labelFor = a.display
            labelWidth = width
            labelCache = TextUtils.ellipsize(a.display, labelPaint, (width - dp(6)).toFloat(), TextUtils.TruncateAt.END)
        }
        val text = labelCache
        val y = boxRect.bottom + dp(8) - labelPaint.ascent()
        val total = labelPaint.measureText(text, 0, text.length)
        var x = width / 2f - total / 2f
        labelPaint.textAlign = Paint.Align.LEFT
        val canHl = hlStart in 0 until hlEnd && hlEnd <= text.length && text.length == a.display.length && a.norm.length == a.display.length
        if (!canHl) {
            labelPaint.color = p.fg
            c.drawText(text, 0, text.length, x, y, labelPaint)
            return
        }
        labelPaint.color = p.fg
        c.drawText(text, 0, hlStart, x, y, labelPaint)
        x += labelPaint.measureText(text, 0, hlStart)
        labelPaint.color = p.bright
        c.drawText(text, hlStart, hlEnd, x, y, labelPaint)
        x += labelPaint.measureText(text, hlStart, hlEnd)
        labelPaint.color = p.fg
        c.drawText(text, hlEnd, text.length, x, y, labelPaint)
    }
}

/**
 * Grilla de tiles con reacomodo animado (técnica FLIP): al filtrar, cada ícono viaja
 * desde su lugar anterior al nuevo. Solo se animan translación, escala y transparencia (GPU).
 */
class TileGrid @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : ViewGroup(ctx, attrs) {
    var columnsPref = 0
        set(v) { if (field != v) { field = v; requestLayout() } }
    var tileScale = 1f
        set(v) { if (field != v) { field = v; requestLayout() } }
    /** Ancho máximo del contenido (en tablets la grilla no se estira de punta a punta). */
    var maxContentPx = Int.MAX_VALUE
        set(v) { if (field != v) { field = v; requestLayout() } }
    private val cellH get() = dp(104 * tileScale)
    private var order: List<TileView> = emptyList()
    private var orderSet: Set<TileView> = emptySet()
    private var flipFrom: HashMap<TileView, PointF>? = null

    val visibleTiles: List<TileView> get() = order

    private fun content(w: Int): Int = minOf(w - paddingLeft - paddingRight, maxContentPx)
    private fun side(w: Int): Int = paddingLeft + (w - paddingLeft - paddingRight - content(w)) / 2

    private fun columns(w: Int): Int {
        if (columnsPref > 0) return columnsPref
        return (content(w) / dp(92 * tileScale)).coerceIn(4, 10)
    }

    fun setAll(tiles: Collection<TileView>) {
        val want = tiles.toHashSet()
        for (i in childCount - 1 downTo 0) if (getChildAt(i) !in want) removeViewAt(i)
        for (t in tiles) if (t.parent !== this) {
            (t.parent as? ViewGroup)?.removeView(t)
            t.visibility = GONE
            addView(t)
        }
        order = order.filter { it in want }
        orderSet = order.toHashSet()
    }

    fun show(next: List<TileView>, animate: Boolean) {
        val nextSet = next.toHashSet()
        flipFrom = if (animate) HashMap<TileView, PointF>().also { m ->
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
        for (v in next) if (v.visibility != VISIBLE) {
            v.visibility = VISIBLE
            if (!animate) reset(v, VISIBLE)
        }
        if (!animate) for (v in next) reset(v, VISIBLE)
        requestLayout()
    }

    private fun reset(v: View, vis: Int) {
        v.animate().cancel()
        v.visibility = vis
        v.alpha = 1f; v.scaleX = 1f; v.scaleY = 1f; v.translationX = 0f; v.translationY = 0f
    }

    /** Entrada escalonada al abrir el cajón. */
    fun intro() {
        order.forEachIndexed { k, v ->
            v.animate().cancel()
            if (k < 28) {
                v.alpha = 0f; v.translationX = 0f; v.translationY = dp(24).toFloat(); v.scaleX = .82f; v.scaleY = .82f
                v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                    .setStartDelay(k * 28L).setDuration(380).setInterpolator(Interp.over).start()
            } else reset(v, VISIBLE)
        }
    }

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val cols = columns(w)
        val cellW = content(w) / cols
        val cw = MeasureSpec.makeMeasureSpec(cellW, MeasureSpec.EXACTLY)
        val ch = MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            if (v.visibility != GONE) v.measure(cw, ch)
        }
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
                val dx = p.x - x
                val dy = p.y - y
                v.translationX = dx
                v.translationY = dy
                if (dx != 0f || dy != 0f) {
                    v.animate().translationX(0f).translationY(0f).setStartDelay(0).setDuration(260).setInterpolator(Interp.decel).start()
                }
            } else {
                v.translationX = 0f; v.translationY = 0f
                v.alpha = 0f; v.scaleX = .6f; v.scaleY = .6f
                v.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setStartDelay(min(appear++, 12) * 18L).setDuration(240).setInterpolator(Interp.over).start()
            }
        }
    }
}

/** ScrollView que permite arrastrar hacia abajo para cerrar el cajón cuando está arriba de todo. */
class DrawerScroll @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : ScrollView(ctx, attrs) {
    var onDrag: ((Float) -> Unit)? = null
    var onRelease: ((Float) -> Unit)? = null
    private var downY = 0f
    private var pulling = false

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downY = ev.rawY; pulling = false }
            MotionEvent.ACTION_MOVE -> if (scrollY == 0 && ev.rawY - downY > dp(24)) { pulling = true; return true }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downY = ev.rawY; pulling = false }
            MotionEvent.ACTION_MOVE -> if (!pulling && scrollY == 0 && ev.rawY - downY > dp(24)) pulling = true
        }
        if (pulling) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> onDrag?.invoke(max(0f, ev.rawY - downY - dp(24)))
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    pulling = false
                    onRelease?.invoke(ev.rawY - downY - dp(24))
                }
            }
            return true
        }
        return super.onTouchEvent(ev)
    }
}

/** Transición de tema: la pantalla vieja se "barre" de arriba hacia abajo con una línea brillante. */
class WipeView(ctx: Context, private val snap: Bitmap, color: Int) : View(ctx) {
    var progress = 0f
        set(v) { field = v; invalidate() }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = Color.WHITE
        setShadowLayer(dp(10).toFloat(), 0f, 0f, color)
    }

    override fun onDraw(c: Canvas) {
        val y = progress * (height + dp(20)) - dp(10)
        c.save()
        c.clipRect(0f, max(0f, y), width.toFloat(), height.toFloat())
        c.drawBitmap(snap, 0f, 0f, null)
        c.restore()
        c.drawRect(0f, y - dp(1.5f), width.toFloat(), y + dp(1.5f), line)
    }
}
