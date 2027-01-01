package com.smartisan.music.data.search

/** 搜索结果最短时长：明确短于 1 分钟的片段/铃声不进搜索结果。 */
const val MinSearchSongDurationMs: Long = 60_000L

/**
 * 时长是否可进搜索结果。
 *
 * 各渠道时长字段：默认渠道 dt/duration（毫秒），kw DURATION、kg duration、
 * tx interval（秒），mg duration（秒/毫秒已在解析层归一）。字段缺失时
 * 解析为 0，属未知时长——保留不误杀正常歌；只过滤明确在 (0, 60s) 的结果。
 */
fun isSearchableSongDuration(durationMs: Long): Boolean =
    durationMs <= 0L || durationMs >= MinSearchSongDurationMs
