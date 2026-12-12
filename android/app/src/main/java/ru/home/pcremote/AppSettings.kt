package ru.home.pcremote

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class AppSettings(
    val sensitivity: Float = 1.3f,
    val leftHanded: Boolean = false,
    val vibration: Boolean = true,
    val tiltEnabled: Boolean = false,
    val tiltSensitivity: Float = 1.0f,
    val volumeButtons: Boolean = false,
    val theme: String = "dark",
    val startTab: Int = 0,
    val photoBackground: Boolean = true,
    val tvMac: String = "",
    val tvWakeEnabled: Boolean = true,
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("pc_remote_settings", Context.MODE_PRIVATE)

    fun load() = AppSettings(
        sensitivity = prefs.getFloat("sensitivity", 1.3f),
        leftHanded = prefs.getBoolean("left_handed", false),
        vibration = prefs.getBoolean("vibration", true),
        tiltEnabled = prefs.getBoolean("tilt_enabled", false),
        tiltSensitivity = prefs.getFloat("tilt_sensitivity", 1.0f),
        volumeButtons = prefs.getBoolean("volume_buttons", false),
        theme = prefs.getString("theme", "dark") ?: "dark",
        startTab = prefs.getInt("start_tab", 0),
        photoBackground = prefs.getBoolean("photo_background", true),
        tvMac = prefs.getString("tv_mac", "") ?: "",
        tvWakeEnabled = prefs.getBoolean("tv_wake_enabled", true),
    )

    fun save(settings: AppSettings) {
        prefs.edit()
            .putFloat("sensitivity", settings.sensitivity)
            .putBoolean("left_handed", settings.leftHanded)
            .putBoolean("vibration", settings.vibration)
            .putBoolean("tilt_enabled", settings.tiltEnabled)
            .putFloat("tilt_sensitivity", settings.tiltSensitivity)
            .putBoolean("volume_buttons", settings.volumeButtons)
            .putString("theme", settings.theme)
            .putInt("start_tab", settings.startTab)
            .putBoolean("photo_background", settings.photoBackground)
            .putString("tv_mac", settings.tvMac)
            .putBoolean("tv_wake_enabled", settings.tvWakeEnabled)
            .apply()
    }
}

data class Macro(val id: String, val name: String, val script: String)

class MacroStore(context: Context) {
    private val prefs = context.getSharedPreferences("pc_remote_settings", Context.MODE_PRIVATE)

    fun list(): List<Macro> {
        val raw = prefs.getString("macros", null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                Macro(item.optString("id"), item.optString("name"), item.optString("script"))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(macro: Macro) {
        write(list().filterNot { it.id == macro.id } + macro)
    }

    fun remove(id: String) {
        write(list().filterNot { it.id == id })
    }

    private fun write(items: List<Macro>) {
        val array = JSONArray()
        items.forEach {
            array.put(JSONObject().put("id", it.id).put("name", it.name).put("script", it.script))
        }
        prefs.edit().putString("macros", array.toString()).apply()
    }
}
