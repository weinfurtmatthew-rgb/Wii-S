package app.wiis.launcher.breaker

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.SOUND_EVENTS
import app.wiis.designsystem.SoundTokens
import app.wiis.designsystem.Synth
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.RomScanner
import app.wiis.emulator.ScanResult
import app.wiis.emulator.SystemDef
import app.wiis.emulator.SystemDetector
import app.wiis.emulator.art.ArtProvider
import app.wiis.emulator.art.ArtRepository
import app.wiis.emulator.art.looksLikeImage
import app.wiis.launcher.sound.SoundEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Breaker, round 3 of the audit fixes: per-source give-up, picture trailers, cut-off folders and track files, the cleared-sound record.
 * Tests named "control" hold today and pin behaviour the attacks found intact.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BreakerRound3Test {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val registry = EmulatorRegistry(1, emptyList(), emptyList())
    private lateinit var scope: CoroutineScope
    private val roots = ArrayList<File>()

    @Before fun setUp() {
        File(context.filesDir, "art").deleteRecursively()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }

    @After fun tearDown() {
        scope.cancel()
        roots.forEach { it.deleteRecursively() }
    }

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

    private fun runPass(repo: ArtRepository, library: List<Game>, force: Boolean = false) {
        repo.prefetch(library, force)
        assertTrue("the pass ended", waitUntil { !repo.status.value.running && repo.status.value.checked > 0 })
    }

    private fun missedKeys(): Set<String> {
        val text = File(context.filesDir, "art/index.json").takeIf { it.exists() }?.readText() ?: return emptySet()
        val missed = Regex("\"missed\"\\s*:\\s*\\{([^}]*)\\}").find(text)?.groupValues?.get(1) ?: return emptySet()
        return Regex("\"([^\"]+)\"\\s*:").findAll(missed).map { it.groupValues[1] }.toSet()
    }

    private fun encode(format: Bitmap.CompressFormat, w: Int = 40, h: Int = 40, quality: Int = 90, seed: Long = 3): ByteArray {
        val rnd = java.util.Random(seed)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { for (x in 0 until w) for (y in 0 until h) setPixel(x, y, rnd.nextInt() or 0xFF000000.toInt()) }
        return ByteArrayOutputStream().also { bmp.compress(format, quality, it) }.toByteArray()
    }

    private fun bounds(bytes: ByteArray): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        return o.outWidth to o.outHeight
    }

    // ================= 1. per-source give-up =================

    /**
     * BREAK: the first source hits now and then, the second (rate limited, 429) errors every time it is asked. A hit never asks the
     * second source, yet the code treats "not in erroredHere" as "answered without error" and resets the second source's count. With
     * a hit at least once in every 8 games the count never reaches 8, so the failing source is asked about every game that the first
     * source has no art for, for the whole library. Round 3 was meant to stop exactly that.
     */
    @Test fun `a source that errors every time it is asked is given up on even when the first source hits now and then`() {
        val repo = ArtRepository(context, registry, scope)
        val asked = AtomicInteger()
        repo.providers = listOf(
            provider("libretro") { g -> if (g.title.removePrefix("Game ").toInt() % 4 == 0) encode(Bitmap.CompressFormat.PNG, 8, 8) else null },
            provider("steamgriddb") { asked.incrementAndGet(); throw java.io.IOException("HTTP 429") },
        )
        runPass(repo, List(80) { game(it) })
        assertTrue("the rate limited source was asked ${asked.get()} times for 60 games it was needed for; it should have been dropped after about 8", asked.get() < 30)
    }

    /** Control: two sources, first answers none, second 429 on every game: second given up, nobody is recorded as a miss, pass finishes. */
    @Test fun `control - a given up source leaves games unmarked and the working source keeps being asked`() {
        val repo = ArtRepository(context, registry, scope)
        val askedA = AtomicInteger(); val askedB = AtomicInteger()
        repo.providers = listOf(
            provider("libretro") { askedA.incrementAndGet(); null },
            provider("steamgriddb") { askedB.incrementAndGet(); throw java.io.IOException("HTTP 429") },
        )
        runPass(repo, List(60) { game(it) })
        assertTrue("B asked ${askedB.get()}", askedB.get() < 30)
        assertEquals("the working source still sees every game", 60, askedA.get())
        assertTrue("no game was recorded as a miss: ${missedKeys()}", missedKeys().isEmpty())
    }

    /** Control: all sources skipped ends the pass, and a later pass asks again from zero. */
    @Test fun `control - all sources given up ends the pass and the next pass asks again`() {
        val repo = ArtRepository(context, registry, scope)
        val asked = AtomicInteger()
        repo.providers = listOf(provider("a") { asked.incrementAndGet(); throw java.io.IOException("HTTP 500") }, provider("b") { asked.incrementAndGet(); throw java.io.IOException("HTTP 429") })
        runPass(repo, List(60) { game(it) })
        val first = asked.get()
        assertTrue("asked $first", first < 40)
        assertTrue(missedKeys().isEmpty())
        repo.prefetch(List(60) { game(it) }, force = true)
        assertTrue("the second pass ran", waitUntil { asked.get() > first })
        assertTrue(waitUntil { !repo.status.value.running })
        assertTrue("a second pass asks again (the counts are per pass): ${asked.get()} vs $first", asked.get() > first)
    }

    /** Control: a source that recovers is not given up on (errors, then answers, repeating below 8). */
    @Test fun `control - errors that never reach 8 in a row do not drop a source`() {
        val repo = ArtRepository(context, registry, scope)
        val calls = AtomicInteger()
        repo.providers = listOf(
            provider("a") { null },
            provider("b") { val n = calls.incrementAndGet(); if (n % 5 != 0) throw java.io.IOException("HTTP 500") else null },
        )
        runPass(repo, List(64) { game(it) })
        // 4 errors then a clean answer, again and again: never 8 in a row, so B is asked about every game.
        assertEquals(64, calls.get())
    }

    // ================= 2. looksLikeImage =================

    private fun jpegWithExifThumbnail(main: ByteArray, thumbnail: ByteArray): ByteArray {
        val payload = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1) + thumbnail
        val len = payload.size + 2
        val app1 = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (len shr 8).toByte(), len.toByte()) + payload
        return main.copyOf(2) + app1 + main.copyOfRange(2, main.size)
    }

    /**
     * BREAK: a download cut off inside the picture data is accepted when an earlier FF D9 exists (the end of an embedded EXIF
     * thumbnail, or any APP/ICC bytes that hold FF D9). The size is read from the header, which is whole, so the check passes;
     * the half picture is saved as art for good (found, never re-fetched).
     */
    @Test fun `a jpeg cut off in its picture data is refused even when it holds an EXIF thumbnail`() {
        val thumb = encode(Bitmap.CompressFormat.JPEG, 16, 16)
        val main = encode(Bitmap.CompressFormat.JPEG, 200, 200, quality = 95)
        val whole = jpegWithExifThumbnail(main, thumb)
        assertTrue("the whole file is accepted", looksLikeImage(whole))
        val cut = whole.copyOf(whole.size * 6 / 10)
        assertEquals("Android still reads the size of the cut file", 200 to 200, bounds(cut))
        val accepted = (whole.size / 4 until whole.size - 2).step(97).filter { looksLikeImage(whole.copyOf(it)) }
        assertTrue("JPEG with a thumbnail, cut at these lengths (of ${whole.size}), was accepted as a whole picture: $accepted", accepted.isEmpty())
    }

    /** Same through binary data inside an APP segment (an ICC profile) that happens to hold FF D9. */
    @Test fun `a jpeg cut off in its picture data is refused when an APP segment holds FF D9`() {
        val main = encode(Bitmap.CompressFormat.JPEG, 200, 200, quality = 95)
        val app2Payload = "ICC_PROFILE\u0000\u0001\u0001".toByteArray(Charsets.ISO_8859_1) + ByteArray(40) { 1 } + byteArrayOf(0xFF.toByte(), 0xD9.toByte()) + ByteArray(40) { 2 }
        val len = app2Payload.size + 2
        val whole = main.copyOf(2) + byteArrayOf(0xFF.toByte(), 0xE2.toByte(), (len shr 8).toByte(), len.toByte()) + app2Payload + main.copyOfRange(2, main.size)
        val cut = whole.copyOf(whole.size / 2)
        assertTrue("Android reads the cut file's size", bounds(cut).first == 200)
        assertFalse("a half JPEG (${cut.size} of ${whole.size} bytes) was accepted because of FF D9 inside an APP segment", looksLikeImage(cut))
    }

    /** Control: a JPEG cut anywhere, with no FF D9 earlier, stays refused (round 2 proof). */
    @Test fun `control - a plain jpeg cut anywhere is refused`() {
        val whole = encode(Bitmap.CompressFormat.JPEG, 100, 100)
        assertEquals(emptyList<Int>(), (4 until whole.size).filter { looksLikeImage(whole.copyOf(it)) })
    }

    /** Control: real trailers after FF D9 and after IEND still pass, even big ones. */
    @Test fun `control - trailers after a whole picture are accepted`() {
        val jpeg = encode(Bitmap.CompressFormat.JPEG, 100, 100)
        assertTrue(looksLikeImage(jpeg + ByteArray(3 * 1024 * 1024) { (it % 251).toByte() }))
        val png = encode(Bitmap.CompressFormat.PNG, 30, 30)
        assertTrue(looksLikeImage(png + ByteArray(3 * 1024 * 1024)))
        assertFalse("a PNG with text after IEND stays refused", looksLikeImage(png + "junk".toByteArray()))
    }

    /** Control: a PNG cut anywhere stays refused, including cuts followed by NUL padding (a preallocated file). */
    @Test fun `control - a png cut anywhere with zero padding after it is refused`() {
        val whole = encode(Bitmap.CompressFormat.PNG, 60, 60)
        for (pad in listOf(0, 1, 4096)) {
            val accepted = (8 until whole.size - 12).filter { looksLikeImage(whole.copyOf(it) + ByteArray(pad)) }
            assertEquals("pad $pad", emptyList<Int>(), accepted)
        }
    }

    /** Control: an IEND inside a chunk (a PNG thumbnail in a private chunk) with only padding after it is not taken for a whole file: no pixel data, no size. */
    @Test fun `control - a png cut off right after an IEND inside a chunk is refused`() {
        val inner = encode(Bitmap.CompressFormat.PNG, 8, 8, seed = 9)
        val outer = encode(Bitmap.CompressFormat.PNG, 120, 120)
        val ihdrEnd = 8 + 25
        val chunkLen = inner.size
        val chunk = byteArrayOf((chunkLen ushr 24).toByte(), (chunkLen ushr 16).toByte(), (chunkLen ushr 8).toByte(), chunkLen.toByte()) + "prVw".toByteArray() + inner
        val cut = outer.copyOf(ihdrEnd) + chunk + ByteArray(3)
        assertFalse(looksLikeImage(cut))
    }

    // ================= 3. cut-off folders and track files =================

    class Flaky3 : ContentProvider() {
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
            @Volatile var tree: Map<String, List<Triple<String, String, Boolean>>> = emptyMap()
        }
    }

    private fun scan(tree: Map<String, List<Triple<String, String, Boolean>>>, limits: Map<String, Int>, maxFiles: Int = 50_000): ScanResult {
        Robolectric.buildContentProvider(Flaky3::class.java).create("breaker.docs3")
        Flaky3.limits = limits
        Flaky3.tree = tree
        val uri = DocumentsContract.buildTreeDocumentUri("breaker.docs3", "root")
        val reg = EmulatorRegistry.parse(File("../emulator/src/main/assets/emulators.json").readText())
        return RomScanner(context.contentResolver, SystemDetector(reg), maxFiles = maxFiles).scan(uri)
    }

    private fun f(id: String, name: String) = Triple(id, name, false)
    private fun d(id: String, name: String) = Triple(id, name, true)

    /**
     * BREAK: .bin and .img are the extensions of real single-file games (a PS2 .img or .bin image, a PS1 .bin run without a sheet). A cut-off
     * folder hides every one of them, whatever else is in the folder, because the .cue that would explain them might not have been read.
     */
    @Test fun `a single file img or bin game in a cut off folder is still a game`() {
        val tree = mapOf(
            "root" to listOf(d("ps2", "ps2"), d("psx", "psx")),
            "ps2" to listOf(f("ps2/a", "Gran Turismo 4.img"), f("ps2/b", "Okami.iso"), f("ps2/c", "Z.iso")),
            "psx" to listOf(f("psx/a", "Crash Bandicoot.BIN"), f("psx/b", "Spyro.chd"), f("psx/c", "Z.chd")),
        )
        val r = scan(tree, mapOf("ps2" to 2, "psx" to 2))
        assertEquals(listOf("ps2", "psx"), r.unreadable)
        val names = r.games.map { it.fileName }.toSet()
        assertTrue("the .iso and .chd read before the cut are listed: $names", "Okami.iso" in names && "Spyro.chd" in names)
        assertTrue("Gran Turismo 4.img (no .cue anywhere) vanished with the cut: $names", "Gran Turismo 4.img" in names)
        assertTrue("Crash Bandicoot.BIN (upper case, no .cue anywhere) vanished with the cut: $names", "Crash Bandicoot.BIN" in names)
    }

    /** A folder cut off by the file limit (not by an error) is read only in part too: its track file shows as a game before the .cue is reached. */
    @Test fun `a folder cut by the file limit does not list a track file as a game`() {
        val tree = mapOf(
            "root" to listOf(d("psx", "psx")),
            "psx" to listOf(f("psx/a", "Disc (Track 1).bin"), f("psx/b", "Disc (Track 2).bin"), f("psx/c", "Disc.cue")),
        )
        val r = scan(tree, emptyMap(), maxFiles = 3)
        assertTrue("the scan was marked cut off", r.truncated)
        val names = r.games.map { it.fileName }
        assertTrue("the .cue was never reached, yet its track files are listed as games: $names", names.none { it.endsWith(".bin") })
    }

    /** Control: nested cut-off keeps the track files of the fully read parent hidden by its .cue, and lists the parent's own games. */
    @Test fun `control - a cut off child leaves the fully read parent alone`() {
        val tree = mapOf(
            "root" to listOf(d("psx", "psx")),
            "psx" to listOf(f("psx/a", "One.bin"), f("psx/b", "One.cue"), d("psx/sub", "more")),
            "psx/sub" to listOf(f("psx/sub/a", "Two (Track 1).bin"), f("psx/sub/b", "Two.cue")),
        )
        val r = scan(tree, mapOf("psx/sub" to 1))
        assertEquals(listOf("psx/more"), r.unreadable)
        assertEquals(listOf("One.cue"), r.games.map { it.fileName })
    }

    /** Control: a folder that reads fully on the next scan shows its single-file .bin again. */
    @Test fun `control - a cut off folder that reads fully later lists its bin`() {
        val tree = mapOf("root" to listOf(d("psx", "psx")), "psx" to listOf(f("psx/a", "Solo.bin"), f("psx/b", "Z.chd")))
        val cut = scan(tree, mapOf("psx" to 1))
        assertEquals(listOf("psx"), cut.unreadable)
        val full = scan(tree, emptyMap())
        assertTrue(full.unreadable.isEmpty())
        assertEquals(setOf("Solo.bin", "Z.chd"), full.games.map { it.fileName }.toSet())
    }

    // ================= 4. cleared sound record =================

    private fun isolated(): Context {
        val root = java.nio.file.Files.createTempDirectory("breaker3-sounds").toFile().also { roots += it }
        return object : android.content.ContextWrapper(context) {
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
    }

    private fun customWav(ctx: Context, event: String) {
        File(ctx.filesDir, "sounds").mkdirs()
        File(ctx.filesDir, "sounds/$event.wav").writeBytes(Synth.wav(Synth.render(SoundTokens().events.getValue(event))))
    }

    /**
     * BREAK: clearCustom adds the event to `cleared`, then rebuild() ends a successful build with cleared.clear(). A clear that arrives
     * while a rebuild is already running is wiped by that rebuild's success (which listed the custom file before it was deleted), so
     * the next rebuild, which fails, finds an empty record and keeps the cleared custom sound playing.
     */
    @Test fun `a clear that lands during a running rebuild is not forgotten when the next rebuild fails`() {
        val ctx = isolated()
        customWav(ctx, "select")
        val calls = AtomicInteger()
        val reached = CountDownLatch(1)
        val release = CountDownLatch(1)
        val failing = AtomicBoolean(false)
        val engine = SoundEngine(ctx, scope) { spec ->
            val n = calls.incrementAndGet()
            if (failing.get()) throw java.io.IOException("disk full")
            if (n == 2) { reached.countDown(); release.await(30, TimeUnit.SECONDS); throw java.io.IOException("disk full") }
            Synth.wav(Synth.render(spec))
        }
        engine.apply(SoundTokens())
        // move rendered, select taken from the custom file, now blocked rendering the third event.
        assertTrue(reached.await(30, TimeUnit.SECONDS))
        File(ctx.cacheDir, "synth").listFiles()?.forEach { it.delete() }
        engine.clearCustom("select")
        failing.set(true)
        release.countDown()
        assertTrue("both rebuilds ran (renders=${calls.get()})", waitUntil(30_000) { calls.get() >= 13 })
        Thread.sleep(500)
        assertFalse("the select sound you cleared still plays: ${engine.loadedEvents}", "select" in engine.loadedEvents)
    }

    /** Control: two cleared events both stop when every render fails. */
    @Test fun `control - two cleared events both stop when the rebuild renders nothing`() {
        val ctx = isolated()
        customWav(ctx, "select"); customWav(ctx, "back")
        val engine = SoundEngine(ctx, scope) { throw java.io.IOException("disk full") }
        engine.apply(SoundTokens())
        assertTrue(waitUntil(30_000) { engine.loadedEvents == setOf("select", "back") })
        engine.clearCustom("select")
        engine.clearCustom("back")
        Thread.sleep(800)
        assertEquals(emptySet<String>(), engine.loadedEvents)
    }

    /** Control: clear, then pick a new custom sound for the same event before the rebuild: the new one plays. */
    @Test fun `control - clear then set a new custom sound keeps the new one`() {
        val ctx = isolated()
        customWav(ctx, "select")
        val engine = SoundEngine(ctx, scope) { throw java.io.IOException("disk full") }
        engine.apply(SoundTokens())
        assertTrue(waitUntil(30_000) { engine.loadedEvents == setOf("select") })
        engine.clearCustom("select")
        val file = File(ctx.cacheDir, "pick.wav").also { it.writeBytes(Synth.wav(Synth.render(SoundTokens().events.getValue("select")))) }
        val r = engine.importCustom("select", Uri.fromFile(file))
        assertTrue(r.isSuccess)
        Thread.sleep(800)
        assertEquals(setOf("select"), engine.loadedEvents)
        assertTrue(engine.custom.value.containsKey("select"))
    }

    /** Control: with renders that work, a cleared event falls back to the theme's own sound and the record empties. */
    @Test fun `control - a cleared event falls back to the theme sound when rendering works`() {
        val ctx = isolated()
        customWav(ctx, "select")
        val engine = SoundEngine(ctx, scope)
        engine.apply(SoundTokens())
        assertTrue(waitUntil(30_000) { engine.loadedEvents.size == SOUND_EVENTS.size })
        engine.clearCustom("select")
        Thread.sleep(800)
        assertEquals(SOUND_EVENTS.toSet(), engine.loadedEvents)
        assertFalse(engine.custom.value.containsKey("select"))
    }
}
