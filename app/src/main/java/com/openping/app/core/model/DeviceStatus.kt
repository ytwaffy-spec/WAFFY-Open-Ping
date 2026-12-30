package com.openping.app.core.model

enum class ThermalLevel(val label: String) {
    NONE("Nominal"),
    LIGHT("Warm"),
    MODERATE("Moderate"),
    SEVERE("Hot"),
    CRITICAL("Critical"),
    EMERGENCY("Emergency"),
    SHUTDOWN("Shutdown"),
    UNSUPPORTED("Unavailable")
}

data class DeviceStatus(
    val thermalLevel: ThermalLevel = ThermalLevel.UNSUPPORTED,
    val batteryPercent: Int = -1,
    val isCharging: Boolean = false,
    val isPowerSaveMode: Boolean = false,
    val availableRamMb: Long = -1,
    val totalRamMb: Long = -1,
    val isLowMemory: Boolean = false,
    val openPingCpuMs: Long = 0L,
    val gameModeLabel: String = "Checking...",
    val dndPermissionGranted: Boolean = false,
    val hasActiveNetwork: Boolean = false,
    val networkTransport: String = "None"
)
