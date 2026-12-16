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
    var activeOverlay by remember { mutableStateOf("") } // "" | "models" | "history"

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
            historyOpen = activeOverlay == "history",
            onToggleModels = {
                activeOverlay = if (activeOverlay == "models") "" else "models"
                if (activeOverlay == "models") ChatState.refreshModels()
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
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ErrRed.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
                shape = RoundedCornerShape(12.dp),
                color = ErrRed.copy(alpha = 0.1f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Ic.Warning, contentDescription = null, tint = ErrRed, modifier = Modifier.size(16.dp))
                    Text(ChatState.errorMessage, fontSize = 12.sp, color = cs.onSurface, modifier = Modifier.weight(1f))
                }
            }
        }

        // Main pane or overlay
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (activeOverlay) {
                "models" -> ModelsOverlay(onClose = { activeOverlay = "" })
                "history" -> HistoryOverlay(onClose = { activeOverlay = "" })
                else -> ConversationArea(
                    onOpenSetup = onOpenSetup,
                    onOpenModels = {
                        activeOverlay = "models"
                        ChatState.refreshModels()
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
private fun ChatTopBar(
    modelsOpen: Boolean,
    historyOpen: Boolean,
    onToggleModels: () -> Unit,
    onToggleHistory: () -> Unit,
    onNewChat: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val freeCount = ChatState.models.count { it.free }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Ic.Logo,
            contentDescription = null,
            tint = Color.Unspecified,
            modifier = Modifier.size(28.dp),
        )

        // Clickable model pill chip
        val chipShape = RoundedCornerShape(20.dp)
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(chipShape)
                .background(if (modelsOpen) cs.primaryContainer else cs.surfaceVariant)
                .border(1.dp, if (modelsOpen) cs.primary else cs.outlineVariant, chipShape)
                .clickable(onClick = onToggleModels)
                .padding(horizontal = 12.dp, vertical = 7.dp),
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

        IconButton(onClick = onToggleHistory, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Ic.History,
                contentDescription = "Chat history",
                tint = if (historyOpen) cs.primary else cs.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(onClick = onNewChat, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Ic.Add,
                contentDescription = "New chat",
                tint = cs.primary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun ConversationArea(
    onOpenSetup: () -> Unit,
    onOpenModels: () -> Unit,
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
            EmptyChatState(onOpenSetup = onOpenSetup, onOpenModels = onOpenModels)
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
                "Pick any of the free OpenCode models and start chatting."
            } else {
                "Install Ubuntu, Node.js, and OpenCode in the Setup tab to unlock the 11+ free models."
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
            OutlinedButton(
                onClick = onOpenModels,
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Ic.Sparkle, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                val count = ChatState.models.count { it.free }
                Text(if (count > 0) "Browse $count Free Models" else "Choose Free Model", fontSize = 13.sp)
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
private fun ModelsOverlay(onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var freeOnly by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }

    val filtered = ChatState.models.filter { m ->
        (!freeOnly || m.free) &&
            (query.isBlank() || m.name.contains(query, ignoreCase = true) || m.id.contains(query, ignoreCase = true))
    }

    SectionCard(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
            IconButton(onClick = { ChatState.refreshModels() }, modifier = Modifier.size(32.dp)) {
                Icon(Ic.Refresh, contentDescription = "Reload", tint = cs.onSurfaceVariant, modifier = Modifier.size(17.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                Icon(Ic.Close, contentDescription = "Close", tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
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
