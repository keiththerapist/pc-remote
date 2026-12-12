package ru.home.pcremote.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.home.pcremote.RemoteViewModel

@Composable
fun MediaPanel(vm: RemoteViewModel) {
    val media by vm.mediaInfo.collectAsState()
    val audio by vm.audioInfo.collectAsState()
    var seekDrag by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            vm.requestMediaInfo()
            vm.requestAudioInfo()
            delay(2000)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Медиа и звук", style = MaterialTheme.typography.headlineSmall)

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Cover(media.cover)
                    Column(Modifier.weight(1f)) {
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
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                val duration = media.duration.coerceAtLeast(1)
                Slider(
                    value = (seekDrag ?: media.position.toFloat()).coerceIn(0f, duration.toFloat()),
                    onValueChange = { seekDrag = it },
                    onValueChangeFinished = {
                        seekDrag?.let { vm.mediaAction("seek", it.toInt()) }
                        seekDrag = null
                    },
                    valueRange = 0f..duration.toFloat(),
                    enabled = media.duration > 0,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatTime(media.position), style = MaterialTheme.typography.bodySmall)
                    Text(formatTime(media.duration), style = MaterialTheme.typography.bodySmall)
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalIconButton(onClick = { vm.mediaAction("prev") }) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Предыдущий")
                    }
                    FilledIconButton(
                        onClick = { vm.mediaAction("play_pause") },
                        modifier = Modifier.size(64.dp),
                    ) {
                        Icon(
                            if (media.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (media.playing) "Пауза" else "Играть",
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    FilledTonalIconButton(onClick = { vm.mediaAction("next") }) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Следующий")
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        "Громкость компьютера",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                    IconButton(onClick = { vm.setMute(!audio.muted) }) {
                        Icon(
                            if (audio.muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                            contentDescription = if (audio.muted) "Включить звук" else "Выключить звук",
                        )
                    }
                }
                Slider(
                    value = audio.master.toFloat(),
                    onValueChange = { vm.setVolume(it.toInt()) },
                    valueRange = 0f..100f,
                )
                Text("${audio.master}%", style = MaterialTheme.typography.bodySmall)

                HorizontalDivider(Modifier.padding(vertical = 6.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (audio.micMuted) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = null,
                        tint = if (audio.micMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        Text("Микрофон", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (audio.micMuted) "выключен" else "включён",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = !audio.micMuted,
                        onCheckedChange = { vm.setMicMute(!it) },
                    )
                }
            }
        }

        if (audio.devices.isNotEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Устройство вывода", style = MaterialTheme.typography.titleMedium)
                    audio.devices.forEach { device ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { vm.setOutputDevice(device.id) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = device.id == audio.defaultDevice,
                                onClick = { vm.setOutputDevice(device.id) },
                            )
                            Text(device.name, Modifier.padding(start = 4.dp))
                        }
                    }
                }
            }
        }

        if (audio.apps.isNotEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Громкость программ", style = MaterialTheme.typography.titleMedium)
                    audio.apps.forEach { app ->
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    app.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                IconButton(onClick = { vm.setMute(!app.muted, app.id) }) {
                                    Icon(
                                        if (app.muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Slider(
                                value = app.volume.toFloat(),
                                onValueChange = { vm.setVolume(it.toInt(), app.id) },
                                valueRange = 0f..100f,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Cover(base64: String) {
    val bitmap = remember(base64) {
        if (base64.isBlank()) {
            null
        } else {
            try {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } catch (e: Exception) {
                null
            }
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "Обложка трека",
            modifier = Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)),
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

private fun formatTime(ms: Int): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}
