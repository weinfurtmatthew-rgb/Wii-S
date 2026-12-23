package app.wiis.emulator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** Tester, round 2: the escape that keeps a key from splitting a line or a tab column. */
class GameKeyEscapeTest {
    private val awkward = listOf(
        "x|a%b", "x|a\tb", "x|a\rb", "x|a\nb", "x|a\r\nb", "x|%25", "x|%0A", "x|%%0A%", "x|\t\t", "x|%", "x|%2", "x|100% sure",
        "x|a%25b\tc\nd\re%09f%0Dg%0ah", "x|café ゲーム\n", "x|", "x|%250A",
    )

    @Test fun `every awkward key survives escape then unescape and leaves no tab or line break behind`() {
        for (k in awkward) {
            val e = GameKey.escape(k)
            assertTrue("$k -> $e has a separator in it", e.none { it == '\t' || it == '\r' || it == '\n' })
            assertEquals(k, GameKey.unescape(e))
        }
    }

    @Test fun `random keys over the awkward alphabet round trip`() {
        val r = Random(42)
        val alphabet = "%\t\r\n09AaDdF25|x é"
        repeat(20_000) {
            val k = "x|" + String(CharArray(r.nextInt(12)) { alphabet[r.nextInt(alphabet.length)] })
            val e = GameKey.escape(k)
            assertTrue(e.none { it == '\t' || it == '\r' || it == '\n' })
            assertEquals(k, GameKey.unescape(e))
        }
    }

    @Test fun `a key with none of the four characters is written as it is`() {
        for (k in listOf("x|a b", "x|café ゲーム", "a|b/c.nes")) assertEquals(k, GameKey.escape(k))
    }

    @Test fun `escape is lowercase tolerant on read and writes upper case`() {
        assertEquals("%0D%0A", GameKey.escape("\r\n"))
        assertEquals("\r\n", GameKey.unescape("%0d%0a"))
        assertEquals("%", GameKey.unescape("%25"))
    }

    @Test fun `a legacy document URI key is left alone both ways`() {
        val old = "content://x/tree/t/document/a%0Ab%25c"
        assertEquals(old, GameKey.escape(old))
        assertEquals(old, GameKey.unescape(old))
    }

    @Test fun `keys an earlier release saved read back the same, bar the four sequences`() {
        // Old files held keys as they were: spaces, a lone percent sign, other percent escapes and unicode.
        for (k in listOf("x|100% sure", "x|a b", "x|caf%C3%A9", "x|%20", "x|%zz", "x|ゲーム", "x|50%", "x|%2")) assertEquals(k, GameKey.unescape(k))
        // The only residue: an old key that itself held one of the four sequences (a file called "100%25.nes") reads as its decoded form.
        assertFalse("x|100%25.nes" == GameKey.unescape("x|100%25.nes"))
    }
}
