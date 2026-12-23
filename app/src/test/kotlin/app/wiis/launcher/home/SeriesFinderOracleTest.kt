package app.wiis.launcher.home

import app.wiis.emulator.Game
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** The series finder kept as it was (quadratic), as the oracle for the fast one: same keys, names, games and order. */
class SeriesFinderOracleTest {
    private object Legacy {
        private fun contains(haystack: List<String>, needle: List<String>): Boolean {
            if (needle.isEmpty() || needle.size > haystack.size) return false
            for (i in 0..haystack.size - needle.size) if (haystack.subList(i, i + needle.size) == needle) return true
            return false
        }

    fun find(games: List<Game>): List<SeriesFinder.Series> {
        if (games.isEmpty()) return emptyList()
        val words = games.associateWith { SeriesFinder.words(it.title) }
        val found = ArrayList<SeriesFinder.Series>()

        // Known series: their words anywhere in the title, two games or more.
        for ((name, marks) in SeriesFinder.KNOWN) {
            val markWords = marks.map { it.split(" ") }
            val mine = games.filter { g -> markWords.any { m -> contains(words.getValue(g), m) } }
            if (mine.size >= 2) found += SeriesFinder.Series(SeriesFinder.key(name), name, mine)
        }

        // Titles that start the same: two words or more shared by two games, or one distinctive
        // word shared by three. The shortest such start names the series.
        val starts = HashMap<List<String>, MutableList<Game>>()
        for (g in games) {
            val w = words.getValue(g).let { if (it.firstOrNull() == "the") it.drop(1) else it }
            for (n in 1..minOf(3, w.size)) starts.getOrPut(w.take(n)) { ArrayList() } += g
        }
        // Counted by title, so one game on two consoles isn't a series.
        val qualifying = starts.filter { (start, list) ->
            val titles = list.map { words.getValue(it) }.distinct().size
            if (start.size >= 2) titles >= 2 else titles >= 3 && start[0] !in SeriesFinder.GENERIC && start[0].length >= 3 && !start[0].all(Char::isDigit)
        }
        val covered = found.flatMap { it.games }.toSet()
        for ((start, list) in qualifying.entries.sortedBy { it.key.size }) {
            val mine = list.distinct()
            // Already a series with these games or more (a known one, or a shorter start).
            if (covered.containsAll(mine) || found.any { s -> s.key.startsWith("t:") && s.games.containsAll(mine) }) continue
            // Named by the longest start the same games share: "Coral Drift", not "Coral".
            var longest = start
            for (n in start.size + 1..3) {
                longest = starts.entries.firstOrNull { (k, v) -> k.size == n && k.take(longest.size) == longest && v.distinct().toSet() == mine.toSet() }?.key ?: break
            }
            found += SeriesFinder.Series("t:" + longest.joinToString(" "), SeriesFinder.displayName(mine.first().title, longest.size), mine)
        }
        return found.sortedWith(compareByDescending<SeriesFinder.Series> { it.games.size }.thenBy { it.name.lowercase() })
    }
    }

    private fun game(n: Int, title: String, sys: String = "nes") = Game("content://x/tree/r/document/$sys%2F$n", "x", "$sys/$n", title, "$title.rom", sys, 1)

    private val pool = listOf(
        "sonic", "mario", "zelda", "star", "coral", "drift", "the", "kite", "festival", "tiny", "wave", "rally", "reef", "pocket",
        "quest", "dragon", "ball", "fighter", "x", "2", "3", "racer", "hero", "tales", "of", "blue", "moon", "arena", "pokemon", "kart",
    )

    private fun describe(list: List<SeriesFinder.Series>) = list.map { Triple(it.key, it.name, it.games.map { g -> g.uri }) }

    private fun randomLibrary(rnd: Random, n: Int): List<Game> = List(n) { i ->
        val len = 1 + rnd.nextInt(4)
        val title = (1..len).joinToString(" ") { pool[rnd.nextInt(pool.size)] } + if (rnd.nextInt(8) == 0) " (USA)" else ""
        game(i, title, listOf("nes", "snes", "gba", "psx")[rnd.nextInt(4)])
    }

    @Test fun `the fast finder gives the oracle's answer on random libraries`() {
        val rnd = Random(7)
        repeat(24) { round ->
            val n = listOf(50, 120, 400, 900, 3000)[round % 5]
            val lib = randomLibrary(rnd, n)
            assertEquals("library $round ($n games)", describe(Legacy.find(lib)), describe(SeriesFinder.find(lib)))
        }
    }

    @Test fun `and on the titles the collections tests use`() {
        val titles = listOf(
            listOf("Sonic the Hedgehog (USA)", "Sonic the Hedgehog 2", "Sonic Advance", "Pokemon Platinum", "Grand Theft Auto III", "Grand Theft Auto: Vice City"),
            listOf("Star Courier", "Star Courier", "Star Fox 64", "Kite Festival", "Kite Festival 2", "Tiny Kingdom", "Tiny Tactics", "Coral Drift", "Coral Drift Rally", "Coral Drift Reef"),
            listOf("The Quest", "The Quest 2", "Quest 3", "Quest Alpha", "Quest Beta", "Quest Gamma"),
            // The library CollectionsTest uses.
            listOf(
                "Sonic the Hedgehog (USA)", "Sonic the Hedgehog 2", "Sonic Advance", "Pok\u00e9mon Emerald", "Pokemon Platinum", "Grand Theft Auto: Vice City",
                "Grand Theft Auto III", "Super Mario 64", "Mario Kart DS", "New Super Mario Bros.", "Mega Man X", "Mega Man X2", "Star Courier", "Star Courier",
                "Star Fox 64", "Star Wars Rogue Squadron", "Kite Festival", "Kite Festival 2", "Tiny Kingdom", "Tiny Tactics", "Coral Drift", "Coral Drift Rally", "Coral Drift Reef",
            ),
            emptyList(),
        )
        for (set in titles) {
            val lib = set.mapIndexed { i, t -> game(i, t) }
            assertEquals(describe(Legacy.find(lib)), describe(SeriesFinder.find(lib)))
        }
        assertTrue(true)
    }

    @Test fun `twenty thousand games take well under 300 ms once warm`() {
        val rnd = Random(3)
        val words = List(900) { i -> "w" + Integer.toString(i * 7919 % 100003, 36) }
        fun lib(n: Int): List<Game> {
            val out = ArrayList<Game>(n)
            while (out.size < n) {
                val head = "${words[rnd.nextInt(words.size)]} ${words[rnd.nextInt(words.size)]}"
                for (k in 1..(1 + rnd.nextInt(6))) {
                    if (out.size >= n) break
                    out += game(out.size, if (k == 1) head else "$head ${words[rnd.nextInt(words.size)]} $k", "snes")
                }
            }
            return out
        }
        repeat(3) { SeriesFinder.find(lib(2_000)) }
        val big = lib(20_000)
        val took = (1..3).map { val t = System.nanoTime(); SeriesFinder.find(big); (System.nanoTime() - t) / 1_000_000 }
        println("SERIES_FIND_20000_MS_WARM $took")
        assertTrue("took $took ms", took.min() < 300)
    }
}
