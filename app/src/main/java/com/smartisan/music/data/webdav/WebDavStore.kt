package com.smartisan.music.data.webdav

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** 用户自挂 WebDAV 网盘配置。密码 Keystore AES-GCM 加密后存本机，不进源码/日志。 */
data class WebDavConfig(
    val serverUrl: String,
    val username: String,
    val password: String,
    /** 根目录（相对服务器地址，可空=服务器根）。 */
    val rootPath: String,
) {
    val configured: Boolean get() = serverUrl.isNotBlank() && username.isNotBlank()

    /** 规范化服务器基址：补 https://（无 scheme 时）、去尾斜杠。 */
    val baseUrl: String
        get() {
            var url = serverUrl.trim()
            if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
                url = "https://$url"
            }
            return url.trimEnd('/')
        }

    /** 根目录绝对路径段（已解码形态，如 /music 或空）。 */
    val rootSegments: List<String>
        get() = rootPath.trim().trim('/').split('/')
            .map { it.trim() }.filter { it.isNotEmpty() }
}

object WebDavStore {
    private const val PrefsName = "webdav_music"
    private const val KeyAlias = "music_webdav_password"

    fun load(context: Context): WebDavConfig? {
        val prefs = prefs(context)
        val server = prefs.getString("server", null)?.takeIf { it.isNotBlank() } ?: return null
        val user = prefs.getString("username", null)?.takeIf { it.isNotBlank() } ?: return null
        val encrypted = prefs.getString("password_enc", null)
        val password = encrypted?.let { decrypt(it) }.orEmpty()
        return WebDavConfig(server, user, password, prefs.getString("root", "").orEmpty())
    }

    fun save(context: Context, config: WebDavConfig) {
        prefs(context).edit()
            .putString("server", config.serverUrl.trim())
            .putString("username", config.username.trim())
            .putString("root", config.rootPath.trim())
            .putString("password_enc", encrypt(config.password))
            .apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KeyAlias, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KeyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + body, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String? = runCatching {
        if (encoded.isEmpty()) return ""
        val raw = Base64.decode(encoded, Base64.NO_WRAP)
        val iv = raw.copyOfRange(0, 12)
        val body = raw.copyOfRange(12, raw.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(body), Charsets.UTF_8)
    }.getOrNull()
}
