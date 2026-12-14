package com.apextech.shell

import android.app.WallpaperManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.view.WindowManager

/**
 * Globo en la pantalla de bloqueo. Android no deja reemplazar esa pantalla (la hora y las notificaciones
 * las dibuja el sistema), pero sí su fondo: dibujamos el globo del inicio con el día y la noche del momento
 * y las conexiones del firewall, y lo ponemos como fondo de bloqueo. Se renueva cada 30 minutos con
 * JobScheduler (un dibujo de pocos milisegundos), así la noche avanza sobre el mapa.
 */
object LockGlobe {
    private const val JOB = 4711
    private const val KEY = "lock_globe"

    fun enabled(ctx: Context) = Prefs(ctx).sp.getBoolean(KEY, false)

    /** Activa la renovación cada 30 minutos (sin dibujar ahora). */
    fun turnOn(ctx: Context) { Prefs(ctx).sp.edit().putBoolean(KEY, true).apply(); schedule(ctx) }

    fun schedule(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java)
        if (js.getPendingJob(JOB) != null) return
        js.schedule(JobInfo.Builder(JOB, ComponentName(ctx, LockGlobeJob::class.java))
            .setPeriodic(30 * 60 * 1000L)
            .setPersisted(true)
            .build())
    }

    fun enable(ctx: Context) {
        turnOn(ctx)
        Thread { runCatching { apply(ctx) } }.start()
    }

    fun disable(ctx: Context) {
        Prefs(ctx).sp.edit().putBoolean(KEY, false).apply()
        ctx.getSystemService(JobScheduler::class.java).cancel(JOB)
        // vuelve a usar el mismo fondo que la pantalla de inicio
        runCatching { WallpaperManager.getInstance(ctx).clear(WallpaperManager.FLAG_LOCK) }
    }

    private fun screen(ctx: Context): Pair<Int, Int> {
        val wm = ctx.getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= 30) { val b = wm.maximumWindowMetrics.bounds; return b.width() to b.height() }
        val m = android.util.DisplayMetrics(); @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m); return m.widthPixels to m.heightPixels
    }

    fun render(ctx: Context): Bitmap {
        val prefs = Prefs(ctx)
        T.p = prefs.palette
        val (w, h) = screen(ctx)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(T.p.bg)
        // halo suave detrás del globo
        val gy = h * 0.6f
        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(w / 2f, gy, w * 0.75f, withAlpha(T.p.primary, 0x14), 0, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), halo)

        val globe = GlobeView(ctx)
        globe.animate = false
        globe.centerOn(-55.9 + 18)
        globe.fwOn = FwStore.running
        if (FwStore.running && !prefs.panic && !prefs.guest) {
            globe.dests = FwStore.countries.values.map { cs -> synchronized(cs) { GlobeView.Dest(cs.code, cs.hits, cs.trackers) } }.filter { it.hits > 0 }.sortedByDescending { it.hits }
        }
        val gw = (w * 0.94f).toInt()
        globe.measure(View.MeasureSpec.makeMeasureSpec(gw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        globe.layout(0, 0, globe.measuredWidth, globe.measuredHeight)
        c.save(); c.translate((w - gw) / 2f, gy - globe.measuredHeight / 2f); globe.draw(c); c.restore()

        val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.mono(ctx); textSize = ctx.sp(10f); color = T.p.muted; textAlign = Paint.Align.CENTER; letterSpacing = 0.12f }
        val by = gy + globe.measuredHeight / 2f
        c.drawText("posadas  -27.37  -55.90", w / 2f, by + ctx.dp(10), txt)
        txt.color = withAlpha(T.p.primary, 0xC0); txt.letterSpacing = 0.5f; txt.textSize = ctx.sp(11f)
        c.drawText("APEX//SHELL", w / 2f, by + ctx.dp(36), txt)
        return bmp
    }

    fun apply(ctx: Context) {
        val bmp = render(ctx)
        if (blankCheck(bmp) == null) setBoth(ctx, bmp)
        bmp.recycle()
    }

    /** Pone la imagen en inicio y bloqueo. Devuelve el id del fondo de bloqueo (0 = falló). */
    fun setBoth(ctx: Context, bmp: Bitmap): Int {
        val wm = WallpaperManager.getInstance(ctx)
        val id = wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
        // algunos sistemas solo aplican la primera bandera: se refuerza el bloqueo por separado
        runCatching { if (wm.getWallpaperId(WallpaperManager.FLAG_LOCK) <= 0) wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_LOCK) }
        return id
    }

    /** Guarda el globo en la galería (Imágenes › Apex) para poder ponerlo a mano desde los ajustes del sistema. */
    fun saveToGallery(ctx: Context, bmp: Bitmap): Boolean = runCatching {
        val cr = ctx.contentResolver
        val sp = Prefs(ctx).sp
        sp.getString("lock_globe_uri", null)?.let { runCatching { cr.delete(android.net.Uri.parse(it), null, null) } }
        val v = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "apex-globo.png")
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Apex")
        }
        val uri = cr.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return false
        cr.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        sp.edit().putString("lock_globe_uri", uri.toString()).apply()
        true
    }.getOrDefault(false)

    /** Revisa que el globo se haya dibujado (que no sea una imagen lisa) antes de ponerla de fondo. */
    fun blankCheck(bmp: Bitmap): String? {
        val bg = bmp.getPixel(0, 0); var diff = 0; var n = 0
        val step = maxOf(4, bmp.width / 90)
        var y = bmp.height / 4
        while (y < bmp.height) { var x = 0; while (x < bmp.width) { n++; if (bmp.getPixel(x, y) != bg) diff++; x += step }; y += step }
        return if (diff * 100 < n) "el globo salió vacío ($diff/$n puntos)" else null
    }
}

/** Renueva el fondo de bloqueo con el globo cada 30 minutos. */
class LockGlobeJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        if (!LockGlobe.enabled(this)) return false
        Thread { runCatching { LockGlobe.apply(this) }; jobFinished(p, false) }.start()
        return true
    }
    override fun onStopJob(p: JobParameters) = false
}
