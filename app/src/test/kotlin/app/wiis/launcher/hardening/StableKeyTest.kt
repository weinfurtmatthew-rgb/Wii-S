package app.wiis.launcher.hardening

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.GameKey
import app.wiis.emulator.SystemDef
import app.wiis.emulator.art.ArtIndex
import app.wiis.emulator.art.ArtProvider
import app.wiis.emulator.art.ArtRepository
import app.wiis.launcher.AppGraph
import app.wiis.launcher.KeyMigration
import app.wiis.launcher.Session
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.Board
import app.wiis.launcher.home.BoardFile
import app.wiis.launcher.home.BoardTile
import app.wiis.launcher.home.Pins
import app.wiis.launcher.home.CollectionsFile
import androidx.lifecycle.viewModelScope
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.KeptSeries
import app.wiis.launcher.home.OwnCollection
import app.wiis.launcher.stats.Played
import app.wiis.launcher.stats.SessionLog
import app.wiis.launcher.stats.Stats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration

/** Audit fix F8: everything saved about a game is found again when the ROM folder is picked again (a new tree URI). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class StableKeyTest {

    private val viewModels = ArrayList<HomeViewModel>()
    /** A view model the test made; its scope is stopped when the test ends, so nothing of it runs on into the next test. */
    private fun started(vm: HomeViewModel): HomeViewModel = vm.also { viewModels += it }
    @org.junit.After fun stopViewModels() { viewModels.forEach { it.viewModelScope.cancel() } }

    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val context: Context get() = app
    private val scopes = ArrayList<CoroutineScope>()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @After fun tearDown() { scopes.forEach { it.cancel() } }

    private fun oldUri(tree: String, id: String) = DocumentsContract.buildDocumentUriUsingTree(DocumentsContract.buildTreeDocumentUri("com.example.docs", tree), id).toString()
    private fun game(tree: String, n: Int, sys: String = "nes"): Game {
        val id = "primary:ROMs/$sys/Game $n+.nes"
        return Game(oldUri(tree, id), "com.example.docs", id, "Game $n", "Game $n+.nes", sys, 1)
    }

    private fun pump(ms: Long = 8_000, until: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
            if (until()) return true
            Thread.sleep(15)
        }
        return until()
    }

    private fun png(): ByteArray = ByteArrayOutputStream().also { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    // ---- the key ----

    @Test fun `a document URI built by Android gives the key of its authority and id, for awkward ids`() {
        val ids = listOf("primary:ROMs/nes/A B.nes", "id+plus", "100%", "a%2Fb", "x:y:z", "café/ゲーム.nes", "a/b/c/d.nes", "with space", "q?x#y", "ends.")
        for (id in ids) {
            for (tree in listOf("primary:ROMs", "1234-ABCD:Games", "x/y")) {
                val tr = DocumentsContract.buildTreeDocumentUri("com.example.docs", tree)
                val uri = DocumentsContract.buildDocumentUriUsingTree(tr, id).toString()
                assertEquals("$id under $tree", GameKey.of("com.example.docs", id), GameKey.ofUri(uri))
            }
        }
    }

    // ---- prefs ----

    @Test fun `play time, last played and pins are re-keyed, collisions add up, and a second run changes nothing`() {
        val prefs = context.getSharedPreferences("km_test", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        val a = game("t1", 1).uri
        val b = game("t2", 1).uri   // the same file under another tree
        val key = game("t1", 1).stableKey
        val other = game("t1", 2)
        prefs.edit {
            putLong("pt:$a", 1_000L); putLong("lp:$a", 50L)
            putLong("pt:$b", 2_000L); putLong("lp:$b", 90L)
            putLong("pt:$key", 500L); putLong("lp:$key", 70L)
            putLong("pt:${other.uri}", 7L)
            putLong("pt:file:///not-a-document", 3L)
            putString("pinned_games", listOf(other.uri, a, b, "keep-me").joinToString("\n"))
        }
        KeyMigration.migratePrefs(prefs)
        assertEquals(3_500L, prefs.getLong("pt:$key", 0))
        assertEquals(90L, prefs.getLong("lp:$key", 0))
        assertEquals(7L, prefs.getLong("pt:${other.stableKey}", 0))
        assertEquals("not a document: left alone", 3L, prefs.getLong("pt:file:///not-a-document", 0))
        assertEquals(listOf(other.stableKey, key, "keep-me"), prefs.getString("pinned_games", null)!!.split("\n"))
        assertTrue(prefs.all.keys.none { it.startsWith("pt:content://") || it.startsWith("lp:content://") })
        val before = prefs.all.toMap()
        KeyMigration.migratePrefs(prefs)
        assertEquals(before, prefs.all.toMap())
    }

    @Test fun `a backup restored after the flag was set is migrated at the next start`() {
        val prefs = context.getSharedPreferences("km_restore", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        KeyMigration.migratePrefs(prefs)
        assertTrue(prefs.getBoolean(KeyMigration.FLAG, false))
        val g = game("t1", 1)
        prefs.edit { putLong("pt:${g.uri}", 1_000L); putString("pinned_games", g.uri) }
        KeyMigration.migratePrefs(prefs)
        assertEquals(1_000L, prefs.getLong("pt:${g.stableKey}", 0))
        assertEquals(listOf(g.stableKey), Pins.decode(prefs.getString("pinned_games", null)))
        assertTrue(prefs.all.keys.none { it.startsWith("pt:content://") })
    }

    // ---- files ----

    @Test fun `collections and board are re-keyed with their originals kept, through the graph, and a second start changes nothing`() {
        // The test application started a graph of its own, which reads these same two files on the IO thread. In the app only one graph exists;
        // here it could read them half-written, or migrate them at the same time as the graph below, so it is stopped first.
        app.graph.scope.cancel()
        val g = game("t1", 1)
        val collections = CollectionsFile(
            kept = listOf(KeptSeries("k:sonic", added = listOf(g.uri), removed = listOf(game("t1", 2).uri))),
            own = listOf(OwnCollection("c:1", "Mine", listOf(g.uri, game("t2", 1).uri))),
            nextId = 2,
        )
        val board = BoardFile(listOf(BoardTile(1, Board.GAME, g.uri), BoardTile(2, Board.APP, "com.x/.Main"), BoardTile(3, Board.GAME, "pkg|already")), nextId = 4, seeded = true)
        val cf = File(context.filesDir, "collections.json").also { it.writeText(json.encodeToString(CollectionsFile.serializer(), collections)) }
        val bf = File(context.filesDir, "board.json").also { it.writeText(json.encodeToString(BoardFile.serializer(), board)) }
        val originalC = cf.readText()
        val originalB = bf.readText()

        val graph = AppGraph(app).also { scopes += it.scope }
        assertTrue(pump { graph.boardLoaded.value })
        assertEquals(listOf(g.stableKey), graph.collections.value.own.single().games)
        assertEquals(listOf(g.stableKey), graph.collections.value.kept.single().added)
        assertEquals(listOf(game("t1", 2).stableKey), graph.collections.value.kept.single().removed)
        assertEquals(listOf(g.stableKey, "com.x/.Main", "pkg|already"), graph.board.value.tiles.map { it.ref })
        pump(500) { false }
        assertFalse("content://" in cf.readText())
        assertFalse("content://" in bf.readText())
        assertEquals(originalC, File(context.filesDir, "collections.json.pre-keys").readText())
        assertEquals(originalB, File(context.filesDir, "board.json.pre-keys").readText())

        val afterC = cf.readText(); val afterB = bf.readText()
        val again = AppGraph(app).also { scopes += it.scope }
        assertTrue(pump { again.boardLoaded.value })
        pump(300) { false }
        assertEquals(afterC, cf.readText())
        assertEquals(afterB, bf.readText())
        assertEquals(originalC, File(context.filesDir, "collections.json.pre-keys").readText())
    }

    @Test fun `sessions are re-keyed once, the original kept`() {
        val file = File(context.filesDir, "st-sessions.tsv").also { it.delete() }
        val g = game("t1", 1)
        file.writeText("${g.uri}\tnes\t100\t200\nfile:///odd\tnes\t300\t400\n")
        val original = file.readText()
        val played = SessionLog(file).all()
        assertEquals(listOf(g.stableKey, "file:///odd"), played.map { it.key })
        assertEquals("${g.stableKey}\tnes\t100\t200\nfile:///odd\tnes\t300\t400\n", file.readText())
        assertEquals(original, File(context.filesDir, "st-sessions.tsv.pre-keys").readText())
        val after = file.readText()
        SessionLog(file).all()
        assertEquals(after, file.readText())
    }

    // ---- art ----

    private val registry = EmulatorRegistry(1, emptyList(), emptyList())
    private fun artScope() = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }

    private fun seedArt(old: Game, withFile: Boolean = true, renamedAlready: Game? = null) {
        val dir = File(context.filesDir, "art").apply { deleteRecursively(); mkdirs() }
        File(dir, "index.json").writeText(json.encodeToString(ArtIndex.serializer(), ArtIndex(found = mapOf(old.uri to "libretro"), missed = mapOf("content://x/tree/t/document/gone" to 5L, game("t1", 9).uri to 10L, game("t2", 9).uri to 20L))))
        if (withFile) File(dir, "${old.systemId}/${ArtRepository.sha1(old.uri)}.img").apply { parentFile!!.mkdirs() }.writeBytes(png())
        renamedAlready?.let { File(dir, "${it.systemId}/${ArtRepository.sha1(it.stableKey)}.img").apply { parentFile!!.mkdirs() }.writeBytes(png()) }
    }

    @Test fun `art saved under the old URI is found under the new tree, files renamed, index re-keyed, nothing repeated`() {
        val old = game("t1", 1)
        val moved = game("t2", 1)
        seedArt(old)
        val originalIndex = File(context.filesDir, "art/index.json").readText()
        val repo = ArtRepository(context, registry, artScope())
        assertTrue(repo.hasArt(moved))
        assertNotNull(runBlocking { repo.load(moved, 50) })
        assertFalse(File(context.filesDir, "art/nes/${ArtRepository.sha1(old.uri)}.img").exists())
        assertTrue(File(context.filesDir, "art/nes/${ArtRepository.sha1(moved.stableKey)}.img").exists())
        val index = File(context.filesDir, "art/index.json").readText()
        assertFalse("content://" in index)
        assertEquals(originalIndex, File(context.filesDir, "art/index.json.pre-keys").readText())
        val parsed = json.decodeFromString(ArtIndex.serializer(), index)
        assertEquals(setOf(old.stableKey), parsed.found.keys)
        assertEquals("the later miss wins", 20L, parsed.missed[game("t1", 9).stableKey])
        val files = File(context.filesDir, "art/nes").list()!!.toList()
        ArtRepository(context, registry, artScope()).let { runBlocking { it.load(moved, 50) } }
        assertEquals(index, File(context.filesDir, "art/index.json").readText())
        assertEquals(files.sorted(), File(context.filesDir, "art/nes").list()!!.toList().sorted())
    }

    @Test fun `a migration killed after the renames and before the index was saved finishes next start, no art lost`() {
        val old = game("t1", 1)
        seedArt(old, withFile = false, renamedAlready = old)
        val repo = ArtRepository(context, registry, artScope())
        assertNotNull("the renamed file is found", runBlocking { repo.load(old, 50) })
        assertTrue(repo.hasArt(old))
        assertFalse("content://" in File(context.filesDir, "art/index.json").readText())
        assertTrue(File(context.filesDir, "art/nes/${ArtRepository.sha1(old.stableKey)}.img").exists())
    }

    @Test fun `an art entry whose file is gone under both names is dropped`() {
        val old = game("t1", 1)
        seedArt(old, withFile = false)
        val repo = ArtRepository(context, registry, artScope())
        assertNull(runBlocking { repo.load(old, 50) })
        assertFalse(repo.hasArt(old))
    }

    // ---- the whole flow ----

    private fun provider() = object : ArtProvider {
        override val id = "p"
        override val label = "p"
        override suspend fun find(game: Game, system: SystemDef?) = png()
    }

    @Test fun `pins, collections, the board, play time, sessions, art survive picking the ROM folder again and nothing saved starts with content`() {
        val graph = app.graph
        graph.artLibretro = false
        val first = game("t1", 1)
        val second = game("t1", 2)
        val vm = started(HomeViewModel(graph))
        val watch = CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        CoroutineScope(Dispatchers.Main).launch { vm.setGames(listOf(first, second), focusFirst = false) }
        assertTrue(pump { vm.state.value.games.size == 2 })
        assertTrue(pump { graph.boardLoaded.value })

        vm.togglePin(first, fromRow = false)
        vm.createCollection("Mine", first)
        assertTrue(pump { vm.state.value.collections.any { it.name == "Mine" } })
        val ownId = vm.state.value.collections.first { it.name == "Mine" }.id
        assertTrue(vm.boardAdd(Board.GAME, first.stableKey, null, null))
        graph.shared.startSession(Session(first, "Emu", false, System.currentTimeMillis() - 90 * 60_000L))
        vm.onReturnedHome()
        graph.art.providers = listOf(provider())
        graph.art.prefetch(listOf(first, second))
        assertTrue(pump { graph.art.hasArt(first) && graph.art.hasArt(second) })
        pump(500) { !graph.art.status.value.running }
        val ra = File(context.filesDir, "ra/matches.tsv").apply { parentFile!!.mkdirs(); writeText("${first.stableKey}\t9\t${System.currentTimeMillis()}\n") }

        // The ROM folder is picked again: the same files under another tree.
        val firstAgain = game("t9", 1)
        val secondAgain = game("t9", 2)
        CoroutineScope(Dispatchers.Main).launch { vm.setGames(listOf(firstAgain, secondAgain), focusFirst = false) }
        assertTrue(pump { vm.state.value.games.any { it.uri == firstAgain.uri } })
        pump(300) { false }
        val state = vm.state.value
        assertEquals(listOf(firstAgain.uri), state.pinned.map { it.uri })
        assertEquals(listOf(firstAgain.uri), state.collections.first { it.id == ownId }.games.map { it.uri })
        assertEquals(firstAgain.uri, state.board.games[firstAgain.stableKey]?.uri)
        assertTrue(graph.playtime.totalMillis(firstAgain.stableKey) >= 90 * 60_000L)
        assertTrue(graph.playtime.lastPlayed(firstAgain.stableKey) > 0)
        assertEquals(1, Stats.game(firstAgain.stableKey, graph.sessions.all(), 0, 0, System.currentTimeMillis()).sessions)
        assertTrue(graph.art.hasArt(firstAgain))
        assertNotNull(runBlocking { graph.art.load(firstAgain, 50) })
        assertTrue(ra.readText().startsWith(firstAgain.stableKey))

        // Nothing saved keys a game by its document URI.
        val prefs = context.getSharedPreferences("wiis", Context.MODE_PRIVATE)
        assertTrue(prefs.all.keys.none { (it.startsWith("pt:") || it.startsWith("lp:")) && it.contains("content://") })
        assertTrue(prefs.getString("pinned_games", "")!!.split("\n").none { it.startsWith("content://") })
        pump(500) { false }
        for (name in listOf("collections.json", "board.json")) assertFalse(name, "content://" in File(context.filesDir, name).readText())
        assertTrue(File(context.filesDir, "sessions.tsv").readLines().none { it.startsWith("content://") })
        assertFalse("content://" in File(context.filesDir, "art/index.json").readText())
        watch.cancel()
    }

    // ---- a missed .uri ----

    @Test fun `no saved store is asked about a game by its uri`() {
        val root = File("src/main/kotlin")
        val patterns = listOf(
            "playtime\\.(totalMillis|lastPlayed|record)\\([^)]*\\.uri",
            "togglePin\\([^)]*\\.uri",
            "requestTogglePin\\([^)]*\\.uri",
            "CollectionsModel\\.(add|remove|create)\\([^)]*\\.uri",
            "Pins\\.toggle\\([^)]*\\.uri",
            "Board\\.add\\([^)]*\\.uri",
            "AddEntry\\(Board\\.GAME, [^,]*\\.uri",
            "Stats\\.game\\([^)]*\\.uri",
            "Played\\([^)]*\\.uri",
            "(found|missed|matches)\\[[^\\]]*\\.uri",
            "(storedTotal|storedLast)\\([^)]*\\.uri",
            "\\bin pins\\b.*\\.uri|\\.uri in pins",
        ).map { Regex(it) }
        val hits = ArrayList<String>()
        root.walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            f.readLines().forEachIndexed { i, line -> if (patterns.any { it.containsMatchIn(line) }) hits += "${f.name}:${i + 1}: ${line.trim()}" }
        }
        val emulator = File("../emulator/src/main/kotlin")
        emulator.walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            f.readLines().forEachIndexed { i, line -> if (patterns.any { it.containsMatchIn(line) }) hits += "${f.name}:${i + 1}: ${line.trim()}" }
        }
        assertTrue("a saved store is keyed by .uri:\n" + hits.joinToString("\n"), hits.isEmpty())
    }
}
