package com.openping.app

import android.app.Activity
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import com.openping.app.ui.MainViewModel
import com.openping.app.ui.screens.DashboardScreen
import com.openping.app.ui.screens.LauncherScreen
import com.openping.app.ui.screens.RelaysScreen
import com.openping.app.ui.screens.SettingsLimitationsScreen
import com.openping.app.ui.theme.CardSurface
import com.openping.app.ui.theme.NeonGreen
import com.openping.app.ui.theme.ObsidianBg
import com.openping.app.ui.theme.OpenPingTheme
import com.openping.app.ui.theme.TextMuted

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            OpenPingTheme {
                OpenPingRoot()
            }
        }
    }
}

private data class NavTab(val label: String, val icon: ImageVector)

@Composable
private fun OpenPingRoot(vm: MainViewModel = viewModel()) {
    val tabs = listOf(
        NavTab("Boost", Icons.Default.Dashboard),
        NavTab("Relays", Icons.Default.Public),
        NavTab("Games", Icons.Default.SportsEsports),
        NavTab("Info", Icons.Default.Tune)
    )
    var selectedTab by remember { mutableIntStateOf(0) }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            vm.continueWithRelayAnyway {}
        }
    }

    val requestVpnPermission: () -> Unit = {
        val intent = VpnService.prepare(vm.getApplication())
        if (intent != null) {
            vpnPermissionLauncher.launch(intent)
        }
    }

    Scaffold(
        containerColor = ObsidianBg,
        bottomBar = {
            NavigationBar(containerColor = CardSurface) {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = NeonGreen,
                            selectedTextColor = NeonGreen,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted,
                            indicatorColor = NeonGreen.copy(alpha = 0.14f)
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        val modifier = Modifier.padding(innerPadding)
        when (selectedTab) {
            0 -> androidx.compose.foundation.layout.Box(modifier) {
                DashboardScreen(vm, requestVpnPermission)
            }
            1 -> androidx.compose.foundation.layout.Box(modifier) {
                RelaysScreen(vm)
            }
            2 -> androidx.compose.foundation.layout.Box(modifier) {
                LauncherScreen(vm, requestVpnPermission)
            }
            3 -> androidx.compose.foundation.layout.Box(modifier) {
                SettingsLimitationsScreen(vm)
            }
        }
    }
}
