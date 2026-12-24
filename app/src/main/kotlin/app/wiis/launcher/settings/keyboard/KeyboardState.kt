package app.wiis.launcher.settings.keyboard

import app.wiis.launcher.settings.TEXT_ENTRY_MAX
import app.wiis.launcher.settings.takeWhole

/** Shift on the bottom keyboard: off, for the next letter only, or locked (caps). */
enum class Shift { Off, Once, Locked }

/** Which keys the keyboard shows: letters, or one of the symbol pages. */
enum class KeyPage { Letters, Symbols }

/**
 * The bottom keyboard's own state and what each key does to the text: pure, so it is tested
 * without the screen. The caret is always at the end of the text.
 *
 * Shift: a tap gives one capital letter; a second tap within [DOUBLE_TAP_MS] locks it; a tap
 * while it is on (or locked) turns it off. "?123" switches to the symbols, "ABC" back.
 */
data class KeyboardState(
    val shift: Shift = Shift.Off,
    val page: KeyPage = KeyPage.Letters,
    /** When shift was last tapped (ms, any clock), for the double tap. */
    private val shiftTappedAt: Long = NEVER,
) {
    fun tapShift(now: Long): KeyboardState = when {
        shift == Shift.Once && now - shiftTappedAt <= DOUBLE_TAP_MS -> copy(shift = Shift.Locked, shiftTappedAt = NEVER)
        shift == Shift.Off -> copy(shift = Shift.Once, shiftTappedAt = now)
        else -> copy(shift = Shift.Off, shiftTappedAt = NEVER)
    }

    fun togglePage(): KeyboardState = copy(page = if (page == KeyPage.Letters) KeyPage.Symbols else KeyPage.Letters)

    /** What a letter key shows and types now. */
    fun label(key: Char): Char = if (key.isLetter() && shift != Shift.Off) key.uppercaseChar() else key

    /** [text] after typing [key], and the state after it (a one-letter shift is used up). */
    fun type(text: String, key: Char): Pair<String, KeyboardState> {
        val typed = if (text.length >= TEXT_ENTRY_MAX) text else (text + label(key)).takeWhole(TEXT_ENTRY_MAX)
        val next = if (shift == Shift.Once && key.isLetter()) copy(shift = Shift.Off, shiftTappedAt = NEVER) else this
        return typed to next
    }

    companion object {
        const val DOUBLE_TAP_MS = 400L
        private const val NEVER = Long.MIN_VALUE / 2

        val NUMBERS = "1234567890".toList()
        val LETTERS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").map(String::toList)

        /**
         * The usual ASCII punctuation, all 32: three rows, and three more beside the space bar
         * ([SYMBOLS_BESIDE_SPACE]).
         */
        val SYMBOLS = listOf("!@#$%^&*()", "-_=+[]{}\\|", "~`;:'\",./").map(String::toList)
        val SYMBOLS_BESIDE_SPACE = listOf('<', '>', '?')

        /** [text] without its last character (a whole emoji or other surrogate pair at once). */
        fun backspace(text: String): String {
            if (text.isEmpty()) return text
            val cut = text.offsetByCodePoints(text.length, -1)
            return text.substring(0, cut)
        }

        /** What a masked field shows: one dot per character. */
        fun masked(text: String): String = "•".repeat(text.codePointCount(0, text.length))
    }
}
