package com.opencode.android

import android.system.Os
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.Paths
import java.security.MessageDigest

/**
 * Installs and maintains the PRoot Ubuntu 22.04 + Node.js + OpenCode CLI environment.
 * Mirrors the 3-step pipeline: Ubuntu rootfs -> Node.js binary -> OpenCode CLI (@opencode/cli).
 */
internal object Setup {
    const val OPENCODE_REPO_URL = "https://github.com/anomalyco/opencode"
    const val ROOTFS_RELEASE_URL = "https://github.com/antigem/antigem/releases/tag/rootfs-v2"

    private const val UBUNTU_URL =
        "https://cdimage.ubuntu.com/ubuntu-base/releases/jammy/release/ubuntu-base-22.04-base-arm64.tar.gz"
    private const val NODE_VERSION = "v26.15.0"
    private const val NODE_URL =
        "https://nodejs.org/dist/v26.15.0/node-v26.15.0-linux-arm64.tar.gz"
    private const val OPENCODE_LATEST_URL = "https://opencode.ai/update/api/latest/cli/npm"
    private const val OPENCODE_NPM_FALLBACK = "https://registry.npmjs.org/@opencode%2Fcli/latest"

    var busy by mutableStateOf(false)
        private set
    var progress by mutableStateOf("")
        private set
    var progressFraction by mutableFloatStateOf(-1f)
        private set
    var rootfsReady by mutableStateOf(false)
        private set
    var nodeReady by mutableStateOf(false)
        private set
    var opencodeReady by mutableStateOf(false)
        private set
    var opencodeVersion by mutableStateOf("")
        private set
    var cancellable by mutableStateOf(false)
        private set

    @Volatile private var cancelled = false
    @Volatile private var currentHandle: RunHandle? = null

    fun refresh() {
        val root = AppEnv.rootfsDir
        if (root == null) {
            rootfsReady = false
            nodeReady = false
            opencodeReady = false
            return
        }
        rootfsReady = File(root, "usr/bin/bash").exists() || File(root, "bin/bash").exists()
        nodeReady = hasBinary(root, "node")
        opencodeReady = hasBinary(root, "opencode")
    }

    private fun hasBinary(root: File, name: String): Boolean {
        for (dir in listOf("usr/local/bin", "usr/bin")) {
            val f = File(root, "$dir/$name")
            if (f.exists() || Files.isSymbolicLink(f.toPath())) return true
        }
        return false
    }

    // ---- Step 1: Ubuntu 22.04 Base ARM64 ---------------------------------------------------

    fun installRootfs(onSuccess: (() -> Unit)? = null) {
        if (busy) return
        val files = AppEnv.filesDir
        val root = AppEnv.rootfsDir
        if (files == null || root == null) {
            progress = "App directories not ready."
            return
        }
        beginTask("Downloading Ubuntu 22.04 (arm64)...", allowCancel = true)
        Runner.append("[setup] Downloading Ubuntu ...")
        runBg("opencode-setup-ubuntu") {
            var ok = false
            try {
                val archive = File(files, "ubuntu-base.tar.gz")
                downloadTo(UBUNTU_URL, archive) { done, total ->
                    val mb = done / 1048576
                    if (total > 0) {
                        progressFraction = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        progress = "Downloading Ubuntu: $mb / ${total / 1048576} MB"
                    } else {
                        progressFraction = -1f
                        progress = "Downloading Ubuntu: $mb MB"
                    }
                }
                checkCancelled()
                progressFraction = -1f
                progress = "Unpacking Ubuntu..."
                if (root.exists()) root.deleteRecursively()
                root.mkdirs()
                extractTarGz(archive, root) { count ->
                    progress = "Unpacking Ubuntu: $count files"
                }
                checkCancelled()
                progress = "Configuring Ubuntu..."
                configure(root)
                archive.delete()
                Runner.append("[setup] Ubuntu is ready.")
                progress = "Ubuntu is ready."
                progressFraction = 1f
                ok = true
            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                Runner.append("[setup] Ubuntu failed: $msg")
                progress = if (cancelled) "Cancelled." else "Failed: $msg"
            } finally {
                endTask()
            }
            if (ok) onSuccess?.invoke()
        }
    }

    // ---- Step 2: Node.js Official ARM64 Binary ----------------------------------------------

    fun installNode(onSuccess: (() -> Unit)? = null) {
        if (busy) return
        val files = AppEnv.filesDir
        val root = AppEnv.rootfsDir
        if (files == null || root == null || !rootfsReady) {
            progress = "Install Ubuntu first."
            return
        }
        beginTask("Downloading Node.js $NODE_VERSION...", allowCancel = true)
        Runner.append("[setup] Downloading Node.js $NODE_VERSION (official binary, no apt) ...")
        runBg("opencode-setup-node") {
            var ok = false
            try {
                val archive = File(files, "node-linux-arm64.tar.gz")
                downloadTo(NODE_URL, archive) { done, total ->
                    val mb = done / 1048576
                    if (total > 0) {
                        progressFraction = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        progress = "Downloading Node.js: $mb / ${total / 1048576} MB"
                    } else {
                        progressFraction = -1f
                        progress = "Downloading Node.js: $mb MB"
                    }
                }
                checkCancelled()
                progressFraction = -1f
                progress = "Extracting Node.js..."
                Runner.append("[setup] Extracting Node.js ...")
                val staging = File(files, "node-extract")
                if (staging.exists()) staging.deleteRecursively()
                staging.mkdirs()
                extractTarGz(archive, staging) { count ->
                    progress = "Extracting Node.js: $count files"
                }

                val top = staging.listFiles()?.firstOrNull { it.isDirectory }
                    ?: throw IOException("Node archive had no top directory")
                val dest = File(root, "usr/local")
                dest.mkdirs()
                for (dirName in listOf("bin", "lib", "share", "include")) {
                    val src = File(top, dirName)
                    if (src.exists()) copyTree(src, File(dest, dirName))
                }
                val binDir = File(dest, "bin")
                binDir.listFiles()?.forEach { f ->
                    if (f.isFile || Files.isSymbolicLink(f.toPath())) {
                        chmodBestEffort(f, 493)
                    }
                }
                archive.delete()
                staging.deleteRecursively()

                if (!hasBinary(root, "node")) {
                    throw IOException("node binary missing after extraction")
                }
                Runner.append("[setup] Node.js $NODE_VERSION installed into /usr/local.")
                progress = "Node.js $NODE_VERSION installed."
                progressFraction = 1f
                ok = true
            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                Runner.append("[setup] Node.js failed: $msg")
                progress = if (cancelled) "Cancelled." else "Failed: $msg"
            } finally {
                endTask()
            }
            if (ok) onSuccess?.invoke()
        }
    }

    // ---- Step 3: OpenCode CLI (@opencode/cli-linux-arm64) + runtime libs ---------------------

    fun installOpenCode(onSuccess: (() -> Unit)? = null) {
        if (busy) return
        val files = AppEnv.filesDir
        val root = AppEnv.rootfsDir
        if (files == null || root == null || !rootfsReady || !nodeReady) {
            progress = "Install Ubuntu and Node.js first."
            return
        }
        beginTask("Preparing OpenCode runtime...", allowCancel = true)
        Runner.append("[setup] Preparing OpenCode runtime dependencies ...")
        runBg("opencode-setup-cli") {
            var ok = false
            try {
                // Ensure libatomic1 (for Node) and ca-certificates (for HTTPS in PRoot) are installed.
                val hasCerts = File(root, "etc/ssl/certs/ca-certificates.crt").exists()
                val (nodeRc, _) = Runner.runBlocking(listOf("/usr/bin/bash", "-lc", "node -v >/dev/null 2>&1"))
                if (nodeRc != 0 || !hasCerts) {
                    progress = "Installing libatomic1 & ca-certificates..."
                    Runner.append("[setup] Installing libatomic1 and ca-certificates via apt ...")
                    val script = """
                        set -e
                        ${aptPreamble()}
                        apt-get update
                        apt-get install -y --no-install-recommends libatomic1 ca-certificates
                        node -v
                    """.trimIndent()
                    val (rc, _) = runScriptBlocking(script)
                    if (rc != 0) throw IOException("apt runtime dependency setup failed (code $rc)")
                }
                checkCancelled()

                progress = "Resolving latest OpenCode CLI..."
                Runner.append("[setup] Resolving latest @opencode/cli release ...")
                val (version, pkgName) = resolveLatestOpenCode()
                Runner.append("[setup] OpenCode v$version ($pkgName)")

                val armPkg = pkgName.replace(Regex("/cli$"), "/cli-linux-arm64")
                val metaUrl = "https://registry.npmjs.org/" + armPkg.replace("/", "%2F") + "/" + version
                val pkgMeta = JSONObject(httpGetText(metaUrl))
                val dist = pkgMeta.getJSONObject("dist")
                val tarballUrl = dist.getString("tarball")
                val integrity = dist.optString("integrity", "")

                val tgz = File(files, "opencode-cli.tgz")
                if (tgz.exists()) tgz.delete()
                downloadTo(tarballUrl, tgz) { done, total ->
                    val mb = done / 1048576
                    if (total > 0) {
                        progressFraction = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        progress = "Downloading OpenCode v$version: $mb / ${total / 1048576} MB"
                    } else {
                        progressFraction = -1f
                        progress = "Downloading OpenCode v$version: $mb MB"
                    }
                }
                checkCancelled()

                if (integrity.startsWith("sha512-")) {
                    progressFraction = -1f
                    progress = "Verifying OpenCode checksum..."
                    val expected = integrity.substring(7)
                    val actual = sha512Base64(tgz)
                    if (actual != expected) {
                        tgz.delete()
                        throw IOException("OpenCode tarball checksum mismatch")
                    }
                    Runner.append("[setup] Checksum OK (sha512)")
                }

                progress = "Unpacking OpenCode binary..."
                val binOut = File(root, "usr/local/bin/opencode")
                extractSingleFromTarGz(tgz, "package/bin/opencode", binOut)
                tgz.delete()
                chmodBestEffort(binOut, 493)

                writeDefaultOpenCodeConfig(root)

                progress = "Verifying opencode --version..."
                val (vRc, vOut) = Runner.runBlocking(listOf("/usr/bin/bash", "-lc", "opencode --version"))
                if (vRc != 0) {
                    throw IOException("opencode --version failed (code $vRc): ${vOut.trim()}")
                }
                val ver = vOut.lineSequence().lastOrNull { it.isNotBlank() }?.trim().orEmpty()
                opencodeVersion = ver.ifEmpty { "v$version" }
                Runner.append("[setup] OpenCode ready: $opencodeVersion")
                progress = "OpenCode $opencodeVersion installed."
                progressFraction = 1f
                ok = true
            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                Runner.append("[setup] OpenCode failed: $msg")
                progress = if (cancelled) "Cancelled." else "Failed: $msg"
            } finally {
                endTask()
            }
            if (ok) onSuccess?.invoke()
        }
    }

    /** Convenience sequential installer: Ubuntu -> Node.js -> OpenCode. */
    fun installAll(onComplete: (() -> Unit)? = null) {
        if (busy) return
        when {
            !rootfsReady -> installRootfs {
                installNode {
                    installOpenCode {
                        onComplete?.invoke()
                    }
                }
            }
            !nodeReady -> installNode {
                installOpenCode {
                    onComplete?.invoke()
                }
            }
            !opencodeReady -> installOpenCode {
                onComplete?.invoke()
            }
            else -> onComplete?.invoke()
        }
    }

    // ---- Maintenance -------------------------------------------------------------------------

    fun repairDpkg() {
        if (busy || !rootfsReady) return
        beginTask("Repairing dpkg / apt...", allowCancel = true)
        Runner.append("[setup] Running dpkg/apt repair ...")
        runBg("opencode-repair") {
            try {
                val script = """
                    ${aptPreamble()}
                    apt-get update || true
                    echo "Repair complete."
                """.trimIndent()
                val (rc, _) = runScriptBlocking(script)
                progress = if (rc == 0) "Repair finished." else "Repair exited with code $rc."
            } catch (e: Exception) {
                progress = "Repair failed: ${e.message}"
            } finally {
                endTask()
            }
        }
    }

    fun deleteRootfs() {
        if (busy) return
        val root = AppEnv.rootfsDir ?: return
        beginTask("Deleting Ubuntu environment...", allowCancel = false)
        Runner.append("[setup] Stopping server and deleting Ubuntu rootfs ...")
        runBg("opencode-delete") {
            try {
                OpenCodeServer.stop()
                if (root.exists()) root.deleteRecursively()
                opencodeVersion = ""
                Runner.append("[setup] Ubuntu rootfs deleted.")
                progress = "Ubuntu deleted. You can reinstall anytime."
            } catch (e: Exception) {
                Runner.append("[setup] Delete failed: ${e.message}")
                progress = "Delete failed: ${e.message}"
            } finally {
                refresh()
                endTask()
            }
        }
    }

    fun cancel() {
        cancelled = true
        currentHandle?.kill()
        Runner.append("[setup] Cancelling ...")
        progress = "Cancelling..."
    }

    // ---- Helpers -----------------------------------------------------------------------------

    private fun beginTask(label: String, allowCancel: Boolean) {
        cancelled = false
        busy = true
        cancellable = allowCancel
        progressFraction = -1f
        progress = label
    }

    private fun endTask() {
        currentHandle = null
        cancellable = false
        busy = false
        refresh()
    }

    private fun runBg(name: String, block: () -> Unit) {
        val t = Thread(block, name)
        t.isDaemon = true
        t.start()
    }

    private fun checkCancelled() {
        if (cancelled) throw IOException("Cancelled by user")
    }

    private fun runScriptBlocking(script: String): Pair<Int, String> {
        val sb = StringBuilder()
        val lineBuf = StringBuilder()
        val latch = java.util.concurrent.CountDownLatch(1)
        var exitCode = -1
        val handle = Runner.start(
            command = listOf("/usr/bin/bash", "-lc", script),
            cwd = "/root",
            mergeStderr = true,
            listener = object : ProcessListener {
                override fun onOutput(data: String) {
                    sb.append(data)
                    lineBuf.append(data)
                    while (true) {
                        val nl = lineBuf.indexOf("\n")
                        if (nl < 0) break
                        val line = lineBuf.substring(0, nl).substringAfterLast('\r').trimEnd()
                        lineBuf.delete(0, nl + 1)
                        if (line.isNotEmpty()) Runner.append(line)
                    }
                }

                override fun onError(data: String) {
                    onOutput(data)
                }

                override fun onExit(code: Int) {
                    val rest = lineBuf.toString().trim()
                    if (rest.isNotEmpty()) Runner.append(rest)
                    exitCode = code
                    latch.countDown()
                }
            },
        ) ?: return -1 to "PRoot launch failed"
        currentHandle = handle
        latch.await()
        currentHandle = null
        return exitCode to sb.toString()
    }

    private fun resolveLatestOpenCode(): Pair<String, String> {
        try {
            val latest = JSONObject(httpGetText(OPENCODE_LATEST_URL))
            val ver = latest.optString("version", "")
            val pkg = latest.optJSONObject("metadata")?.optString("package", "").orEmpty()
                .ifEmpty { "@opencode/cli" }
            if (ver.isNotEmpty()) return ver to pkg
        } catch (_: Exception) {
        }
        val npm = JSONObject(httpGetText(OPENCODE_NPM_FALLBACK))
        val ver = npm.getString("version")
        return ver to "@opencode/cli"
    }

    private fun httpGetText(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 30000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "OpenCode-Android/1.0")
        }
        try {
            if (conn.responseCode !in 200..299) {
                throw IOException("HTTP ${conn.responseCode} from $url")
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadTo(url: String, target: File, onProgress: (done: Long, total: Long) -> Unit) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 60000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "OpenCode-Android/1.0")
        }
        try {
            if (conn.responseCode !in 200..299) {
                throw IOException("Download failed: HTTP ${conn.responseCode}")
            }
            val total = conn.contentLengthLong
            var done = 0L
            var lastShown = 0L
            conn.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    val buf = ByteArray(65536)
                    while (true) {
                        checkCancelled()
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (done - lastShown > 256 * 1024) {
                            lastShown = done
                            onProgress(done, total)
                        }
                    }
                }
            }
            onProgress(done, total)
        } finally {
            conn.disconnect()
        }
    }

    private fun sha512Base64(file: File): String {
        val md = MessageDigest.getInstance("SHA-512")
        FileInputStream(file).use { input ->
            val buf = ByteArray(131072)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return Base64.encodeToString(md.digest(), Base64.NO_WRAP)
    }

    private fun extractTarGz(archive: File, root: File, onCount: (Int) -> Unit) {
        val rootPath = root.canonicalPath
        var count = 0
        GzipCompressorInputStream(BufferedInputStream(FileInputStream(archive), 65536)).use { gz ->
            TarArchiveInputStream(gz).use { tar ->
                while (true) {
                    checkCancelled()
                    val entry: TarArchiveEntry = tar.nextEntry ?: break
                    val name = entry.name.removePrefix("./").trimEnd('/')
                    if (name.isEmpty()) continue
                    val dest = File(root, name)
                    if (!dest.canonicalPath.startsWith(rootPath)) continue

                    when {
                        entry.isDirectory -> {
                            dest.mkdirs()
                            chmodBestEffort(dest, 493)
                        }
                        entry.isSymbolicLink -> {
                            dest.parentFile?.mkdirs()
                            if (dest.exists() || Files.isSymbolicLink(dest.toPath())) dest.delete()
                            Files.createSymbolicLink(dest.toPath(), Paths.get(entry.linkName))
                        }
                        entry.isLink -> {
                            dest.parentFile?.mkdirs()
                            val target = File(root, entry.linkName.removePrefix("./"))
                            if (dest.exists()) dest.delete()
                            try {
                                Files.createLink(dest.toPath(), target.toPath())
                            } catch (_: Exception) {
                                if (target.exists()) target.copyTo(dest, overwrite = true)
                            }
                        }
                        entry.isFile -> {
                            dest.parentFile?.mkdirs()
                            FileOutputStream(dest).use { out -> tar.copyTo(out) }
                            val mode = if ((entry.mode and 73) != 0) 493 else 420 // 0755 or 0644
                            chmodBestEffort(dest, mode)
                        }
                    }
                    count++
                    if (count % 350 == 0) onCount(count)
                }
            }
        }
        onCount(count)
    }

    private fun extractSingleFromTarGz(archive: File, matchEntry: String, dest: File) {
        dest.parentFile?.mkdirs()
        GzipCompressorInputStream(BufferedInputStream(FileInputStream(archive), 65536)).use { gz ->
            TarArchiveInputStream(gz).use { tar ->
                while (true) {
                    val entry: TarArchiveEntry = tar.nextEntry ?: break
                    val name = entry.name.removePrefix("./")
                    if (entry.isFile && (name == matchEntry || name.endsWith("/bin/opencode"))) {
                        val tmp = File(dest.parentFile, "${dest.name}.tmp")
                        FileOutputStream(tmp).use { out -> tar.copyTo(out) }
                        if (dest.exists()) dest.delete()
                        if (!tmp.renameTo(dest)) {
                            tmp.copyTo(dest, overwrite = true)
                            tmp.delete()
                        }
                        return
                    }
                }
            }
        }
        throw IOException("Entry '$matchEntry' was not found in OpenCode archive")
    }

    private fun copyTree(src: File, dest: File) {
        if (Files.isSymbolicLink(src.toPath())) {
            dest.parentFile?.mkdirs()
            if (dest.exists() || Files.isSymbolicLink(dest.toPath())) dest.delete()
            val target = Files.readSymbolicLink(src.toPath())
            Files.createSymbolicLink(dest.toPath(), target)
            return
        }
        if (src.isDirectory) {
            dest.mkdirs()
            src.listFiles()?.forEach { child -> copyTree(child, File(dest, child.name)) }
        } else {
            dest.parentFile?.mkdirs()
            src.inputStream().use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            }
        }
    }

    private fun configure(root: File) {
        val resolv = File(root, "etc/resolv.conf")
        if (resolv.exists() || Files.isSymbolicLink(resolv.toPath())) resolv.delete()
        resolv.parentFile?.mkdirs()
        resolv.writeText("nameserver 8.8.8.8\nnameserver 1.1.1.1\n")

        val aptConf = File(root, "etc/apt/apt.conf.d/99proot")
        aptConf.parentFile?.mkdirs()
        aptConf.writeText(
            """
            APT::Sandbox::User "root";
            Dpkg::Options {
                "--force-confdef";
                "--force-confold";
            };
            """.trimIndent() + "\n",
        )

        val writableDirs = listOf(
            "tmp", "root", "var", "var/tmp", "var/log", "var/cache",
            "var/cache/apt", "var/cache/apt/archives", "var/cache/apt/archives/partial",
            "var/lib", "var/lib/dpkg", "var/lib/dpkg/updates", "var/lib/dpkg/info",
            "var/lib/dpkg/alternatives", "var/lib/apt", "var/lib/apt/lists",
            "var/lib/apt/lists/partial", "etc/apt/apt.conf.d",
        )
        for (rel in writableDirs) {
            val d = File(root, rel)
            d.mkdirs()
            chmodBestEffort(d, 511) // 0777
        }

        val status = File(root, "var/lib/dpkg/status")
        if (status.exists()) chmodBestEffort(status, 438) // 0666

        fixPermissions(root)
    }

    fun ensureExecutable(root: File) = fixPermissions(root)

    private fun fixPermissions(root: File) {
        val modeExe = 493 // 0755
        val dirs = listOf(
            "", "bin", "sbin", "usr", "usr/bin", "usr/sbin", "usr/local", "usr/local/bin",
            "usr/lib", "usr/lib64", "lib", "lib64", "lib/aarch64-linux-gnu",
            "usr/lib/aarch64-linux-gnu", "tmp", "root", "etc", "var", "var/tmp",
            "var/log", "var/cache", "var/lib", "var/lib/dpkg", "var/lib/apt", "dev", "proc", "sys",
        )
        for (rel in dirs) {
            val d = if (rel.isEmpty()) root else File(root, rel)
            if (d.exists()) {
                val mode = if (rel.startsWith("var") || rel == "tmp") 511 else modeExe
                chmodResolved(d, mode)
            }
        }
        for (rel in listOf("var/lib/dpkg/status", "var/lib/dpkg/lock", "var/lib/dpkg/lock-frontend")) {
            val f = File(root, rel)
            if (f.exists()) chmodBestEffort(f, 438)
        }
        for (rel in listOf("bin", "sbin", "usr/bin", "usr/sbin", "usr/local/bin")) {
            val dir = File(root, rel)
            val real = try { dir.canonicalFile } catch (_: Exception) { dir }
            if (!real.isDirectory) continue
            real.listFiles()?.forEach { f ->
                if (f.isFile || Files.isSymbolicLink(f.toPath())) chmodResolved(f, modeExe)
            }
        }
        for (rel in listOf(
            "lib/ld-linux-aarch64.so.1",
            "lib64/ld-linux-aarch64.so.1",
            "usr/lib/aarch64-linux-gnu/ld-linux-aarch64.so.1",
            "lib/aarch64-linux-gnu/ld-linux-aarch64.so.1",
            "usr/lib/ld-linux-aarch64.so.1",
        )) {
            val f = File(root, rel)
            if (f.exists() || Files.isSymbolicLink(f.toPath())) chmodResolved(f, modeExe)
        }
        for (rel in listOf("lib", "lib64", "usr/lib", "usr/lib64", "lib/aarch64-linux-gnu", "usr/lib/aarch64-linux-gnu")) {
            val dir = File(root, rel)
            val real = try { dir.canonicalFile } catch (_: Exception) { dir }
            if (!real.isDirectory) continue
            chmodResolved(real, modeExe)
            real.listFiles()?.forEach { f ->
                if (f.isFile || Files.isSymbolicLink(f.toPath())) {
                    if (f.name.startsWith("ld-") || f.name.contains("ld-linux")) {
                        chmodResolved(f, modeExe)
                    } else {
                        chmodResolved(f, 420)
                    }
                }
            }
        }
    }

    private fun chmodResolved(f: File, mode: Int) {
        val target = try { f.canonicalFile } catch (_: Exception) { f }
        if (target.exists()) chmodBestEffort(target, mode)
        if (f.exists() || Files.isSymbolicLink(f.toPath())) chmodBestEffort(f, mode)
    }

    private fun chmodBestEffort(f: File, mode: Int) {
        try {
            Os.chmod(f.absolutePath, mode)
        } catch (_: Exception) {
            try {
                f.setReadable(true, false)
                if ((mode and 146) != 0) f.setWritable(true, (mode and 18) == 0)
                if ((mode and 73) != 0 || f.isDirectory) f.setExecutable(true, false)
            } catch (_: Exception) {
            }
        }
    }

    private fun writeDefaultOpenCodeConfig(root: File) {
        val cfg = File(root, "root/.config/opencode/opencode.json")
        if (cfg.exists()) return
        cfg.parentFile?.mkdirs()
        cfg.writeText(
            """
            {
              "${'$'}schema": "https://opencode.ai/config.json"
            }
            """.trimIndent() + "\n",
            Charsets.UTF_8,
        )
    }

    internal fun aptPreamble(): String = """
        export DEBIAN_FRONTEND=noninteractive
        export APT_LISTCHANGES_FRONTEND=none
        export TMPDIR=/tmp
        mkdir -p /etc/apt/apt.conf.d /etc/dpkg/dpkg.cfg.d
        echo 'Dpkg::Use-Pty "0";' > /etc/apt/apt.conf.d/98nopty
        echo 'force-unsafe-io' > /etc/dpkg/dpkg.cfg.d/90unsafe-io
        mkdir -p /var/lib/dpkg/updates /var/lib/dpkg/info /var/lib/dpkg/alternatives
        mkdir -p /var/cache/apt/archives/partial /var/lib/apt/lists/partial /var/log
        chmod -R a+rwx /var/lib/dpkg /var/cache/apt /var/lib/apt /var/log /tmp 2>/dev/null || true
        chmod a+rw /var/lib/dpkg/status 2>/dev/null || true
        dpkg --configure -a || true
        apt-get -f install -y || true
    """.trimIndent()
}
