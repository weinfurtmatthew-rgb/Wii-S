package app.wiis.launcher.home

import app.wiis.emulator.Game
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/**
 * Backend audit (0.8.2-i10): how Home's library work grows with a big ROM folder.
 * SeriesFinder.find runs inside HomeViewModel.buildHome, which runs inside local.update on the main thread
 * (HomeViewModel.setGames, every scan and every return from a game that changes the library).
 */
class BackendAuditScaleTest {
    private val words = List(900) { i -> "w" + Integer.toString(i * 7919 % 100003, 36) }

    /** A library shaped like a real one: many one-off titles, plus runs of sequels that share their first words. */
    private fun library(n: Int): List<Game> {
        val rnd = Random(42)
        val out = ArrayList<Game>(n)
        var i = 0
        while (out.size < n) {
            val head = "${words[rnd.nextInt(words.size)]} ${words[rnd.nextInt(words.size)]}"
            val run = 1 + rnd.nextInt(6)
            for (k in 1..run) {
                if (out.size >= n) break
                val title = if (k == 1) head else "$head ${words[rnd.nextInt(words.size)]} $k"
                val sys = listOf("nes", "snes", "gba", "nds", "psx", "ps2", "psp")[rnd.nextInt(7)]
                out += Game("content://x/tree/r/document/$sys%2F${i++}", "x", "$sys/$i", title, "$title.rom", sys, 1)
            }
        }
        return out
    }

    private fun millis(block: () -> Unit): Long {
        val t = System.nanoTime(); block(); return (System.nanoTime() - t) / 1_000_000
    }

    @Test fun `series finding on a 20000-game library stays under a main-thread frame budget of one second`() {
        library(500).let { SeriesFinder.find(it) } // warm up the JIT
        val sizes = listOf(2_000, 5_000, 10_000, 20_000)
        val took = sizes.associateWith { n -> val g = library(n); millis { SeriesFinder.find(g) } }
        println("SERIES_FIND_MS " + took)
        assertTrue("SeriesFinder.find took $took ms for $sizes games; it runs on the main thread in HomeViewModel.buildHome", took.getValue(20_000) < 1_000)
    }
}
