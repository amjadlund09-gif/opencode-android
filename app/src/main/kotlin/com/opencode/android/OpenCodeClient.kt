package com.opencode.android

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal data class OpenCodeModel(
    val id: String,
    val providerId: String,
    val name: String,
    val free: Boolean,
    val contextTokens: Int,
) {
    val fullId: String get() = "$providerId/$id"
}

internal data class OpenCodeSession(
    val id: String,
    val title: String,
    val updatedAt: Long,
)

internal data class ServerMessage(
    val id: String,
    val role: String, // "user" | "assistant"
    val text: String,
    val reasoning: String,
    val modelName: String,
    val completed: Boolean,
    val errorText: String,
    val createdAt: Long,
)

internal data class IntegrationInfo(
    val id: String,
    val name: String,
    val hasKey: Boolean,
    val oauthMethodId: String,
    val oauthLabel: String,
    val connectedCount: Int,
)

internal data class CredentialInfo(
    val id: String,
    val integrationId: String,
    val label: String,
    val active: Boolean,
)

internal data class OAuthAttempt(
    val integrationId: String,
    val attemptId: String,
    val url: String,
    val instructions: String,
    val mode: String, // "auto" | "code"
    val paste: Boolean,
)

/**
 * HTTP v2 client for the local `opencode serve` instance running inside Ubuntu PRoot.
 */
internal object OpenCodeClient {

    fun fetchModels(): List<OpenCodeModel> {
        val obj = requestJson("GET", "/api/model")
        val arr = obj.optJSONArray("data") ?: JSONArray()
        val list = ArrayList<OpenCodeModel>(arr.length())
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val id = m.optString("id")
            val providerId = m.optString("providerID").ifEmpty { m.optString("providerId") }
            if (id.isEmpty() || providerId.isEmpty()) continue
            val type = m.optString("type", "chat")
            if (type != "chat") continue
            val name = m.optString("name", id)
            val context = m.optJSONObject("limit")?.optInt("context", 0) ?: 0
            val free = isFreeCost(m) || (providerId == "opencode" && (id.endsWith("-free") || id == "big-pickle"))
            list.add(OpenCodeModel(id = id, providerId = providerId, name = name, free = free, contextTokens = context))
        }
        return list.sortedWith(compareBy({ !it.free }, { it.providerId != "opencode" }, { it.name.lowercase() }))
    }

    private fun isFreeCost(m: JSONObject): Boolean {
        val costArr = m.optJSONArray("cost")
        if (costArr != null && costArr.length() > 0) {
            val c = costArr.optJSONObject(0) ?: return false
            return c.optDouble("input", 1.0) == 0.0 && c.optDouble("output", 1.0) == 0.0
        }
        val costObj = m.optJSONObject("cost")
        if (costObj != null) {
            return costObj.optDouble("input", 1.0) == 0.0 && costObj.optDouble("output", 1.0) == 0.0
        }
        return false
    }

    fun fetchIntegrations(): List<IntegrationInfo> {
        val obj = requestJson("GET", "/api/integration")
        val arr = obj.optJSONArray("data") ?: JSONArray()
        val list = ArrayList<IntegrationInfo>(arr.length())
        for (i in 0 until arr.length()) {
            val it = arr.optJSONObject(i) ?: continue
            val id = it.optString("id")
            if (id.isEmpty()) continue
            val name = it.optString("name", id).ifBlank { id }
            val methods = it.optJSONArray("methods") ?: JSONArray()
            var hasKey = false
            var oauthId = ""
            var oauthLabel = ""
            for (j in 0 until methods.length()) {
                val m = methods.optJSONObject(j) ?: continue
                when (m.optString("type")) {
                    "key" -> hasKey = true
                    "oauth" -> if (oauthId.isEmpty()) {
                        oauthId = m.optString("id")
                        oauthLabel = m.optString("label", "Sign in")
                    }
                }
            }
            if (!hasKey && oauthId.isEmpty()) continue
            val connCount = it.optJSONArray("connections")?.length() ?: 0
            list.add(
                IntegrationInfo(
                    id = id,
                    name = name,
                    hasKey = hasKey,
                    oauthMethodId = oauthId,
                    oauthLabel = oauthLabel,
                    connectedCount = connCount,
                ),
            )
        }
        return list
    }

    fun fetchCredentials(): List<CredentialInfo> {
        val obj = requestJson("GET", "/api/credential")
        val arr = obj.optJSONArray("data") ?: JSONArray()
        val list = ArrayList<CredentialInfo>(arr.length())
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val id = c.optString("id")
            if (id.isEmpty()) continue
            list.add(
                CredentialInfo(
                    id = id,
                    integrationId = c.optString("integrationID"),
                    label = c.optString("label", "").ifBlank { c.optString("integrationID") },
                    active = c.optBoolean("active", false),
                ),
            )
        }
        return list
    }

    fun connectKey(integrationId: String, key: String, label: String = "") {
        val body = JSONObject().put("key", key.trim())
        if (label.isNotBlank()) body.put("label", label.trim())
        requestJson("POST", "/api/integration/$integrationId/connect/key", body)
    }

    fun startOAuth(integrationId: String, methodId: String, answer: JSONObject? = null): OAuthAttempt {
        val body = JSONObject().put("methodID", methodId)
        if (answer != null) body.put("answer", answer)
        val res = requestJson("POST", "/api/integration/$integrationId/connect/oauth", body)
        val d = res.getJSONObject("data")
        return OAuthAttempt(
            integrationId = integrationId,
            attemptId = d.getString("attemptID"),
            url = d.optString("url"),
            instructions = d.optString("instructions"),
            mode = d.optString("mode", "auto"),
            paste = d.optBoolean("paste", false),
        )
    }

    fun pollOAuth(integrationId: String, attemptId: String): Pair<String, String> {
        val res = requestJson("GET", "/api/integration/$integrationId/connect/oauth/$attemptId")
        val d = res.getJSONObject("data")
        return d.optString("status", "pending") to d.optString("message", "")
    }

    fun completeOAuth(integrationId: String, attemptId: String, code: String?) {
        val body = JSONObject()
        if (!code.isNullOrBlank()) body.put("code", code.trim())
        requestJson("POST", "/api/integration/$integrationId/connect/oauth/$attemptId/complete", body)
    }

    fun cancelOAuth(integrationId: String, attemptId: String) {
        try {
            requestJson("DELETE", "/api/integration/$integrationId/connect/oauth/$attemptId")
        } catch (_: Exception) {
        }
    }

    fun activateCredential(credentialId: String) {
        requestJson("POST", "/api/credential/$credentialId/activate", JSONObject())
    }

    fun deleteCredential(credentialId: String) {
        requestJson("DELETE", "/api/credential/$credentialId")
    }

    fun listSessions(): List<OpenCodeSession> {
        val obj = requestJson("GET", "/api/session?limit=30&order=desc")
        val arr = obj.optJSONArray("data") ?: JSONArray()
        val list = ArrayList<OpenCodeSession>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val id = s.optString("id")
            if (id.isEmpty()) continue
            val title = s.optString("title", "Chat").ifBlank { "Chat" }
            val updated = s.optJSONObject("time")?.optLong("updated", 0L) ?: 0L
            list.add(OpenCodeSession(id = id, title = title, updatedAt = updated))
        }
        return list
    }

    fun createSession(title: String = "Chat"): String {
        val body = JSONObject().put("title", title)
        val obj = requestJson("POST", "/api/session", body)
        return obj.getJSONObject("data").getString("id")
    }

    fun switchModel(sessionId: String, providerId: String, modelId: String) {
        val modelRef = JSONObject()
            .put("providerID", providerId)
            .put("id", modelId)
        val body = JSONObject().put("model", modelRef)
        requestJson("POST", "/api/session/$sessionId/model", body)
    }

    fun sendPrompt(sessionId: String, text: String) {
        val body = JSONObject().put("text", text)
        requestJson("POST", "/api/session/$sessionId/prompt", body)
    }

    fun interrupt(sessionId: String) {
        try {
            requestJson("POST", "/api/session/$sessionId/interrupt", JSONObject())
        } catch (_: Exception) {
        }
    }

    /**
     * Fetches session messages and returns (messagesSortedOldestFirst, sessionErrorIfAny, isIdle).
     */
    fun fetchMessages(sessionId: String): Triple<List<ServerMessage>, String, Boolean> {
        val obj = requestJson("GET", "/api/session/$sessionId/message?limit=100")
        val arr = obj.optJSONArray("data") ?: JSONArray()
        val items = ArrayList<ServerMessage>()
        var latestIdleTime = -1L
        var latestMsgTime = -1L
        var sessionErr = ""

        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val type = item.optString("type")
            val created = item.optJSONObject("time")?.optLong("created", 0L) ?: 0L
            when (type) {
                "user" -> {
                    latestMsgTime = maxOf(latestMsgTime, created)
                    items.add(
                        ServerMessage(
                            id = item.optString("id"),
                            role = "user",
                            text = item.optString("text"),
                            reasoning = "",
                            modelName = "",
                            completed = true,
                            errorText = "",
                            createdAt = created,
                        ),
                    )
                }
                "assistant" -> {
                    latestMsgTime = maxOf(latestMsgTime, created)
                    val content = item.optJSONArray("content") ?: JSONArray()
                    val textSb = StringBuilder()
                    val reasonSb = StringBuilder()
                    for (j in 0 until content.length()) {
                        val part = content.optJSONObject(j) ?: continue
                        when (part.optString("type")) {
                            "text" -> {
                                val t = part.optString("text")
                                if (t.isNotEmpty()) textSb.append(t)
                            }
                            "reasoning" -> {
                                val r = part.optString("text")
                                if (r.isNotEmpty()) reasonSb.append(r)
                            }
                            "tool" -> {
                                val tName = part.optString("name", "tool")
                                if (textSb.isNotEmpty()) textSb.append("\n")
                                textSb.append("[").append(tName).append("]")
                            }
                        }
                    }
                    val timeObj = item.optJSONObject("time")
                    val completed = timeObj?.has("completed") == true || item.optString("finish").isNotEmpty()
                    val modelId = item.optJSONObject("model")?.optString("id").orEmpty()
                    val err = extractError(item.optJSONObject("error"))
                    items.add(
                        ServerMessage(
                            id = item.optString("id"),
                            role = "assistant",
                            text = textSb.toString(),
                            reasoning = reasonSb.toString(),
                            modelName = modelId,
                            completed = completed,
                            errorText = err,
                            createdAt = created,
                        ),
                    )
                }
                "idle" -> {
                    if (created > latestIdleTime) {
                        latestIdleTime = created
                        if (item.optString("outcome") == "failed") {
                            sessionErr = extractError(item.optJSONObject("error"))
                                .ifEmpty { "Request failed" }
                        }
                    }
                }
            }
        }

        items.sortBy { it.createdAt }
        val isIdle = latestIdleTime >= latestMsgTime && latestIdleTime >= 0L
        return Triple(items, sessionErr, isIdle)
    }

    private fun extractError(err: JSONObject?): String {
        if (err == null) return ""
        val msg = err.optString("message").ifEmpty {
            err.optJSONObject("data")?.optString("message").orEmpty()
        }
        return msg.ifEmpty { err.optString("name", "") }
    }

    private fun requestJson(method: String, path: String, body: JSONObject? = null): JSONObject {
        val conn = (URL(OpenCodeServer.baseUrl() + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 30_000
            setRequestProperty("Authorization", OpenCodeServer.authHeader())
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) {
                conn.outputStream.use { os ->
                    os.write(body.toString().toByteArray(Charsets.UTF_8))
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IOException("HTTP $code: ${text.take(300)}")
            }
            if (text.isBlank()) return JSONObject()
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }
}
