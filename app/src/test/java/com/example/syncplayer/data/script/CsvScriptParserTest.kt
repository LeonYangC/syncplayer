package com.example.syncplayer.data.script

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvScriptParserTest {
    private val parser = CsvScriptParser()

    @Test
    fun parsesUfoThreeColumnTenthsOfSeconds() {
        val script = parser.parse(
            videoName = "ufo",
            csvText = """
                0,0,0
                3539,0,20
                3541,0,20
                3657,1,40
            """.trimIndent()
        ).getOrThrow()

        assertEquals(4, script.actions.size)
        assertEquals(353_900L, script.actions[1].atMs)
        assertEquals(20, script.actions[1].position)
        assertEquals(false, script.actions[1].clockwise)
        assertEquals(365_700L, script.actions[3].atMs)
        assertEquals(40, script.actions[3].position)
        assertEquals(true, script.actions[3].clockwise)
    }

    @Test
    fun parsesHeaderWithDecimalSeconds() {
        val script = parser.parse(
            videoName = "seconds",
            csvText = """
                time,pos
                1.5,0.2
                2.0,0.8
            """.trimIndent()
        ).getOrThrow()

        assertEquals(1500L, script.actions[0].atMs)
        assertEquals(20, script.actions[0].position)
        assertEquals(2000L, script.actions[1].atMs)
        assertEquals(80, script.actions[1].position)
    }
}
