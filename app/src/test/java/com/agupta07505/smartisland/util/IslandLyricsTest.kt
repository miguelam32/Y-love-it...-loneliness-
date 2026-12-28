package com.agupta07505.smartisland.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class IslandLyricsTest {
    @Test
    fun readsAPacketAndKeepsBarsInTheWords() {
        val now = IslandLyrics.parse("NOW|1500|1000|4000|one | two", 7L)
        assertNotNull(now)
        assertEquals("one | two", now!!.line.text)
        assertEquals(1500L, now.positionMs)
        assertEquals(7L, now.receivedAtMs)
    }

    @Test
    fun brokenOrEmptyPacketsShowNothing() {
        assertNull(IslandLyrics.parse("NOW|1500|1000|4000|", 0L))
        assertNull(IslandLyrics.parse("NOW|1500|1000|4000|\u266a", 0L))
        assertNull(IslandLyrics.parse("NOW|x|1000|4000|hola", 0L))
        assertNull(IslandLyrics.parse("POS|1500", 0L))
    }

    @Test
    fun wordTimesAreTakenOutOfTheTextAndDriveTheSinging() {
        val line = IslandLyrics.parseLine("<00:10.00>Hello <00:11.00>world", 10_000L, 12_000L)!!
        assertEquals("Hello world", line.text)
        assertEquals(0f, line.sungChars(9_000L), 0.01f)
        assertEquals(3f, line.sungChars(10_500L), 0.01f)
        assertEquals(6f, line.sungChars(11_000L), 0.01f)
        assertEquals(11f, line.sungChars(12_000L), 0.01f)
    }

    @Test
    fun withoutWordTimesTheSweepDoesNotStretchOverALongGap() {
        val line = LyricLine("hola amor", 0L, 30_000L)
        assertEquals(9f, line.sungChars(1_000L), 0.01f)
        assertEquals(4.5f, line.sungChars(450L), 0.01f)
    }
}
