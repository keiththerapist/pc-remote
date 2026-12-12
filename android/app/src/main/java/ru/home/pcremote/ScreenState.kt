package ru.home.pcremote

import androidx.compose.ui.graphics.ImageBitmap

data class MonitorInfo(val index: Int, val width: Int, val height: Int, val primary: Boolean)

data class ScreenState(
    val monitors: List<MonitorInfo> = emptyList(),
    val currentMonitor: Int = 1,
    val quality: Int = 55,
    val scale: Float = 0.6f,
    val streaming: Boolean = false,
    val frame: ImageBitmap? = null,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val error: String? = null,
    val screenshotPath: String = "",
    val recordPath: String = "",
    val brightness: Int = -1,
)
