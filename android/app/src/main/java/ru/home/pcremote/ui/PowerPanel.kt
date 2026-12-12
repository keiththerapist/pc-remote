package ru.home.pcremote.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.home.pcremote.RemoteViewModel
import kotlin.math.roundToInt

@Composable
fun PowerPanel(vm: RemoteViewModel, onPower: (String) -> Unit) {
    val system by vm.systemInfo.collectAsState()
    var timerAction by rememberSaveable { mutableStateOf("shutdown") }

    LaunchedEffect(Unit) {
        while (true) {
            vm.requestSystemInfo()
            delay(2000)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Система и питание", style = MaterialTheme.typography.headlineSmall)

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Компьютер", style = MaterialTheme.typography.titleMedium)
                Metric("Процессор", "${system.cpu.roundToInt()}%", system.cpu / 100f)
                Metric(
                    "Память",
                    "${formatSize(system.ramUsed)} из ${formatSize(system.ramTotal)}",
                    system.ramPercent / 100f,
                )
                system.disks.forEach { disk ->
                    Metric(
                        disk.name,
                        "${formatSize(disk.used)} из ${formatSize(disk.total)}",
                        disk.percent / 100f,
                    )
                }
                Text(
                    "Сеть: ↓ ${formatSize(system.netDown)}/с   ↑ ${formatSize(system.netUp)}/с",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (system.temps.isEmpty()) {
                    Text(
                        "Температура: нет данных (нужны драйверы датчиков)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        "Температура: " + system.temps.joinToString { "${it.name} ${it.value}°C" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                system.battery?.let { battery ->
                    Text(
                        "Батарея: ${battery.percent}%" + if (battery.plugged) " (заряжается)" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val lowDisk = system.disks.filter { it.percent >= 90f }
                if (lowDisk.isNotEmpty()) {
                    Text(
                        "Мало места: " + lowDisk.joinToString { "${it.name} ${it.percent.roundToInt()}%" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                val hot = system.temps.filter { it.value >= 80f }
                if (hot.isNotEmpty()) {
                    Text(
                        "Высокая температура: " + hot.joinToString { "${it.name} ${it.value}°C" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        Text("Питание", style = MaterialTheme.typography.titleMedium)
        ActionButton(
            title = "Заблокировать",
            subtitle = "Экран компьютера заблокируется",
            icon = Icons.Default.Lock,
            modifier = Modifier.fillMaxWidth(),
        ) { onPower("lock") }
        ActionButton(
            title = "Сон",
            subtitle = "Компьютер заснёт",
            icon = Icons.Default.Bedtime,
            modifier = Modifier.fillMaxWidth(),
        ) { onPower("sleep") }
        ActionButton(
            title = "Перезагрузка",
            subtitle = "Компьютер перезагрузится",
            icon = Icons.Default.Refresh,
            modifier = Modifier.fillMaxWidth(),
        ) { onPower("reboot") }
        ActionButton(
            title = "Выключение",
            subtitle = "Компьютер выключится",
            icon = Icons.Default.PowerSettingsNew,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.fillMaxWidth(),
        ) { onPower("shutdown") }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Таймер", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "shutdown" to "Выключить",
                        "reboot" to "Перезагрузить",
                        "sleep" to "Сон",
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = timerAction == value,
                            onClick = { timerAction = value },
                            label = { Text(label) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(5, 15, 30, 60).forEach { minutes ->
                        OutlinedButton(
                            onClick = { vm.setTimer(timerAction, minutes * 60) },
                            modifier = Modifier.weight(1f),
                        ) { Text("$minutes") }
                    }
                }
                Text(
                    "Кнопки 5/15/30/60 - через сколько минут выполнить.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (system.timerSeconds > 0) {
                    Text(
                        "Таймер: ${timerLabel(system.timerAction)} через ${formatDuration(system.timerSeconds)}",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(
                        onClick = vm::cancelTimer,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                    ) { Text("Отменить таймер") }
                }
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String, fraction: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(
                value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun timerLabel(action: String): String = when (action) {
    "shutdown" -> "выключение"
    "reboot" -> "перезагрузка"
    "sleep" -> "сон"
    else -> action
}

private fun formatDuration(seconds: Long): String {
    val minutes = seconds / 60
    val rest = seconds % 60
    return if (minutes > 0) "$minutes мин $rest с" else "$rest с"
}
