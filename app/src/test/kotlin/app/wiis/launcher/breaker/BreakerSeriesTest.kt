package app.wiis.launcher.breaker

import app.wiis.emulator.Game
import app.wiis.launcher.home.SeriesFinder
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Random

/** Breaker: the fast series finder against the old one on titles built to hit its shortcuts (known marks, generic words, "the", duplicates, tags). */
class BreakerSeriesTest {
    private fun contains(haystack: List<String>, needle: List<String>): Boolean {
        if (needle.isEmpty() || needle.size > haystack.size) return false
        for (i in 0..haystack.size - needle.size) if (haystack.subList(i, i + needle.size) == needle) return true
        return false
    }

    /** The finder as it was before the rewrite (d7f5e05), unchanged. */
    private fun legacy(games: List<Game>): List<SeriesFinder.Series> {
        if (games.isEmpty()) return emptyList()
        val words = games.associateWith { SeriesFinder.words(it.title) }
        val found = ArrayList<SeriesFinder.Series>()
        for ((name, marks) in SeriesFinder.KNOWN) {
            val markWords = marks.map { it.split(" ") }
            val mine = games.filter { g -> markWords.any { m -> contains(words.getValue(g), m) } }
            if (mine.size >= 2) found += SeriesFinder.Series(SeriesFinder.key(name), name, mine)
        }
        val starts = HashMap<List<String>, MutableList<Game>>()
        for (g in games) {
            val w = words.getValue(g).let { if (it.firstOrNull() == "the") it.drop(1) else it }
            for (n in 1..minOf(3, w.size)) starts.getOrPut(w.take(n)) { ArrayList() } += g
        }
        val qualifying = starts.filter { (start, list) ->
            val titles = list.map { words.getValue(it) }.distinct().size
            if (start.size >= 2) titles >= 2 else titles >= 3 && start[0] !in SeriesFinder.GENERIC && start[0].length >= 3 && !start[0].all(Char::isDigit)
        }
        val covered = found.flatMap { it.games }.toSet()
        for ((start, list) in qualifying.entries.sortedBy { it.key.size }) {
            val mine = list.distinct()
            if (covered.containsAll(mine) || found.any { s -> s.key.startsWith("t:") && s.games.containsAll(mine) }) continue
            var longest = start
            for (n in start.size + 1..3) {
                longest = starts.entries.firstOrNull { (k, v) -> k.size == n && k.take(longest.size) == longest && v.distinct().toSet() == mine.toSet() }?.key ?: break
            }
            found += SeriesFinder.Series("t:" + longest.joinToString(" "), SeriesFinder.displayName(mine.first().title, longest.size), mine)
        }
        return found.sortedWith(compareByDescending<SeriesFinder.Series> { it.games.size }.thenBy { it.name.lowercase() })
    }

    private fun game(n: Int, title: String, sys: String) = Game("content://x/tree/r/document/$sys%2F$n", "x", "$sys/$n", title, "$title.rom", sys, 1)
    private fun describe(list: List<SeriesFinder.Series>) = list.map { Triple(it.key, it.name, it.games.map { g -> g.uri }) }

    @Test fun `the fast finder equals the old one on adversarial libraries`() {
        val marks = SeriesFinder.KNOWN.flatMap { it.second }.flatMap { it.split(" ") }.distinct()
        val generic = SeriesFinder.GENERIC.toList()
        val pool = (marks.shuffled(Random(1)).take(40) + generic.take(25) + listOf(
            "the", "The", "THE", "2", "3", "ii", "x", "ab", "Pokémon", "Pokemon", "Café", "ÉCLAIR", "Mario", "mario", "Sonic", "Zelda", "(USA)", "[!]", "(Rev 1)", "-", ":", "!", "ゲーム", "مرحبا", "😀", "", " ",
            "Kart", "Kart:", "Super", "Mega", "Man", "Man X", "Final Fantasy", "Grand Theft Auto", "Tiny", "Coral Drift",
        )).distinct()
        var mismatches = 0
        var first = ""
        for (seed in 1..400) {
            val rnd = Random(seed.toLong())
            val n = 2 + rnd.nextInt(90)
            val sysCount = 1 + rnd.nextInt(3)
            val lib = List(n) { i ->
                val len = rnd.nextInt(7)
                val title = (0 until len).joinToString(listOf(" ", "  ", ": ", " - ", "_")[rnd.nextInt(5)]) { pool[rnd.nextInt(pool.size)] } + if (rnd.nextInt(6) == 0) " (USA)" else ""
                game(i, title, "s${rnd.nextInt(sysCount)}")
            }
            val a = describe(legacy(lib))
            val b = describe(SeriesFinder.find(lib))
            if (a != b) { mismatches++; if (first.isEmpty()) first = "seed $seed: old=${a.map { it.first to it.third.size }} new=${b.map { it.first to it.third.size }}" }
        }
        assertEquals("libraries where the two finders differ (of 400): $first", 0, mismatches)
    }
}
