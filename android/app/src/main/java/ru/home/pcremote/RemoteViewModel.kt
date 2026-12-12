package ru.home.pcremote

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.net.Uri
import android.util.Base64
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import ru.home.pcremote.net.ConnectionStore
import ru.home.pcremote.net.FileClient
import ru.home.pcremote.net.FileTransfer
import ru.home.pcremote.net.RemoteClient
import ru.home.pcremote.net.SavedConnection
import ru.home.pcremote.net.WakeOnLan
import java.util.UUID

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ConnectionStore(app)
    private val settingsStore = SettingsStore(app)
    private val macroStore = MacroStore(app)
    private val scenarioStore = ScenarioStore(app)
    private val gamepadStore = GamepadStore(app)
    private val nfcStore = NfcStore(app)

    private val _connections = MutableStateFlow(store.list())
    val connections: StateFlow<List<SavedConnection>> = _connections

    private val _active = MutableStateFlow<SavedConnection?>(null)
    val active: StateFlow<SavedConnection?> = _active

    private val _state = MutableStateFlow(RemoteClient.State.DISCONNECTED)
    val state: StateFlow<RemoteClient.State> = _state

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _pcName = MutableStateFlow("")
    val pcName: StateFlow<String> = _pcName

    private val _settings = MutableStateFlow(settingsStore.load())
    val settings: StateFlow<AppSettings> = _settings

    private val _macros = MutableStateFlow(macroStore.list())
    val macros: StateFlow<List<Macro>> = _macros

    private val _scenarios = MutableStateFlow(scenarioStore.list())
    val scenarios: StateFlow<List<Macro>> = _scenarios

    private val _schedules = MutableStateFlow<List<ScheduleItem>>(emptyList())
    val schedules: StateFlow<List<ScheduleItem>> = _schedules

    private val _lastTagId = MutableStateFlow("")
    val lastTagId: StateFlow<String> = _lastTagId

    private val _nfcBindings = MutableStateFlow(nfcStore.list())
    val nfcBindings: StateFlow<Map<String, String>> = _nfcBindings

    private val _gamepadMapping = MutableStateFlow(gamepadStore.load())
    val gamepadMapping: StateFlow<Map<String, String>> = _gamepadMapping

    private val _mediaInfo = MutableStateFlow(MediaInfo())
    val mediaInfo: StateFlow<MediaInfo> = _mediaInfo

    private val _audioInfo = MutableStateFlow(AudioInfo())
    val audioInfo: StateFlow<AudioInfo> = _audioInfo

    private val _windows = MutableStateFlow<List<WindowInfo>>(emptyList())
    val windows: StateFlow<List<WindowInfo>> = _windows

    private val _processes = MutableStateFlow<List<ProcessInfo>>(emptyList())
    val processes: StateFlow<List<ProcessInfo>> = _processes

    private val _files = MutableStateFlow(FilesState())
    val files: StateFlow<FilesState> = _files

    private val _clipboard = MutableStateFlow(ClipboardState())
    val clipboard: StateFlow<ClipboardState> = _clipboard

    private val _transfer = MutableStateFlow<TransferState?>(null)
    val transfer: StateFlow<TransferState?> = _transfer

    private val _systemInfo = MutableStateFlow(SystemInfo())
    val systemInfo: StateFlow<SystemInfo> = _systemInfo

    private val _screen = MutableStateFlow(ScreenState())
    val screen: StateFlow<ScreenState> = _screen

    private val _audioPlaying = MutableStateFlow(false)
    val audioPlaying: StateFlow<Boolean> = _audioPlaying

    private var audioTrackJob: Job? = null
    private var audioQueue: Channel<ByteArray>? = null

    private val _micSending = MutableStateFlow(false)
    val micSending: StateFlow<Boolean> = _micSending
    private var micJob: Job? = null

    private var pending: SavedConnection? = null
    private var wantConnection = false
    private var reconnectJob: Job? = null

    private val client = RemoteClient(object : RemoteClient.Listener {
        override fun onState(state: RemoteClient.State) {
            _state.value = state
        }

        override fun onConnected(deviceName: String, pcName: String) {
            _error.value = null
            val name = pcName.ifBlank { _active.value?.pcName ?: "Компьютер" }
            _pcName.value = name
            val current = _active.value
            if (current != null && pcName.isNotBlank() && current.pcName != pcName) {
                val updated = current.copy(pcName = pcName)
                store.save(updated)
                _active.value = updated
                _connections.value = store.list()
            }
        }

        override fun onPaired(token: String, deviceId: String, pcName: String, fingerprint: String) {
            val base = pending ?: return
            val saved = base.copy(
                token = token,
                deviceId = deviceId,
                fingerprint = fingerprint.ifBlank { base.fingerprint },
                pcName = pcName.ifBlank { base.pcName },
            )
            store.save(saved)
            pending = null
            _active.value = saved
            _connections.value = store.list()
            _pcName.value = saved.pcName
        }

        override fun onError(message: String) {
            _error.value = message
        }

        override fun onConnectionLost() {
            scheduleReconnect()
        }

        override fun onServerEvent(data: JSONObject) {
            when (data.optString("type")) {
                "media.info" -> _mediaInfo.value = MediaInfo(
                    title = data.optString("title"),
                    artist = data.optString("artist"),
                    playing = data.optBoolean("playing"),
                    position = data.optInt("position"),
                    duration = data.optInt("duration"),
                    cover = data.optString("cover"),
                )

                "audio.info" -> {
                    val apps = mutableListOf<AudioApp>()
                    data.optJSONArray("apps")?.let { array ->
                        for (index in 0 until array.length()) {
                            val item = array.optJSONObject(index) ?: continue
                            apps.add(
                                AudioApp(
                                    id = item.optString("id"),
                                    name = item.optString("name"),
                                    volume = item.optInt("volume"),
                                    muted = item.optBoolean("muted"),
                                )
                            )
                        }
                    }
                    val devices = mutableListOf<AudioDevice>()
                    data.optJSONArray("devices")?.let { array ->
                        for (index in 0 until array.length()) {
                            val item = array.optJSONObject(index) ?: continue
                            devices.add(AudioDevice(item.optString("id"), item.optString("name")))
                        }
                    }
                    _audioInfo.value = AudioInfo(
                        master = data.optInt("master"),
                        muted = data.optBoolean("muted"),
                        micMuted = data.optBoolean("mic_muted"),
                        apps = apps,
                        devices = devices,
                        defaultDevice = data.optString("default"),
                    )
                }

                "programs.windows" -> {
                    val items = mutableListOf<WindowInfo>()
                    data.optJSONArray("windows")?.let { array ->
                        for (index in 0 until array.length()) {
                            val item = array.optJSONObject(index) ?: continue
                            items.add(
                                WindowInfo(
                                    hwnd = item.optLong("hwnd"),
                                    title = item.optString("title"),
                                    minimized = item.optBoolean("minimized"),
                                )
                            )
                        }
                    }
                    _windows.value = items
                }

                "programs.processes" -> {
                    val items = mutableListOf<ProcessInfo>()
                    data.optJSONArray("processes")?.let { array ->
                        for (index in 0 until array.length()) {
                            val item = array.optJSONObject(index) ?: continue
                            items.add(
                                ProcessInfo(
                                    pid = item.optInt("pid"),
                                    name = item.optString("name"),
                                    memory = item.optLong("memory"),
                                    cpu = item.optDouble("cpu"),
                                )
                            )
                        }
                    }
                    _processes.value = items
                }

                "files.roots" -> {
                    val roots = mutableListOf<FileRoot>()
                    data.optJSONArray("roots")?.let { array ->
                        for (index in 0 until array.length()) {
                            val item = array.optJSONObject(index) ?: continue
                            roots.add(FileRoot(item.optString("name"), item.optString("path")))
                        }
                    }
                    _files.value = _files.value.copy(roots = roots)
                }

                "files.list" -> {
                    val items = mutableListOf<FileEntry>()
                    data.optJSONArray("items")?.let { array ->
                        for (index in 0 until array.length()) {
                            val item = array.optJSONObject(index) ?: continue
                            items.add(
                                FileEntry(
                                    name = item.optString("name"),
                                    path = item.optString("path"),
                                    isDir = item.optBoolean("is_dir"),
                                    size = item.optLong("size"),
                                )
                            )
                        }
                    }
                    _files.value = _files.value.copy(
                        path = data.optString("path"),
                        parent = data.optString("parent"),
                        items = items,
                        searchQuery = "",
                        searchResults = emptyList(),
                    )
                }

                "files.search" -> {
                    val items = mutableListOf<FileEntry>()
                    data.optJSONArray("items")?.let { array ->
                        for (index in 0 until array.length()) {
                            val item = array.optJSONObject(index) ?: continue
                            items.add(
                                FileEntry(
                                    name = item.optString("name"),
                                    path = item.optString("path"),
                                    isDir = item.optBoolean("is_dir"),
                                    size = item.optLong("size"),
                                )
                            )
                        }
                    }
                    _files.value = _files.value.copy(searchResults = items)
                }

                "clipboard.get" -> {
                    val history = mutableListOf<ClipboardEntry>()
                    data.optJSONArray("history")?.let { array ->
                        for (index in 0 until array.length()) {
                            val item = array.optJSONObject(index) ?: continue
                            history.add(ClipboardEntry(item.optString("text"), item.optString("time")))
                        }
                    }
                    _clipboard.value = ClipboardState(data.optString("text"), history)
                }

                "system.info" -> {
                    val disks = mutableListOf<DiskInfo>()
                    data.optJSONArray("disks")?.let { array ->
                        for (index in 0 until array.length()) {
                            val item = array.optJSONObject(index) ?: continue
                            disks.add(
                                DiskInfo(
                                    name = item.optString("name"),
                                    total = item.optLong("total"),
                                    used = item.optLong("used"),
                                    percent = item.optDouble("percent").toFloat(),
                                )
                            )
                        }
                    }
                    val temps = mutableListOf<TemperatureInfo>()
                    data.optJSONArray("temps")?.let { array ->
                        for (index in 0 until array.length()) {
                            val item = array.optJSONObject(index) ?: continue
                            temps.add(TemperatureInfo(item.optString("name"), item.optDouble("value").toFloat()))
                        }
                    }
                    val macs = mutableListOf<MacInfo>()
                    data.optJSONArray("macs")?.let { array ->
                        for (index in 0 until array.length()) {
                            val item = array.optJSONObject(index) ?: continue
                            macs.add(MacInfo(item.optString("name"), item.optString("mac"), item.optString("ip")))
                        }
                    }
                    val battery = data.optJSONObject("battery")?.let {
                        BatteryInfo(it.optInt("percent"), it.optBoolean("plugged"))
                    }
                    _systemInfo.value = SystemInfo(
                        cpu = data.optDouble("cpu").toFloat(),
                        ramUsed = data.optLong("ram_used"),
                        ramTotal = data.optLong("ram_total"),
                        ramPercent = data.optDouble("ram_percent").toFloat(),
                        disks = disks,
                        netDown = data.optLong("net_down"),
                        netUp = data.optLong("net_up"),
                        temps = temps,
                        battery = battery,
                        timerAction = data.optString("timer_action"),
                        timerSeconds = data.optLong("timer_seconds"),
                        macs = macs,
                    )
                    rememberMac(macs)
                }

                "schedule.list" -> {
                    val items = mutableListOf<ScheduleItem>()
                    data.optJSONArray("items")?.let { array ->
                        for (index in 0 until array.length()) {
                            val item = array.optJSONObject(index) ?: continue
                            items.add(
                                ScheduleItem(
                                    id = item.optString("id"),
                                    name = item.optString("name"),
                                    time = item.optString("time"),
                                    days = item.optString("days"),
                                    script = item.optString("script"),
                                    enabled = item.optBoolean("enabled", true),
                                )
                            )
                        }
                    }
                    _schedules.value = items
                }

                "screen.info" -> {
                    val monitors = mutableListOf<MonitorInfo>()
                    data.optJSONArray("monitors")?.let { array ->
                        for (index in 0 until array.length()) {
                            val item = array.optJSONObject(index) ?: continue
                            monitors.add(
                                MonitorInfo(
                                    index = item.optInt("index"),
                                    width = item.optInt("width"),
                                    height = item.optInt("height"),
                                    primary = item.optBoolean("primary"),
                                )
                            )
                        }
                    }
                    _screen.value = _screen.value.copy(monitors = monitors)
                }

                "screen.frame" -> {
                    try {
                        val bytes = Base64.decode(data.optString("data"), Base64.DEFAULT)
                        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (bitmap != null) {
                            _screen.value = _screen.value.copy(
                                frame = bitmap.asImageBitmap(),
                                frameWidth = data.optInt("width"),
                                frameHeight = data.optInt("height"),
                                error = null,
                            )
                        }
                    } catch (e: Exception) {
                        _screen.value = _screen.value.copy(error = "Не удалось показать кадр")
                    }
                }

                "screen.error" -> _screen.value = _screen.value.copy(
                    error = data.optString("message"),
                    streaming = false,
                )

                "screen.screenshot" -> _screen.value = _screen.value.copy(
                    screenshotPath = data.optString("path"),
                )

                "screen.record" -> _screen.value = _screen.value.copy(
                    recordPath = data.optString("path"),
                )

                "screen.brightness" -> _screen.value = _screen.value.copy(
                    brightness = data.optInt("value"),
                )

                "audio.chunk" -> {
                    try {
                        audioQueue?.trySend(Base64.decode(data.optString("data"), Base64.DEFAULT))
                    } catch (e: Exception) {
                        // битый кусок пропускаем
                    }
                }

                "audio.error" -> {
                    _screen.value = _screen.value.copy(error = data.optString("message"))
                    stopAudioLocal()
                }
            }
        }
    })

    fun connect(connection: SavedConnection) {
        wantConnection = true
        reconnectJob?.cancel()
        _active.value = connection
        _pcName.value = connection.pcName
        _error.value = null
        client.connect(connection.host, connection.port, connection.fingerprint, connection.token, null)
    }

    fun pair(host: String, port: Int, code: String, fingerprint: String?, pcNameHint: String) {
        val cleanHost = host.trim()
        pending = SavedConnection(
            id = UUID.randomUUID().toString(),
            pcName = pcNameHint.ifBlank { cleanHost },
            host = cleanHost,
            port = port,
            fingerprint = fingerprint.orEmpty(),
            token = "",
            deviceId = "",
        )
        wantConnection = true
        reconnectJob?.cancel()
        _active.value = pending
        _error.value = null
        client.connect(cleanHost, port, fingerprint, null, code)
    }

    fun pairFromQr(contents: String) {
        try {
            val json = JSONObject(contents)
            pair(
                host = json.getString("ip"),
                port = json.optInt("port", 8765),
                code = json.getString("code"),
                fingerprint = json.optString("fp"),
                pcNameHint = json.optString("name"),
            )
        } catch (e: Exception) {
            _error.value = "Этот QR-код не от приложения PC Remote"
        }
    }

    fun disconnect() {
        wantConnection = false
        reconnectJob?.cancel()
        stopAudioLocal()
        stopMic()
        _screen.value = _screen.value.copy(streaming = false)
        client.disconnect()
        _state.value = RemoteClient.State.DISCONNECTED
    }

    fun forget(id: String) {
        if (_active.value?.id == id) disconnect()
        store.remove(id)
        _connections.value = store.list()
        if (_active.value?.id == id) _active.value = null
    }

    private fun scheduleReconnect() {
        if (!wantConnection) return
        val connection = _active.value ?: return
        if (connection.token.isBlank()) return // ещё не сопряжено: код вводится вручную
        reconnectJob?.cancel()
        reconnectJob = viewModelScope.launch {
            delay(3000)
            if (wantConnection) {
                _state.value = RemoteClient.State.CONNECTING
                client.connect(connection.host, connection.port, connection.fingerprint, connection.token, null)
            }
        }
    }

    fun clearError() {
        _error.value = null
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        settingsStore.save(updated)
    }

    fun saveMacro(macro: Macro) {
        macroStore.save(macro)
        _macros.value = macroStore.list()
    }

    fun deleteMacro(id: String) {
        macroStore.remove(id)
        _macros.value = macroStore.list()
    }

    fun runMacro(macro: Macro) {
        viewModelScope.launch {
            for (raw in macro.script.split(";")) {
                val step = raw.trim()
                if (step.isEmpty()) continue
                when {
                    step.startsWith("WAIT", ignoreCase = true) ->
                        delay(step.drop(4).trim().trimStart(':').trim().toLongOrNull() ?: 300)

                    step.startsWith("TEXT:", ignoreCase = true) -> text(step.substring(5))

                    step.startsWith("COMBO:", ignoreCase = true) ->
                        combo(step.substring(6).split("+").map { it.trim() }.filter { it.isNotEmpty() })

                    step.startsWith("MEDIA:", ignoreCase = true) ->
                        media(step.substring(6).trim().lowercase())

                    step.startsWith("POWER:", ignoreCase = true) ->
                        power(step.substring(6).trim().lowercase())

                    step.startsWith("LAUNCH:", ignoreCase = true) ->
                        launchProgram(step.substring(7).trim())

                    step.startsWith("VOLUME:", ignoreCase = true) ->
                        setVolume(step.substring(7).trim().toIntOrNull() ?: 50)

                    step.startsWith("MUTE:", ignoreCase = true) ->
                        setMute(step.substring(5).trim().lowercase() in listOf("on", "1", "true", "вкл"))

                    else -> special(step.uppercase())
                }
            }
        }
    }

    override fun onCleared() {
        wantConnection = false
        stopAudioLocal()
        client.disconnect()
        super.onCleared()
    }

    fun move(dx: Float, dy: Float) = client.move(dx.toInt(), dy.toInt())
    fun leftClick() = client.click("left")
    fun rightClick() = client.click("right")
    fun click(button: String) = client.click(button)
    fun mouseDown(button: String) = client.buttonDown(button)
    fun mouseUp(button: String) = client.buttonUp(button)
    fun combo(keys: List<String>) = client.combo(keys)
    fun scroll(dy: Float) = client.scroll(dy.toInt())

    fun requestMediaInfo() = client.requestMediaInfo()

    fun mediaAction(action: String, position: Int? = null) = client.mediaAction(action, position)

    fun requestAudioInfo() = client.requestAudioInfo()

    fun setVolume(level: Int, appId: String? = null) {
        client.setVolume(level, appId)
        val current = _audioInfo.value
        _audioInfo.value = if (appId == null) {
            current.copy(master = level)
        } else {
            current.copy(apps = current.apps.map { if (it.id == appId) it.copy(volume = level) else it })
        }
    }

    fun setMute(mute: Boolean, appId: String? = null) {
        client.setMute(mute, appId)
        val current = _audioInfo.value
        _audioInfo.value = if (appId == null) {
            current.copy(muted = mute)
        } else {
            current.copy(apps = current.apps.map { if (it.id == appId) it.copy(muted = mute) else it })
        }
    }

    fun setMicMute(mute: Boolean) {
        client.setMicMute(mute)
        _audioInfo.value = _audioInfo.value.copy(micMuted = mute)
    }

    fun setOutputDevice(id: String) {
        client.setOutputDevice(id)
        _audioInfo.value = _audioInfo.value.copy(defaultDevice = id)
    }

    fun requestWindows() = client.requestWindows()

    fun requestProcesses() = client.requestProcesses()

    fun launchProgram(target: String) = client.launchProgram(target)

    fun windowAction(hwnd: Long, action: String) {
        client.windowAction(hwnd, action)
        viewModelScope.launch {
            delay(400)
            client.requestWindows()
        }
    }

    fun killProcess(pid: Int) {
        client.killProcess(pid)
        viewModelScope.launch {
            delay(500)
            client.requestProcesses()
        }
    }

    fun requestRoots() = client.requestRoots()

    fun listFiles(path: String) = client.listFiles(path)

    fun searchFiles(query: String, path: String) {
        if (query.isBlank()) return
        _files.value = _files.value.copy(searchQuery = query)
        client.searchFiles(query, path)
    }

    fun clearSearch() {
        _files.value = _files.value.copy(searchQuery = "", searchResults = emptyList())
    }

    fun requestClipboard() = client.requestClipboard()

    fun setClipboardOnPc(text: String) = client.setClipboard(text)

    fun clearClipboardHistory() = client.clearClipboard()

    fun printFile(path: String) = client.printFile(path)

    fun requestSystemInfo() = client.requestSystemInfo()

    fun setTimer(action: String, seconds: Int) = client.setTimer(action, seconds)

    fun cancelTimer() = client.cancelTimer()

    fun wake(connection: SavedConnection) {
        val settings = _settings.value
        val wakeTv = settings.tvWakeEnabled && settings.tvMac.isNotBlank()
        if (connection.mac.isBlank() && !wakeTv) {
            _error.value = "MAC-адрес ещё неизвестен: подключитесь к этому ПК хотя бы один раз"
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            if (wakeTv) WakeOnLan.send(settings.tvMac)
            if (connection.mac.isNotBlank()) WakeOnLan.send(connection.mac)
        }
    }

    fun saveScenario(macro: Macro) {
        scenarioStore.save(macro)
        _scenarios.value = scenarioStore.list()
    }

    fun deleteScenario(id: String) {
        scenarioStore.remove(id)
        _scenarios.value = scenarioStore.list()
    }

    fun runScenario(macro: Macro) = runMacro(macro)

    fun requestSchedules() = client.requestSchedules()

    fun saveSchedule(item: ScheduleItem) = client.saveSchedule(item)

    fun deleteSchedule(id: String) = client.deleteSchedule(id)

    /** NFC-метка: если привязана - выполняем сценарий, иначе запоминаем для привязки. */
    fun onTagRead(tagId: String) {
        val scenario = _scenarios.value.firstOrNull { it.id == _nfcBindings.value[tagId] }
        if (scenario != null) {
            runScenario(scenario)
        } else {
            _lastTagId.value = tagId
        }
    }

    fun bindTag(tagId: String, scenarioId: String) {
        nfcStore.bind(tagId, scenarioId)
        _nfcBindings.value = nfcStore.list()
    }

    fun unbindTag(tagId: String) {
        nfcStore.unbind(tagId)
        _nfcBindings.value = nfcStore.list()
    }

    fun setGamepadMapping(button: String, token: String) {
        gamepadStore.set(button, token)
        _gamepadMapping.value = gamepadStore.load()
    }

    /** Одна клавиша, сочетание "CTRL+C" или спецклавиша "ENTER". */
    fun sendToken(token: String) {
        val value = token.trim()
        if (value.isEmpty()) return
        when {
            value.contains("+") -> combo(value.split("+").map { it.trim() }.filter { it.isNotEmpty() })
            value.length == 1 -> text(value)
            else -> special(value.uppercase())
        }
    }

    fun screenInfo() = client.screenInfo()

    fun exportSettings(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val data = BackupManager.export(getApplication()).toString(2)
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use {
                    it.write(data.toByteArray(Charsets.UTF_8))
                }
            } catch (e: Exception) {
                _error.value = "Не удалось сохранить копию: ${e.message}"
            }
        }
    }

    fun importSettings(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val text = getApplication<Application>().contentResolver.openInputStream(uri)
                    ?.bufferedReader()?.use { it.readText() } ?: return@launch
                if (BackupManager.import(getApplication(), JSONObject(text))) {
                    _settings.value = settingsStore.load()
                    _macros.value = macroStore.list()
                    _scenarios.value = scenarioStore.list()
                    _gamepadMapping.value = gamepadStore.load()
                    _nfcBindings.value = nfcStore.list()
                } else {
                    _error.value = "Файл копии повреждён"
                }
            } catch (e: Exception) {
                _error.value = "Не удалось прочитать копию: ${e.message}"
            }
        }
    }

    fun screenStart(monitor: Int, quality: Int, scale: Float) {
        _screen.value = _screen.value.copy(
            streaming = true,
            currentMonitor = monitor,
            quality = quality,
            scale = scale,
            error = null,
        )
        client.screenStart(monitor, quality, scale)
    }

    fun screenStop() {
        client.screenStop()
        _screen.value = _screen.value.copy(streaming = false)
    }

    fun screenMove(x: Float, y: Float) = client.screenMove(x, y, _screen.value.currentMonitor)

    fun screenClick(x: Float, y: Float, button: String = "left") =
        client.screenClick(x, y, _screen.value.currentMonitor, button)

    fun screenScreenshot() = client.screenScreenshot(_screen.value.currentMonitor)

    fun screenRecord(seconds: Int) = client.screenRecord(seconds, _screen.value.currentMonitor)

    fun screenBrightness(value: Int) = client.screenBrightness(value)

    fun startPcAudio() {
        if (audioTrackJob != null) return
        val queue = Channel<ByteArray>(capacity = 30)
        audioQueue = queue
        _audioPlaying.value = true
        client.startAudio()
        audioTrackJob = viewModelScope.launch(Dispatchers.IO) {
            var track: AudioTrack? = null
            try {
                for (chunk in queue) {
                    val player = track ?: createAudioTrack().also {
                        track = it
                        it.play()
                    }
                    player.write(chunk, 0, chunk.size)
                }
            } finally {
                track?.release()
            }
        }
    }

    fun stopPcAudio() {
        client.stopAudio()
        stopAudioLocal()
    }

    private fun stopAudioLocal() {
        _audioPlaying.value = false
        audioTrackJob?.cancel()
        audioTrackJob = null
        audioQueue?.close()
        audioQueue = null
    }

    private fun createAudioTrack(): AudioTrack {
        val minBuffer = AudioTrack.getMinBufferSize(
            22050,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(22050)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuffer * 2, 8192))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    /** Начать передачу микрофона телефона на ПК. Нужно разрешение RECORD_AUDIO. */
    fun startMic(): Boolean {
        val context = getApplication<Application>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            _error.value = "Нужно разрешение на микрофон"
            return false
        }
        if (micJob != null) return true
        client.startMic()
        _micSending.value = true
        micJob = viewModelScope.launch(Dispatchers.IO) {
            val minBuffer = AudioRecord.getMinBufferSize(
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, 4096),
            )
            try {
                recorder.startRecording()
                val buffer = ByteArray(3200)
                while (isActive) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        val encoded = Base64.encodeToString(buffer.copyOf(read), Base64.NO_WRAP)
                        client.micChunk(encoded)
                    }
                }
            } finally {
                try {
                    recorder.stop()
                } catch (e: Exception) {
                    // запись уже остановлена
                }
                recorder.release()
            }
        }
        return true
    }

    fun stopMic() {
        client.stopMic()
        _micSending.value = false
        micJob?.cancel()
        micJob = null
    }

    /** Запоминает MAC-адрес компьютера для Wake-on-LAN. */
    private fun rememberMac(macs: List<MacInfo>) {
        val current = _active.value ?: return
        if (current.mac.isNotBlank() || macs.isEmpty()) return
        val match = macs.firstOrNull { it.ip == current.host } ?: macs.firstOrNull() ?: return
        val updated = current.copy(mac = match.mac)
        store.save(updated)
        _active.value = updated
        _connections.value = store.list()
    }

    fun clearTransfer() {
        _transfer.value = null
    }

    fun uploadFile(uri: Uri, serverDir: String) {
        if (serverDir.isBlank()) return
        val connection = _active.value ?: return
        val running = _transfer.value
        if (running != null && !running.done && running.error == null) return
        val fileClient = FileClient(connection.host, connection.port, connection.fingerprint, connection.token)
        val transfer = FileTransfer(getApplication(), fileClient)
        viewModelScope.launch(Dispatchers.IO) {
            _transfer.value = TransferState("файл", "upload", 0, 0)
            try {
                val saved = transfer.upload(uri, serverDir) { name, done, total ->
                    _transfer.value = TransferState(name, "upload", done, total)
                }
                _transfer.value = TransferState(
                    saved.substringAfterLast('\\'),
                    "upload",
                    1,
                    1,
                    done = true,
                )
                client.listFiles(serverDir)
            } catch (e: Exception) {
                _transfer.value = _transfer.value?.copy(error = e.message ?: "Ошибка передачи")
            }
        }
    }

    fun downloadFile(entry: FileEntry) {
        val connection = _active.value ?: return
        val running = _transfer.value
        if (running != null && !running.done && running.error == null) return
        val fileClient = FileClient(connection.host, connection.port, connection.fingerprint, connection.token)
        val transfer = FileTransfer(getApplication(), fileClient)
        viewModelScope.launch(Dispatchers.IO) {
            _transfer.value = TransferState(entry.name, "download", 0, entry.size)
            try {
                val location = transfer.download(entry.path, entry.name) { done, total ->
                    _transfer.value = TransferState(entry.name, "download", done, total)
                }
                _transfer.value = TransferState(
                    entry.name,
                    "download",
                    entry.size,
                    entry.size,
                    done = true,
                    location = location,
                )
            } catch (e: Exception) {
                _transfer.value = _transfer.value?.copy(error = e.message ?: "Ошибка передачи")
            }
        }
    }
    fun text(value: String) = client.text(value)
    fun special(key: String) = client.special(key)
    fun media(action: String) = client.media(action)
    fun power(action: String) = client.power(action)
}
