package ru.home.pcremote.net

import android.os.Build
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import ru.home.pcremote.ScheduleItem
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * РЎРѕРµРґРёРЅРµРЅРёРµ СЃ СЃРµСЂРІРµСЂРѕРј РЅР° РџРљ: WebSocket РїРѕРІРµСЂС… TLS.
 * РЎРµСЂС‚РёС„РёРєР°С‚ СЃРµСЂРІРµСЂР° РїСЂРѕРІРµСЂСЏРµС‚СЃСЏ РїРѕ РѕС‚РїРµС‡Р°С‚РєСѓ РёР· QR-РєРѕРґР° (Р·Р°С‰РёС‚Р° РѕС‚ РїРѕРґРјРµРЅС‹).
 */
class RemoteClient(private val listener: Listener) {

    interface Listener {
        fun onState(state: State)
        fun onConnected(deviceName: String, pcName: String)
        fun onPaired(token: String, deviceId: String, pcName: String, fingerprint: String)
        fun onError(message: String)
        fun onConnectionLost()
        fun onServerEvent(data: JSONObject)
    }

    enum class State { DISCONNECTED, CONNECTING, CONNECTED }

    private var webSocket: WebSocket? = null
    private var httpClient: OkHttpClient? = null
    private var fatalError = false

    fun connect(host: String, port: Int, fingerprint: String?, token: String?, pairCode: String?) {
        disconnect()
        fatalError = false
        listener.onState(State.CONNECTING)
        try {
            val trust = PinnedTrustManager(fingerprint)
            val sslContext = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<TrustManager>(trust), SecureRandom())
            }
            val client = OkHttpClient.Builder()
                .sslSocketFactory(sslContext.socketFactory, trust)
                // РРјСЏ С…РѕСЃС‚Р° РЅРµ РїСЂРѕРІРµСЂСЏРµРј: СЃРµСЂС‚РёС„РёРєР°С‚ СЃР°РјРѕРїРѕРґРїРёСЃР°РЅРЅС‹Р№, Р·Р°С‚Рѕ РїСЂРѕРІРµСЂСЏРµРј РѕС‚РїРµС‡Р°С‚РѕРє.
                .hostnameVerifier { _, _ -> true }
                .pingInterval(15, TimeUnit.SECONDS)
                .connectTimeout(10, TimeUnit.SECONDS)
                .build()
            httpClient = client

            val request = Request.Builder().url("wss://$host:$port/ws").build()
            webSocket = client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(ws: WebSocket, response: Response) {
                    val hello = if (token != null) {
                        JSONObject().put("type", "auth").put("token", token)
                    } else {
                        JSONObject()
                            .put("type", "pair")
                            .put("code", pairCode ?: "")
                            .put("device_name", Build.MODEL)
                    }
                    ws.send(hello.toString())
                }

                override fun onMessage(ws: WebSocket, text: String) {
                    try {
                        val message = JSONObject(text)
                        when (message.optString("type")) {
                            "auth_ok" -> {
                                listener.onConnected(
                                    message.optString("name", "РўРµР»РµС„РѕРЅ"),
                                    message.optString("pc_name", ""),
                                )
                                listener.onState(State.CONNECTED)
                            }
                            "paired" -> {
                                listener.onPaired(
                                    message.getString("token"),
                                    message.getString("device_id"),
                                    message.optString("pc_name", ""),
                                    trust.seenFingerprint,
                                )
                                listener.onState(State.CONNECTED)
                            }
                            "pair_failed" -> {
                                listener.onError(message.optString("reason", "РќРµРІРµСЂРЅС‹Р№ РєРѕРґ СЃРѕРїСЂСЏР¶РµРЅРёСЏ"))
                                ws.close(1000, null)
                            }
                            "auth_failed" -> {
                                listener.onError("РљРѕРјРїСЊСЋС‚РµСЂ РЅРµ СѓР·РЅР°Р» СЌС‚Рѕ СѓСЃС‚СЂРѕР№СЃС‚РІРѕ. РџРѕРґРєР»СЋС‡РёС‚РµСЃСЊ Р·Р°РЅРѕРІРѕ РїРѕ QR-РєРѕРґСѓ.")
                                ws.close(1000, null)
                            }
                            "error" -> listener.onError(message.optString("message", "РћС€РёР±РєР° РєРѕРјР°РЅРґС‹"))
                            else -> listener.onServerEvent(message)
                        }
                    } catch (e: Exception) {
                        listener.onError("РќРµРїРѕРЅСЏС‚РЅС‹Р№ РѕС‚РІРµС‚ СЃРµСЂРІРµСЂР°")
                    }
                }

                override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                    if (isCertificateError(t)) fatalError = true
                    listener.onError(friendlyError(t))
                    listener.onState(State.DISCONNECTED)
                    if (!fatalError) listener.onConnectionLost()
                }

                override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                    listener.onState(State.DISCONNECTED)
                }
            })
        } catch (e: Exception) {
            listener.onError("РћС€РёР±РєР° РїРѕРґРєР»СЋС‡РµРЅРёСЏ: ${e.message}")
            listener.onState(State.DISCONNECTED)
        }
    }

    private fun isCertificateError(t: Throwable): Boolean {
        var current: Throwable? = t
        while (current != null) {
            if (current is CertificateException) return true
            current = current.cause
        }
        return false
    }

    private fun friendlyError(t: Throwable): String = when (t) {
        is CertificateException -> t.message ?: "РЎРµСЂС‚РёС„РёРєР°С‚ СЃРµСЂРІРµСЂР° РЅРµ РїРѕРґС…РѕРґРёС‚"
        is SocketTimeoutException -> "РљРѕРјРїСЊСЋС‚РµСЂ РЅРµ РѕС‚РІРµС‡Р°РµС‚. РџСЂРѕРІРµСЂСЊС‚Рµ, С‡С‚Рѕ СЃРµСЂРІРµСЂ Р·Р°РїСѓС‰РµРЅ Рё С‚РµР»РµС„РѕРЅ РІ С‚РѕР№ Р¶Рµ Wi-Fi СЃРµС‚Рё."
        is ConnectException -> "РќРµ СѓРґР°Р»РѕСЃСЊ РїРѕРґРєР»СЋС‡РёС‚СЊСЃСЏ. РџСЂРѕРІРµСЂСЊС‚Рµ IP-Р°РґСЂРµСЃ Рё Р±СЂР°РЅРґРјР°СѓСЌСЂ Windows."
        is UnknownHostException -> "РќРµРІРµСЂРЅС‹Р№ Р°РґСЂРµСЃ РєРѕРјРїСЊСЋС‚РµСЂР°."
        else -> "РћС€РёР±РєР° СЃРѕРµРґРёРЅРµРЅРёСЏ: ${t.message ?: t.javaClass.simpleName}"
    }

    fun send(message: JSONObject): Boolean = webSocket?.send(message.toString()) == true

    fun move(dx: Int, dy: Int) {
        if (dx != 0 || dy != 0) {
            send(JSONObject().put("type", "mouse.move").put("dx", dx).put("dy", dy))
        }
    }

    fun click(button: String) = send(JSONObject().put("type", "mouse.click").put("button", button))

    fun buttonDown(button: String) = send(JSONObject().put("type", "mouse.down").put("button", button))

    fun buttonUp(button: String) = send(JSONObject().put("type", "mouse.up").put("button", button))

    fun combo(keys: List<String>) = send(JSONObject().put("type", "key.combo").put("keys", JSONArray(keys)))

    fun requestMediaInfo() = send(JSONObject().put("type", "media.info"))

    fun mediaAction(action: String, position: Int? = null) {
        val message = JSONObject().put("type", "media.action").put("action", action)
        if (position != null) message.put("position", position)
        send(message)
    }

    fun requestAudioInfo() = send(JSONObject().put("type", "audio.info"))

    fun setVolume(level: Int, appId: String? = null) {
        val message = JSONObject().put("type", "audio.volume").put("level", level)
        if (appId != null) message.put("app", appId)
        send(message)
    }

    fun setMute(mute: Boolean, appId: String? = null) {
        val message = JSONObject().put("type", "audio.mute").put("mute", mute)
        if (appId != null) message.put("app", appId)
        send(message)
    }

    fun setMicMute(mute: Boolean) = send(JSONObject().put("type", "audio.mic").put("mute", mute))

    fun setOutputDevice(id: String) = send(JSONObject().put("type", "audio.device").put("id", id))

    fun requestWindows() = send(JSONObject().put("type", "programs.windows"))

    fun requestProcesses() = send(JSONObject().put("type", "programs.processes"))

    fun launchProgram(target: String) = send(JSONObject().put("type", "programs.launch").put("target", target))

    fun windowAction(hwnd: Long, action: String) =
        send(JSONObject().put("type", "window.action").put("hwnd", hwnd).put("action", action))

    fun killProcess(pid: Int) = send(JSONObject().put("type", "process.kill").put("pid", pid))

    fun requestRoots() = send(JSONObject().put("type", "files.roots"))

    fun listFiles(path: String) = send(JSONObject().put("type", "files.list").put("path", path))

    fun searchFiles(query: String, path: String) =
        send(JSONObject().put("type", "files.search").put("query", query).put("path", path))

    fun requestClipboard() = send(JSONObject().put("type", "clipboard.get"))

    fun setClipboard(text: String) = send(JSONObject().put("type", "clipboard.set").put("text", text))

    fun clearClipboard() = send(JSONObject().put("type", "clipboard.clear"))

    fun printFile(path: String) = send(JSONObject().put("type", "file.print").put("path", path))

    fun requestSystemInfo() = send(JSONObject().put("type", "system.info"))

    fun setTimer(action: String, seconds: Int) =
        send(JSONObject().put("type", "system.timer").put("action", action).put("seconds", seconds))

    fun cancelTimer() = send(JSONObject().put("type", "system.timer_cancel"))

    fun requestSchedules() = send(JSONObject().put("type", "schedule.list"))

    fun saveSchedule(item: ScheduleItem) {
        val json = JSONObject()
            .put("id", item.id)
            .put("name", item.name)
            .put("time", item.time)
            .put("days", item.days)
            .put("script", item.script)
            .put("enabled", item.enabled)
        send(JSONObject().put("type", "schedule.save").put("item", json))
    }

    fun deleteSchedule(id: String) = send(JSONObject().put("type", "schedule.delete").put("id", id))

    fun screenInfo() = send(JSONObject().put("type", "screen.info"))

    fun screenStart(monitor: Int, quality: Int, scale: Float) =
        send(
            JSONObject()
                .put("type", "screen.start")
                .put("monitor", monitor)
                .put("quality", quality)
                .put("scale", scale)
        )

    fun screenStop() = send(JSONObject().put("type", "screen.stop"))

    fun screenMove(x: Float, y: Float, monitor: Int) =
        send(JSONObject().put("type", "screen.move").put("x", x).put("y", y).put("monitor", monitor))

    fun screenClick(x: Float, y: Float, monitor: Int, button: String) =
        send(
            JSONObject()
                .put("type", "screen.click")
                .put("x", x)
                .put("y", y)
                .put("monitor", monitor)
                .put("button", button)
        )

    fun screenScreenshot(monitor: Int) =
        send(JSONObject().put("type", "screen.screenshot").put("monitor", monitor))

    fun screenRecord(seconds: Int, monitor: Int) =
        send(JSONObject().put("type", "screen.record").put("seconds", seconds).put("monitor", monitor))

    fun screenBrightness(value: Int) =
        send(JSONObject().put("type", "screen.brightness").put("value", value))

    fun startAudio() = send(JSONObject().put("type", "audio.start"))

    fun stopAudio() = send(JSONObject().put("type", "audio.stop"))

    fun startMic() = send(JSONObject().put("type", "mic.start"))

    fun micChunk(data: String) = send(JSONObject().put("type", "mic.chunk").put("data", data))

    fun stopMic() = send(JSONObject().put("type", "mic.stop"))

    fun scroll(dy: Int) = send(JSONObject().put("type", "mouse.scroll").put("dy", dy))

    fun text(value: String) = send(JSONObject().put("type", "key.text").put("text", value))

    fun special(key: String) = send(JSONObject().put("type", "key.special").put("key", key))

    fun media(action: String) = send(JSONObject().put("type", "media").put("action", action))

    fun power(action: String) = send(JSONObject().put("type", "power").put("action", action))

    fun disconnect() {
        webSocket?.close(1000, null)
        webSocket = null
        httpClient?.dispatcher?.executorService?.shutdown()
        httpClient = null
    }
}

