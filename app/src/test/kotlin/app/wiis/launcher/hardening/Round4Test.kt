package app.wiis.launcher.hardening

import app.wiis.launcher.themeEvents
import android.content.Context
import android.graphics.Bitmap
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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
 * Tester, round 4 of the audit fixes: picture ends found by walking the file (JPEG segments and scans, PNG chunks), the
 * per-source count reset only for sources that answered, track-named files in a cut-off folder, the file limit as a
 * partial folder, and a rebuild that keeps clears made while it ran.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class Round4Test {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val scopes = ArrayList<CoroutineScope>()
    private val tempRoots = ArrayList<File>()
    private val registry = EmulatorRegistry(1, emptyList(), emptyList())

    @After fun tearDown() { scopes.forEach { it.cancel() }; tempRoots.forEach { it.deleteRecursively() } }

    private fun newScope() = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }

    private fun waitUntil(ms: Long = 10_000, c: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { if (c()) return true; Thread.sleep(20) }
        return c()
    }

    private fun encode(format: Bitmap.CompressFormat, w: Int = 16, h: Int = 16, quality: Int = 90): ByteArray {
        val rnd = java.util.Random(w * 31L + h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> for (x in 0 until w) for (y in 0 until h) b.setPixel(x, y, rnd.nextInt() or 0xFF000000.toInt()) }
        return ByteArrayOutputStream().also { bmp.compress(format, quality, it) }.toByteArray()
    }

    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    private val EOI = b(0xFF, 0xD9)

    // ---- 1. JPEG and PNG validation by walking the file ----

    @Test fun `camera style jpegs from Bitmap of many sizes and qualities are all accepted`() {
        val refused = ArrayList<String>()
        for (w in listOf(1, 2, 7, 16, 33, 64, 100, 257)) for (h in listOf(1, 5, 48, 130)) for (q in listOf(1, 30, 75, 100)) {
            val j = encode(Bitmap.CompressFormat.JPEG, w, h, q)
            if (!looksLikeImage(j)) refused += "${w}x$h q$q"
        }
        assertTrue("whole JPEGs refused: $refused", refused.isEmpty())
    }

    @Test fun `camera style jpegs with a trailer of any bytes are accepted`() {
        val j = encode(Bitmap.CompressFormat.JPEG, 80, 80)
        for (t in listOf(b(0), b(0xFF), b(0xFF, 0xD9), b(0xFF, 0xD8, 0xFF), ByteArray(300) { it.toByte() })) assertTrue(looksLikeImage(j + t))
    }

    /** The picture without its EOI, to build extra scans onto. */
    private fun jpegBody(w: Int = 40, h: Int = 40): ByteArray = encode(Bitmap.CompressFormat.JPEG, w, h).let { it.copyOf(it.size - 2) }
    private fun sos() = b(0xFF, 0xDA, 0x00, 0x08, 0x01, 0x01, 0x00, 0x00, 0x3F, 0x00)
    /** Scan data with FF00 stuffing, restart markers and fill FFs. */
    private fun scanData() = b(0x12, 0xFF, 0x00, 0x34, 0xFF, 0xD0, 0x56, 0xFF, 0x00, 0xFF, 0xD1, 0x78, 0xFF, 0xFF, 0x00, 0xFF, 0xD7, 0x9A)

    private fun assertWholeAndCutRefused(whole: ByteArray, from: Int, what: String) {
        assertTrue("$what: whole file refused", looksLikeImage(whole))
        val bad = (from until whole.size - 1).filter { looksLikeImage(whole.copyOf(it)) }
        assertTrue("$what: cut to these lengths was accepted (whole ${whole.size}): $bad", bad.isEmpty())
    }

    @Test fun `a progressive style jpeg with several scans, stuffing and restarts is whole and cuts are refused`() {
        val body = jpegBody()
        val j = body + sos() + scanData() + sos() + scanData() + sos() + scanData() + EOI
        assertWholeAndCutRefused(j, body.size, "three scans")
    }

    @Test fun `a jpeg with a DNL segment after a scan is whole and cuts are refused`() {
        val body = jpegBody()
        val j = body + scanData() + b(0xFF, 0xDC, 0x00, 0x04, 0x00, 0x28) + EOI
        assertWholeAndCutRefused(j, body.size, "DNL")
    }

    @Test fun `a jpeg with tables between scans and an EOI-looking pair inside a segment is not ended early`() {
        val body = jpegBody()
        // A comment segment that holds FF D9 inside its length.
        val comment = b(0xFF, 0xFE, 0x00, 0x08, 1, 2, 0xFF, 0xD9, 3, 4)
        val j = body + comment + sos() + scanData() + EOI
        assertWholeAndCutRefused(j, body.size, "FFD9 in a comment")
    }

    @Test fun `a jpeg cut right after the fake EOI inside a comment is refused`() {
        val body = jpegBody()
        val comment = b(0xFF, 0xFE, 0x00, 0x08, 1, 2, 0xFF, 0xD9, 3, 4)
        val cut = body + b(0xFF, 0xFE, 0x00, 0x08, 1, 2, 0xFF, 0xD9)
        assertFalse(looksLikeImage(cut))
        assertFalse(looksLikeImage(body + comment))
    }

    @Test fun `a multi picture jpeg is whole, its cuts inside the main picture are refused, cuts inside the second are fine`() {
        val main = encode(Bitmap.CompressFormat.JPEG, 70, 70)
        val second = encode(Bitmap.CompressFormat.JPEG, 30, 30)
        val mpfPayload = "MPF\u0000".toByteArray(Charsets.ISO_8859_1) + ByteArray(40) { 9 }
        val len = mpfPayload.size + 2
        val app2 = b(0xFF, 0xE2, len shr 8, len and 0xFF) + mpfPayload
        val mpf = main.copyOfRange(0, 2) + app2 + main.copyOfRange(2, main.size) + second
        val mainEnd = 2 + app2.size + main.size - 2
        assertTrue(looksLikeImage(mpf))
        val badMain = (3 until mainEnd).filter { looksLikeImage(mpf.copyOf(it)) }
        assertTrue("cut inside the main picture accepted at $badMain", badMain.isEmpty())
        for (cut in mainEnd until mpf.size) assertTrue("cut inside the second picture at $cut is a whole main picture", looksLikeImage(mpf.copyOf(cut)))
    }

    @Test fun `a jpeg whose segment length runs past the file or is under 2 is refused`() {
        val body = jpegBody()
        assertFalse(looksLikeImage(body + b(0xFF, 0xFE, 0xFF, 0xFF, 1, 2) + EOI))
        assertFalse(looksLikeImage(body + b(0xFF, 0xFE, 0x00, 0x01) + EOI))
        assertTrue(looksLikeImage(body + EOI + b(0xFF, 0xFE, 0x00, 0x01))) // a trailer after the EOI is fine
    }

    @Test fun `a jpeg cut at a stuffed FF or a restart marker is refused`() {
        val body = jpegBody()
        for (cut in listOf(b(0x12, 0xFF), b(0x12, 0xFF, 0x00), b(0x12, 0xFF, 0xD0), b(0xFF))) assertFalse("cut tail ${cut.toList()}", looksLikeImage(body + cut))
    }

    private fun png(w: Int = 40, h: Int = 40) = encode(Bitmap.CompressFormat.PNG, w, h)
    private fun chunk(type: String, data: ByteArray): ByteArray =
        b(data.size ushr 24, data.size ushr 16 and 0xFF, data.size ushr 8 and 0xFF, data.size and 0xFF) + type.toByteArray() + data + b(1, 2, 3, 4)

    @Test fun `a png with an IEND inside a text chunk is not ended there, and cuts after it are refused`() {
        val p = png()
        val fake = chunk("tEXt", "k\u0000".toByteArray() + b(0, 0, 0, 0) + "IEND".toByteArray() + b(0xAE, 0x42, 0x60, 0x82))
        val whole = p.copyOfRange(0, 33) + fake + p.copyOfRange(33, p.size)
        assertTrue(looksLikeImage(whole))
        val fakeEnd = 33 + fake.size
        val bad = (fakeEnd - 4 until whole.size - 12).filter { looksLikeImage(whole.copyOf(it)) || looksLikeImage(whole.copyOf(it) + "\n".toByteArray()) }
        assertTrue("cut png accepted at lengths $bad (whole ${whole.size}, text chunk ends at $fakeEnd)", bad.isEmpty())
    }

    /** The fake IEND sits after all the picture data, so Android's header read cannot tell: only the walk over the chunks can. */
    @Test fun `a png with an IEND inside a text chunk after the picture data is not whole until its real IEND`() {
        val p = png()
        val fake = chunk("tEXt", "k\u0000".toByteArray() + b(0, 0, 0, 0) + "IEND".toByteArray() + b(0xAE, 0x42, 0x60, 0x82))
        val beforeIend = p.copyOf(p.size - 12)
        val whole = beforeIend + fake + p.copyOfRange(p.size - 12, p.size)
        assertTrue(looksLikeImage(whole))
        // The text chunk's data ends in a whole IEND chunk; the file stops there (padded with a newline): the real IEND never came.
        val cutInData = beforeIend + fake.copyOf(fake.size - 4) + "\n".toByteArray()
        assertFalse("cut inside the text chunk, ending in a fake IEND, was accepted", looksLikeImage(cutInData))
        assertFalse(looksLikeImage(beforeIend + fake))
        assertFalse(looksLikeImage(beforeIend + fake + "\n".toByteArray()))
    }

    @Test fun `a png whose chunk length runs past the file is refused even with an IEND shaped tail`() {
        val p = png()
        val bad = p.copyOfRange(0, 33) + b(0x7F, 0xFF, 0xFF, 0xFF) + "tEXt".toByteArray() + p.copyOfRange(p.size - 12, p.size)
        assertFalse(looksLikeImage(bad))
    }

    @Test fun `a png with whitespace or zero bytes after IEND is accepted and anything else is refused`() {
        val p = png()
        assertTrue(looksLikeImage(p + b(0, 0, 0x0A, 0x0D, 0x20, 0x09)))
        for (t in listOf(b(0x41), b(0x0A, 0x41), b(0xFF), b(0, 0, 1))) assertFalse(looksLikeImage(p + t))
    }

    @Test fun `a png is refused at every cut`() {
        val p = png(30, 30)
        val bad = (8 until p.size - 1).filter { looksLikeImage(p.copyOf(it)) }
        assertTrue("cut png accepted at $bad", bad.isEmpty())
    }

    // ---- 2. the per-source count resets only for sources that answered ----

    private fun game(n: Int) = Game("content://x/tree/r/document/nes%2F$n", "x", "nes/$n", "Game $n", "Game $n.nes", "nes", 1)
    private fun n(g: Game) = g.fileName.removePrefix("Game ").substringBefore('.').toInt()
    private fun provider(id: String, answer: (Game) -> ByteArray?) = object : ArtProvider {
        override val id = id
        override val label = id
        override suspend fun find(game: Game, system: app.wiis.emulator.SystemDef?) = answer(game)
    }

    /** A source that is not asked (an earlier one hit) says nothing, so its failures stay counted across the stretch where it was skipped. */
    @Test fun `a source that was not asked during a run of hits keeps its failure count`() {
        File(context.filesDir, "art").deleteRecursively()
        val repo = ArtRepository(context, registry, newScope())
        val bad = AtomicInteger()
        val pic = encode(Bitmap.CompressFormat.PNG)
        repo.providers = listOf(
            provider("first") { g -> if (n(g) in 6..29) pic else null },
            provider("bad") { bad.incrementAndGet(); throw java.io.IOException("HTTP 500") },
        )
        val games = List(60) { game(it) }
        repo.prefetch(games)
        assertTrue(waitUntil { !repo.status.value.running && repo.status.value.checked > 0 })
        Thread.sleep(300)
        assertTrue("the failing source was asked ${bad.get()} times; 6 before the hits, then given up near 8 (not 6 + 8 after a reset)", bad.get() in 8..12)
    }

    @Test fun `a source that answers none between its errors resets its count and is not given up on`() {
        File(context.filesDir, "art").deleteRecursively()
        val repo = ArtRepository(context, registry, newScope())
        val calls = AtomicInteger()
        repo.providers = listOf(provider("flaky") { _ -> if (calls.incrementAndGet() % 3 == 0) null else throw java.io.IOException("x") }, provider("ok") { null })
        val games = List(60) { game(it) }
        repo.prefetch(games)
        assertTrue(waitUntil { !repo.status.value.running && repo.status.value.checked > 0 })
        assertEquals("answering none now and then is not a run of failures", 60, calls.get())
    }

    // ---- 3 and 4. track-named files in a cut-off folder; the file limit ----

    private fun scan(die: Map<String, Int>, psx: List<Round3Test.Doc>, maxFiles: Int = 50_000): app.wiis.emulator.ScanResult {
        Round3Test.Dying3.tree = mapOf("root" to listOf(Round3Test.Doc("psx", "psx", true)), "psx" to psx)
        Round3Test.Dying3.dieAfter = die
        Robolectric.buildContentProvider(Round3Test.Dying3::class.java).create("round4.docs")
        val reg = EmulatorRegistry.parse(File("../emulator/src/main/assets/emulators.json").readText())
        return RomScanner(context.contentResolver, SystemDetector(reg), maxFiles = maxFiles).scan(DocumentsContract.buildTreeDocumentUri("round4.docs", "root"))
    }

    private fun docs(vararg names: String) = names.mapIndexed { i, n -> Round3Test.Doc("psx/$i", n) }

    @Test fun `in a cut off folder single file bin and img games stay and track named files go`() {
        val names = arrayOf("Crash.bin", "Wipeout.bin", "Disc (Track 1).bin", "Track02.bin", "Disc (Track_3).img", "Game (track-4).bin", "TRACK 05.bin", "Tracks of Fury.bin", "Last.cue")
        val r = scan(mapOf("psx" to 8), docs(*names))
        val got = r.games.map { it.fileName }.toSet()
        assertEquals(setOf("Crash.bin", "Wipeout.bin", "Tracks of Fury.bin"), got)
        assertEquals(listOf("psx"), r.unreadable)
    }

    @Test fun `a folder read in full lists single file games and a track named file without a sheet`() {
        val r = scan(emptyMap(), docs("Crash.bin", "Track02.bin"))
        assertEquals(setOf("Crash.bin", "Track02.bin"), r.games.map { it.fileName }.toSet())
    }

    @Test fun `hitting the file limit counts as a cut off folder and is reported as truncated`() {
        // root psx dir is 1 file; then Track 1, Single, and the limit comes before Z.cue
        val r = scan(emptyMap(), docs("Disc (Track 1).bin", "Single.bin", "Z.cue", "Y.cue"), maxFiles = 3)
        assertTrue(r.truncated)
        assertEquals(listOf("Single.bin"), r.games.map { it.fileName })
    }

    @Test fun `under the file limit nothing is hidden`() {
        val r = scan(emptyMap(), docs("Disc (Track 1).bin", "Single.bin", "Z.cue"), maxFiles = 10)
        assertFalse(r.truncated)
        // Read in full, the sheet collapses the tracks (and the single bin beside it): only the cue is a game.
        assertEquals(listOf("Z.cue"), r.games.map { it.fileName })
    }

    // ---- 5. a rebuild keeps clears made while it ran ----

    private fun isolated(): Context {
        val root = java.nio.file.Files.createTempDirectory("tester4-sounds").toFile().also { tempRoots += it }
        return object : android.content.ContextWrapper(context) {
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
    }

    @Test fun `a clear made while a rebuild runs is still in force after it and after a failed rebuild`() {
        val ctx = isolated()
        File(ctx.filesDir, "sounds").apply { mkdirs() }.let { File(it, "select.wav").writeBytes(Synth.wav(Synth.render(SoundTokens().events.getValue("select")))) }
        val mode = AtomicInteger(0) // 0 renders, 1 waits for the latch then fails, 2 fails
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val engine = SoundEngine(ctx, newScope()) { spec ->
            when (mode.get()) {
                0 -> Synth.wav(Synth.render(spec))
                1 -> { entered.countDown(); release.await(10, TimeUnit.SECONDS); throw java.io.IOException("disk full") }
                else -> throw java.io.IOException("disk full")
            }
        }
        val tokens = SoundTokens(events = SoundTokens().events.filterKeys { it == "select" || it == "back" })
        engine.apply(tokens)
        assertTrue("both loaded: ${engine.themeEvents}", waitUntil { engine.themeEvents == setOf("select", "back") })
        File(ctx.cacheDir, "synth").listFiles()?.forEach { it.delete() }
        mode.set(1)
        engine.apply(tokens.copy(volume = 0.5f))
        assertTrue("the rebuild reached the theme sound", entered.await(10, TimeUnit.SECONDS))
        // The running rebuild already loaded the custom select; now it is cleared.
        engine.clearCustom("select")
        mode.set(2)
        release.countDown()
        Thread.sleep(1500)
        assertEquals("the cleared sound must stay silent; both rebuilds rendered nothing for the theme's sounds, so nothing plays", emptySet<String>(), engine.themeEvents)
    }
}
