package com.opencode.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SetupScreen(
    onOpenChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val abiProblem = remember { AppEnv.abiProblem() }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header row matching screenshot style
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Ic.Logo,
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(34.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("OpenCode Environment", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                val sub = when {
                    Setup.opencodeReady && OpenCodeServer.running -> "Server running on 127.0.0.1:${OpenCodeServer.port}"
                    Setup.opencodeReady -> "Ubuntu + Node.js + OpenCode ready"
                    else -> "PRoot Ubuntu 22.04 · 11+ Free Models"
                }
                Text(sub, fontSize = 12.sp, color = cs.onSurfaceVariant)
            }
            if (Setup.opencodeReady) {
                Button(
                    onClick = onOpenChat,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(Ic.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Chat", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (abiProblem != null) {
            SectionCard(borderColor = ErrRed) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Ic.Warning, contentDescription = null, tint = ErrRed, modifier = Modifier.size(20.dp))
                    Text(abiProblem, fontSize = 13.sp, color = cs.onSurface)
                }
            }
        }

        // Live progress banner (matches screenshot Unpacking Ubuntu progress card)
        if (Setup.busy) {
            SectionCard(borderColor = cs.primary.copy(alpha = 0.55f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Ic.Hourglass, contentDescription = null, tint = WarnOrange, modifier = Modifier.size(18.dp))
                    Text(
                        text = Setup.progress.ifEmpty { "Working..." },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    if (Setup.cancellable) {
                        TextButton(
                            onClick = { Setup.cancel() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text("Cancel", color = ErrRed, fontSize = 12.sp)
                        }
                    }
                }
                val frac = Setup.progressFraction
                if (frac >= 0f) {
                    LinearProgressIndicator(
                        progress = { frac },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = LimeButton,
                        trackColor = cs.surfaceVariant,
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = LimeButton,
                        trackColor = cs.surfaceVariant,
                    )
                }
            }
        } else if (Setup.progress.isNotEmpty()) {
            val isErr = Setup.progress.startsWith("Failed") || Setup.progress.startsWith("Cancelled")
            Text(
                text = Setup.progress,
                fontSize = 12.sp,
                color = if (isErr) ErrRed else OkGreenText,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        // Install Steps Card (1. Ubuntu, 2. Node.js, 3. OpenCode)
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Install", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                if (!Setup.opencodeReady) {
                    TextButton(
                        enabled = !Setup.busy && abiProblem == null,
                        onClick = { Setup.installAll { OpenCodeServer.startAsync() } },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("Install all", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            InstallStepRow(
                number = 1,
                title = "Ubuntu",
                subtitle = "A small Linux system (about 30 MB)",
                done = Setup.rootfsReady,
                actionLabel = "Download",
                actionIcon = Ic.Download,
                enabled = !Setup.busy && abiProblem == null,
                showAction = !Setup.rootfsReady,
                onAction = { Setup.installRootfs() },
            )

            InstallStepRow(
                number = 2,
                title = "Node.js",
                subtitle = "Official binary download (fast, no apt)",
                done = Setup.nodeReady,
                actionLabel = if (Setup.nodeReady) "Reinstall" else "Install",
                actionIcon = if (Setup.nodeReady) Ic.Refresh else Ic.Download,
                enabled = !Setup.busy && Setup.rootfsReady && abiProblem == null,
                showAction = true,
                onAction = { Setup.installNode() },
            )

            InstallStepRow(
                number = 3,
                title = "OpenCode",
                subtitle = buildString {
                    append("Open-source coding agent")
                    if (Setup.opencodeVersion.isNotEmpty()) append(" (${Setup.opencodeVersion})")
                },
                done = Setup.opencodeReady,
                actionLabel = if (Setup.opencodeReady) "Reinstall" else "Install",
                actionIcon = if (Setup.opencodeReady) Ic.Refresh else Ic.Download,
                enabled = !Setup.busy && Setup.nodeReady && abiProblem == null,
                showAction = true,
                onAction = { Setup.installOpenCode { OpenCodeServer.startAsync() } },
            )
        }

        // Local Server & Reference Links Card
        SectionCard {
            Text("OpenCode Server & Sources", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val dotColor = when {
                    OpenCodeServer.running -> OkGreen
                    OpenCodeServer.starting -> WarnOrange
                    else -> cs.onSurfaceVariant
                }
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = when {
                        OpenCodeServer.running -> "Running · 127.0.0.1:${OpenCodeServer.port}"
                        OpenCodeServer.starting -> "Starting server..."
                        Setup.opencodeReady -> "Stopped"
                        else -> "Waiting for installation"
                    },
                    fontSize = 13.sp,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (Setup.opencodeReady) {
                    OutlinedButton(
                        enabled = !Setup.busy && !OpenCodeServer.starting,
                        onClick = {
                            if (OpenCodeServer.running) OpenCodeServer.restartAsync()
                            else OpenCodeServer.startAsync()
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = if (OpenCodeServer.running) Ic.Refresh else Ic.Play,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(if (OpenCodeServer.running) "Restart" else "Start", fontSize = 12.sp)
                    }
                }
            }
            if (OpenCodeServer.lastError.isNotEmpty()) {
                Text(OpenCodeServer.lastError, fontSize = 12.sp, color = ErrRed)
            }
            HorizontalDivider(color = cs.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { AppEnv.openUrl(ctx, Setup.OPENCODE_REPO_URL) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(Ic.Link, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("anomalyco/opencode", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = { AppEnv.openUrl(ctx, Setup.ROOTFS_RELEASE_URL) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(Ic.Link, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("antigem rootfs-v2", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        // Maintenance Card
        if (Setup.rootfsReady) {
            SectionCard {
                Text("Maintenance", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(
                    "Use Repair if apt/dpkg is interrupted, or Delete to remove the Ubuntu rootfs.",
                    fontSize = 12.sp,
                    color = cs.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        enabled = !Setup.busy,
                        onClick = { Setup.repairDpkg() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Ic.Build, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Repair", fontSize = 13.sp)
                    }
                    OutlinedButton(
                        enabled = !Setup.busy,
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrRed),
                    ) {
                        Icon(Ic.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Delete", fontSize = 13.sp)
                    }
                }
            }
        }

        // Live Terminal Drawer (matching Screenshots 2 & 3)
        TerminalLogCard()
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Ubuntu environment?") },
            text = { Text("This deletes the installed Ubuntu rootfs, Node.js, and OpenCode binary from app storage.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        Setup.deleteRootfs()
                    },
                ) {
                    Text("Delete", color = ErrRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun InstallStepRow(
    number: Int,
    title: String,
    subtitle: String,
    done: Boolean,
    actionLabel: String,
    actionIcon: ImageVector,
    enabled: Boolean,
    showAction: Boolean,
    onAction: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (done) {
            Icon(
                imageVector = Ic.Check,
                contentDescription = "Done",
                tint = OkGreen,
                modifier = Modifier.size(26.dp),
            )
        } else {
            Box(
                modifier = Modifier.size(26.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = number.toString(),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = cs.onSurfaceVariant,
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(subtitle, fontSize = 12.sp, color = cs.onSurfaceVariant, lineHeight = 16.sp)
        }

        if (showAction) {
            if (done) {
                OutlinedButton(
                    onClick = onAction,
                    enabled = enabled,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(actionIcon, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(actionLabel, fontSize = 13.sp)
                }
            } else {
                Button(
                    onClick = onAction,
                    enabled = enabled,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LimeButton,
                        contentColor = LimeInk,
                        disabledContainerColor = cs.surfaceVariant,
                        disabledContentColor = cs.onSurfaceVariant,
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(actionIcon, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(actionLabel, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun TerminalLogCard() {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val lines = Runner.log.toList()
    val listState = rememberLazyListState()

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) {
            listState.scrollToItem(lines.lastIndex)
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, cs.outlineVariant, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        color = TerminalBg,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1A1C26))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Ic.Terminal, contentDescription = null, tint = TerminalFg, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Terminal", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TerminalFg, modifier = Modifier.weight(1f))
                IconButton(
                    onClick = { AppEnv.copyText(ctx, "Terminal log", lines.joinToString("\n")) },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(Ic.Copy, contentDescription = "Copy", tint = TerminalMuted, modifier = Modifier.size(15.dp))
                }
                IconButton(
                    onClick = { Runner.clearLog() },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(Ic.Delete, contentDescription = "Clear", tint = TerminalMuted, modifier = Modifier.size(15.dp))
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 230.dp)
                    .padding(10.dp),
            ) {
                if (lines.isEmpty()) {
                    Text(
                        text = "[ready] Tap Download on Step 1 to install Ubuntu, Node.js, and OpenCode.",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        color = TerminalMuted,
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        items(lines) { line ->
                            val color = when {
                                line.contains("ready", ignoreCase = true) ||
                                    line.contains("OK") ||
                                    line.contains("installed", ignoreCase = true) -> OkGreenText
                                line.contains("failed", ignoreCase = true) ||
                                    line.contains("error", ignoreCase = true) -> ErrRed
                                line.startsWith("[setup]") || line.startsWith("[server]") -> Color(0xFF7FA6FF)
                                else -> TerminalFg
                            }
                            Text(
                                text = line,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = color,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SectionCard(
    modifier: Modifier = Modifier,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}
