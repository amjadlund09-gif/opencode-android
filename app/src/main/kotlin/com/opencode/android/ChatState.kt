package com.opencode.android

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal data class UiMessage(
    val id: String,
    val role: String, // "user" | "assistant" | "system"
    val text: String,
    val reasoning: String = "",
    val modelName: String = "",
    val pending: Boolean = false,
)

/**
 * Holds live Chat UI state and drives the local OpenCode server over HTTP.
 */
internal object ChatState {
    private val mainHandler = Handler(Looper.getMainLooper())
    val messages = mutableStateListOf<UiMessage>()
    val models = mutableStateListOf<OpenCodeModel>()
    val sessions = mutableStateListOf<OpenCodeSession>()

    var modelsLoading by mutableStateOf(false)
        private set
    var sessionsLoading by mutableStateOf(false)
        private set
    var sending by mutableStateOf(false)
        private set
    var serverConnecting by mutableStateOf(false)
        private set
    var statusLabel by mutableStateOf("Idle")
        private set
    var errorMessage by mutableStateOf("")
        private set
    var currentSessionId by mutableStateOf<String?>(null)
        private set

    var selectedProviderId by mutableStateOf("opencode")
        private set
    var selectedModelId by mutableStateOf("deepseek-v4.1-flash-free")
        private set

    @Volatile private var pollGeneration = 0

    fun initFromPrefs() {
        selectedProviderId = AppEnv.selectedProvider()
        selectedModelId = AppEnv.selectedModel()
    }

    fun selectedModelDisplay(): String {
        val found = models.firstOrNull { it.id == selectedModelId && it.providerId == selectedProviderId }
        return found?.name ?: selectedModelId
    }

    fun ensureConnectedAndLoad() {
        if (!Setup.rootfsReady || !Setup.opencodeReady) {
            statusLabel = "Setup required"
            return
        }
        if (serverConnecting) return
        serverConnecting = true
        statusLabel = "Starting OpenCode..."
        errorMessage = ""

        val t = Thread({
            try {
                val ok = OpenCodeServer.ensureRunning()
                if (!ok) {
                    statusLabel = "Server failed"
                    errorMessage = OpenCodeServer.lastError
                    return@Thread
                }
                statusLabel = "Ready"
                loadModelsBlocking()
                loadSessionsBlocking()
            } catch (e: Exception) {
                statusLabel = "Error"
                errorMessage = e.message ?: e.javaClass.simpleName
            } finally {
                serverConnecting = false
            }
        }, "opencode-connect")
        t.isDaemon = true
        t.start()
    }

    fun refreshModels() {
        if (modelsLoading) return
        val t = Thread({
            if (!OpenCodeServer.running && !OpenCodeServer.ensureRunning()) return@Thread
            loadModelsBlocking()
        }, "opencode-models")
        t.isDaemon = true
        t.start()
    }

    private fun loadModelsBlocking() {
        modelsLoading = true
        try {
            var fetched: List<OpenCodeModel> = emptyList()
            for (attempt in 0 until 12) {
                fetched = try {
                    OpenCodeClient.fetchModels()
                } catch (_: Exception) {
                    emptyList()
                }
                if (fetched.isNotEmpty()) break
                try {
                    Thread.sleep(500)
                } catch (_: InterruptedException) {
                    break
                }
            }
            if (fetched.isNotEmpty()) {
                val hasSelected = fetched.any { it.id == selectedModelId && it.providerId == selectedProviderId }
                val preferred = if (!hasSelected) {
                    fetched.firstOrNull { it.free } ?: fetched.first()
                } else null
                mainHandler.post {
                    models.clear()
                    models.addAll(fetched)
                    if (preferred != null) {
                        selectedProviderId = preferred.providerId
                        selectedModelId = preferred.id
                        AppEnv.saveSelectedModel(preferred.providerId, preferred.id)
                    }
                }
            }
        } finally {
            modelsLoading = false
        }
    }

    fun refreshSessions() {
        if (sessionsLoading) return
        val t = Thread({
            if (!OpenCodeServer.running && !OpenCodeServer.ensureRunning()) return@Thread
            loadSessionsBlocking()
        }, "opencode-sessions")
        t.isDaemon = true
        t.start()
    }

    private fun loadSessionsBlocking() {
        sessionsLoading = true
        try {
            val list = OpenCodeClient.listSessions()
            mainHandler.post {
                sessions.clear()
                sessions.addAll(list)
            }
        } catch (_: Exception) {
        } finally {
            sessionsLoading = false
        }
    }

    fun selectModel(model: OpenCodeModel) {
        selectedProviderId = model.providerId
        selectedModelId = model.id
        AppEnv.saveSelectedModel(model.providerId, model.id)
        val sid = currentSessionId ?: return
        val t = Thread({
            try {
                if (OpenCodeServer.ensureRunning()) {
                    OpenCodeClient.switchModel(sid, model.providerId, model.id)
                }
            } catch (e: Exception) {
                errorMessage = "Could not switch model: ${e.message}"
            }
        }, "opencode-switch-model")
        t.isDaemon = true
        t.start()
    }

    fun newChat() {
        pollGeneration++
        sending = false
        currentSessionId = null
        errorMessage = ""
        synchronized(messages) { messages.clear() }
        statusLabel = if (OpenCodeServer.running) "Ready" else "Idle"
    }

    fun openSession(session: OpenCodeSession) {
        val gen = ++pollGeneration
        sending = false
        currentSessionId = session.id
        errorMessage = ""
        val t = Thread({
            try {
                if (!OpenCodeServer.ensureRunning()) return@Thread
                val (list, err, _) = OpenCodeClient.fetchMessages(session.id)
                if (gen != pollGeneration) return@Thread
                applyServerMessages(list, gen)
                if (err.isNotEmpty()) errorMessage = err
                OpenCodeClient.switchModel(session.id, selectedProviderId, selectedModelId)
            } catch (e: Exception) {
                errorMessage = e.message ?: "Failed to load chat"
            }
        }, "opencode-open-session")
        t.isDaemon = true
        t.start()
    }

    fun send(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || sending) return
        if (!Setup.rootfsReady || !Setup.opencodeReady) {
            errorMessage = "Please complete Setup first."
            return
        }
        errorMessage = ""
        sending = true
        statusLabel = "Connecting..."
        val gen = ++pollGeneration

        // Show user message immediately for responsive UX.
        val tempUserId = "local_user_${System.currentTimeMillis()}"
        val tempAssistantId = "local_pending_${System.currentTimeMillis()}"
        synchronized(messages) {
            messages.add(UiMessage(id = tempUserId, role = "user", text = text))
            messages.add(
                UiMessage(
                    id = tempAssistantId,
                    role = "assistant",
                    text = "",
                    modelName = selectedModelId,
                    pending = true,
                ),
            )
        }

        val t = Thread({
            try {
                if (!OpenCodeServer.ensureRunning()) {
                    throw IllegalStateException(OpenCodeServer.lastError.ifEmpty { "Server is not running" })
                }
                if (models.isEmpty()) loadModelsBlocking()

                val sid = currentSessionId ?: OpenCodeClient.createSession(
                    title = text.take(48).ifBlank { "Chat" },
                ).also { currentSessionId = it }

                if (gen != pollGeneration) return@Thread

                statusLabel = "Using ${selectedModelDisplay()}..."
                OpenCodeClient.switchModel(sid, selectedProviderId, selectedModelId)
                val baselineMsgs = try {
                    OpenCodeClient.fetchMessages(sid).first
                } catch (_: Exception) {
                    emptyList()
                }
                val baselineAssistantCount = baselineMsgs.count { it.role == "assistant" }
                OpenCodeClient.sendPrompt(sid, text)
                statusLabel = "Thinking..."

                val deadline = System.currentTimeMillis() + 180_000L
                while (gen == pollGeneration && System.currentTimeMillis() < deadline) {
                    try {
                        Thread.sleep(450)
                    } catch (_: InterruptedException) {
                        break
                    }
                    if (gen != pollGeneration) break
                    val (serverMsgs, sessionErr, isIdle) = OpenCodeClient.fetchMessages(sid)
                    val assistantCount = serverMsgs.count { it.role == "assistant" }
                    val hasNewReply = assistantCount > baselineAssistantCount
                    if (hasNewReply) {
                        applyServerMessages(serverMsgs, gen, keepPendingIfNotDone = !isIdle)
                    }
                    if (sessionErr.isNotEmpty() && (hasNewReply || isIdle)) {
                        errorMessage = sessionErr
                        mainHandler.post {
                            if (gen == pollGeneration) messages.removeAll { it.id == tempAssistantId }
                        }
                        break
                    }
                    val lastAssistant = serverMsgs.lastOrNull { it.role == "assistant" }
                    if (hasNewReply && (isIdle || lastAssistant?.completed == true)) {
                        if (lastAssistant?.errorText?.isNotEmpty() == true) {
                            errorMessage = lastAssistant.errorText
                        }
                        applyServerMessages(serverMsgs, gen, keepPendingIfNotDone = false)
                        break
                    }
                }
                loadSessionsBlocking()
            } catch (e: Exception) {
                errorMessage = e.message ?: e.javaClass.simpleName
                mainHandler.post {
                    messages.removeAll { it.id == tempAssistantId }
                }
            } finally {
                if (gen == pollGeneration) {
                    sending = false
                    statusLabel = if (OpenCodeServer.running) "Ready" else "Idle"
                }
            }
        }, "opencode-send")
        t.isDaemon = true
        t.start()
    }

    fun stopReply() {
        val sid = currentSessionId
        pollGeneration++
        sending = false
        statusLabel = "Stopped"
        val t = Thread({
            if (sid != null) OpenCodeClient.interrupt(sid)
        }, "opencode-stop")
        t.isDaemon = true
        t.start()
        mainHandler.post {
            val idx = messages.indexOfLast { it.pending }
            if (idx >= 0) {
                val cur = messages[idx]
                if (cur.text.isBlank()) {
                    messages.removeAt(idx)
                } else {
                    messages[idx] = cur.copy(pending = false)
                }
            }
        }
    }

    private fun applyServerMessages(
        list: List<ServerMessage>,
        gen: Int,
        keepPendingIfNotDone: Boolean = false,
    ) {
        val mapped = list.mapIndexed { index, m ->
            val isLast = index == list.lastIndex
            UiMessage(
                id = m.id,
                role = m.role,
                text = m.text,
                reasoning = m.reasoning,
                modelName = m.modelName,
                pending = keepPendingIfNotDone && isLast && m.role == "assistant" && !m.completed,
            )
        }
        mainHandler.post {
            if (gen != pollGeneration) return@post
            messages.clear()
            messages.addAll(mapped)
        }
    }
}
