package app.wiis.launcher.breaker

import app.wiis.launcher.themeEvents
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
import app.wiis.designsystem.SoundTokens
import app.wiis.designsystem.Synth
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.RomScanner
import app.wiis.emulator.ScanResult
import app.wiis.emulator.SystemDetector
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
 * Breaker, round 4 of the audit fixes: the JPEG and PNG walkers, the per-source count, track-named files in a cut-off folder and the
 * rebuild's snapshot of clears. Tests named "control" hold today and pin behaviour the attacks found intact.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BreakerRound4Test {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var scope: CoroutineScope
    private val roots = ArrayList<File>()

    @Before fun setUp() { scope = CoroutineScope(SupervisorJob() + Dispatchers.Default) }

    @After fun tearDown() {
        scope.cancel()
        roots.forEach { it.deleteRecursively() }
    }

    private fun waitUntil(ms: Long = 30_000, condition: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { if (condition()) return true; Thread.sleep(20) }
        return condition()
    }

    // ================= picture builders =================

    private fun encode(format: Bitmap.CompressFormat, w: Int = 40, h: Int = 40, quality: Int = 90, seed: Long = 3): ByteArray {
        val rnd = java.util.Random(seed)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { for (x in 0 until w) for (y in 0 until h) setPixel(x, y, rnd.nextInt() or 0xFF000000.toInt()) }
        return ByteArrayOutputStream().also { bmp.compress(format, quality, it) }.toByteArray()
    }

    /** A progressive JPEG (10 SOS scans, DHT between them) made by the JDK's encoder, 96x64, the way mozjpeg's -progressive lays a file out. */
    private fun progressiveJpeg(): ByteArray = java.util.Base64.getDecoder().decode(PROGRESSIVE_B64)

    private fun u8(v: Int) = v.toByte()
    private fun seg(marker: Int, payload: ByteArray): ByteArray {
        val len = payload.size + 2
        return byteArrayOf(u8(0xFF), u8(marker), u8(len shr 8), u8(len)) + payload
    }

    /** Offsets of the markers of a JPEG's header (up to and including SOS), as (marker, offset) pairs, and the offset where the scan data starts. */
    private fun headerOf(b: ByteArray): Pair<List<Pair<Int, Int>>, Int> {
        val found = ArrayList<Pair<Int, Int>>()
        var pos = 2
        while (true) {
            check(b[pos] == u8(0xFF))
            val m = b[pos + 1].toInt() and 0xFF
            found += m to pos
            val len = ((b[pos + 2].toInt() and 0xFF) shl 8) or (b[pos + 3].toInt() and 0xFF)
            pos += 2 + len
            if (m == 0xDA) return found to pos
        }
    }

    private fun bounds(bytes: ByteArray): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        return o.outWidth to o.outHeight
    }

    private fun cutsAccepted(whole: ByteArray, from: Int = 4, step: Int = 1): List<Int> = (from until whole.size).step(step).filter { looksLikeImage(whole.copyOf(it)) }

    // ================= 1. the JPEG and PNG walkers =================

    /** Control: a progressive JPEG (many SOS scans, DHT between them) is accepted whole and refused cut anywhere. */
    @Test fun `control - a progressive jpeg is accepted whole and refused cut anywhere`() {
        val whole = progressiveJpeg()
        assertTrue("whole progressive file", looksLikeImage(whole))
        assertEquals(emptyList<Int>(), cutsAccepted(whole))
        assertEquals(emptyList<Int>(), (4 until whole.size step 53).filter { looksLikeImage(whole.copyOf(it) + ByteArray(7)) })
    }

    /** Control: restart markers (DRI + FF D0..D7 in the scan), stuffed FF 00, FF fill before the end and APP/COM after the scan. */
    @Test fun `control - restart markers, fill bytes and segments after the scan are accepted, and cuts refused`() {
        val base = encode(Bitmap.CompressFormat.JPEG, 160, 120, 90)
        val (hdr, scanStart) = headerOf(base)
        val sos = hdr.last().second
        val eoi = base.size - 2
        assertTrue(base[eoi] == u8(0xFF) && base[eoi + 1] == u8(0xD9))
        val scan = base.copyOfRange(scanStart, eoi)
        // Restart markers every 40 bytes where the byte before is not an FF (so no FF 00 is split).
        val withRst = ByteArrayOutputStream()
        var n = 0
        for (i in scan.indices) {
            withRst.write(scan[i].toInt())
            if (i % 40 == 39 && scan[i] != u8(0xFF) && (i + 1 >= scan.size || scan[i + 1] != u8(0))) { withRst.write(0xFF); withRst.write(0xD0 + (n++ % 8)) }
        }
        val dri = seg(0xDD, byteArrayOf(0, 40))
        val file = base.copyOf(sos) + dri + base.copyOfRange(sos, scanStart) + withRst.toByteArray() +
            byteArrayOf(u8(0xFF), u8(0xFF), u8(0xFF)) + seg(0xE1, ByteArray(300) { 7 }) + seg(0xFE, "comment".toByteArray()) + byteArrayOf(u8(0xFF), u8(0xFF), u8(0xD9))
        assertTrue("an RST-bearing scan was built", n > 3)
        assertEquals("Android reads the size", 160 to 120, bounds(file))
        assertTrue("whole file with RST markers, fill bytes and trailing APP/COM", looksLikeImage(file))
        assertEquals(emptyList<Int>(), cutsAccepted(file))
    }

    /** Control: huge APP segments (a 65533 byte ICC chunk, Photoshop APP13) in front are skipped by length. */
    @Test fun `control - maximum length APP segments in front are skipped by their lengths`() {
        val base = encode(Bitmap.CompressFormat.JPEG, 90, 70, 90)
        val icc = seg(0xE2, ByteArray(65533) { if (it % 5 == 0) 0xFF.toByte() else if (it % 5 == 1) 0xD9.toByte() else 3 })
        val ps = seg(0xED, "Photoshop 3.0\u0000".toByteArray(Charsets.ISO_8859_1) + ByteArray(5000) { 0xFF.toByte() })
        val file = base.copyOf(2) + icc + icc + ps + base.copyOfRange(2, base.size)
        assertTrue(looksLikeImage(file))
        assertEquals(emptyList<Int>(), cutsAccepted(file, from = 4, step = 211))
    }

    /** Control: every size of Android-encoded JPEG and PNG is accepted whole and refused cut. */
    @Test fun `control - small odd sized android pictures are accepted whole and refused cut`() {
        for ((w, h) in listOf(1 to 1, 3 to 7, 17 to 1, 255 to 3, 64 to 64)) {
            for (q in listOf(1, 50, 100)) {
                val j = encode(Bitmap.CompressFormat.JPEG, w, h, q)
                assertTrue("jpeg ${w}x$h q$q", looksLikeImage(j))
                assertEquals("jpeg ${w}x$h q$q", emptyList<Int>(), cutsAccepted(j))
            }
            val p = encode(Bitmap.CompressFormat.PNG, w, h)
            assertTrue("png ${w}x$h", looksLikeImage(p))
            assertEquals("png ${w}x$h", emptyList<Int>(), cutsAccepted(p, from = 8))
        }
    }

    /**
     * BREAK (low): a stray zero byte between two header segments. libjpeg skips extraneous bytes before a marker (Android decodes the
     * file), the walker wants a marker at the exact next byte and refuses a whole, decodable picture.
     */
    @Test fun `a jpeg with padding between header segments that Android decodes is not refused`() {
        val base = encode(Bitmap.CompressFormat.JPEG, 64, 48, 90)
        val (hdr, _) = headerOf(base)
        val second = hdr[1].second
        val file = base.copyOf(second) + byteArrayOf(0, 0) + base.copyOfRange(second, base.size)
        val decoded = BitmapFactory.decodeByteArray(file, 0, file.size)
        assertTrue("Android decodes the padded file (${bounds(file)})", decoded != null && decoded.width == 64)
        assertTrue("the walker refused a picture Android decodes", looksLikeImage(file))
    }

    /**
     * BREAK (low): inside the scan data FF D8 is treated like a restart marker, so a download cut off mid scan and then followed by a whole
     * second copy of the file (a resumed download that restarted at byte 0) walks on through the second file and is accepted.
     */
    @Test fun `a jpeg cut off in its scan and followed by a whole second copy is refused`() {
        val whole = encode(Bitmap.CompressFormat.JPEG, 200, 200, 95)
        val doubled = whole.copyOf(whole.size * 6 / 10) + whole
        assertFalse("cut file + full copy accepted as one picture", looksLikeImage(doubled))
    }

    /**
     * BREAK (low): the PNG branch ORs the old suffix test with the walker, so the walker's protection is bypassed by a file that ends in
     * "IEND AE426082" wherever that came from: here a PNG cut right after the embedded PNG preview that some editors keep in a private chunk.
     */
    @Test fun `a png cut off exactly at the end of an embedded preview png is refused`() {
        val inner = encode(Bitmap.CompressFormat.PNG, 8, 8, seed = 9)
        val outer = encode(Bitmap.CompressFormat.PNG, 120, 120)
        val chunk = byteArrayOf(u8(inner.size ushr 24), u8(inner.size ushr 16), u8(inner.size ushr 8), u8(inner.size)) + "prVw".toByteArray() + inner
        // The preview sits between the pixel data and the real IEND, where such editors put it; the cut is right after it.
        val cut = outer.copyOf(outer.size - 12) + chunk
        assertEquals("Android still reads the size from the header", 120 to 120, bounds(cut))
        assertFalse("a PNG with no pixel data (cut at an embedded IEND) was accepted", looksLikeImage(cut))
    }

    /** Control: hostile structure never throws and never loops: lengths past the end, 0/1 length, FF fill, FF 00 at the end, bare markers. */
    @Test fun `control - hostile structures never throw out of looksLikeImage`() {
        val jpegHead = byteArrayOf(u8(0xFF), u8(0xD8), u8(0xFF))
        val cases = ArrayList<ByteArray>()
        for (len in listOf(0, 1, 2, 3, 0xFFFF, 0x7FFF)) cases += jpegHead + byteArrayOf(u8(0xE0), u8(len shr 8), u8(len))
        for (len in listOf(0, 1, 2, 0xFFFF)) cases += jpegHead + byteArrayOf(u8(0xDA), u8(len shr 8), u8(len), 1, 2, 3, u8(0xFF), 0)
        cases += jpegHead
        cases += byteArrayOf(u8(0xFF), u8(0xD8), u8(0xFF), u8(0xFF))
        cases += byteArrayOf(u8(0xFF), u8(0xD8), u8(0xFF), u8(0xDA), 0, 2, u8(0xFF))
        cases += byteArrayOf(u8(0xFF), u8(0xD8), u8(0xFF), u8(0xDA), 0, 2, u8(0xFF), 0)
        cases += byteArrayOf(u8(0xFF), u8(0xD8), u8(0xFF), u8(0xDA), 0, 2, u8(0xFF), u8(0xD0))
        cases += byteArrayOf(u8(0xFF), u8(0xD8), u8(0xFF), u8(0xDA), 0, 2, u8(0xFF), u8(0xFF), u8(0xFF))
        cases += byteArrayOf(u8(0xFF), u8(0xD8), u8(0xFF), u8(0xDA), 0, 2, u8(0xFF), u8(0xFF), u8(0xD9))
        cases += byteArrayOf(u8(0xFF), u8(0xD8), u8(0xFF), u8(0xD9))
        val png = byteArrayOf(u8(0x89), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        for (len in listOf(0L, 1L, 0x7FFFFFFFL, 0xFFFFFFFFL, 0x80000000L)) {
            cases += png + byteArrayOf(u8((len ushr 24).toInt()), u8((len ushr 16).toInt()), u8((len ushr 8).toInt()), u8(len.toInt())) + "IHDR".toByteArray() + ByteArray(20)
        }
        cases += png
        cases += png + ByteArray(11)
        cases += png + ByteArray(12)
        for (c in cases) {
            val t = System.nanoTime()
            val r = runCatching { looksLikeImage(c) }
            assertTrue("threw ${r.exceptionOrNull()} for ${c.take(16).joinToString { "%02x".format(it) }}", r.isSuccess)
            assertTrue("took too long", System.nanoTime() - t < 2_000_000_000L)
        }
    }

    /** Control: random mutations and cuts of real files never throw (a seeded fuzz of a few thousand files). */
    @Test fun `control - mutated and cut real pictures never throw`() {
        val seeds = listOf(encode(Bitmap.CompressFormat.JPEG, 50, 40), progressiveJpeg(), encode(Bitmap.CompressFormat.PNG, 30, 20))
        val rnd = java.util.Random(11)
        var accepted = 0
        repeat(6000) {
            val src = seeds[rnd.nextInt(seeds.size)]
            val b = src.copyOf(if (rnd.nextInt(4) == 0) rnd.nextInt(src.size + 1) else src.size)
            repeat(1 + rnd.nextInt(4)) { if (b.isNotEmpty()) b[rnd.nextInt(b.size)] = (if (rnd.nextBoolean()) 0xFF else rnd.nextInt(256)).toByte() }
            val r = runCatching { looksLikeImage(b) }
            assertTrue("threw ${r.exceptionOrNull()}", r.isSuccess)
            if (r.getOrNull() == true) accepted++
        }
        assertTrue("some mutants still pass (the fuzz is not trivially refusing everything): $accepted", accepted > 0)
    }

    /** Control: 48 MB of hostile shapes are walked in linear time (each under a few seconds), with no overflow or stack problem. */
    @Test fun `control - big hostile files are walked in linear time`() {
        val mb = 48 * 1024 * 1024
        val ff = ByteArray(mb) { u8(0xFF) }
        val pair = ByteArray(mb) { if (it % 2 == 0) u8(0xFF) else 0 }
        val head = byteArrayOf(u8(0xFF), u8(0xD8), u8(0xFF), u8(0xDA), 0, 2)
        val scanFf00 = head + pair
        val scanFill = head + ff
        val tiny = ByteArray(mb)
        run { tiny[0] = u8(0xFF); tiny[1] = u8(0xD8); var p = 2; while (p + 4 <= mb) { tiny[p] = u8(0xFF); tiny[p + 1] = u8(0xFE); tiny[p + 2] = 0; tiny[p + 3] = 2; p += 4 } }
        val png = ByteArray(mb)
        run { byteArrayOf(u8(0x89), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A).copyInto(png); var p = 8; while (p + 12 <= mb) { "tEXt".toByteArray().copyInto(png, p + 4); p += 12 } }
        for ((name, data) in listOf("FF fill" to ff, "FF 00 pairs in a scan" to scanFf00, "FF fill in a scan" to scanFill, "length-2 segments" to tiny, "empty PNG chunks" to png)) {
            val t = System.nanoTime()
            val r = runCatching { looksLikeImage(data) }
            val ms = (System.nanoTime() - t) / 1_000_000
            assertTrue("$name threw ${r.exceptionOrNull()}", r.isSuccess)
            assertTrue("$name took $ms ms", ms < 5_000)
        }
    }

    // ================= 2. the per-source count =================

    private val registry = EmulatorRegistry(1, emptyList(), emptyList())
    private fun game(n: Int) = Game("content://x/tree/r/document/nes%2F$n", "x", "nes/$n", "Game $n", "Game $n.nes", "nes", 1)
    private fun provider(id: String, answer: (Game) -> ByteArray?) = object : app.wiis.emulator.art.ArtProvider {
        override val id = id
        override val label = id
        override suspend fun find(game: Game, system: app.wiis.emulator.SystemDef?) = answer(game)
    }

    /** Control: with slow failures in flight three at a time, a source that always errors is asked at most 8 + 2 times (the count is under one lock). */
    @Test fun `control - a slow always failing source is asked no more than the limit plus the lookups already in flight`() {
        File(context.filesDir, "art").deleteRecursively()
        val repo = app.wiis.emulator.art.ArtRepository(context, registry, scope)
        val asked = AtomicInteger()
        repo.providers = listOf(
            provider("a") { null },
            provider("b") { asked.incrementAndGet(); Thread.sleep(15); throw java.io.IOException("HTTP 429") },
        )
        repo.prefetch(List(120) { game(it) }, false)
        assertTrue("the pass ended", waitUntil { !repo.status.value.running && repo.status.value.checked > 0 })
        assertTrue("asked ${asked.get()} times", asked.get() <= 10)
    }

    /** Control: prefetch, forced prefetch, clearMisses and clearAll from several threads at once never hang, throw or leave the pass running. */
    @Test fun `control - parallel passes, forced passes and clears do not deadlock`() {
        File(context.filesDir, "art").deleteRecursively()
        val repo = app.wiis.emulator.art.ArtRepository(context, registry, scope)
        val png = encode(Bitmap.CompressFormat.PNG, 6, 6)
        val n = AtomicInteger()
        repo.providers = listOf(
            provider("a") { g -> when ((g.title.removePrefix("Game ").toInt() + n.incrementAndGet()) % 5) { 0 -> png; 1 -> null; 2 -> throw java.io.IOException("HTTP 500"); 3 -> "<html>sign in</html>".toByteArray(); else -> ByteArray(0) } },
            provider("b") { g -> if (g.title.removePrefix("Game ").toInt() % 3 == 0) throw java.io.IOException("HTTP 429") else null },
        )
        val library = List(90) { game(it) }
        val uncaught = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        val threads = List(4) { t ->
            Thread {
                try {
                    repeat(60) { i ->
                        when ((i + t) % 4) {
                            0 -> repo.prefetch(library, false)
                            1 -> repo.prefetch(library, true)
                            2 -> repo.clearMisses()
                            else -> if (i % 7 == 0) repo.clearAll() else repo.prefetch(library.shuffled(java.util.Random(i.toLong())), i % 2 == 0)
                        }
                        Thread.sleep(3)
                    }
                } catch (e: Throwable) { uncaught += e }
            }.also { it.start() }
        }
        threads.forEach { it.join(60_000) }
        assertTrue("a caller was stuck", threads.none { it.isAlive })
        assertEquals(emptyList<Throwable>(), uncaught.toList())
        repo.prefetch(library, true)
        assertTrue("the last pass ended", waitUntil { !repo.status.value.running })
    }

    // ================= 3. track-named files in a cut-off folder =================

    class Flaky4 : ContentProvider() {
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

    private fun scan(tree: Map<String, List<Triple<String, String, Boolean>>>, limits: Map<String, Int> = emptyMap(), maxFiles: Int = 50_000): ScanResult {
        Robolectric.buildContentProvider(Flaky4::class.java).create("breaker.docs4")
        Flaky4.limits = limits
        Flaky4.tree = tree
        val uri = DocumentsContract.buildTreeDocumentUri("breaker.docs4", "root")
        val reg = EmulatorRegistry.parse(File("../emulator/src/main/assets/emulators.json").readText())
        return RomScanner(context.contentResolver, SystemDetector(reg), maxFiles = maxFiles).scan(uri)
    }

    private fun f(id: String, name: String) = Triple(id, name, false)
    private fun d(id: String, name: String) = Triple(id, name, true)

    private fun cutPsx(vararg names: String): Set<String> {
        val rows = names.mapIndexed { i, n -> f("psx/$i", n) } + f("psx/z", "Zzz.chd") + f("psx/y", "Yyy.chd")
        val r = scan(mapOf("root" to listOf(d("psx", "psx")), "psx" to rows), mapOf("psx" to names.size + 1))
        assertEquals(listOf("psx"), r.unreadable)
        return r.games.map { it.fileName }.toSet()
    }

    /**
     * BREAK (low): the track pattern is not anchored to a word or a name shape, so a real single-file game with "track" and a number in its
     * title ("Racetrack 2", "Soundtrack 2") is taken for a track and vanishes from a cut-off folder, and from the library when that scan is kept.
     */
    @Test fun `a bin or img game whose title only contains track and a number is still a game in a cut off folder`() {
        val kept = cutPsx("Racetrack 2.bin", "Dirt Track 3 (USA).bin", "Soundtrack 2.bin")
        assertEquals(setOf("Racetrack 2.bin", "Dirt Track 3 (USA).bin", "Soundtrack 2.bin"), kept.filter { it.endsWith(".bin") || it.endsWith(".img") }.toSet())
    }

    /** Control: names that look like a track but have no number are real games in a cut folder (Track & Field, Soundtrack, Trackmania). */
    @Test fun `control - track named games without a number stay listed`() {
        val kept = cutPsx("Track & Field.bin", "Soundtrack.bin", "Trackmania.bin", "TRACK AND FIELD 2000.BIN")
        assertEquals(setOf("Track & Field.bin", "Soundtrack.bin", "Trackmania.bin", "TRACK AND FIELD 2000.BIN"), kept.filter { it.lowercase().endsWith(".bin") }.toSet())
    }

    /** Control: the usual spellings of a track file are hidden, whatever the case; a Turkish default locale changes nothing. */
    @Test fun `control - track files are hidden in any case and in a Turkish locale`() {
        val old = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale("tr", "TR"))
            val kept = cutPsx("Disc (Track 1).bin", "Disc (TRACK 02).BIN", "DISC (track_3).BIN", "Track-04.bin", "Disc (Track 10).BIN")
            assertEquals(emptySet<String>(), kept.filter { it.lowercase(java.util.Locale.ROOT).endsWith(".bin") }.toSet())
            assertEquals(setOf("Zzz.chd"), kept)
        } finally {
            java.util.Locale.setDefault(old)
        }
    }

    /**
     * BREAK (low): track files named in another language ("Pista 01", "Spur 02", "Piste 3", "Трек 1", "トラック1") are not recognised, so a
     * cut-off folder lists every one of them as a game of its own, the very thing the hiding was added to stop.
     */
    @Test fun `track files named in other languages are hidden in a cut off folder`() {
        val kept = cutPsx("Disco (Pista 01).bin", "Disc (Spur 02).bin", "Disque (Piste 3).bin", "Диск (Трек 1).bin", "ディスク (トラック1).bin")
        assertEquals(emptySet<String>(), kept.filter { it.endsWith(".bin") }.toSet())
    }

    /** Control: a folder cut by the file limit hides its track files but keeps every other game it read; the library is not marked unreadable. */
    @Test fun `control - a file limit cut hides only track files and sets no unreadable folders`() {
        val tree = mapOf(
            "root" to listOf(d("psx", "psx")),
            "psx" to listOf(f("psx/a", "Disc (Track 1).bin"), f("psx/b", "Solo.bin"), f("psx/c", "Game.chd"), f("psx/d", "Disc.cue")),
        )
        val r = scan(tree, maxFiles = 4)
        assertTrue(r.truncated)
        assertTrue(r.unreadable.isEmpty())
        assertEquals(setOf("Solo.bin", "Game.chd"), r.games.map { it.fileName }.toSet())
    }

    // ================= 5. the rebuild's snapshot of clears =================

    private fun isolated(): Context {
        val root = java.nio.file.Files.createTempDirectory("breaker4-sounds").toFile().also { roots += it }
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
     * BREAK: clear (before the rebuild starts), import, then clear again while that one rebuild runs. The rebuild's snapshot already
     * holds the event, so the second clear is not "new" to it: it lists the imported file, keeps the event, and wipes the clear. The
     * next rebuild (disk full, every render fails) then keeps the old pool and the cleared sound plays on.
     */
    @Test fun `clear, import and clear again during one rebuild leaves the sound cleared when the next rebuild fails`() {
        val ctx = isolated()
        customWav(ctx, "select")
        val spec = SoundTokens().events.getValue("select")
        val tokens = SoundTokens(events = mapOf("move" to spec, "back" to spec))
        val failing = AtomicBoolean(false)
        val calls = AtomicInteger()
        val at1 = CountDownLatch(1); val go1 = CountDownLatch(1)
        val at2 = CountDownLatch(1); val go2 = CountDownLatch(1)
        val engine = SoundEngine(ctx, scope) { s ->
            if (!failing.get()) return@SoundEngine Synth.wav(Synth.render(s))
            when (calls.incrementAndGet()) {
                1 -> { at1.countDown(); go1.await(30, TimeUnit.SECONDS) }
                2 -> { at2.countDown(); go2.await(30, TimeUnit.SECONDS) }
            }
            throw java.io.IOException("disk full")
        }
        engine.apply(tokens)
        assertTrue("first build loaded", waitUntil { engine.themeEvents == setOf("move", "select", "back") })
        File(ctx.cacheDir, "synth").listFiles()?.forEach { it.delete() }
        failing.set(true)
        engine.clearCustom("select")                       // clear 1: the rebuild this starts takes a snapshot with select in it
        assertTrue("rebuild 1 is running (in move's render, before select)", at1.await(30, TimeUnit.SECONDS))
        val pick = File(ctx.cacheDir, "pick.wav").also { it.writeBytes(Synth.wav(Synth.render(spec))) }
        assertTrue(engine.importCustom("select", Uri.fromFile(pick)).isSuccess)   // import: rebuild 1 will list the new file
        go1.countDown()
        assertTrue("rebuild 1 is past select, in back's render", at2.await(30, TimeUnit.SECONDS))
        engine.clearCustom("select")                       // clear 2, after the snapshot was taken
        go2.countDown()
        Thread.sleep(2000)
        assertFalse("select was cleared twice, yet it is still loaded: ${engine.themeEvents}", "select" in engine.loadedEvents)
    }

    /** Control: the same sequence with renders that work ends with the theme's sound, not the cleared custom one. */
    @Test fun `control - clear, import and clear again with working renders falls back to the theme sound`() {
        val ctx = isolated()
        customWav(ctx, "select")
        val engine = SoundEngine(ctx, scope)
        engine.apply(SoundTokens())
        assertTrue(waitUntil { engine.loadedEvents.size == app.wiis.designsystem.SOUND_EVENTS.size })
        engine.clearCustom("select")
        val pick = File(ctx.cacheDir, "pick.wav").also { it.writeBytes(Synth.wav(Synth.render(SoundTokens().events.getValue("select")))) }
        assertTrue(engine.importCustom("select", Uri.fromFile(pick)).isSuccess)
        engine.clearCustom("select")
        Thread.sleep(1500)
        assertFalse(engine.custom.value.containsKey("select"))
        assertEquals(app.wiis.designsystem.SOUND_EVENTS.size, engine.loadedEvents.size)
    }

    private companion object {
        const val PROGRESSIVE_B64 = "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"
    }
}
