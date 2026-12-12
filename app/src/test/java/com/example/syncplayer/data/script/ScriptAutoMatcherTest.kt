package com.example.syncplayer.data.script

import org.junit.Assert.assertEquals
import org.junit.Test

class ScriptAutoMatcherTest {
    @Test
    fun matchesSameNameCsv() {
        val match = ScriptAutoMatcher.findMatch(
            listOf(
                NamedDocument("track.mp3", "media"),
                NamedDocument("track.csv", "script")
            )
        )

        assertEquals("track.mp3", match?.media?.name)
        assertEquals("track.csv", match?.script?.name)
    }

    @Test
    fun matchesUfoSuffixCsv() {
        val match = ScriptAutoMatcher.findMatch(
            listOf(
                NamedDocument("01_男の子の乳首の役割.mp3", "media"),
                NamedDocument("01_男の子の乳首の役割UFO.csv", "script")
            )
        )

        assertEquals("01_男の子の乳首の役割.mp3", match?.media?.name)
        assertEquals("01_男の子の乳首の役割UFO.csv", match?.script?.name)
    }

    @Test
    fun matchesScriptForPickedMedia() {
        val script = ScriptAutoMatcher.findScriptForMedia(
            mediaName = "track.wav",
            scripts = listOf(
                NamedDocument("other.csv", "other"),
                NamedDocument("trackUFO.csv", "script")
            )
        )

        assertEquals("trackUFO.csv", script?.name)
    }

    @Test
    fun matchesSimilarTitleWhenExactNameIsMissing() {
        val script = ScriptAutoMatcher.findScriptForMedia(
            mediaName = "03 乳首責め手コキと乳首舐めバキュームフェラ射精.mp3",
            scripts = listOf(
                NamedDocument("unrelated.csv", "other"),
                NamedDocument("03 乳首責め手コキと乳首舐めバキュームフェラ射精(UFOTW)_緩和.csv", "script")
            )
        )

        assertEquals("03 乳首責め手コキと乳首舐めバキュームフェラ射精(UFOTW)_緩和.csv", script?.name)
    }

    @Test
    fun doesNotMatchLowSimilarityTitle() {
        val script = ScriptAutoMatcher.findScriptForMedia(
            mediaName = "track.wav",
            scripts = listOf(
                NamedDocument("completely different title.csv", "other")
            )
        )

        assertEquals(null, script)
    }

    @Test
    fun exactMatchWinsOverSimilarMatch() {
        val script = ScriptAutoMatcher.findScriptForMedia(
            mediaName = "track.mp3",
            scripts = listOf(
                NamedDocument("track remix UFO.csv", "similar"),
                NamedDocument("track.csv", "exact")
            )
        )

        assertEquals("track.csv", script?.name)
    }
}
