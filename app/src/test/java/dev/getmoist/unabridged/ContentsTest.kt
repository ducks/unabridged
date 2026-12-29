package dev.getmoist.unabridged

import dev.getmoist.unabridged.library.Chapter
import dev.getmoist.unabridged.library.Part
import dev.getmoist.unabridged.playback.Point
import dev.getmoist.unabridged.playback.contents
import dev.getmoist.unabridged.playback.currentSection
import org.junit.Assert.*
import org.junit.Test

class ContentsTest {
    private val first = Part("a", "book", "one", 0, "First", 90000)
    private val second = Part("b", "book", "two", 1, "Second", 120000)
    private val chapters =
        listOf(
            Chapter("end", "b", 50000, "Last"),
            Chapter("unrelated", "c", 0, "Another book"),
            Chapter("begin", "b", 0, "Opening"),
        )

    @Test
    fun bookTimesAndSeekTargetsUseDifferentOrigins() {
        val list = listOf(first, second).contents(chapters)
        assertEquals(listOf("First", "Opening", "Last"), list.map { it.title })
        assertEquals(listOf(0L, 90000L, 140000L), list.map { it.start })
        assertEquals(listOf(90000L, 50000L, 70000L), list.map { it.duration })
        assertEquals(Point(1, 50000), list.last().point)
        assertEquals(1, list.currentSection(Point(1, 49999)))
        assertEquals(2, list.currentSection(Point(1, 50000)))
        assertEquals(2, list.currentSection(Point(1, 120000)))
    }

    @Test
    fun continuousBookHasNoInventedChapters() {
        assertTrue(listOf(first).contents(chapters).isEmpty())
        val list = listOf(second).contents(chapters.take(1))
        assertEquals(-1, list.currentSection(Point(0, 0)))
        assertEquals(0, list.currentSection(Point(0, 50000)))
    }

    @Test
    fun reorderingPreservesTrackIdentityAndChangesOffsets() {
        val list = listOf(second, first).contents(emptyList())
        assertEquals("Second", list.first().title)
        assertEquals(120000L, list.last().start)
        assertEquals(Point(1, 0), list.last().point)
        assertEquals(listOf(first, second).contents(emptyList()).first().key, list.last().key)
    }
}
