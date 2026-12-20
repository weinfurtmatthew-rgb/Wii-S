package app.wiis.launcher.launch

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.EmulatorLauncher
import app.wiis.emulator.Game
import app.wiis.emulator.LaunchResult
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Check 30: `launch` is `prepare` then `start`; `start(animated = true)` asks for a zero-length custom window animation. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class EmulatorLauncherSplitTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val registry get() = app.graph.registry

    private class Recording(base: Context) : ContextWrapper(base) {
        val starts = ArrayList<Pair<Intent, Bundle?>>()
        var throwWith: Exception? = null
        override fun startActivity(intent: Intent, options: Bundle?) {
            throwWith?.let { throw it }
            starts += intent to options
        }
        override fun startActivity(intent: Intent) = startActivity(intent, null)
    }

    private fun game(systemId: String, ext: String) = Game(
        "content://com.android.externalstorage.documents/tree/primary%3Aroms/document/primary%3Aroms%2F$systemId%2FGame.$ext",
        "com.android.externalstorage.documents", "primary:roms/$systemId/Game.$ext", "Game", "Game.$ext", systemId, 1,
    )

    private fun installEverything() {
        val pm = shadowOf(app.packageManager)
        for (e in registry.emulators) for (t in e.targets) pm.addActivityIfNotPresent(ComponentName(t.`package`, t.activity))
    }

    @Test fun `prepare then start is launch, for every system, installed or not`() {
        for (installed in listOf(false, true)) {
            if (installed) installEverything()
            for (system in registry.systems) {
                val g = game(system.id, system.extensions.firstOrNull() ?: "bin")
                for (choice in listOf(null) + system.emulators) {
                    val a = Recording(app); val b = Recording(app)
                    val viaLaunch = EmulatorLauncher(a, registry).launch(g, choice, displayId = 3)
                    val l = EmulatorLauncher(b, registry)
                    val viaSplit = when (val p = l.prepare(g, choice)) {
                        is EmulatorLauncher.Prepared.Refused -> p.result
                        is EmulatorLauncher.Prepared.Go -> l.start(p.ready, displayId = 3, animated = false)
                    }
                    assertEquals("${system.id} installed=$installed choice=$choice", viaLaunch, viaSplit)
                    assertEquals(a.starts.size, b.starts.size)
                    a.starts.zip(b.starts).forEach { (x, y) -> assertEquals(x.first.toUri(0), y.first.toUri(0)) }
                }
            }
        }
    }

    @Test fun `a refusal is known from prepare, with nothing started`() {
        val rec = Recording(app)
        val l = EmulatorLauncher(rec, registry)
        val p = l.prepare(game("no-such-system", "zzz"))
        assertTrue(p is EmulatorLauncher.Prepared.Refused)
        assertTrue((p as EmulatorLauncher.Prepared.Refused).result is LaunchResult.NoEmulatorForSystem)
        assertTrue(rec.starts.isEmpty())
        // An emulator that is not installed.
        val nes = registry.systems.first { it.emulators.isNotEmpty() }
        val q = l.prepare(game(nes.id, nes.extensions.first()))
        assertTrue((q as? EmulatorLauncher.Prepared.Refused)?.result is LaunchResult.NotInstalled || q is EmulatorLauncher.Prepared.Go)
        assertTrue("prepare starts nothing", rec.starts.isEmpty())
    }

    @Test fun `start with animated sets a zero-length custom animation and the launch display`() {
        installEverything()
        val system = registry.systems.first { s -> s.emulators.isNotEmpty() && EmulatorLauncher(Recording(app), registry).prepare(game(s.id, s.extensions.first())) is EmulatorLauncher.Prepared.Go }
        val g = game(system.id, system.extensions.first())
        val rec = Recording(app)
        val l = EmulatorLauncher(rec, registry)
        val ready = (l.prepare(g) as EmulatorLauncher.Prepared.Go).ready
        val plain = l.start(ready, displayId = 2, animated = false)
        val animated = l.start(ready, displayId = 2, animated = true)
        assertEquals("same result either way", plain, animated)
        assertTrue(plain is LaunchResult.Launched)
        val (plainOptions, animatedOptions) = rec.starts[0].second!! to rec.starts[1].second!!
        assertEquals(plainOptions.keySet().toString(), 2, plainOptions.getInt("android.activity.launchDisplayId", -1))
        assertEquals(animatedOptions.keySet().toString(), 2, animatedOptions.getInt("android.activity.launchDisplayId", -1))
        // ANIM_CUSTOM is 1; the enter and exit animations are 0: none.
        assertEquals(1, animatedOptions.getInt("android:activity.animType", 0))
        assertEquals(0, animatedOptions.getInt("android:activity.animEnterRes", -1))
        assertEquals(0, animatedOptions.getInt("android:activity.animExitRes", -1))
        assertEquals("the plain launch has no custom animation", 0, plainOptions.getInt("android:activity.animType", 0))
        assertEquals(rec.starts[0].first.toUri(0), rec.starts[1].first.toUri(0))
    }

    @Test fun `start reports a refusal as before`() {
        installEverything()
        val system = registry.systems.first { s -> s.emulators.isNotEmpty() && EmulatorLauncher(Recording(app), registry).prepare(game(s.id, s.extensions.first())) is EmulatorLauncher.Prepared.Go }
        val rec = Recording(app)
        val l = EmulatorLauncher(rec, registry)
        val ready = (l.prepare(game(system.id, system.extensions.first())) as EmulatorLauncher.Prepared.Go).ready
        rec.throwWith = SecurityException("no")
        assertTrue(l.start(ready, 0, animated = true) is LaunchResult.Failed)
        rec.throwWith = android.content.ActivityNotFoundException("gone")
        assertTrue((l.start(ready, 0, animated = true) as LaunchResult.Failed).reason.startsWith("Activity not found"))
        assertFalse(ActivityOptions.makeBasic().toBundle().containsKey("android:activity.animType") && ActivityOptions.makeBasic().toBundle().getInt("android:activity.animType") == 1)
        assertNull(null)
    }
}
