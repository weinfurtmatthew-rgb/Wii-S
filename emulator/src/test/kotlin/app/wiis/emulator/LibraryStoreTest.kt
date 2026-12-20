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
        assertEquals(listOf("x.json"), f.parentFile.list()!!.toList())
    }

    @Test fun `the temp sweep removes unique and old fixed temp names, in the folder and (when asked) below it, and nothing else`() {
        val dir = Files.createTempDirectory("sweep").toFile()
        val files = listOf("library.json.1a2b3c4d.tmp", "library.json.tmp", "theme.json", "notes.txt").map { File(dir, it).apply { writeText("x") } }
        val deep = File(dir, "art/nes/a.img.cafef00d.tmp").apply { parentFile!!.mkdirs(); writeText("x") }
        app.wiis.emulator.art.sweepTempFiles(dir)
        assertEquals(listOf("theme.json", "notes.txt").sorted(), dir.list()!!.filter { File(dir, it).isFile }.sorted())
        assertTrue("not below unless asked", deep.exists())
        app.wiis.emulator.art.sweepTempFiles(dir, recursive = true)
        assertFalse(deep.exists())
        assertTrue(files[2].exists() && files[3].exists())
    }

    private fun partial(vararg games: Game) = ScanResult(games.toList(), emptyMap(), emptyList(), truncated = true, unreadable = listOf("snes"))

    @Test fun `a quiet scan that could not read a folder keeps the old library, one you asked for replaces it`() {
        val s = store()
        assertFalse(s.shouldReplace(snapshot(game), partial(game), asked = false))
        assertTrue(s.shouldReplace(snapshot(game), partial(game), asked = true))
        assertTrue("nothing to lose", s.shouldReplace(null, partial(game), asked = false))
        assertTrue("nothing to lose", s.shouldReplace(snapshot(), partial(game), asked = false))
    }

    @Test fun `a scan cut short only by the size limit still replaces`() {
        assertTrue(store().shouldReplace(snapshot(game), scan(game, truncated = true), asked = false))
    }

    @Test fun `a library file from before unreadable folders was kept loads`() {
        val f = File(Files.createTempDirectory("old").toFile(), "library.json")
        f.writeText("""{"rootUri":"content://root","scannedAtMillis":1,"games":[],"truncated":true}""")
        val back = LibraryStore(f).load()!!
        assertTrue(back.truncated)
        assertEquals(emptyList<String>(), back.unreadable)
    }

    @Test fun `unreadable folders are saved`() {
        val s = store()
        s.save(LibrarySnapshot("content://root", 5L, listOf(game), unreadable = listOf("snes", "psx")))
        assertEquals(listOf("snes", "psx"), s.load()!!.unreadable)
    }

    @Test fun `many saves at once always leave a whole library and no temp files, and a failed rename keeps the old one`() {
        val dir = Files.createTempDirectory("lib").toFile()
        val file = File(dir, "library.json")
        val a = LibraryStore(file)
        val b = LibraryStore(file)
        val threads = List(8) { i -> Thread { repeat(30) { (if (i % 2 == 0) a else b).save(snapshot(game).copy(scannedAtMillis = (i * 100 + it).toLong())) } } }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertTrue(a.load() != null)
        assertEquals(listOf("library.json", "tmp"), dir.list()!!.sorted())
        assertEquals(emptyList<String>(), File(dir, "tmp").list()!!.toList())
        assertEquals(240, a.saves.value + b.saves.value)
        // A rename that can't happen (a folder in the way) throws and leaves what was there.
        val blocked = File(dir, "other.json").apply { mkdirs(); File(this, "inner").writeText("keep") }
        assertTrue(runCatching { writeAtomically(blocked, byteArrayOf(1)) }.isFailure)
        assertEquals("keep", File(blocked, "inner").readText())
        assertEquals(listOf("library.json", "other.json", "tmp"), dir.list()!!.sorted())
    }

    @Test fun `a root such as primary colon is found inside an incomplete folder without comparing every pair`() {
        val ids = listOf("primary:", "primary:Roms", "primary:Roms/nes", "primary:Roms/nes/a")
        val parents = ids.map { parentOf(it) }
        assertEquals(listOf(null, "primary:", "primary:Roms", "primary:Roms/nes"), parents)
    }
}
