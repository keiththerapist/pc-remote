package ru.home.pcremote.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import ru.home.pcremote.ClipboardState
import ru.home.pcremote.FileEntry
import ru.home.pcremote.FilesState
import ru.home.pcremote.RemoteViewModel
import ru.home.pcremote.TransferState
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(vm: RemoteViewModel, onBack: () -> Unit) {
    val files by vm.files.collectAsState()
    val clipboard by vm.clipboard.collectAsState()
    val transfer by vm.transfer.collectAsState()
    var section by rememberSaveable { mutableIntStateOf(0) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.uploadFile(uri, files.path)
    }

    LaunchedEffect(Unit) {
        vm.requestRoots()
        vm.requestClipboard()
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("Файлы и буфер") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Назад")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            Row(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = section == 0,
                    onClick = { section = 0 },
                    label = { Text("Файлы ПК") },
                )
                FilterChip(
                    selected = section == 1,
                    onClick = { section = 1 },
                    label = { Text("Буфер обмена") },
                )
            }

            transfer?.let { TransferCard(it, onDismiss = vm::clearTransfer) }

            if (section == 0) {
                FilesSection(
                    files = files,
                    onOpen = vm::listFiles,
                    onUp = { vm.listFiles(files.parent) },
                    onRefresh = { if (files.path.isBlank()) vm.requestRoots() else vm.listFiles(files.path) },
                    onDownload = vm::downloadFile,
                    onPrint = vm::printFile,
                    onPick = { picker.launch(arrayOf("*/*")) },
                    onCapture = { uri -> vm.uploadFile(uri, files.path) },
                    canUpload = files.path.isNotBlank(),
                    onSearch = vm::searchFiles,
                    onClearSearch = vm::clearSearch,
                )
            } else {
                ClipboardSection(
                    clipboard = clipboard,
                    onRefresh = vm::requestClipboard,
                    onSetPc = vm::setClipboardOnPc,
                    onClearHistory = vm::clearClipboardHistory,
                    onOpenLink = vm::launchProgram,
                )
            }
        }
    }
}

@Composable
private fun FilesSection(
    files: FilesState,
    onOpen: (String) -> Unit,
    onUp: () -> Unit,
    onRefresh: () -> Unit,
    onDownload: (FileEntry) -> Unit,
    onPrint: (String) -> Unit,
    onPick: () -> Unit,
    onCapture: (Uri) -> Unit,
    canUpload: Boolean,
    onSearch: (String, String) -> Unit,
    onClearSearch: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success ->
        val uri = cameraUri
        if (success && uri != null) onCapture(uri)
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                files.path.ifBlank { "Разрешённые папки" },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRefresh) {
                Icon(Icons.Default.Refresh, contentDescription = "Обновить")
            }
        }

        Row(
            Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Поиск файлов") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                trailingIcon = {
                    IconButton(
                        onClick = { onSearch(query, files.path) },
                        enabled = query.isNotBlank(),
                    ) {
                        Icon(Icons.Default.Search, contentDescription = "Искать")
                    }
                },
            )
            if (files.searchQuery.isNotBlank()) {
                TextButton(onClick = {
                    query = ""
                    onClearSearch()
                }) { Text("Сброс") }
            }
        }

        Button(
            onClick = onPick,
            enabled = canUpload,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Icon(Icons.Default.UploadFile, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (canUpload) "Загрузить файл с телефона" else "Сначала откройте папку")
        }

        OutlinedButton(
            onClick = {
                val dir = File(context.cacheDir, "camera").apply { mkdirs() }
                val file = File(dir, "photo-${System.currentTimeMillis()}.jpg")
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file,
                )
                cameraUri = uri
                cameraLauncher.launch(uri)
            },
            enabled = canUpload,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Icon(Icons.Default.CameraAlt, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Сфотографировать документ")
        }

        if (files.searchQuery.isNotBlank()) {
            Text(
                "Результаты поиска «${files.searchQuery}»: ${files.searchResults.size}",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        LazyColumn(Modifier.weight(1f)) {
            if (files.searchQuery.isNotBlank()) {
                items(files.searchResults, key = { it.path }) { entry ->
                    FileRow(entry, onOpen, onDownload, onPrint)
                }
            } else if (files.path.isBlank()) {
                items(files.roots, key = { it.path }) { root ->
                    NavRow(Icons.Default.Folder, root.name) { onOpen(root.path) }
                }
            } else {
                if (files.parent.isNotBlank()) {
                    item {
                        NavRow(Icons.Default.ArrowUpward, "Наверх") { onUp() }
                    }
                }
                items(files.items, key = { it.path }) { entry ->
                    if (entry.isDir) {
                        NavRow(Icons.Default.Folder, entry.name) { onOpen(entry.path) }
                    } else {
                        FileRow(entry, onOpen, onDownload, onPrint)
                    }
                }
            }
        }
    }
}

@Composable
private fun NavRow(icon: ImageVector, name: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(name, Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun FileRow(
    entry: FileEntry,
    onOpen: (String) -> Unit,
    onDownload: (FileEntry) -> Unit,
    onPrint: (String) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.InsertDriveFile,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                formatSize(entry.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = { onDownload(entry) }) {
            Icon(Icons.Default.Download, contentDescription = "Скачать на телефон")
        }
        IconButton(onClick = { onPrint(entry.path) }) {
            Icon(Icons.Default.Print, contentDescription = "Печать")
        }
    }
}

@Composable
private fun ClipboardSection(
    clipboard: ClipboardState,
    onRefresh: () -> Unit,
    onSetPc: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenLink: (String) -> Unit,
) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Сейчас в буфере ПК",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                        }
                    }
                    Text(
                        clipboard.text.ifBlank { "(пусто)" },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Button(
                        onClick = { copyToPhone(context, clipboard.text) },
                        enabled = clipboard.text.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Скопировать в телефон") }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Отправить текст на ПК", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Текст или ссылка") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onSetPc(text)
                                text = ""
                            },
                            enabled = text.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        ) { Text("В буфер ПК") }
                        if (text.trim().startsWith("http")) {
                            OutlinedButton(onClick = { onOpenLink(text.trim()) }) {
                                Text("Открыть")
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("История (${clipboard.history.size})", style = MaterialTheme.typography.titleMedium)
        }

        items(clipboard.history) { entry ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        entry.text,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            entry.time,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onSetPc(entry.text) }) { Text("На ПК") }
                        TextButton(onClick = { copyToPhone(context, entry.text) }) { Text("В телефон") }
                    }
                }
            }
        }

        if (clipboard.history.isNotEmpty()) {
            item {
                TextButton(onClick = onClearHistory) { Text("Очистить историю") }
            }
        }
    }
}

@Composable
private fun TransferCard(transfer: TransferState, onDismiss: () -> Unit) {
    Card(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        transfer.done -> "Готово: ${transfer.name}"
                        transfer.direction == "upload" -> "Отправка: ${transfer.name}"
                        else -> "Скачивание: ${transfer.name}"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Закрыть")
                }
            }
            if (!transfer.done && transfer.error == null) {
                if (transfer.total > 0) {
                    LinearProgressIndicator(
                        progress = { (transfer.progress.toFloat() / transfer.total).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                Text(
                    formatSize(transfer.progress) +
                        if (transfer.total > 0) " из ${formatSize(transfer.total)}" else "",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            transfer.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (transfer.location.isNotBlank()) {
                Text(
                    "Сохранено: ${transfer.location}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private fun copyToPhone(context: Context, text: String) {
    if (text.isBlank()) return
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("PC Remote", text))
    Toast.makeText(context, "Скопировано в телефон", Toast.LENGTH_SHORT).show()
}
