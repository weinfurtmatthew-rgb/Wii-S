package app.wiis.launcher.settings

import app.wiis.launcher.settings.keyboard.KeyPage
import app.wiis.launcher.settings.keyboard.KeyboardState
import app.wiis.launcher.settings.keyboard.Shift
import app.wiis.launcher.settings.quick.QuickValues
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardStateTest {
    @Test fun typesLowercaseByDefault() {
        val (text, state) = KeyboardState().type("ab", 'c')
        assertEquals("abc", text)
        assertEquals(Shift.Off, state.shift)
    }

    @Test fun shiftLastsOneLetter() {
        var s = KeyboardState().tapShift(now = 1_000)
        assertEquals(Shift.Once, s.shift)
        assertEquals('Q', s.label('q'))
        val (t1, s1) = s.type("", 'h')
        assertEquals("H", t1)
        assertEquals(Shift.Off, s1.shift)
        s = s1
        val (t2, _) = s.type(t1, 'i')
        assertEquals("Hi", t2)
    }

    @Test fun shiftStaysForDigitsAndSymbols() {
        val s = KeyboardState().tapShift(0)
        val (text, after) = s.type("", '1')
        assertEquals("1", text)
        assertEquals(Shift.Once, after.shift)
    }

    @Test fun doubleTapLocksAndATapUnlocks() {
        val locked = KeyboardState().tapShift(1_000).tapShift(1_000 + KeyboardState.DOUBLE_TAP_MS - 50)
        assertEquals(Shift.Locked, locked.shift)
        val (text, after) = locked.type("A", 'b')
        assertEquals("AB", text)
        assertEquals(Shift.Locked, after.shift)
        assertEquals(Shift.Off, after.tapShift(9_000).shift)
    }

    @Test fun slowSecondTapTurnsShiftOff() {
        val s = KeyboardState().tapShift(1_000).tapShift(1_000 + KeyboardState.DOUBLE_TAP_MS + 100)
        assertEquals(Shift.Off, s.shift)
    }

    @Test fun tripleTapIsLockedThenOff() {
        val s = KeyboardState().tapShift(0).tapShift(100)
        assertEquals(Shift.Locked, s.shift)
        assertEquals(Shift.Off, s.tapShift(200).shift)
    }

    @Test fun symbolsPageTogglesAndKeepsShift() {
        val s = KeyboardState().tapShift(0).togglePage()
        assertEquals(KeyPage.Symbols, s.page)
        assertEquals(Shift.Once, s.shift)
        assertEquals(KeyPage.Letters, s.togglePage().page)
    }

    @Test fun symbolsCoverAllAsciiPunctuation() {
        val all = KeyboardState.SYMBOLS.flatten() + KeyboardState.SYMBOLS_BESIDE_SPACE
        val ascii = (33..126).map { it.toChar() }.filter { !it.isLetterOrDigit() }
        assertEquals(ascii.sorted(), all.sorted())
        assertEquals(all.size, all.toSet().size)
    }

    @Test fun backspaceRemovesOneCharacterOrSurrogatePair() {
        assertEquals("", KeyboardState.backspace(""))
        assertEquals("ab", KeyboardState.backspace("abc"))
        assertEquals("a", KeyboardState.backspace("a😀"))
    }

    @Test fun maskedShowsOneDotPerCharacter() {
        assertEquals("•••", KeyboardState.masked("ab😀"))
        assertEquals("", KeyboardState.masked(""))
    }

    @Test fun appearanceCycles() {
        assertEquals("light", QuickValues.nextAppearance("theme"))
        assertEquals("dark", QuickValues.nextAppearance("light"))
        assertEquals("theme", QuickValues.nextAppearance("dark"))
        assertEquals("light", QuickValues.nextAppearance("system"))
    }
}
