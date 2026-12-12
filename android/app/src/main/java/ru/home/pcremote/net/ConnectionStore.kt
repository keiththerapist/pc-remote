package ru.home.pcremote.net

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class SavedConnection(
    val id: String,
    val pcName: String,
    val host: String,
    val port: Int,
    val fingerprint: String,
    val token: String,
    val deviceId: String,
    val mac: String = "",
)

/** Хранит список компьютеров на телефоне. */
class ConnectionStore(context: Context) {
    private val prefs = context.getSharedPreferences("pc_remote", Context.MODE_PRIVATE)

    fun list(): List<SavedConnection> {
        val raw = prefs.getString("connections", null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                SavedConnection(
                    id = item.optString("id"),
                    pcName = item.optString("pc_name"),
                    host = item.optString("host"),
                    port = item.optInt("port", 8765),
                    fingerprint = item.optString("fingerprint"),
                    token = item.optString("token"),
                    deviceId = item.optString("device_id"),
                    mac = item.optString("mac"),
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(connection: SavedConnection) {
        val items = list()
            .filterNot { it.id == connection.id || (it.host == connection.host && it.port == connection.port) }
            .plus(connection)
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("pc_name", item.pcName)
                    .put("host", item.host)
                    .put("port", item.port)
                    .put("fingerprint", item.fingerprint)
                    .put("token", item.token)
                    .put("device_id", item.deviceId)
                    .put("mac", item.mac)
            )
        }
        prefs.edit().putString("connections", array.toString()).apply()
    }

    fun remove(id: String) {
        val array = JSONArray()
        list().filterNot { it.id == id }.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("pc_name", item.pcName)
                    .put("host", item.host)
                    .put("port", item.port)
                    .put("fingerprint", item.fingerprint)
                    .put("token", item.token)
                    .put("device_id", item.deviceId)
                    .put("mac", item.mac)
            )
        }
        prefs.edit().putString("connections", array.toString()).apply()
    }
}
