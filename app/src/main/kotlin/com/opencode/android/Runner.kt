package com.opencode.android

import android.os.Handler
import android.os.Looper
import android.system.Os
import androidx.compose.runtime.mutableStateListOf
import java.io.File
import java.io.InputStream
import java.util.concurrent.Executors

internal interface ProcessListener {
    fun onOutput(data: String)
    fun onError(data: String)
    fun onExit(code: Int)
}

internal class RunHandle internal constructor(private val process: Process) {
    private val writer = Executors.newSingleThreadExecutor { r ->
        Thread(r, "opencode-stdin").apply { isDaemon = true }
    }

    fun isAlive(): Boolean = process.isAlive

    fun write(text: String) {
        val os = process.outputStream
        val bytes = text.toByteArray(Charsets.UTF_8)
        writer.execute {
            try {
                os.write(bytes)
                os.flush()
            } catch (_: Exception) {
            }
        }
    }

    fun kill() {
        try {
            process.destroy()
            if (process.isAlive) process.destroyForcibly()
        } catch (_: Exception) {
        }
        writer.shutdownNow()
    }
}

/**
 * Executes commands inside the Ubuntu rootfs using PRoot from nativeLibraryDir.
 * Passing --link2symlink emulates hard links required by dpkg/apt on Android app storage.
 */
internal object Runner {
    private val mainHandler = Handler(Looper.getMainLooper())
    val log = mutableStateListOf<String>()

    fun append(line: String) {
        mainHandler.post {
            log.add(line)
            while (log.size > 400) log.removeAt(0)
        }
    }

    fun clearLog() {
        mainHandler.post { log.clear() }
    }

    fun start(
        command: List<String>,
        cwd: String = "/root",
        mergeStderr: Boolean = true,
        extraEnv: Map<String, String> = emptyMap(),
        listener: ProcessListener,
    ): RunHandle? {
        val rootfs = AppEnv.rootfsDir
        val filesDir = AppEnv.filesDir
        val nativeDir = AppEnv.nativeDir
        val proot = AppEnv.nativeLib("libproot.so")
        val loader = AppEnv.nativeLib("libproot-loader.so")
        if (rootfs == null || filesDir == null || nativeDir == null) {
            listener.onError("App storage folders are not initialized yet.")
            return null
        }
        if (proot == null || loader == null) {
            listener.onError(AppEnv.abiProblem() ?: "PRoot native libraries missing.")
            return null
        }
        val bash = File(rootfs, "usr/bin/bash")
        val bashAlt = File(rootfs, "bin/bash")
        if (!bash.exists() && !bashAlt.exists()) {
            listener.onError("Ubuntu is not installed yet. Run Step 1 first.")
            return null
        }

        try {
            Setup.ensureExecutable(rootfs)
        } catch (e: Exception) {
            append("[proot] permission warning: ${e.message}")
        }

        val tmp = File(filesDir, "proot-tmp")
        try {
            if (tmp.exists()) {
                tmp.listFiles()?.forEach { f ->
                    if (f.name.startsWith("proot-")) f.delete()
                }
            } else {
                tmp.mkdirs()
            }
            try {
                Os.chmod(tmp.absolutePath, 493) // 0755
            } catch (_: Exception) {
                tmp.setReadable(true, false)
                tmp.setWritable(true, false)
                tmp.setExecutable(true, false)
            }
        } catch (e: Exception) {
            append("[proot] tmp setup warning: ${e.message}")
        }

        val rootTmp = File(rootfs, "tmp")
        if (!rootTmp.exists()) rootTmp.mkdirs()
        try {
            Os.chmod(rootTmp.absolutePath, 511) // 0777
        } catch (_: Exception) {
            rootTmp.setReadable(true, false)
            rootTmp.setWritable(true, false)
            rootTmp.setExecutable(true, false)
        }

        val workspace = AppEnv.workspaceDir

        val args = ArrayList<String>()
        args.add(proot.absolutePath)
        args.add("--link2symlink")
        args.addAll(listOf("-r", rootfs.absolutePath))
        args.addAll(listOf("-b", "/dev", "-b", "/proc", "-b", "/sys"))
        args.addAll(listOf("-b", "${rootTmp.absolutePath}:/dev/shm"))
        args.addAll(listOf("-b", "${tmp.absolutePath}:/tmp/proot-tmp"))
        if (workspace != null) {
            args.addAll(listOf("-b", "${workspace.absolutePath}:/workspace"))
        }
        args.addAll(listOf("-w", cwd, "-0"))

        val fixedCommand = if (command.isNotEmpty() && (command[0] == "/bin/bash" || command[0] == "bash")) {
            listOf("/usr/bin/bash") + command.drop(1)
        } else {
            command
        }
        args.addAll(fixedCommand)

        val pb = ProcessBuilder(args)
        pb.redirectErrorStream(mergeStderr)
        val env = pb.environment()
        env.remove("LD_PRELOAD")
        env["PROOT_LOADER"] = loader.absolutePath
        env["PROOT_TMP_DIR"] = tmp.absolutePath
        env["PROOT_NO_SECCOMP"] = "1"
        env["LD_LIBRARY_PATH"] = listOf(
            nativeDir.absolutePath,
            "${rootfs.absolutePath}/usr/lib",
            "${rootfs.absolutePath}/usr/lib/aarch64-linux-gnu",
        ).joinToString(":")
        env["HOME"] = "/root"
        env["USER"] = "root"
        env["SHELL"] = "/usr/bin/bash"
        env["TERM"] = "xterm-256color"
        env["LANG"] = "C.UTF-8"
        env["TMPDIR"] = "/tmp"
        env["XDG_CONFIG_HOME"] = "/root/.config"
        env["XDG_DATA_HOME"] = "/root/.local/share"
        env["XDG_STATE_HOME"] = "/root/.local/state"
        env["XDG_CACHE_HOME"] = "/root/.cache"
        env["OPENCODE_DISABLE_AUTOUPDATE"] = "1"
        env["PATH"] = "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
        env.putAll(extraEnv)

        val proc: Process = try {
            pb.start()
        } catch (e: Exception) {
            listener.onError("Could not start PRoot: ${e.message ?: e.javaClass.simpleName}")
            return null
        }

        val handle = RunHandle(proc)
        val outThread = pump(proc.inputStream, "opencode-stdout") { listener.onOutput(it) }
        val errThread = if (mergeStderr) null else pump(proc.errorStream, "opencode-stderr") { listener.onError(it) }
        val waiter = Thread({
            val code = try {
                proc.waitFor()
            } catch (_: Exception) {
                -1
            }
            try {
                outThread.join(2000)
                errThread?.join(2000)
            } catch (_: InterruptedException) {
            }
            listener.onExit(code)
        }, "opencode-wait")
        waiter.isDaemon = true
        waiter.start()
        return handle
    }

    /** Runs a short command synchronously inside PRoot and returns (exitCode, combinedOutput). */
    fun runBlocking(
        command: List<String>,
        cwd: String = "/root",
        extraEnv: Map<String, String> = emptyMap(),
        onLine: ((String) -> Unit)? = null,
    ): Pair<Int, String> {
        val sb = StringBuilder()
        val lineBuf = StringBuilder()
        val done = java.util.concurrent.CountDownLatch(1)
        var exitCode = -1
        val handle = start(
            command = command,
            cwd = cwd,
            mergeStderr = true,
            extraEnv = extraEnv,
            listener = object : ProcessListener {
                override fun onOutput(data: String) {
                    synchronized(sb) {
                        sb.append(data)
                        if (onLine != null) {
                            lineBuf.append(data)
                            while (true) {
                                val idx = lineBuf.indexOf("\n")
                                if (idx < 0) break
                                val line = lineBuf.substring(0, idx).substringAfterLast('\r').trimEnd()
                                lineBuf.delete(0, idx + 1)
                                if (line.isNotEmpty()) onLine(line)
                            }
                        }
                    }
                }

                override fun onError(data: String) {
                    onOutput(data)
                }

                override fun onExit(code: Int) {
                    if (onLine != null) {
                        val rem = lineBuf.toString().trim()
                        if (rem.isNotEmpty()) onLine(rem)
                    }
                    exitCode = code
                    done.countDown()
                }
            },
        ) ?: return -1 to "Failed to launch PRoot"

        try {
            done.await()
        } catch (_: InterruptedException) {
            handle.kill()
        }
        return exitCode to sb.toString()
    }

    private fun pump(stream: InputStream, name: String, sink: (String) -> Unit): Thread {
        val t = Thread({
            try {
                val reader = stream.reader(Charsets.UTF_8)
                val buf = CharArray(4096)
                while (true) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    if (n > 0) sink(String(buf, 0, n))
                }
            } catch (_: Exception) {
            }
        }, name)
        t.isDaemon = true
        t.start()
        return t
    }
}
