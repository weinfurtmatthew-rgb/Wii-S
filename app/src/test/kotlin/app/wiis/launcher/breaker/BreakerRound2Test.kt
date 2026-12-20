package app.wiis.launcher.breaker

import app.wiis.launcher.themeEvents
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.GameKey
import app.wiis.emulator.RomScanner
import app.wiis.emulator.SystemDef
import app.wiis.emulator.SystemDetector
import app.wiis.emulator.art.ArtProvider
import app.wiis.emulator.art.ArtRepository
import app.wiis.emulator.art.looksLikeImage
import app.wiis.launcher.KeyMigration
import app.wiis.launcher.home.Pins
import app.wiis.launcher.stats.Played
import app.wiis.launcher.stats.SessionLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

/** Breaker, round 2 of the audit fixes: X1 counting, whole-picture check, scanner cursor wrapper, key escaping, migration. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BreakerRound2Test {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val registry = EmulatorRegistry(1, emptyList(), emptyList())
    private lateinit var scope: CoroutineScope

    @Before fun setUp() {
        File(context.filesDir, "art").deleteRecursively()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }

    @After fun tearDown() { scope.cancel() }

    private fun game(n: Int) = Game("content://x/tree/r/document/nes%2F$n", "x", "nes/$n", "Game $n", "Game $n.nes", "nes", 1)

    private fun provider(id: String, answer: (Game) -> ByteArray?) = object : ArtProvider {
        override val id = id
        override val label = id
        override suspend fun find(game: Game, system: SystemDef?) = answer(game)
    }

    private fun waitUntil(ms: Long = 10_000, condition: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { if (condition()) return true; Thread.sleep(20) }
        return condition()
    }

    private fun encode(format: Bitmap.CompressFormat, w: Int = 40, h: Int = 40, quality: Int = 90): ByteArray {
        val rnd = java.util.Random(3)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { for (x in 0 until w) for (y in 0 until h) setPixel(x, y, rnd.nextInt() or 0xFF000000.toInt()) }
        return ByteArrayOutputStream().also { bmp.compress(format, quality, it) }.toByteArray()
    }

    // ---- X1 ----

    private fun runPass(repo: ArtRepository, library: List<Game>) {
        repo.prefetch(library)
        assertTrue("the pass ended", waitUntil { !repo.status.value.running && repo.status.value.checked > 0 })
    }

    /**
     * A working source with no art for a game (libretro: "none") plus a second source that is rate limited (429) for every game
     * (SteamGridDB). Only a lookup in which EVERY source errored counts toward the give-up, so the 429 is never "all failed":
     * the pass asks the rate-limited source about every game in the library at the same pace, which is what X1 was to stop.
     */
    @Test fun `a rate limited second source is still asked about every game when the first says none`() {
        val repo = ArtRepository(context, registry, scope)
        val asked = AtomicInteger()
        repo.providers = listOf(
            provider("libretro") { null },
            provider("steamgriddb") { asked.incrementAndGet(); throw java.io.IOException("HTTP 429") },
        )
        runPass(repo, List(60) { game(it) })
        assertTrue("the rate limited source was asked ${asked.get()} times for 60 games; the pass should have given up after about 8", asked.get() < 30)
    }

    /** Control: a single rate limited source still stops the pass. */
    @Test fun `one rate limited source stops the pass`() {
        val repo = ArtRepository(context, registry, scope)
        val asked = AtomicInteger()
        repo.providers = listOf(provider("steamgriddb") { asked.incrementAndGet(); throw java.io.IOException("HTTP 429") })
        runPass(repo, List(60) { game(it) })
        assertTrue("asked ${asked.get()}", asked.get() < 30)
    }

    /** Control: two sources that both fail stop the pass. */
    @Test fun `two failing sources stop the pass`() {
        val repo = ArtRepository(context, registry, scope)
        val asked = AtomicInteger()
        repo.providers = listOf(
            provider("libretro") { throw java.io.IOException("offline") },
            provider("steamgriddb") { asked.incrementAndGet(); throw java.io.IOException("HTTP 429") },
        )
        runPass(repo, List(60) { game(it) })
        assertTrue("asked ${asked.get()}", asked.get() < 30)
    }

    // ---- whole-picture check ----

    @Test fun `pictures Android writes are all accepted, whatever their size`() {
        val failures = ArrayList<String>()
        for ((w, h) in listOf(1 to 1, 3 to 5, 37 to 41, 40 to 40, 101 to 99)) {
            for ((name, format) in listOf("png" to Bitmap.CompressFormat.PNG, "jpeg" to Bitmap.CompressFormat.JPEG, "webp lossy" to Bitmap.CompressFormat.WEBP_LOSSY, "webp lossless" to Bitmap.CompressFormat.WEBP_LOSSLESS)) {
                if (!looksLikeImage(encode(format, w, h))) failures += "$name ${w}x$h"
            }
        }
        assertTrue("whole pictures refused: $failures", failures.isEmpty())
    }

    /** A JPEG with a second block after FFD9 (a multi-picture file, a camera's trailer, a stray newline) is a whole picture that Android decodes. */
    @Test fun `a jpeg with data after its end marker is still a picture`() {
        val jpeg = encode(Bitmap.CompressFormat.JPEG)
        val trailer = jpeg + "MPF-trailer\n".toByteArray()
        val bmp = android.graphics.BitmapFactory.decodeByteArray(trailer, 0, trailer.size)
        assertTrue("Android itself decodes it", bmp != null)
        assertTrue("a ${trailer.size} byte JPEG with 12 bytes after FFD9 was refused as 'not a picture'", looksLikeImage(trailer))
    }

    @Test fun `a png with a newline after IEND is still a picture`() {
        val png = encode(Bitmap.CompressFormat.PNG) + "\n".toByteArray()
        assertTrue("Android itself decodes it", android.graphics.BitmapFactory.decodeByteArray(png, 0, png.size) != null)
        assertTrue("a PNG with one newline after IEND was refused as 'not a picture'", looksLikeImage(png))
    }

    @Test fun `a webp cut at any length is refused`() {
        val full = encode(Bitmap.CompressFormat.WEBP_LOSSLESS, 60, 60)
        val accepted = (12 until full.size).filter { looksLikeImage(full.copyOf(it)) }
        assertTrue("webp cut to these lengths (of ${full.size}) was accepted: $accepted", accepted.isEmpty())
    }

    @Test fun `a png or jpeg cut at any length is refused`() {
        for (format in listOf(Bitmap.CompressFormat.PNG, Bitmap.CompressFormat.JPEG)) {
            val full = encode(format, 60, 60)
            val accepted = (8 until full.size).filter { looksLikeImage(full.copyOf(it)) }
            assertTrue("$format cut to these lengths (of ${full.size}) was accepted: $accepted", accepted.isEmpty())
        }
    }

    // ---- scanner ----

    class Flaky2 : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
            val id = DocumentsContract.getDocumentId(uri)
            val limit = limits[id] ?: Int.MAX_VALUE
            val c = object : MatrixCursor(arrayOf("document_id", "_display_name", "mime_type", "_size")) {
                override fun onMove(oldPosition: Int, newPosition: Int): Boolean = if (newPosition >= limit) throw IllegalStateException("provider died while listing") else super.onMove(oldPosition, newPosition)
            }
            tree[id].orEmpty().forEach { (docId, name, dir) -> c.addRow(arrayOf<Any>(docId, name, if (dir) DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream", 10L)) }
            return c
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
        companion object {
            @Volatile var limits: Map<String, Int> = emptyMap()
            val tree: Map<String, List<Triple<String, String, Boolean>>> = mapOf(
                "root" to listOf(Triple("nes", "nes", true), Triple("psx", "psx", true), Triple("snes", "snes", true)),
                "nes" to listOf(Triple("nes/a", "Alpha.nes", false), Triple("nes/b", "Beta.nes", false)),
                "psx" to listOf(Triple("psx/b", "Disc (Track 1).bin", false), Triple("psx/c", "Disc.cue", false)),
                "snes" to listOf(Triple("snes/a", "Gamma.sfc", false)),
            )
        }
    }

    private fun scan(limits: Map<String, Int>): Result<app.wiis.emulator.ScanResult> {
        Robolectric.buildContentProvider(Flaky2::class.java).create("breaker.docs2")
        Flaky2.limits = limits
        val tree = DocumentsContract.buildTreeDocumentUri("breaker.docs2", "root")
        val reg = EmulatorRegistry.parse(File("../emulator/src/main/assets/emulators.json").readText())
        return runCatching { RomScanner(context.contentResolver, SystemDetector(reg)).scan(tree) }
    }

    /** The cursor of a disc folder dies after the first track file and before the .cue: the track shows as a game of its own. */
    @Test fun `a folder cut off after a track file does not list the track as a game`() {
        val result = scan(mapOf("psx" to 1)).getOrThrow()
        assertEquals(listOf("psx"), result.unreadable)
        val names = result.games.map { it.fileName }
        assertTrue("the folder was read only up to the first track, which is listed on its own: $names", names.none { it.endsWith(".bin") })
    }

    /** Control: the root dying part-way fails the scan instead of returning the part. */
    @Test fun `a root cursor that dies after some rows fails the scan`() {
        val r = scan(mapOf("root" to 1))
        assertTrue("the scan returned ${r.getOrNull()?.games?.size} games with the root half read", r.isFailure)
    }

    /** Control: flapping: the same folder fails, then works, on two scans one after the other. */
    @Test fun `a folder that fails once and then works is read in full the second time`() {
        val first = scan(mapOf("nes" to 1)).getOrThrow()
        val second = scan(emptyMap()).getOrThrow()
        assertEquals(listOf("nes"), first.unreadable)
        assertTrue(second.unreadable.isEmpty())
        assertEquals(4, second.games.size)
    }

    // ---- key escaping ----

    @Test fun `escape then unescape gives every key back, and escaped keys have no separators`() {
        val rnd = java.util.Random(42)
        val parts = listOf("%", "25", "09", "0A", "0a", "0D", "0d", "\t", "\r", "\n", "x", "|", "/", "é", "😀", "%25", "%0A", "%%", "content:", " ")
        repeat(20_000) {
            val k = (0 until rnd.nextInt(10)).joinToString("") { parts[rnd.nextInt(parts.size)] }
            if (GameKey.isLegacy(k)) return@repeat
            val e = GameKey.escape(k)
            assertTrue("separator left in ${e.map { it.code }}", e.none { it == '\t' || it == '\r' || it == '\n' })
            assertEquals("key ${k.map { it.code }}", k, GameKey.unescape(e))
            // Whole stores: a pin list and a session line round trip.
            assertEquals(listOf(k).filter { GameKey.escape(it).isNotBlank() }, Pins.decode(Pins.encode(listOf(k))))
        }
    }

    @Test fun `a session log and the pin list keep keys full of separators and percent signs over two starts`() {
        val file = Files.createTempFile("sessions", ".tsv").toFile().also { it.delete() }
        val keys = listOf("x|a%0Ab", "x|a\nb", "x|100%.nes", "x|a%25b", "x|%", "x|t\tb", "x|c\r\nd")
        val log = SessionLog(file)
        keys.forEachIndexed { i, k -> log.add(Played(k, "nes", i * 1000L, i * 1000L + 500)) }
        // a legacy line from another tree, mixed in
        file.appendText("content://x/tree/t/document/nes%2FHalf%0ALife.nes\tnes\t1\t2\n")
        val second = SessionLog(file).all().map { it.key }
        val third = SessionLog(file).all().map { it.key }
        assertEquals(keys + "x|nes/Half\nLife.nes", second)
        assertEquals(second, third)
        assertEquals(keys.size + 1, file.readLines().size)
    }

    // ---- prefs migration ----

    @Test fun `prefs migration run on every start adds play time once`() {
        val prefs = context.getSharedPreferences("breaker_r2", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        val uri = "content://x/tree/t/document/nes%2FA.nes"
        prefs.edit().putLong("pt:$uri", 100).putLong("pt:x|nes/A.nes", 50).putLong("lp:$uri", 9).putString("pinned_games", uri + "\nx|nes/A.nes\ncontent://bad").commit()
        repeat(3) { KeyMigration.migratePrefs(prefs) }
        assertEquals(150L, prefs.getLong("pt:x|nes/A.nes", 0))
        assertEquals(9L, prefs.getLong("lp:x|nes/A.nes", 0))
        assertEquals(listOf("x|nes/A.nes", "content://bad"), Pins.decode(prefs.getString("pinned_games", null)))
        // a backup restored later adds one more old key
        prefs.edit().putLong("pt:$uri", 7).commit()
        repeat(2) { KeyMigration.migratePrefs(prefs) }
        assertEquals(157L, prefs.getLong("pt:x|nes/A.nes", 0))
        assertTrue(!prefs.contains("pt:$uri"))
    }

    // ---- sounds ----

    private fun waitFor(ms: Long = 5_000, c: () -> Boolean): Boolean = waitUntil(ms, c)

    /** Control: a theme with no sound events at all empties the pool (it is not "a failed rebuild"). */
    @Test fun `a theme with no sound events silences the old sounds`() {
        File(context.filesDir, "sounds").deleteRecursively()
        File(context.cacheDir, "synth").deleteRecursively()
        val engine = app.wiis.launcher.sound.SoundEngine(context, scope)
        val good = app.wiis.designsystem.SoundTokens()
        engine.apply(good)
        assertTrue(waitFor { engine.loadedEvents.size == app.wiis.designsystem.SOUND_EVENTS.size })
        engine.apply(good.copy(events = emptyMap()))
        assertTrue("the old theme's sounds still play under a theme with none: ${engine.themeEvents}", waitFor { engine.themeEvents.isEmpty() })
    }

    /** You cleared your own sound for an event; the theme's sound can't be made (full disk): the file you removed keeps playing from the old pool. */
    @Test fun `a custom sound that was cleared stops playing even when the theme's own sound can't be made`() {
        // Folders of its own: another test's engine writes renders of the same spec into the shared cache, and a cached theme sound
        // would be a legitimate sound to fall back to.
        val root = java.nio.file.Files.createTempDirectory("breaker2-sounds").toFile()
        val ctx = object : android.content.ContextWrapper(context) {
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
        try {
            File(ctx.filesDir, "sounds").mkdirs()
            val spec = app.wiis.designsystem.SoundTokens().events.getValue("select")
            File(ctx.filesDir, "sounds/select.wav").writeBytes(app.wiis.designsystem.Synth.wav(app.wiis.designsystem.Synth.render(spec)))
            val engine = app.wiis.launcher.sound.SoundEngine(ctx, scope) { throw java.io.IOException("disk full") }
            engine.apply(app.wiis.designsystem.SoundTokens(events = mapOf("select" to spec)))
            assertTrue(waitFor { engine.themeEvents == setOf("select") })
            engine.clearCustom("select")
            Thread.sleep(800)
            assertEquals("your sound was cleared and there is no other; the pool still holds ${engine.themeEvents}", emptySet<String>(), engine.themeEvents)
        } finally {
            root.deleteRecursively()
        }
    }
}
