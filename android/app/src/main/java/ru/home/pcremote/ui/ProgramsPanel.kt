package ru.home.pcremote.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Minimize
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.home.pcremote.ProcessInfo
import ru.home.pcremote.RemoteViewModel

@Composable
fun ProgramsPanel(vm: RemoteViewModel) {
    val windows by vm.windows.collectAsState()
    val processes by vm.processes.collectAsState()
    var target by rememberSaveable { mutableStateOf("") }
    var killTarget by remember { mutableStateOf<ProcessInfo?>(null) }

    LaunchedEffect(Unit) {
        vm.requestWindows()
        vm.requestProcesses()
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Программы", style = MaterialTheme.typography.headlineSmall)

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Запустить", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it },
                    label = { Text("Программа, файл или сайт") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        "Блокнот" to "notepad",
                        "Калькулятор" to "calc",
                        "Проводник" to "explorer",
                        "YouTube" to "https://youtube.com",
                    ).forEach { (label, value) ->
                        AssistChip(onClick = { target = value }, label = { Text(label) })
                    }
                }
                Button(
                    onClick = {
                        vm.launchProgram(target)
                        target = ""
                    },
                    enabled = target.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text("Открыть")
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Окна", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.requestWindows() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Обновить окна")
                    }
                }
                if (windows.isEmpty()) {
                    Text(
                        "Список пуст",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                windows.forEach { window ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            window.title,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { vm.windowAction(window.hwnd, "minimize") }) {
                            Icon(Icons.Default.Minimize, contentDescription = "Свернуть")
                        }
                        IconButton(onClick = { vm.windowAction(window.hwnd, "maximize") }) {
                            Icon(Icons.Default.Fullscreen, contentDescription = "Развернуть")
                        }
                        IconButton(onClick = { vm.windowAction(window.hwnd, "close") }) {
                            Icon(Icons.Default.Close, contentDescription = "Закрыть")
                        }
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Процессы", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.requestProcesses() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Обновить процессы")
                    }
                }
                Text(
                    "Сначала самые прожорливые по памяти.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                processes.forEach { process ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                process.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "PID ${process.pid} • ${formatMemory(process.memory)} • CPU ${process.cpu}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { killTarget = process }) {
                            Icon(Icons.Default.Close, contentDescription = "Завершить процесс")
                        }
                    }
                }
            }
        }
    }

    killTarget?.let { process ->
        AlertDialog(
            onDismissRequest = { killTarget = null },
            title = { Text("Завершить процесс?") },
            text = {
                Text(
                    "${process.name} (PID ${process.pid}).\n" +
                        "Несохранённые данные программы могут пропасть. Системные процессы лучше не трогать."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.killProcess(process.pid)
                    killTarget = null
                }) { Text("Завершить") }
            },
            dismissButton = {
                TextButton(onClick = { killTarget = null }) { Text("Отмена") }
            },
        )
    }
}

private fun formatMemory(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "%.1f ГБ".format(bytes / 1_000_000_000.0)
    bytes >= 1_000_000 -> "%.0f МБ".format(bytes / 1_000_000.0)
    else -> "${bytes / 1000} КБ"
}
