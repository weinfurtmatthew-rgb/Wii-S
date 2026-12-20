package app.wiis.launcher.hardening

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.SystemDef
import app.wiis.emulator.art.ArtProvider
import app.wiis.emulator.art.ArtRepository
import app.wiis.emulator.art.looksLikeImage
import app.wiis.launcher.ui.RemoteImages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** Audit fixes F4 and X1 to X3: only pictures are kept as box art, and a failing disk or network doesn't run away. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArtValidationTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val registry = EmulatorRegistry(1, emptyList(), emptyList())
    private lateinit var scope: CoroutineScope
    private val uncaught = CopyOnWriteArrayList<Throwable>()
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    private fun game(n: Int) = Game("content://x/tree/r/document/nes%2F$n", "x", "nes/$n", "Game $n", "Game $n.nes", "nes", 1)

    @Before fun setUp() {
        File(context.filesDir, "art").deleteRecursively()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught += e }
    }

    @After fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        scope.cancel()
    }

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

    private fun image(format: Bitmap.CompressFormat): ByteArray {
        val bmp = Bitmap.createBitmap(6, 6, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().also { bmp.compress(format, 90, it) }.toByteArray()
    }

    private fun finished(repo: ArtRepository) = waitUntil { !repo.status.value.running && repo.status.value.checked > 0 }

    @Test fun `real PNG and JPEG pictures are accepted, other bytes are not`() {
        assertTrue(looksLikeImage(image(Bitmap.CompressFormat.PNG)))
        assertTrue(looksLikeImage(image(Bitmap.CompressFormat.JPEG)))
        val webp = image(Bitmap.CompressFormat.WEBP_LOSSY)
        assertTrue("webp sniffs as a picture (${webp.size} bytes)", looksLikeImage(webp))
        assertFalse(looksLikeImage(ByteArray(0)))
        assertFalse(looksLikeImage(byteArrayOf(1, 2, 3)))
        assertFalse(looksLikeImage("<html>Sign in</html>".toByteArray()))
        // A PNG that says it is 0 pixels wide.
        val flat = image(Bitmap.CompressFormat.PNG).also { for (i in 16..19) it[i] = 0 }
        assertFalse(looksLikeImage(flat))
    }

    @Test fun `a sign-in page is not kept, not a miss, and says so`() {
        val repo = ArtRepository(context, registry, scope)
        repo.providers = listOf(provider("libretro") { "<html><body>Sign in</body></html>".toByteArray() })
        val g = game(1)
        repo.prefetch(listOf(g))
        assertTrue(finished(repo))
        assertFalse(repo.hasArt(g))
        assertTrue(File(context.filesDir, "art/nes").listFiles().orEmpty().isEmpty())
        assertEquals("libretro: didn't send a picture (a Wi-Fi sign-in page?)", repo.status.value.lastError)
        // Neither found nor missed: the next run asks again.
        val calls = AtomicInteger()
        repo.providers = listOf(provider("libretro") { calls.incrementAndGet(); image(Bitmap.CompressFormat.PNG) })
        repo.prefetch(listOf(g))
        assertTrue(waitUntil { repo.hasArt(g) })
        assertEquals(1, calls.get())
    }

    @Test fun `a non-image from the first source does not stop the second being asked`() {
        val repo = ArtRepository(context, registry, scope)
        val second = AtomicInteger()
        repo.providers = listOf(provider("first") { "not a picture".toByteArray() }, provider("second") { second.incrementAndGet(); image(Bitmap.CompressFormat.PNG) })
        val g = game(1)
        repo.prefetch(listOf(g))
        assertTrue(waitUntil { repo.hasArt(g) })
        assertEquals(1, second.get())
    }

    @Test fun `art that cannot be decoded is dropped when read and fetched again later`() {
        val repo = ArtRepository(context, registry, scope)
        val g = game(1)
        repo.providers = listOf(provider("p") { image(Bitmap.CompressFormat.PNG) })
        repo.prefetch(listOf(g))
        assertTrue(waitUntil { repo.hasArt(g) })
        assertTrue(finished(repo))
        val file = File(context.filesDir, "art/nes").listFiles()!!.single { it.extension == "img" }
        file.writeText("<html>an old sign-in page</html>")
        assertNull(runBlocking { repo.load(g, 100) })
        assertFalse(file.exists())
        assertFalse(repo.hasArt(g))
        repo.prefetch(listOf(g))
        assertTrue(waitUntil { repo.hasArt(g) && file.exists() })
        assertNotNull(runBlocking { repo.load(g, 100) })
    }

    @Test fun `a failed art save leaves no tmp, ends the run and says the storage may be full`() {
        val repo = ArtRepository(context, registry, scope)
        repo.providers = listOf(provider("p") { image(Bitmap.CompressFormat.PNG) })
        File(context.filesDir, "art/nes").writeText("in the way")
        repo.prefetch(List(5) { game(it) })
        assertTrue(finished(repo))
        Thread.sleep(150)
        assertFalse(repo.status.value.running)
        assertEquals("Couldn't save art. The storage may be full.", repo.status.value.lastError)
        assertTrue(uncaught.isEmpty())
        assertTrue(File(context.filesDir, "art").walkTopDown().none { it.name.endsWith(".tmp") })
    }

    @Test fun `a blocked index file does not crash and the art still lands`() {
        File(context.filesDir, "art").mkdirs()
        File(context.filesDir, "art/index.json/inner").apply { parentFile!!.mkdirs(); writeText("x") }
        val repo = ArtRepository(context, registry, scope)
        repo.providers = listOf(provider("p") { image(Bitmap.CompressFormat.PNG) })
        repo.prefetch(listOf(game(1)))
        assertTrue(finished(repo))
        assertTrue(repo.hasArt(game(1)))
        repo.clearMisses()
        repo.clearAll()
        assertTrue(uncaught.isEmpty())
        File(context.filesDir, "art/index.json").deleteRecursively()
    }

    @Test fun `eight failures in a row stop the run`() {
        val repo = ArtRepository(context, registry, scope)
        val calls = AtomicInteger()
        repo.providers = listOf(provider("net") { calls.incrementAndGet(); throw java.io.IOException("dead") })
        repo.prefetch(List(200) { game(it) })
        assertTrue(finished(repo))
        assertTrue("calls=${calls.get()}", calls.get() in 8..12)
        assertEquals("net: dead", repo.status.value.lastError)
    }

    @Test fun `a no-art answer resets the failure count`() {
        val repo = ArtRepository(context, registry, scope)
        val calls = AtomicInteger()
        // Failures and misses alternate, so the run is never 8 failures in a row.
        repo.providers = listOf(provider("p") { g -> calls.incrementAndGet(); if (g.fileName.hashCode() % 2 == 0) throw java.io.IOException("x") else null })
        repo.prefetch(List(60) { game(it) })
        assertTrue(finished(repo))
        assertTrue("calls=${calls.get()}", calls.get() >= 30)
    }

    @Test fun `RemoteImages keeps no non-image and drops a cached one that does not decode`() {
        val dir = File(context.cacheDir, "remote-test").apply { deleteRecursively() }
        val images = RemoteImages(dir)
        val url = "http://127.0.0.1:1/never"
        // Nothing reachable: null and nothing written.
        assertNull(runBlocking { images.load(url, 50) })
        assertTrue(dir.listFiles().orEmpty().isEmpty())
        // A cached file that is not a picture is deleted when read.
        val file = File(dir, java.security.MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) })
        file.writeText("<html>portal</html>")
        assertNull(runBlocking { images.load(url, 50) })
        assertFalse(file.exists())
    }
}
