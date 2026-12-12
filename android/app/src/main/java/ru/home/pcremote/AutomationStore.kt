package ru.home.pcremote

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Готовые сценарии «Работа», «Кино», «Сон» и свои собственные. */
class ScenarioStore(context: Context) {
    private val prefs = context.getSharedPreferences("pc_remote_settings", Context.MODE_PRIVATE)

    fun list(): List<Macro> {
        val raw = prefs.getString("scenarios", null)
        if (raw == null) {
            val defaults = defaultScenarios()
            write(defaults)
            return defaults
        }
        return parse(raw)
    }

    fun save(macro: Macro) = write(list().filterNot { it.id == macro.id } + macro)

    fun remove(id: String) = write(list().filterNot { it.id == id })

    private fun parse(raw: String): List<Macro> = try {
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            Macro(item.optString("id"), item.optString("name"), item.optString("script"))
        }
    } catch (e: Exception) {
        emptyList()
    }

    private fun write(items: List<Macro>) {
        val array = JSONArray()
        items.forEach {
            array.put(JSONObject().put("id", it.id).put("name", it.name).put("script", it.script))
        }
        prefs.edit().putString("scenarios", array.toString()).apply()
    }

    private fun defaultScenarios() = listOf(
        Macro("work", "Работа", "COMBO:WIN+D; WAIT 500; LAUNCH:https://mail.google.com"),
        Macro("cinema", "Кино", "LAUNCH:https://youtube.com; WAIT 1500; F11"),
        Macro("sleep", "Сон", "MEDIA:play_pause; WAIT 300; POWER:lock"),
    )
}

/** Раскладка кнопок геймпада: кнопка -> клавиша или сочетание. */
class GamepadStore(context: Context) {
    private val prefs = context.getSharedPreferences("pc_remote_settings", Context.MODE_PRIVATE)
    private val defaults = linkedMapOf(
        "↑" to "UP", "↓" to "DOWN", "←" to "LEFT", "→" to "RIGHT",
        "A" to "ENTER", "B" to "ESC", "X" to "BACKSPACE", "Y" to "SPACE",
        "LB" to "CTRL+Z", "RB" to "CTRL+C", "Start" to "WIN", "Select" to "TAB",
    )

    fun load(): Map<String, String> {
        val raw = prefs.getString("gamepad", null) ?: return defaults
        return try {
            val json = JSONObject(raw)
            defaults.keys.associateWith { json.optString(it, defaults[it]!!) }
        } catch (e: Exception) {
            defaults
        }
    }

    fun set(button: String, token: String) {
        val current = load().toMutableMap()
        current[button] = token
        val json = JSONObject()
        current.forEach { (key, value) -> json.put(key, value) }
        prefs.edit().putString("gamepad", json.toString()).apply()
    }
}

/** Привязка NFC-меток к сценариям (по ID метки). */
class NfcStore(context: Context) {
    private val prefs = context.getSharedPreferences("pc_remote_settings", Context.MODE_PRIVATE)

    fun list(): Map<String, String> {
        val raw = prefs.getString("nfc_bindings", null) ?: return emptyMap()
        return try {
            val json = JSONObject(raw)
            json.keys().asSequence().associateWith { json.optString(it) }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun bind(tagId: String, scenarioId: String) = save(list() + (tagId to scenarioId))

    fun unbind(tagId: String) = save(list() - tagId)

    private fun save(items: Map<String, String>) {
        val json = JSONObject()
        items.forEach { (key, value) -> json.put(key, value) }
        prefs.edit().putString("nfc_bindings", json.toString()).apply()
    }
}
