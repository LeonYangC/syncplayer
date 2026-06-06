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
}
