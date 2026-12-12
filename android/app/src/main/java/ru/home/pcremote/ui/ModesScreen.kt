package ru.home.pcremote.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.home.pcremote.RemoteViewModel

@Composable
fun ModeScreen(mode: String, vm: RemoteViewModel, onBack: () -> Unit) {
    when (mode) {
        "presentation" -> PresentationMode(vm, onBack)
        "cinema" -> CinemaMode(vm, onBack)
        else -> GamepadMode(vm, onBack)
    }
}

@Composable
private fun ModeHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.Default.ArrowBack, contentDescription = "Назад")
        }
        Text(title, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun PresentationMode(vm: RemoteViewModel, onBack: () -> Unit) {
    var total by rememberSaveable { mutableIntStateOf(300) }
    var left by rememberSaveable { mutableIntStateOf(300) }
    var running by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(running, left) {
        if (running && left > 0) {
            delay(1000)
            left -= 1
        } else if (left == 0) {
            running = false
        }
    }

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ModeHeader("Презентация", onBack)
        Text(
            formatClock(left),
            style = MaterialTheme.typography.displayLarge,
            color = if (left < 60) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
        LinearProgressIndicator(
            progress = { if (total > 0) 1f - left.toFloat() / total else 0f },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(5, 10, 15, 30).forEach { minutes ->
                OutlinedButton(
                    onClick = {
                        total = minutes * 60
                        left = total
                        running = false
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("$minutes") }
            }
        }
        Text(
            "Минуты",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { running = !running },
                modifier = Modifier.weight(1f).height(56.dp),
            ) { Text(if (running) "Пауза" else "Старт") }
            OutlinedButton(
                onClick = {
                    left = total
                    running = false
                },
                modifier = Modifier.height(56.dp),
            ) { Text("Сброс") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { vm.special("LEFT") },
                modifier = Modifier.weight(1f).height(72.dp),
            ) { Text("◀ Слайд") }
            Button(
                onClick = { vm.special("RIGHT") },
                modifier = Modifier.weight(1f).height(72.dp),
            ) { Text("Слайд ▶") }
        }
        OutlinedButton(onClick = { vm.text("b") }, modifier = Modifier.fillMaxWidth()) {
            Text("Чёрный экран (B)")
        }
        OutlinedButton(
            onClick = { vm.combo(listOf("SHIFT", "F5")) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Начать показ (Shift+F5)") }
    }
}

@Composable
private fun CinemaMode(vm: RemoteViewModel, onBack: () -> Unit) {
    val media by vm.mediaInfo.collectAsState()

    LaunchedEffect(Unit) {
        while (true) {
            vm.requestMediaInfo()
            delay(2000)
        }
    }

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ModeHeader("Кинотеатр", onBack)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(
                Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    media.title.ifBlank { "Ничего не играет" },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (media.artist.isNotBlank()) {
                    Text(
                        media.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalIconButton(onClick = { vm.mediaAction("prev") }) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Предыдущий")
                    }
                    FilledIconButton(
                        onClick = { vm.mediaAction("play_pause") },
                        modifier = Modifier.size(72.dp),
                    ) {
                        Icon(
                            if (media.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Пауза",
                            modifier = Modifier.size(38.dp),
                        )
                    }
                    FilledTonalIconButton(onClick = { vm.mediaAction("next") }) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Следующий")
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { vm.media("vol_down") }, modifier = Modifier.weight(1f)) { Text("Тише") }
            OutlinedButton(onClick = { vm.media("mute") }, modifier = Modifier.weight(1f)) { Text("Без звука") }
            OutlinedButton(onClick = { vm.media("vol_up") }, modifier = Modifier.weight(1f)) { Text("Громче") }
        }
        Button(
            onClick = { vm.combo(listOf("F11")) },
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text("Полный экран (F11)") }
        Text(
            "Откройте фильм на ПК, а телефон используйте как пульт.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GamepadMode(vm: RemoteViewModel, onBack: () -> Unit) {
    val mapping by vm.gamepadMapping.collectAsState()
    var editButton by remember { mutableStateOf<String?>(null) }
    var editValue by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ModeHeader("Геймпад", onBack)
        Text(
            "Долгое нажатие на кнопку - изменить клавишу.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("←", "↑", "↓", "→").forEach { key ->
                PadKey(
                    label = key,
                    token = mapping[key].orEmpty(),
                    modifier = Modifier.weight(1f),
                    onPress = { vm.sendToken(mapping[key].orEmpty()) },
                    onEdit = {
                        editButton = key
                        editValue = mapping[key].orEmpty()
                    },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("A", "B", "X", "Y").forEach { key ->
                PadKey(
                    label = key,
                    token = mapping[key].orEmpty(),
                    modifier = Modifier.weight(1f),
                    onPress = { vm.sendToken(mapping[key].orEmpty()) },
                    onEdit = {
                        editButton = key
                        editValue = mapping[key].orEmpty()
                    },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("LB", "RB", "Start", "Select").forEach { key ->
                PadKey(
                    label = key,
                    token = mapping[key].orEmpty(),
                    modifier = Modifier.weight(1f),
                    onPress = { vm.sendToken(mapping[key].orEmpty()) },
                    onEdit = {
                        editButton = key
                        editValue = mapping[key].orEmpty()
                    },
                )
            }
        }
    }

    editButton?.let { button ->
        AlertDialog(
            onDismissRequest = { editButton = null },
            title = { Text("Клавиша для «$button»") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editValue,
                        onValueChange = { editValue = it },
                        label = { Text("Например: ENTER, W, CTRL+C") },
                        singleLine = true,
                    )
                    Text(
                        "Можно одну клавишу (W), спецклавишу (ENTER, TAB) или сочетание (CTRL+C).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.setGamepadMapping(button, editValue)
                    editButton = null
                }) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(onClick = { editButton = null }) { Text("Отмена") }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PadKey(
    label: String,
    token: String,
    modifier: Modifier,
    onPress: () -> Unit,
    onEdit: () -> Unit,
) {
    Surface(
        modifier = modifier.height(76.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        val haptic = LocalHapticFeedback.current
        Column(
            Modifier
                .combinedClickable(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onPress()
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onEdit()
                    },
                )
                .padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(label, style = MaterialTheme.typography.titleLarge)
            Text(
                token,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun formatClock(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    return "%02d:%02d".format(safe / 60, safe % 60)
}
