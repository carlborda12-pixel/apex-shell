package com.apextech.shell

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

class Prefs(ctx: Context) {
    val sp: SharedPreferences = ctx.applicationContext.getSharedPreferences("apex_shell", Context.MODE_PRIVATE)

    private inner class B(private val key: String, private val def: Boolean) : ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): Boolean = sp.getBoolean(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) {
            sp.edit().putBoolean(key, value).apply()
        }
    }

    // efectos
    var rain by B("rain", true)
    var glitch by B("glitch", true)
    var scan by B("scan", true)
    var boot by B("boot", true)
    var eco by B("eco", false)
    var ecoAuto by B("eco_auto", true)

    var rotate by B("rotate", false)          // girar la pantalla en teléfonos (en tablets siempre gira)
    var perfChecked by B("perf_checked", false)

    var spin by B("spin", true)               // anillo del reloj girando
    var chargeAnim by B("charge_anim", true)
    var weather by B("weather", true)

    // seguridad
    var antiPhishing by B("anti_phishing", true)
    var wifiAlert by B("wifi_alert", true)
    var intruderPhoto by B("intruder_photo", false)
    var panic by B("panic", false)
    var guest by B("guest", false)
    var lockWallAuto by B("lock_wall_auto", true)
    var watch by B("watch", true)                 // vigilante de cambios: avisar con notificación
    var monitorAlerts by B("monitor_alerts", true)
    var fwTrackers by B("fw_trackers", true)

    var guestApps: Set<String>
        get() = HashSet(sp.getStringSet("guest_apps", null) ?: emptySet())
        set(v) { sp.edit().putStringSet("guest_apps", HashSet(v)).apply() }

    var ignoredRisks: Set<String>
        get() = HashSet(sp.getStringSet("ignored_risks", null) ?: emptySet())
        set(v) { sp.edit().putStringSet("ignored_risks", HashSet(v)).apply() }

    // íconos
    var tintIcons by B("tint_icons", true)

    // sistema
    var wallpaperAuto by B("wallpaper_auto", false)

    // sensaciones
    var haptics by B("haptics", true)
    var sounds by B("sounds", false)

    var palette: Palette
        get() = Palette.byId(sp.getString("palette", null))
        set(v) { sp.edit().putString("palette", v.id).apply() }

    /** 0 = automático según el ancho de pantalla */
    var columns: Int
        get() = sp.getInt("columns", 0)
        set(v) { sp.edit().putInt("columns", v).apply() }

    var iconPack: String
        get() = sp.getString("icon_pack", "") ?: ""
        set(v) { sp.edit().putString("icon_pack", v).apply() }

    // cada perfil (personal / trabajo) tiene su propio dock
    var dock: List<String>
        get() = sp.getString(Profiles.dockKey(this), null)?.split('|')?.filter { it.isNotEmpty() } ?: emptyList()
        set(v) { val k = Profiles.dockKey(this); sp.edit().putString(k, v.joinToString("|")).putBoolean("${k}_set", true).apply() }

    val dockConfigured: Boolean get() = sp.getBoolean("${Profiles.dockKey(this)}_set", false)

    var hidden: Set<String>
        get() = HashSet(sp.getStringSet("hidden", null) ?: emptySet())
        set(v) { sp.edit().putStringSet("hidden", HashSet(v)).apply() }

    var locked: Set<String>
        get() = HashSet(sp.getStringSet("locked", null) ?: emptySet())
        set(v) { sp.edit().putStringSet("locked", HashSet(v)).apply() }

    fun renames(): Map<String, String> {
        val s = sp.getString("renames", null) ?: return emptyMap()
        return try {
            val o = JSONObject(s)
            o.keys().asSequence().associateWith { o.getString(it) }
        } catch (e: Exception) { emptyMap() }
    }

    fun setRename(key: String, name: String?) {
        val o = try { JSONObject(sp.getString("renames", null) ?: "{}") } catch (e: Exception) { JSONObject() }
        if (name.isNullOrBlank()) o.remove(key) else o.put(key, name)
        sp.edit().putString("renames", o.toString()).apply()
    }

    /** Cambia cuando hay que volver a procesar íconos. */
    fun iconSignature(): String = "$iconPack|$tintIcons"

    /** Cambia cuando hay que volver a armar la lista (ocultas, bloqueadas, nombres, dock). */
    fun dataSignature(): String = listOf(
        sp.getString("profile", ""), sp.getString("dock", ""), sp.getString("dock_trabajo", ""),
        (sp.getStringSet("prof_hidden_personal", null) ?: emptySet()).sorted(), (sp.getStringSet("prof_hidden_trabajo", null) ?: emptySet()).sorted(),
        (sp.getStringSet("hidden", null) ?: emptySet()).sorted(),
        (sp.getStringSet("locked", null) ?: emptySet()).sorted(),
        sp.getString("renames", "")
    ).toString()

    // ---------- respaldo ----------

    fun exportJson(): JSONObject {
        val o = JSONObject()
        o.put("_app", "apex-shell")
        o.put("_v", 1)
        for ((k, v) in sp.all) {
            val e = JSONObject()
            when (v) {
                is Boolean -> e.put("t", "b").put("v", v)
                is Int -> e.put("t", "i").put("v", v)
                is Long -> e.put("t", "l").put("v", v)
                is Float -> e.put("t", "f").put("v", v.toDouble())
                is String -> e.put("t", "s").put("v", v)
                is Set<*> -> e.put("t", "S").put("v", JSONArray(v.map { it.toString() }))
                else -> continue
            }
            o.put(k, e)
        }
        return o
    }

    fun importJson(o: JSONObject) {
        require(o.optString("_app") == "apex-shell") { "el archivo no es un respaldo de apex shell" }
        val ed = sp.edit().clear()
        for (k in o.keys()) {
            if (k.startsWith("_")) continue
            val e = o.optJSONObject(k) ?: continue
            when (e.optString("t")) {
                "b" -> ed.putBoolean(k, e.getBoolean("v"))
                "i" -> ed.putInt(k, e.getInt("v"))
                "l" -> ed.putLong(k, e.getLong("v"))
                "f" -> ed.putFloat(k, e.getDouble("v").toFloat())
                "s" -> ed.putString(k, e.getString("v"))
                "S" -> {
                    val arr = e.getJSONArray("v")
                    ed.putStringSet(k, (0 until arr.length()).map { arr.getString(it) }.toSet())
                }
            }
        }
        ed.apply()
    }
}
