package app.wiis.launcher.breaker

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.TypeTokens
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.RomScanner
import app.wiis.emulator.SystemDetector
import app.wiis.launcher.KeyMigration
import app.wiis.launcher.home.Pins
import app.wiis.launcher.stats.Played
import app.wiis.launcher.stats.SessionLog
import app.wiis.launcher.theme.FontRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import java.io.File
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Breaker, audit fixes round: data (F7 session log, F8 keys), scan (F6), fonts (F5). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class BreakerDataTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val scopes = ArrayList<CoroutineScope>()
    @After fun tearDown() { scopes.forEach { it.cancel() } }

    // ---- F7: the first session written after a start is counted twice in memory ----

    /** SessionLog.add appends to the file, then `all()` loads the file (which holds the line) and adds the session again. */
    @Test fun `the first session logged after a start is listed once, not twice`() {
        val file = Files.createTempFile("sessions", ".tsv").toFile().also { it.delete() }
        val log = SessionLog(file)
        log.add(Played("x|a", "nes", 1_000, 61_000))
        assertEquals("one session was played; the log lists ${log.all().size}", 1, log.all().size)
        assertEquals("and the file has one line", 1, file.readLines().size)
    }

    // ---- F8: keys that are no longer percent-encoded can hold the separators the files use ----

    /** A game file name with a line break was `%0A` in its URI; the stable key holds the raw character, and the pin list is saved one key per line. */
    @Test fun `a pinned game whose id holds a line break keeps its pin through the migration`() {
        val prefs = context.getSharedPreferences("breaker_keys", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        val uri = "content://x/tree/t/document/nes%2FHalf%0ALife.nes"
        prefs.edit().putString("pinned_games", uri).commit()
        KeyMigration.migratePrefs(prefs)
        val pins = Pins.decode(prefs.getString("pinned_games", null))
        assertEquals("one game was pinned; after the migration the list reads $pins", listOf("x|nes/Half\nLife.nes"), pins)
    }

    @Test fun `play logged for a game whose id holds a tab is still read back`() {
        val file = Files.createTempFile("sessions", ".tsv").toFile()
        file.writeText("content://x/tree/t/document/nes%2FA%09B.nes\tnes\t100\t200\n")
        val played = SessionLog(file).all()
        assertEquals("the one session in the file; after the migration the log reads ${played.size}", 1, played.size)
    }

    // ---- F6: a cursor that fails while it is read, below the root ----

    class Flaky : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
            val id = DocumentsContract.getDocumentId(uri)
            val explode = id == "snes"
            val c = object : MatrixCursor(arrayOf("document_id", "_display_name", "mime_type", "_size")) {
                override fun onMove(oldPosition: Int, newPosition: Int): Boolean = if (explode && newPosition >= 0) throw IllegalStateException("provider died while listing") else super.onMove(oldPosition, newPosition)
            }
            tree[id].orEmpty().forEach { (docId, name, dir) -> c.addRow(arrayOf<Any>(docId, name, if (dir) DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream", 10L)) }
            return c
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
        companion object {
            val tree: Map<String, List<Triple<String, String, Boolean>>> = mapOf(
                "root" to listOf(Triple("nes", "nes", true), Triple("snes", "snes", true)),
                "nes" to listOf(Triple("nes/a", "Alpha.nes", false), Triple("nes/b", "Beta.nes", false)),
                "snes" to listOf(Triple("snes/a", "Gamma.sfc", false)),
            )
        }
    }

    @Test fun `a folder below the root whose cursor throws while it is read is named as unreadable, the rest of the library still scans`() {
        Robolectric.buildContentProvider(Flaky::class.java).create("breaker.docs")
        val tree = DocumentsContract.buildTreeDocumentUri("breaker.docs", "root")
        val registry = EmulatorRegistry.parse(File("../emulator/src/main/assets/emulators.json").readText())
        val result = runCatching { RomScanner(context.contentResolver, SystemDetector(registry)).scan(tree) }
        val scanned = result.getOrNull()
        assertTrue("the whole scan failed with ${result.exceptionOrNull()}; the nes games and the name of the snes folder were lost", scanned != null && scanned.games.size == 2 && scanned.unreadable == listOf("snes"))
    }

    // ---- F5: a font job that was cancelled still writes its answer ----

    /**
     * Switching from a family that is being downloaded to Poppins sets the built-in fonts at once and cancels the job,
     * but the job is blocking IO that never looks at its cancellation, so when it ends it replaces Poppins with what it found.
     * The "download" is held open by a local proxy so the order is fixed.
     */
    @Test fun `a family still downloading when the theme goes back to Poppins does not replace Poppins when it ends`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
        File(context.filesDir, "fonts").deleteRecursively()
        val held = CountDownLatch(1)
        val release = CountDownLatch(1)
        val server = ServerSocket(0)
        val thread = Thread {
            runCatching {
                server.accept().use { socket ->
                    held.countDown()
                    release.await(20, TimeUnit.SECONDS)
                    socket.close()
                }
            }
        }.also { it.isDaemon = true; it.start() }
        val saved = listOf("https.proxyHost", "https.proxyPort", "http.proxyHost", "http.proxyPort", "http.nonProxyHosts").associateWith { System.getProperty(it) }
        try {
            System.setProperty("https.proxyHost", "127.0.0.1")
            System.setProperty("https.proxyPort", server.localPort.toString())
            System.clearProperty("http.nonProxyHosts")
            val repo = FontRepository(context, scope, TypeTokens())
            assertSame(FontRepository.BUNDLED_POPPINS, repo.fonts.value.display)
            repo.ensure(TypeTokens(displayFont = "Nonesuch Sans", bodyFont = "Nonesuch Sans"))
            assertTrue("the download started", held.await(10, TimeUnit.SECONDS))
            repo.ensure(TypeTokens())
            assertSame(FontRepository.BUNDLED_POPPINS, repo.fonts.value.display)
            release.countDown()
            val end = System.nanoTime() + 15_000_000_000L
            while (System.nanoTime() < end && !repo.status.value.contains("Nonesuch")) Thread.sleep(20)
            Thread.sleep(100)
            assertSame("the theme says Poppins; the fonts are ${repo.fonts.value.display} and the status '${repo.status.value}'", FontRepository.BUNDLED_POPPINS, repo.fonts.value.display)
        } finally {
            release.countDown()
            server.close()
            thread.interrupt()
            saved.forEach { (k, v) -> if (v == null) System.clearProperty(k) else System.setProperty(k, v) }
        }
    }
}
