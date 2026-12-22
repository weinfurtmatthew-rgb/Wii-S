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
 * Tester, round 5: a rescan keeps the saved games of a folder it could not finish (pins, collections, nested folders, ids that do not
 * contain the folder's id), the anchored track word, and the edges of the JPEG padding and PNG chunk walk.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class Round5Test {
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

    // ---- rescan keeps ----

    @Test fun `pins and collections of games in a cut off folder survive a rescan`() {
        val tree = provide(
            mapOf("root" to listOf(d("root/nes", "nes", true), d("root/snes", "snes", true)),
                "root/nes" to listOf(d("root/nes/a", "Alpha.nes"), d("root/nes/b", "Beta.nes")),
                "root/snes" to listOf(d("root/snes/a", "Gamma.sfc"))),
            cut = mapOf("root/nes" to 1),
        )
        val seed = old("root/nes/a", "root/nes/b", "root/snes/a", root = tree.toString())
        app.graph.libraryStore.save(seed)
        app.graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, tree.toString()) }
        val b = seed.games.first { it.documentId == "root/nes/b" }
        val vm = HomeViewModel(app.graph).also { viewModels += it }
        val watch = CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        assertTrue(pump { vm.state.value.games.size == 3 })
        app.graph.shared.requestTogglePin(b)
        assertTrue(pump { vm.state.value.pinned.map { it.documentId } == listOf("root/nes/b") })
        val (file, _) = CollectionsModel.create(CollectionsFile(), "Mine", b.stableKey)
        app.graph.editCollections { file }

        // A rescan asked for while the start-up scan is still running is ignored: ask again until one has run and said so.
        var asked = 0L
        assertTrue(pump(15_000) { if (System.nanoTime() - asked > 1_000_000_000L) { asked = System.nanoTime(); vm.rescan() }; vm.state.value.message != null })
        val saved = app.graph.libraryStore.load()!!.games.map { it.documentId }.sorted()
        assertEquals(listOf("root/nes/a", "root/nes/b", "root/snes/a"), saved)
        assertEquals("the pin is still on the bottom row", listOf("root/nes/b"), vm.state.value.pinned.map { it.documentId })
        val entry = CollectionsModel.resolve(app.graph.collections.value, emptyList(), app.graph.libraryStore.load()!!.games).single()
        assertEquals(listOf("root/nes/b"), entry.games.map { it.documentId })
        watch.cancel()
    }

    @Test fun `a rescan does not bring back games saved for a different games folder`() {
        val tree = provide(
            mapOf("root" to listOf(d("root/nes", "nes", true)), "root/nes" to listOf(d("root/nes/a", "Alpha.nes"), d("root/nes/b", "Beta.nes"))),
            cut = mapOf("root/nes" to 1),
        )
        app.graph.libraryStore.save(old("root/nes/a", "root/nes/zzz", root = "content://elsewhere/tree/other"))
        app.graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, tree.toString()) }
        val vm = HomeViewModel(app.graph).also { viewModels += it }
        val watch = CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        pump(2_000) { false }
        // The start-up scan has replaced the library; put back one saved for another folder, then ask for a scan.
        app.graph.libraryStore.save(old("root/nes/a", "root/nes/zzz", root = "content://elsewhere/tree/other"))
        vm.rescan()
        assertTrue("the rescan replaced the saved library", pump { app.graph.libraryStore.load()?.rootUri == tree.toString() })
        assertEquals(listOf("root/nes/a"), app.graph.libraryStore.load()!!.games.map { it.documentId })
        watch.cancel()
    }

    @Test fun `a folder read in full inside an incomplete one is replaced, the rest of the incomplete one is kept`() {
        val tree = provide(
            mapOf("root" to listOf(d("root/a", "a", true)),
                "root/a" to listOf(d("root/a/x", "X.nes"), d("root/a/inner", "inner", true), d("root/a/y", "Y.nes")),
                "root/a/inner" to listOf(d("root/a/inner/n1", "N1.nes"))),
            cut = mapOf("root/a" to 2),
        )
        val r = RomScanner(context.contentResolver, detector).scan(tree)
        assertEquals(listOf("root/a"), r.incompleteFolderIds)
        assertEquals(listOf("root/a/inner"), r.completeInsideIncomplete)
        // inner/gone left the complete inner folder: gone. a/y was never reached in the cut folder: kept.
        assertEquals(listOf("root/a/inner/n1", "root/a/x", "root/a/y"), merged(old("root/a/x", "root/a/y", "root/a/inner/n1", "root/a/inner/gone"), r))
    }

    /** I (cut off) holds C (read in full) holds J (unreadable): J's saved games belong to the nearest visited folder, J, which is incomplete. */
    @Test fun `an unreadable folder inside a complete one inside an incomplete one keeps its saved games`() {
        val tree = provide(
            mapOf("root" to listOf(d("root/i", "i", true)),
                "root/i" to listOf(d("root/i/c", "c", true), d("root/i/late", "Late.nes")),
                "root/i/c" to listOf(d("root/i/c/j", "j", true), d("root/i/c/k", "K.nes")),
                "root/i/c/j" to listOf(d("root/i/c/j/deep", "Deep.nes"))),
            unreadable = setOf("root/i/c/j"), cut = mapOf("root/i" to 1),
        )
        val r = RomScanner(context.contentResolver, detector).scan(tree)
        assertTrue("i and j are incomplete: ${r.incompleteFolderIds}", r.incompleteFolderIds.containsAll(listOf("root/i", "root/i/c/j")))
        assertEquals(
            "the saved game in the unreadable j must stay; c/gone left the complete c and goes",
            listOf("root/i/c/j/deep", "root/i/c/k", "root/i/late"),
            merged(old("root/i/c/k", "root/i/c/gone", "root/i/c/j/deep", "root/i/late"), r),
        )
    }

    @Test fun `ids that do not contain the folder id are not kept, and nothing throws`() {
        val tree = provide(
            mapOf("root" to listOf(d("msf:10", "psx", true), d("msf:11", "nes", true)),
                "msf:10" to listOf(d("msf:101", "One.cue")), "msf:11" to listOf(d("msf:111", "A.nes"))),
            unreadable = setOf("msf:10"),
        )
        val r = RomScanner(context.contentResolver, detector).scan(tree)
        assertEquals(listOf("msf:10"), r.incompleteFolderIds)
        // The saved psx game's id "msf:101" does not start with "msf:10/": it cannot be told to belong to the folder, so the rescan replaces it.
        assertEquals(listOf("msf:111"), merged(old("msf:101", "msf:111"), r))
    }

    @Test fun `a sibling whose id merely starts with the folder id is not taken for inside it`() {
        val tree = provide(
            mapOf("root" to listOf(d("root/psx", "psx", true), d("root/psx2", "psx2", true)), "root/psx2" to listOf(d("root/psx2/a", "A.nes"))),
            unreadable = setOf("root/psx"),
        )
        val r = RomScanner(context.contentResolver, detector).scan(tree)
        // psx2 was read in full: its old game "psx2/gone" is gone, only the psx folder's saved game stays.
        assertEquals(listOf("root/psx/old", "root/psx2/a"), merged(old("root/psx/old", "root/psx2/a", "root/psx2/gone"), r))
    }

    // ---- the track word ----

    private fun cutPsx(vararg names: String): Set<String> {
        val tree = provide(mapOf("root" to listOf(d("root/psx", "psx", true)), "root/psx" to names.mapIndexed { i, n -> d("root/psx/$i", n) } + d("root/psx/z", "Zzz.chd")), cut = mapOf("root/psx" to names.size))
        return RomScanner(context.contentResolver, detector).scan(tree).games.map { it.fileName }.toSet() - "Zzz.chd"
    }

    @Test fun `the track word is hidden at the start or after a bracket underscore or dash and followed by a number`() {
        val hidden = arrayOf("Track 1.bin", "track02.bin", "Disc (Track 1).bin", "Disc [Track 2].bin", "Disc_Track3.bin", "Disc-Track 04.bin", "Disc - Track 05.bin", "Disc ( Track 6 ).bin")
        assertEquals(emptySet<String>(), cutPsx(*hidden))
    }

    @Test fun `the track word inside a title or a longer word is a game`() {
        val games = arrayOf("Racetrack 2.bin", "Dirt Track 3.bin", "Soundtrack 4.bin", "My Track 5 Racing.bin", "Spurious 2.bin", "Pistachio 3.bin", "Tracks 4.bin", "Track and Field 2.bin")
        assertEquals(games.toSet(), cutPsx(*games))
    }

    @Test fun `every added language is hidden`() {
        val hidden = arrayOf("D (Pista 1).bin", "D (Spur 2).bin", "D (Piste 3).bin", "D (Faixa 4).bin", "D (Traccia 5).bin", "D (\u0422\u0440\u0435\u043a 6).bin", "D (\u30c8\u30e9\u30c3\u30af7).bin", "D (PISTA 08).bin")
        assertEquals(emptySet<String>(), cutPsx(*hidden))
    }

    // ---- picture edges ----

    private fun encode(format: Bitmap.CompressFormat, w: Int = 40, h: Int = 40): ByteArray {
        val rnd = java.util.Random(w * 31L + h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> for (x in 0 until w) for (y in 0 until h) b.setPixel(x, y, rnd.nextInt() or 0xFF000000.toInt()) }
        return ByteArrayOutputStream().also { bmp.compress(format, 90, it) }.toByteArray()
    }

    private fun padded(n: Int): ByteArray {
        val j = encode(Bitmap.CompressFormat.JPEG)
        // After the first segment (APP0 or DQT) of the real picture, n bytes that are not FF.
        val len = ((j[4].toInt() and 0xFF) shl 8) or (j[5].toInt() and 0xFF)
        val at = 4 + len
        return j.copyOf(at) + ByteArray(n) + j.copyOfRange(at, j.size)
    }

    @Test fun `jpeg padding between segments of up to 1024 bytes is accepted and more is refused`() {
        assertTrue(looksLikeImage(padded(1)))
        assertTrue(looksLikeImage(padded(1024)))
        assertFalse(looksLikeImage(padded(1025)))
        assertFalse(looksLikeImage(padded(5000)))
    }

    @Test fun `an SOI inside the scan data refuses the jpeg`() {
        val j = encode(Bitmap.CompressFormat.JPEG)
        val body = j.copyOf(j.size - 2)
        assertFalse(looksLikeImage(body + byteArrayOf(1, 2, 0xFF.toByte(), 0xD8.toByte(), 3) + byteArrayOf(0xFF.toByte(), 0xD9.toByte())))
        assertTrue(looksLikeImage(body + byteArrayOf(1, 2, 0xFF.toByte(), 0xD0.toByte(), 3) + byteArrayOf(0xFF.toByte(), 0xD9.toByte())))
    }

    @Test fun `a png is judged by its chunks alone, a wrong chunk length is refused even when the file ends in IEND`() {
        val p = encode(Bitmap.CompressFormat.PNG)
        assertTrue(looksLikeImage(p))
        // IHDR is 13 bytes at 8..; the next chunk's length field is at 33: make it longer than the file allows.
        val bad = p.copyOf().also { it[33] = 0x00; it[34] = 0x7F; it[35] = 0x00; it[36] = 0x00 }
        assertTrue("file still ends with IEND and its checksum", String(bad, bad.size - 8, 4) == "IEND")
        assertFalse(looksLikeImage(bad))
    }
}
