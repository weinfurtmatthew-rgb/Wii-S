package app.wiis.launcher.launch

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.EmulatorChoice
import app.wiis.emulator.EmulatorLauncher
import app.wiis.emulator.Game
import app.wiis.emulator.LaunchResult
import app.wiis.emulator.OpenGames
import app.wiis.emulator.OpenRecord
import app.wiis.emulator.StartKind
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Ways Continue playing restarts or closes a game it should not. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ContinueBreakTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val registry get() = app.graph.registry
    private val clearFlags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    private val closed = ArrayList<String>()

    private class Recording(base: Context) : ContextWrapper(base) {
        val starts = ArrayList<Intent>()
        var refuse = false
        override fun startActivity(intent: Intent, options: Bundle?) {
            if (refuse) throw SecurityException("no")
            starts += intent
        }
    }

    private val context by lazy { Recording(app) }
    private val open by lazy { OpenGames(app.getSharedPreferences("wiis_open_break", Context.MODE_PRIVATE), { 1 }, { 1L }) }
    private val launcher by lazy { EmulatorLauncher(context, registry, open) { closed += it } }

    /** The same document, listed under [tree]: what a scan makes before and after the ROM folder is picked again. */
    private fun game(system: String, tree: String = "primary%3Aroms"): Game {
        val ext = registry.system(system)!!.extensions.first()
        return Game(
            "content://com.android.externalstorage.documents/tree/$tree/document/primary%3Aroms%2F$system%2FGame.$ext",
            "com.android.externalstorage.documents", "primary:roms/$system/Game.$ext", "Game", "Game.$ext", system, 1,
        )
    }

    @Before fun install() {
        val pm = shadowOf(app.packageManager)
        for (e in registry.emulators) for (t in e.targets) pm.addActivityIfNotPresent(ComponentName(t.`package`, t.activity))
    }

    private fun repicked(system: String) {
        launcher.launch(game(system))
        closed.clear()
        context.starts.clear()
        val after = game(system, "primary%3A")
        assertTrue("the screens still say Continue", after.stableKey in open.open.value)
        assertTrue("and A skips the animation as a Continue", launcher.continues(after))
        launcher.launch(after)
        assertEquals("closed the emulator under a Continue label", emptyList<String>(), closed)
        assertEquals("restarted under a Continue label", 0, context.starts.single().flags and clearFlags)
    }

    @Test fun `picking the ROM folder again - Continue on a GameCube game must not close Dolphin`() = repicked("gc")

    @Test fun `picking the ROM folder again - Continue on a PS2 game must not restart NetherSX2`() = repicked("ps2")

    @Test fun `a launch Android refuses closes nothing`() {
        context.refuse = true
        assertTrue(launcher.launch(game("gc")) is LaunchResult.Failed)
        assertEquals(emptyList<String>(), closed)
    }

    @Test fun `a Continue Android refuses does not close the emulator that holds the game`() {
        launcher.launch(game("gc"))
        closed.clear()
        context.refuse = true
        assertTrue(launcher.launch(game("gc")) is LaunchResult.Failed)
        assertEquals(emptyList<String>(), closed)
    }

    @Test fun `open in two emulators - going into the older one is a Continue without the animation`() {
        val g = game("psp")
        val ppsspp = EmulatorChoice("ppsspp")
        launcher.launch(g, ppsspp)
        Thread.sleep(5)
        launcher.launch(g, registry.system("psp")!!.emulators[1])
        val ready = (launcher.prepare(g, ppsspp) as EmulatorLauncher.Prepared.Go).ready
        assertEquals(StartKind.Continue, ready.kind)
        assertTrue("prepare says Continue but the view model is told to animate", launcher.continues(g, ppsspp))
    }

    @Test fun `an emulator opened from its own Android widget is noted too`() {
        val pkg = "com.retroarch.aarch64"
        val graph = app.graph
        graph.openGames.save(OpenRecord(pkg, "k", "s", "retroarch", emptyMap(), graph.openGames.bootCount(), 0L, 1L))
        val pm = shadowOf(app.packageManager)
        val main = ComponentName(pkg, "$pkg.Main")
        pm.addActivityIfNotPresent(main)
        pm.addIntentFilterForActivity(main, android.content.IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        shadowOf(graph.widgetManager).addBoundWidget(5, android.appwidget.AppWidgetProviderInfo().apply { provider = ComponentName(pkg, "$pkg.Widget") })
        HomeViewModel(graph).openWidgetApp(5)
        assertEquals("the emulator was opened", pkg, shadowOf(app).nextStartedActivity?.component?.packageName)
        assertTrue("not noted as opened as an app", graph.openGames.record(pkg)!!.openedAsApp)
    }
}
