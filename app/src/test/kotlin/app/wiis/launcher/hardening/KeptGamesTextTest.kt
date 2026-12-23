package app.wiis.launcher.hardening

import app.wiis.launcher.settings.rows.keptGamesLine
import org.junit.Assert.assertEquals
import org.junit.Test

class KeptGamesTextTest {
    @Test fun `the kept games line counts and says game once`() {
        assertEquals("1 game kept from folders that couldn't be read", keptGamesLine(1))
        assertEquals("2 games kept from folders that couldn't be read", keptGamesLine(2))
        assertEquals("1200 games kept from folders that couldn't be read", keptGamesLine(1200))
    }
}
