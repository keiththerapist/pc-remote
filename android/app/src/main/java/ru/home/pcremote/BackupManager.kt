package ru.home.pcremote

import android.content.Context
import org.json.JSONObject

/** Резервная копия настроек приложения (без подключений и паролей). */
object BackupManager {
    private const val PREFS = "pc_remote_settings"
    private val KEYS = listOf(
        "sensitivity", "left_handed", "vibration", "tilt_enabled", "tilt_sensitivity",
        "volume_buttons", "theme", "start_tab",
        "macros", "scenarios", "gamepad", "nfc_bindings",
    )

    fun export(context: Context): JSONObject {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val all = prefs.all
        val data = JSONObject()
        KEYS.forEach { key ->
            if (!all.containsKey(key)) return@forEach
            when (val value = all[key]) {
                is String -> data.put(key, value)
                is Boolean -> data.put(key, value)
                is Int -> data.put(key, value)
                is Long -> data.put(key, value)
                is Float -> data.put(key, value.toDouble())
            }
        }
        return JSONObject().put("version", 1).put("data", data)
    }

    fun import(context: Context, backup: JSONObject): Boolean {
        val data = backup.optJSONObject("data") ?: return false
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        data.keys().forEach { key ->
            if (key !in KEYS) return@forEach
            when (val value = data.get(key)) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Double -> editor.putFloat(key, value.toFloat())
                is Long -> editor.putLong(key, value)
            }
        }
        editor.apply()
        return true
    }
}
