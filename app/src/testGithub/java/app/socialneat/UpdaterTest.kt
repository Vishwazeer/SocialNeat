package app.socialneat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test fun newerVersionsAreFound() {
        assertTrue(Updater.isNewer("v1.0.1", "1.0.0"))
        assertTrue(Updater.isNewer("v1.10.0", "1.9.9"))
        assertTrue(Updater.isNewer("v2", "1.9"))
    }

    @Test fun sameOrOlderVersionsAreNot() {
        assertFalse(Updater.isNewer("v1.0.1", "1.0.1"))
        assertFalse(Updater.isNewer("v1.0", "1.0.0"))
        assertFalse(Updater.isNewer("v1.0.0", "1.0.1"))
    }
}
