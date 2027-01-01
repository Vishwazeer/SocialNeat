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
        assertEquals("3h", formatLimit(DailyLimit.MAX_MIN))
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
    fun dailyLimitIsOneMinuteToThreeHours() {
        assertEquals(1, DailyLimit.inRange(1))
        assertEquals(180, DailyLimit.inRange(180))
        assertEquals(180, DailyLimit.inRange(357)) // saved by an older version
        assertEquals(180, DailyLimit.inRange(0)) // "no limit" in an older version
    }

    @Test
    fun aReasonOnlySetsSectionsYouHaveNotChosen() {
        val stories = PURPOSES.single { it.title == "Watch stories" }
        val mine = setOf(Section.STORIES, Section.REELS)
        assertEquals(mine, sectionsFor(stories, mine, chosenByHand = true))
        assertEquals(setOf(Section.STORIES), sectionsFor(stories, emptySet(), chosenByHand = false))
    }

    @Test
    fun closingInstagramPausesTheTimer() {
        val stories = PURPOSES.single { it.title == "Watch stories" }
        val mine = setOf(Section.STORIES, Section.REELS)
        val paused = Session(stories, mine, startedAt = 0, endsAt = 300_000).paused(now = 60_000)!!
        val back = PausedSession.decode(paused.encode())!!.resume(now = 9_000_000, leftTodayMs = 999_999)
        assertEquals(240_000, back.remainingMs(9_000_000))
        assertEquals(0.2f, back.progress(9_000_000), 0.001f)
        assertEquals(mine, back.allowed)
        assertEquals(stories, back.purpose)
        assertEquals(5_000, paused.resume(0, leftTodayMs = 5_000).remainingMs(0)) // the daily limit still wins
    }

    @Test
    fun onlyAQuickReturnResumes() {
        val paused = Session(PURPOSES.first(), emptySet(), startedAt = 0, endsAt = 300_000).paused(now = 60_000)!!
        assertTrue(paused.canResume(60_000))
        assertTrue(paused.canResume(90_000)) // 30 seconds later
        assertFalse(paused.canResume(90_001))
        assertFalse(paused.canResume(59_000)) // the phone's clock was turned back
        assertEquals(null, PausedSession.decode("Saved posts||0|5000|true")) // saved by 1.1.0
    }

    @Test
    fun finishedSessionsAreNotKept() {
        assertEquals(null, Session(PURPOSES.first(), emptySet(), startedAt = 0, endsAt = 1000).paused(now = 1000))
        assertEquals(null, PausedSession.decode("something else"))
        assertEquals(emptySet<Section>(), PausedSession.decode("Saved posts||0|5000|true|0")!!.allowed)
    }

    @Test
    fun justBrowsingStartsWithEverythingOff() =
        assertEquals(emptySet<Section>(), PURPOSES.single { it.title == "Just browsing" }.allowed)
}
