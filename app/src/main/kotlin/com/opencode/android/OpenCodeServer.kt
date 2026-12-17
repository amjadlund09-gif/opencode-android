package com.opencode.android

import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL

/**
 * Starts and monitors the real `opencode serve` HTTP server inside Ubuntu PRoot.
 */
internal object OpenCodeServer {
    var running by mutableStateOf(false)
        private set
    var starting by mutableStateOf(false)
        private set
    var port by mutableStateOf(4096)
        private set
    var lastError by mutableStateOf("")
        private set

    private val lock = Any()
    @Volatile private var handle: RunHandle? = null

    fun baseUrl(): String = "http://127.0.0.1:$port"

    fun authHeader(): String {
        val creds = "opencode:${AppEnv.serverPassword()}"
        return "Basic " + Base64.encodeToString(creds.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    }

    fun ensureRunning(): Boolean {
        synchronized(lock) {
            if (handle?.isAlive() == true && ping()) {
                running = true
                return true
            }
        }
        return startBlocking()
    }

    fun startAsync(onReady: ((Boolean) -> Unit)? = null) {
        val t = Thread({
            val ok = ensureRunning()
            onReady?.invoke(ok)
        }, "opencode-server-start")
        t.isDaemon = true
        t.start()
    }

    fun restartAsync(onReady: ((Boolean) -> Unit)? = null) {
        val t = Thread({
            stop()
            val ok = startBlocking()
            onReady?.invoke(ok)
        }, "opencode-server-restart")
        t.isDaemon = true
        t.start()
    }

    fun stop() {
        val old: RunHandle?
        synchronized(lock) {
            old = handle
            handle = null
            running = false
            starting = false
        }
        old?.kill()
    }

    private fun startBlocking(): Boolean {
        if (!Setup.rootfsReady || !Setup.opencodeReady) {
            lastError = "OpenCode is not installed yet."
            return false
        }
        synchronized(lock) {
            if (handle?.isAlive() == true && ping()) {
                running = true
                return true
            }
            handle?.kill()
            handle = null
            starting = true
            running = false
            lastError = ""
        }

        val chosenPort = choosePort()
        port = chosenPort
        AppEnv.saveServerPort(chosenPort)
        val pass = AppEnv.serverPassword()

        Runner.append("[server] Starting opencode serve on 127.0.0.1:$chosenPort ...")
        val h = Runner.start(
            command = listOf(
                "/usr/local/bin/opencode",
                "serve",
                "--hostname", "127.0.0.1",
                "--port", chosenPort.toString(),
            ),
            cwd = "/workspace",
            mergeStderr = true,
            extraEnv = mapOf("OPENCODE_SERVER_PASSWORD" to pass) + McpSecrets.envMap(),
            listener = object : ProcessListener {
                private val lineBuf = StringBuilder()

                override fun onOutput(data: String) {
                    lineBuf.append(data)
                    while (true) {
                        val nl = lineBuf.indexOf("\n")
                        if (nl < 0) break
                        val line = lineBuf.substring(0, nl).substringAfterLast('\r').trimEnd()
                        lineBuf.delete(0, nl + 1)
                        if (line.isNotEmpty()) Runner.append("[opencode] $line")
                    }
                }

                override fun onError(data: String) {
                    onOutput(data)
                }

                override fun onExit(code: Int) {
                    Runner.append("[server] OpenCode exited (code $code)")
                    synchronized(lock) {
                        if (handle != null && handle?.isAlive() == false) {
                            handle = null
                        }
                        running = false
                        starting = false
                    }
                }
            },
        )

        if (h == null) {
            starting = false
            lastError = "Failed to launch PRoot OpenCode process."
            return false
        }

        synchronized(lock) { handle = h }

        val deadline = System.currentTimeMillis() + 60_000L
        while (System.currentTimeMillis() < deadline) {
            if (!h.isAlive()) break
            if (ping()) {
                starting = false
                running = true
                lastError = ""
                Runner.append("[server] OpenCode server is ready on port $chosenPort.")
                return true
            }
            try {
                Thread.sleep(400)
            } catch (_: InterruptedException) {
                break
            }
        }

        starting = false
        running = false
        lastError = "OpenCode server did not become ready in time. Check the Terminal log."
        Runner.append("[server] $lastError")
        return false
    }

    private fun ping(): Boolean {
        return try {
            val conn = (URL(baseUrl() + "/api/info").openConnection() as HttpURLConnection).apply {
                connectTimeout = 1500
                readTimeout = 2000
                setRequestProperty("Authorization", authHeader())
            }
            try {
                conn.responseCode == 200
            } finally {
                conn.disconnect()
            }
        } catch (_: IOException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun choosePort(): Int {
        val saved = AppEnv.serverPort()
        if (saved in 1024..65535 && isFree(saved)) return saved
        for (p in 4096..4120) {
            if (isFree(p)) return p
        }
        return try {
            ServerSocket(0).use { it.localPort }
        } catch (_: Exception) {
            4096
        }
    }

    private fun isFree(p: Int): Boolean = try {
        ServerSocket(p).use { s ->
            s.reuseAddress = true
            true
        }
    } catch (_: Exception) {
        false
    }
}
