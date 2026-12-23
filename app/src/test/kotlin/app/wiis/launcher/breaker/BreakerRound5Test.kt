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
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.LibrarySnapshot
import app.wiis.emulator.LibraryStore
import app.wiis.emulator.RomScanner
import app.wiis.emulator.ScanResult
import app.wiis.emulator.SystemDetector
import app.wiis.emulator.art.looksLikeImage
import app.wiis.designsystem.SoundTokens
import app.wiis.designsystem.Synth
import app.wiis.launcher.sound.SoundEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Breaker, round 5 of the audit fixes: a rescan keeps the games of a folder it could not finish (LibraryStore.keepFromIncompleteResult),
 * the JPEG/PNG walkers against real encoders, and the anchored track word. Tests named "control" hold today.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BreakerRound5Test {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    // ================= scanner + keep fixtures =================

    class Tree5 : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
            val id = DocumentsContract.getDocumentId(uri)
            if (id in dead) return null
            val limit = limits[id] ?: Int.MAX_VALUE
            val c = object : MatrixCursor(arrayOf("document_id", "_display_name", "mime_type", "_size")) {
                override fun onMove(oldPosition: Int, newPosition: Int): Boolean =
                    if (newPosition >= limit) throw IllegalStateException("provider died while listing") else super.onMove(oldPosition, newPosition)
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
            @Volatile var dead: Set<String> = emptySet()
            @Volatile var tree: Map<String, List<Triple<String, String, Boolean>>> = emptyMap()
        }
    }

    private fun f(id: String, name: String) = Triple(id, name, false)
    private fun d(id: String, name: String) = Triple(id, name, true)

    private fun scan(
        tree: Map<String, List<Triple<String, String, Boolean>>>,
        rootId: String = "root",
        limits: Map<String, Int> = emptyMap(),
        dead: Set<String> = emptySet(),
        maxFiles: Int = 50_000,
    ): ScanResult {
        Robolectric.buildContentProvider(Tree5::class.java).create("breaker.docs5")
        Tree5.limits = limits; Tree5.dead = dead; Tree5.tree = tree
        val uri = DocumentsContract.buildTreeDocumentUri("breaker.docs5", rootId)
        val reg = EmulatorRegistry.parse(File("../emulator/src/main/assets/emulators.json").readText())
        return RomScanner(context.contentResolver, SystemDetector(reg), maxFiles = maxFiles).scan(uri)
    }

    private fun game(id: String, title: String = id.substringAfterLast('/'), system: String = "gba", root: String = "root") =
        Game("content://breaker.docs5/tree/$root/document/${Uri.encode(id)}", "breaker.docs5", id, title, "$title.gba", system, 1)

    private val store = LibraryStore(File(System.getProperty("java.io.tmpdir"), "breaker5-lib.json"))
    private fun snap(vararg g: Game) = LibrarySnapshot("content://breaker.docs5/tree/root", 0, g.toList())
    private fun result(games: List<Game>, incomplete: List<String>, completeInside: List<String> = emptyList()) =
        ScanResult(games, emptyMap(), emptyList(), incompleteFolderIds = incomplete, completeInsideIncomplete = completeInside)

    // ================= 1. keepFromIncompleteResult =================

    /**
     * BREAK (medium): a folder that can't be read, inside a folder read in full, inside a folder that was cut off. The scan lists J as
     * incomplete, but the middle folder C is "complete inside incomplete", and the keep rule excludes everything under C, J included.
     * The games of J are dropped, though J is the nearest folder the scan visited around them and was never read.
     * Repeat: gba (cursor dies after its first row) > C (reads fine) > J (can't be opened); the library had gba/C/J/Old.gba.
     */
    @Test fun `an unreadable folder inside a complete folder inside a cut off folder keeps its saved games`() {
        val r = scan(
            mapOf("root" to listOf(d("gba", "gba")), "gba" to listOf(d("gba/C", "C"), f("gba/z", "Zed.gba")), "gba/C" to listOf(d("gba/C/J", "J"))),
            limits = mapOf("gba" to 1), dead = setOf("gba/C/J"),
        )
        assertTrue("J is listed incomplete: ${r.incompleteFolderIds}", "gba/C/J" in r.incompleteFolderIds)
        val kept = store.keepFromIncompleteResult(snap(game("gba/C/J/Old.gba"), game("gba/C/Other.gba")), r).games.map { it.documentId }
        assertTrue("the games of the unreadable folder J were dropped: $kept", "gba/C/J/Old.gba" in kept)
        assertFalse("a game directly in the folder read in full is not kept", "gba/C/Other.gba" in kept)
    }

    /** Control: the same shape without the cut-off outer folder keeps J's games (the complete folder is not inside an incomplete one). */
    @Test fun `control - an unreadable folder inside a complete folder keeps its saved games`() {
        val r = scan(
            mapOf("root" to listOf(d("gba", "gba")), "gba" to listOf(d("gba/C", "C")), "gba/C" to listOf(d("gba/C/J", "J"))),
            dead = setOf("gba/C/J"),
        )
        assertEquals(listOf("gba/C/J"), r.incompleteFolderIds)
        val kept = store.keepFromIncompleteResult(snap(game("gba/C/J/Old.gba"), game("gba/C/Other.gba")), r).games.map { it.documentId }
        assertEquals(listOf("gba/C/J/Old.gba"), kept)
    }

    /**
     * BREAK (low): the file limit lands exactly on a folder entry that is the last entry of every folder above it. The walk returns from
     * that folder at its first line without noting it, the folders above it end "complete", and the saved games under it are dropped
     * although the scan says truncated. Repeat: maxFiles = 3; root > gba > [A.gba, Hacks(folder)]; the library had gba/Hacks/H.gba.
     */
    @Test fun `a folder the file limit stops at as the last entry keeps its saved games`() {
        val r = scan(
            mapOf("root" to listOf(d("gba", "gba")), "gba" to listOf(f("gba/a", "A.gba"), d("gba/Hacks", "Hacks")), "gba/Hacks" to listOf(f("gba/Hacks/h", "H.gba"))),
            maxFiles = 3,
        )
        assertTrue("the scan reports a cut", r.truncated)
        val kept = store.keepFromIncompleteResult(snap(game("gba/Hacks/H.gba")), r).games.map { it.documentId }
        assertTrue("saved games of the folder the limit skipped were dropped (incomplete=${r.incompleteFolderIds}): $kept", "gba/Hacks/H.gba" in kept)
    }

    /**
     * BREAK (low): a tree whose root document id ends without a slash ("primary:", the root of a storage volume as ExternalStorageProvider
     * names it) matches "primary:/" and so nothing: a cut-off scan of such a tree keeps no game outside the folders it walked. (Android 11+
     * stops the system picker from granting a volume root, so this needs another provider or an older grant.)
     */
    @Test fun `a cut off scan of a tree whose root id is primary colon keeps the saved games of folders it never reached`() {
        val r = scan(
            mapOf(
                "primary:" to listOf(d("primary:gba", "gba"), d("primary:other", "other")),
                "primary:gba" to listOf(f("primary:gba/a", "A.gba"), f("primary:gba/b", "B.gba")),
            ),
            rootId = "primary:", maxFiles = 2,
        )
        assertTrue("the root is incomplete: ${r.incompleteFolderIds}", "primary:" in r.incompleteFolderIds)
        val kept = store.keepFromIncompleteResult(snap(game("primary:other/Old.gba")), r).games.map { it.documentId }
        assertTrue("a game in a folder the cut scan never reached was dropped: $kept", "primary:other/Old.gba" in kept)
    }

    /**
     * BREAK (medium): the kept games are appended after the scan's own list, which the scanner sorted by system then title. The library
     * is then out of order: Home's shelf for a system lists its games in list order, so the kept games sit after "Zulu". The next clean scan
     * puts them right again.
     */
    @Test fun `kept games are merged into the sorted order of the library`() {
        val scanned = listOf(game("gba/Alpha.gba", "Alpha"), game("gba/Zulu.gba", "Zulu"))
        val merged = store.keepFromIncompleteResult(snap(game("gba/Middle.gba", "Middle")), result(scanned, listOf("gba"))).games
        assertEquals(listOf("Alpha", "Middle", "Zulu"), merged.map { it.title })
    }

    /**
     * BREAK (medium, main thread): keepFromIncompleteResult runs on the main thread in HomeViewModel.rescan (after the withContext that loads the
     * file), and tests every saved game against every incomplete folder, building the "$folder/" string each time: 50 000 saved games and
     * 3 000 incomplete folders (a card pulled during a scan makes every later folder unreadable) is 150 million string builds.
     */
    @Test fun `keeping games for thousands of incomplete folders is not quadratic`() {
        val old = snap(*Array(50_000) { game("gba/Folder${it % 2000}/Game$it.gba", "Game$it") })
        val next = result(listOf(game("snes/x.gba")), List(3_000) { "unrelated/Folder$it" })
        val t = System.nanoTime()
        store.keepFromIncompleteResult(old, next).games
        val ms = (System.nanoTime() - t) / 1_000_000
        assertTrue("took $ms ms on the main thread", ms < 500)
    }

    /** Control: "A" is not "AB", a game seen again under a new uri is kept once, a "%" or a space in an id compares as written, other roots are not mixed in. */
    @Test fun `control - prefix collision, duplicate under a new uri, encoded ids`() {
        val scanned = listOf(game("gba/AB/y.gba", "y").copy(uri = "content://breaker.docs5/tree/NEW/document/gba%2FAB%2Fy.gba"))
        val old = snap(
            game("gba/A/x.gba", "x"), game("gba/AB/y.gba", "y"), game("gba/A%2FB/z.gba", "z"), game("gba/A B/w.gba", "w"), game("gba/Ax.gba", "ax"),
        )
        val merged = store.keepFromIncompleteResult(old, result(scanned, listOf("gba/A"))).games
        assertEquals(setOf("gba/AB/y.gba", "gba/A/x.gba"), merged.map { it.documentId }.toSet())
        assertEquals("not duplicated", 1, merged.count { it.documentId == "gba/AB/y.gba" })
        assertTrue("the new uri wins", merged.first { it.documentId == "gba/AB/y.gba" }.uri.contains("NEW"))
        assertEquals("pins and collections follow the stable key", game("gba/A/x.gba").stableKey, merged.first { it.documentId == "gba/A/x.gba" }.stableKey)
    }

    /** Control: a nested complete folder replaces what was saved for it; a deleted folder whose parent was read in full is not kept; nothing incomplete keeps nothing. */
    @Test fun `control - complete inside incomplete, deleted folders and no incomplete folder`() {
        val old = snap(game("gba/C/gone.gba"), game("gba/D/kept.gba"), game("gba/Deleted/g.gba"))
        val next = result(listOf(game("gba/C/new.gba")), listOf("gba/D", "gba"), completeInside = listOf("gba/C"))
        assertEquals(setOf("gba/C/new.gba", "gba/D/kept.gba", "gba/Deleted/g.gba"), store.keepFromIncompleteResult(old, next).games.map { it.documentId }.toSet())
        val clean = result(listOf(game("gba/C/new.gba")), emptyList())
        assertEquals(listOf("gba/C/new.gba"), store.keepFromIncompleteResult(old, clean).games.map { it.documentId })
        // A different root's snapshot is the caller's to drop (HomeViewModel passes null): a null old keeps nothing.
        assertEquals(clean.games, store.keepFromIncompleteResult(null, next).games)
    }

    /** Control: a cursor error partway and an unreadable folder both keep the saved games below them, and the scanned ones are not doubled. */
    @Test fun `control - a cursor that dies partway keeps the games it did not reach`() {
        val r = scan(
            mapOf("root" to listOf(d("gba", "gba")), "gba" to listOf(f("gba/a", "A.gba"), f("gba/b", "B.gba"), f("gba/c", "C.gba"))),
            limits = mapOf("gba" to 1),
        )
        val kept = store.keepFromIncompleteResult(snap(game("gba/a", "A"), game("gba/b", "B"), game("gba/c", "C")), r).games.map { it.documentId }
        assertEquals(listOf("gba/a", "gba/b", "gba/c"), kept.sorted())
    }

    // ================= 2. the track word =================

    private fun cutPsx(vararg names: String): Set<String> {
        val rows = names.mapIndexed { i, n -> f("psx/$i", n) } + f("psx/z", "Zzz.chd") + f("psx/y", "Yyy.chd")
        val r = scan(mapOf("root" to listOf(d("psx", "psx")), "psx" to rows), limits = mapOf("psx" to names.size + 1))
        return r.games.map { it.fileName }.toSet().filter { it.lowercase().endsWith(".bin") }.toSet()
    }

    /**
     * BREAK (low): the same track names written the East Asian way (full-width brackets, full-width digits, an ideographic space) are not
     * hidden in a cut-off folder: the anchor list holds ASCII "(" and "[" and "\d" and "\s" are ASCII only in Java's regex.
     */
    @Test fun `track files with full width digits, brackets or space are hidden in a cut off folder`() {
        val shown = cutPsx("ディスク (トラック１).bin", "ディスク（トラック1）.bin", "ディスク (トラック\u30001).bin", "Disc (Track\u300001).bin")
        assertEquals(emptySet<String>(), shown)
    }

    /** Control: decomposed (NFD) Japanese, Cyrillic and accented names around the track word do not change the match. */
    @Test fun `control - NFD names around the track word are hidden`() {
        fun nfd(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
        val shown = cutPsx(nfd("ディスク (トラック1).bin"), nfd("Диск Ё (Трек 2).bin"), nfd("Café Disc (Pista 3).bin"), nfd("ГОНКИ - ТРЕК 04.BIN"))
        assertEquals(emptySet<String>(), shown)
    }

    // ================= 3. ImageBytes against real encoders =================

    private fun u8(v: Int) = v.toByte()

    /** The progressive JPEG round 4 keeps as base64 (its constant is private): read from that file's source. */
    private fun progressiveJpeg(): ByteArray {
        val src = File("src/test/kotlin/app/wiis/launcher/breaker/BreakerRound4Test.kt").readText()
        return java.util.Base64.getDecoder().decode(Regex("PROGRESSIVE_B64 = \"([^\"]+)\"").find(src)!!.groupValues[1])
    }

    private fun encode(format: Bitmap.CompressFormat, w: Int, h: Int, quality: Int = 90): ByteArray {
        val rnd = java.util.Random(7)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { for (x in 0 until w) for (y in 0 until h) setPixel(x, y, rnd.nextInt() or 0xFF000000.toInt()) }
        return ByteArrayOutputStream().also { bmp.compress(format, quality, it) }.toByteArray()
    }

    /** Top-level markers (marker, offset) of a JPEG, walking segments by length and scan data to the next marker. */
    private fun topLevelMarkers(b: ByteArray): List<Pair<Int, Int>> {
        val found = ArrayList<Pair<Int, Int>>()
        var pos = 2
        while (pos + 3 < b.size) {
            check(b[pos] == u8(0xFF)) { "not a marker at $pos" }
            val m = b[pos + 1].toInt() and 0xFF
            found += m to pos
            if (m == 0xD9) break
            val len = ((b[pos + 2].toInt() and 0xFF) shl 8) or (b[pos + 3].toInt() and 0xFF)
            pos += 2 + len
            if (m == 0xDA) {
                while (true) {
                    while (b[pos] != u8(0xFF)) pos++
                    val n = b[pos + 1].toInt() and 0xFF
                    if (n == 0 || n in 0xD0..0xD7) pos += 2 else break
                }
            }
        }
        return found
    }

    /**
     * BREAK (low): "a start of image inside a scan is refused" only holds for FF D8 in the entropy data. The same FF D8 between two scans
     * of a progressive file (after a DHT, before the next SOS) is skipped as a bare marker, so the walker accepts a file libjpeg refuses
     * ("two SOI markers") when it decodes the remaining scans. Repeat: progressive JPEG, insert FF D8 before its second SOS.
     */
    @Test fun `a progressive jpeg with a second SOI between its scans is refused`() {
        val whole = progressiveJpeg()
        assertTrue(looksLikeImage(whole))
        val secondSos = topLevelMarkers(whole).filter { it.first == 0xDA }[1].second
        val broken = whole.copyOf(secondSos) + byteArrayOf(u8(0xFF), u8(0xD8)) + whole.copyOfRange(secondSos, whole.size)
        val bmp = BitmapFactory.decodeByteArray(broken, 0, broken.size)
        val full = bmp != null && bmp.width == 96
        assertFalse("libjpeg decodes it in full, so there is nothing to refuse (width ${bmp?.width})", full)
        assertFalse("accepted: a stray SOI between scans", looksLikeImage(broken))
    }

    /** Control: padding of exactly 1024 bytes between segments is accepted and decodes, 1025 is refused (libjpeg itself would skip any amount). */
    @Test fun `control - jpeg padding limit is 1024 bytes`() {
        val base = encode(Bitmap.CompressFormat.JPEG, 64, 48)
        val second = topLevelMarkers(base)[1].second
        fun padded(n: Int) = base.copyOf(second) + ByteArray(n) + base.copyOfRange(second, base.size)
        assertTrue(looksLikeImage(padded(1024)))
        assertFalse(looksLikeImage(padded(1025)))
    }

    /** Control: a PNG or JPEG with a newline or NULs after its end is whole; any other bytes after a PNG are refused. */
    @Test fun `control - trailers`() {
        val png = encode(Bitmap.CompressFormat.PNG, 20, 20)
        val jpg = encode(Bitmap.CompressFormat.JPEG, 20, 20)
        for (t in listOf("\n", "\r\n", "\u0000\u0000\u0000")) { assertTrue(looksLikeImage(png + t.toByteArray())); assertTrue(looksLikeImage(jpg + t.toByteArray())) }
        assertFalse(looksLikeImage(png + "x".toByteArray()))
    }

    /**
     * Fuzz against pictures from real encoders (Pillow/libjpeg/libpng/libwebp, ImageMagick, ffmpeg), made by
     * scripts/breaker-image-corpus.py: set WIIS_IMAGE_CORPUS to the folder. Every file Android decodes must be accepted whole (with a
     * newline after it too, except WebP) and refused when cut anywhere, and nothing may throw.
     */
    @Test fun `control - real encoder corpus is accepted whole and refused cut`() {
        val dir = System.getenv("WIIS_IMAGE_CORPUS")?.let { File(it) }
        assumeTrue("WIIS_IMAGE_CORPUS not set", dir != null && dir.isDirectory)
        val rejected = ArrayList<String>(); val cutAccepted = ArrayList<String>(); var checked = 0
        for (file in dir!!.listFiles()!!.sortedBy { it.name }) {
            val b = file.readBytes()
            val decoded = BitmapFactory.decodeByteArray(b, 0, b.size) ?: continue
            checked++
            if (!looksLikeImage(b)) { rejected += "${file.name} (${decoded.width}x${decoded.height}, ${b.size} bytes)"; continue }
            if (!file.name.endsWith(".webp") && !looksLikeImage(b + byteArrayOf(10))) rejected += "${file.name} + newline"
            val step = maxOf(1, b.size / 400)
            for (cut in (4 until b.size step step) + (b.size - 12 until b.size)) {
                if (cut in 4 until b.size && looksLikeImage(b.copyOf(cut))) { cutAccepted += "${file.name}@$cut/${b.size}"; break }
            }
        }
        assertTrue("some files were read: $checked", checked > 20)
        assertEquals("real files refused", emptyList<String>(), rejected)
        assertEquals("cut files accepted", emptyList<String>(), cutAccepted)
    }

    // ================= 4. SoundEngine: the newest action on an event wins =================

    private lateinit var scope: CoroutineScope
    private val roots = ArrayList<File>()
    @Before fun setUp() { scope = CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    @After fun tearDown() { scope.cancel(); roots.forEach { it.deleteRecursively() } }

    private fun waitUntil(ms: Long = 20_000, condition: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { if (condition()) return true; Thread.sleep(20) }
        return condition()
    }

    private fun isolated(): Context {
        val root = java.nio.file.Files.createTempDirectory("breaker5-sounds").toFile().also { roots += it }
        return object : android.content.ContextWrapper(context) {
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
    }

    private val spec get() = SoundTokens().events.getValue("select")
    private fun pickFile(ctx: Context) = File(ctx.cacheDir, "pick.wav").also { it.writeBytes(Synth.wav(Synth.render(spec))) }
    private fun customWav(ctx: Context, event: String) {
        File(ctx.filesDir, "sounds").mkdirs()
        File(ctx.filesDir, "sounds/$event.wav").writeBytes(Synth.wav(Synth.render(spec)))
    }

    /** Control: a clear while a rebuild runs, then a theme change to one that has the sound again: the theme's sound is back, not stuck silent. */
    @Test fun `control - clear during a rebuild then a theme change that has the event brings the theme sound back`() {
        val ctx = isolated(); customWav(ctx, "select")
        val gate = CountDownLatch(1); val at = CountDownLatch(1); val block = AtomicBoolean(false)
        val engine = SoundEngine(ctx, scope) { s -> if (block.get()) { at.countDown(); gate.await(20, TimeUnit.SECONDS) }; Synth.wav(Synth.render(s)) }
        val t1 = SoundTokens(events = mapOf("move" to spec, "select" to spec.copy(notes = listOf(400f))))
        engine.apply(t1)
        assertTrue(waitUntil { engine.themeEvents == setOf("move", "select") })
        File(ctx.cacheDir, "synth").listFiles()?.forEach { it.delete() }
        block.set(true)
        engine.apply(t1.copy(events = t1.events + ("back" to spec)))     // rebuild 1: blocks in a render
        assertTrue(at.await(20, TimeUnit.SECONDS))
        engine.clearCustom("select")                                     // during it
        engine.apply(t1)                                                 // theme change in between
        gate.countDown(); block.set(false)
        assertTrue("select is back from the theme: ${engine.themeEvents}", waitUntil { engine.themeEvents == setOf("move", "select") })
        assertFalse(engine.custom.value.containsKey("select"))
    }

    /** Control: an import during a rebuild that is failing leaves the imported sound loaded once the dust settles, and not marked cleared. */
    @Test fun `control - clear, then import during a failing rebuild ends with the imported sound`() {
        val ctx = isolated(); customWav(ctx, "select")
        val failing = AtomicBoolean(false); val gate = CountDownLatch(1); val at = CountDownLatch(1)
        val engine = SoundEngine(ctx, scope) { s ->
            if (failing.get()) { at.countDown(); gate.await(20, TimeUnit.SECONDS); throw java.io.IOException("disk full") }
            Synth.wav(Synth.render(s))
        }
        engine.apply(SoundTokens(events = mapOf("move" to spec, "select" to spec)))
        assertTrue(waitUntil { engine.themeEvents == setOf("move", "select") })
        File(ctx.cacheDir, "synth").listFiles()?.forEach { it.delete() }
        failing.set(true)
        engine.clearCustom("select")
        assertTrue(at.await(20, TimeUnit.SECONDS))
        assertTrue(engine.importCustom("select", Uri.fromFile(pickFile(ctx))).isSuccess)
        gate.countDown()
        assertTrue("the imported sound plays: ${engine.themeEvents}", waitUntil { "select" in engine.loadedEvents })
        assertTrue(engine.custom.value.containsKey("select"))
    }

    /**
     * Control (stress): clears and imports of the same events from three threads, theme changes from the test thread. When it settles the
     * loaded events are exactly: an event with a file on disk or a theme sound. A stuck "cleared" mark or a stale id would show here.
     */
    @Test fun `control - concurrent clears, imports and theme changes converge`() {
        val rnd = java.util.Random(55)
        val names = listOf("move", "select", "back")
        repeat(12) { round ->
            val ctx = isolated(); val pick = pickFile(ctx)
            val engine = SoundEngine(ctx, scope)
            val themes = listOf(SoundTokens(events = names.associateWith { spec }), SoundTokens(events = mapOf("move" to spec)), SoundTokens(events = emptyMap()))
            var tokens = themes[0]
            engine.apply(tokens)
            val errors = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
            val threads = List(3) { t ->
                Thread {
                    val r = java.util.Random(round * 10L + t)
                    try {
                        repeat(25) {
                            val e = names[r.nextInt(names.size)]
                            if (r.nextBoolean()) engine.clearCustom(e) else engine.importCustom(e, Uri.fromFile(pick))
                            if (r.nextInt(4) == 0) Thread.sleep(r.nextInt(3).toLong())
                        }
                    } catch (e: Throwable) { errors += e }
                }.also { it.start() }
            }
            repeat(6) { tokens = themes[rnd.nextInt(themes.size)]; engine.apply(tokens); Thread.sleep(rnd.nextInt(4).toLong()) }
            threads.forEach { it.join(30_000) }
            assertEquals(emptyList<Throwable>(), errors.toList())
            engine.apply(tokens)    // the last word: settle with the final theme
            fun expected() = names.filter { n -> File(ctx.filesDir, "sounds").listFiles().orEmpty().any { it.nameWithoutExtension == n && it.extension != "tmp" } || n in tokens.events }.toSet()
            assertTrue("round $round: loaded ${engine.themeEvents}, expected ${expected()}", waitUntil { engine.themeEvents == expected() })
        }
    }
}
