package app.wiis.launcher.audit

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.SoundTokens
import app.wiis.launcher.sound.SoundEngine
import app.wiis.launcher.theme.ThemeRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.InputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/** Backend audit (0.8.2-i10): files the user picks, and what a failed pick leaves behind. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ImportsAuditTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val scopes = ArrayList<CoroutineScope>()

    @After fun tearDown() { scopes.forEach { it.cancel() } }

    /** A stream of [size] zero bytes that counts what was read from it. */
    private class Counting(private val size: Long) : InputStream() {
        val read = AtomicLong()
        override fun read(): Int = if (read.get() >= size) -1 else { read.incrementAndGet(); 0 }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val left = size - read.get()
            if (left <= 0) return -1
            val n = minOf(len.toLong(), left).toInt()
            read.addAndGet(n.toLong())
            return n
        }
    }

    @Test fun `picking a huge file as a theme does not read all of it into memory`() {
        val uri = Uri.parse("content://audit.files/huge-theme")
        val stream = Counting(96L * 1024 * 1024)
        shadowOf(context.contentResolver).registerInputStream(uri, stream)
        val result = ThemeRepository(context).import(uri)
        assertTrue("a 96 MB file is not a theme", result.isFailure)
        assertTrue(
            "ThemeRepository.import read ${stream.read.get() / (1024 * 1024)} MB (readBytes) before checking the 1 MB limit",
            stream.read.get() <= 2L * 1024 * 1024,
        )
    }

    @Test fun `a failed sound pick leaves the sound that was there`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
        File(context.filesDir, "sounds").deleteRecursively()
        val engine = SoundEngine(context, scope)
        val good = Uri.parse("content://audit.files/good.ogg")
        val tooBig = Uri.parse("content://audit.files/big.ogg")
        shadowOf(context.contentResolver).registerInputStream(good, Counting(2_000))
        shadowOf(context.contentResolver).registerInputStream(tooBig, Counting(6L * 1024 * 1024))
        assertTrue(engine.importCustom("move", good).isSuccess)
        val kept = File(context.filesDir, "sounds").listFiles().orEmpty().map { it.name }
        assertEquals(listOf("move.ogg"), kept)
        assertTrue("a sound over 5 MB is refused", engine.importCustom("move", tooBig).isFailure)
        val after = File(context.filesDir, "sounds").listFiles().orEmpty().map { it.name }
        assertEquals("the refused pick deleted the sound that was already set (importCustom deletes first, copies after)", listOf("move.ogg"), after)
    }

    @Test fun `a sound pick is refused before a huge file is copied to storage`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
        File(context.filesDir, "sounds").deleteRecursively()
        val engine = SoundEngine(context, scope)
        val uri = Uri.parse("content://audit.files/movie.ogg")
        val stream = Counting(80L * 1024 * 1024)
        shadowOf(context.contentResolver).registerInputStream(uri, stream)
        assertTrue(engine.importCustom("select", uri).isFailure)
        assertTrue("copied ${stream.read.get() / (1024 * 1024)} MB into app storage before the 5 MB limit was checked", stream.read.get() <= 6L * 1024 * 1024)
    }

    @Test fun `a full disk while rendering menu sounds does not crash the launcher`() {
        val uncaught = CopyOnWriteArrayList<Throwable>()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        val root = java.nio.file.Files.createTempDirectory("audit-sounds").toFile()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught += e }
        try {
            // The render folder can't be written (a full disk looks like this to writeBytes). The engine under test has its own
            // folders: the application's own engine renders into the shared cache/synth at the same time and would race this.
            val own = object : android.content.ContextWrapper(context) {
                override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
                override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
                override fun getApplicationContext(): Context = this
            }
            File(own.cacheDir, "synth").writeText("in the way")
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
            val engine = SoundEngine(own, scope)
            engine.apply(SoundTokens())
            val end = System.nanoTime() + 5_000_000_000L
            while (uncaught.isEmpty() && System.nanoTime() < end) Thread.sleep(20)
            Thread.sleep(200)
            assertTrue("SoundEngine.reload threw into the app scope (this runs from Application.onCreate on every start): $uncaught", uncaught.isEmpty())
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
            root.deleteRecursively()
        }
    }
}
