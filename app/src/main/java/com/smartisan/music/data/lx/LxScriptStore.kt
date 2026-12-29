package com.smartisan.music.data.lx

import android.content.Context
import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/** LX 脚本头部注释元数据（@name/@version/@author 等，只读前 80 行）。 */
data class LxScriptMetadata(
    val name: String? = null,
    val version: String? = null,
    val author: String? = null,
    val description: String? = null,
) {
    companion object {
        private val Field = Regex("""^\s*(?:[*#/]\s*)?@([A-Za-z][\w-]*)\s+(.+?)\s*$""")

        fun parse(script: String): LxScriptMetadata {
            val values = linkedMapOf<String, String>()
            for (line in script.lineSequence().take(80)) {
                val match = Field.find(line) ?: continue
                values[match.groupValues[1].lowercase()] = match.groupValues[2].trim()
            }
            return LxScriptMetadata(
                name = values["name"],
                version = values["version"],
                author = values["author"],
                description = values["description"],
            )
        }
    }
}

data class LxScriptInfo(
    val id: String,
    val metadata: LxScriptMetadata,
    val importedAtMs: Long,
) {
    val displayName: String
        get() = metadata.name?.takeIf { it.isNotBlank() } ?: "未命名脚本"
}

/**
 * LX 脚本存储：源码落 filesDir/lx-scripts/<sha>.js，索引存 SharedPreferences。
 * 脚本只在本机运行，不上传；删除即删文件。
 */
class LxScriptStore(context: Context) {
    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, "lx-scripts").apply { mkdirs() }
    private val preferences =
        appContext.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)

    fun list(): List<LxScriptInfo> {
        val raw = preferences.getString(IndexKey, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("id")
                if (id.isBlank() || !fileFor(id).isFile) continue
                add(
                    LxScriptInfo(
                        id = id,
                        metadata =
                            LxScriptMetadata(
                                name = item.optString("name").takeIf { it.isNotBlank() },
                                version = item.optString("version").takeIf { it.isNotBlank() },
                                author = item.optString("author").takeIf { it.isNotBlank() },
                                description =
                                    item.optString("description").takeIf { it.isNotBlank() },
                            ),
                        importedAtMs = item.optLong("importedAt"),
                    )
                )
            }
        }
    }

    fun source(id: String): String? =
        fileFor(id).takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }

    /** 导入脚本源码，返回信息；同内容重复导入覆盖同一 id。 */
    fun import(source: String): LxScriptInfo {
        require(source.isNotBlank()) { "脚本内容为空" }
        require(source.length <= MaxScriptChars) { "脚本过大" }
        val id =
            MessageDigest.getInstance("SHA-256")
                .digest(source.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
                .take(24)
        fileFor(id).writeText(source)
        val info =
            LxScriptInfo(
                id = id,
                metadata = LxScriptMetadata.parse(source),
                importedAtMs = System.currentTimeMillis(),
            )
        saveIndex(list().filterNot { it.id == id } + info)
        return info
    }

    fun delete(id: String) {
        fileFor(id).delete()
        saveIndex(list().filterNot { it.id == id })
        LxRuntime.evict(id)
    }

    private fun fileFor(id: String): File = File(dir, "$id.js")

    private fun saveIndex(items: List<LxScriptInfo>) {
        val array = JSONArray()
        items.forEach { info ->
            array.put(
                JSONObject()
                    .put("id", info.id)
                    .put("name", info.metadata.name.orEmpty())
                    .put("version", info.metadata.version.orEmpty())
                    .put("author", info.metadata.author.orEmpty())
                    .put("description", info.metadata.description.orEmpty())
                    .put("importedAt", info.importedAtMs)
            )
        }
        preferences.edit().putString(IndexKey, array.toString()).apply()
    }

    companion object {
        private const val PreferencesName = "lx_scripts"
        private const val IndexKey = "index"
        const val MaxScriptChars = 4 * 1024 * 1024
    }
}
