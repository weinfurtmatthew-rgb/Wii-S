package app.wiis.launcher.hardening

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.Game
import app.wiis.emulator.LibraryStore
import app.wiis.emulator.LibrarySnapshot
import app.wiis.emulator.art.ArtIndex
import app.wiis.emulator.art.ArtRepository
import app.wiis.emulator.ra.RaRepository
import app.wiis.emulator.ra.RaCredentials
import app.wiis.emulator.EmulatorRegistry
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.Board
import app.wiis.launcher.home.BoardFile
import app.wiis.launcher.home.BoardTile
import app.wiis.launcher.home.CollectionsFile
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.KeptSeries
import app.wiis.launcher.home.OwnCollection
import app.wiis.launcher.stats.Stats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration

/**
 * Audit fix F8, the way a real update happens: every store as the release before the fix wrote it
 * (keyed by the document URI under the picked folder), then a restart (a new graph over the same
 * files). Everything must still show: pins, collections, the board's game tile, play time and last
 * played (the hero), sessions, box art, and the RetroAchievements match. A second restart changes nothing.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class OldFormatRestartTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val context: Context get() = app
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scopes = ArrayList<CoroutineScope>()
    private val models = ArrayList<HomeViewModel>()

    @After fun tearDown() { scopes.forEach { it.cancel() }; models.forEach { it.viewModelScope.cancel() } }

    private fun pump(ms: Long = 8_000, until: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
            if (until()) return true
            Thread.sleep(15)
        }
        return until()
    }

    private fun docUri(tree: String, id: String) =
        DocumentsContract.buildDocumentUriUsingTree(DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", tree), id).toString()

    private fun game(n: Int, sys: String = "snes"): Game {
        val id = "primary:ROMs/$sys/Game $n [v1.0] +.sfc"
        return Game(docUri("primary:ROMs", id), "com.android.externalstorage.documents", id, "Game $n", "Game $n.sfc", sys, 1000)
    }

    private fun png(): ByteArray = ByteArrayOutputStream().also { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    @Test fun `a library saved before the fix shows everything after the update restarts the launcher, and a second restart changes nothing`() {
        // The first graph (the application's) finishes its own start before the old files are put down.
        assertTrue(pump { app.graph.boardLoaded.value })
        val files = context.filesDir
        val g1 = game(1); val g2 = game(2); val g3 = game(3)
        val all = listOf(g1, g2, g3)
        assertTrue("the old uri is what the old release keyed by", all.all { it.uri.startsWith("content://") })

        LibraryStore(File(files, "library.json")).save(LibrarySnapshot("content://x/tree/old", 1L, all))
        val now = System.currentTimeMillis()
        context.getSharedPreferences("wiis", Context.MODE_PRIVATE).edit(commit = true) {
            // The release before the fix never set this; the application's own start in this test did, on empty prefs.
            remove("game_keys_v2")
            putLong("pt:${g1.uri}", 3_600_000L); putLong("lp:${g1.uri}", now - 1_000)
            putLong("pt:${g2.uri}", 600_000L); putLong("lp:${g2.uri}", now - 500_000)
            putString("pinned_games", listOf(g2.uri, g1.uri).joinToString("\n"))
        }
        File(files, "collections.json").writeText(json.encodeToString(CollectionsFile.serializer(), CollectionsFile(
            kept = listOf(KeptSeries("k:game", added = listOf(g3.uri), removed = listOf(g2.uri))),
            own = listOf(OwnCollection("c:1", "Favourites", listOf(g1.uri, g3.uri))),
            nextId = 2,
        )))
        File(files, "board.json").writeText(json.encodeToString(BoardFile.serializer(), BoardFile(
            listOf(BoardTile(1, Board.GAME, g2.uri), BoardTile(2, Board.APP, "com.x/.Main")), nextId = 3, seeded = true,
        )))
        File(files, "sessions.tsv").writeText("${g1.uri}\tsnes\t${now - 7_200_000}\t${now - 3_600_000}\n${g2.uri}\tsnes\t${now - 900_000}\t${now - 300_000}\n")
        File(files, "ra").mkdirs()
        File(files, "ra/matches.tsv").writeText("${g1.uri}\t4242\t$now\n")
        val artDir = File(files, "art").apply { deleteRecursively(); mkdirs() }
        File(artDir, "index.json").writeText(json.encodeToString(ArtIndex.serializer(), ArtIndex(found = mapOf(g1.uri to "libretro", g2.uri to "libretro"), missed = mapOf(g3.uri to now))))
        for (g in listOf(g1, g2)) File(artDir, "snes/${ArtRepository.sha1(g.uri)}.img").apply { parentFile!!.mkdirs() }.writeBytes(png())
        val originals = listOf("collections.json", "board.json", "sessions.tsv", "ra/matches.tsv", "art/index.json").associateWith { File(files, it).readText() }

        // ---- the update restarts the launcher ----
        val graph = AppGraph(app).also { scopes += it.scope }
        graph.artLibretro = false
        val vm = HomeViewModel(graph).also { models += it }
        val watch = CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        assertTrue("the library shows", pump { vm.state.value.games.size == 3 })
        assertTrue(pump { graph.boardLoaded.value })
        pump(500) { false }
        val state = vm.state.value

        assertEquals("pins keep their order", listOf(g2.uri, g1.uri), state.pinned.map { it.uri })
        assertEquals(listOf(g1.uri, g3.uri), state.collections.first { it.id == "c:1" }.games.map { it.uri })
        assertEquals("the board's game tile still has its game", g2.uri, state.board.games[g2.stableKey]?.uri)
        assertEquals("the game played last is the hero", g1.uri, state.hero?.uri)
        assertEquals(3_600_000L, graph.playtime.totalMillis(g1.stableKey))
        assertEquals(600_000L, graph.playtime.totalMillis(g2.stableKey))
        assertEquals(now - 500_000, graph.playtime.lastPlayed(g2.stableKey))
        assertEquals(1, Stats.game(g1.stableKey, graph.sessions.all(), 0, 0, now).sessions)
        assertEquals(1, Stats.game(g2.stableKey, graph.sessions.all(), 0, 0, now).sessions)
        assertTrue("box art found", graph.art.hasArt(g1) && graph.art.hasArt(g2))
        assertNotNull(runBlocking { graph.art.load(g1, 50) })
        assertNotNull(runBlocking { graph.art.load(g2, 50) })
        assertFalse("a recorded miss stays a miss, not a find", graph.art.hasArt(g3))

        val seen = ArrayList<String>()
        val registry = EmulatorRegistry.parse(context.assets.open("emulators.json").bufferedReader().use { it.readText() })
        val ra = RaRepository(context.contentResolver, registry, File(files, "ra"), { RaCredentials("me", "key") }) { url -> seen += url; "{}" }
        runBlocking { ra.forGame(g1) }
        assertTrue("the old match (game 4242) is used, no game list asked for: $seen", seen.first().contains("g=4242"))

        // ---- nothing is keyed by a document URI any more; the originals are kept ----
        val prefs = context.getSharedPreferences("wiis", Context.MODE_PRIVATE)
        assertTrue(prefs.all.keys.none { it.contains("content://") })
        assertTrue(prefs.getString("pinned_games", "")!!.split("\n").none { it.startsWith("content://") })
        for ((name, original) in originals) {
            assertFalse("$name still has content:// keys", "content://" in File(files, name).readText())
            assertEquals("$name original kept", original, File(files, "$name.pre-keys").readText())
        }
        val afterFiles = originals.keys.associateWith { File(files, it).readText() }
        val afterPrefs = prefs.all.toMap()
        watch.cancel()

        // ---- and a second restart changes nothing ----
        val again = AppGraph(app).also { scopes += it.scope }
        assertTrue(pump { again.boardLoaded.value })
        again.sessions.all(); runBlocking { ArtRepository(context, registry, again.scope).load(g1, 50) }
        runBlocking { RaRepository(context.contentResolver, registry, File(files, "ra"), { RaCredentials("me", "key") }) { "{}" }.forGame(g1) }
        pump(400) { false }
        for ((name, text) in afterFiles) assertEquals("$name changed on a second start", text, File(files, name).readText())
        assertEquals(afterPrefs, prefs.all.toMap())
    }
}
