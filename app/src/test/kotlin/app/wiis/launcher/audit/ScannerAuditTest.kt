package app.wiis.launcher.audit

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.RomScanner
import app.wiis.emulator.SystemDetector
import app.wiis.emulator.SystemDef
import app.wiis.emulator.art.LocalArtFolder
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Backend audit (0.8.2-i10): the SAF walkers against a provider that misbehaves. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ScannerAuditTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    class Doc(val id: String, val name: String, val dir: Boolean = false)

    /** A tiny DocumentsProvider stand-in: children by document id; an id in [unreadable] answers null (what a provider that can't list gives). */
    class Fake : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
            val id = DocumentsContract.getDocumentId(uri)
            queries.incrementAndGet()
            gate?.let { g -> g.first.countDown(); g.second.await(5, TimeUnit.SECONDS) }
            if (id in unreadable) return null
            val c = MatrixCursor(arrayOf("document_id", "_display_name", "mime_type", "_size"))
            tree[id].orEmpty().forEach { c.addRow(arrayOf<Any>(it.id, it.name, if (it.dir) DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream", 10L)) }
            return c
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
        companion object {
            var tree: Map<String, List<Doc>> = emptyMap()
            var unreadable: Set<String> = emptySet()
            val queries = AtomicInteger()
            @Volatile var gate: Pair<CountDownLatch, CountDownLatch>? = null
        }
    }

    private fun setUp(tree: Map<String, List<Doc>>, unreadable: Set<String> = emptySet()): Uri {
        Fake.tree = tree; Fake.unreadable = unreadable; Fake.queries.set(0); Fake.gate = null
        Robolectric.buildContentProvider(Fake::class.java).create("audit.docs")
        return DocumentsContract.buildTreeDocumentUri("audit.docs", "root")
    }

    private val registry by lazy {
        EmulatorRegistry.parse(java.io.File("../emulator/src/main/assets/emulators.json").readText())
    }

    @Test fun `a system folder the provider cannot list is not silently dropped from the library`() {
        val tree = setUp(
            mapOf(
                "root" to listOf(Doc("nes", "nes", true), Doc("snes", "snes", true)),
                "nes" to listOf(Doc("nes/a", "Alpha.nes"), Doc("nes/b", "Beta.nes")),
                "snes" to listOf(Doc("snes/a", "Gamma.sfc")),
            ),
            unreadable = setOf("snes"),
        )
        val result = RomScanner(context.contentResolver, SystemDetector(registry)).scan(tree)
        // Either the scan fails, or it says it is incomplete; what it must not do is look complete.
        val looksComplete = !result.truncated && result.games.size == 2
        assertTrue("the snes folder answered null, 2 of 3 games came back and truncated=${result.truncated}: a library that looks complete and has lost a system", !looksComplete)
    }

    @Test fun `three art lookups at once walk the art folder once`() {
        val tree = setUp(mapOf("root" to listOf(Doc("img/a", "Alpha.png"))))
        // The first walk waits at its first query until three lookups are in, so they overlap.
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        Fake.gate = entered to release
        val provider = LocalArtFolder(context.contentResolver, tree)
        val sys: SystemDef? = null
        val game = Game("content://x/1", "x", "1", "Alpha", "Alpha.nes", "nes", 1)
        val t = Thread {
            runBlocking {
                (1..3).map { async(Dispatchers.IO) { runCatching { provider.find(game, sys) } } }.awaitAll()
            }
        }
        t.start()
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        Thread.sleep(500) // the other two lookups reach buildIndex while the first is inside its walk
        Fake.gate = null
        release.countDown()
        t.join(10_000)
        assertEquals("ArtRepository runs 3 lookups in parallel and each builds its own index of the whole art folder", 1, Fake.queries.get())
    }
}
