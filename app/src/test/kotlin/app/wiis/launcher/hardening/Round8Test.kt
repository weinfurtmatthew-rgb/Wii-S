package app.wiis.launcher.hardening

import android.os.Looper
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.Game
import app.wiis.emulator.LibrarySnapshot
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.LibraryStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Round 8: the library lock and the scanning flag, held to account. Each test fails when its line is reverted:
 * the scan's lock, Drop's lock, `scanning` cleared in a finally, and "Dropped…" said only after a good save.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class Round8Test {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val viewModels = ArrayList<HomeViewModel>()
    private fun d(id: String, name: String, dir: Boolean = false) = LibraryFlowTest.Doc(id, name, dir)
    private val uncaught = CopyOnWriteArrayList<Throwable>()
    private var oldHandler: Thread.UncaughtExceptionHandler? = null

    @Before fun setUp() {
        app.graph.artLibretro = false
        oldHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught += e }
    }

    @After fun tearDown() {
        viewModels.forEach { it.viewModelScope.coroutineContext[Job]?.cancel() }
        // The test's deliberate Error("boom") went through the coroutines' global handler chain, which the coroutines test library also listens to:
        // let anything still queued run now and take the test library's turn here, so nothing is left to surface in the next test's runTest.
        shadowOf(Looper.getMainLooper()).idle()
        runCatching { kotlinx.coroutines.test.runTest { } }
        Thread.setDefaultUncaughtExceptionHandler(oldHandler)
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

    /** root > nes (cut after one entry, so nes/b is never seen) and snes. */
    private fun cutTree(): android.net.Uri {
        LibraryFlowTest.Fake.tree = mapOf(
            "root" to listOf(d("root/nes", "nes", true), d("root/snes", "snes", true)),
            "root/nes" to listOf(d("root/nes/a", "Alpha.nes"), d("root/nes/b", "Beta.nes")),
            "root/snes" to listOf(d("root/snes/a", "Gamma.sfc")),
        )
        LibraryFlowTest.Fake.unreadable = emptySet()
        LibraryFlowTest.Fake.broken = emptySet()
        LibraryFlowTest.Fake.cutAfter = mapOf("root/nes" to 1)
        Robolectric.buildContentProvider(LibraryFlowTest.Fake::class.java).create("r8.docs")
        return DocumentsContract.buildTreeDocumentUri("r8.docs", "root")
    }

    private fun saved(id: String, root: String) = Game("content://r8.docs/tree/root/document/${id.replace("/", "%2F")}", "r8.docs", id, "T ${id.substringAfterLast('/')}", id.substringAfterLast('/') + ".nes", "nes", 1)

    /** A view model on the cut tree with a library that holds one kept game, settled (its first scan is done). */
    private fun settled(): HomeViewModel {
        val tree = cutTree()
        val ids = listOf("root/nes/a", "root/nes/b", "root/snes/a")
        app.graph.libraryStore.save(LibrarySnapshot(tree.toString(), 1L, ids.map { saved(it, tree.toString()) }, keptIds = listOf("root/nes/b")))
        app.graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, tree.toString()) }
        val before = app.graph.libraryStore.saves.value
        val vm = HomeViewModel(app.graph).also { viewModels += it }
        CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        // The start-up scan is quiet and the cut folder makes it keep the old library as it is; a scan you ask for saves.
        assertTrue(pump(15_000) { vm.state.value.library is LibraryStatus.Ready })
        var asked = 0L
        assertTrue(pump(15_000) { if (System.nanoTime() - asked > 1_000_000_000L) { asked = System.nanoTime(); vm.rescan() }; app.graph.libraryStore.saves.value > before })
        assertTrue(pump(15_000) { vm.state.value.library is LibraryStatus.Ready })
        assertEquals(listOf("root/nes/b"), app.graph.libraryStore.load()!!.keptIds)
        return vm
    }

    /** Scan and Drop them asked together, each save held for a moment: never two saves inside at once. */
    @Test fun `a scan's save and Drop's save never overlap`() {
        val vm = settled()
        val inside = AtomicInteger(); val most = AtomicInteger(); val calls = AtomicInteger()
        vm.saveLibrary = { snapshot ->
            val n = inside.incrementAndGet()
            most.updateAndGet { maxOf(it, n) }
            calls.incrementAndGet()
            Thread.sleep(600)
            app.graph.libraryStore.save(snapshot)
            inside.decrementAndGet()
        }
        app.graph.shared.requestDropKept()
        vm.rescan()
        assertTrue("both saved: ${calls.get()}", pump(15_000) { calls.get() >= 2 && inside.get() == 0 })
        assertEquals("two saves were inside at once", 1, most.get())
    }

    /** The other order: a scan holds the lock in its save, Drop is asked meanwhile and must not save until the scan is done. */
    @Test fun `Drop asked during a scan's save waits for it`() {
        val vm = settled()
        val gate = java.util.concurrent.CountDownLatch(1)
        val entered = AtomicInteger()
        vm.saveLibrary = { snapshot ->
            if (entered.incrementAndGet() == 1) gate.await(20, java.util.concurrent.TimeUnit.SECONDS)
            app.graph.libraryStore.save(snapshot)
        }
        vm.rescan()
        assertTrue("the scan reached its save", pump { entered.get() == 1 })
        app.graph.shared.requestDropKept()
        pump(800) { false }
        assertEquals("Drop saved while the scan was saving", 1, entered.get())
        gate.countDown()
        assertTrue(pump { app.graph.libraryStore.load()!!.keptIds.isEmpty() && entered.get() == 2 })
    }

    /** A scan that dies in its post-processing still ends: the next one is accepted. */
    @Test fun `a scan that fails after reading does not leave scanning on`() {
        val vm = settled()
        vm.saveLibrary = { throw Error("boom") }
        vm.rescan()
        assertTrue("the failure reached the handler", pump { uncaught.any { it.message == "boom" } })
        vm.saveLibrary = { app.graph.libraryStore.save(it) }
        val before = app.graph.libraryStore.saves.value
        vm.rescan()
        assertTrue("the next scan ran and saved", pump(15_000) { app.graph.libraryStore.saves.value > before })
    }

    /** "Dropped…" says the list was saved: not when the save fails; then the storage message shows instead. */
    @Test fun `Dropped is not said when the smaller library could not be saved`() {
        val vm = settled()
        app.graph.settingsSession.say("games", null)
        vm.saveLibrary = { throw IOException("disk full") }
        app.graph.shared.requestDropKept()
        assertTrue("the storage message", pump { vm.state.value.message == "Couldn't save the game list. The storage may be full." })
        pump(500) { false }
        assertNotEquals("Dropped the games that were kept.", app.graph.settingsSession.messages.value["games"])
        assertEquals("the file still has what it had", listOf("root/nes/b"), app.graph.libraryStore.load()!!.keptIds)
    }
}
