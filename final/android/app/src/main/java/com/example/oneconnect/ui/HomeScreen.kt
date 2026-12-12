package com.example.oneconnect.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.oneconnect.viewmodel.HealthUiState

enum class OneConnectTab(val title: String, val icon: ImageVector) {
    Explore("Explore", AppIcons.Explore),
    Messages("Messages", AppIcons.Messages),
    Help("Help", AppIcons.Help)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    health: HealthUiState,
    selectedTab: OneConnectTab,
    onSelectTab: (OneConnectTab) -> Unit,
    navigationEnabled: Boolean,
    onRetry: () -> Unit,
    onLogOut: () -> Unit,
    content: @Composable () -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth().statusBarsPadding()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "OneConnect",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge
                        )
                        ConnectionIndicator(
                            isConnected = health is HealthUiState.Success,
                            checking = health is HealthUiState.Loading
                        )
                        TextButton(onClick = onLogOut, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text("Log out")
                        }
                    }
                    if (health is HealthUiState.Error || health is HealthUiState.Offline) {
                        TextButton(
                            onClick = onRetry,
                            modifier = Modifier.align(Alignment.End).padding(end = 10.dp)
                        ) {
                            Text("Retry connection")
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        },
        bottomBar = {
            if (!WindowInsets.isImeVisible) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        OneConnectTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = tab == selectedTab,
                                onClick = { onSelectTab(tab) },
                                enabled = navigationEnabled,
                                icon = { Icon(tab.icon, contentDescription = null) },
                                label = { Text(tab.title) }
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            content()
        }
    }
}

@Composable
internal fun ConnectionIndicator(
    isConnected: Boolean,
    modifier: Modifier = Modifier,
    checking: Boolean = false
) {
    StatusPill(
        label = when {
            checking -> "Checking..."
            isConnected -> "Connected"
            else -> "Not connected"
        },
        active = isConnected,
        modifier = modifier,
        checking = checking
    )
}
