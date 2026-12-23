package app.wiis.launcher.audit

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.art.ArtIndex
import app.wiis.emulator.art.ArtRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

/** The art summary looks at the index once: an index replaced between two looks (art being found) used to crash it (the key was there, then gone). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ArtSummaryRaceTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    /** A map that says "yes" to the key, and in that same call replaces the repository's index by an empty one (as a forget does). */
    private class SwappingMap(val swap: () -> Unit) : AbstractMap<String, String>() {
        override val entries: Set<Map.Entry<String, String>> = emptySet()
        override fun containsKey(key: String): Boolean { swap(); return true }
        override fun get(key: String): String? = null
    }

    @Test fun `an index replaced while the summary is made does not crash it`() {
        File(context.filesDir, "art").deleteRecursively()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val repo = ArtRepository(context, EmulatorRegistry(1, emptyList(), emptyList()), scope)
        val game = Game("content://x/tree/r/document/nes%2F1", "x", "nes/1", "One", "One.nes", "nes", 1)
        val sha = MessageDigest.getInstance("SHA-1").digest(game.stableKey.toByteArray()).joinToString("") { "%02x".format(it) }
        File(context.filesDir, "art/nes/$sha.img").also { it.parentFile!!.mkdirs() }.writeBytes(byteArrayOf(1))
        val field = ArtRepository::class.java.getDeclaredField("index").also { it.isAccessible = true }
        field.set(repo, ArtIndex(found = SwappingMap { field.set(repo, ArtIndex()) }))
        repo.refreshSummary(listOf(game))
        assertEquals("one art file, counted from the single look", 1, repo.status.value.found)
        scope.cancel()
    }
}
