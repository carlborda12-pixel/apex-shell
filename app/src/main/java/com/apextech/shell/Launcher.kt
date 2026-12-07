package com.apextech.shell

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.Context
import java.util.Calendar

// ============================================================================
// Widgets de android · modo foco · perfiles trabajo/personal
// ============================================================================

/** Perfil activo: cada uno tiene su dock y sus apps ocultas; puede cambiar solo por horario. */
object Profiles {
    const val PERSONAL = "personal"
    const val WORK = "trabajo"

    fun current(p: Prefs): String = p.sp.getString("profile", PERSONAL) ?: PERSONAL

    fun set(p: Prefs, v: String) = p.sp.edit().putString("profile", v).apply()

    fun hidden(p: Prefs, prof: String = current(p)): Set<String> = HashSet(p.sp.getStringSet("prof_hidden_$prof", null) ?: emptySet())
    fun setHidden(p: Prefs, prof: String, s: Set<String>) = p.sp.edit().putStringSet("prof_hidden_$prof", HashSet(s)).apply()

    var Prefs.autoProfile: Boolean
        get() = sp.getBoolean("prof_auto", false)
        set(v) { sp.edit().putBoolean("prof_auto", v).apply() }

    fun workStart(p: Prefs) = p.sp.getInt("prof_from", 8)
    fun workEnd(p: Prefs) = p.sp.getInt("prof_to", 18)
    fun workDays(p: Prefs): Set<Int> = p.sp.getString("prof_days", "2,3,4,5,6")!!.split(',').mapNotNull { it.toIntOrNull() }.toSet()
    fun setSchedule(p: Prefs, from: Int, to: Int, days: Set<Int>) = p.sp.edit().putInt("prof_from", from).putInt("prof_to", to).putString("prof_days", days.sorted().joinToString(",")).apply()

    /** Qué perfil corresponde ahora según el horario. */
    fun scheduled(p: Prefs): String {
        val c = Calendar.getInstance()
        val h = c.get(Calendar.HOUR_OF_DAY)
        return if (c.get(Calendar.DAY_OF_WEEK) in workDays(p) && h >= workStart(p) && h < workEnd(p)) WORK else PERSONAL
    }

    /** Si el cambio automático está activo y el horario cambió, devuelve el perfil nuevo. */
    fun autoSwitch(p: Prefs): String? {
        if (!p.autoProfile) return null
        val want = scheduled(p)
        val lastAuto = p.sp.getString("prof_last_auto", "")
        if (want == lastAuto) return null
        p.sp.edit().putString("prof_last_auto", want).apply()
        return if (want != current(p)) want else null
    }

    fun dockKey(p: Prefs) = if (current(p) == WORK) "dock_trabajo" else "dock"
}

/** Modo foco: pausa apps que distraen (no se abren desde apex y sus avisos esperan). */
object Focus {
    fun apps(p: Prefs): Set<String> = HashSet(p.sp.getStringSet("focus_apps", null) ?: emptySet())
    fun setApps(p: Prefs, s: Set<String>) = p.sp.edit().putStringSet("focus_apps", HashSet(s)).apply()
    fun until(p: Prefs) = p.sp.getLong("focus_until", 0)
    fun inWork(p: Prefs) = p.sp.getBoolean("focus_work", false)
    fun setInWork(p: Prefs, v: Boolean) = p.sp.edit().putBoolean("focus_work", v).apply()

    fun start(p: Prefs, minutes: Int) = p.sp.edit().putLong("focus_until", if (minutes <= 0) Long.MAX_VALUE else System.currentTimeMillis() + minutes * 60_000L).apply()
    fun stop(p: Prefs) = p.sp.edit().putLong("focus_until", 0).apply()

    fun active(p: Prefs): Boolean = System.currentTimeMillis() < until(p) || (inWork(p) && Profiles.current(p) == Profiles.WORK)

    /** Minutos que faltan (-1 = sin límite o por perfil). */
    fun minutesLeft(p: Prefs): Long {
        val u = until(p)
        return if (u == Long.MAX_VALUE || System.currentTimeMillis() >= u) -1 else (u - System.currentTimeMillis()) / 60_000 + 1
    }

    fun blocks(p: Prefs, pkg: String) = active(p) && pkg in apps(p)

    /** Cuánto posponer un aviso de una app en foco. */
    fun snoozeMs(p: Prefs): Long {
        val u = until(p)
        return if (u != Long.MAX_VALUE && u > System.currentTimeMillis()) u - System.currentTimeMillis() else 30 * 60_000L
    }
}

/** Widgets de otras apps en el inicio. */
class Widgets(private val ctx: Context, private val p: Prefs) {
    val host = AppWidgetHost(ctx.applicationContext, 4242)
    val mgr: AppWidgetManager = AppWidgetManager.getInstance(ctx)

    fun ids(): List<Int> = p.sp.getString("widgets", "")!!.split(',').mapNotNull { it.toIntOrNull() }
    fun setIds(l: List<Int>) = p.sp.edit().putString("widgets", l.joinToString(",")).apply()

    fun add(id: Int) { if (id !in ids()) setIds(ids() + id) }
    fun remove(id: Int) { setIds(ids() - id); try { host.deleteAppWidgetId(id) } catch (e: Exception) { } }

    fun view(id: Int): AppWidgetHostView? {
        val info = mgr.getAppWidgetInfo(id) ?: return null
        return try { host.createView(ctx, id, info).apply { setAppWidget(id, info) } } catch (e: Exception) { null }
    }

    fun start() { try { host.startListening() } catch (e: Exception) { } }
    fun stop() { try { host.stopListening() } catch (e: Exception) { } }
}
