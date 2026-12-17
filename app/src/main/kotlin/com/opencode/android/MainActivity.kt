package com.opencode.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppEnv.init(this)
        Setup.refresh()
        ChatState.initFromPrefs()
        McpManager.reload()
        enableEdgeToEdge()
        setContent {
            OpenCodeTheme {
                OpenCodeApp()
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            OpenCodeServer.stop()
        }
        super.onDestroy()
    }
}

@Composable
internal fun OpenCodeApp() {
    // Open Setup first when not yet installed; jump straight to Chat once OpenCode is ready.
    // Tabs: 0 Chat, 1 MCP, 2 Setup
    var tab by remember { mutableIntStateOf(if (Setup.opencodeReady) 0 else 2) }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Ic.Chat, contentDescription = "Chat") },
                    label = { Text("Chat") },
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Ic.Plug, contentDescription = "MCP") },
                    label = { Text("MCP") },
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = { Icon(Ic.Build, contentDescription = "Setup") },
                    label = { Text("Setup") },
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (tab) {
                0 -> ChatScreen(onOpenSetup = { tab = 2 })
                1 -> McpScreen()
                else -> SetupScreen(onOpenChat = { tab = 0 })
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun OpenCodeSetupPreview() {
    OpenCodeTheme {
        SetupScreen(onOpenChat = {})
    }
}
