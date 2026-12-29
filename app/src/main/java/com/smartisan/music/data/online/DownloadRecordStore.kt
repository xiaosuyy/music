package com.smartisan.music.data.online

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 本应用下载记录：下载成功即持久化在线歌曲 id 与落盘文件名/目录，
 * 之后获取封面歌词可按 id 直达原曲，不再靠歌名搜索猜匹配。
 * 记录只存本机 SharedPreferences，不上传。
 */
internal object DownloadRecordStore {

    data class Record(
        val songId: Long,
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
        val coverUrl: String?,
        val displayName: String,
        val relativePath: String,
    ) {
        fun toSong(): NeteaseSong = NeteaseSong(
            id = songId,
            name = title,
            artistText = artist,
            albumName = album,
            coverUrl = coverUrl,
            durationMs = durationMs,
        )
    }

    private const val PrefsName = "download_records"
    private const val KeyRecords = "records"
    private const val MaxRecords = 2000

    @Synchronized
    fun record(context: Context, song: NeteaseSong, displayName: String, relativePath: String) {
        if (song.id <= 0L || displayName.isBlank()) return
        val records = load(context).filterNot {
            it.songId == song.id ||
                (it.displayName == displayName && it.relativePath == relativePath)
        }
        val updated = (listOf(
            Record(
                songId = song.id,
                title = song.name,
                artist = song.artistText,
                album = song.albumName,
                durationMs = song.durationMs,
                coverUrl = song.coverUrl,
                displayName = displayName,
                relativePath = relativePath,
            ),
        ) + records).take(MaxRecords)
        save(context, updated)
    }

    /** 按落盘文件名+目录精确找；找不到再按歌名+歌手+时长兜底。 */
    fun find(
        context: Context,
        displayName: String?,
        relativePath: String?,
        title: String,
        artist: String,
        durationMs: Long,
    ): Record? {
        val records = load(context)
        if (records.isEmpty()) return null
        if (!displayName.isNullOrBlank()) {
            records.firstOrNull {
                it.displayName == displayName &&
                    (relativePath.isNullOrBlank() || it.relativePath == relativePath ||
                        it.relativePath.trimEnd('/') == relativePath.trimEnd('/'))
            }?.let { return it }
            records.firstOrNull { it.displayName == displayName }?.let { return it }
        }
        val normalizedTitle = normalize(title)
        val normalizedArtist = normalize(artist)
        if (normalizedTitle.isEmpty()) return null
        return records
            .filter {
                normalize(it.title) == normalizedTitle &&
                    (normalizedArtist.isEmpty() || normalize(it.artist) == normalizedArtist ||
                        normalize(it.artist).contains(normalizedArtist) ||
                        normalizedArtist.contains(normalize(it.artist)))
            }
            .minByOrNull {
                if (durationMs > 0 && it.durationMs > 0) {
                    kotlin.math.abs(it.durationMs - durationMs)
                } else {
                    Long.MAX_VALUE
                }
            }
    }

    private fun normalize(value: String): String =
        value.lowercase().replace(Regex("[\\s\\p{P}·・/_\\-]+"), "")

    private fun load(context: Context): List<Record> {
        val raw = context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
            .getString(KeyRecords, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val obj = array.optJSONObject(index) ?: continue
                    val songId = obj.optLong("id")
                    if (songId <= 0L) continue
                    add(
                        Record(
                            songId = songId,
                            title = obj.optString("title"),
                            artist = obj.optString("artist"),
                            album = obj.optString("album"),
                            durationMs = obj.optLong("duration"),
                            coverUrl = obj.optString("cover").takeIf { it.isNotBlank() },
                            displayName = obj.optString("file"),
                            relativePath = obj.optString("path"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun save(context: Context, records: List<Record>) {
        val array = JSONArray()
        records.forEach { record ->
            array.put(
                JSONObject()
                    .put("id", record.songId)
                    .put("title", record.title)
                    .put("artist", record.artist)
                    .put("album", record.album)
                    .put("duration", record.durationMs)
                    .put("cover", record.coverUrl.orEmpty())
                    .put("file", record.displayName)
                    .put("path", record.relativePath),
            )
        }
        context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
            .edit()
            .putString(KeyRecords, array.toString())
            .apply()
    }
}
