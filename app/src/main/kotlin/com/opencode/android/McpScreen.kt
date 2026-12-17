package com.opencode.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class McpEnvRow(val key: String, val value: String)

@Composable
internal fun McpScreen(modifier: Modifier = Modifier) {
    var route by remember { mutableStateOf("dashboard") }
    var selectedName by remember { mutableStateOf<String?>(null) }
    var editingName by remember { mutableStateOf<String?>(null) }
    var catalogPrefill by remember { mutableStateOf<McpCatalogEntry?>(null) }

    LaunchedEffect(Unit) {
        McpManager.reload()
        if (Setup.opencodeReady) McpManager.refreshOpenCodeStatus()
    }

    LaunchedEffect(Setup.opencodeReady) {
        if (Setup.opencodeReady) McpManager.refreshOpenCodeStatus()
    }

    Box(modifier = modifier.fillMaxSize()) {
        when (route) {
            "catalog" -> McpCatalogScreen(
                onBack = { route = "dashboard" },
                onEditCustom = {
                    catalogPrefill = null
                    editingName = null
                    selectedName = null
                    route = "editor"
                },
                onInstalled = { name ->
                    catalogPrefill = null
                    selectedName = name
                    route = "detail"
                },
            )

            "editor" -> McpEditorScreen(
                initialName = editingName,
                prefill = catalogPrefill,
                onBack = { catalogPrefill = null; route = if (selectedName != null) "detail" else "dashboard" },
                onSaved = { name ->
                    selectedName = name
                    route = "detail"
                },
            )

            "detail" -> {
                val name = selectedName
                if (name != null) {
                    McpDetailScreen(
                        name = name,
                        onBack = { route = "dashboard" },
                        onEdit = {
                            editingName = name
                            route = "editor"
                        },
                        onDeleted = {
                            selectedName = null
                            route = "dashboard"
                        },
                    )
                } else {
                    McpDashboard(
                        onOpen = { n ->
                            selectedName = n
                            route = "detail"
                        },
                        onCatalog = { route = "catalog" },
                        onAdd = {
                            editingName = null
                            catalogPrefill = null
                            route = "editor"
                        },
                        onLogs = { route = "logs" },
                    )
                }
            }

            "logs" -> McpLogsScreen(onBack = { route = "dashboard" })

            else -> McpDashboard(
                onOpen = { name ->
                    selectedName = name
                    route = "detail"
                },
                onCatalog = { route = "catalog" },
                onAdd = {
                    editingName = null
                    catalogPrefill = null
                    route = "editor"
                },
                onLogs = { route = "logs" },
            )
        }
    }
}

// ---------------------------------------------------------------- Dashboard

@Composable
private fun McpDashboard(
    onOpen: (String) -> Unit,
    onCatalog: () -> Unit,
    onAdd: () -> Unit,
    onLogs: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val servers = McpManager.servers
    val runtimes = McpManager.runtimes
    var refreshing by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Ic.Plug, contentDescription = null, tint = AccentLavender, modifier = Modifier.size(28.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("MCP Servers", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(
                    "Model Context Protocol · local STDIO & remote HTTP",
                    fontSize = 12.sp,
                    color = cs.onSurfaceVariant,
                )
            }
            OutlinedButton(
                onClick = onLogs,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(Ic.Terminal, contentDescription = "Logs", modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("Logs", fontSize = 12.sp)
            }
        }

        // Summary
        val connected = servers.count { (runtimes[it.name]?.conn == McpConn.CONNECTED) }
        val totalTools = servers.sumOf { runtimes[it.name]?.tools?.size ?: 0 }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatChip(value = servers.size.toString(), label = "Configured", modifier = Modifier.weight(1f))
            StatChip(value = connected.toString(), label = "Connected", color = OkGreen, modifier = Modifier.weight(1f))
            StatChip(value = totalTools.toString(), label = "Tools", color = AccentLavender, modifier = Modifier.weight(1f))
        }

        // Actions
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onAdd,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = LimeButton, contentColor = LimeInk),
            ) {
                Icon(Ic.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add server", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = onCatalog,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Ic.Sparkle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Catalog", fontSize = 13.sp)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = {
                    if (!refreshing) {
                        refreshing = true
                        McpManager.reload()
                        McpManager.refreshOpenCodeStatus()
                        McpManager.probeAll { refreshing = false }
                    }
                },
                enabled = !refreshing && !McpManager.busy,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            ) {
                if (refreshing) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Ic.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(if (refreshing) "Checking servers…" else "Probe all", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = { McpManager.restartOpenCode() },
                enabled = Setup.opencodeReady && !McpManager.busy,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Ic.Build, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Restart OpenCode", fontSize = 12.sp)
            }
        }

        if (McpManager.busy) {
            BusyCard()
        }
        if (McpManager.lastError.isNotEmpty()) {
            SectionCard(borderColor = ErrRed) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Ic.Warning, contentDescription = null, tint = ErrRed, modifier = Modifier.size(18.dp))
                    Text(McpManager.lastError, fontSize = 12.sp, color = cs.onSurface, modifier = Modifier.weight(1f))
                }
            }
        }

        if (servers.isEmpty()) {
            SectionCard {
                Text("No MCP servers yet", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(
                    "Add one by hand or install a free, open-source server from the catalog. " +
                        "Context7, Filesystem, Fetch and the Everything test server need no account.",
                    fontSize = 13.sp,
                    color = cs.onSurfaceVariant,
                    lineHeight = 18.sp,
                )
                Button(
                    onClick = onCatalog,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LimeButton, contentColor = LimeInk),
                ) {
                    Text("Open catalog", fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            Text(
                "INSTALLED SERVERS",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = cs.onSurfaceVariant,
                letterSpacing = 1.sp,
            )
            for (spec in servers) {
                val rt = McpManager.runtimeOf(spec.name)
                McpServerCard(
                    spec = spec,
                    rt = rt,
                    onOpen = { onOpen(spec.name) },
                    onToggle = { enabled ->
                        val err = McpManager.setDisabled(spec.name, !enabled)
                        if (err == null) {
                            Runner.append("[mcp] ${spec.name}: ${if (enabled) "enabled" else "disabled"} in opencode.json (restart OpenCode to apply)")
                        } else {
                            McpManager.lastError = err
                        }
                    },
                    onProbe = { McpManager.probe(spec.name) },
                )
            }
        }

        if (McpManager.openCodeRaw.isNotEmpty()) {
            SectionCard {
                Text("OpenCode's view", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    if (McpManager.openCodeChecked) "opencode mcp list" else "Not checked yet",
                    fontSize = 11.sp,
                    color = cs.onSurfaceVariant,
                )
                SelectionContainer {
                    Text(
                        text = McpManager.openCodeRaw,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = TerminalFg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(TerminalBg)
                            .padding(10.dp),
                    )
                }
            }
        }

        SettingsHint()
    }
}

@Composable
private fun SettingsHint() {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    SectionCard {
        Text("How it reaches the agent", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text(
            "Servers are registered in /root/.config/opencode/opencode.json (OpenCode v2 format: mcp.servers). " +
                "Restart OpenCode after changing servers. API keys are encrypted with the Android Keystore and only " +
                "{env:...} references are written to the config. The app passes those variables to opencode serve.",
            fontSize = 12.sp,
            color = cs.onSurfaceVariant,
            lineHeight = 17.sp,
        )
        TextButton(onClick = { AppEnv.openUrl(ctx, "https://opencode.ai/docs/mcp-servers/") }) {
            Icon(Ic.Link, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text("OpenCode MCP docs", fontSize = 12.sp)
        }
    }
}

@Composable
private fun StatChip(value: String, label: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    SectionCard(modifier = modifier) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = color)
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun McpServerCard(
    spec: McpServerSpec,
    rt: McpRuntime,
    onOpen: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onProbe: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val conn = if (spec.disabled) McpConn.DISABLED else rt.conn
    val (dot, label) = when (conn) {
        McpConn.CONNECTED -> OkGreen to "Connected"
        McpConn.FAILED -> ErrRed to "Failed"
        McpConn.NEEDS_AUTH -> WarnOrange to "Needs authentication"
        McpConn.DISABLED -> cs.onSurfaceVariant to "Disabled"
        McpConn.UNKNOWN -> WarnOrange to if (rt.probing) "Checking…" else "Not verified"
    }
    SectionCard(borderColor = if (conn == McpConn.CONNECTED) OkGreen.copy(alpha = 0.55f) else cs.outlineVariant) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(if (rt.probing) WarnOrange else dot),
            )
            Text(spec.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (rt.probing) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            } else {
                Text(
                    text = label,
                    fontSize = 11.5.sp,
                    color = if (conn == McpConn.DISABLED) cs.onSurfaceVariant else dot,
                    fontWeight = FontWeight.Medium,
                )
            }
            Switch(
                checked = !spec.disabled,
                onCheckedChange = onToggle,
                modifier = Modifier.height(28.dp).width(44.dp),
            )
        }
        val subtitle = buildString {
            append(if (spec.transport == McpTransport.LOCAL) "local stdio" else "remote HTTP")
            if (spec.cwd.isNotBlank() && spec.transport == McpTransport.LOCAL) append(" · ${spec.cwd}")
            val count = rt.tools.size
            if (rt.conn == McpConn.CONNECTED) append(" · $count tool${if (count == 1) "" else "s"}")
        }
        Text(subtitle, fontSize = 11.5.sp, color = cs.onSurfaceVariant)
        SelectionContainer {
            Text(
                text = spec.commandLine(),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.5.sp,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (rt.detail.isNotEmpty() && conn != McpConn.DISABLED) {
            Text(
                text = rt.detail.take(220),
                fontSize = 11.5.sp,
                color = when (conn) {
                    McpConn.CONNECTED -> OkGreenText
                    McpConn.FAILED, McpConn.NEEDS_AUTH -> ErrRed
                    else -> cs.onSurfaceVariant
                },
                lineHeight = 15.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = onOpen,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text("Details & tools", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = onProbe,
                enabled = !rt.probing && !spec.disabled && !McpManager.busy,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Icon(Ic.Play, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
                Text("Probe", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun BusyCard() {
    val cs = MaterialTheme.colorScheme
    SectionCard(borderColor = cs.primary.copy(alpha = 0.55f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = LimeButton)
            Text(McpManager.busyLabel.ifEmpty { "Working…" }, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        }
        LinearProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = LimeButton,
            trackColor = cs.surfaceVariant,
        )
        val tail = McpManager.installLines.takeLast(4)
        if (tail.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(TerminalBg)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (line in tail) {
                    Text(line, fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, color = TerminalFg, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Catalog

@Composable
private fun McpCatalogScreen(
    onBack: () -> Unit,
    onEditCustom: () -> Unit,
    onInstalled: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var pending by remember { mutableStateOf<McpCatalogEntry?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader(
            title = "MCP Catalog",
            subtitle = "Free & open-source servers",
            onBack = onBack,
        )

        Text(
            "Each card says exactly what it needs. Servers with no key run locally in Ubuntu; remote entries need internet. " +
                "Installing downloads packages inside the Ubuntu environment only.",
            fontSize = 12.sp,
            color = cs.onSurfaceVariant,
            lineHeight = 17.sp,
        )

        if (McpManager.busy) BusyCard()
        if (McpManager.lastError.isNotEmpty() && !McpManager.busy) {
            SectionCard(borderColor = ErrRed) {
                Text(McpManager.lastError, fontSize = 12.sp, color = ErrRed)
            }
        }

        for (entry in McpCatalog.entries) {
            val configured = McpManager.servers.firstOrNull { it.source == entry.id }
            CatalogCard(
                entry = entry,
                configured = configured,
                onAction = {
                    if (configured != null) onInstalled(configured.name) else pending = entry
                },
            )
        }

        OutlinedButton(
            onClick = onEditCustom,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Ic.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add a custom server", fontSize = 13.sp)
        }
    }

    pending?.let { entry ->
        InstallDialog(
            entry = entry,
            onDismiss = { pending = null },
            onInstall = { name, envValues ->
                pending = null
                McpManager.installEntry(entry, name, envValues) { _ -> }
            },
        )
    }
}

@Composable
private fun CatalogCard(
    entry: McpCatalogEntry,
    configured: McpServerSpec?,
    onAction: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(entry.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            if (configured != null) {
                Text("Configured", fontSize = 11.sp, color = OkGreenText, fontWeight = FontWeight.Medium)
            }
        }
        Text(entry.description, fontSize = 13.sp, color = cs.onSurface, lineHeight = 18.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            val chips = buildList {
                if (entry.free) add("Free")
                if (!entry.free) add("Check pricing")
                if (entry.needsAccount) add("Needs account")
                if (entry.envFields.any { it.required }) add("Needs API key")
                when (entry.install.kind) {
                    InstallKind.NPM -> add("npm")
                    InstallKind.PIP -> add("python")
                    InstallKind.NONE -> add(if (entry.transport == McpTransport.REMOTE) "remote" else "built-in")
                }
            }
            for (chip in chips.take(3)) MiniChip(chip)
        }
        Text(entry.notes, fontSize = 11.5.sp, color = cs.onSurfaceVariant, lineHeight = 16.sp)
        entry.envFields.filter { it.required }.forEach { f ->
            Text("Requires ${f.label}. ${f.hint}", fontSize = 11.5.sp, color = WarnOrange, lineHeight = 16.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            if (configured == null) {
                Button(
                    onClick = onAction,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LimeButton, contentColor = LimeInk),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(Ic.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("One-click install", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                OutlinedButton(
                    onClick = onAction,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(Ic.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Configured · manage", fontSize = 12.5.sp)
                }
            }
            if (entry.docsUrl.isNotBlank()) {
                OutlinedButton(
                    onClick = { AppEnv.openUrl(ctx, entry.docsUrl) },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(Ic.Link, contentDescription = "Docs", modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}

@Composable
private fun MiniChip(text: String) {
    val cs = MaterialTheme.colorScheme
    Text(
        text = text,
        fontSize = 10.5.sp,
        color = cs.onSurfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(cs.surfaceVariant)
            .padding(horizontal = 6.dp, vertical = 3.dp),
    )
}

@Composable
private fun InstallDialog(
    entry: McpCatalogEntry,
    onDismiss: () -> Unit,
    onInstall: (String, Map<String, String>) -> Unit,
) {
    var name by remember { mutableStateOf(entry.defaultName) }
    val values = remember { mutableStateListOf<Pair<String, String>>() }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(entry.id) {
        values.clear()
        for (field in entry.envFields) values.add(field.key to "")
    }

    AlertDialog(
        onDismissRequest = { if (!McpManager.busy) onDismiss() },
        title = { Text("Install ${entry.name}") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
            ) {
                Text(entry.description, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.lowercase().trim() },
                    label = { Text("Server name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val packages = entry.install.packages
                if (packages.isNotEmpty()) {
                    Text(
                        "Installs inside Ubuntu: ${entry.install.kind.name.lowercase()} ${packages.joinToString(", ")}",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (entry.remoteUrl.isNotBlank()) {
                    Text("Endpoint: ${entry.remoteUrl}", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
                entry.envFields.forEach { field ->
                    val idx = values.indexOfFirst { it.first == field.key }
                    val current = if (idx >= 0) values[idx].second else ""
                    OutlinedTextField(
                        value = current,
                        onValueChange = { v -> if (idx >= 0) values[idx] = field.key to v },
                        label = { Text(field.label + if (field.required) " (required)" else " (optional)") },
                        placeholder = { Text(if (field.secret) "stored encrypted" else "value") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (field.hint.isNotBlank()) {
                        Text(field.hint, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (entry.chromium) {
                    Text(
                        "After installing, open the server and use 'Download Chromium' before probing.",
                        fontSize = 11.5.sp,
                        color = WarnOrange,
                    )
                }
                if (entry.needsAccount) {
                    Text(
                        "Needs an external account/token that you provide. Nothing is sent anywhere else.",
                        fontSize = 11.5.sp,
                        color = WarnOrange,
                    )
                }
                if (error.isNotEmpty()) Text(error, fontSize = 12.sp, color = ErrRed)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !McpManager.busy,
                onClick = {
                    McpManager.validateName(name, null)?.let {
                        error = it
                        return@TextButton
                    }
                    for (field in entry.envFields) {
                        if (field.required) {
                            val v = values.firstOrNull { it.first == field.key }?.second.orEmpty()
                            if (v.isBlank()) {
                                error = "${field.label} is required."
                                return@TextButton
                            }
                        }
                    }
                    val payload = values.filter { it.first.isNotBlank() }.associate { it.first to it.second }
                    onInstall(name, payload)
                },
            ) {
                Text("Install", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

// ------------------------------------------------------------------- Detail

@Composable
private fun McpDetailScreen(
    name: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDeleted: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val spec = McpManager.specOf(name)
    val rt = McpManager.runtimeOf(name)
    var toolQuery by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmUninstall by remember { mutableStateOf(false) }
    val entry = McpCatalog.entry(spec?.source ?: "")

    LaunchedEffect(name) {
        McpManager.reload()
        if (McpManager.specOf(name)?.disabled == false && McpManager.runtimeOf(name).checkedAt == 0L) {
            McpManager.probe(name)
        }
    }

    if (spec == null) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ScreenHeader(title = "Server", subtitle = name, onBack = onBack)
            Text("This server is no longer configured.", color = cs.onSurfaceVariant)
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader(
            title = spec.name,
            subtitle = if (spec.transport == McpTransport.LOCAL) "Local STDIO server" else "Remote HTTP server",
            onBack = onBack,
            action = {
                TextButton(onClick = onEdit) {
                    Icon(Ic.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Edit", fontSize = 12.sp)
                }
            },
        )

        if (McpManager.busy) BusyCard()

        // Status
        val effectiveConn = if (spec.disabled) McpConn.DISABLED else rt.conn
        val (statusColor, statusText) = when (effectiveConn) {
            McpConn.CONNECTED -> OkGreen to "Connected"
            McpConn.FAILED -> ErrRed to "Connection failed"
            McpConn.NEEDS_AUTH -> WarnOrange to "Needs authentication"
            McpConn.DISABLED -> cs.onSurfaceVariant to "Disabled"
            McpConn.UNKNOWN -> WarnOrange to if (rt.probing) "Checking…" else "Not verified yet"
        }
        SectionCard(borderColor = if (effectiveConn == McpConn.CONNECTED) OkGreen.copy(alpha = 0.5f) else cs.outlineVariant) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(statusColor))
                Text(statusText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = if (effectiveConn == McpConn.DISABLED) cs.onSurfaceVariant else statusColor, modifier = Modifier.weight(1f))
                if (rt.probing) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            }
            if (rt.detail.isNotEmpty()) {
                Text(rt.detail, fontSize = 12.sp, color = cs.onSurfaceVariant, lineHeight = 17.sp)
            }
            val stamps = buildList {
                if (rt.checkedAt > 0) add("probed " + formatTime(rt.checkedAt))
                if (McpManager.openCodeChecked && rt.openCodeStatus.isNotEmpty()) add("opencode: ${rt.openCodeStatus}")
                if (rt.processAlive) add("test process running")
            }
            if (stamps.isNotEmpty()) {
                Text(stamps.joinToString(" · "), fontSize = 11.sp, color = cs.onSurfaceVariant)
            }
            if (rt.openCodeRaw.isNotEmpty()) {
                Text(rt.openCodeRaw, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = TerminalFg)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { McpManager.probe(name) },
                    enabled = !rt.probing && !spec.disabled && !McpManager.busy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LimeButton, contentColor = LimeInk),
                ) {
                    Icon(Ic.Play, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Probe now", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { McpManager.refreshOpenCodeStatus() },
                    enabled = Setup.opencodeReady,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Ic.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Check OpenCode", fontSize = 12.5.sp)
                }
            }
        }

        // Configuration
        SectionCard {
            Text("Configuration", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            KeyValue("File", "/root/.config/opencode/opencode.json")
            KeyValue("Key", "mcp.servers.${spec.name}")
            KeyValue("Type", spec.transport.wire)
            if (spec.transport == McpTransport.LOCAL) {
                KeyValue("Command", spec.commandLine(), mono = true)
                KeyValue("Working dir", spec.cwd.ifBlank { "/workspace" })
            } else {
                KeyValue("URL", spec.url, mono = true)
            }
            KeyValue("Disabled", if (spec.disabled) "yes" else "no")
            KeyValue("Code Mode", if (spec.codemode) "on (default)" else "off")
            if (spec.environment.isNotEmpty()) {
                Text("Environment", fontSize = 11.5.sp, color = cs.onSurfaceVariant)
                for ((key, value) in spec.environment) {
                    val masked = if (value.startsWith("{env:")) "•••••••• (encrypted)" else value
                    Text("$key = $masked", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = cs.onSurface)
                }
            }
            if (spec.headers.isNotEmpty()) {
                Text("Headers", fontSize = 11.5.sp, color = cs.onSurfaceVariant)
                for ((key, value) in spec.headers) {
                    val masked = if (value.startsWith("{env:")) "•••••••• (encrypted)" else value
                    Text("$key: $masked", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = cs.onSurface)
                }
            }
            if (spec.transport == McpTransport.LOCAL) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val err = McpManager.startTest(name)
                            if (err != null) Runner.append("[mcp:$name] $err")
                        },
                        enabled = !rt.processAlive && !McpManager.busy,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Ic.Play, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Start test process", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { McpManager.stopTest(name) },
                        enabled = rt.processAlive,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Ic.Stop, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Stop", fontSize = 12.sp)
                    }
                }
                Text(
                    "The test process runs the exact configured command standalone and streams its output to the log. " +
                        "OpenCode launches its own instance for the agent.",
                    fontSize = 11.sp,
                    color = cs.onSurfaceVariant,
                    lineHeight = 15.sp,
                )
            }
            if (entry?.chromium == true) {
                OutlinedButton(
                    onClick = { McpManager.downloadChromium() },
                    enabled = !McpManager.busy,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Ic.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Download Chromium (~150 MB)", fontSize = 12.sp)
                }
            }
        }

        // Apply / enable
        SectionCard {
            Text("Apply to OpenCode", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Enabled", fontSize = 13.sp)
                    Text("Written as mcp.servers.${spec.name}.disabled = ${if (spec.disabled) "true" else "false"}", fontSize = 11.sp, color = cs.onSurfaceVariant)
                }
                Switch(
                    checked = !spec.disabled,
                    onCheckedChange = { enabled ->
                        val err = McpManager.setDisabled(name, !enabled)
                        if (err != null) McpManager.lastError = err
                        else Runner.append("[mcp] $name ${if (enabled) "enabled" else "disabled"}; restart OpenCode to apply")
                    },
                )
            }
            Button(
                onClick = { McpManager.restartOpenCode() },
                enabled = Setup.opencodeReady && !McpManager.busy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo, contentColor = Color.White),
            ) {
                Icon(Ic.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save & Restart OpenCode", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            if (!Setup.opencodeReady) {
                Text("Install OpenCode in the Setup tab first.", fontSize = 11.5.sp, color = WarnOrange)
            }
        }

        // Tools
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tool Explorer", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text("${rt.tools.size} tools", fontSize = 11.5.sp, color = cs.onSurfaceVariant)
            }
            when {
                spec.disabled -> Text("Enable the server and probe to list its tools.", fontSize = 12.sp, color = cs.onSurfaceVariant)
                rt.probing -> Text("Connecting to the server…", fontSize = 12.sp, color = cs.onSurfaceVariant)
                rt.tools.isEmpty() && rt.checkedAt == 0L -> {
                    Text("No probe yet. Tap 'Probe now' to connect and list the tools this server really exposes.", fontSize = 12.sp, color = cs.onSurfaceVariant, lineHeight = 17.sp)
                }
                rt.tools.isEmpty() -> Text(
                    if (effectiveConn == McpConn.CONNECTED) "The server connected but reported no tools."
                    else "No tools available: ${rt.detail.take(200)}",
                    fontSize = 12.sp,
                    color = if (effectiveConn == McpConn.CONNECTED) cs.onSurfaceVariant else ErrRed,
                )
                else -> {
                    if (rt.tools.size > 6) {
                        OutlinedTextField(
                            value = toolQuery,
                            onValueChange = { toolQuery = it },
                            label = { Text("Filter tools") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    val shown = rt.tools.filter {
                        toolQuery.isBlank() || it.name.contains(toolQuery, true) || it.description.contains(toolQuery, true)
                    }
                    if (shown.isEmpty()) Text("No tool matches '$toolQuery'.", fontSize = 12.sp, color = cs.onSurfaceVariant)
                    for (tool in shown) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(cs.surfaceVariant.copy(alpha = 0.55f))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text("${spec.name}_${tool.name}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AccentLavender)
                            if (tool.description.isNotBlank()) {
                                Text(tool.description, fontSize = 11.5.sp, color = cs.onSurfaceVariant, lineHeight = 16.sp)
                            }
                        }
                    }
                    if (rt.tools.isNotEmpty()) {
                        val copyCtx = ctx
                        TextButton(onClick = { AppEnv.copyText(copyCtx, "MCP tools", rt.tools.joinToString("\n") { it.name }) }) {
                            Icon(Ic.Copy, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Copy tool names", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Logs for this server
        McpLogCard(tag = "[mcp:$name]")

        // Danger zone
        SectionCard(borderColor = ErrRed.copy(alpha = 0.45f)) {
            Text("Remove server", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = ErrRed)
            Text(
                "Deleting removes the entry from opencode.json and erases its stored keys. The previous config is kept as opencode.json.bak.",
                fontSize = 11.5.sp,
                color = cs.onSurfaceVariant,
                lineHeight = 16.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { confirmDelete = true },
                    enabled = !McpManager.busy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrRed),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Ic.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Delete server", fontSize = 12.5.sp)
                }
                if (entry != null && entry.install.kind != InstallKind.NONE) {
                    OutlinedButton(
                        onClick = { confirmUninstall = true },
                        enabled = !McpManager.busy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Uninstall deps", fontSize = 12.5.sp)
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete '${spec.name}'?") },
            text = { Text("This removes the server from OpenCode and erases its encrypted keys. It cannot be undone (except from opencode.json.bak).") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    McpManager.deleteServer(name)
                    onDeleted()
                }) { Text("Delete", color = ErrRed) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    if (confirmUninstall && entry != null) {
        AlertDialog(
            onDismissRequest = { confirmUninstall = false },
            title = { Text("Uninstall ${entry.name}?") },
            text = { Text("This deletes the server and removes ${entry.install.packages.joinToString(", ")} from Ubuntu. Shared packages used by other servers are kept.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmUninstall = false
                    McpManager.deleteServer(name, uninstallDependencies = true)
                    onDeleted()
                }) { Text("Uninstall", color = ErrRed) }
            },
            dismissButton = { TextButton(onClick = { confirmUninstall = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun KeyValue(key: String, value: String, mono: Boolean = false) {
    Column {
        Text(key, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer {
            Text(
                value,
                fontSize = 12.sp,
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun McpLogCard(tag: String, onBack: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val lines = Runner.log.toList()
    val filtered = remember(lines.size, tag) {
        if (tag.isBlank()) lines else lines.filter { it.contains(tag) || it.startsWith("[mcp]") }
    }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Ic.Terminal, contentDescription = null, tint = TerminalFg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Installation & server logs", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = { AppEnv.copyText(ctx, "MCP log", filtered.joinToString("\n")) }, modifier = Modifier.size(30.dp)) {
                Icon(Ic.Copy, contentDescription = "Copy", tint = TerminalMuted, modifier = Modifier.size(15.dp))
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 90.dp, max = 260.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(TerminalBg)
                .padding(10.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (filtered.isEmpty()) {
                Text("No log lines yet.", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = TerminalMuted)
            } else {
                for (line in filtered.takeLast(150)) {
                    val color = when {
                        line.contains("fail", true) || line.contains("error", true) || line.contains("timed out", true) -> ErrRed
                        line.contains("ready", true) || line.contains("connected", true) || line.contains("OK", true) || line.contains("installed", true) -> OkGreenText
                        else -> TerminalFg
                    }
                    Text(line, fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, lineHeight = 15.sp, color = color)
                }
            }
        }
    }
}

@Composable
private fun McpLogsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var mcpOnly by remember { mutableStateOf(true) }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            tick += 1
        }
    }
    val all = Runner.log.toList()
    val lines = remember(all.size, mcpOnly, tick) {
        if (mcpOnly) all.filter { it.startsWith("[mcp]") || it.contains("[mcp:") || it.contains("[server]") || it.contains("[opencode]") }
        else all
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ScreenHeader(title = "MCP Logs", subtitle = "${lines.size} lines · secrets are never logged", onBack = onBack)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { mcpOnly = !mcpOnly },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) { Text(if (mcpOnly) "Showing MCP" else "Showing all", fontSize = 12.sp) }
            OutlinedButton(
                onClick = { AppEnv.copyText(ctx, "MCP log", lines.joinToString("\n")) },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(Ic.Copy, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
                Text("Copy", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = {
                    Runner.clearLog()
                    McpManager.installLines.clear()
                },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(Ic.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
                Text("Clear", fontSize = 12.sp)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(TerminalBg)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                .padding(10.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (lines.isEmpty()) {
                Text("[ready] MCP activity will appear here.", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = TerminalMuted)
            } else {
                for (line in lines.takeLast(400)) {
                    val color = when {
                        line.contains("fail", true) || line.contains("error", true) || line.contains("timed out", true) -> ErrRed
                        line.contains("ready", true) || line.contains("connected", true) || line.contains("installed", true) -> OkGreenText
                        else -> TerminalFg
                    }
                    Text(line, fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, lineHeight = 15.sp, color = color)
                }
            }
        }
    }
}

// ------------------------------------------------------------------- Editor

@Composable
private fun McpEditorScreen(
    initialName: String?,
    prefill: McpCatalogEntry?,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val existing = remember(initialName) { McpManager.servers.firstOrNull { it.name == initialName } }

    var name by remember { mutableStateOf(existing?.name ?: prefill?.defaultName ?: "") }
    var remote by remember { mutableStateOf((existing?.transport ?: prefill?.transport) == McpTransport.REMOTE) }
    var command by remember { mutableStateOf(existing?.command?.joinToString(" ") { quoteArg(it) } ?: prefill?.command?.joinToString(" ") { quoteArg(it) } ?: "") }
    var url by remember { mutableStateOf(existing?.url ?: prefill?.remoteUrl ?: "") }
    var cwd by remember { mutableStateOf(existing?.cwd ?: "/workspace") }
    var codemode by remember { mutableStateOf(existing?.codemode ?: true) }
    var disabled by remember { mutableStateOf(existing?.disabled ?: false) }
    val envRows = remember {
        mutableStateListOf<McpEnvRow>().apply {
            val fields = prefill?.envFields?.map { it.key }
                ?: existing?.let { (it.environment.keys + it.headers.keys).toList() }
                ?: emptyList()
            for (key in fields.distinct()) add(McpEnvRow(key, ""))
        }
    }
    var error by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader(
            title = if (existing == null) "Add MCP Server" else "Edit ${existing.name}",
            subtitle = "OpenCode v2 config · mcp.servers",
            onBack = onBack,
        )

        SectionCard {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.lowercase().trim() },
                label = { Text("Name (a-z, 0-9, -, _)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TypeButton("Local (stdio)", !remote, Modifier.weight(1f)) { remote = false }
                TypeButton("Remote (HTTP)", remote, Modifier.weight(1f)) { remote = true }
            }
            if (!remote) {
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text("Command") },
                    placeholder = { Text("npx -y @modelcontextprotocol/server-everything") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4,
                )
                OutlinedTextField(
                    value = cwd,
                    onValueChange = { cwd = it },
                    label = { Text("Working directory inside Ubuntu") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Endpoint URL") },
                    placeholder = { Text("https://mcp.context7.com/mcp") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Code Mode", fontSize = 13.sp)
                    Text("On by default; tools are exposed through the code-mode bridge.", fontSize = 11.sp, color = cs.onSurfaceVariant)
                }
                Switch(checked = codemode, onCheckedChange = { codemode = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Disabled", fontSize = 13.sp)
                    Text("Keeps the entry in the config without connecting it.", fontSize = 11.sp, color = cs.onSurfaceVariant)
                }
                Switch(checked = disabled, onCheckedChange = { disabled = it })
            }
        }

        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (remote) "Headers" else "Environment variables", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { envRows.add(McpEnvRow("", "")) }) {
                    Icon(Ic.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add", fontSize = 12.sp)
                }
            }
            if (envRows.isEmpty()) {
                Text(
                    if (remote) "No custom headers. OAuth is used by default when the server asks for sign-in."
                    else "No variables. Required keys (e.g. tokens) go here and are encrypted on device.",
                    fontSize = 11.5.sp,
                    color = cs.onSurfaceVariant,
                    lineHeight = 16.sp,
                )
            }
            envRows.forEachIndexed { index, row ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = row.key,
                            onValueChange = { v ->
                                val cleaned = v.trim().let { if (remote) it.replace(Regex("[^A-Za-z0-9-]"), "-") else it }
                                envRows[index] = row.copy(key = cleaned)
                            },
                            label = { Text(if (remote) "Header name" else "Variable name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { envRows.removeAt(index) }) {
                            Icon(Ic.Close, contentDescription = "Remove", tint = ErrRed)
                        }
                    }
                    OutlinedTextField(
                        value = row.value,
                        onValueChange = { v -> envRows[index] = row.copy(value = v) },
                        label = { Text("Value (encrypted, never logged)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val stored = existing?.let { McpSecrets.get(it.name, row.key) }
                    if (stored != null && row.value.isEmpty()) {
                        Text("A value is already stored for ${row.key}. Leave blank to keep it.", fontSize = 10.5.sp, color = OkGreenText)
                    }
                }
            }
            if (remote && specEnvNote(remote)) {
                Text("Header values are stored encrypted and referenced as {env:...} in opencode.json.", fontSize = 11.sp, color = cs.onSurfaceVariant)
            }
        }

        if (error.isNotEmpty()) {
            SectionCard(borderColor = ErrRed) { Text(error, fontSize = 12.sp, color = ErrRed) }
        }

        val customCommand = !remote && buildSpec(name, remote, command, cwd, url, codemode, disabled, emptyMap()).let { spec ->
            val exe = spec.command.firstOrNull().orEmpty()
            !setOf("npx", "node", "python3", "uvx", "pipx").contains(exe)
        }
        Text(
            "Saving writes to /root/.config/opencode/opencode.json (backup: opencode.json.bak). " +
                "Restart OpenCode from the server screen to connect it.",
            fontSize = 11.5.sp,
            color = cs.onSurfaceVariant,
            lineHeight = 16.sp,
        )
        Button(
            onClick = {
                error = validateEditor(name, initialName, remote, command, url, cwd, envRows)
                if (error.isEmpty()) {
                    if (customCommand) confirm = true else saveEditor(name, initialName, remote, command, url, cwd, codemode, disabled, envRows, onSaved)?.let { error = it }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = LimeButton, contentColor = LimeInk),
        ) {
            Icon(Ic.Check, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (existing == null) "Add server" else "Save changes", fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
    }

    if (confirm) {
        val parsed = parseCommand(command)
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Run this command via OpenCode?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("OpenCode will start this executable when the server connects:", fontSize = 12.sp)
                    Text(parsed.joinToString(" "), fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, color = AccentLavender)
                    Text("Only continue if you trust where this binary comes from.", fontSize = 12.sp, color = WarnOrange)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    saveEditor(name, initialName, remote, command, url, cwd, codemode, disabled, envRows, onSaved)?.let { error = it }
                }) { Text("Save anyway") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

private fun specEnvNote(remote: Boolean): Boolean = remote

private fun saveEditor(
    name: String,
    previousName: String?,
    remote: Boolean,
    command: String,
    url: String,
    cwd: String,
    codemode: Boolean,
    disabled: Boolean,
    envRows: List<McpEnvRow>,
    onSaved: (String) -> Unit,
): String? {
    val values = LinkedHashMap<String, String>()
    for (row in envRows) {
        val key = row.key.trim()
        if (key.isEmpty()) continue
        if (values.containsKey(key)) return "Duplicate key '$key'."
        values[key] = row.value
    }
    val existing = McpManager.servers.firstOrNull { it.name == previousName }
    val keysOnly = values.keys.associateWith { "" }
    val spec = McpServerSpec(
        name = name,
        transport = if (remote) McpTransport.REMOTE else McpTransport.LOCAL,
        command = if (remote) emptyList() else parseCommand(command),
        cwd = if (remote) "/workspace" else cwd.trim().ifEmpty { "/workspace" },
        url = if (remote) url.trim() else "",
        environment = if (remote) emptyMap() else keysOnly,
        headers = if (remote) keysOnly else emptyMap(),
        disabled = disabled,
        codemode = codemode,
        source = existing?.source ?: "custom",
        description = existing?.description ?: "",
    )
    val err = McpManager.saveServer(spec, values, previousName)
    if (err != null) return err
    onSaved(name)
    return null
}

private fun buildSpec(
    name: String,
    remote: Boolean,
    command: String,
    cwd: String,
    url: String,
    codemode: Boolean,
    disabled: Boolean,
    env: Map<String, String>,
    headers: Map<String, String> = emptyMap(),
    source: String = "custom",
    description: String = "",
): McpServerSpec = McpServerSpec(
    name = name,
    transport = if (remote) McpTransport.REMOTE else McpTransport.LOCAL,
    command = if (remote) emptyList() else parseCommand(command),
    cwd = if (remote) "/workspace" else cwd,
    url = if (remote) url else "",
    environment = if (remote) emptyMap() else env,
    headers = if (remote) headers else emptyMap(),
    disabled = disabled,
    codemode = codemode,
    source = source,
    description = description,
)

private fun validateEditor(
    name: String,
    previousName: String?,
    remote: Boolean,
    command: String,
    url: String,
    cwd: String,
    envRows: List<McpEnvRow>,
): String {
    McpManager.validateName(name, previousName)?.let { return it }
    val keys = envRows.map { it.key.trim() }.filter { it.isNotBlank() }
    if (keys.size != keys.distinct().size) return "Duplicate variable names."
    val pattern = if (remote) Regex("^[A-Za-z0-9][A-Za-z0-9-]{0,63}$") else Regex("^[A-Za-z_][A-Za-z0-9_]{0,63}$")
    for (key in keys) {
        if (!key.matches(pattern)) {
            return if (remote) "Header name '$key' is not valid." else "Variable name '$key' is not valid. Use letters, digits or _."
        }
    }
    val spec = buildSpec(name, remote, command, cwd, url, true, false, keys.associateWith { "" }, keys.associateWith { "" })
    return McpManager.validate(spec, previousName) ?: ""
}

private fun parseCommand(text: String): List<String> {
    val out = ArrayList<String>()
    val cur = StringBuilder()
    var quote: Char? = null
    var has = false
    for (ch in text) {
        when {
            quote != null -> {
                if (ch == quote) quote = null else cur.append(ch)
            }
            ch == '"' || ch == '\'' -> {
                quote = ch
                has = true
            }
            ch.isWhitespace() -> {
                if (cur.isNotEmpty() || has) {
                    out.add(cur.toString())
                    cur.clear()
                    has = false
                }
            }
            else -> {
                cur.append(ch)
                has = true
            }
        }
    }
    if (cur.isNotEmpty() || has) out.add(cur.toString())
    return out
}

private fun quoteArg(arg: String): String =
    if (arg.any { it.isWhitespace() || it == '"' || it == '\'' }) "\"" + arg.replace("\"", "\\\"") + "\"" else arg

@Composable
private fun TypeButton(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) AccentIndigo.copy(alpha = 0.28f) else cs.surfaceVariant)
            .border(1.dp, if (selected) AccentIndigo else cs.outlineVariant, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 12.5.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, color = cs.onSurface)
    }
}

@Composable
private fun ScreenHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    action: (@Composable () -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
            Icon(Ic.Back, contentDescription = "Back", tint = cs.onSurface)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 11.5.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        action?.invoke()
    }
}

private fun formatTime(millis: Long): String {
    return try {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(millis))
    } catch (_: Exception) {
        ""
    }
}
