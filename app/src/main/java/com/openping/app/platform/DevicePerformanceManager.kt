package com.openping.app.platform

import android.app.ActivityManager
import android.app.GameManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import com.openping.app.core.model.DeviceStatus
import com.openping.app.core.model.ThermalLevel

/**
 * Non-root Android device performance & readiness monitor.
 * Uses only documented public APIs with graceful fallbacks on older OS versions.
 */
class DevicePerformanceManager(private val context: Context) {
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun readStatus(targetPackage: String?): DeviceStatus {
        val (batteryPct, charging) = readBattery()
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val (hasNet, transport) = readNetworkInfo()

        return DeviceStatus(
            thermalLevel = readThermalLevel(),
            batteryPercent = batteryPct,
            isCharging = charging,
            isPowerSaveMode = powerManager.isPowerSaveMode,
            availableRamMb = memInfo.availMem / (1024L * 1024L),
            totalRamMb = memInfo.totalMem / (1024L * 1024L),
            isLowMemory = memInfo.lowMemory,
            openPingCpuMs = Process.getElapsedCpuTime(),
            gameModeLabel = readGameModeLabel(targetPackage),
            dndPermissionGranted = notificationManager.isNotificationPolicyAccessGranted,
            hasActiveNetwork = hasNet,
            networkTransport = transport
        )
    }

    private fun readThermalLevel(): ThermalLevel {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return ThermalLevel.UNSUPPORTED
        return when (powerManager.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> ThermalLevel.NONE
            PowerManager.THERMAL_STATUS_LIGHT -> ThermalLevel.LIGHT
            PowerManager.THERMAL_STATUS_MODERATE -> ThermalLevel.MODERATE
            PowerManager.THERMAL_STATUS_SEVERE -> ThermalLevel.SEVERE
            PowerManager.THERMAL_STATUS_CRITICAL -> ThermalLevel.CRITICAL
            PowerManager.THERMAL_STATUS_EMERGENCY -> ThermalLevel.EMERGENCY
            PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalLevel.SHUTDOWN
            else -> ThermalLevel.UNSUPPORTED
        }
    }

    private fun readBattery(): Pair<Int, Boolean> {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return -1 to false
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return pct to charging
    }

    private fun readNetworkInfo(): Pair<Boolean, String> {
        val active = connectivityManager.activeNetwork ?: return false to "Offline"
        val caps = connectivityManager.getNetworkCapabilities(active) ?: return false to "Offline"
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Other"
        }
        return hasInternet to transport
    }

    private fun readGameModeLabel(targetPackage: String?): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return "Android 12+ required"
        return try {
            val gm = context.getSystemService(GameManager::class.java) ?: return "Unavailable"
            val mode = when (gm.getGameMode()) {
                GameManager.GAME_MODE_PERFORMANCE -> "Performance"
                GameManager.GAME_MODE_BATTERY -> "Battery"
                GameManager.GAME_MODE_STANDARD -> "Standard"
                else -> "Standard / OS-managed"
            }
            if (targetPackage.isNullOrBlank()) mode else "$mode (per-game mode is OS-managed)"
        } catch (_: SecurityException) {
            "Managed by OS"
        } catch (_: Exception) {
            "Unavailable"
        }
    }

    fun tryEnableDndIfPermitted(): Boolean {
        if (!notificationManager.isNotificationPolicyAccessGranted) return false
        return try {
            notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openDndSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openDisplaySettings() {
        val intent = Intent(Settings.ACTION_DISPLAY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
