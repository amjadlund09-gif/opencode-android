package com.opencode.android

import android.os.StatFs
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Owns the MCP servers: the config file, the dependency installs, live probes
 * (a real MCP handshake), standalone test processes and OpenCode's own view of
 * the servers.
 *
 * Nothing here is simulated: statuses come from `opencode mcp list` and from an
 * actual `initialize` + `tools/list` exchange performed by mcp-probe.mjs inside
 * the Ubuntu rootfs.
 */
internal object McpManager {
    const val PROBE_PATH = "/root/.config/opencode/mcp-probe.mjs"
    private const val MAX_LOG = 400

    val servers = mutableStateListOf<McpServerSpec>()
    val runtimes = mutableStateMapOf<String, McpRuntime>()
    val installLines = mutableStateListOf<String>()
    val installedPackages = mutableStateMapOf<String, Boolean>()

    var busy by mutableStateOf(false)
        private set
    var busyLabel by mutableStateOf("")
        private set
    var lastError by mutableStateOf("")
        internal set
    var openCodeRaw by mutableStateOf("")
        private set
    var openCodeChecked by mutableStateOf(false)
        private set
    var lastSyncAt by mutableStateOf(0L)
        private set

    private val testHandles = ConcurrentHashMap<String, RunHandle>()

    // ---- Loading ----------------------------------------------------------

    fun reload() {
        val loaded = try {
            McpConfig.loadServers()
        } catch (e: Exception) {
            lastError = e.message ?: "Could not read opencode.json"
            emptyList()
        }
        servers.clear()
        servers.addAll(loaded)
        val names = loaded.map { it.name }.toSet()
        for (name in runtimes.keys.toList()) {
            if (name !in names) runtimes.remove(name)
        }
        for (spec in loaded) {
            val old = runtimes[spec.name]
            val conn = when {
                spec.disabled -> McpConn.DISABLED
                old != null -> old.conn
                else -> McpConn.UNKNOWN
            }
            runtimes[spec.name] = (old ?: McpRuntime()).copy(
                conn = conn,
                processAlive = testHandles[spec.name]?.isAlive() == true,
                probing = old?.probing == true,
            )
        }
        lastSyncAt = System.currentTimeMillis()
    }

    fun runtimeOf(name: String): McpRuntime = runtimes[name] ?: McpRuntime()

    fun specOf(name: String): McpServerSpec? = servers.firstOrNull { it.name == name }

    fun entriesConfigured(): Map<String, McpServerSpec> =
        servers.filter { it.source != "custom" }.associateBy { it.source }

    // ---- Validation -------------------------------------------------------

    private val namePattern = Regex("^[a-z0-9][a-z0-9_-]{0,39}$")
    private val envKeyPattern = Regex("^[A-Za-z_][A-Za-z0-9_]{0,63}$")

    private val allowedCommands = setOf(
        "npx", "node", "npm", "python3", "python", "uvx", "uv", "pipx", "deno", "bunx",
    )

    fun validateName(name: String, previousName: String?): String? {
        if (!namePattern.matches(name)) {
            return "Name must be 1-40 lowercase letters, digits, '-' or '_'."
        }
        if (name != previousName && servers.any { it.name == name }) {
            return "A server named '$name' already exists."
        }
        return null
    }

    fun validate(spec: McpServerSpec, previousName: String?): String? {
        validateName(spec.name, previousName)?.let { return it }
        when (spec.transport) {
            McpTransport.LOCAL -> {
                if (spec.command.isEmpty()) return "Add a command, for example: npx -y @modelcontextprotocol/server-filesystem /workspace"
                for (part in spec.command) {
                    if (part.contains("\u0000") || part.contains("\n")) return "Command arguments may not contain newlines."
                }
                val exe = spec.command.first()
                val allowed = allowedCommands.contains(exe) ||
                    (exe.startsWith("/usr/local/bin/") || exe.startsWith("/usr/bin/") || exe.startsWith("/bin/"))
                if (!allowed) {
                    return "Command must start with npx, node, python3, uvx, pipx or a binary inside /usr/local/bin."
                }
                if (spec.cwd.isNotBlank() && !spec.cwd.startsWith("/")) {
                    return "Working directory must be an absolute path, for example /workspace."
                }
            }
            McpTransport.REMOTE -> {
                if (spec.url.isBlank()) return "Add the MCP endpoint URL."
                val isLocal = spec.url.startsWith("http://127.0.0.1") || spec.url.startsWith("http://localhost")
                if (!spec.url.startsWith("https://") && !isLocal) {
                    return "Remote servers must use https:// (http is only allowed for localhost)."
                }
            }
        }
        for (key in spec.environment.keys) {
            if (!envKeyPattern.matches(key)) return "Environment variable '$key' is not a valid name."
        }
        for (key in spec.headers.keys) {
            if (key.isBlank() || key.contains(":") || key.contains("\n")) return "Header name '$key' is not valid."
        }
        return null
    }

    // ---- Create / edit / delete -------------------------------------------

    /**
     * Writes a server to opencode.json and stores its secret values encrypted.
     * [envValues] holds the raw values entered by the user; the config only gets
     * `{env:...}` references.
     */
    fun saveServer(spec: McpServerSpec, envValues: Map<String, String>, previousName: String? = null): String? {
        validate(spec, previousName)?.let { return it }
        val env = LinkedHashMap<String, String>()
        val headers = LinkedHashMap<String, String>()
        val stored = ArrayList<String>()
        val oldEnvKeys = McpConfig.loadMetadata()[previousName ?: spec.name]?.envKeys ?: emptyList()

        for (key in spec.environment.keys) {
            val value = envValues[key].orEmpty()
            val envName = McpSecrets.envName(spec.name, key)
            if (value.isNotBlank()) {
                if (!McpSecrets.put(spec.name, key, value)) {
                    return "Could not encrypt '$key' with the Android Keystore."
                }
                stored.add(key)
            } else if (McpSecrets.has(spec.name, key)) {
                stored.add(key)
            }
            env[key] = "{env:$envName}"
        }
        for (key in spec.headers.keys) {
            val value = envValues[key].orEmpty()
            val envName = McpSecrets.envName(spec.name, key)
            if (value.isNotBlank()) {
                if (!McpSecrets.put(spec.name, "header:$key", value)) {
                    return "Could not encrypt header '$key' with the Android Keystore."
                }
                stored.add(key)
            } else if (McpSecrets.has(spec.name, "header:$key")) {
                stored.add(key)
            }
            headers[key] = "{env:$envName}"
        }
        // Remove secrets for keys the user deleted.
        val currentKeys = spec.environment.keys + spec.headers.keys
        for (key in oldEnvKeys) {
            if (key !in currentKeys) {
                McpSecrets.remove(spec.name, key)
                McpSecrets.remove(spec.name, "header:$key")
            }
        }

        val prepared = spec.copy(environment = env, headers = headers)
        return try {
            McpConfig.writeServer(prepared, previousName)
            if (previousName != null && previousName != spec.name) {
                McpSecrets.renameServer(previousName, spec.name)
                McpConfig.renameMeta(previousName, spec.name)
                // renaming server env refs means the stored names must follow too
                for (key in spec.environment.keys) {
                    val old = McpSecrets.get(previousName, key)
                    if (old != null && !McpSecrets.has(spec.name, key)) McpSecrets.put(spec.name, key, old)
                }
            }
            McpConfig.saveMeta(
                spec.name,
                McpMeta(
                    source = spec.source,
                    description = spec.description,
                    envKeys = stored,
                    installedAt = System.currentTimeMillis(),
                ),
            )
            lastError = ""
            reload()
            null
        } catch (e: Exception) {
            e.message ?: "Could not write opencode.json"
        }
    }

    fun setDisabled(name: String, disabled: Boolean): String? {
        return try {
            McpConfig.setDisabled(name, disabled)
            reload()
            null
        } catch (e: Exception) {
            e.message ?: "Could not update opencode.json"
        }
    }

    fun deleteServer(name: String, uninstallDependencies: Boolean = false) {
        thread("mcp-delete-$name") {
            stopTest(name)
            McpConfig.deleteServer(name)
            McpSecrets.removeServer(name)
            McpConfig.deleteMeta(name)
            if (uninstallDependencies) {
                val entry = McpCatalog.entry(specOf(name)?.source ?: name)
                if (entry != null) uninstallEntryPackages(entry)
            }
            reload()
            runtimes.remove(name)
        }
    }

    // ---- OpenCode's view (opencode mcp list) ------------------------------

    fun refreshOpenCodeStatus(onDone: (() -> Unit)? = null) {
        if (!Setup.opencodeReady) {
            openCodeRaw = "OpenCode is not installed yet."
            openCodeChecked = false
            onDone?.invoke()
            return
        }
        thread("mcp-opencode-list") {
            val (code, out) = runCommand(
                listOf("/usr/local/bin/opencode", "mcp", "list"),
                cwd = "/workspace",
                timeoutMs = 30_000,
                extraEnv = McpSecrets.envMap(),
                logTag = "mcp",
                quiet = true,
            )
            openCodeRaw = if (out.isBlank()) "(no output, exit ${code})" else out.trim()
            openCodeChecked = true
            applyOpenCodeStatus(openCodeRaw)
            onDone?.invoke()
        }
    }

    private fun applyOpenCodeStatus(raw: String) {
        val lower = raw.lowercase()
        for (spec in servers) {
            val name = spec.name.lowercase()
            val line = raw.lineSequence().firstOrNull { it.lowercase().contains(name) } ?: continue
            val lineLower = line.lowercase()
            val state = when {
                lineLower.contains("needs authentication") || lineLower.contains("needs auth") -> "needs auth"
                lineLower.contains("connected") -> "connected"
                lineLower.contains("failed") || lineLower.contains("error") -> "failed"
                lineLower.contains("disabled") -> "disabled"
                lineLower.contains("starting") || lineLower.contains("connecting") -> "connecting"
                else -> ""
            }
            if (state.isEmpty()) continue
            val rt = runtimeOf(spec.name)
            val conn = when {
                spec.disabled || state == "disabled" -> McpConn.DISABLED
                state == "connected" -> McpConn.CONNECTED
                state == "needs auth" -> McpConn.NEEDS_AUTH
                state == "failed" -> McpConn.FAILED
                else -> McpConn.UNKNOWN
            }
            runtimes[spec.name] = rt.copy(
                openCodeStatus = state,
                openCodeRaw = line.trim(),
                conn = if (rt.conn == McpConn.DISABLED) McpConn.DISABLED else conn,
            )
        }
        if (lower.contains("no mcp servers")) {
            openCodeRaw = raw.trim().ifEmpty { "No MCP servers configured." }
        }
    }

    // ---- Probing (real MCP handshake) -------------------------------------

    fun probe(name: String) {
        val spec = specOf(name) ?: return
        if (spec.disabled) {
            runtimes[name] = runtimeOf(name).copy(conn = McpConn.DISABLED, detail = "Server is disabled")
            return
        }
        runtimes[name] = runtimeOf(name).copy(probing = true, detail = "Connecting…")
        thread("mcp-probe-$name") {
            val result = probeBlocking(spec)
            runtimes[name] = result.copy(
                processAlive = testHandles[name]?.isAlive() == true,
                openCodeStatus = runtimeOf(name).openCodeStatus,
                openCodeRaw = runtimeOf(name).openCodeRaw,
            )
        }
    }

    fun probeAll(onDone: (() -> Unit)? = null) {
        val enabled = servers.filter { !it.disabled }
        if (enabled.isEmpty()) {
            onDone?.invoke()
            return
        }
        thread("mcp-probe-all") {
            for (spec in enabled) {
                runtimes[spec.name] = runtimeOf(spec.name).copy(probing = true, detail = "Connecting…")
                val result = probeBlocking(spec)
                runtimes[spec.name] = result.copy(processAlive = testHandles[spec.name]?.isAlive() == true)
            }
            onDone?.invoke()
        }
    }

    private fun probeBlocking(spec: McpServerSpec): McpRuntime {
        val root = AppEnv.rootfsDir
        if (root == null || !Setup.rootfsReady || !Setup.nodeReady) {
            return McpRuntime(conn = McpConn.FAILED, detail = "Ubuntu and Node.js must be installed first.", source = "probe", checkedAt = System.currentTimeMillis())
        }
        val scriptError = ensureProbeScript(root)
        if (scriptError != null) {
            return McpRuntime(conn = McpConn.FAILED, detail = scriptError, source = "probe", checkedAt = System.currentTimeMillis())
        }

        val payload = JSONObject()
            .put("type", if (spec.transport == McpTransport.REMOTE) "remote" else "local")
            .put("timeout", if (spec.transport == McpTransport.REMOTE) 25_000 else 45_000)
        if (spec.transport == McpTransport.LOCAL) {
            payload.put("command", JSONArray(spec.command))
            payload.put("cwd", spec.cwd.ifBlank { "/workspace" })
            val env = JSONObject()
            for ((key, _) in spec.environment) {
                McpSecrets.get(spec.name, key)?.let { env.put(key, it) }
            }
            payload.put("env", env)
        } else {
            payload.put("url", spec.url)
            val headers = JSONObject()
            for ((key, _) in spec.headers) {
                val secret = McpSecrets.get(spec.name, "header:$key")
                headers.put(key, secret ?: spec.headers[key].orEmpty())
            }
            payload.put("headers", headers)
        }

        val command = listOf(
            "/usr/local/bin/node",
            PROBE_PATH,
            payload.toString(),
        )
        Runner.append("[mcp:${spec.name}] Probing ${spec.commandLine()}")
        val (code, out) = runCommand(
            command,
            cwd = "/root",
            timeoutMs = 90_000,
            logTag = "mcp:${spec.name}",
            quiet = true,
        )
        val marker = out.lineSequence().firstOrNull { it.startsWith("MCP_PROBE_RESULT:") }
            ?: return failedProbe("Probe produced no result (exit $code). ${tail(out)}")

        val json = try {
            JSONObject(marker.substringAfter("MCP_PROBE_RESULT:").trim())
        } catch (e: Exception) {
            return failedProbe("Probe returned malformed JSON: ${e.message}")
        }

        if (!json.optBoolean("ok", false)) {
            val needsAuth = json.optBoolean("needsAuth", false)
            val detail = json.optString("error", "Unknown error")
            val stderr = json.optString("stderr", "")
            return McpRuntime(
                conn = if (needsAuth) McpConn.NEEDS_AUTH else McpConn.FAILED,
                detail = if (stderr.isBlank()) detail else "$detail\n${tail(stderr)}",
                checkedAt = System.currentTimeMillis(),
                source = "probe",
            )
        }

        val tools = ArrayList<McpToolInfo>()
        json.optJSONArray("tools")?.let { arr ->
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                tools.add(McpToolInfo(t.optString("name"), t.optString("description")))
            }
        }
        val serverInfo = json.optJSONObject("serverInfo")
        val label = serverInfo?.optString("name").orEmpty()
        val version = serverInfo?.optString("version").orEmpty()
        val proto = json.optString("protocolVersion")
        val detail = buildString {
            append("MCP handshake OK")
            if (label.isNotBlank()) append(" · $label")
            if (version.isNotBlank()) append(" $version")
            if (proto.isNotBlank()) append(" · protocol $proto")
            append(" · ${tools.size} tool${if (tools.size == 1) "" else "s"}")
        }
        return McpRuntime(
            conn = McpConn.CONNECTED,
            detail = detail,
            tools = tools,
            checkedAt = System.currentTimeMillis(),
            source = "probe",
        )
    }

    private fun failedProbe(message: String) = McpRuntime(
        conn = McpConn.FAILED,
        detail = message,
        checkedAt = System.currentTimeMillis(),
        source = "probe",
    )

    private fun ensureProbeScript(root: File): String? {
        return try {
            val ctx = AppEnv.appContext ?: return "App context not ready"
            val target = File(root, PROBE_PATH.removePrefix("/"))
            val content = ctx.assets.open("mcp-probe.mjs").use { it.readBytes() }
            val upToDate = target.exists() && target.length() == content.size.toLong() &&
                target.readBytes().contentEquals(content)
            if (!upToDate) {
                target.parentFile?.mkdirs()
                target.writeBytes(content)
            }
            null
        } catch (e: Exception) {
            "Could not deploy the probe script: ${e.message}"
        }
    }

    // ---- Standalone test process -----------------------------------------

    fun startTest(name: String): String? {
        val spec = specOf(name) ?: return "Unknown server"
        if (spec.transport != McpTransport.LOCAL) return "Remote servers are hosted elsewhere; use Probe to connect."
        if (testHandles[name]?.isAlive() == true) return null
        val env = LinkedHashMap<String, String>()
        for ((key, _) in spec.environment) {
            McpSecrets.get(name, key)?.let { env[key] = it }
        }
        Runner.append("[mcp:$name] Starting test process: ${spec.command.joinToString(" ")}")
        val handle = Runner.start(
            command = spec.command,
            cwd = spec.cwd.ifBlank { "/workspace" },
            mergeStderr = true,
            extraEnv = env,
            listener = object : ProcessListener {
                private val buf = StringBuilder()
                override fun onOutput(data: String) {
                    buf.append(data)
                    while (true) {
                        val idx = buf.indexOf("\n")
                        if (idx < 0) break
                        val line = buf.substring(0, idx).substringAfterLast('\r').trimEnd()
                        buf.delete(0, idx + 1)
                        if (line.isNotEmpty()) Runner.append("[mcp:$name] $line")
                    }
                }

                override fun onError(data: String) = onOutput(data)

                override fun onExit(code: Int) {
                    Runner.append("[mcp:$name] Test process exited (code $code)")
                    testHandles.remove(name)
                    runtimes[name] = runtimeOf(name).copy(processAlive = false)
                }
            },
        ) ?: return "Could not launch the process inside PRoot"
        testHandles[name] = handle
        runtimes[name] = runtimeOf(name).copy(processAlive = true)
        return null
    }

    fun stopTest(name: String) {
        testHandles.remove(name)?.kill()
        Runner.append("[mcp:$name] Test process stopped")
        if (runtimes.containsKey(name)) {
            runtimes[name] = runtimeOf(name).copy(processAlive = false)
        }
    }

    fun stopAllTests() {
        for (name in testHandles.keys.toList()) stopTest(name)
    }

    // ---- Install / uninstall dependencies ---------------------------------

    fun installEntry(
        entry: McpCatalogEntry,
        name: String,
        envValues: Map<String, String>,
        onDone: ((String?) -> Unit)? = null,
    ) {
        if (busy) {
            onDone?.invoke("Another installation is already running.")
            return
        }
        val spec = entry.spec(name)
        validateName(name, null)?.let {
            onDone?.invoke(it)
            return
        }
        busy = true
        busyLabel = "Installing ${entry.name}…"
        lastError = ""
        installLines.clear()
        thread("mcp-install-${entry.id}") {
            var error: String? = null
            try {
                preflight()
                when (entry.install.kind) {
                    InstallKind.NPM -> installNpm(entry)
                    InstallKind.PIP -> installPip(entry)
                    InstallKind.NONE -> Unit
                }
                val saveError = saveServer(spec, envValues, null)
                if (saveError != null) error = saveError
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            } finally {
                busy = false
                busyLabel = ""
            }
            if (error == null) {
                log("Installed and configured '${spec.name}'.")
                probe(spec.name)
            } else {
                lastError = error
                log("Install failed: $error")
            }
            onDone?.invoke(error)
        }
    }

    fun installDependenciesOnly(entry: McpCatalogEntry, onDone: ((String?) -> Unit)? = null) {
        if (busy) return
        busy = true
        busyLabel = "Installing ${entry.name} dependencies…"
        installLines.clear()
        thread("mcp-deps-${entry.id}") {
            var error: String? = null
            try {
                preflight()
                when (entry.install.kind) {
                    InstallKind.NPM -> installNpm(entry)
                    InstallKind.PIP -> installPip(entry)
                    InstallKind.NONE -> log("${entry.name} needs no local dependencies.")
                }
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            } finally {
                busy = false
                busyLabel = ""
            }
            if (error != null) lastError = error
            else installedPackages[entry.id] = true
            onDone?.invoke(error)
        }
    }

    fun downloadChromium(onDone: ((String?) -> Unit)? = null) {
        if (busy) return
        busy = true
        busyLabel = "Downloading Chromium for Playwright…"
        installLines.clear()
        thread("mcp-chromium") {
            var error: String? = null
            try {
                preflight()
                val (code, _) = runCommand(
                    listOf("/usr/bin/bash", "-lc", "npx -y playwright@latest install chromium"),
                    cwd = "/workspace",
                    timeoutMs = 20 * 60_000,
                    logTag = "mcp",
                )
                if (code != 0) error = "Chromium download failed (exit $code). See the log above."
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            } finally {
                busy = false
                busyLabel = ""
            }
            if (error != null) lastError = error
            onDone?.invoke(error)
        }
    }

    fun uninstallEntry(entry: McpCatalogEntry, onDone: ((String?) -> Unit)? = null) {
        if (busy) return
        busy = true
        busyLabel = "Uninstalling ${entry.name}…"
        thread("mcp-uninstall-${entry.id}") {
            var error: String? = null
            try {
                uninstallEntryPackages(entry)
            } catch (e: Exception) {
                error = e.message
            } finally {
                busy = false
                busyLabel = ""
            }
            onDone?.invoke(error)
        }
    }

    private fun uninstallEntryPackages(entry: McpCatalogEntry) {
        val inUse = servers.any { spec ->
            spec.command.any { part -> entry.install.packages.any { pkg -> part.contains(pkg) } }
        }
        if (inUse) {
            log("${entry.name} packages are still used by a configured server; keeping them.")
            return
        }
        when (entry.install.kind) {
            InstallKind.NPM -> runCommand(
                listOf("/usr/local/bin/npm", "uninstall", "-g") + entry.install.packages,
                cwd = "/workspace",
                timeoutMs = 5 * 60_000,
                logTag = "mcp",
            )
            InstallKind.PIP -> runCommand(
                listOf("/usr/bin/python3", "-m", "pip", "uninstall", "-y") + entry.install.packages,
                cwd = "/workspace",
                timeoutMs = 5 * 60_000,
                logTag = "mcp",
            )
            InstallKind.NONE -> Unit
        }
    }

    private fun preflight() {
        if (!Setup.rootfsReady) throw IllegalStateException("Install Ubuntu first (Setup tab).")
        if (!Setup.nodeReady) throw IllegalStateException("Install Node.js first (Setup tab).")
        val free = freeMegabytes()
        if (free in 1..150) {
            throw IllegalStateException("Not enough free space (${free} MB). At least 150 MB is needed.")
        }
    }

    private fun freeMegabytes(): Long {
        return try {
            val stat = StatFs(AppEnv.filesDir?.absolutePath ?: return 0)
            stat.availableBlocksLong / 1024L * stat.blockSizeLong / 1024L
        } catch (_: Exception) {
            0
        }
    }

    private fun installNpm(entry: McpCatalogEntry) {
        val (npmCode, _) = runCommand(
            listOf("/usr/local/bin/npm", "--version"),
            cwd = "/root",
            timeoutMs = 60_000,
            logTag = "mcp",
        )
        if (npmCode != 0) throw IllegalStateException("npm is not available. Reinstall Node.js from the Setup tab.")
        log("Installing npm package(s): ${entry.install.packages.joinToString(" ")}")
        val (code, _) = runCommand(
            listOf("/usr/local/bin/npm", "install", "-g", "--no-fund", "--no-audit") + entry.install.packages,
            cwd = "/workspace",
            timeoutMs = 15 * 60_000,
            logTag = "mcp",
        )
        if (code != 0) throw IllegalStateException("npm install failed (exit $code)")
        installedPackages[entry.id] = true
    }

    private fun installPip(entry: McpCatalogEntry) {
        ensurePython()
        log("Installing Python package(s): ${entry.install.packages.joinToString(" ")}")
        val (code, _) = runCommand(
            listOf("/usr/bin/python3", "-m", "pip", "install", "--upgrade") + entry.install.packages,
            cwd = "/root",
            timeoutMs = 15 * 60_000,
            logTag = "mcp",
        )
        if (code != 0) throw IllegalStateException("pip install failed (exit $code)")
        installedPackages[entry.id] = true
    }

    private fun ensurePython() {
        val (ok, _) = runCommand(
            listOf("/usr/bin/bash", "-lc", "python3 -m pip --version"),
            cwd = "/root",
            timeoutMs = 30_000,
            logTag = "mcp",
        )
        if (ok == 0) return
        log("python3/pip missing; installing from Ubuntu repositories…")
        val script = """
            set -e
            ${Setup.aptPreamble()}
            apt-get update
            apt-get install -y --no-install-recommends python3 python3-pip python3-venv ca-certificates
            python3 -m pip --version
        """.trimIndent()
        val (code, _) = runCommand(
            listOf("/usr/bin/bash", "-lc", script),
            cwd = "/root",
            timeoutMs = 15 * 60_000,
            logTag = "mcp",
        )
        if (code != 0) throw IllegalStateException("Could not install python3/pip (exit $code)")
    }

    // ---- Apply to OpenCode ------------------------------------------------

    fun restartOpenCode(onDone: ((Boolean) -> Unit)? = null) {
        if (!Setup.opencodeReady) {
            lastError = "OpenCode is not installed yet."
            onDone?.invoke(false)
            return
        }
        OpenCodeServer.restartAsync { ok ->
            if (ok) {
                log("OpenCode restarted; MCP servers reconnect from opencode.json.")
                refreshOpenCodeStatus()
            } else {
                lastError = OpenCodeServer.lastError
            }
            onDone?.invoke(ok)
        }
    }

    // ---- Process helpers --------------------------------------------------

    private fun runCommand(
        command: List<String>,
        cwd: String = "/root",
        timeoutMs: Long = 300_000,
        extraEnv: Map<String, String> = emptyMap(),
        logTag: String = "mcp",
        quiet: Boolean = false,
    ): Pair<Int, String> {
        val out = StringBuilder()
        val lineBuf = StringBuilder()
        val latch = CountDownLatch(1)
        var exitCode = -1
        val handle = Runner.start(
            command = command,
            cwd = cwd,
            mergeStderr = true,
            extraEnv = extraEnv,
            listener = object : ProcessListener {
                override fun onOutput(data: String) {
                    synchronized(out) {
                        out.append(data)
                        lineBuf.append(data)
                        while (true) {
                            val idx = lineBuf.indexOf("\n")
                            if (idx < 0) break
                            val line = lineBuf.substring(0, idx).substringAfterLast('\r').trimEnd()
                            lineBuf.delete(0, idx + 1)
                            if (line.isNotEmpty()) {
                                if (!quiet) log(line)
                            }
                        }
                    }
                }

                override fun onError(data: String) = onOutput(data)

                override fun onExit(code: Int) {
                    val rest = lineBuf.toString().trim()
                    if (rest.isNotEmpty() && !quiet) log(rest)
                    exitCode = code
                    latch.countDown()
                }
            },
        ) ?: return -1 to "Could not start PRoot"
        val finished = latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) {
            handle.kill()
            log("Command timed out after ${timeoutMs / 1000}s: ${command.joinToString(" ")}")
            return -1 to (out.toString() + "\n[timed out]")
        }
        return exitCode to out.toString()
    }

    private fun log(line: String) {
        Runner.append("[mcp] $line")
        installLines.add(line)
        while (installLines.size > MAX_LOG) installLines.removeAt(0)
    }

    private fun tail(text: String, max: Int = 600): String {
        val clean = text.trim()
        return if (clean.length <= max) clean else clean.takeLast(max)
    }

    private fun thread(name: String, block: () -> Unit) {
        Thread(block, name).apply { isDaemon = true }.start()
    }
}
