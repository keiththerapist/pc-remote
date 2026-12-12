package ru.home.pcremote

data class WindowInfo(val hwnd: Long, val title: String, val minimized: Boolean)

data class ProcessInfo(val pid: Int, val name: String, val memory: Long, val cpu: Double)
