package com.opencode.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * API keys and tokens for MCP servers.
 *
 * Values are encrypted with an AES-256-GCM key held by the Android Keystore
 * (non-exportable), and only the ciphertext is written to SharedPreferences.
 * Config files only ever contain `{env:NAME}` references, so a config dump or a
 * log line never exposes a secret.
 */
internal object McpSecrets {
    private const val PREFS = "mcp_secrets"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "mcp_secrets_aes_v1"
    private const val SEP = "\u0000"

    private fun prefs(): android.content.SharedPreferences? {
        val c: Context = AppEnv.appContext ?: return null
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String? {
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val iv = cipher.iv
            val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            Base64.encodeToString(iv + body, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    private fun decrypt(stored: String): String? {
        return try {
            val raw = Base64.decode(stored, Base64.NO_WRAP)
            if (raw.size < 13) return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
            String(cipher.doFinal(raw.copyOfRange(12, raw.size)), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun sanitize(raw: String): String {
        val out = StringBuilder(raw.length)
        for (ch in raw) {
            out.append(if (ch.isLetterOrDigit()) ch.uppercaseChar() else '_')
        }
        return out.toString()
    }

    fun envName(server: String, key: String): String = "MCP_${sanitize(server)}_${sanitize(key)}"

    fun put(server: String, key: String, value: String): Boolean {
        val p = prefs() ?: return false
        if (value.isEmpty()) {
            p.edit().remove(server + SEP + key).apply()
            return true
        }
        val enc = encrypt(value) ?: return false
        p.edit().putString(server + SEP + key, enc).apply()
        return true
    }

    fun get(server: String, key: String): String? {
        val stored = prefs()?.getString(server + SEP + key, null) ?: return null
        return decrypt(stored)
    }

    fun has(server: String, key: String): Boolean =
        prefs()?.contains(server + SEP + key) == true

    fun remove(server: String, key: String) {
        prefs()?.edit()?.remove(server + SEP + key)?.apply()
    }

    fun removeServer(server: String) {
        val p = prefs() ?: return
        val prefix = server + SEP
        val edit = p.edit()
        for (key in p.all.keys) {
            if (key.startsWith(prefix)) edit.remove(key)
        }
        edit.apply()
    }

    fun renameServer(from: String, to: String) {
        if (from == to) return
        val p = prefs() ?: return
        val edit = p.edit()
        for ((key, value) in p.all) {
            if (key.startsWith(from + SEP) && value is String) {
                edit.remove(key)
                edit.putString(to + SEP + key.substringAfter(SEP), value)
            }
        }
        edit.apply()
    }

    /** Every stored secret as environment variable names OpenCode can substitute. */
    fun envMap(): Map<String, String> {
        val p = prefs() ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        for ((storedKey, value) in p.all) {
            if (value !is String) continue
            val parts = storedKey.split(SEP)
            if (parts.size != 2) continue
            val plain = decrypt(value) ?: continue
            if (plain.isEmpty()) continue
            out[envName(parts[0], parts[1])] = plain
        }
        return out
    }

    fun keysFor(server: String): List<String> {
        val p = prefs() ?: return emptyList()
        return p.all.keys
            .filter { it.startsWith(server + SEP) }
            .map { it.substringAfter(SEP) }
            .sorted()
    }
}
