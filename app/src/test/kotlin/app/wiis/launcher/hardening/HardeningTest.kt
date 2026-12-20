package app.wiis.launcher.hardening

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.SOUND_EVENTS
import app.wiis.designsystem.SoundTokens
import app.wiis.emulator.art.writeAtomically
import app.wiis.launcher.BackgroundErrors
import app.wiis.launcher.CrashLog
import app.wiis.launcher.graph
import app.wiis.launcher.sound.SoundEngine
import app.wiis.launcher.theme.ThemeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

/** Audit fixes F1, F2 and F10: a full or broken disk, background errors, and imports. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class HardeningTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val scopes = ArrayList<CoroutineScope>()
    private val logged = CopyOnWriteArrayList<String>()
    private val previousLog = BackgroundErrors.log

    @After fun tearDown() {
        scopes.forEach { it.cancel() }
        tempRoots.forEach { it.deleteRecursively() }
        BackgroundErrors.log = previousLog
        File(context.cacheDir, "synth").deleteRecursively()
    }

    private fun waitUntil(ms: Long = 60_000, condition: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { if (condition()) return true; Thread.sleep(20) }
        return condition()
    }

    @Test fun `a throw in the app scope is logged by class and frame, never by message`() {
        BackgroundErrors.log = { logged += it }
        val uncaught = CopyOnWriteArrayList<Throwable>()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught += e }
        try {
            context.graph.scope.launch { throw IOException("https://retroachievements.org/API?y=SECRETKEY123 not found") }
            assertTrue(waitUntil { logged.isNotEmpty() })
            Thread.sleep(150)
            assertTrue("reached the crash handler: $uncaught", uncaught.isEmpty())
            assertTrue(logged.single().startsWith("java.io.IOException"))
            assertFalse(logged.any { "SECRETKEY123" in it || "retroachievements" in it })
            assertTrue("the frame inside app.wiis is named: ${logged.single()}", "app.wiis" in logged.single())
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
        }
    }

    @Test fun `a cancellation is not reported and guarded keeps a loop alive`() {
        BackgroundErrors.log = { logged += it }
        BackgroundErrors.report(CancellationException("x"))
        assertTrue(logged.isEmpty())
        var after = false
        BackgroundErrors.guarded { throw IllegalStateException("boom") }
        BackgroundErrors.guarded { after = true }
        assertTrue(after)
        assertEquals(1, logged.size)
        assertTrue(runCatching { BackgroundErrors.guarded { throw CancellationException("stop") } }.exceptionOrNull() is CancellationException)
    }

    @Test fun `writeAtomically leaves no tmp file after a failure`() {
        val dir = File(context.filesDir, "wa").apply { deleteRecursively(); mkdirs() }
        val target = File(dir, "a.bin")
        // The rename target is a non-empty directory, so the rename fails after the bytes were written.
        File(target, "inner").apply { parentFile!!.mkdirs(); writeText("x") }
        assertTrue(runCatching { writeAtomically(target, byteArrayOf(1, 2, 3)) }.isFailure)
        // And when the bytes can't be written at all.
        // A file sits where the folder would be, so the temp file can't be created.
        val notAFolder = File(dir, "plain").apply { writeText("x") }
        assertTrue(runCatching { writeAtomically(File(notAFolder, "b.bin"), byteArrayOf(1), makeDirs = false) }.isFailure)
        assertEquals(listOf("a.bin", "plain"), dir.list()!!.sorted())
    }

    @Test fun `recording a crash on an unwritable directory does not throw`() {
        val file = File(context.filesDir, "last-crash.txt")
        file.delete()
        file.mkdirs()
        try {
            CrashLog.record(context, IllegalStateException("x"))
        } finally {
            file.deleteRecursively()
        }
    }


    /** Its own files and cache, so the application's own sound engine (and other tests) cannot clear or fill the same folders. */
    private fun isolatedSounds(): Context {
        val root = java.nio.file.Files.createTempDirectory("sounds-test").toFile().also { tempRoots += it }
        return object : android.content.ContextWrapper(context) {
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
    }
    private val tempRoots = ArrayList<File>()

    @Test fun `one failing sound leaves the others loaded`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
        val bad = SOUND_EVENTS.first()
        // A spec of its own, so no earlier render of the same sound is already cached.
        val badSpec = SoundTokens().events.getValue(bad).copy(volume = 0.4321f)
        val tokens = SoundTokens().let { it.copy(events = it.events + (bad to badSpec)) }
        val engine = SoundEngine(isolatedSounds(), scope) { spec -> if (spec == badSpec) throw IOException("disk full") else app.wiis.designsystem.Synth.wav(app.wiis.designsystem.Synth.render(spec)) }
        engine.apply(tokens)
        assertTrue(waitUntil(30_000) { engine.loadedEvents.size >= SOUND_EVENTS.size - 1 })
        Thread.sleep(150)
        assertEquals(SOUND_EVENTS.toSet() - bad, engine.loadedEvents)
    }

    @Test fun `a failed pick leaves the old sound and no tmp`() {
        File(context.filesDir, "sounds").deleteRecursively()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
        val engine = SoundEngine(context, scope)
        val good = Uri.parse("content://hardening.files/good.ogg")
        val broken = Uri.parse("content://hardening.files/broken.ogg")
        shadowOf(context.contentResolver).registerInputStream(good, ByteArrayInputStream(ByteArray(2000)))
        shadowOf(context.contentResolver).registerInputStream(broken, object : java.io.InputStream() {
            var n = 0
            override fun read(): Int = if (n++ < 100) 0 else throw IOException("gone")
        })
        assertTrue(engine.importCustom("move", good).isSuccess)
        assertTrue(engine.importCustom("move", broken).isFailure)
        assertEquals(listOf("move.ogg"), File(context.filesDir, "sounds").listFiles().orEmpty().map { it.name })
        assertEquals(setOf("move"), engine.custom.value.keys)
    }

    @Test fun `a leftover tmp in the sounds folder is removed at start and not listed`() {
        val dir = File(context.filesDir, "sounds").apply { deleteRecursively(); mkdirs() }
        File(dir, "move.ogg.tmp").writeText("half")
        File(dir, "select.ogg").writeText("x")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
        val engine = SoundEngine(context, scope)
        assertFalse(File(dir, "move.ogg.tmp").exists())
        assertEquals(setOf("select"), engine.custom.value.keys)
    }

    @Test fun `a valid theme of exactly 1000000 bytes is accepted and one byte more is refused`() {
        File(context.filesDir, "theme.json").delete()
        val repo = ThemeRepository(context)
        val head = """{"schema":4,"name":"T""""
        val body = head + " ".repeat(1_000_000 - head.length - 1) + "}"
        assertEquals(1_000_000, body.length)
        val ok = Uri.parse("content://hardening.files/ok-theme")
        shadowOf(context.contentResolver).registerInputStream(ok, ByteArrayInputStream(body.toByteArray()))
        val accepted = repo.import(ok)
        assertTrue(accepted.exceptionOrNull()?.message ?: "", accepted.isSuccess)

        val big = Uri.parse("content://hardening.files/big-theme")
        val counting = object : java.io.InputStream() {
            var read = 0L
            override fun read(): Int { read++; return 32 }
            override fun read(b: ByteArray, off: Int, len: Int): Int { java.util.Arrays.fill(b, off, off + len, 32); read += len; return len }
        }
        shadowOf(context.contentResolver).registerInputStream(big, counting)
        val refused = repo.import(big)
        assertEquals("That file is too large to be a theme.", refused.exceptionOrNull()?.message)
        assertTrue("read ${counting.read} bytes", counting.read <= 1_000_001)
        File(context.filesDir, "theme.json").delete()
    }

    @Test fun `invalid JSON leaves theme json unchanged and a failed save applies nothing`() {
        val file = File(context.filesDir, "theme.json").apply { delete() }
        val repo = ThemeRepository(context)
        val uri = Uri.parse("content://hardening.files/t1")
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream("{\"schema\":4,\"name\":\"First\"}".toByteArray()))
        assertTrue(repo.import(uri).isSuccess)
        val before = file.readText()
        val junk = Uri.parse("content://hardening.files/junk")
        shadowOf(context.contentResolver).registerInputStream(junk, ByteArrayInputStream("not json".toByteArray()))
        assertTrue(repo.import(junk).isFailure)
        assertEquals(before, file.readText())
        // The save fails: a non-empty directory sits where the theme file would be renamed to.
        file.delete()
        File(file, "inner").apply { parentFile!!.mkdirs(); writeText(before) }
        val next = Uri.parse("content://hardening.files/t2")
        shadowOf(context.contentResolver).registerInputStream(next, ByteArrayInputStream("{\"schema\":4,\"name\":\"Second\"}".toByteArray()))
        val result = repo.import(next)
        assertEquals("Couldn't save the theme. The storage may be full.", result.exceptionOrNull()?.message)
        assertEquals("First", repo.theme.value.name)
        assertEquals("what was on disk before the failed save is still there, whole", before, File(file, "inner").readText())
        assertTrue(file.listFiles().orEmpty().none { it.name.endsWith(".tmp") } && context.filesDir.list()!!.none { it.endsWith(".tmp") })
        file.deleteRecursively()
    }

    @Test fun `a theme with absurd sounds saved before the fix starts, loads and renders without throwing`() {
        val absurd = """{"schema":4,"name":"Loud","sounds":{"enabled":true,"events":{
            "move":{"notes":[1e30,440],"noteMs":600000,"decayMs":99999999,"attackMs":2000000000,"sweep":1e30},
            "select":{"notes":[],"noteMs":-5,"decayMs":-5,"sweep":-1e30,"lowpass":1e30,"volume":1e30}}}}"""
        File(context.filesDir, "theme.json").writeText(absurd)
        try {
            val themes = ThemeRepository(context)
            assertEquals("Loud", themes.theme.value.name)
            File(context.filesDir, "sounds").deleteRecursively()
            File(context.cacheDir, "synth").deleteRecursively()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
            val engine = SoundEngine(context, scope)
            engine.apply(themes.spec.value.sounds)
            assertTrue(waitUntil { engine.loadedEvents.containsAll(setOf("move", "select")) })
        } finally {
            File(context.filesDir, "theme.json").delete()
        }
    }
}
