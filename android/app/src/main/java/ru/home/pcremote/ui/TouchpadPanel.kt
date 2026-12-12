package ru.home.pcremote.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.home.pcremote.RemoteViewModel
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.sqrt

@Composable
fun TouchpadPanel(vm: RemoteViewModel) {
    val settings by vm.settings.collectAsState()
    val haptic = LocalHapticFeedback.current

    val primary = if (settings.leftHanded) "right" else "left"
    val secondary = if (settings.leftHanded) "left" else "right"
    val primaryLabel = if (primary == "left") "ЛКМ" else "ПКМ"
    val secondaryLabel = if (secondary == "left") "ЛКМ" else "ПКМ"

    fun vibrate() {
        if (settings.vibration) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    TiltControl(
        enabled = settings.tiltEnabled,
        sensitivity = settings.tiltSensitivity,
    ) { dx, dy -> vm.move(dx, dy) }

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Тачпад", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Тап - $primaryLabel, удержание или два пальца - $secondaryLabel, " +
                        "два пальца с движением - прокрутка, двойной тап с движением - перетаскивание.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { vm.updateSettings { it.copy(tiltEnabled = !it.tiltEnabled) } }) {
                Icon(
                    Icons.Default.ScreenRotation,
                    contentDescription = "Управление наклоном телефона",
                    tint = if (settings.tiltEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .pointerInput(settings.sensitivity, settings.leftHanded, settings.vibration) {
                    var lastTapTime = 0L
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val isSecondTap = down.uptimeMillis - lastTapTime in 0..320
                        var primaryHeld = false
                        if (isSecondTap) {
                            vm.mouseDown(primary)
                            primaryHeld = true
                        }

                        var lastPosition = down.position
                        var lastEventTime = down.uptimeMillis
                        var totalMove = 0f
                        var maxPointers = 1
                        var previousCount = 1
                        var twoFingerCenter: Offset? = null

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) {
                                lastEventTime = event.changes.firstOrNull()?.uptimeMillis ?: lastEventTime
                                break
                            }
                            lastEventTime = pressed.first().uptimeMillis
                            maxPointers = max(maxPointers, pressed.size)

                            if (pressed.size >= 2) {
                                if (primaryHeld) {
                                    vm.mouseUp(primary)
                                    primaryHeld = false
                                }
                                val center = pressed.fold(Offset.Zero) { acc, change ->
                                    acc + change.position
                                } / pressed.size.toFloat()
                                twoFingerCenter?.let { previous ->
                                    val delta = center - previous
                                    if (abs(delta.y) > 1f) {
                                        vm.scroll(delta.y / 30f)
                                        totalMove += abs(delta.y)
                                    }
                                    if (abs(delta.x) > 1f) totalMove += abs(delta.x)
                                }
                                twoFingerCenter = center
                                pressed.forEach { it.consume() }
                            } else {
                                val change = pressed.first()
                                if (previousCount >= 2) lastPosition = change.position
                                twoFingerCenter = null
                                val delta = change.position - lastPosition
                                if (delta.getDistance() > 0.1f) {
                                    vm.move(
                                        delta.x * settings.sensitivity,
                                        delta.y * settings.sensitivity,
                                    )
                                    totalMove += delta.getDistance()
                                }
                                lastPosition = change.position
                                change.consume()
                            }
                            previousCount = pressed.size
                        }

                        if (primaryHeld) vm.mouseUp(primary)

                        val duration = lastEventTime - down.uptimeMillis
                        if (totalMove < viewConfiguration.touchSlop) {
                            when {
                                maxPointers >= 2 -> {
                                    vibrate()
                                    vm.click(secondary)
                                }
                                duration > 450 -> {
                                    vibrate()
                                    vm.click(secondary)
                                }
                                isSecondTap -> vibrate() // кнопка уже нажата и отпущена = клик
                                else -> {
                                    vibrate()
                                    vm.click(primary)
                                }
                            }
                            lastTapTime = lastEventTime
                        } else {
                            lastTapTime = 0
                        }
                    }
                },
        ) {
            Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Default.TouchApp,
                    contentDescription = null,
                    modifier = Modifier.size(52.dp),
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                )
                Text(
                    if (settings.tiltEnabled) "Наклон включён: наклоняйте телефон" else "Площадь тачпада",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { vm.click(primary) },
                modifier = Modifier.weight(1f).height(64.dp),
                shape = RoundedCornerShape(18.dp),
            ) {
                Text(primaryLabel, style = MaterialTheme.typography.titleMedium)
            }
            Button(
                onClick = { vm.click(secondary) },
                modifier = Modifier.weight(1f).height(64.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Text(secondaryLabel, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun TiltControl(enabled: Boolean, sensitivity: Float, onMove: (Float, Float) -> Unit) {
    val context = LocalContext.current
    val roll = remember { mutableFloatStateOf(Float.NaN) }
    val pitch = remember { mutableFloatStateOf(Float.NaN) }
    val baseRoll = remember { mutableFloatStateOf(Float.NaN) }
    val basePitch = remember { mutableFloatStateOf(Float.NaN) }

    DisposableEffect(enabled) {
        if (!enabled) return@DisposableEffect onDispose { }
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensor == null) return@DisposableEffect onDispose { }

        baseRoll.floatValue = Float.NaN
        basePitch.floatValue = Float.NaN
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val r = Math.toDegrees(atan2(x.toDouble(), z.toDouble())).toFloat()
                val p = Math.toDegrees(
                    atan2(-y.toDouble(), sqrt((x * x + z * z).toDouble())),
                ).toFloat()
                if (baseRoll.floatValue.isNaN()) {
                    baseRoll.floatValue = r
                    basePitch.floatValue = p
                }
                roll.floatValue = r - baseRoll.floatValue
                pitch.floatValue = p - basePitch.floatValue
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { manager.unregisterListener(listener) }
    }

    LaunchedEffect(enabled, sensitivity) {
        while (enabled) {
            delay(16)
            val dx = deadband(roll.floatValue, 4f) * sensitivity * 0.35f
            val dy = deadband(pitch.floatValue, 4f) * sensitivity * 0.35f
            if (dx != 0f || dy != 0f) onMove(dx, dy)
        }
    }
}

private fun deadband(value: Float, dead: Float): Float = when {
    value.isNaN() -> 0f
    value > dead -> value - dead
    value < -dead -> value + dead
    else -> 0f
}
