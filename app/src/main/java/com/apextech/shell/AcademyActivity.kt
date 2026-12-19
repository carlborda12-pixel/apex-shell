package com.apextech.shell

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

/**
 * Academia de ciberseguridad: la misma de Apex Deck (lecciones, quiz, repaso, terminal y laboratorios),
 * con sus mismos archivos copiados a los assets al compilar (ver build.gradle.kts). Corre en un WebView
 * solo mientras está abierta; no carga nada de internet y no deja navegar fuera de sus archivos.
 * El progreso se guarda en las preferencias de la app a través del puente ApexAndroid.
 */
class AcademyActivity : Activity() {
    private lateinit var web: WebView

    /** Lo único que la página puede pedirle a la app: leer y guardar su progreso. */
    private class Bridge(ctx: Context) {
        private val sp = ctx.getSharedPreferences("academy", Context.MODE_PRIVATE)
        @JavascriptInterface fun get(key: String): String? = sp.getString(key, null)
        @JavascriptInterface fun set(key: String, value: String) { if (key.length <= 64 && value.length <= 512_000) sp.edit().putString(key, value).apply() }
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        T.p = prefs.palette
        val frame = FrameLayout(this).apply { setBackgroundColor(T.p.bg) }
        web = WebView(this).apply {
            setBackgroundColor(T.p.bg)
            isVerticalScrollBarEnabled = false
            overScrollMode = WebView.OVER_SCROLL_NEVER
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            settings.setSupportZoom(false)
            settings.textZoom = 100
            addJavascriptInterface(Bridge(this@AcademyActivity), "ApexAndroid")
            webViewClient = object : WebViewClient() {
                // solo sus propios archivos: cualquier otro enlace queda bloqueado
                override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest) = !req.url.toString().startsWith("file:///android_asset/academy/")
            }
        }
        frame.addView(web, FrameLayout.LayoutParams(-1, -1))
        setContentView(frame)
        Ui.edgeToEdge(window)
        frame.setOnApplyWindowInsetsListener { v, insets -> val i = Ui.insets(insets); v.setPadding(i[0], i[1], i[2], i[3]); insets }

        val hex = { c: Int -> "%06X".format(c and 0xFFFFFF) }
        val q = listOf("bg" to T.p.bg, "surface" to T.p.surface, "primary" to T.p.primary, "secondary" to T.p.secondary, "accent" to T.p.accent, "danger" to T.p.danger, "text" to T.p.text, "muted" to T.p.muted)
            .joinToString("&") { "${it.first}=${hex(it.second)}" }
        val open = intent.getStringExtra("open")?.takeIf { it in setOf("term", "review") }?.let { "&open=$it" } ?: ""
        // "concurso": guía de estudio del examen de conocimientos generales de la SIDE (misma pantalla, otra página)
        val pageFile = if (intent.getStringExtra("page") == "concurso") "concurso.html" else "academia.html"
        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl("file:///android_asset/academy/mobile/$pageFile?$q$open")
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); web.saveState(out) }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("window.apexBack ? apexBack() : false") { r -> if (r != "true") finish() }
    }

    override fun onDestroy() { web.destroy(); super.onDestroy() }

    companion object {
        fun concurso(ctx: Context) = ctx.startActivity(Intent(ctx, AcademyActivity::class.java).putExtra("page", "concurso"))
        fun open(ctx: Context, what: String? = null) =
            ctx.startActivity(Intent(ctx, AcademyActivity::class.java).apply { what?.let { putExtra("open", it) } })
    }
}
