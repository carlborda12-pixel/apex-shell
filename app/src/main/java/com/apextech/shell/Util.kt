package com.apextech.shell

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewPropertyAnimator
import android.view.Window
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.view.animation.Interpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

// ============================================================================
// medidas y animación
// ============================================================================

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dp(v: Int): Int = dp(v.toFloat())
fun View.dp(v: Int): Int = context.dp(v)
fun View.dp(v: Float): Int = context.dp(v)
fun Context.sp(v: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

object Interp {
    val decel: Interpolator = DecelerateInterpolator(2f)
    val over: Interpolator = OvershootInterpolator(1.2f)
}

/** animate() sin arrastrar delay/interpolador de animaciones anteriores. */
fun View.anim(duration: Long, interp: Interpolator = Interp.decel, delay: Long = 0): ViewPropertyAnimator =
    animate().setStartDelay(delay).setDuration(duration).setInterpolator(interp)

fun Animator.onEnd(block: () -> Unit): Animator {
    addListener(object : AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: Animator) = block()
    })
    return this
}

/** Entrada escalonada: aparece desde abajo con un pequeño rebote. */
fun View.popIn(index: Int, step: Long = 35) {
    alpha = 0f
    translationY = dp(18).toFloat()
    scaleX = .94f; scaleY = .94f
    anim(420, Interp.over, index.coerceAtMost(16) * step).alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).start()
}

// ============================================================================
// paletas Orbital
// ============================================================================

/**
 * primary = neón principal, secondary = segundo neón, accent = avisos/etiquetas,
 * danger = crítico, text/muted = textos.
 */
enum class Palette(
    val id: String, val label: String,
    val bg: Int, val primary: Int, val secondary: Int, val accent: Int, val danger: Int,
    val text: Int, val muted: Int, val surface: Int
) {
    NETRUNNER("netrunner", "netrunner", 0xFF020806.toInt(), 0xFF00FFB2.toInt(), 0xFF00A8FF.toInt(), 0xFFE6FF3D.toInt(), 0xFFFF3B5C.toInt(), 0xFFE4FFF5.toInt(), 0xFF5C7D72.toInt(), 0xFF04100C.toInt()),
    ORBITAL("orbital", "orbital", 0xFF05060B.toInt(), 0xFF2DF6FF.toInt(), 0xFFFF2E88.toInt(), 0xFFF9F002.toInt(), 0xFFFF3B5C.toInt(), 0xFFE8F7FF.toInt(), 0xFF6B7C93.toInt(), 0xFF0A0E1A.toInt()),
    ARASAKA("arasaka", "arasaka", 0xFF070304.toInt(), 0xFFFF2A3D.toInt(), 0xFFFF8A3D.toInt(), 0xFFF2F2F2.toInt(), 0xFFFFD23D.toInt(), 0xFFFFECEC.toInt(), 0xFF8A6468.toInt(), 0xFF140709.toInt()),
    NIGHTCITY("nightcity", "night city", 0xFF07040D.toInt(), 0xFFFCE700.toInt(), 0xFFB45CFF.toInt(), 0xFF00F0FF.toInt(), 0xFFFF3B5C.toInt(), 0xFFFFFBE6.toInt(), 0xFF7E7393.toInt(), 0xFF110A1C.toInt());

    val line: Int get() = withAlpha(primary, 0x2A)
    val lineStrong: Int get() = withAlpha(primary, 0x66)

    fun next(): Palette = entries[(ordinal + 1) % entries.size]

    /** Tiñe cualquier ícono con el neón principal (la GPU lo aplica al dibujar). */
    val iconFilter: ColorMatrixColorFilter by lazy {
        val r = Color.red(primary) / 255f
        val g = Color.green(primary) / 255f
        val b = Color.blue(primary) / 255f
        val k = 0.75f
        val base = 0.28f * 255f
        fun row(c: Float) = floatArrayOf(0.299f * k * c, 0.587f * k * c, 0.114f * k * c, 0f, base * c)
        ColorMatrixColorFilter(ColorMatrix(row(r) + row(g) + row(b) + floatArrayOf(0f, 0f, 0f, 1f, 0f)))
    }

    companion object {
        fun byId(id: String?): Palette = entries.firstOrNull { it.id == id } ?: NETRUNNER
    }
}

/** Paleta activa, accesible desde cualquier vista. */
object T {
    var p: Palette = Palette.NETRUNNER
}

object Fonts {
    private val cache = HashMap<Int, Typeface>()
    private fun load(c: Context, id: Int, fallback: Typeface): Typeface =
        cache.getOrPut(id) { try { c.resources.getFont(id) } catch (e: Exception) { fallback } }

    fun mono(c: Context) = load(c, R.font.jbmono_regular, Typeface.MONOSPACE)
    fun monoBold(c: Context) = load(c, R.font.jbmono_bold, Typeface.MONOSPACE)
    fun sans(c: Context) = load(c, R.font.sora_light, Typeface.SANS_SERIF)
    fun sansBold(c: Context) = load(c, R.font.sora_semibold, Typeface.DEFAULT_BOLD)

    // compatibilidad con código anterior
    fun regular(c: Context) = mono(c)
    fun bold(c: Context) = monoBold(c)
}

object Glyphs {
    val SCRAMBLE = "01ABCDEF<>/\\[]{}#\$%&*+=?!".toCharArray()
    val KANA = "アイウエオカキクケコサシスセソタチツテトナニヌネノハヒフヘホマミムメモラリルレロワン".toCharArray()

    fun hash(a: Int, b: Int, c: Int): Int {
        var h = a * 73856093 xor b * 19349663 xor c * 83492791
        h = h xor (h ushr 13)
        h *= 0x5bd1e995
        h = h xor (h ushr 15)
        return h and 0x7fffffff
    }

    fun scramble(final: String, p: Float, tick: Int, seed: Int): String {
        val n = final.length
        val keep = (p * n).toInt()
        val sb = StringBuilder(n)
        for (i in 0 until n) {
            val ch = final[i]
            if (i < keep || ch == ' ' || ch == '\n') sb.append(ch) else sb.append(SCRAMBLE[hash(i, seed, tick) % SCRAMBLE.size])
        }
        return sb.toString()
    }

    /** Efecto "desencriptado" sobre un TextView. */
    fun decrypt(tv: TextView, final: String, duration: Long = 420, delay: Long = 0) {
        val seed = final.hashCode()
        tv.text = scramble(final, 0f, 0, seed)
        ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            startDelay = delay
            addUpdateListener { a -> tv.text = scramble(final, a.animatedFraction, (a.currentPlayTime / 45).toInt(), seed) }
            onEnd { tv.text = final }
            start()
        }
    }
}

// ============================================================================
// fondos y piezas reutilizables (sin desenfoques: baratos para la GPU)
// ============================================================================

object Bg {
    fun card(c: Context, radius: Int = 24, stroke: Int = T.p.line, tint: Int = T.p.primary, tintAlpha: Int = 0x0E): Drawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(withAlpha(tint, tintAlpha), withAlpha(T.p.surface, 0xCC))).apply {
            cornerRadius = c.dp(radius).toFloat()
            setStroke(c.dp(1), stroke)
        }

    fun pill(c: Context, fill: Int, stroke: Int = Color.TRANSPARENT, radius: Int = 999): Drawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = c.dp(radius.coerceAtMost(400)).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(c.dp(1), stroke)
        }

    fun circle(c: Context, fill: Int, stroke: Int = Color.TRANSPARENT, strokeDp: Float = 1f): Drawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
            if (stroke != Color.TRANSPARENT) setStroke(c.dp(strokeDp), stroke)
        }

    fun press(c: Context, normal: Drawable?, radius: Int = 20): Drawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), pill(c, withAlpha(T.p.primary, 0x22), radius = radius))
        addState(intArrayOf(), normal ?: ColorDrawable(Color.TRANSPARENT))
    }

    /** Fondo de ventana: color base + líneas de escaneo muy tenues (se pinta como fondo, sin capas). */
    fun window(c: Context, scan: Boolean): Drawable {
        val base = ColorDrawable(T.p.bg)
        if (!scan) return base
        val h = maxOf(4, c.dp(3))
        val bmp = Bitmap.createBitmap(1, h, Bitmap.Config.ARGB_8888)
        bmp.setPixel(0, 0, withAlpha(Color.WHITE, 0x07))
        val tile = BitmapDrawable(c.resources, bmp).apply {
            setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            isFilterBitmap = false
        }
        return LayerDrawable(arrayOf(base, tile))
    }
}

/** Texto con color por tramos. */
fun spans(vararg parts: Pair<String, Int>): CharSequence {
    val sb = SpannableStringBuilder()
    for ((t, c) in parts) {
        val s = sb.length
        sb.append(t)
        sb.setSpan(ForegroundColorSpan(c), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return sb
}

// ---------- constructores de vistas ----------

/**
 * Escala de la interfaz: achica un poco en pantallas angostas, agranda en tablets y
 * frena el tamaño de letra del sistema en 115 % para que nada se pise.
 */
object UiScale {
    var f = 1f
        private set

    fun update(ctx: Context) {
        val c = ctx.resources.configuration
        val base = when { c.smallestScreenWidthDp >= 600 -> 1.08f; c.screenWidthDp < 340 -> 0.88f; c.screenWidthDp < 380 -> 0.94f; else -> 1f }
        f = base * minOf(1f, 1.15f / c.fontScale.coerceAtLeast(0.5f))
    }
}

/** Fila de botones o chips que baja a otra línea si no entra (centrada). */
fun Context.btnRow(): FlowLayout = FlowLayout(this).apply { center = true }

fun Context.text(
    t: CharSequence = "", size: Float = 13f, color: Int = T.p.text, mono: Boolean = false,
    bold: Boolean = false, spacing: Float = 0f, center: Boolean = false, lines: Int = 0
): TextView = TextView(this).apply {
    text = t
    textSize = size * UiScale.f
    setTextColor(color)
    typeface = when {
        mono && bold -> Fonts.monoBold(context)
        mono -> Fonts.mono(context)
        bold -> Fonts.sansBold(context)
        else -> Fonts.sans(context)
    }
    letterSpacing = spacing
    includeFontPadding = false
    if (center) gravity = Gravity.CENTER
    if (lines > 0) { maxLines = lines; ellipsize = android.text.TextUtils.TruncateAt.END }
}

fun Context.label(t: String, color: Int = T.p.muted): TextView = text(t, 10f, color, mono = true, spacing = 0.28f)

fun Context.tag(t: String, color: Int = T.p.accent, filled: Boolean = false): TextView = text(t, 9f, if (filled) Color.BLACK else color, mono = true, spacing = 0.16f).apply {
    background = Bg.pill(context, if (filled) color else Color.TRANSPARENT, if (filled) Color.TRANSPARENT else color)
    setPadding(dp(8), dp(3), dp(8), dp(3))
}

fun Context.chip(t: String, on: Boolean = false, color: Int = T.p.primary, onClick: ((View) -> Unit)? = null): TextView =
    text(t, 11f, if (on) Color.BLACK else T.p.muted, mono = true).apply {
        background = Bg.pill(context, if (on) color else Color.TRANSPARENT, if (on) color else T.p.line)
        setPadding(dp(12), dp(6), dp(12), dp(6))
        isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END
        if (onClick != null) setOnClickListener(onClick)
    }

/** Botón píldora: primary = relleno neón, outline = borde. */
fun Context.act(t: String, kind: Int = 0, color: Int = T.p.primary, onClick: ((View) -> Unit)? = null): TextView =
    text(t, 11f, when (kind) { 1 -> Color.BLACK; 2 -> color; else -> T.p.muted }, mono = true).apply {
        background = when (kind) {
            1 -> Bg.pill(context, color)
            2 -> Bg.pill(context, withAlpha(color, 0x18), withAlpha(color, 0x88))
            else -> Bg.pill(context, Color.TRANSPARENT, T.p.line)
        }
        setPadding(dp(12), dp(7), dp(12), dp(7))
        isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END
        minHeight = dp(32); gravity = Gravity.CENTER
        if (onClick != null) setOnClickListener(onClick)
    }

fun Context.icon(res: Int, color: Int = T.p.primary, sizeDp: Int = 20): ImageView = ImageView(this).apply {
    setImageResource(res)
    setColorFilter(color)
    layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
}

fun Context.vbox(gravity: Int = Gravity.START): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; this.gravity = gravity }
fun Context.hbox(gravity: Int = Gravity.CENTER_VERTICAL): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; this.gravity = gravity }

fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f) =
    LinearLayout.LayoutParams(w, h, weight)

fun LinearLayout.LayoutParams.m(l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0): LinearLayout.LayoutParams { setMargins(l, t, r, b); return this }

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun flp(w: Int = MATCH, h: Int = MATCH, g: Int = Gravity.NO_GRAVITY) = FrameLayout.LayoutParams(w, h, g)

fun Context.space(h: Int): View = View(this).apply { layoutParams = lp(MATCH, dp(h)) }

// ============================================================================
// ventana
// ============================================================================

object Ui {
    @Suppress("DEPRECATION")
    fun edgeToEdge(window: Window) {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
        } else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
        window.isNavigationBarContrastEnforced = false
        window.isStatusBarContrastEnforced = false
    }

    /** [izq, arriba, der, abajo] con barras, recortes y teclado. */
    @Suppress("DEPRECATION")
    fun insets(i: WindowInsets): IntArray {
        if (Build.VERSION.SDK_INT >= 30) {
            val x = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
            return intArrayOf(x.left, x.top, x.right, x.bottom)
        }
        return intArrayOf(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom)
    }

    @Suppress("DEPRECATION")
    fun imeVisible(i: WindowInsets): Boolean =
        if (Build.VERSION.SDK_INT >= 30) i.isVisible(WindowInsets.Type.ime()) else i.systemWindowInsetBottom > i.stableInsetBottom + 100

    val isTiramisu get() = Build.VERSION.SDK_INT >= 33
}

/** Reglas de adaptación a la pantalla (teléfono chico, normal, tablet). */
data class Layout(
    val widthDp: Int, val heightDp: Int, val tablet: Boolean, val compact: Boolean, val narrow: Boolean,
    val clockDp: Int, val tileScale: Float, val dockSlots: Int, val contentMaxDp: Int
) {
    companion object {
        fun of(ctx: Context): Layout {
            val c = ctx.resources.configuration
            val w = c.screenWidthDp
            val h = c.screenHeightDp
            val tablet = c.smallestScreenWidthDp >= 600
            val compact = !tablet && h < 640
            val narrow = w < 360
            val clock = when {
                tablet -> 340
                compact -> 220
                else -> (w * 0.68f).toInt().coerceIn(230, 290)
            }
            return Layout(
                w, h, tablet, compact, narrow, clock,
                tileScale = if (tablet) 1.15f else if (narrow) 0.9f else 1f,
                dockSlots = if (tablet) 6 else 4,
                contentMaxDp = if (tablet) 720 else Int.MAX_VALUE
            )
        }
    }
}
