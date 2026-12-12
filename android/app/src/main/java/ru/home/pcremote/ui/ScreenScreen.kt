package ru.home.pcremote.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import ru.home.pcremote.RemoteViewModel

private data class FitRect(val left: Float, val top: Float, val width: Float, val height: Float)

private fun fitRect(containerW: Float, containerH: Float, imageW: Float, imageH: Float): FitRect {
    if (imageW <= 0f || imageH <= 0f || containerW <= 0f || containerH <= 0f) {
        return FitRect(0f, 0f, containerW, containerH)
    }
    val scale = minOf(containerW / imageW, containerH / imageH)
    val width = imageW * scale
    val height = imageH * scale
    return FitRect((containerW - width) / 2f, (containerH - height) / 2f, width, height)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScreen(vm: RemoteViewModel, onBack: () -> Unit) {
    val screen by vm.screen.collectAsState()
    val audioPlaying by vm.audioPlaying.collectAsState()
    val micSending by vm.micSending.collectAsState()
    val context = LocalContext.current
    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            vm.startMic()
        } else {
            Toast.makeText(context, "Без разрешения микрофон недоступен", Toast.LENGTH_SHORT).show()
        }
    }
    var controlMode by rememberSaveable { mutableStateOf(true) }
    var zoom by rememberSaveable { mutableStateOf(1f) }
    var brightness by rememberSaveable { mutableStateOf(50f) }

    LaunchedEffect(Unit) {
        vm.screenInfo()
        vm.screenStart(screen.currentMonitor, screen.quality, screen.scale)
    }
    DisposableEffect(Unit) {
        onDispose {
            vm.screenStop()
            vm.stopPcAudio()
        }
    }

    Column(
        Modifier.fillMaxSize().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Назад")
            }
            Text(
                "Экран ПК",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = {
                if (audioPlaying) vm.stopPcAudio() else vm.startPcAudio()
            }) {
                Icon(
                    if (audioPlaying) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                    contentDescription = "Звук компьютера на телефон",
                    tint = if (audioPlaying) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            IconButton(onClick = {
                when {
                    micSending -> vm.stopMic()
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED -> vm.startMic()
                    else -> micPermission.launch(Manifest.permission.RECORD_AUDIO)
                }
            }) {
                Icon(
                    if (micSending) Icons.Default.Mic else Icons.Default.MicOff,
                    contentDescription = "Микрофон телефона на компьютер",
                    tint = if (micSending) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }

        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(
                selected = controlMode,
                onClick = { controlMode = !controlMode },
                label = { Text(if (controlMode) "Управление" else "Просмотр") },
            )
            listOf(
                Triple("Низкое", 35, 0.35f),
                Triple("Среднее", 55, 0.6f),
                Triple("Высокое", 75, 0.85f),
            ).forEach { (label, quality, scale) ->
                FilterChip(
                    selected = screen.quality == quality,
                    onClick = { vm.screenStart(screen.currentMonitor, quality, scale) },
                    label = { Text(label) },
                )
            }
            if (screen.monitors.size > 1) {
                screen.monitors.forEach { monitor ->
                    FilterChip(
                        selected = screen.currentMonitor == monitor.index,
                        onClick = { vm.screenStart(monitor.index, screen.quality, screen.scale) },
                        label = { Text("Монитор ${monitor.index}") },
                    )
                }
            }
        }

        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black),
        ) {
            val density = LocalDensity.current
            val containerW = with(density) { maxWidth.toPx() }
            val containerH = with(density) { maxHeight.toPx() }
            val rect = remember(containerW, containerH, screen.frameWidth, screen.frameHeight) {
                fitRect(
                    containerW,
                    containerH,
                    screen.frameWidth.toFloat(),
                    screen.frameHeight.toFloat(),
                )
            }

            val toNormalized: (Offset) -> Offset? = { point ->
                if (screen.frameWidth == 0 || screen.frameHeight == 0) {
                    null
                } else {
                    val center = Offset(containerW / 2f, containerH / 2f)
                    val base = center + (point - center) / zoom
                    val x = (base.x - rect.left) / rect.width
                    val y = (base.y - rect.top) / rect.height
                    if (x in 0f..1f && y in 0f..1f) Offset(x, y) else null
                }
            }

            val frame = screen.frame
            if (frame == null) {
                Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator()
                    Text(
                        if (screen.streaming) "Подключаюсь к экрану..." else "Поток остановлен",
                        color = Color.White,
                    )
                }
            } else {
                Image(
                    bitmap = frame,
                    contentDescription = "Экран компьютера",
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(scaleX = zoom, scaleY = zoom),
                    contentScale = ContentScale.Fit,
                )
            }

            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(rect, zoom, controlMode) {
                        detectTapGestures { position ->
                            if (controlMode) {
                                toNormalized(position)?.let { vm.screenClick(it.x, it.y) }
                            }
                        }
                    }
                    .pointerInput(rect, zoom, controlMode) {
                        var lastSent = 0L
                        detectDragGestures { change, _ ->
                            change.consume()
                            if (controlMode) {
                                val now = System.currentTimeMillis()
                                if (now - lastSent > 40) {
                                    lastSent = now
                                    toNormalized(change.position)?.let { vm.screenMove(it.x, it.y) }
                                }
                            }
                        }
                    },
            )
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = { zoom = (zoom - 0.5f).coerceAtLeast(1f) }) { Text("−") }
            Text("${(zoom * 100).toInt()}%", modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { zoom = (zoom + 0.5f).coerceAtMost(4f) }) { Text("+") }
            OutlinedButton(onClick = { zoom = 1f }) { Text("100%") }
        }

        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { vm.screenScreenshot() }) {
                Icon(Icons.Default.CameraAlt, contentDescription = null)
                Text(" Скриншот")
            }
            OutlinedButton(onClick = { vm.screenRecord(10) }) {
                Icon(Icons.Default.Videocam, contentDescription = null)
                Text(" Запись 10 с")
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Яркость", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = brightness,
                onValueChange = { brightness = it },
                onValueChangeFinished = { vm.screenBrightness(brightness.toInt()) },
                valueRange = 0f..100f,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
        }

        val hint = when {
            screen.error != null -> screen.error!!
            screen.screenshotPath.isNotBlank() -> "Скриншот: ${screen.screenshotPath}"
            screen.recordPath.isNotBlank() -> "Видео: ${screen.recordPath}"
            controlMode -> "Тап - клик, перетаскивание - курсор."
            else -> "Режим просмотра. Переключите «Управление», чтобы двигать курсор."
        }
        Text(
            hint,
            style = MaterialTheme.typography.bodySmall,
            color = if (screen.error != null) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}
