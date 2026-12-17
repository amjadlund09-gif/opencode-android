package com.opencode.android

import android.system.Os
import org.json.JSONObject
import java.io.File
import java.io.IOException

internal data class McpMeta(
    val source: String,
    val description: String,
    val envKeys: List<String> = emptyList(),
    val installedAt: Long = 0L,
)

/**
 * Reads and writes the OpenCode v2 configuration file that lives inside the
 * Ubuntu rootfs. Only `mcp.servers` is touched; every other key the user (or
 * OpenCode itself) put in the file is preserved verbatim, and the previous file
 * is kept as `opencode.json.bak` before each write.
 */
internal object McpConfig {
    private const val PREFS = "mcp_meta"
    private const val META_KEY = "servers"

    fun configFile(): File? {
        val root = AppEnv.rootfsDir ?: return null
        return File(root, "root/.config/opencode/opencode.json")
    }

    fun exists(): Boolean = configFile()?.exists() == true

    fun readRoot(): JSONObject {
        val file = configFile()
        if (file == null || !file.exists()) {
            return JSONObject().put("\$schema", "https://opencode.ai/config.json")
        }
        val text = try {
            file.readText(Charsets.UTF_8)
        } catch (e: IOException) {
            throw IOException("Could not read opencode.json: ${e.message}")
        }
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return JSONObject().put("\$schema", "https://opencode.ai/config.json")
        }
        return try {
            JSONObject(trimmed)
        } catch (e: Exception) {
            throw IOException("opencode.json is not valid JSON: ${e.message}")
        }
    }

    /** v2 layout is `mcp.servers.<name>`; v1 put names directly under `mcp`. */
    private fun serverObjects(root: JSONObject): Map<String, JSONObject> {
        val out = LinkedHashMap<String, JSONObject>()
        val mcp = root.optJSONObject("mcp") ?: return out
        val servers = mcp.optJSONObject("servers")
        if (servers != null) {
            for (name in servers.keys()) {
                servers.optJSONObject(name)?.let { out[name] = it }
            }
        }
        for (name in mcp.keys()) {
            if (name == "servers" || name == "timeout") continue
            val obj = mcp.optJSONObject(name) ?: continue
            if (!obj.has("type") && !obj.has("command") && !obj.has("url")) continue
            if (!out.containsKey(name)) out[name] = obj
        }
        return out
    }

    fun loadServers(): List<McpServerSpec> {
        val root = try {
            readRoot()
        } catch (_: Exception) {
            return emptyList()
        }
        val meta = loadMetadata()
        val list = ArrayList<McpServerSpec>()
        for ((name, obj) in serverObjects(root)) {
            val type = obj.optString("type", if (obj.has("url")) "remote" else "local")
            val transport = if (type == "remote") McpTransport.REMOTE else McpTransport.LOCAL
            val command = ArrayList<String>()
            obj.optJSONArray("command")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val part = arr.optString(i, "")
                    if (part.isNotEmpty()) command.add(part)
                }
            }
            val environment = LinkedHashMap<String, String>()
            obj.optJSONObject("environment")?.let { env ->
                for (key in env.keys()) environment[key] = env.optString(key, "")
            }
            val headers = LinkedHashMap<String, String>()
            obj.optJSONObject("headers")?.let { h ->
                for (key in h.keys()) headers[key] = h.optString(key, "")
            }
            val m = meta[name]
            list.add(
                McpServerSpec(
                    name = name,
                    transport = transport,
                    command = command,
                    cwd = obj.optString("cwd", "/workspace").ifEmpty { "/workspace" },
                    url = obj.optString("url", ""),
                    environment = environment,
                    headers = headers,
                    disabled = obj.optBoolean("disabled", false),
                    codemode = obj.optBoolean("codemode", true),
                    source = m?.source ?: "custom",
                    description = m?.description ?: "",
                ),
            )
        }
        return list.sortedBy { it.name.lowercase() }
    }

    fun readServerObject(name: String): JSONObject? = serverObjects(readRoot())[name]

    private fun mcpObject(root: JSONObject): JSONObject {
        val existing = root.optJSONObject("mcp")
        if (existing != null) return existing
        val created = JSONObject()
        root.put("mcp", created)
        return created
    }

    private fun serversObject(root: JSONObject): JSONObject {
        val mcp = mcpObject(root)
        val existing = mcp.optJSONObject("servers")
        if (existing != null) return existing
        val created = JSONObject()
        mcp.put("servers", created)
        return created
    }

    fun writeServer(spec: McpServerSpec, previousName: String? = null) {
        val file = configFile() ?: throw IOException("Ubuntu is not installed yet")
        val root = readRoot()
        val servers = serversObject(root)

        val entry = JSONObject()
        when (spec.transport) {
            McpTransport.LOCAL -> {
                entry.put("type", "local")
                val command = org.json.JSONArray()
                for (part in spec.command) command.put(part)
                entry.put("command", command)
                if (spec.cwd.isNotBlank()) entry.put("cwd", spec.cwd)
                if (spec.environment.isNotEmpty()) {
                    val env = JSONObject()
                    for ((key, value) in spec.environment) env.put(key, value)
                    entry.put("environment", env)
                }
            }
            McpTransport.REMOTE -> {
                entry.put("type", "remote")
                entry.put("url", spec.url)
                if (spec.headers.isNotEmpty()) {
                    val headers = JSONObject()
                    for ((key, value) in spec.headers) headers.put(key, value)
                    entry.put("headers", headers)
                }
            }
        }
        if (spec.disabled) entry.put("disabled", true)
        if (!spec.codemode) entry.put("codemode", false)

        // Keep options this app does not model (timeout, protocol, pool, oauth).
        val previousNameOrSelf = previousName ?: spec.name
        val old = servers.optJSONObject(previousNameOrSelf)
        if (old != null) {
            for (key in old.keys()) {
                if (entry.has(key)) continue
                if (key == "type" || key == "command" || key == "url" || key == "cwd" ||
                    key == "environment" || key == "headers" || key == "disabled" || key == "codemode"
                ) {
                    continue
                }
                entry.put(key, old.get(key))
            }
        }

        if (!root.has("\$schema")) root.put("\$schema", "https://opencode.ai/config.json")
        if (previousName != null && previousName != spec.name) servers.remove(previousName)
        servers.put(spec.name, entry)
        writeRoot(file, root)
    }

    fun setDisabled(name: String, disabled: Boolean) {
        val file = configFile() ?: throw IOException("Ubuntu is not installed yet")
        val root = readRoot()
        val servers = serversObject(root)
        val obj = servers.optJSONObject(name) ?: throw IOException("Server '$name' is not configured")
        if (disabled) obj.put("disabled", true) else obj.remove("disabled")
        servers.put(name, obj)
        writeRoot(file, root)
    }

    fun deleteServer(name: String) {
        val file = configFile() ?: return
        val root = try {
            readRoot()
        } catch (_: Exception) {
            return
        }
        val mcp = root.optJSONObject("mcp") ?: return
        mcp.optJSONObject("servers")?.remove(name)
        // Also remove a leftover v1 entry so it does not come back.
        if (mcp.optJSONObject(name) != null) mcp.remove(name)
        writeRoot(file, root)
    }

    private fun writeRoot(file: File, root: JSONObject) {
        file.parentFile?.mkdirs()
        if (file.exists()) {
            try {
                file.copyTo(File(file.parentFile, "opencode.json.bak"), overwrite = true)
            } catch (_: Exception) {
            }
        }
        val tmp = File(file.parentFile, "opencode.json.tmp")
        tmp.writeText(root.toString(2) + "\n", Charsets.UTF_8)
        try {
            Os.chmod(tmp.absolutePath, 384) // 0600
        } catch (_: Exception) {
            try {
                tmp.setReadable(true, true)
                tmp.setWritable(true, true)
            } catch (_: Exception) {
            }
        }
        if (file.exists() && !file.delete()) {
            throw IOException("Could not replace opencode.json")
        }
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    // ---- Metadata that does not belong in opencode.json --------------------

    private fun metaPrefs(): android.content.SharedPreferences? {
        val c = AppEnv.appContext ?: return null
        return c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
    }

    fun loadMetadata(): Map<String, McpMeta> {
        val p = metaPrefs() ?: return emptyMap()
        val raw = p.getString(META_KEY, "") ?: return emptyMap()
        if (raw.isBlank()) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val out = LinkedHashMap<String, McpMeta>()
            for (name in obj.keys()) {
                val item = obj.optJSONObject(name) ?: continue
                val keys = ArrayList<String>()
                item.optJSONArray("envKeys")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val k = arr.optString(i, "")
                        if (k.isNotEmpty()) keys.add(k)
                    }
                }
                out[name] = McpMeta(
                    source = item.optString("source", "custom"),
                    description = item.optString("description", ""),
                    envKeys = keys,
                    installedAt = item.optLong("installedAt", 0L),
                )
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveMeta(name: String, meta: McpMeta) {
        val p = metaPrefs() ?: return
        val all = LinkedHashMap(loadMetadata())
        all[name] = meta
        val obj = JSONObject()
        for ((key, value) in all) {
            val item = JSONObject()
                .put("source", value.source)
                .put("description", value.description)
                .put("installedAt", if (value.installedAt > 0) value.installedAt else System.currentTimeMillis())
            val arr = org.json.JSONArray()
            for (k in value.envKeys) arr.put(k)
            item.put("envKeys", arr)
            obj.put(key, item)
        }
        p.edit().putString(META_KEY, obj.toString()).apply()
    }

    fun renameMeta(from: String, to: String) {
        if (from == to) return
        val all = LinkedHashMap(loadMetadata())
        val old = all.remove(from) ?: return
        all[to] = old
        val p = metaPrefs() ?: return
        val obj = JSONObject()
        for ((key, value) in all) {
            obj.put(
                key,
                JSONObject()
                    .put("source", value.source)
                    .put("description", value.description)
                    .put("installedAt", value.installedAt)
                    .put("envKeys", org.json.JSONArray(value.envKeys)),
            )
        }
        p.edit().putString(META_KEY, obj.toString()).apply()
    }

    fun deleteMeta(name: String) {
        val p = metaPrefs() ?: return
        val all = LinkedHashMap(loadMetadata())
        if (all.remove(name) == null) return
        val obj = JSONObject()
        for ((key, value) in all) {
            obj.put(
                key,
                JSONObject()
                    .put("source", value.source)
                    .put("description", value.description)
                    .put("installedAt", value.installedAt)
                    .put("envKeys", org.json.JSONArray(value.envKeys)),
            )
        }
        p.edit().putString(META_KEY, obj.toString()).apply()
    }

    fun isConfigured(name: String): Boolean = loadServers().any { it.name == name }
}
