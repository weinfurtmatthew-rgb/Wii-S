package app.wiis.launcher.audit

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.SystemDef
import app.wiis.emulator.art.ArtProvider
import app.wiis.emulator.art.ArtRepository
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
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Backend audit (0.8.2-i10): box-art fetching and caching, driven the way AppGraph drives it
 * (a SupervisorJob + Dispatchers.Default scope with no exception handler).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ArtRepositoryAuditTest {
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
        // What would reach Android's crash handler: the AppGraph scope has no CoroutineExceptionHandler.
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

    private fun png(): ByteArray {
        val bmp = android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    @Test fun `a full disk while saving art does not crash the launcher`() {
        val repo = ArtRepository(context, registry, scope)
        repo.providers = listOf(provider("p") { png() })
        // The folder for this system can't be made (what a full or broken disk looks like to writeBytes).
        File(context.filesDir, "art/nes").writeText("in the way")
        repo.prefetch(listOf(game(1)))
        assertTrue("the wait timed out", waitUntil { uncaught.isNotEmpty() || (!repo.status.value.running && repo.status.value.checked > 0) })
        Thread.sleep(300)
        assertTrue("an IOException from writeAtomically reached the thread's uncaught handler (app crash): $uncaught", uncaught.isEmpty())
        assertFalse("status must not stay on 'running' after a failed pass", repo.status.value.running)
    }

    @Test fun `an HTML login page from a captive portal is not kept as box art`() {
        val repo = ArtRepository(context, registry, scope)
        val portal = "<html><body>Sign in to the hotel Wi-Fi</body></html>".toByteArray()
        repo.providers = listOf(provider("libretro") { portal })
        val g = game(1)
        repo.prefetch(listOf(g))
        assertTrue("the wait timed out", waitUntil { repo.status.value.checked > 0 && !repo.status.value.running })
        Thread.sleep(200)
        assertFalse("bytes that are not an image were saved and now count as art for the game", repo.hasArt(g))
    }

    @Test fun `a source added while a run is going is used by the run that follows`() {
        val repo = ArtRepository(context, registry, scope)
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val slow = provider("libretro") { started.countDown(); release.await(10, TimeUnit.SECONDS); null }
        val calls = AtomicInteger()
        val added = provider("steamgriddb") { calls.incrementAndGet(); png() }
        val games = List(3) { game(it) }
        repo.providers = listOf(slow)
        repo.prefetch(games)
        assertTrue(started.await(5, TimeUnit.SECONDS))
        // The user pastes a SteamGridDB key (AppGraph.steamGridKey -> configureArt) and the Settings flow asks again.
        repo.providers = listOf(slow, added)
        repo.clearMisses()
        repo.prefetch(games, force = true)
        release.countDown()
        assertTrue("the wait timed out", waitUntil { !repo.status.value.running && repo.status.value.checked > 0 })
        Thread.sleep(500)
        assertTrue("the new source was never asked about any of ${games.size} games (calls=${calls.get()})", calls.get() > 0)
        assertEquals("every game should have art now", games.size, games.count { repo.hasArt(it) })
    }

    @Test fun `a rate limit or dead network stops the run instead of asking about every game`() {
        val repo = ArtRepository(context, registry, scope)
        val calls = AtomicInteger()
        repo.providers = listOf(provider("steamgriddb") { calls.incrementAndGet(); throw java.io.IOException("SteamGridDB is busy (too many requests); try again later") })
        val games = List(200) { game(it) }
        repo.prefetch(games)
        assertTrue("the wait timed out", waitUntil { !repo.status.value.running && repo.status.value.checked > 0 })
        Thread.sleep(300)
        assertTrue("every one of ${games.size} games was still asked after the provider answered 429 (calls=${calls.get()}); on a 5000-game library that is 5000+ requests", calls.get() <= 20)
    }
}
