package com.openping.app.core.model

data class GameEntry(
    val packageName: String,
    val displayName: String,
    val isInstalled: Boolean,
    val isPreset: Boolean = false,
    val isBrawlStarsSafeProfile: Boolean = false,
    val autoVpnEnabled: Boolean = false
) {
    companion object {
        const val BRAWL_STARS_PACKAGE = "com.supercell.brawlstars"
    }
}
