package app.wiis.launcher.hardening

import android.content.Context
import android.os.Looper
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.LibrarySnapshot
import app.wiis.emulator.RomScanner
import app.wiis.emulator.SystemDetector
import app.wiis.emulator.art.writeAtomically
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Tester, round 7: safe writes, scan and Drop never interleaving, the root-colon complete folders, the Dropped message after the save. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class Round7Test {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val context: Context get() = app
    private val viewModels = ArrayList<HomeViewModel>()
    private fun d(id: String, name: String, dir: Boolean = false) = LibraryFlowTest.Doc(id, name, dir)
    private val detector get() = SystemDetector(app.graph.registry)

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

    private fun provide(tree: Map<String, List<LibraryFlowTest.Doc>>, cut: Map<String, Int> = emptyMap(), authority: String = "r7.docs", root: String = "root"): android.net.Uri {
        LibraryFlowTest.Fake.tree = tree
        LibraryFlowTest.Fake.unreadable = emptySet()
        LibraryFlowTest.Fake.broken = emptySet()
        LibraryFlowTest.Fake.cutAfter = cut
        Robolectric.buildContentProvider(LibraryFlowTest.Fake::class.java).create(authority)
        return DocumentsContract.buildTreeDocumentUri(authority, root)
    }

    private fun old(vararg ids: String, root: String = "t", kept: List<String> = emptyList()) =
        LibrarySnapshot(root, 1L, ids.map { Game("content://r7.docs/tree/root/document/${it.replace("/", "%2F")}", "r7.docs", it, "T ${it.substringAfterLast('/')}", it.substringAfterLast('/') + ".nes", "nes", 1) }, keptIds = kept)

    // ---- 1. writeAtomically ----

    @Test fun `many writers of one file never fail, never leave the file missing, never leave temp files`() {
        val dir = Files.createTempDirectory("wa").toFile()
        val target = File(dir, "t.json").also { it.writeText("first") }
        val stop = AtomicBoolean(false)
        val missing = AtomicInteger(); val errors = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        val watcher = Thread { while (!stop.get()) { if (!target.exists()) missing.incrementAndGet() } }.also { it.start() }
        val writers = List(8) { i -> Thread { try { repeat(60) { writeAtomically(target, "w$i-$it".toByteArray()) } } catch (e: Throwable) { errors += e } } }
        writers.forEach { it.start() }; writers.forEach { it.join() }
        stop.set(true); watcher.join()
        assertTrue("writers failed: ${errors.toList()}", errors.isEmpty())
        assertEquals("the target was missing while being replaced", 0, missing.get())
        assertEquals(listOf("t.json"), dir.list()!!.toList())
        assertTrue(target.readText().startsWith("w"))
        dir.deleteRecursively()
    }

    @Test fun `a failed rename never deletes the target and the temp file goes`() {
        val dir = Files.createTempDirectory("wa2").toFile()
        val blocked = File(dir, "x.json").apply { mkdirs(); File(this, "keep").writeText("k") }
        assertTrue(runCatching { writeAtomically(blocked, byteArrayOf(1)) }.isFailure)
        assertEquals("k", File(blocked, "keep").readText())
        assertEquals(listOf("x.json"), dir.list()!!.toList())
        val file = File(dir, "y.json").also { it.writeText("old") }
        writeAtomically(file, "new".toByteArray())
        assertEquals("new", file.readText())
        dir.deleteRecursively()
    }

    // ---- 3. complete folders found through parentOf ----

    @Test fun `with a root id of primary colon a folder read in full inside the cut root is replaced`() {
        val tree = provide(
            mapOf("primary:" to listOf(d("primary:Roms", "Roms", true), d("primary:late", "Late.nes"), d("primary:later", "Later.nes")),
                "primary:Roms" to listOf(d("primary:Roms/a", "A.nes"))),
            root = "primary:",
        )
        val r = RomScanner(context.contentResolver, detector, maxFiles = 2).scan(tree)
        assertEquals(listOf("primary:"), r.incompleteFolderIds)
        assertEquals("Roms was read in full inside the cut root", listOf("primary:Roms"), r.completeInsideIncomplete)
        val k = app.graph.libraryStore.keepFromIncompleteResult(old("primary:Roms/a", "primary:Roms/gone", "primary:late"), r)
        assertEquals(listOf("primary:Roms/a", "primary:late"), k.games.map { it.documentId }.sorted())
    }

    @Test fun `a nested complete folder under a slash root is found as before`() {
        val tree = provide(
            mapOf("root" to listOf(d("root/a", "a", true), d("root/z", "Z.nes"), d("root/zz", "ZZ.nes")), "root/a" to listOf(d("root/a/x", "X.nes"))),
        )
        val r = RomScanner(context.contentResolver, detector, maxFiles = 2).scan(tree)
        assertEquals(listOf("root/a"), r.completeInsideIncomplete)
    }

    // ---- 2 and 4. scan and Drop never interleave; Dropped only after the save ----

    private fun cutTree() = provide(
        mapOf("root" to listOf(d("root/nes", "nes", true), d("root/snes", "snes", true)),
            "root/nes" to listOf(d("root/nes/a", "Alpha.nes"), d("root/nes/b", "Beta.nes")),
            "root/snes" to listOf(d("root/snes/a", "Gamma.sfc"))),
        cut = mapOf("root/nes" to 1),
    )

    private fun startVm(tree: android.net.Uri, seed: LibrarySnapshot): Pair<HomeViewModel, kotlinx.coroutines.Job> {
        app.graph.libraryStore.save(seed)
        app.graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, tree.toString()) }
        val vm = HomeViewModel(app.graph).also { viewModels += it }
        return vm to CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
    }

    @Test fun `Dropped is said only once the smaller library is saved`() {
        val tree = cutTree()
        val (vm, watch) = startVm(tree, old("root/nes/a", "root/nes/b", "root/snes/a", root = tree.toString()))
        assertTrue(pump { vm.state.value.games.size == 3 })
        var asked = 0L
        assertTrue(pump(15_000) { if (System.nanoTime() - asked > 1_000_000_000L) { asked = System.nanoTime(); vm.rescan() }; app.graph.libraryStore.load()?.keptIds == listOf("root/nes/b") })
        assertEquals(null, app.graph.settingsSession.messages.value["games"].takeIf { it?.startsWith("Dropped") == true })
        val seenBeforeSave = AtomicBoolean(false)
        val sub = CoroutineScope(Dispatchers.Default).launch {
            app.graph.settingsSession.messages.collect { m -> if (m["games"]?.startsWith("Dropped") == true && app.graph.libraryStore.load()?.keptIds?.isNotEmpty() == true) seenBeforeSave.set(true) }
        }
        app.graph.shared.requestDropKept()
        assertTrue("Dropped message", pump { app.graph.settingsSession.messages.value["games"] == "Dropped the games that were kept." })
        assertEquals(emptyList<String>(), app.graph.libraryStore.load()!!.keptIds)
        assertEquals(listOf("root/nes/a", "root/snes/a"), app.graph.libraryStore.load()!!.games.map { it.documentId }.sorted())
        assertTrue("the message came before the list was saved", !seenBeforeSave.get())
        sub.cancel(); watch.cancel()
    }

    @Test fun `nothing kept says nothing when Drop them is asked`() {
        val tree = provide(mapOf("root" to listOf(d("root/a", "Alpha.nes"))))
        val (vm, watch) = startVm(tree, old("root/a", root = tree.toString()))
        assertTrue(pump { vm.state.value.games.size == 1 })
        app.graph.shared.requestDropKept()
        pump(1_000) { false }
        assertEquals(null, app.graph.settingsSession.messages.value["games"])
        watch.cancel()
    }

    @Test fun `rescans and drops asked at once leave one consistent library`() {
        val tree = cutTree()
        val (vm, watch) = startVm(tree, old("root/nes/a", "root/nes/b", "root/snes/a", root = tree.toString()))
        assertTrue(pump { vm.state.value.games.size == 3 })
        repeat(12) { i ->
            vm.rescan()
            app.graph.shared.requestDropKept()
            if (i % 3 == 0) vm.rescan()
            pump(300) { false }
        }
        pump(3_000) { false }
        val lib = app.graph.libraryStore.load()!!
        val ids = lib.games.map { it.documentId }
        assertEquals("no game twice: $ids", ids.size, ids.toSet().size)
        assertTrue("kept ids are games of the library: ${lib.keptIds} of $ids", lib.keptIds.all { it in ids })
        assertTrue("the scanned games are there: $ids", "root/nes/a" in ids && "root/snes/a" in ids)
        assertEquals("what the view model shows is what is saved", ids.sorted(), vm.state.value.games.map { it.documentId }.sorted())
        watch.cancel()
    }

    @Test fun `a second rescan is accepted after the first is finished`() {
        val tree = cutTree()
        val (vm, watch) = startVm(tree, old("root/nes/a", "root/nes/b", "root/snes/a", root = tree.toString()))
        assertTrue(pump { vm.state.value.games.size == 3 })
        val before = app.graph.libraryStore.saves.value
        var asked = 0L
        assertTrue(pump(15_000) { if (System.nanoTime() - asked > 1_000_000_000L) { asked = System.nanoTime(); vm.rescan() }; app.graph.libraryStore.saves.value >= before + 2 })
        watch.cancel()
    }
}
