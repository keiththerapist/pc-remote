package ru.home.pcremote

data class MediaInfo(
    val title: String = "",
    val artist: String = "",
    val playing: Boolean = false,
    val position: Int = 0,
    val duration: Int = 0,
    val cover: String = "",
)

data class AudioApp(
    val id: String,
    val name: String,
    val volume: Int,
    val muted: Boolean,
)

data class AudioDevice(val id: String, val name: String)

data class AudioInfo(
    val master: Int = 0,
    val muted: Boolean = false,
    val micMuted: Boolean = false,
    val apps: List<AudioApp> = emptyList(),
    val devices: List<AudioDevice> = emptyList(),
    val defaultDevice: String = "",
)
