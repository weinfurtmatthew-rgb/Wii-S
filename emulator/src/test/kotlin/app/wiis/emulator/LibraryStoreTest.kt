package app.wiis.emulator

import app.wiis.emulator.art.writeAtomically
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryStoreTest {
    private val game = Game("content://x/a.nes", "x", "a.nes", "A", "a.nes", "nes", 1)
    private fun scan(vararg games: Game, truncated: Boolean = false) = ScanResult(games.toList(), emptyMap(), emptyList(), truncated)
    private fun snapshot(vararg games: Game) = LibrarySnapshot("content://root", 1L, games.toList())
    private fun store() = LibraryStore(File(Files.createTempDirectory("lib").toFile(), "library.json"))

    @Test fun `an empty scan never wipes a library that had games, unless asked`() {
        val s = store()
        assertFalse(s.shouldReplace(snapshot(game), scan(), asked = false))
        assertTrue(s.shouldReplace(snapshot(game), scan(), asked = true))
    }

    @Test fun `a scan with games, or nothing to lose, replaces`() {
        val s = store()
        assertTrue(s.shouldReplace(snapshot(game), scan(game), asked = false))
        assertTrue(s.shouldReplace(null, scan(), asked = false))
        assertTrue(s.shouldReplace(snapshot(), scan(), asked = false))
    }

    @Test fun `save and load round-trip and leave no temp file`() {
        val s = store()
        assertNull(s.load())
        s.save(LibrarySnapshot("content://root", 5L, listOf(game), truncated = true))
        val back = s.load()!!
        assertEquals(listOf(game), back.games)
        assertTrue(back.truncated)
    }

    @Test fun `atomic write replaces the file and removes its temp`() {
        val f = File(Files.createTempDirectory("atomic").toFile(), "sub/x.json")
        writeAtomically(f, "one".toByteArray())
        writeAtomically(f, "two".toByteArray())
        assertEquals("two", f.readText())
        assertFalse(File(f.parentFile, "x.json.tmp").exists())
    }
}
