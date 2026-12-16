package com.opencode.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.io.File
import java.security.SecureRandom

/**
 * Paths, preferences, and host-side helpers for the Ubuntu + OpenCode runtime.
 * Everything lives under [Context.getFilesDir], which supports Unix symlinks and chmod.
 */
internal object AppEnv {
    private const val PREFS = "opencode_prefs"
    private const val KEY_MODEL_ID = "selected_model_id"
    private const val KEY_PROVIDER_ID = "selected_provider_id"
    private const val KEY_PASSWORD = "server_password"
    private const val KEY_PORT = "server_port"

    @Volatile var appContext: Context? = null
        private set

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    val filesDir: File?
        get() = appContext?.filesDir

    val rootfsDir: File?
        get() = filesDir?.let { File(it, "ubuntu") }

    val workspaceDir: File?
        get() = filesDir?.let { File(it, "workspace").apply { mkdirs() } }

    val nativeDir: File?
        get() = appContext?.applicationInfo?.nativeLibraryDir?.let { File(it) }

    fun nativeLib(fileName: String): File? =
        nativeDir?.let { File(it, fileName) }?.takeIf { it.exists() }

    /** Returns an error string if this device cannot run our bundled arm64 PRoot binaries. */
    fun abiProblem(): String? {
        if (nativeLib("libproot.so") != null && nativeLib("libproot-loader.so") != null) return null
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        return "PRoot native libraries were not found (device ABI: $abi). Build with arm64-v8a jniLibs."
    }

    fun selectedProvider(): String {
        val c = appContext ?: return "opencode"
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PROVIDER_ID, "opencode") ?: "opencode"
    }

    fun selectedModel(): String {
        val c = appContext ?: return "deepseek-v4.1-flash-free"
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_MODEL_ID, "deepseek-v4.1-flash-free") ?: "deepseek-v4.1-flash-free"
    }

    fun saveSelectedModel(providerId: String, modelId: String) {
        val c = appContext ?: return
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PROVIDER_ID, providerId)
            .putString(KEY_MODEL_ID, modelId)
            .apply()
    }

    fun serverPort(): Int {
        val c = appContext ?: return 4096
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_PORT, 4096)
    }

    fun saveServerPort(port: Int) {
        val c = appContext ?: return
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_PORT, port).apply()
    }

    fun serverPassword(): String {
        val c = appContext ?: return "opencode-local"
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_PASSWORD, "") ?: ""
        if (existing.length >= 24) return existing
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        val generated = bytes.joinToString("") { "%02x".format(it) }
        prefs.edit().putString(KEY_PASSWORD, generated).apply()
        return generated
    }

    fun copyText(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun openUrl(context: Context, url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }
}
