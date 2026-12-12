package ru.home.pcremote

data class DiskInfo(val name: String, val total: Long, val used: Long, val percent: Float)

data class TemperatureInfo(val name: String, val value: Float)

data class BatteryInfo(val percent: Int, val plugged: Boolean)

data class MacInfo(val name: String, val mac: String, val ip: String)

data class SystemInfo(
    val cpu: Float = 0f,
    val ramUsed: Long = 0,
    val ramTotal: Long = 0,
    val ramPercent: Float = 0f,
    val disks: List<DiskInfo> = emptyList(),
    val netDown: Long = 0,
    val netUp: Long = 0,
    val temps: List<TemperatureInfo> = emptyList(),
    val battery: BatteryInfo? = null,
    val timerAction: String = "",
    val timerSeconds: Long = 0,
    val macs: List<MacInfo> = emptyList(),
)
