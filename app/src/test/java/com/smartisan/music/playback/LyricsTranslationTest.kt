package com.smartisan.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTranslationTest {

    private fun lyrics(raw: String) = parseEmbeddedLyricsText(raw, hintedByKey = true)!!

    @Test
    fun exactTimestampMerge() {
        val merged =
            mergeLyricsTranslation(
                lyrics("[00:01.00]hello\n[00:05.00]world"),
                "[00:01.00]你好\n[00:05.00]世界",
            )!!
        assertEquals("你好", merged.lines[0].translation)
        assertEquals("世界", merged.lines[1].translation)
        assertTrue(merged.hasTranslation)
    }

    @Test
    fun smallDeviationWithinTolerance() {
        val merged =
            mergeLyricsTranslation(
                lyrics("[00:01.00]hello"),
                "[00:01.40]你好",
            )!!
        assertEquals("你好", merged.lines[0].translation)
    }

    @Test
    fun misalignedTranslationOmitted() {
        val merged =
            mergeLyricsTranslation(
                lyrics("[00:01.00]hello\n[00:20.00]world"),
                "[00:10.00]对不齐",
            )!!
        assertTrue(merged.lines.all { it.translation.isEmpty() })
        assertFalse(merged.hasTranslation)
    }

    @Test
    fun emptyTranslationKeepsOriginal() {
        val original = lyrics("[00:01.00]hello")
        assertEquals(original, mergeLyricsTranslation(original, ""))
        assertEquals(original, mergeLyricsTranslation(original, null))
    }

    @Test
    fun missingLineTranslationStaysEmpty() {
        val merged =
            mergeLyricsTranslation(
                lyrics("[00:01.00]hello\n[00:05.00]world"),
                "[00:01.00]你好",
            )!!
        assertEquals("你好", merged.lines[0].translation)
        assertEquals("", merged.lines[1].translation)
    }
}
