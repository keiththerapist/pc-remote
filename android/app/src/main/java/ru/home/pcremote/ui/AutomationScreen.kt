package ru.home.pcremote.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.home.pcremote.Macro
import ru.home.pcremote.RemoteViewModel
import ru.home.pcremote.ScheduleItem
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomationScreen(vm: RemoteViewModel, onBack: () -> Unit) {
    val scenarios by vm.scenarios.collectAsState()
    val schedules by vm.schedules.collectAsState()
    val bindings by vm.nfcBindings.collectAsState()
    val lastTag by vm.lastTagId.collectAsState()

    var mode by rememberSaveable { mutableStateOf<String?>(null) }
    var editingScenario by remember { mutableStateOf<Macro?>(null) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var bindScenario by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { vm.requestSchedules() }

    if (mode != null) {
        ModeScreen(mode!!, vm) { mode = null }
        return
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("Автоматизация") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Назад")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Сценарии", style = MaterialTheme.typography.titleMedium)
            Text(
                "Готовые наборы действий. Их можно менять и запускать одной кнопкой.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            scenarios.forEach { scenario ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(scenario.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                scenario.script,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { vm.runScenario(scenario) }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Выполнить")
                        }
                        IconButton(onClick = { editingScenario = scenario }) {
                            Icon(Icons.Default.Edit, contentDescription = "Изменить")
                        }
                        IconButton(onClick = { vm.deleteScenario(scenario.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Удалить")
                        }
                    }
                }
            }
            TextButton(onClick = { editingScenario = Macro(UUID.randomUUID().toString(), "", "") }) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text("Новый сценарий")
            }

            Text("Расписание", style = MaterialTheme.typography.titleMedium)
            Text(
                "Сценарий выполнится на компьютере в заданное время, даже если приложение закрыто.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (schedules.isEmpty()) {
                Text(
                    "Пока ничего не запланировано.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            schedules.forEach { item ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${item.time} • ${item.name}", style = MaterialTheme.typography.titleSmall)
                            Text(
                                daysLabel(item.days) + " • " + item.script,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { vm.deleteSchedule(item.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Удалить")
                        }
                    }
                }
            }
            TextButton(onClick = { showScheduleDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text("Добавить расписание")
            }

            Text("NFC-метки", style = MaterialTheme.typography.titleMedium)
            Text(
                "Приложите NFC-метку к телефону при открытом приложении. Привязанная метка запускает сценарий.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (lastTag.isNotBlank()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Последняя метка: $lastTag",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            scenarios.forEach { scenario ->
                                FilterChip(
                                    selected = bindScenario == scenario.id,
                                    onClick = { bindScenario = scenario.id },
                                    label = { Text(scenario.name) },
                                )
                            }
                        }
                        TextButton(
                            onClick = {
                                if (bindScenario.isNotBlank()) {
                                    vm.bindTag(lastTag, bindScenario)
                                    bindScenario = ""
                                }
                            },
                            enabled = bindScenario.isNotBlank(),
                        ) { Text("Привязать метку к сценарию") }
                    }
                }
            }
            bindings.forEach { (tag, scenarioId) ->
                val name = scenarios.firstOrNull { it.id == scenarioId }?.name ?: scenarioId
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            tag,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { vm.unbindTag(tag) }) { Text("Отвязать") }
                }
            }

            Text("Плитки и виджет", style = MaterialTheme.typography.titleMedium)
            Text(
                "Плитка «PC Remote» в шторке быстрых настроек и виджет на главном экране открывают приложение. Добавьте их через меню телефона.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text("Режимы", style = MaterialTheme.typography.titleMedium)
            ActionButton(
                title = "Презентация",
                subtitle = "Таймер и перелистывание слайдов",
                icon = Icons.Default.Slideshow,
                modifier = Modifier.fillMaxWidth(),
            ) { mode = "presentation" }
            ActionButton(
                title = "Кинотеатр",
                subtitle = "Крупные кнопки плеера и звука",
                icon = Icons.Default.Movie,
                modifier = Modifier.fillMaxWidth(),
            ) { mode = "cinema" }
            ActionButton(
                title = "Геймпад",
                subtitle = "Кнопки с настраиваемыми клавишами",
                icon = Icons.Default.SportsEsports,
                modifier = Modifier.fillMaxWidth(),
            ) { mode = "gamepad" }
        }
    }

    editingScenario?.let { scenario ->
        MacroDialog(
            macro = scenario,
            onSave = {
                vm.saveScenario(it)
                editingScenario = null
            },
            onDismiss = { editingScenario = null },
        )
    }
    if (showScheduleDialog) {
        ScheduleDialog(
            onSave = {
                vm.saveSchedule(it)
                showScheduleDialog = false
            },
            onDismiss = { showScheduleDialog = false },
        )
    }
}

@Composable
private fun ScheduleDialog(onSave: (ScheduleItem) -> Unit, onDismiss: () -> Unit) {
    var time by rememberSaveable { mutableStateOf("09:00") }
    var name by rememberSaveable { mutableStateOf("Сценарий") }
    var days by rememberSaveable { mutableStateOf("daily") }
    var script by rememberSaveable { mutableStateOf("LAUNCH:https://youtube.com; WAIT 2000; F11") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новое расписание") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = time,
                    onValueChange = { time = it.take(5) },
                    label = { Text("Время ЧЧ:ММ") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "daily" to "Каждый день",
                        "weekdays" to "Будни",
                        "weekends" to "Выходные",
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = days == value,
                            onClick = { days = value },
                            label = { Text(label) },
                        )
                    }
                }
                OutlinedTextField(
                    value = script,
                    onValueChange = { script = it },
                    label = { Text("Действия") },
                    minLines = 2,
                )
                Text(
                    "Пример: LAUNCH:https://youtube.com; WAIT 2000; F11",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (time.length == 5 && time[2] == ':') {
                        onSave(
                            ScheduleItem(
                                id = UUID.randomUUID().toString(),
                                name = name.ifBlank { "Сценарий" },
                                time = time,
                                days = days,
                                script = script,
                            )
                        )
                    }
                },
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

private fun daysLabel(days: String): String = when (days) {
    "weekdays" -> "Будни"
    "weekends" -> "Выходные"
    else -> "Каждый день"
}
