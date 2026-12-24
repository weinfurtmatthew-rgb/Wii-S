package app.wiis.emulator

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Tester, round 2, sixth pass (7557efd): cleanTitle takes the file separator and unit separator controls
 * (U+001C to U+001F) off the ends of a file name, as it takes off white space, and no other characters.
 */
class TesterR2Pass6CleanTitleTest {

    @Test fun aSeparatorControlAtTheEndIsNotPartOfTheTitle() {
        assertEquals("Game", RomScanner.cleanTitle("Game\u001F.sfc"))
        assertEquals("Game", RomScanner.cleanTitle("Game\u001C.sfc"))
    }

    @Test fun separatorControlsAtBothEndsGoAndTheMiddleStays() {
        assertEquals("Super\u001EGame", RomScanner.cleanTitle("\u001C\u001D\u001E Super\u001EGame \u001F.sfc"))
    }

    @Test fun whiteSpaceAroundSeparatorsGoToo() {
        assertEquals("Game 2", RomScanner.cleanTitle(" \u001D Game 2 \u001F\t.sfc"))
    }
}
