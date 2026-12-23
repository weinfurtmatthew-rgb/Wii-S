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
import app.wiis.emulator.LibrarySnapshot
import app.wiis.emulator.RomScanner
import app.wiis.emulator.SystemDetector
import app.wiis.emulator.art.looksLikeImage
import kotlinx.coroutines.Job
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.CollectionsFile
import app.wiis.launcher.home.CollectionsModel
import app.wiis.launcher.home.HomeViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.time.Duration

/**
 * Tester, round 6: the keep rule (order, nearest ancestor, limits, roots without a slash), keptIds in the snapshot, Drop them,
 * NFKC track names and a bare FF D8 in a JPEG.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class Round6Test {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val context: Context get() = app
    private val viewModels = ArrayList<HomeViewModel>()
    private fun d(id: String, name: String, dir: Boolean = false) = LibraryFlowTest.Doc(id, name, dir)

    @Before fun noNetwork() { app.graph.artLibretro = false }
    @After fun stop() { viewModels.forEach { it.viewModelScope.cancel() } }

    private fun pump(ms: Long = 8_000, until: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
            if (until()) return true
            Thread.sleep(15)
        }
        return until()
    }

    private val detector get() = SystemDetector(app.graph.registry)

    private fun provide(tree: Map<String, List<LibraryFlowTest.Doc>>, unreadable: Set<String> = emptySet(), cut: Map<String, Int> = emptyMap()): android.net.Uri {
        LibraryFlowTest.Fake.tree = tree
        LibraryFlowTest.Fake.unreadable = unreadable
        LibraryFlowTest.Fake.broken = emptySet()
        LibraryFlowTest.Fake.cutAfter = cut
        Robolectric.buildContentProvider(LibraryFlowTest.Fake::class.java).create("r5.docs")
        return DocumentsContract.buildTreeDocumentUri("r5.docs", "root")
    }

    private fun old(vararg ids: String, root: String = "t") =
        LibrarySnapshot(root, 1L, ids.map { Game("content://r5.docs/tree/root/document/${it.replace("/", "%2F")}", "r5.docs", it, "T ${it.substringAfterLast('/')}", it.substringAfterLast('/') + ".nes", "nes", 1) })

    private fun merged(old: LibrarySnapshot, r: app.wiis.emulator.ScanResult) = app.graph.libraryStore.keepFromIncompleteResult(old, r).games.map { it.documentId }.sorted()

    private fun scanWith(tree: android.net.Uri, maxDepth: Int = 5, maxFiles: Int = 50_000) = RomScanner(context.contentResolver, detector, maxDepth, maxFiles).scan(tree)
    private fun keptOf(old: LibrarySnapshot, r: app.wiis.emulator.ScanResult) = app.graph.libraryStore.keepFromIncompleteResult(old, r)

    @Test fun `kept games are merged into the scanner's order by system then title`() {
        val tree = provide(
            mapOf("root" to listOf(d("root/a", "a", true)), "root/a" to listOf(d("root/a/m", "Mmm.nes"), d("root/a/z", "Zzz.nes"))),
            cut = mapOf("root/a" to 1),
        )
        val r = scanWith(tree)
        val o = old("root/a/m", "root/a/z", "root/a/b", "root/a/q").let { s -> s.copy(games = s.games.mapIndexed { i, g -> g.copy(title = listOf("Mmm", "Zzz", "Bbb", "Qqq")[i]) }) }
        val k = keptOf(o, r)
        assertEquals(listOf("Bbb", "Mmm", "Qqq", "Zzz"), k.games.map { it.title })
        assertEquals(setOf("root/a/b", "root/a/q", "root/a/z"), k.keptIds.toSet())
    }

    @Test fun `the nearest visited folder decides, whatever lies above it`() {
        // incomplete I > complete C > incomplete J > complete K: K's old games are replaced, J's kept, C's replaced, I's kept.
        val tree = provide(
            mapOf("root" to listOf(d("root/i", "i", true)),
                "root/i" to listOf(d("root/i/c", "c", true), d("root/i/late", "Late.nes")),
                "root/i/c" to listOf(d("root/i/c/j", "j", true), d("root/i/c/k", "K.nes")),
                "root/i/c/j" to listOf(d("root/i/c/j/kk", "kk", true), d("root/i/c/j/x", "X.nes"), d("root/i/c/j/y", "Y.nes")),
                "root/i/c/j/kk" to listOf(d("root/i/c/j/kk/n", "N.nes"))),
            cut = mapOf("root/i" to 1, "root/i/c/j" to 2),
        )
        val r = scanWith(tree)
        val k = keptOf(old("root/i/c/k", "root/i/c/gone", "root/i/c/j/y", "root/i/c/j/kk/n", "root/i/c/j/kk/gone", "root/i/late", "root/i/c/j/x"), r)
        assertEquals(
            listOf("root/i/c/j/kk/n", "root/i/c/j/x", "root/i/c/j/y", "root/i/c/k", "root/i/late"),
            k.games.map { it.documentId }.sorted(),
        )
    }

    @Test fun `a folder the file limit never reached is incomplete and its saved games are kept`() {
        val tree = provide(
            mapOf("root" to listOf(d("root/nes", "nes", true), d("root/snes", "snes", true)),
                "root/nes" to listOf(d("root/nes/a", "Alpha.nes")), "root/snes" to listOf(d("root/snes/a", "Gamma.sfc"))),
        )
        val r = scanWith(tree, maxFiles = 2)
        assertTrue(r.truncated)
        assertEquals(listOf("root/nes/a", "root/snes/a"), keptOf(old("root/nes/a", "root/nes/gone", "root/snes/a"), r).games.map { it.documentId }.sorted())
    }

    @Test fun `a folder deeper than the depth limit is incomplete and its saved games are kept`() {
        val tree = provide(
            mapOf("root" to listOf(d("root/a", "a", true)), "root/a" to listOf(d("root/a/b", "b", true), d("root/a/x", "X.nes")),
                "root/a/b" to listOf(d("root/a/b/c", "c", true)), "root/a/b/c" to listOf(d("root/a/b/c/g", "G.nes"))),
        )
        val r = scanWith(tree, maxDepth = 2)
        assertTrue(r.truncated)
        assertTrue("c is incomplete: ${r.incompleteFolderIds}", "root/a/b/c" in r.incompleteFolderIds)
        assertEquals(listOf("root/a/b/c/g", "root/a/x"), keptOf(old("root/a/x", "root/a/b/c/g", "root/a/old"), r).games.map { it.documentId }.sorted())
    }

    @Test fun `a root id with no slash such as primary colon is handled`() {
        val tree = provide(
            mapOf("primary:" to listOf(d("primary:a", "Alpha.nes"), d("primary:b", "Beta.nes"), d("primary:c", "Gamma.nes"))),
        )
        val uri = DocumentsContract.buildTreeDocumentUri("r5.docs", "primary:")
        val r = scanWith(uri, maxFiles = 1)
        assertTrue(r.truncated)
        assertEquals(listOf("primary:"), r.incompleteFolderIds)
        val k = keptOf(old("primary:a", "primary:b", "primary:c"), r)
        assertEquals("every saved game under the cut root stays", listOf("primary:a", "primary:b", "primary:c"), k.games.map { it.documentId }.sorted())
        assertEquals(setOf("primary:b", "primary:c"), k.keptIds.toSet())
        // ids with a colon and a path under it
        val k2 = keptOf(old("primary:Roms/x", "primary:other"), r.copy(incompleteFolderIds = listOf("primary:Roms"), completeInsideIncomplete = emptyList(), games = emptyList()))
        assertEquals(listOf("primary:Roms/x"), k2.games.map { it.documentId })
    }

    @Test fun `a clean scan has no kept ids`() {
        val tree = provide(mapOf("root" to listOf(d("root/a", "Alpha.nes"))))
        val r = scanWith(tree)
        val k = keptOf(old("root/a", "root/gone"), r)
        assertEquals(emptyList<String>(), k.keptIds)
        assertEquals(listOf("root/a"), k.games.map { it.documentId })
    }

    // ---- keptIds in the snapshot, a clean scan, Drop them ----

    private fun startVm(tree: android.net.Uri, seed: LibrarySnapshot): Pair<HomeViewModel, Job> {
        app.graph.libraryStore.save(seed)
        app.graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, tree.toString()) }
        val vm = HomeViewModel(app.graph).also { viewModels += it }
        val watch = CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        return vm to watch
    }

    private fun rescanUntil(vm: HomeViewModel, cond: () -> Boolean): Boolean {
        var asked = 0L
        return pump(15_000) { if (System.nanoTime() - asked > 1_000_000_000L) { asked = System.nanoTime(); vm.rescan() }; cond() }
    }

    private fun cutTree() = provide(
        mapOf("root" to listOf(d("root/nes", "nes", true), d("root/snes", "snes", true)),
            "root/nes" to listOf(d("root/nes/a", "Alpha.nes"), d("root/nes/b", "Beta.nes")),
            "root/snes" to listOf(d("root/snes/a", "Gamma.sfc"))),
        cut = mapOf("root/nes" to 1),
    )

    @Test fun `a rescan saves the kept ids, a later clean rescan clears them and drops what is gone`() {
        val tree = cutTree()
        val (vm, watch) = startVm(tree, old("root/nes/a", "root/nes/b", "root/snes/a", root = tree.toString()))
        assertTrue(pump { vm.state.value.games.size == 3 })
        assertTrue("kept ids saved: ${app.graph.libraryStore.load()?.keptIds}", rescanUntil(vm) { app.graph.libraryStore.load()?.keptIds == listOf("root/nes/b") })
        assertEquals(listOf("root/nes/a", "root/nes/b", "root/snes/a"), app.graph.libraryStore.load()!!.games.map { it.documentId }.sorted())
        // The folder reads in full now and Beta has gone.
        provide(
            mapOf("root" to listOf(d("root/nes", "nes", true), d("root/snes", "snes", true)),
                "root/nes" to listOf(d("root/nes/a", "Alpha.nes")), "root/snes" to listOf(d("root/snes/a", "Gamma.sfc"))),
        )
        assertTrue("a clean scan cleared them: ${app.graph.libraryStore.load()?.keptIds}", rescanUntil(vm) { app.graph.libraryStore.load()?.keptIds == emptyList<String>() })
        assertEquals(listOf("root/nes/a", "root/snes/a"), app.graph.libraryStore.load()!!.games.map { it.documentId }.sorted())
        watch.cancel()
    }

    @Test fun `Drop them removes the kept games from the library, the pins and the collections, and clears the kept ids`() {
        val tree = cutTree()
        val seed = old("root/nes/a", "root/nes/b", "root/snes/a", root = tree.toString())
        val (vm, watch) = startVm(tree, seed)
        assertTrue(pump { vm.state.value.games.size == 3 })
        val b = seed.games.first { it.documentId == "root/nes/b" }
        val a = seed.games.first { it.documentId == "root/nes/a" }
        app.graph.shared.requestTogglePin(b); app.graph.shared.requestTogglePin(a)
        assertTrue(pump { vm.state.value.pinned.size == 2 })
        val (file, id) = CollectionsModel.create(CollectionsFile(), "Mine", b.stableKey)
        app.graph.editCollections { CollectionsModel.add(file, id, a.stableKey) }
        assertTrue(rescanUntil(vm) { app.graph.libraryStore.load()?.keptIds == listOf("root/nes/b") })

        app.graph.shared.requestDropKept()
        assertTrue("dropped", pump { app.graph.libraryStore.load()?.games?.size == 2 })
        val saved = app.graph.libraryStore.load()!!
        assertEquals(listOf("root/nes/a", "root/snes/a"), saved.games.map { it.documentId }.sorted())
        assertEquals(emptyList<String>(), saved.keptIds)
        assertTrue(pump { vm.state.value.games.size == 2 })
        assertEquals("the pin of the dropped game is gone from the bottom row", listOf("root/nes/a"), vm.state.value.pinned.map { it.documentId })
        val entry = CollectionsModel.resolve(app.graph.collections.value, emptyList(), saved.games).single()
        assertEquals("the collection lost the dropped game", listOf("root/nes/a"), entry.games.map { it.documentId })
        watch.cancel()
    }

    @Test fun `Drop them with nothing kept changes nothing`() {
        val tree = provide(mapOf("root" to listOf(d("root/a", "Alpha.nes"))))
        val (vm, watch) = startVm(tree, old("root/a", root = tree.toString()))
        assertTrue(pump { vm.state.value.games.size == 1 })
        app.graph.shared.requestDropKept()
        pump(1_000) { false }
        assertEquals(listOf("root/a"), app.graph.libraryStore.load()!!.games.map { it.documentId })
        watch.cancel()
    }

    // ---- NFKC and a bare FF D8 ----

    @Test fun `full width track names are hidden in a cut off folder`() {
        val names = arrayOf("Disc (\uff34\uff52\uff41\uff43\uff4b 1).bin", "Disc \uff08Track\u30001\uff09.bin", "\uff34\uff32\uff21\uff23\uff2b\uff10\uff12.bin", "Disc (Track\u3000\uff13).bin")
        assertEquals(emptySet<String>(), cutPsx(*names))
        // Not a track: full width letters of another word.
        assertEquals(setOf("\uff32\uff41\uff43\uff45\uff54\uff52\uff41\uff43\uff4b 2.bin"), cutPsx("\uff32\uff41\uff43\uff45\uff54\uff52\uff41\uff43\uff4b 2.bin"))
    }

    private fun cutPsx(vararg names: String): Set<String> {
        val tree = provide(mapOf("root" to listOf(d("root/psx", "psx", true)), "root/psx" to names.mapIndexed { i, n -> d("root/psx/$i", n) } + d("root/psx/z", "Zzz.chd")), cut = mapOf("root/psx" to names.size))
        return RomScanner(context.contentResolver, detector).scan(tree).games.map { it.fileName }.toSet() - "Zzz.chd"
    }

    private fun jpeg(): ByteArray {
        val rnd = java.util.Random(3)
        val bmp = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).also { b -> for (x in 0 until 40) for (y in 0 until 40) b.setPixel(x, y, rnd.nextInt() or 0xFF000000.toInt()) }
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    @Test fun `a bare FF D8 after the scan refuses the jpeg, a restart marker does not`() {
        val j = jpeg()
        val body = j.copyOf(j.size - 2)
        val eoi = byteArrayOf(0xFF.toByte(), 0xD9.toByte())
        val soi = byteArrayOf(0xFF.toByte(), 0xD8.toByte())
        assertTrue(looksLikeImage(j))
        assertFalse("SOI after the scan", looksLikeImage(body + soi + eoi))
        assertFalse("SOI then another picture", looksLikeImage(body + soi + j))
        // (An SOI between header segments is not tested here: Android refuses that file itself, so it proves nothing about the check. BreakerRound5Test covers the walker.)
    }
}
