package app.socialneat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    @Test fun timesReadNaturally() {
        assertEquals("2:00", formatRemaining(120_000))
        assertEquals("0:01", formatRemaining(1))
        assertEquals("1h 20m", formatDuration(80 * 60_000L))
        assertEquals("2h", formatDuration(120 * 60_000L))
        assertEquals("No limit", formatLimit(0))
    }

    @Test fun sessionEndsOnTime() {
        val s = Session(PURPOSES.first(), emptySet(), startedAt = 0, endsAt = 1000)
        assertFalse(s.isOver(999))
        assertTrue(s.isOver(1000))
        assertEquals(0.5f, s.progress(500), 0.001f)
    }

    @Test
    fun resumingKeepsOtherAccessibilityApps() {
        assertEquals("a/b", withService(null, "a/b"))
        assertEquals("x/y:a/b", withService("x/y", "a/b"))
        assertEquals("x/y:a/b", withService("a/b:x/y", "a/b"))
    }

    @Test
    fun justBrowsingStartsWithEverythingOff() =
        assertEquals(emptySet<Section>(), PURPOSES.single { it.title == "Just browsing" }.allowed)
}
