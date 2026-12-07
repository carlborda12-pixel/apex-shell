package com.apextech.shell

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.ViewPropertyAnimator
import android.view.Window
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.view.animation.Interpolator
import android.view.animation.OvershootInterpolator
import android.widget.TextView

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dp(v: Int): Int = dp(v.toFloat())
fun View.dp(v: Int): Int = context.dp(v)
fun View.dp(v: Float): Int = context.dp(v)
fun Context.sp(v: Float): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

object Interp {
    val decel: Interpolator = DecelerateInterpolator(2f)
    val over: Interpolator = OvershootInterpolator(1.3f)
}

/** animate() sin arrastrar delay/interpolador de animaciones anteriores. */
fun View.anim(duration: Long, interp: Interpolator = Interp.decel, delay: Long = 0): ViewPropertyAnimator =
    animate().setStartDelay(delay).setDuration(duration).setInterpolator(interp).withLayer()

fun Animator.onEnd(block: () -> Unit): Animator {
    addListener(object : AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: Animator) = block()
    })
    return this
}

/** Paleta de colores del tema. bright = acento, fg = texto, dim = secundario, faint = líneas/fondos. */
enum class Palette(val id: String, val label: String, val bright: Int, val fg: Int, val dim: Int, val faint: Int) {
    MATRIX("matrix", "matrix", 0xFF00FF41.toInt(), 0xFF00D23A.toInt(), 0xFF0E8A30.toInt(), 0xFF0B2E16.toInt()),
    AMBER("ambar", "ámbar", 0xFFFFB000.toInt(), 0xFFE09A00.toInt(), 0xFF8F6300.toInt(), 0xFF2E2000.toInt()),
    CYAN("cyan", "cyan", 0xFF00E5FF.toInt(), 0xFF00C2D9.toInt(), 0xFF00788A.toInt(), 0xFF00282E.toInt()),
    RED("rojo", "rojo", 0xFFFF3B3B.toInt(), 0xFFE03030.toInt(), 0xFF8A1E1E.toInt(), 0xFF2E0A0A.toInt()),
    VIOLET("violeta", "violeta", 0xFFC77DFF.toInt(), 0xFFA75FE0.toInt(), 0xFF6A3A94.toInt(), 0xFF22122E.toInt());

    fun next(): Palette = entries[(ordinal + 1) % entries.size]

    /**
     * Filtro "holograma": convierte cualquier ícono a tonos del color del tema.
     * Lo calcula la GPU al dibujar, así que cambiar de tema no reprocesa íconos.
     */
    val iconFilter: ColorMatrixColorFilter by lazy {
        val r = Color.red(bright) / 255f
        val g = Color.green(bright) / 255f
        val b = Color.blue(bright) / 255f
        val k = 0.72f          // peso de la luminancia
        val base = 0.30f * 255f // piso para que los íconos oscuros no desaparezcan
        fun row(c: Float) = floatArrayOf(0.299f * k * c, 0.587f * k * c, 0.114f * k * c, 0f, base * c)
        ColorMatrixColorFilter(ColorMatrix(row(r) + row(g) + row(b) + floatArrayOf(0f, 0f, 0f, 1f, 0f)))
    }

    companion object {
        fun byId(id: String?): Palette = entries.firstOrNull { it.id == id } ?: MATRIX
    }
}

object Fonts {
    private var reg: Typeface? = null
    private var bold: Typeface? = null
    fun regular(c: Context): Typeface = reg ?: load(c, R.font.jbmono_regular).also { reg = it }
    fun bold(c: Context): Typeface = bold ?: load(c, R.font.jbmono_bold).also { bold = it }
    private fun load(c: Context, id: Int): Typeface =
        try { c.resources.getFont(id) } catch (e: Exception) { Typeface.MONOSPACE }
}

object Glyphs {
    val SCRAMBLE = "01ABCDEF<>/\\[]{}#\$%&*+=?!".toCharArray()
    val RAIN = "01ABCDEFアイウエオカキクケコサシスセソタチツテトナニヌネノハヒフヘホマミムメモヤユヨラリルレロワン<>/=+*".toCharArray()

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
            if (i < keep || ch == ' ' || ch == '\n') sb.append(ch)
            else sb.append(SCRAMBLE[hash(i, seed, tick) % SCRAMBLE.size])
        }
        return sb.toString()
    }

    /** Efecto "desencriptado" sobre un TextView. */
    fun decrypt(tv: TextView, final: String, duration: Long = 500, delay: Long = 0) {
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

    /** Devuelve [izq, arriba, der, abajo] incluyendo barras, recortes y teclado. */
    @Suppress("DEPRECATION")
    fun insets(i: WindowInsets): IntArray {
        if (Build.VERSION.SDK_INT >= 30) {
            val x = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
            return intArrayOf(x.left, x.top, x.right, x.bottom)
        }
        return intArrayOf(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom)
    }

    /** Fondo de ventana: negro + scanlines tenues del color del tema (se dibuja como el fondo, sin capas extra). */
    fun background(ctx: Context, p: Palette, scan: Boolean): Drawable {
        if (!scan) return ColorDrawable(Color.BLACK)
        val h = maxOf(3, ctx.dp(1.5f))
        val bmp = Bitmap.createBitmap(1, h, Bitmap.Config.ARGB_8888)
        bmp.setPixel(0, 0, withAlpha(p.faint, 0x90))
        val tile = BitmapDrawable(ctx.resources, bmp).apply {
            setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            isFilterBitmap = false
        }
        return LayerDrawable(arrayOf(ColorDrawable(Color.BLACK), tile))
    }

    fun pressBg(p: Palette): Drawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(withAlpha(p.faint, 0xFF)))
        addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
    }

    @Suppress("unused")
    fun decode(ctx: Context, id: Int): Bitmap? = BitmapFactory.decodeResource(ctx.resources, id)

    val isTiramisu get() = Build.VERSION.SDK_INT >= 33
}

/**
 * Reglas de adaptación a la pantalla. Se recalculan al girar, al cambiar de tamaño
 * (pantalla dividida, ventanas en tablet) o al plegar un teléfono plegable.
 */
data class Layout(
    val widthDp: Int,
    val heightDp: Int,
    val tablet: Boolean,      // lado corto >= 600dp
    val compact: Boolean,     // poca altura: teléfonos chicos o en horizontal
    val narrow: Boolean,      // < 360dp de ancho
    val clockSp: Float,
    val textScale: Float,     // multiplicador para textos secundarios
    val tileScale: Float,     // escala de íconos y celdas
    val dockSlots: Int,
    val contentMaxDp: Int,    // ancho máximo de la grilla y paneles
    val sheetMaxDp: Int
) {
    companion object {
        fun of(ctx: Context): Layout {
            val c = ctx.resources.configuration
            val w = c.screenWidthDp
            val h = c.screenHeightDp
            val tablet = c.smallestScreenWidthDp >= 600
            val compact = !tablet && h < 600
            val narrow = w < 360
            val clock = when {
                tablet -> if (h < 700) 88f else 104f
                compact -> 44f
                else -> (w * 0.16f).coerceIn(48f, 64f)
            }
            return Layout(
                widthDp = w, heightDp = h, tablet = tablet, compact = compact, narrow = narrow,
                clockSp = clock,
                textScale = if (tablet) 1.2f else if (narrow) 0.92f else 1f,
                tileScale = if (tablet) 1.18f else if (narrow) 0.9f else 1f,
                dockSlots = if (tablet) 6 else 4,
                contentMaxDp = if (tablet) 980 else Int.MAX_VALUE,
                sheetMaxDp = if (tablet) 520 else Int.MAX_VALUE
            )
        }
    }
}
