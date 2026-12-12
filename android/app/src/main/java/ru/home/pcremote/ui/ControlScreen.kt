package ru.home.pcremote.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.home.pcremote.RemoteViewModel
import ru.home.pcremote.net.RemoteClient

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ControlScreen(vm: RemoteViewModel) {
    val pcName by vm.pcName.collectAsState()
    val state by vm.state.collectAsState()
    val settings by vm.settings.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(settings.startTab.coerceIn(0, 4)) }
    var powerToConfirm by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showFiles by remember { mutableStateOf(false) }
    var showAutomation by remember { mutableStateOf(false) }
    var showScreen by remember { mutableStateOf(false) }

    if (showFiles) {
        FilesScreen(vm, onBack = { showFiles = false })
        return
    }
    if (showAutomation) {
        AutomationScreen(vm, onBack = { showAutomation = false })
        return
    }
    if (showScreen) {
        ScreenScreen(vm, onBack = { showScreen = false })
        return
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("PC Remote", style = MaterialTheme.typography.titleLarge)
                        Text(
                            if (state == RemoteClient.State.CONNECTED) pcName.ifBlank { "Подключено" } else "Нет связи",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state == RemoteClient.State.CONNECTED) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showScreen = true }) {
                        Icon(Icons.Default.Computer, contentDescription = "Экран компьютера")
                    }
                    IconButton(onClick = { showFiles = true }) {
                        Icon(Icons.Default.Folder, contentDescription = "Файлы и буфер обмена")
                    }
                    IconButton(onClick = { showAutomation = true }) {
                        Icon(Icons.Default.Bolt, contentDescription = "Автоматизация")
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Настройки")
                    }
                    IconButton(onClick = vm::disconnect) {
                        Icon(Icons.Default.LinkOff, contentDescription = "Отключиться")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                val tabs = listOf(
                    "Тачпад" to Icons.Default.TouchApp,
                    "Клавиатура" to Icons.Default.Keyboard,
                    "Медиа" to Icons.Default.MusicNote,
                    "Программы" to Icons.Default.Apps,
                    "Питание" to Icons.Default.PowerSettingsNew,
                )
                tabs.forEachIndexed { index, (label, icon) ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            when (tab) {
                0 -> TouchpadPanel(vm)
                1 -> RemoteKeyboardPanel(vm)
                2 -> MediaPanel(vm)
                3 -> ProgramsPanel(vm)
                4 -> PowerPanel(vm = vm, onPower = { powerToConfirm = it })
            }
        }
    }

    if (showSettings) {
        ModalBottomSheet(onDismissRequest = { showSettings = false }) {
            SettingsContent(vm)
        }
    }

    powerToConfirm?.let { action ->
        AlertDialog(
            onDismissRequest = { powerToConfirm = null },
            title = { Text(powerTitle(action)) },
            text = { Text("Компьютер выполнит команду сразу. Точно продолжить?") },
            confirmButton = {
                TextButton(onClick = {
                    vm.power(action)
                    powerToConfirm = null
                }) { Text("Да, выполнить") }
            },
            dismissButton = {
                TextButton(onClick = { powerToConfirm = null }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun SettingsContent(vm: RemoteViewModel) {
    val settings by vm.settings.collectAsState()
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let { vm.exportSettings(it) } }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { vm.importSettings(it) } }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Настройки", style = MaterialTheme.typography.headlineSmall)
        SettingSlider(
            title = "Чувствительность тачпада",
            value = settings.sensitivity,
            range = 0.5f..3f,
        ) { value -> vm.updateSettings { it.copy(sensitivity = value) } }
        SettingSlider(
            title = "Чувствительность наклона",
            value = settings.tiltSensitivity,
            range = 0.5f..3f,
        ) { value -> vm.updateSettings { it.copy(tiltSensitivity = value) } }
        SettingSwitch(
            title = "Режим для левши",
            subtitle = "Поменять местами ЛКМ и ПКМ",
            checked = settings.leftHanded,
        ) { checked -> vm.updateSettings { it.copy(leftHanded = checked) } }
        SettingSwitch(
            title = "Вибрация",
            subtitle = "Отклик при нажатиях на тачпад",
            checked = settings.vibration,
        ) { checked -> vm.updateSettings { it.copy(vibration = checked) } }
        SettingSwitch(
            title = "Кнопки громкости",
            subtitle = "Громкость+ и громкость- прокручивают страницу",
            checked = settings.volumeButtons,
        ) { checked -> vm.updateSettings { it.copy(volumeButtons = checked) } }
        SettingSwitch(
            title = "Управление наклоном",
            subtitle = "Двигать курсор наклоном телефона",
            checked = settings.tiltEnabled,
        ) { checked -> vm.updateSettings { it.copy(tiltEnabled = checked) } }

        SettingSwitch(
            title = "Фото на фоне",
            subtitle = "Ваша картинка за экранами приложения",
            checked = settings.photoBackground,
        ) { checked -> vm.updateSettings { it.copy(photoBackground = checked) } }

        Text("Телевизор Philips", style = MaterialTheme.typography.titleMedium)
        SettingSwitch(
            title = "Включать телевизор вместе с ПК",
            subtitle = "Кнопка «Разбудить ПК» отправит сигнал и телевизору",
            checked = settings.tvWakeEnabled,
        ) { checked -> vm.updateSettings { it.copy(tvWakeEnabled = checked) } }
        OutlinedTextField(
            value = settings.tvMac,
            onValueChange = { value -> vm.updateSettings { it.copy(tvMac = value) } },
            label = { Text("MAC-адрес телевизора") },
            placeholder = { Text("например, B8:AB:62:9B:06:69") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "MAC указан в настройках телевизора (Сеть → Wi-Fi или Ethernet). " +
                "На телевизоре включите «Включение по сети» (Wake on LAN).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text("Тема", style = MaterialTheme.typography.titleMedium)
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                "dark" to "Тёмная",
                "light" to "Светлая",
                "system" to "Как в системе",
            ).forEach { (value, label) ->
                FilterChip(
                    selected = settings.theme == value,
                    onClick = { vm.updateSettings { it.copy(theme = value) } },
                    label = { Text(label) },
                )
            }
        }

        Text("Стартовая вкладка", style = MaterialTheme.typography.titleMedium)
        Text(
            "С какой вкладки открывается пульт (при следующем открытии).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("Тачпад", "Клавиатура", "Медиа", "Программы", "Питание").forEachIndexed { index, label ->
                FilterChip(
                    selected = settings.startTab == index,
                    onClick = { vm.updateSettings { it.copy(startTab = index) } },
                    label = { Text(label) },
                )
            }
        }

        Text("Резервная копия", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { exportLauncher.launch("pc-remote-settings.json") },
                modifier = Modifier.weight(1f),
            ) { Text("Экспорт") }
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("application/json")) },
                modifier = Modifier.weight(1f),
            ) { Text("Импорт") }
        }
        Text(
            "Сохраняются настройки, макросы, сценарии, геймпад и NFC. Подключения и пароли в копию не входят.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingSlider(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("%.1f".format(value), color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun powerTitle(action: String): String = when (action) {
    "lock" -> "Заблокировать компьютер?"
    "sleep" -> "Перевести компьютер в сон?"
    "reboot" -> "Перезагрузить компьютер?"
    "shutdown" -> "Выключить компьютер?"
    else -> "Выполнить команду?"
}
