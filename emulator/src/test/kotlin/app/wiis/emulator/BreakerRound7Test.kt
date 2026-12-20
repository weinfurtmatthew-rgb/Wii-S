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
}
