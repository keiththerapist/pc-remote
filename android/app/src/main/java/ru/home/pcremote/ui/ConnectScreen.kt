package ru.home.pcremote.ui

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import ru.home.pcremote.RemoteViewModel
import ru.home.pcremote.net.DiscoveredPc
import ru.home.pcremote.net.DiscoveryManager
import ru.home.pcremote.net.RemoteClient
import ru.home.pcremote.net.SavedConnection

@Composable
fun ConnectScreen(vm: RemoteViewModel) {
    val connections by vm.connections.collectAsState()
    val active by vm.active.collectAsState()
    val state by vm.state.collectAsState()
    val error by vm.error.collectAsState()
    val settings by vm.settings.collectAsState()

    val context = LocalContext.current
    var host by rememberSaveable { mutableStateOf("") }
    var port by rememberSaveable { mutableStateOf("8765") }
    var code by rememberSaveable { mutableStateOf("") }
    var pendingFingerprint by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingName by rememberSaveable { mutableStateOf("") }

    val discovered = remember { mutableStateListOf<DiscoveredPc>() }
    val discovery = remember { DiscoveryManager(context) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    LaunchedEffect(Unit) {
        discovery.start { pc ->
            mainHandler.post {
                if (discovered.none { it.host == pc.host && it.port == pc.port }) {
                    discovered.add(pc)
                }
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose { discovery.stop() }
    }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        if (result.contents != null) vm.pairFromQr(result.contents)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Text(
            "PC Remote",
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            "Управление компьютером с телефона по Wi-Fi",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (connections.isNotEmpty()) {
            Text("Мои компьютеры", style = MaterialTheme.typography.titleMedium)
            connections.forEach { connection ->
                SavedPcCard(
                    connection = connection,
                    isActive = active?.id == connection.id,
                    state = state,
                    tvWake = settings.tvWakeEnabled && settings.tvMac.isNotBlank(),
                    onConnect = { vm.connect(connection) },
                    onForget = { vm.forget(connection.id) },
                    onWake = {
                        vm.wake(connection)
                        val text = if (settings.tvWakeEnabled && settings.tvMac.isNotBlank()) {
                            "Отправил сигнал включения: ПК и телевизор"
                        } else {
                            "Отправил сигнал включения"
                        }
                        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }

        if (discovered.isNotEmpty()) {
            Text("Найдены в сети", style = MaterialTheme.typography.titleMedium)
            discovered.forEach { pc ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            host = pc.host
                            port = pc.port.toString()
                            pendingFingerprint = pc.fingerprint
                            pendingName = pc.name
                            code = ""
                        },
                ) {
                    Row(
                        Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Default.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text(pc.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${pc.host}:${pc.port}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text("Выбрать", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Подключение по QR-коду", style = MaterialTheme.typography.titleMedium)
                Button(
                    onClick = {
                        scanner.launch(
                            ScanOptions().apply {
                                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                setPrompt("Наведите камеру на QR-код в окне сервера")
                                setBeepEnabled(false)
                                setOrientationLocked(false)
                            }
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Сканировать QR-код")
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Или вручную по IP-адресу", style = MaterialTheme.typography.titleMedium)
                if (pendingName.isNotBlank()) {
                    Text(
                        "Выбран компьютер: $pendingName",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                OutlinedTextField(
                    value = host,
                    onValueChange = {
                        host = it
                        pendingFingerprint = null
                        pendingName = ""
                    },
                    label = { Text("IP компьютера, например 192.168.1.5") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        label = { Text("Порт") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.filter(Char::isDigit).take(6) },
                        label = { Text("Код") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1.4f),
                    )
                }
                Text(
                    "Адрес и код показаны в окне сервера на компьютере (или в трее: «Показать QR-код»).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = {
                        vm.pair(
                            host = host,
                            port = port.toIntOrNull() ?: 8765,
                            code = code,
                            fingerprint = pendingFingerprint,
                            pcNameHint = pendingName,
                        )
                    },
                    enabled = host.isNotBlank() && code.length >= 4 && state != RemoteClient.State.CONNECTING,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    Text(if (state == RemoteClient.State.CONNECTING) "Подключаюсь..." else "Подключиться")
                }
            }
        }

        if (state == RemoteClient.State.CONNECTING) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = vm::disconnect) { Text("Остановить попытки") }
        }
        if (error != null) {
            Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SavedPcCard(
    connection: SavedConnection,
    isActive: Boolean,
    state: RemoteClient.State,
    tvWake: Boolean,
    onConnect: () -> Unit,
    onForget: () -> Unit,
    onWake: () -> Unit,
) {
    val connecting = isActive && state == RemoteClient.State.CONNECTING
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Wifi,
                    contentDescription = null,
                    tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(connection.pcName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${connection.host}:${connection.port}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onForget) {
                    Icon(Icons.Default.Delete, contentDescription = "Удалить")
                }
            }
            Button(
                onClick = onConnect,
                enabled = !connecting,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(if (connecting) "Подключаюсь..." else "Подключиться")
            }
            if (connection.mac.isNotBlank()) {
                OutlinedButton(
                    onClick = onWake,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Default.PowerSettingsNew, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (tvWake) "Разбудить ПК и телевизор" else "Разбудить ПК (Wake-on-LAN)")
                }
            }
        }
    }
}
