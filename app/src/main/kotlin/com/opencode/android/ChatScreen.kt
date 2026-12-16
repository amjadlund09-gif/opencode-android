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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
internal fun ChatScreen(
    onOpenSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    var activeOverlay by remember { mutableStateOf("") } // "" | "models" | "history" | "providers"

    LaunchedEffect(Setup.opencodeReady) {
        if (Setup.opencodeReady && !OpenCodeServer.running && !ChatState.serverConnecting) {
            ChatState.ensureConnectedAndLoad()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Top header bar
        ChatTopBar(
            modelsOpen = activeOverlay == "models",
            providersOpen = activeOverlay == "providers",
            historyOpen = activeOverlay == "history",
            onToggleModels = {
                activeOverlay = if (activeOverlay == "models") "" else "models"
                if (activeOverlay == "models") ChatState.refreshModels()
            },
            onToggleProviders = {
                activeOverlay = if (activeOverlay == "providers") "" else "providers"
                if (activeOverlay == "providers") ChatState.refreshProviders()
            },
            onToggleHistory = {
                activeOverlay = if (activeOverlay == "history") "" else "history"
                if (activeOverlay == "history") ChatState.refreshSessions()
            },
            onNewChat = {
                activeOverlay = ""
                ChatState.newChat()
            },
        )

        if (ChatState.serverConnecting) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(cs.surfaceVariant)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(ChatState.statusLabel, fontSize = 12.sp, color = cs.onSurfaceVariant)
            }
        }

        if (ChatState.errorMessage.isNotEmpty()) {
            ErrorBanner(
                message = ChatState.errorMessage,
                onSwitchModel = {
                    activeOverlay = "models"
                    ChatState.refreshModels()
                },
                onConnectProvider = {
                    activeOverlay = "providers"
                    ChatState.refreshProviders()
                },
                onDismiss = { ChatState.clearError() },
            )
        }

        // Main pane or overlay
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (activeOverlay) {
                "models" -> ModelsOverlay(
                    onOpenProviders = {
                        activeOverlay = "providers"
                        ChatState.refreshProviders()
                    },
                    onClose = { activeOverlay = "" },
                )
                "providers" -> ProvidersOverlay(onClose = { activeOverlay = "" })
                "history" -> HistoryOverlay(onClose = { activeOverlay = "" })
                else -> ConversationArea(
                    onOpenSetup = onOpenSetup,
                    onOpenModels = {
                        activeOverlay = "models"
                        ChatState.refreshModels()
                    },
                    onOpenProviders = {
                        activeOverlay = "providers"
                        ChatState.refreshProviders()
                    },
                )
            }
        }

        if (activeOverlay.isEmpty()) {
            ChatInputBar()
        }
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onSwitchModel: () -> Unit,
    onConnectProvider: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ErrRed.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        color = ErrRed.copy(alpha = 0.1f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Ic.Warning, contentDescription = null, tint = ErrRed, modifier = Modifier.size(16.dp))
                Text(message, fontSize = 12.sp, color = cs.onSurface, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                    Icon(Ic.Close, contentDescription = "Dismiss", tint = cs.onSurfaceVariant, modifier = Modifier.size(14.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onConnectProvider,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(30.dp),
                ) {
                    Icon(Ic.Key, contentDescription = null, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Connect provider", fontSize = 11.5.sp)
                }
                OutlinedButton(
                    onClick = onSwitchModel,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(30.dp),
                ) {
                    Icon(Ic.Sparkle, contentDescription = null, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Switch model", fontSize = 11.5.sp)
                }
            }
        }
    }
}

@Composable
private fun ChatTopBar(
    modelsOpen: Boolean,
    providersOpen: Boolean,
    historyOpen: Boolean,
    onToggleModels: () -> Unit,
    onToggleProviders: () -> Unit,
    onToggleHistory: () -> Unit,
    onNewChat: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val freeCount = ChatState.models.count { it.free }
    val connectedCount = ChatState.credentials.size
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Ic.Logo,
            contentDescription = null,
            tint = Color.Unspecified,
            modifier = Modifier.size(28.dp),
        )

        val chipShape = RoundedCornerShape(20.dp)
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(chipShape)
                .background(if (modelsOpen) cs.primaryContainer else cs.surfaceVariant)
                .border(1.dp, if (modelsOpen) cs.primary else cs.outlineVariant, chipShape)
                .clickable(onClick = onToggleModels)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val dotColor = if (OpenCodeServer.running) OkGreen else WarnOrange
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = ChatState.selectedModelDisplay(),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (freeCount > 0) {
                Text(
                    text = "$freeCount FREE",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = OkGreenText,
                )
            }
            Icon(
                imageVector = if (modelsOpen) Ic.ArrowUp else Ic.ArrowDown,
                contentDescription = "Choose model",
                tint = cs.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }

        IconButton(onClick = onToggleProviders, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Ic.Key,
                contentDescription = "Connect provider",
                tint = when {
                    providersOpen -> cs.primary
                    connectedCount > 0 -> OkGreenText
                    else -> cs.onSurfaceVariant
                },
                modifier = Modifier.size(19.dp),
            )
        }
        IconButton(onClick = onToggleHistory, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Ic.History,
                contentDescription = "Chat history",
                tint = if (historyOpen) cs.primary else cs.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }
        IconButton(onClick = onNewChat, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Ic.Add,
                contentDescription = "New chat",
                tint = cs.primary,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

@Composable
private fun ConversationArea(
    onOpenSetup: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenProviders: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val snapshot = ChatState.messages.toList()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var followBottom by remember { mutableStateOf(true) }
    val showJump by remember { derivedStateOf { listState.canScrollForward && !followBottom } }

    LaunchedEffect(listState.isScrollInProgress) {
        if (!listState.isScrollInProgress) followBottom = !listState.canScrollForward
    }
    val tailLen = snapshot.lastOrNull()?.text?.length ?: 0
    LaunchedEffect(snapshot.size, tailLen) {
        if (followBottom && snapshot.isNotEmpty()) {
            listState.scrollToItem(snapshot.size)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .background(cs.surface)
            .border(1.dp, cs.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        if (snapshot.isEmpty()) {
            EmptyChatState(
                onOpenSetup = onOpenSetup,
                onOpenModels = onOpenModels,
                onOpenProviders = onOpenProviders,
            )
        } else {
            SelectionContainer {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(snapshot, key = { index, msg -> "${msg.id}_$index" }) { _, msg ->
                        MessageBubble(msg)
                    }
                    item(key = "bottom_spacer") { Spacer(Modifier.height(2.dp)) }
                }
            }

            if (showJump) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(cs.primaryContainer)
                        .border(1.dp, cs.outline, CircleShape)
                        .clickable {
                            followBottom = true
                            scope.launch { listState.animateScrollToItem(snapshot.size) }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Ic.ArrowDown, contentDescription = "Bottom", tint = cs.onPrimaryContainer, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun EmptyChatState(
    onOpenSetup: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenProviders: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ready = Setup.rootfsReady && Setup.opencodeReady
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Ic.Logo,
            contentDescription = null,
            tint = Color.Unspecified,
            modifier = Modifier.size(62.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = if (ready) "OpenCode AI Ready" else "Complete Setup First",
            fontWeight = FontWeight.Bold,
            fontSize = 19.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (ready) {
                "Pick any free OpenCode model, or connect GitHub Copilot / Gemini / OpenCode key."
            } else {
                "Install Ubuntu, Node.js, and OpenCode in the Setup tab to unlock OpenCode models."
            },
            fontSize = 13.sp,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))

        if (!ready) {
            Button(
                onClick = onOpenSetup,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = LimeButton, contentColor = LimeInk),
            ) {
                Icon(Ic.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open Setup", fontWeight = FontWeight.SemiBold)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onOpenModels,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Ic.Sparkle, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    val count = ChatState.models.count { it.free }
                    Text(if (count > 0) "$count Free Models" else "Models", fontSize = 13.sp)
                }
                OutlinedButton(
                    onClick = onOpenProviders,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Ic.Key, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Providers", fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            listOf(
                "Hi! Tell me what you can help with.",
                "Write a simple Jetpack Compose Material 3 card example.",
                "Give me 3 clean Android app ideas.",
            ).forEach { prompt ->
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(cs.surfaceVariant.copy(alpha = 0.7f))
                        .border(1.dp, cs.outlineVariant, RoundedCornerShape(12.dp))
                        .clickable { ChatState.send(prompt) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    Text(prompt, fontSize = 12.5.sp, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(m: UiMessage) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var showThought by remember(m.id) { mutableStateOf(false) }

    if (m.role == "user") {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Column(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .clip(RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                    .background(cs.primaryContainer)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Text(m.text, color = cs.onPrimaryContainer, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cs.surfaceVariant.copy(alpha = 0.55f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Ic.Sparkle, contentDescription = null, tint = AccentLavender, modifier = Modifier.size(14.dp))
                Text(
                    text = m.modelName.ifEmpty { "OpenCode" },
                    fontSize = 11.sp,
                    color = cs.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (m.text.isNotEmpty()) {
                IconButton(
                    onClick = { AppEnv.copyText(ctx, "OpenCode reply", m.text) },
                    modifier = Modifier.size(26.dp),
                ) {
                    Icon(Ic.Copy, contentDescription = "Copy", tint = cs.onSurfaceVariant, modifier = Modifier.size(14.dp))
                }
            }
        }

        if (m.reasoning.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showThought = !showThought }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = if (showThought) Ic.ArrowUp else Ic.ArrowDown,
                    contentDescription = null,
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text("Reasoning", fontSize = 11.5.sp, color = cs.onSurfaceVariant)
            }
            if (showThought) {
                Text(
                    text = m.reasoning,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(cs.background.copy(alpha = 0.55f))
                        .padding(8.dp),
                )
            }
        }

        if (m.text.isNotEmpty()) {
            Text(
                text = m.text,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = cs.onSurface,
            )
        } else if (m.pending) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                Text("Thinking...", fontSize = 13.sp, color = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ChatInputBar() {
    val cs = MaterialTheme.colorScheme
    var draft by remember { mutableStateOf("") }
    val ready = Setup.rootfsReady && Setup.opencodeReady

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            modifier = Modifier.weight(1f),
            enabled = ready,
            maxLines = 5,
            shape = RoundedCornerShape(16.dp),
            placeholder = {
                Text(
                    if (ready) "Ask OpenCode..." else "Install OpenCode in Setup tab first",
                    fontSize = 14.sp,
                )
            },
        )
        if (ChatState.sending) {
            IconButton(
                onClick = { ChatState.stopReply() },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(ErrRed.copy(alpha = 0.2f)),
            ) {
                Icon(Ic.Stop, contentDescription = "Stop", tint = ErrRed)
            }
        } else {
            val canSend = ready && draft.isNotBlank()
            IconButton(
                onClick = {
                    val toSend = draft
                    draft = ""
                    ChatState.send(toSend)
                },
                enabled = canSend,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (canSend) cs.primary else cs.surfaceVariant),
            ) {
                Icon(
                    imageVector = Ic.Send,
                    contentDescription = "Send",
                    tint = if (canSend) Color.White else cs.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun ModelsOverlay(
    onOpenProviders: () -> Unit,
    onClose: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var freeOnly by remember { mutableStateOf(ChatState.credentials.isEmpty()) }
    var query by remember { mutableStateOf("") }

    val filtered = ChatState.models.filter { m ->
        (!freeOnly || m.free) &&
            (query.isBlank() || m.name.contains(query, ignoreCase = true) || m.fullId.contains(query, ignoreCase = true))
    }

    SectionCard(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Ic.Sparkle, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
            Text("Models", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            val chipShape = RoundedCornerShape(14.dp)
            Text(
                text = if (freeOnly) "Free only" else "All models",
                fontSize = 11.5.sp,
                color = if (freeOnly) OkGreenText else cs.onSurfaceVariant,
                modifier = Modifier
                    .clip(chipShape)
                    .background(cs.surfaceVariant)
                    .clickable { freeOnly = !freeOnly }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
            IconButton(onClick = onOpenProviders, modifier = Modifier.size(30.dp)) {
                Icon(Ic.Key, contentDescription = "Providers", tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = { ChatState.refreshModels() }, modifier = Modifier.size(30.dp)) {
                Icon(Ic.Refresh, contentDescription = "Reload", tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                Icon(Ic.Close, contentDescription = "Close", tint = cs.onSurfaceVariant, modifier = Modifier.size(17.dp))
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            placeholder = { Text("Search models...", fontSize = 13.sp) },
        )

        if (ChatState.modelsLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (!ChatState.modelsLoading && filtered.isEmpty()) {
            Text(
                text = if (ChatState.models.isEmpty()) {
                    "Start OpenCode in Setup or wait for the server to finish loading models, then tap Refresh."
                } else {
                    "No matching models. Try clearing search or toggling All models."
                },
                fontSize = 12.5.sp,
                color = cs.onSurfaceVariant,
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(filtered, key = { it.fullId }) { m ->
                val selected = m.id == ChatState.selectedModelId && m.providerId == ChatState.selectedProviderId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) cs.primaryContainer else cs.surfaceVariant.copy(alpha = 0.45f))
                        .clickable {
                            ChatState.selectModel(m)
                            onClose()
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(m.name, fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val meta = buildString {
                            append(m.fullId)
                            if (m.contextTokens > 0) append(" · ${m.contextTokens / 1000}K")
                        }
                        Text(meta, fontSize = 11.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (m.free) {
                        Text("FREE", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = OkGreenText)
                    }
                    if (selected) {
                        Icon(Ic.Check, contentDescription = "Selected", tint = cs.primary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProvidersOverlay(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    var selectedForKey by remember { mutableStateOf<IntegrationInfo?>(null) }
    var keyDraft by remember { mutableStateOf("") }
    var manualCodeDraft by remember { mutableStateOf("") }

    val featuredOrder = listOf(
        "github-copilot",
        "opencode",
        "google",
        "google-ai-plan",
        "openai",
        "openrouter",
        "groq",
        "deepseek",
        "anthropic",
    )

    val filtered = ChatState.integrations
        .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) || it.id.contains(query, ignoreCase = true) }
        .sortedWith(
            compareBy(
                { it.connectedCount == 0 },
                {
                    val idx = featuredOrder.indexOf(it.id)
                    if (idx >= 0) idx else 999
                },
                { it.name.lowercase() },
            ),
        )

    SectionCard(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Ic.Key, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
            Text("Connect Provider", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = { ChatState.refreshProviders() }, modifier = Modifier.size(30.dp)) {
                Icon(Ic.Refresh, contentDescription = "Reload", tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                Icon(Ic.Close, contentDescription = "Close", tint = cs.onSurfaceVariant, modifier = Modifier.size(17.dp))
            }
        }

        Text(
            text = "Connect GitHub Copilot, an OpenCode API key, Gemini API key, or any provider to bypass anonymous free limits.",
            fontSize = 12.sp,
            color = cs.onSurfaceVariant,
        )

        if (ChatState.providerMessage.isNotEmpty()) {
            val isErr = ChatState.providerMessage.startsWith("Failed") || ChatState.providerMessage.startsWith("OAuth failed")
            Text(
                text = ChatState.providerMessage,
                fontSize = 12.sp,
                color = if (isErr) ErrRed else OkGreenText,
            )
        }

        // Active OAuth prompt card (e.g., GitHub Copilot device code)
        val oauth = ChatState.activeOAuth
        if (oauth != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(cs.primaryContainer.copy(alpha = 0.7f))
                    .border(1.dp, cs.primary, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Sign in: ${oauth.integrationId}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                if (oauth.instructions.isNotEmpty()) {
                    Text(oauth.instructions, fontFamily = FontFamily.Monospace, fontSize = 12.5.sp)
                }
                val codeOnly = Regex("([A-Z0-9]{4}-[A-Z0-9]{4})").find(oauth.instructions)?.groupValues?.getOrNull(1)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (oauth.url.isNotEmpty()) {
                        Button(
                            onClick = { AppEnv.openUrl(ctx, oauth.url) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Ic.Link, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Open Browser", fontSize = 12.sp)
                        }
                    }
                    if (codeOnly != null) {
                        OutlinedButton(
                            onClick = { AppEnv.copyText(ctx, "Device Code", codeOnly) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(Ic.Copy, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Copy $codeOnly", fontSize = 12.sp)
                        }
                    }
                    TextButton(onClick = { ChatState.cancelOAuth() }) {
                        Text("Cancel", fontSize = 12.sp, color = ErrRed)
                    }
                }
                if (oauth.mode == "code" || oauth.paste) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = manualCodeDraft,
                            onValueChange = { manualCodeDraft = it },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("Paste callback code (if asked)", fontSize = 12.sp) },
                        )
                        Button(
                            onClick = {
                                val c = manualCodeDraft
                                manualCodeDraft = ""
                                ChatState.completeManualOAuth(c)
                            },
                            enabled = !ChatState.providerBusy,
                        ) {
                            Text("Verify", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // API Key entry card
        val keyTarget = selectedForKey
        if (keyTarget != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(cs.surfaceVariant)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Enter API Key · ${keyTarget.name}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                OutlinedTextField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Paste API key...", fontSize = 12.5.sp) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !ChatState.providerBusy && keyDraft.isNotBlank(),
                        onClick = {
                            val k = keyDraft
                            keyDraft = ""
                            selectedForKey = null
                            ChatState.connectProviderKey(keyTarget.id, k)
                        },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Save Key", fontSize = 12.sp)
                    }
                    TextButton(
                        onClick = {
                            selectedForKey = null
                            keyDraft = ""
                        },
                    ) {
                        Text("Cancel", fontSize = 12.sp)
                    }
                }
            }
        }

        // Connected credentials list
        if (ChatState.credentials.isNotEmpty()) {
            Text("Connected Accounts", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = OkGreenText)
            ChatState.credentials.forEach { cred ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(cs.surfaceVariant.copy(alpha = 0.6f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Ic.Check, contentDescription = null, tint = if (cred.active) OkGreen else cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(cred.label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(cred.integrationId + if (cred.active) " · active" else "", fontSize = 10.5.sp, color = cs.onSurfaceVariant)
                    }
                    if (!cred.active) {
                        TextButton(onClick = { ChatState.activateCredential(cred.id) }) {
                            Text("Use", fontSize = 11.5.sp)
                        }
                    }
                    IconButton(onClick = { ChatState.removeCredential(cred.id) }, modifier = Modifier.size(28.dp)) {
                        Icon(Ic.Delete, contentDescription = "Remove", tint = ErrRed, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            placeholder = { Text("Search providers (github, google, opencode, groq)...", fontSize = 12.5.sp) },
        )

        if (ChatState.providersLoading || ChatState.providerBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(filtered, key = { it.id }) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(cs.surfaceVariant.copy(alpha = 0.45f))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.name, fontWeight = FontWeight.Medium, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = item.id + if (item.connectedCount > 0) " · connected" else "",
                            fontSize = 11.sp,
                            color = if (item.connectedCount > 0) OkGreenText else cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (item.oauthMethodId.isNotEmpty()) {
                        OutlinedButton(
                            enabled = !ChatState.providerBusy,
                            onClick = { ChatState.startProviderOAuth(item) { url -> AppEnv.openUrl(ctx, url) } },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text("Sign in", fontSize = 11.5.sp)
                        }
                    }
                    if (item.hasKey) {
                        OutlinedButton(
                            enabled = !ChatState.providerBusy,
                            onClick = {
                                selectedForKey = item
                                keyDraft = ""
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text("Key", fontSize = 11.5.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryOverlay(onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    SectionCard(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Ic.History, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
            Text("Recent Chats", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = { ChatState.refreshSessions() }, modifier = Modifier.size(32.dp)) {
                Icon(Ic.Refresh, contentDescription = "Reload", tint = cs.onSurfaceVariant, modifier = Modifier.size(17.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                Icon(Ic.Close, contentDescription = "Close", tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
        HorizontalDivider(color = cs.outlineVariant)

        if (ChatState.sessionsLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        val list = ChatState.sessions.toList()
        if (!ChatState.sessionsLoading && list.isEmpty()) {
            Text("No previous sessions yet. Start chatting to create one.", fontSize = 13.sp, color = cs.onSurfaceVariant)
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(list, key = { it.id }) { s ->
                val current = s.id == ChatState.currentSessionId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (current) cs.primaryContainer else cs.surfaceVariant.copy(alpha = 0.45f))
                        .clickable {
                            ChatState.openSession(s)
                            onClose()
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Ic.Chat, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Text(
                        text = s.title,
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (current) {
                        Icon(Ic.Check, contentDescription = "Current", tint = cs.primary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
