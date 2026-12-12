package ru.home.pcremote.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.home.pcremote.Macro
import ru.home.pcremote.RemoteViewModel
import java.util.UUID

private val HOTKEYS = listOf(
    "Копировать" to listOf("CTRL", "C"),
    "Вставить" to listOf("CTRL", "V"),
    "Вырезать" to listOf("CTRL", "X"),
    "Отменить" to listOf("CTRL", "Z"),
    "Alt+Tab" to listOf("ALT", "TAB"),
    "Свернуть всё" to listOf("WIN", "D"),
    "Проводник" to listOf("WIN", "E"),
    "Диспетчер" to listOf("CTRL", "SHIFT", "ESC"),
    "F5" to listOf("F5"),
)

@Composable
fun RemoteKeyboardPanel(vm: RemoteViewModel) {
    var language by rememberSaveable { mutableStateOf("RU") }
    var shift by rememberSaveable { mutableStateOf(false) }
    var symbols by rememberSaveable { mutableStateOf(false) }
    var editingMacro by remember { mutableStateOf<Macro?>(null) }
    val macros by vm.macros.collectAsState()
    val context = LocalContext.current

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!text.isNullOrBlank()) vm.text(text)
        }
    }

    fun startVoice() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Скажите текст для компьютера")
        }
        try {
            voiceLauncher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "На телефоне нет распознавания речи", Toast.LENGTH_SHORT).show()
        }
    }

    val letterRows = if (language == "RU") {
        listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")
    } else {
        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            "Клавиатура",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        Text(
            "Нажатия сразу уходят на компьютер. Язык переключается кнопкой RU/EN.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        Spacer(Modifier.height(4.dp))

        if (!symbols) {
            KeyRow {
                "1234567890".forEach { ch -> Key(ch.toString()) { vm.text(ch.toString()) } }
            }
            KeyRow {
                letterRows[0].forEach { ch ->
                    val label = if (shift) ch.uppercase() else ch.toString()
                    Key(label) {
                        vm.text(label)
                        shift = false
                    }
                }
            }
            KeyRow {
                Spacer(Modifier.weight(0.5f))
                letterRows[1].forEach { ch ->
                    val label = if (shift) ch.uppercase() else ch.toString()
                    Key(label) {
                        vm.text(label)
                        shift = false
                    }
                }
                Spacer(Modifier.weight(0.5f))
            }
            KeyRow {
                Key("⇧", weight = 1.3f, active = shift) { shift = !shift }
                letterRows[2].forEach { ch ->
                    val label = if (shift) ch.uppercase() else ch.toString()
                    Key(label) {
                        vm.text(label)
                        shift = false
                    }
                }
                Key("⌫", weight = 1.3f) { vm.special("BACKSPACE") }
            }
        } else {
            KeyRow {
                "1234567890".forEach { ch -> Key(ch.toString()) { vm.text(ch.toString()) } }
            }
            KeyRow {
                "!@#$%^&*()".forEach { ch -> Key(ch.toString()) { vm.text(ch.toString()) } }
            }
            KeyRow {
                "-_=+[]{};:".forEach { ch -> Key(ch.toString()) { vm.text(ch.toString()) } }
            }
            KeyRow {
                "'\",.<>/?\\|".forEach { ch -> Key(ch.toString()) { vm.text(ch.toString()) } }
            }
        }

        KeyRow {
            Key(if (symbols) "ABC" else "?123", weight = 1.4f) { symbols = !symbols }
            Key(language, weight = 1.1f, active = true) {
                language = if (language == "RU") "EN" else "RU"
                shift = false
            }
            Key("Пробел", weight = 3.6f) { vm.text(" ") }
            Key("⏎", weight = 1.2f) { vm.special("ENTER") }
            Key("⌫", weight = 1.2f) { vm.special("BACKSPACE") }
        }

        KeyRow {
            Key("Tab", weight = 1.4f) { vm.special("TAB") }
            Key("Esc", weight = 1.4f) { vm.special("ESC") }
            Key("←") { vm.special("LEFT") }
            Key("↑") { vm.special("UP") }
            Key("↓") { vm.special("DOWN") }
            Key("→") { vm.special("RIGHT") }
        }

        Button(
            onClick = { startVoice() },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Default.Mic, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Голосовой ввод")
        }

        Text(
            "Горячие клавиши",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 6.dp, top = 10.dp),
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HOTKEYS.forEach { (label, keys) ->
                AssistChip(onClick = { vm.combo(keys) }, label = { Text(label) })
            }
        }

        Text(
            "Макросы",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 6.dp, top = 10.dp),
        )
        macros.forEach { macro ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(macro.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        macro.script,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { vm.runMacro(macro) }) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Выполнить")
                }
                IconButton(onClick = { vm.deleteMacro(macro.id) }) {
                    Icon(Icons.Default.Delete, contentDescription = "Удалить")
                }
            }
        }
        TextButton(onClick = { editingMacro = Macro(UUID.randomUUID().toString(), "", "") }) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text("Новый макрос")
        }
    }

    editingMacro?.let { macro ->
        MacroDialog(
            macro = macro,
            onSave = {
                vm.saveMacro(it)
                editingMacro = null
            },
            onDismiss = { editingMacro = null },
        )
    }
}

@Composable
fun MacroDialog(macro: Macro, onSave: (Macro) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(macro.name) }
    var script by remember { mutableStateOf(macro.script) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (macro.name.isBlank()) "Новый макрос" else "Изменить макрос") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = script,
                    onValueChange = { script = it },
                    label = { Text("Шаги через точку с запятой") },
                    minLines = 3,
                    maxLines = 6,
                )
                Text(
                    "Пример: CTRL+S; WAIT 500; TEXT:готово; ENTER\n" +
                        "Команды: TEXT:текст, WAIT:мс, COMBO:CTRL+C, MEDIA:play_pause, POWER:lock",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && script.isNotBlank(),
                onClick = { onSave(macro.copy(name = name.trim(), script = script.trim())) },
            ) { Text("Сохранить") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}

@Composable
private fun KeyRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

@Composable
private fun RowScope.Key(
    label: String,
    weight: Float = 1f,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.weight(weight).height(52.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                label,
                fontSize = if (label.length > 2) 14.sp else 19.sp,
                maxLines = 1,
            )
        }
    }
}
