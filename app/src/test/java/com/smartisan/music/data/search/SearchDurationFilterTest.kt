package com.smartisan.music.data.search

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchDurationFilterTest {

    @Test
    fun shortSongsFilteredUnknownKept() {
        assertFalse(isSearchableSongDuration(1L))
        assertFalse(isSearchableSongDuration(59_999L))
        assertTrue(isSearchableSongDuration(60_000L))
        assertTrue(isSearchableSongDuration(239_000L))
        // 时长字段缺失解析为 0：未知保留，不误杀正常歌。
        assertTrue(isSearchableSongDuration(0L))
    }
}
