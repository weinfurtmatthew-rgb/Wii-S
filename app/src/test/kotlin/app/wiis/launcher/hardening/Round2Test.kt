package app.wiis.launcher.hardening

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.TypeTokens
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.RomScanner
import app.wiis.emulator.SystemDetector
import app.wiis.emulator.art.ArtIndex
import app.wiis.emulator.art.ArtProvider
import app.wiis.emulator.art.ArtRepository
import app.wiis.emulator.art.looksLikeImage
import app.wiis.emulator.ra.RaCredentials
import app.wiis.emulator.ra.RaRepository
import app.wiis.launcher.KeyMigration
import app.wiis.launcher.home.Pins
import app.wiis.launcher.stats.Played
import app.wiis.launcher.stats.SessionLog
import app.wiis.launcher.theme.FontRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger

/**
 * Tester, round 2 of the audit fixes: the breaker that counts only all-source failures, a cursor that dies
 * mid-read, the session log's double count, the stale font job, the whole-picture check on real encoded
 * pictures, escaped keys in the line stores (and old files from before them), the art migration after two old
 * keys meet, and the prefs migration at every start.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class Round2Test {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val scopes = ArrayList<CoroutineScope>()
    private val registry = EmulatorRegistry(1, emptyList(), emptyList())

    @Before fun clean() { File(context.filesDir, "art").deleteRecursively() }
    @After fun tearDown() { scopes.forEach { it.cancel() } }

    private fun newScope() = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }

    private fun waitUntil(ms: Long = 30_000, c: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { if (c()) return true; Thread.sleep(20) }
        return c()
    }

    private fun encode(format: Bitmap.CompressFormat): ByteArray {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).also { b -> for (x in 0 until 16) for (y in 0 until 16) b.setPixel(x, y, (x * 16 + y) * 0x010203 or 0xFF000000.toInt()) }
        return ByteArrayOutputStream().also { bmp.compress(format, 90, it) }.toByteArray()
    }

    // ---- the art breaker ----

    private fun game(n: Int) = Game("content://x/tree/r/document/nes%2F$n", "x", "nes/$n", "Game $n", "Game $n.nes", "nes", 1)
    private fun provider(id: String, answer: (Game) -> ByteArray?) = object : ArtProvider {
        override val id = id
        override val label = id
        override suspend fun find(game: Game, system: app.wiis.emulator.SystemDef?) = answer(game)
    }

    @Test fun `one source erroring while another says no art does not stop the run`() {
        val repo = ArtRepository(context, registry, newScope())
        val asked = AtomicInteger()
        repo.providers = listOf(
            provider("down") { throw java.io.IOException("offline") },
            provider("working") { asked.incrementAndGet(); null },
        )
        val games = List(60) { game(it) }
        repo.prefetch(games)
        assertTrue(waitUntil { !repo.status.value.running && repo.status.value.checked > 0 })
        assertEquals("the working source was asked about every game", games.size, asked.get())
    }

    @Test fun `every source erroring stops the run after a few games`() {
        val repo = ArtRepository(context, registry, newScope())
        val calls = AtomicInteger()
        repo.providers = listOf(
            provider("a") { calls.incrementAndGet(); throw java.io.IOException("offline") },
            provider("b") { calls.incrementAndGet(); throw java.io.IOException("offline") },
        )
        repo.prefetch(List(200) { game(it) })
        assertTrue(waitUntil { !repo.status.value.running && repo.status.value.checked > 0 })
        Thread.sleep(300)
        assertTrue("asked ${calls.get()} times", calls.get() <= 2 * 20)
    }

    @Test fun `a source that sends a truncated picture counts as an error, so with one source the run stops`() {
        val repo = ArtRepository(context, registry, newScope())
        val calls = AtomicInteger()
        val cut = encode(Bitmap.CompressFormat.PNG).let { it.copyOf(it.size - 12) }
        repo.providers = listOf(provider("only") { calls.incrementAndGet(); cut })
        repo.prefetch(List(200) { game(it) })
        assertTrue(waitUntil { !repo.status.value.running && repo.status.value.checked > 0 })
        Thread.sleep(300)
        assertTrue("asked ${calls.get()} times", calls.get() <= 20)
        assertFalse(repo.hasArt(game(0)))
    }

    // ---- a cursor that fails while it is read ----

    class Doc(val id: String, val name: String, val dir: Boolean = false)

    class Dying : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
            val id = DocumentsContract.getDocumentId(uri)
            val rows = tree[id].orEmpty()
            val after = dieAfter[id]
            val c = object : MatrixCursor(arrayOf("document_id", "_display_name", "mime_type", "_size")) {
                override fun onMove(oldPosition: Int, newPosition: Int): Boolean {
                    if (after != null && newPosition >= after) throw IllegalStateException("cursor died")
                    return super.onMove(oldPosition, newPosition)
                }
            }
            rows.forEach { c.addRow(arrayOf<Any>(it.id, it.name, if (it.dir) DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream", 10L)) }
            return c
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
        companion object {
            var tree: Map<String, List<Doc>> = emptyMap()
            var dieAfter: Map<String, Int> = emptyMap()
        }
    }

    private fun tree(die: Map<String, Int>): Uri {
        Dying.tree = mapOf(
            "root" to listOf(Doc("nes", "nes", true), Doc("snes", "snes", true)),
            "nes" to listOf(Doc("nes/a", "Alpha.nes"), Doc("nes/b", "Beta.nes")),
            "snes" to listOf(Doc("snes/a", "Gamma.sfc"), Doc("snes/b", "Delta.sfc"), Doc("snes/c", "Eps.sfc")),
        )
        Dying.dieAfter = die
        Robolectric.buildContentProvider(Dying::class.java).create("round2.docs")
        return DocumentsContract.buildTreeDocumentUri("round2.docs", "root")
    }

    private val scannerRegistry by lazy { EmulatorRegistry.parse(File("../emulator/src/main/assets/emulators.json").readText()) }

    @Test fun `a cursor that dies below the root marks that folder unreadable and keeps what was read`() {
        val uri = tree(mapOf("snes" to 1))
        val result = RomScanner(context.contentResolver, SystemDetector(scannerRegistry)).scan(uri)
        assertEquals(listOf("snes"), result.unreadable)
        assertTrue("the folders that read are kept: ${result.games.map { it.fileName }}", result.games.map { it.fileName }.containsAll(listOf("Alpha.nes", "Beta.nes")))
        assertTrue("what was read before the failure is kept", "Gamma.sfc" in result.games.map { it.fileName })
        assertFalse("Delta.sfc" in result.games.map { it.fileName })
    }

    @Test fun `a cursor that dies at the root fails the scan`() {
        val uri = tree(mapOf("root" to 1))
        try {
            RomScanner(context.contentResolver, SystemDetector(scannerRegistry)).scan(uri)
            fail("the scan should have failed")
        } catch (e: RuntimeException) { /* expected */ } catch (e: java.io.IOException) { /* also a failed scan */ }
    }

    // ---- the session log ----

    @Test fun `adding a session to an unread log counts it once`() {
        val file = File(context.cacheDir, "sessions-r2.tsv").apply { delete() }
        file.writeText("x|a\tnes\t1\t2\nx|b\tnes\t3\t4\n")
        val log = SessionLog(file) // nothing read yet
        log.add(Played("x|c", "nes", 5, 6))
        assertEquals(listOf("x|a", "x|b", "x|c"), log.all().map { it.key })
        assertEquals(listOf("x|a", "x|b", "x|c"), SessionLog(file).all().map { it.key })
    }

    @Test fun `adding to a log that does not exist yet counts once`() {
        val file = File(context.cacheDir, "sessions-r2b.tsv").apply { delete() }
        val log = SessionLog(file)
        log.add(Played("x|c", "nes", 5, 6))
        log.add(Played("x|d", "nes", 7, 8))
        assertEquals(2, log.all().size)
        assertEquals(2, SessionLog(file).all().size)
    }

    // ---- escaped keys in the three line stores ----

    private val weird = "a\tb\r\nc%25d%0A%"
    private fun weirdGame(systemId: String = "snes") = Game("content://x/tree/t/document/zzz", "x", weird, "Weird", "w.sfc", systemId, 1)

    @Test fun `a key with a percent sign, tab, CR and LF round trips through pins`() {
        val key = weirdGame().stableKey
        assertEquals("x|$weird", key)
        val text = Pins.encode(listOf(key, "x|plain"))
        assertEquals("one line each", 2, text.split("\n").size)
        assertEquals(listOf(key, "x|plain"), Pins.decode(text))
    }

    @Test fun `a key with every awkward character round trips through the session log, one line each`() {
        val file = File(context.cacheDir, "sessions-r2c.tsv").apply { delete() }
        val key = weirdGame().stableKey
        SessionLog(file).run { add(Played(key, "snes", 1, 2)); add(Played("x|plain", "snes", 3, 4)) }
        assertEquals(2, file.readLines().size)
        val back = SessionLog(file).all()
        assertEquals(listOf(key, "x|plain"), back.map { it.key })
        assertEquals(listOf(1L, 3L), back.map { it.start })
    }

    @Test fun `a key with every awkward character round trips through matches tsv`() {
        val dir = java.nio.file.Files.createTempDirectory("ra2").toFile()
        val game = weirdGame()
        // A legacy line in the file makes the repository rewrite it, and the rewrite has to escape the key.
        File(dir, "matches.tsv").writeText("content://x/tree/old/document/other\t9\t1\n${escapedLine(game.stableKey, 123, System.currentTimeMillis())}\n")
        val seen = ArrayList<String>()
        val repo = RaRepository(context.contentResolver, scannerRegistry, dir, { RaCredentials("me", "key") }) { url -> seen += url; "{}" }
        runBlocking { repo.forGame(game) }
        assertTrue("the saved match for the awkward key was used: $seen", seen.first().contains("g=123"))
        val rewritten = File(dir, "matches.tsv").readLines()
        assertEquals("one line per match, none split: $rewritten", 2, rewritten.size)
        assertTrue(rewritten.all { it.split('\t').size == 3 })
        // And a fresh start reads the rewritten file the same way.
        seen.clear()
        runBlocking { RaRepository(context.contentResolver, scannerRegistry, dir, { RaCredentials("me", "key") }) { url -> seen += url; "{}" }.forGame(game) }
        assertTrue(seen.first(), seen.first().contains("g=123"))
    }

    private fun escapedLine(key: String, id: Int, at: Long) = app.wiis.emulator.GameKey.escape(key) + "\t$id\t$at"

    @Test fun `files an earlier release wrote still read, and only content lines are rewritten`() {
        // Old pins, as the release before wrote them: keys as they were, one per line.
        val oldPins = "x|snes/Super Mario 100% Edition.sfc\nx|café ゲーム.nes\nx|a%20b\n"
        assertEquals(listOf("x|snes/Super Mario 100% Edition.sfc", "x|café ゲーム.nes", "x|a%20b"), Pins.decode(oldPins))
        // Old sessions with the same keys, plus an old URI line.
        val file = File(context.cacheDir, "sessions-r2d.tsv").apply { delete() }
        file.writeText("x|snes/Super Mario 100% Edition.sfc\tsnes\t1\t2\nx|a%20b\tnes\t3\t4\ncontent://x/tree/t/document/n%2FOld%20Game.nes\tnes\t5\t6\n")
        val all = SessionLog(file).all()
        assertEquals(listOf("x|snes/Super Mario 100% Edition.sfc", "x|a%20b", "x|n/Old Game.nes"), all.map { it.key })
        val rewritten = file.readLines()
        assertEquals("x|snes/Super Mario 100% Edition.sfc\tsnes\t1\t2", rewritten[0])
        assertEquals("x|a%20b\tnes\t3\t4", rewritten[1])
        assertEquals("x|n/Old Game.nes\tnes\t5\t6", rewritten[2])
        // Old matches.
        val dir = java.nio.file.Files.createTempDirectory("ra3").toFile()
        File(dir, "matches.tsv").writeText("x|snes/Super Mario 100% Edition.sfc\t77\t${System.currentTimeMillis()}\n")
        val seen = ArrayList<String>()
        val g = Game("content://x/tree/t/document/s", "x", "snes/Super Mario 100% Edition.sfc", "S", "S.sfc", "snes", 1)
        runBlocking { RaRepository(context.contentResolver, scannerRegistry, dir, { RaCredentials("me", "key") }) { url -> seen += url; "{}" }.forGame(g) }
        assertTrue(seen.first(), seen.first().contains("g=77"))
        assertFalse("nothing to re-key, so the file is not touched", File(dir, "matches.tsv.pre-keys").exists())
    }

    // ---- the picture check on real pictures ----

    @Test fun `real PNG, JPEG and WebP pictures pass, and cut ones fail`() {
        val png = encode(Bitmap.CompressFormat.PNG)
        val jpeg = encode(Bitmap.CompressFormat.JPEG)
        val webp = encode(Bitmap.CompressFormat.WEBP_LOSSY)
        for ((name, b) in listOf("png" to png, "jpeg" to jpeg, "webp" to webp)) {
            assertTrue("$name whole", looksLikeImage(b))
            assertFalse("$name cut by 1", looksLikeImage(b.copyOf(b.size - 1)))
            assertFalse("$name cut by half", looksLikeImage(b.copyOf(b.size / 2)))
        }
        assertTrue("jpeg with zero padding", looksLikeImage(jpeg + ByteArray(3)))
        assertFalse("png with junk after", looksLikeImage(png + byteArrayOf(1, 2, 3)))
    }

    // ---- art migration when two old keys become one ----

    private fun artSetup(order: List<Game>, withFile: Game, index: ArtIndex): ArtRepository {
        val art = File(context.filesDir, "art").apply { deleteRecursively(); mkdirs() }
        File(art, "index.json").writeText(Json.encodeToString(ArtIndex.serializer(), index))
        File(art, "nes/${ArtRepository.sha1(withFile.uri)}.img").apply { parentFile!!.mkdirs() }.writeBytes(encode(Bitmap.CompressFormat.PNG))
        return ArtRepository(context, registry, newScope())
    }

    @Test fun `two old keys for one game keep the entry when only the second one has a file`() {
        val a = Game("content://x/tree/one/document/nes%2FSame.nes", "x", "nes/Same.nes", "Same", "Same.nes", "nes", 1)
        val b = Game("content://x/tree/two/document/nes%2FSame.nes", "x", "nes/Same.nes", "Same", "Same.nes", "nes", 1)
        for ((first, second) in listOf(a to b, b to a)) {
            val repo = artSetup(listOf(first, second), withFile = second, ArtIndex(found = linkedMapOf(first.uri to "libretro", second.uri to "libretro")))
            val bmp = runBlocking { repo.load(a, 50) }
            assertTrue("art found after the files were renamed (file was under ${second.uri})", bmp != null)
            assertTrue(repo.hasArt(a))
            val saved = File(context.filesDir, "art/index.json").readText()
            assertTrue(saved, "content://" !in saved)
        }
    }

    @Test fun `an entry with no file under either name is still dropped`() {
        val a = Game("content://x/tree/one/document/nes%2FGone.nes", "x", "nes/Gone.nes", "Gone", "Gone.nes", "nes", 1)
        val other = Game("content://x/tree/one/document/nes%2FOther.nes", "x", "nes/Other.nes", "Other", "Other.nes", "nes", 1)
        val repo = artSetup(listOf(a, other), withFile = other, ArtIndex(found = linkedMapOf(a.uri to "libretro", other.uri to "libretro")))
        runBlocking { repo.load(other, 50) }
        assertFalse(repo.hasArt(a))
        assertTrue(repo.hasArt(other))
    }

    // ---- the prefs migration at every start ----

    private class Counting(val real: SharedPreferences) {
        val edits = AtomicInteger()
        val prefs: SharedPreferences = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, m, args ->
            if (m.name == "edit") edits.incrementAndGet()
            try { m.invoke(real, *(args ?: emptyArray())) } catch (e: java.lang.reflect.InvocationTargetException) { throw e.targetException }
        } as SharedPreferences
    }

    private fun fresh(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE).also { it.edit().clear().commit() }

    @Test fun `with no old keys the migration writes nothing at any start after the flag is set`() {
        val c = Counting(fresh("r2_none"))
        c.real.edit { putLong("pt:x|a", 5); putString("pinned_games", "x|a\nx|b"); putString("theme", "Wii") }
        KeyMigration.migratePrefs(c.prefs)
        assertEquals("the first start only records the flag", 1, c.edits.get())
        assertTrue(c.real.getBoolean(KeyMigration.FLAG, false))
        repeat(5) { KeyMigration.migratePrefs(c.prefs) }
        assertEquals("later starts write nothing", 1, c.edits.get())
    }

    @Test fun `with the flag already set and nothing old, no edit is opened`() {
        val c = Counting(fresh("r2_flagged"))
        c.real.edit { putBoolean(KeyMigration.FLAG, true); putLong("pt:x|a", 5) }
        val before = c.real.all.toMap()
        repeat(3) { KeyMigration.migratePrefs(c.prefs) }
        assertEquals(0, c.edits.get())
        assertEquals(before, c.real.all.toMap())
    }

    @Test fun `a large untouched prefs file costs a few milliseconds`() {
        val p = fresh("r2_big")
        p.edit { putBoolean(KeyMigration.FLAG, true); for (i in 0 until 20_000) { putLong("pt:x|game$i", i.toLong()); putLong("lp:x|game$i", i.toLong()) } }
        KeyMigration.migratePrefs(p)
        val t = System.nanoTime()
        repeat(10) { KeyMigration.migratePrefs(p) }
        val ms = (System.nanoTime() - t) / 10 / 1_000_000
        println("[round2] migratePrefs over 40000 untouched keys: $ms ms per start")
        assertTrue("took $ms ms", ms < 500)
    }

    @Test fun `old keys that appear after the flag is set are migrated at the next start, and pins with them`() {
        val p = fresh("r2_restore")
        KeyMigration.migratePrefs(p)
        p.edit { putLong("pt:content://x/tree/t/document/n%2FA.nes", 100); putLong("pt:x|n/A.nes", 50); putLong("lp:content://x/tree/t/document/n%2FA.nes", 9); putString("pinned_games", "content://x/tree/t/document/n%2FA.nes\nx|n/B.nes") }
        KeyMigration.migratePrefs(p)
        assertEquals(150L, p.getLong("pt:x|n/A.nes", 0))
        assertEquals(9L, p.getLong("lp:x|n/A.nes", 0))
        assertEquals(listOf("x|n/A.nes", "x|n/B.nes"), Pins.decode(p.getString("pinned_games", null)))
        assertTrue(p.all.keys.none { it.contains("content://") })
        val after = p.all.toMap()
        KeyMigration.migratePrefs(p)
        assertEquals(after, p.all.toMap())
    }

    @Test fun `pins with an awkward key survive the prefs migration`() {
        val p = fresh("r2_pins")
        val key = weirdGame().stableKey
        p.edit { putString("pinned_games", Pins.encode(listOf(key, "content://x/tree/t/document/n%2FA.nes"))) }
        KeyMigration.migratePrefs(p)
        assertEquals(listOf(key, "x|n/A.nes"), Pins.decode(p.getString("pinned_games", null)))
    }

    // ---- fonts: a stale download must not publish ----

    @Test fun `a font job that was asked for before a newer theme does not overwrite it`() {
        val fonts = File(context.filesDir, "fonts/Staletest").apply { deleteRecursively(); mkdirs() }
        for (w in 1..9) File(fonts, "${w * 100}.ttf").writeBytes(ByteArray(8))
        val system = TypeTokens(displayFont = "System", bodyFont = "System")
        val old = TypeTokens(displayFont = "Staletest", bodyFont = "Staletest")
        val repo = FontRepository(context, newScope(), system)
        synchronized(repo) {
            // The download job for the old theme runs, and waits at the point where it would publish.
            repo.ensure(old)
            assertTrue("the job reached the publish step", waitUntil(10_000) {
                Thread.getAllStackTraces().any { (t, st) -> t.state == Thread.State.BLOCKED && st.any { it.className.contains("FontRepository") } }
            })
            // The user switched themes meanwhile: the new one is settled at once.
            repo.ensure(TypeTokens(displayFont = "Poppins", bodyFont = "Poppins"))
        }
        val expected = "Poppins: 4 weights (built in)"
        assertEquals(expected, repo.status.value)
        Thread.sleep(500)
        assertEquals("the old job published over the new theme", expected, repo.status.value)
    }
}
