package app.wiis.launcher.hardening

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
import app.wiis.designsystem.SOUND_EVENTS
import app.wiis.designsystem.SoundTokens
import app.wiis.designsystem.Synth
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.RomScanner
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Tester, round 3 of the audit fixes: each source's own give-up in the art pass (and what happens to the games it
 * skipped on the next pass), trailing bytes after a picture's end marker, track files of a folder whose cursor failed,
 * and a cleared sound when the rebuild renders nothing.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class Round3Test {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val scopes = ArrayList<CoroutineScope>()
    private val tempRoots = ArrayList<File>()
    private val registry = EmulatorRegistry(1, emptyList(), emptyList())

    @Before fun clean() { File(context.filesDir, "art").deleteRecursively() }
    @After fun tearDown() { scopes.forEach { it.cancel() }; tempRoots.forEach { it.deleteRecursively() } }

    private fun newScope() = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }

    private fun waitUntil(ms: Long = 10_000, c: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { if (c()) return true; Thread.sleep(20) }
        return c()
    }

    private fun encode(format: Bitmap.CompressFormat, w: Int = 16, h: Int = 16): ByteArray {
        val rnd = java.util.Random(w * 31L + h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> for (x in 0 until w) for (y in 0 until h) b.setPixel(x, y, rnd.nextInt() or 0xFF000000.toInt()) }
        return ByteArrayOutputStream().also { bmp.compress(format, 90, it) }.toByteArray()
    }

    // ---- 1. per-source give-up in the art pass ----

    private fun game(n: Int) = Game("content://x/tree/r/document/nes%2F$n", "x", "nes/$n", "Game $n", "Game $n.nes", "nes", 1)
    private fun provider(id: String, answer: (Game) -> ByteArray?) = object : ArtProvider {
        override val id = id
        override val label = id
        override suspend fun find(game: Game, system: app.wiis.emulator.SystemDef?) = answer(game)
    }
    private fun n(g: Game) = g.fileName.removePrefix("Game ").substringBefore('.').toInt()
    private fun finished(repo: ArtRepository) = waitUntil { !repo.status.value.running && repo.status.value.checked > 0 }

    @Test fun `a source that keeps erroring is given up on after eight in a row while another answers none`() {
        val repo = ArtRepository(context, registry, newScope())
        val bad = AtomicInteger(); val ok = AtomicInteger()
        repo.providers = listOf(provider("bad") { bad.incrementAndGet(); throw java.io.IOException("HTTP 401") }, provider("ok") { ok.incrementAndGet(); null })
        val games = List(80) { game(it) }
        repo.prefetch(games)
        assertTrue(finished(repo))
        assertTrue("the failing source was asked ${bad.get()} times; it should stop near 8 (3 lookups run at once)", bad.get() in 8..12)
        assertEquals("the working source is still asked about every game", games.size, ok.get())
    }

    @Test fun `games a given-up source was left out of that the other source has art for still get it`() {
        val repo = ArtRepository(context, registry, newScope())
        repo.providers = listOf(provider("bad") { throw java.io.IOException("HTTP 401") }, provider("ok") { g -> if (n(g) % 2 == 1) encode(Bitmap.CompressFormat.PNG) else null })
        val games = List(60) { game(it) }
        repo.prefetch(games)
        assertTrue(finished(repo))
        val late = games.filter { n(it) >= 20 && n(it) % 2 == 1 }
        assertTrue("art after the give-up point landed: ${late.count { repo.hasArt(it) }} of ${late.size}", late.all { repo.hasArt(it) })
    }

    /** The games left out were not recorded as misses, so the next pass asks again; and that pass ends too, with no pass queued on its own. */
    @Test fun `games skipped by a given-up source are asked again on the next pass, which ends`() {
        val repo = ArtRepository(context, registry, newScope())
        val bad = AtomicInteger(); val ok = AtomicInteger()
        repo.providers = listOf(provider("bad") { bad.incrementAndGet(); throw java.io.IOException("offline") }, provider("ok") { ok.incrementAndGet(); null })
        val games = List(50) { game(it) }
        repo.prefetch(games)
        assertTrue(finished(repo))
        assertEquals(50, ok.get())
        val badAfterFirst = bad.get()
        // Second pass: if the first had recorded misses, "ok" would not be asked at all (a miss waits days).
        repo.prefetch(games)
        assertTrue(waitUntil { ok.get() > 50 && !repo.status.value.running })
        Thread.sleep(300)
        assertEquals("every game was asked again, none was a miss", 100, ok.get())
        assertTrue("the failing source is given up on again in pass two (${bad.get() - badAfterFirst} asks)", bad.get() - badAfterFirst in 8..12)
        // Nothing keeps running after the pass.
        val before = ok.get() + bad.get()
        Thread.sleep(500)
        assertEquals("the pass ended; nothing asked afterwards", before, ok.get() + bad.get())
        assertFalse(repo.status.value.running)
    }

    /** A game that was asked of every source (before the give-up) and got "none" from the working one and an error from the other is not a miss either; once the failing source recovers, its art is found. */
    @Test fun `when the failing source recovers the skipped games get its art on the next pass`() {
        val repo = ArtRepository(context, registry, newScope())
        val recovered = AtomicBoolean(false)
        repo.providers = listOf(
            provider("bad") { g -> if (recovered.get()) encode(Bitmap.CompressFormat.PNG) else throw java.io.IOException("offline") },
            provider("ok") { null },
        )
        val games = List(40) { game(it) }
        repo.prefetch(games)
        assertTrue(finished(repo))
        assertTrue(games.none { repo.hasArt(it) })
        recovered.set(true)
        repo.prefetch(games)
        assertTrue("art for all 40 after recovery: ${games.count { repo.hasArt(it) }}", waitUntil { games.all { repo.hasArt(it) } })
    }

    /** Control: failures that are not one after another never give a source up. */
    @Test fun `a source that fails every other game is never given up on`() {
        val repo = ArtRepository(context, registry, newScope())
        val calls = AtomicInteger()
        repo.providers = listOf(provider("flaky") { g -> calls.incrementAndGet(); if (n(g) % 2 == 0) throw java.io.IOException("x") else null }, provider("ok") { null })
        val games = List(60) { game(it) }
        // One at a time would make "in a row" exact; three at once may put two failures side by side but never eight.
        repo.prefetch(games)
        assertTrue(finished(repo))
        assertEquals(60, calls.get())
    }

    /** Control: a source answering "none" (no error) for everything records misses, so the next pass asks nobody. */
    @Test fun `two healthy sources saying none record a miss and the next pass asks nobody`() {
        val repo = ArtRepository(context, registry, newScope())
        val calls = AtomicInteger()
        repo.providers = listOf(provider("a") { calls.incrementAndGet(); null }, provider("b") { calls.incrementAndGet(); null })
        val games = List(20) { game(it) }
        repo.prefetch(games)
        assertTrue(finished(repo))
        assertEquals(40, calls.get())
        repo.prefetch(games)
        Thread.sleep(500)
        assertEquals(40, calls.get())
    }

    /** All sources given up: the pass ends and does not ask anyone for the remaining games. */
    @Test fun `when every source has been given up the rest of the pass asks nobody`() {
        val repo = ArtRepository(context, registry, newScope())
        val calls = AtomicInteger()
        repo.providers = listOf(provider("a") { calls.incrementAndGet(); throw java.io.IOException("x") }, provider("b") { calls.incrementAndGet(); throw java.io.IOException("x") })
        repo.prefetch(List(300) { game(it) })
        assertTrue(finished(repo))
        Thread.sleep(300)
        assertTrue("asked ${calls.get()} times", calls.get() <= 2 * 16)
    }

    // ---- 2. trailing bytes after a picture's end ----

    /** A JPEG with an EXIF thumbnail (a whole JPEG inside APP1) ahead of the real picture. */
    private fun jpegWithThumbnail(): Pair<ByteArray, Int> {
        val main = encode(Bitmap.CompressFormat.JPEG, 90, 90)
        val thumb = encode(Bitmap.CompressFormat.JPEG, 12, 12)
        val payload = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1) + thumb
        val len = payload.size + 2
        val app1 = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (len shr 8).toByte(), len.toByte()) + payload
        val out = main.copyOfRange(0, 2) + app1 + main.copyOfRange(2, main.size)
        return out to (2 + app1.size)
    }

    @Test fun `a jpeg with an exif thumbnail is a whole picture`() {
        val (jpeg, _) = jpegWithThumbnail()
        assertTrue("Android decodes it", android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) != null)
        assertTrue(looksLikeImage(jpeg))
    }

    /** The thumbnail's FFD9 is the last-but-one FFD9 of the file; a download that stops anywhere after it is cut off and must be refused. */
    @Test fun `a jpeg with an exif thumbnail cut off anywhere after the thumbnail is refused`() {
        val (jpeg, thumbEnd) = jpegWithThumbnail()
        val accepted = (thumbEnd until jpeg.size - 1).filter { looksLikeImage(jpeg.copyOf(it)) }
        assertTrue("cut to these lengths (whole file ${jpeg.size}, thumbnail ends at $thumbEnd) was accepted as a picture: $accepted", accepted.isEmpty())
    }

    @Test fun `a jpeg cut off right at the end of its exif thumbnail is refused`() {
        val (jpeg, thumbEnd) = jpegWithThumbnail()
        assertFalse("cut right after the thumbnail's FFD9", looksLikeImage(jpeg.copyOf(thumbEnd)))
    }

    @Test fun `a png with junk after IEND is refused`() {
        val png = encode(Bitmap.CompressFormat.PNG)
        for (junk in listOf("JUNK", "x", "\nx", " \n\u0001", "\u0000\u0000a\u0000", "IEND", "PNG trailer")) {
            assertFalse("png + ${junk.toByteArray().toList()} was accepted", looksLikeImage(png + junk.toByteArray(Charsets.ISO_8859_1)))
        }
    }

    @Test fun `a png with only whitespace or zero bytes after IEND is accepted`() {
        val png = encode(Bitmap.CompressFormat.PNG)
        for (tail in listOf("\n", "\r\n", "  ", "\u0000\u0000\u0000", "\t\n \r\u0000")) {
            assertTrue("png + ${tail.toByteArray().toList()} was refused", looksLikeImage(png + tail.toByteArray()))
        }
    }

    @Test fun `a png cut off and then padded with whitespace is refused`() {
        val png = encode(Bitmap.CompressFormat.PNG, 60, 60)
        val bad = (8 until png.size - 12).filter { looksLikeImage(png.copyOf(it) + "\n\n".toByteArray()) }
        assertTrue("accepted at cuts $bad", bad.isEmpty())
    }

    @Test fun `a jpeg with any bytes after its end marker is accepted, and a cut one is still refused`() {
        val jpeg = encode(Bitmap.CompressFormat.JPEG, 60, 60)
        for (tail in listOf("x", "MPF\u0000\u0001", "\n")) assertTrue(looksLikeImage(jpeg + tail.toByteArray(Charsets.ISO_8859_1)))
        val bad = (3 until jpeg.size - 1).filter { looksLikeImage(jpeg.copyOf(it)) }
        assertTrue("cut jpeg accepted at $bad", bad.isEmpty())
    }

    // ---- 3. a folder whose cursor failed partway lists no track files ----

    class Doc(val id: String, val name: String, val dir: Boolean = false)

    class Dying3 : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
            val id = DocumentsContract.getDocumentId(uri)
            val after = dieAfter[id]
            val c = object : MatrixCursor(arrayOf("document_id", "_display_name", "mime_type", "_size")) {
                override fun onMove(oldPosition: Int, newPosition: Int): Boolean {
                    if (after != null && newPosition >= after) throw IllegalStateException("cursor died")
                    return super.onMove(oldPosition, newPosition)
                }
            }
            tree[id].orEmpty().forEach { c.addRow(arrayOf<Any>(it.id, it.name, if (it.dir) DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream", 10L)) }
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

    private fun scan(die: Map<String, Int>, psx: List<Doc>): app.wiis.emulator.ScanResult {
        Dying3.tree = mapOf("root" to listOf(Doc("psx", "psx", true), Doc("nes", "nes", true)), "psx" to psx, "nes" to listOf(Doc("nes/a", "Alpha.nes")))
        Dying3.dieAfter = die
        Robolectric.buildContentProvider(Dying3::class.java).create("round3.docs")
        val reg = EmulatorRegistry.parse(File("../emulator/src/main/assets/emulators.json").readText())
        return RomScanner(context.contentResolver, SystemDetector(reg)).scan(DocumentsContract.buildTreeDocumentUri("round3.docs", "root"))
    }

    private val disc = listOf(Doc("psx/1", "Disc (Track 1).bin"), Doc("psx/2", "Disc (Track 2).bin"), Doc("psx/3", "Disc.cue"), Doc("psx/4", "Other.iso"))

    @Test fun `control - a disc folder read in full lists the cue and the iso, not the tracks`() {
        val names = scan(emptyMap(), disc).games.map { it.fileName }.sorted()
        assertEquals(listOf("Alpha.nes", "Disc.cue", "Other.iso"), names)
    }

    @Test fun `a disc folder cut off before the cue lists no track files`() {
        for (cut in 1..2) {
            val r = scan(mapOf("psx" to cut), disc)
            assertEquals(listOf("psx"), r.unreadable)
            assertTrue("cut after $cut rows: ${r.games.map { it.fileName }}", r.games.none { it.fileName.endsWith(".bin") || it.fileName.endsWith(".img") })
            assertTrue("other folders are kept", "Alpha.nes" in r.games.map { it.fileName })
        }
    }

    @Test fun `a cut off folder keeps the games and sheets that were read before the failure`() {
        val r = scan(mapOf("psx" to 3), disc)
        assertEquals(listOf("Alpha.nes", "Disc.cue"), r.games.map { it.fileName }.sorted())
    }

    @Test fun `a cut off folder with an img track also lists no track files`() {
        val r = scan(mapOf("psx" to 1), listOf(Doc("psx/1", "Game.img"), Doc("psx/2", "Game.cue")))
        assertTrue(r.games.none { it.fileName.endsWith(".img") })
    }

    // ---- 4. a cleared sound when the rebuild renders nothing ----

    private fun isolated(): Context {
        val root = java.nio.file.Files.createTempDirectory("tester3-sounds").toFile().also { tempRoots += it }
        return object : android.content.ContextWrapper(context) {
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
    }

    private fun customWav(ctx: Context, event: String) {
        val dir = File(ctx.filesDir, "sounds").apply { mkdirs() }
        File(dir, "$event.wav").writeBytes(Synth.wav(Synth.render(SoundTokens().events.getValue(event))))
    }

    /** The old pool holds a custom "select" and the theme's own "back"; the cache is wiped and the renderer breaks, so nothing renders and the old pool is kept. */
    private fun engineWithCustomSelect(broken: AtomicBoolean): Pair<SoundEngine, SoundTokens> {
        val ctx = isolated()
        customWav(ctx, "select")
        val engine = SoundEngine(ctx, newScope()) { spec -> if (broken.get()) throw java.io.IOException("disk full") else Synth.wav(Synth.render(spec)) }
        val tokens = SoundTokens(events = SoundTokens().events.filterKeys { it == "select" || it == "back" })
        engine.apply(tokens)
        assertTrue("both loaded: ${engine.themeEvents}", waitUntil { engine.themeEvents == setOf("select", "back") })
        File(ctx.cacheDir, "synth").listFiles()?.forEach { it.delete() }
        broken.set(true)
        return engine to tokens
    }

    @Test fun `clearing a custom sound when nothing renders silences only that one`() {
        val broken = AtomicBoolean(false)
        val (engine, tokens) = engineWithCustomSelect(broken)
        engine.clearCustom("select")
        Thread.sleep(800)
        assertEquals("the cleared sound stopped, the other kept playing", setOf("back"), engine.themeEvents)
        // A later working rebuild brings the theme's own sound back for the cleared event.
        broken.set(false)
        engine.apply(tokens)
        assertTrue("after a working rebuild: ${engine.themeEvents}", waitUntil { engine.themeEvents == setOf("select", "back") })
    }

    @Test fun `a cleared sound stays gone through further failed rebuilds`() {
        val broken = AtomicBoolean(false)
        val (engine, tokens) = engineWithCustomSelect(broken)
        engine.clearCustom("select")
        Thread.sleep(500)
        engine.apply(tokens.copy(volume = 0.5f))
        Thread.sleep(500)
        assertEquals(setOf("back"), engine.themeEvents)
    }

    @Test fun `a sound that was not cleared is untouched by a failed rebuild`() {
        val broken = AtomicBoolean(false)
        val (engine, _) = engineWithCustomSelect(broken)
        engine.clearCustom("back") // had no custom sound: the theme's back is gone too when nothing renders, select stays
        Thread.sleep(800)
        assertTrue("select kept: ${engine.themeEvents}", "select" in engine.themeEvents)
    }
}
