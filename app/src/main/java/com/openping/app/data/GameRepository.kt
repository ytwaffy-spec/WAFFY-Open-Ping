package com.openping.app.data

import android.content.Context
import com.openping.app.core.model.GameEntry
import com.openping.app.platform.GameLauncherManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class GameRepository(
    context: Context,
    private val launcherManager: GameLauncherManager
) {
    private val prefs = context.getSharedPreferences("openping_games", Context.MODE_PRIVATE)

    private val _games = MutableStateFlow(loadGames())
    val games: StateFlow<List<GameEntry>> = _games.asStateFlow()

    private val _selectedPackage = MutableStateFlow(
        prefs.getString(KEY_SELECTED_PKG, GameEntry.BRAWL_STARS_PACKAGE) ?: GameEntry.BRAWL_STARS_PACKAGE
    )
    val selectedPackage: StateFlow<String> = _selectedPackage.asStateFlow()

    private fun loadGames(): List<GameEntry> {
        val installed = launcherManager.discoverInstalledApps()
        val brawlInstalled = launcherManager.isInstalled(GameEntry.BRAWL_STARS_PACKAGE)
        val brawlEntry = GameEntry(
            packageName = GameEntry.BRAWL_STARS_PACKAGE,
            displayName = "Brawl Stars",
            isInstalled = brawlInstalled,
            isPreset = true,
            isBrawlStarsSafeProfile = true,
            // Safe default: Brawl Stars plays Direct unless user explicitly opts into a faster relay.
            autoVpnEnabled = false
        )

        val savedRaw = prefs.getString(KEY_SAVED_GAMES, null)
        val savedList = mutableListOf<GameEntry>()
        if (savedRaw != null) {
            try {
                val arr = JSONArray(savedRaw)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val pkg = obj.getString("pkg")
                    if (pkg == GameEntry.BRAWL_STARS_PACKAGE) {
                        savedList.add(brawlEntry.copy(autoVpnEnabled = obj.optBoolean("autoVpn", false)))
                    } else {
                        savedList.add(
                            GameEntry(
                                packageName = pkg,
                                displayName = obj.getString("name"),
                                isInstalled = installed.any { it.packageName == pkg } || launcherManager.isInstalled(pkg),
                                isPreset = false,
                                isBrawlStarsSafeProfile = false,
                                autoVpnEnabled = obj.optBoolean("autoVpn", true)
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                // Fall back to preset.
            }
        }

        if (savedList.none { it.packageName == GameEntry.BRAWL_STARS_PACKAGE }) {
            savedList.add(0, brawlEntry)
        }
        return savedList
    }

    private fun persist(list: List<GameEntry>) {
        val arr = JSONArray()
        list.forEach { g ->
            arr.put(
                JSONObject().apply {
                    put("pkg", g.packageName)
                    put("name", g.displayName)
                    put("autoVpn", g.autoVpnEnabled)
                }
            )
        }
        prefs.edit().putString(KEY_SAVED_GAMES, arr.toString()).apply()
    }

    fun selectGame(packageName: String) {
        _selectedPackage.value = packageName
        prefs.edit().putString(KEY_SELECTED_PKG, packageName).apply()
    }

    fun addGame(entry: GameEntry) {
        if (_games.value.any { it.packageName == entry.packageName }) return
        val updated = _games.value + entry
        _games.value = updated
        persist(updated)
    }

    fun toggleAutoVpn(packageName: String, enabled: Boolean) {
        val updated = _games.value.map {
            if (it.packageName == packageName) it.copy(autoVpnEnabled = enabled) else it
        }
        _games.value = updated
        persist(updated)
    }

    fun refreshInstalledStates() {
        _games.value = _games.value.map {
            it.copy(isInstalled = launcherManager.isInstalled(it.packageName))
        }
    }

    fun selectedGame(): GameEntry? =
        _games.value.firstOrNull { it.packageName == _selectedPackage.value } ?: _games.value.firstOrNull()

    companion object {
        private const val KEY_SELECTED_PKG = "selected_game_pkg"
        private const val KEY_SAVED_GAMES = "saved_games_json"
    }
}
