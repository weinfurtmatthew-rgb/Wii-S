package app.wiis.emulator

import app.wiis.emulator.art.writeAtomically
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The child process of the kill test: writes a big file atomically and is halted by its own watcher as soon as the temp file has bytes. */
object Round7Child {
    @JvmStatic fun main(args: Array<String>) {
        val dir = File(args[0])
        val target = File(dir, args[1])
        val before = dir.list().orEmpty().toSet()
        Thread {
            while (true) {
                if (dir.listFiles().orEmpty().any { it.name !in before && it.name.endsWith(".tmp") && it.length() > 1_000_000 }) Runtime.getRuntime().halt(137)
                Thread.sleep(0, 200_000)
            }
        }.also { it.isDaemon = true }.start()
        writeAtomically(target, ByteArray(256 * 1024 * 1024) { 7 })
    }
}

/**
 * Breaker, round 7: writeAtomically's unique temp names and LibraryStore.save's counter.
 * Tests named "control" hold today.
 */
class BreakerRound7Test {
    private fun javaBin() = File(System.getProperty("java.home"), "bin/java").path

    private fun killedWrite(dir: File, target: String): Int {
        val p = Runtime.getRuntime().exec(arrayOf(javaBin(), "-Xmx700m", "-cp", System.getProperty("java.class.path"), "app.wiis.emulator.Round7Child", dir.path, target))
        Thread { p.inputStream.use { it.readBytes() } }.start()
        Thread { p.errorStream.use { it.readBytes() } }.start()
        assertTrue("the child did not finish", p.waitFor(60, TimeUnit.SECONDS))
        return p.exitValue()
    }

    /**
     * BREAK (medium): every writeAtomically names its temp "<file>.<8 random hex>.tmp", so a process killed between the first byte and the
     * rename (Android kills a background app, the battery dies, a crash during a big library save) leaves one more temp file each time, and
     * nothing ever deletes them: not the store, not the graph, not the art repository (only the custom-sound folder sweeps its own). The
     * old fixed name was overwritten by the next save, so at most one was ever left. Each leftover is as big as the file (a library of 50 000
     * games is megabytes; the art index and collections too), and the art ones sit inside art/<system>/ where the migration lists them.
     * Repeat: kill the app three times during a save of the same file; look in filesDir.
     */
    @Test fun `killed writes do not pile up temp files that nothing ever deletes`() {
        val dir = Files.createTempDirectory("r7kill").toFile()
        val target = File(dir, "library.json").also { it.writeText("old") }
        repeat(3) { assertEquals("the child was halted mid-write", 137, killedWrite(dir, target.name)) }
        assertEquals("the old file is untouched", "old", target.readText())
        val strays = dir.list()!!.filter { it != "library.json" }
        assertTrue("after 3 kills the folder holds ${strays.size} temp files: $strays (the old fixed name left at most 1)", strays.size <= 1)
    }

    /** Control: a save that cannot be renamed into place (a folder is the target) throws, removes its temp file and leaves what was there. */
    @Test fun `control - a write that fails leaves no temp file and the old content`() {
        val dir = Files.createTempDirectory("r7full").toFile()
        val blocked = File(dir, "library.json").apply { mkdirs(); File(this, "inner").writeText("old") }
        assertTrue(runCatching { writeAtomically(blocked, byteArrayOf(1)) }.isFailure)
        assertEquals("old", File(blocked, "inner").readText())
        assertEquals(listOf("library.json"), dir.list()!!.sorted())
    }

    /**
     * Control (needs a small file system: `mount -t tmpfs -o size=1m tmpfs <dir>` as root, then WIIS_SMALL_FS=<dir>): a save that runs out of room
     * part way throws, leaves the old file whole and no temp file, and the next save, once there is room, works.
     */
    @Test fun `control - a full disk part way through a save leaves the old file and no temp file`() {
        val root = System.getenv("WIIS_SMALL_FS")?.let { File(it) }
        org.junit.Assume.assumeTrue("WIIS_SMALL_FS not set", root != null && root.isDirectory)
        val dir = File(root, "r7full").apply { deleteRecursively(); mkdirs() }
        val target = File(dir, "library.json")
        writeAtomically(target, ByteArray(600_000) { 1 })
        val err = runCatching { writeAtomically(target, ByteArray(600_000) { 2 }) }.exceptionOrNull()
        assertTrue("the second save needs a second copy: it fails ($err)", err is java.io.IOException)
        assertEquals(listOf("library.json"), dir.list()!!.toList())
        assertEquals("the old file is whole", 600_000L, target.length())
        assertTrue(target.readBytes().all { it == 1.toByte() })
        target.delete()
        writeAtomically(target, ByteArray(600_000) { 3 })
        assertTrue(target.readBytes().all { it == 3.toByte() })
        dir.deleteRecursively()
    }

    /**
     * Coverage gap closed (a mutation survived): writeAtomically must never delete the target. The tests of round 7 put a NON-EMPTY folder in
     * the way, which `target.delete()` cannot remove either, so putting the delete back (the round 6 code) passed every one of them. An EMPTY
     * folder is removed by that delete, and the rename then succeeds: this test sees it. Passes today; fails with the delete put back.
     */
    @Test fun `control - an empty folder in the way of the target is not deleted and replaced`() {
        val dir = Files.createTempDirectory("r7empty").toFile()
        val target = File(dir, "library.json").apply { mkdirs() }
        assertTrue(runCatching { writeAtomically(target, byteArrayOf(1)) }.isFailure)
        assertTrue("the folder is still a folder", target.isDirectory)
        assertEquals(listOf("library.json"), dir.list()!!.sorted())
    }

    /**
     * BREAK (low): LibraryStore.save counts with `_saves.value++` outside its lock. That is a read, an add and a write: two saves finishing
     * together can both write N+1. The count then stops being the number of saves, and a page that reloads on the count misses a library
     * saved a moment after the one it just read (a StateFlow shows an equal value once). Repeat: many threads saving one store at once.
     */
    @Test fun `the saves counter counts every save`() {
        val dir = Files.createTempDirectory("r7count").toFile()
        val store = LibraryStore(File(dir, "library.json"))
        val tiny = LibrarySnapshot("r", 0, emptyList())
        val threads = 8; val each = 4_000
        val barrier = CyclicBarrier(threads)
        val done = CountDownLatch(threads)
        repeat(threads) { Thread { barrier.await(); repeat(each) { store.save(tiny) }; done.countDown() }.start() }
        assertTrue(done.await(120, TimeUnit.SECONDS))
        assertEquals("saves made vs saves counted", threads * each, store.saves.value)
    }

    /**
     * Control: the keep rule at the file limit. 50 000 saved games with long ids (about 300 characters, 9 folders deep), 25 000 folders cut
     * off and 25 000 read in full inside them. It must be a second or two at most (one set lookup and one substring per ancestor).
     */
    @Test fun `control - the keep rule on 50000 long-id games and 50000 folders is fast`() {
        val base = "primary:" + "Roms/".repeat(1) + "x".repeat(200)
        val folders = (0 until 50_000).map { "$base/sys${it % 50}/a${it / 50 % 100}/b${it / 5000}/c$it" }
        val incomplete = folders.filterIndexed { i, _ -> i % 2 == 0 }
        val complete = folders.filterIndexed { i, _ -> i % 2 == 1 }.map { "$it/inner/deeper/deepest" }
        val old = LibrarySnapshot("r", 0, List(50_000) { i -> Game("content://x/$i", "x", "${folders[i]}/Game$i.nes", "T$i", "Game$i.nes", "nes", 1) })
        val scan = ScanResult(emptyList(), emptyMap(), emptyList(), incompleteFolderIds = incomplete, completeInsideIncomplete = complete)
        val store = LibraryStore(File(Files.createTempDirectory("r7perf").toFile(), "l.json"))
        val t0 = System.nanoTime()
        val kept = store.keepFromIncompleteResult(old, scan)
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertEquals(25_000, kept.keptIds.size)
        assertTrue("took $ms ms", ms < 3_000)
    }
}
