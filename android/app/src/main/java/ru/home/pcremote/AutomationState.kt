package ru.home.pcremote

data class ScheduleItem(
    val id: String,
    val name: String,
    val time: String,
    val days: String,
    val script: String,
    val enabled: Boolean = true,
)
