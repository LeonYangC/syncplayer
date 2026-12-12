package com.example.syncplayer.playback

import com.example.syncplayer.domain.model.SubtitleCue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleCueSelectorTest {
    private val cues = listOf(
        SubtitleCue(1_000, 2_000, "one"),
        SubtitleCue(1_500, 2_500, "two"),
        SubtitleCue(3_000, 4_000, "three")
    )

    @Test
    fun returnsNullOutsideCueRanges() {
        assertNull(subtitleTextAt(cues, 999))
        assertNull(subtitleTextAt(cues, 2_500))
        assertNull(subtitleTextAt(cues, 4_000))
    }

    @Test
    fun usesInclusiveStartAndExclusiveEnd() {
        assertEquals("one", subtitleTextAt(cues, 1_000))
        assertEquals("two", subtitleTextAt(cues, 2_000))
    }

    @Test
    fun joinsOverlappingCues() {
        assertEquals("one\ntwo", subtitleTextAt(cues, 1_750))
    }
}
