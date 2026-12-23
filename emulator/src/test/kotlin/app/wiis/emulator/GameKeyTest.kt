package app.wiis.emulator

import app.wiis.emulator.ra.RaCredentials
import app.wiis.emulator.ra.RaRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class GameKeyTest {
    @Test fun `a document URI becomes authority and document id, under any tree`() {
        val a = "content://com.android.externalstorage.documents/tree/primary%3AROMs/document/primary%3AROMs%2Fnes%2FZelda%20II%20%2B%20Link.nes"
        val b = "content://com.android.externalstorage.documents/tree/1234-ABCD%3AGames/document/primary%3AROMs%2Fnes%2FZelda%20II%20%2B%20Link.nes"
        val c = "content://com.android.externalstorage.documents/document/primary%3AROMs%2Fnes%2FZelda%20II%20%2B%20Link.nes"
        val key = "com.android.externalstorage.documents|primary:ROMs/nes/Zelda II + Link.nes"
        assertEquals(key, GameKey.ofUri(a))
        assertEquals(key, GameKey.ofUri(b))
        assertEquals(key, GameKey.ofUri(c))
    }

    @Test fun `only percent escapes are decoded, a literal plus stays and UTF-8 is read as UTF-8`() {
        assertEquals("x|a+b", GameKey.ofUri("content://x/tree/t/document/a+b"))
        assertEquals("x|café ゲーム", GameKey.ofUri("content://x/document/caf%C3%A9%20%E3%82%B2%E3%83%BC%E3%83%A0"))
        assertEquals("x|100% sure", GameKey.ofUri("content://x/document/100%25%20sure"))
    }

    @Test fun `anything that is not a document URI has no key and a key is never mistaken for one`() {
        assertNull(GameKey.ofUri("content://x/tree/t"))
        assertNull(GameKey.ofUri("content://x/tree/t/document"))
        assertNull(GameKey.ofUri("file:///sdcard/a.nes"))
        assertNull(GameKey.ofUri("a|b"))
        assertNull(GameKey.ofUri("content://x/document/bad%zz"))
        assertEquals("a|b", GameKey.migrate("a|b"))
        assertEquals("content://x/tree/t", GameKey.migrate("content://x/tree/t"))
        assertTrue(GameKey.isLegacy("content://x/document/1"))
        assertFalse(GameKey.isLegacy(GameKey.of("content", "x")))
        assertFalse(GameKey.of("x", "document/1").startsWith("content://"))
    }

    @Test fun `the key is not saved with the game and not part of its equality`() {
        val g = Game("content://x/tree/t/document/a", "x", "a", "A", "a.nes", "nes", 1)
        assertEquals("x|a", g.stableKey)
        val json = Json.encodeToString(Game.serializer(), g)
        assertFalse(json, "stableKey" in json)
        assertEquals(g, Json.decodeFromString(Game.serializer(), json))
        assertEquals("x|a", Json.decodeFromString(Game.serializer(), json).stableKey)
        assertFalse("stableKey" in g.toString())
        assertEquals(g.hashCode(), Json.decodeFromString(Game.serializer(), json).hashCode())
    }

    @Test fun `a RetroAchievements match saved under the old URI is found under the stable key and the file is re-keyed once`() {
        val dir = Files.createTempDirectory("ra").toFile()
        val old = "content://x/tree/old/document/snes%2FAlpha.sfc"
        val file = File(dir, "matches.tsv")
        file.writeText("$old\t123\t${System.currentTimeMillis()}\n")
        val original = file.readText()
        val fetched = ArrayList<String>()
        val repo = RaRepository(object : android.content.ContentResolver(null) {}, EmulatorRegistry.parse(File("src/main/assets/emulators.json").readText()), dir, { RaCredentials("me", "key") }) { url -> fetched += url; "{}" }
        // The same file, now under a different tree.
        val moved = Game("content://x/tree/new/document/snes%2FAlpha.sfc", "x", "snes/Alpha.sfc", "Alpha", "Alpha.sfc", "snes", 1)
        runBlocking { repo.forGame(moved) }
        assertTrue("asked for game 123's progress, not for a game list: $fetched", fetched.first().contains("API_GetGameInfoAndUserProgress") && fetched.first().contains("g=123"))
        assertEquals("x|snes/Alpha.sfc\t123", file.readText().lines().first().substringBeforeLast('\t'))
        assertFalse("content://" in file.readText())
        assertEquals(original, File(dir, "matches.tsv.pre-keys").readText())
        val after = file.readText()
        runBlocking { RaRepository(object : android.content.ContentResolver(null) {}, EmulatorRegistry.parse(File("src/main/assets/emulators.json").readText()), dir, { RaCredentials("me", "key") }) { "{}" }.forGame(moved) }
        assertEquals("a second start changes nothing", after, file.readText())
    }

    @Test fun `two old lines for one game keep the later match`() {
        val dir = Files.createTempDirectory("ra").toFile()
        File(dir, "matches.tsv").writeText("content://x/tree/a/document/n%2F1\t5\t100\ncontent://x/tree/b/document/n%2F1\t6\t200\n")
        val game = Game("content://x/tree/c/document/n%2F1", "x", "n/1", "One", "1.nes", "nes", 1)
        val seen = ArrayList<String>()
        val repo = RaRepository(object : android.content.ContentResolver(null) {}, EmulatorRegistry.parse(File("src/main/assets/emulators.json").readText()), dir, { RaCredentials("me", "key") }) { url -> seen += url; "{}" }
        runBlocking { repo.forGame(game) }
        assertTrue(seen.first(), "g=6" in seen.first())
        assertEquals(1, File(dir, "matches.tsv").readLines().size)
    }
}
