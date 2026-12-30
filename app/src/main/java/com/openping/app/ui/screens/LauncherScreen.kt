package com.openping.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openping.app.ui.MainViewModel
import com.openping.app.ui.theme.CardBorder
import com.openping.app.ui.theme.CardSurface
import com.openping.app.ui.theme.NeonGreen
import com.openping.app.ui.theme.ObsidianBg
import com.openping.app.ui.theme.TextMuted
import com.openping.app.ui.theme.TextPrimary
import com.openping.app.ui.theme.WarningAmber

@Composable
fun LauncherScreen(
    vm: MainViewModel,
    onRequestVpnPermission: () -> Unit
) {
    val games by vm.games.collectAsState()
    val selectedPkg by vm.selectedGamePkg.collectAsState()
    var showPicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Game Launcher", color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Standard Android launch intents · zero hooking", color = TextMuted, fontSize = 12.sp)
            }
            IconButton(onClick = { showPicker = true }) {
                Icon(Icons.Default.Add, contentDescription = "Add game", tint = NeonGreen)
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(games, key = { it.packageName }) { game ->
                val isSelected = game.packageName == selectedPkg
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CardSurface)
                        .border(1.dp, if (isSelected) NeonGreen else CardBorder, RoundedCornerShape(14.dp))
                        .clickable { vm.gameRepo.selectGame(game.packageName) }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(game.displayName, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (game.isInstalled) game.packageName else "Not installed on device",
                                color = if (game.isInstalled) TextMuted else WarningAmber,
                                fontSize = 11.sp
                            )
                        }
                        Button(
                            onClick = {
                                vm.gameRepo.selectGame(game.packageName)
                                vm.startBoostAndPlay(onRequestVpnPermission)
                            },
                            enabled = game.isInstalled,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonGreen, contentColor = Color(0xFF04140C))
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Text("PLAY", fontWeight = FontWeight.Bold)
                        }
                    }

                    if (game.isBrawlStarsSafeProfile) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Shield, contentDescription = null, tint = NeonGreen)
                            Text(
                                text = "Fair-Play Safe Profile: Direct play default avoids unnecessary IP hopping.",
                                color = NeonGreen,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-activate VPN on launch", color = TextMuted, fontSize = 12.sp)
                        Switch(
                            checked = game.autoVpnEnabled,
                            onCheckedChange = { vm.gameRepo.toggleAutoVpn(game.packageName, it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF04140C), checkedTrackColor = NeonGreen)
                        )
                    }
                }
            }
        }
    }

    if (showPicker) {
        val discovered = remember { vm.launcherManager.discoverInstalledApps(gamesOnly = false) }
        AlertDialog(
            onDismissRequest = { showPicker = false },
            containerColor = CardSurface,
            title = { Text("Add Installed Game", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(discovered, key = { it.packageName }) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(ObsidianBg)
                                .clickable {
                                    vm.gameRepo.addGame(app)
                                    showPicker = false
                                }
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(app.displayName, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(app.packageName, color = TextMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showPicker = false }) { Text("Close") }
            }
        )
    }
}
