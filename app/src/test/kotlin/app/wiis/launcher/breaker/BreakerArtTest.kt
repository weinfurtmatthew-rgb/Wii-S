package app.wiis.launcher.breaker

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.SystemDef
import app.wiis.emulator.art.ArtIndex
import app.wiis.emulator.art.ArtProvider
import app.wiis.emulator.art.ArtRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

/** Breaker, audit fixes round: art (X1 breaker, F8 art migration). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BreakerArtTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val registry = EmulatorRegistry(1, emptyList(), emptyList())
    private lateinit var scope: CoroutineScope

    private fun game(n: Int, tree: String = "r") = Game("content://x/tree/$tree/document/nes%2F$n", "x", "nes/$n", "Game $n", "Game $n.nes", "nes", 1)

    @Before fun setUp() {
        File(context.filesDir, "art").deleteRecursively()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }

    @After fun tearDown() { scope.cancel() }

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

    private fun png(): ByteArray = ByteArrayOutputStream().also { Bitmap.createBitmap(6, 6, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 90, it) }.toByteArray()

    private fun finished(repo: ArtRepository) = waitUntil { !repo.status.value.running && repo.status.value.checked > 0 }

    /**
     * X1 trips on "a lookup failed", and a lookup is Failed when ANY source failed and none had art. So one
     * broken source (a wrong SteamGridDB key answering 401 for every game) plus a working source that has no
     * art for the first eight games stops the whole pass, and every later run starts on the same eight games,
     * so the games the working source does have are never fetched.
     */
    @Test fun `one broken source and eight games without art do not stop the working source for the rest of the library`() {
        val repo = ArtRepository(context, registry, scope)
        val hasArtFrom = 12
        repo.providers = listOf(
            provider("steamgriddb") { throw java.io.IOException("HTTP 401") },
            provider("libretro") { g -> if (g.fileName.removePrefix("Game ").substringBefore('.').toInt() >= hasArtFrom) png() else null },
        )
        val library = List(40) { game(it) }
        repeat(3) {
            repo.prefetch(library)
            assertTrue(finished(repo))
            Thread.sleep(100)
        }
        val got = library.count { repo.hasArt(it) }
        assertTrue("libretro has art for games $hasArtFrom..39 (28 games); after three runs $got were fetched; lastError=${repo.status.value.lastError}", got >= 20)
    }

    /**
     * Two old entries for one game, as after picking the ROM folder twice: only the second one's file is on disk.
     * The migration drops the new key when it meets the first (no file yet), then renames the second's file, so
     * the art is on disk under the right name and the index no longer says so.
     */
    @Test fun `art migration keeps the index entry when the file is there under the second of two old keys`() {
        val a = game(1, "treeA")
        val b = game(1, "treeB")
        val dir = File(context.filesDir, "art").apply { mkdirs() }
        File(dir, "nes").mkdirs()
        File(dir, "index.json").writeText(Json.encodeToString(ArtIndex.serializer(), ArtIndex(found = linkedMapOf(a.uri to "libretro", b.uri to "libretro"))))
        File(dir, "nes/${ArtRepository.sha1(b.uri)}.img").writeBytes(png())
        val repo = ArtRepository(context, registry, scope)
        val bitmap = runBlocking { repo.load(game(1, "treeC"), 100) }
        assertNotNull("the art is found under the new key", bitmap)
        assertTrue("the art file is on disk and the index must still say so", repo.hasArt(game(1, "treeC")))
    }

    /** F4 says a cut-off download is not kept; only the header is looked at, so a PNG or JPEG cut off after it is. */
    @Test fun `a picture cut off half way is not accepted as box art`() {
        val rnd = java.util.Random(5)
        val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).apply { for (x in 0 until 120) for (y in 0 until 120) setPixel(x, y, rnd.nextInt() or 0xFF000000.toInt()) }
        for (format in listOf(Bitmap.CompressFormat.PNG, Bitmap.CompressFormat.JPEG)) {
            val full = ByteArrayOutputStream().also { bmp.compress(format, 90, it) }.toByteArray()
            val cut = full.copyOf(full.size / 2)
            assertTrue("the whole $format is accepted", app.wiis.emulator.art.looksLikeImage(full))
            assertTrue("half of a $format (${cut.size} of ${full.size} bytes) was accepted and would be saved as art", !app.wiis.emulator.art.looksLikeImage(cut))
        }
    }
}
