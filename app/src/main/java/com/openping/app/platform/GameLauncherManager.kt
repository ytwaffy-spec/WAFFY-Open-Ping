package com.openping.app.platform

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.openping.app.core.model.GameEntry

/**
 * Handles Android 11+ safe package visibility, installed game discovery,
 * and standard launcher intents (no hooking, overlays, or modification).
 */
class GameLauncherManager(private val context: Context) {
    private val pm: PackageManager = context.packageManager

    fun isInstalled(packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun discoverInstalledApps(gamesOnly: Boolean = false): List<GameEntry> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }

        return resolved
            .mapNotNull { info ->
                val appInfo = info.activityInfo?.applicationInfo ?: return@mapNotNull null
                if (appInfo.packageName == context.packageName) return@mapNotNull null
                val isGameCategory = appInfo.category == ApplicationInfo.CATEGORY_GAME
                if (gamesOnly && !isGameCategory) return@mapNotNull null
                GameEntry(
                    packageName = appInfo.packageName,
                    displayName = pm.getApplicationLabel(appInfo).toString(),
                    isInstalled = true,
                    isPreset = appInfo.packageName == GameEntry.BRAWL_STARS_PACKAGE,
                    isBrawlStarsSafeProfile = appInfo.packageName == GameEntry.BRAWL_STARS_PACKAGE,
                    autoVpnEnabled = appInfo.packageName != GameEntry.BRAWL_STARS_PACKAGE
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.displayName.lowercase() }
    }

    fun launchGame(packageName: String): Boolean {
        val intent = pm.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
