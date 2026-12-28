package com.example.ui.vault

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.data.VaultRepository

@Composable
fun VaultDashboardScreen(repository: VaultRepository, onLogout: () -> Unit) {
    var selectedTab by remember { mutableStateOf(0) }
    val items = listOf("Photos", "Videos", "Albums", "Cloud", "Settings")
    val icons = listOf(Icons.Default.Image, Icons.Default.VideoLibrary, Icons.Default.Folder, Icons.Default.Cloud, Icons.Default.Settings)

    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF1E293B)) {
                items.forEachIndexed { index, item ->
                    NavigationBarItem(
                        icon = { Icon(imageVector = icons[index], contentDescription = item, tint = if (selectedTab == index) Color(0xFF38BDF8) else Color(0xFF94A3B8)) },
                        label = { Text(item, color = if (selectedTab == index) Color(0xFF38BDF8) else Color(0xFF94A3B8)) },
                        selected = selectedTab == index,
                        onClick = { selectedTab = index }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> PhotosScreen(repository)
                1 -> VideosScreen(repository)
                2 -> AlbumsScreen(repository)
                3 -> CloudBackupScreen()
                4 -> SettingsScreen(onLogout)
            }
        }
    }
}
