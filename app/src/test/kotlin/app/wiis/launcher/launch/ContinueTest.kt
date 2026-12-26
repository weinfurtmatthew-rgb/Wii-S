package app.wiis.launcher.launch

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.EmulatorChoice
import app.wiis.emulator.EmulatorDiagnostics
import app.wiis.emulator.EmulatorLauncher
import app.wiis.emulator.Game
import app.wiis.emulator.LaunchResult
import app.wiis.emulator.OpenGames
import app.wiis.emulator.StartKind
import app.wiis.emulator.template
import app.wiis.emulator.toIntent
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Continue playing: what each start sends, and what is remembered (docs/plans/2026-12-24-continue-playing.md, section 6). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ContinueTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val registry get() = app.graph.registry
    private val clearFlags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP

    private var boot = 7
    private val updated = HashMap<String, Long?>()
    private val closed = ArrayList<String>()

    private class Recording(base: Context) : ContextWrapper(base) {
        val starts = ArrayList<Intent>()
        var refuse: (Intent) -> Boolean = { false }
        override fun startActivity(intent: Intent, options: Bundle?) {
            if (refuse(intent)) throw SecurityException("no")
            starts += intent
        }
    }

    private val context by lazy { Recording(app) }
    private val prefs get() = app.getSharedPreferences("wiis_open_test", Context.MODE_PRIVATE)
    private fun store() = OpenGames(prefs, { boot }, { updated.getOrDefault(it, 1L) })
    private val open by lazy { store() }
    private fun launcher(close: (String) -> Unit = { closed += it }) = EmulatorLauncher(context, registry, open, close)

    private fun game(system: String, n: Int = 1): Game {
        val ext = registry.system(system)!!.extensions.first()
        return Game(
            "content://com.android.externalstorage.documents/tree/primary%3Aroms/document/primary%3Aroms%2F$system%2FGame$n.$ext",
            "com.android.externalstorage.documents", "primary:roms/$system/Game$n.$ext", "Game $n", "Game$n.$ext", system, 1,
        )
    }

    @Before fun install() {
        val pm = shadowOf(app.packageManager)
        // Exported, as an emulator's game screen is: otherwise nothing could start it, and nothing is closed for it.
        for (e in registry.emulators) for (t in e.targets) pm.addOrUpdateActivity(exported(t.`package`, t.activity, true))
    }

    private fun exported(pkg: String, activity: String, exported: Boolean) = android.content.pm.ActivityInfo().also {
        it.packageName = pkg
        it.name = activity
        it.exported = exported
        it.applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = pkg }
    }

    /** Gives [pkg] a launcher activity, as a real emulator has. */
    private fun launcherActivity(pkg: String) {
        val pm = shadowOf(app.packageManager)
        val main = ComponentName(pkg, "$pkg.Main")
        pm.addActivityIfNotPresent(main)
        pm.addIntentFilterForActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    /** Every emulator in the registry, as the choice of a system that uses it. */
    private val perEmulator get() = registry.systems.flatMap { s -> s.emulators.map { s.id to it } }.distinctBy { it.second.emulator }

    private fun start(game: Game, choice: EmulatorChoice? = null, startOver: Boolean = false, with: EmulatorLauncher = launcher()): Intent {
        val before = context.starts.size
        val result = with.launch(game, choice, startOver = startOver)
        assertTrue("$result", result is LaunchResult.Launched)
        assertEquals(before + 1, context.starts.size)
        return context.starts.last()
    }

    private fun gameIn(system: String, choice: EmulatorChoice) =
        if (choice.emulator == "gamenative") game(system).copy(uri = steamId()) else game(system)

    /** GameNative reads the app id from the file. */
    private fun steamId(): String = java.io.File(app.cacheDir, "Game.steam").apply { writeText("440\n") }.let { android.net.Uri.fromFile(it).toString() }

    private fun packageOf(emulator: String) = registry.emulator(emulator)!!.targets.first().`package`

    @Test fun `every emulator - New carries the JSON flags, Continue neither clear flag, Start over both`() {
        assertEquals("every registry entry is covered", registry.emulators.map { it.id }.toSet(), perEmulator.map { it.second.emulator }.toSet())
        for ((system, choice) in perEmulator) {
            val def = registry.emulator(choice.emulator)!!
            if (def.resume == "front") launcherActivity(packageOf(def.id))
            val g = gameIn(system, choice)
            val fresh = start(g, choice)
            val wanted = (if ("CLEAR_TASK" in def.launch.flags) Intent.FLAG_ACTIVITY_CLEAR_TASK else 0) or
                (if ("CLEAR_TOP" in def.launch.flags) Intent.FLAG_ACTIVITY_CLEAR_TOP else 0)
            assertEquals("${def.id} new", wanted, fresh.flags and clearFlags)
            val again = start(g, choice)
            assertEquals("${def.id} continue", 0, again.flags and clearFlags)
            assertTrue("${def.id} continue", again.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
            if (def.resume != "front") same(fresh, again)
            assertEquals("${def.id} start over", clearFlags, start(g, choice, startOver = true).flags and clearFlags)
        }
    }

    /** Same component, action, data and extras: only the flags may differ. */
    private fun same(a: Intent, b: Intent) {
        assertTrue("${a.toUri(0)} vs ${b.toUri(0)}", a.filterEquals(b))
        assertEquals(a.extras?.keySet()?.sorted()?.map { "$it=${a.extras?.get(it)}" }, b.extras?.keySet()?.sorted()?.map { "$it=${b.extras?.get(it)}" })
    }

    @Test fun `the flags the plan adds are in the registry`() {
        for (id in listOf("dolphin", "cemu", "xendroid", "duckstation", "nethersx2", "azahar")) {
            assertEquals(id, listOf("CLEAR_TASK", "CLEAR_TOP"), registry.emulator(id)!!.launch.flags)
        }
        assertEquals(listOf("dolphin", "cemu"), registry.emulators.filter { it.closeToSwitch }.map { it.id })
        assertEquals(listOf("eden"), registry.emulators.filter { it.resume == "front" }.map { it.id })
        assertEquals(listOf("gamenative"), registry.emulators.filterNot { it.canStartOver }.map { it.id })
    }

    @Test fun `Eden comes back with its launcher intent and no ROM`() {
        val pkg = packageOf("eden")
        launcherActivity(pkg)
        val g = game("switch")
        assertNotNull(start(g).data)
        val back = start(g)
        assertNull("no ROM: Eden would reload it", back.data)
        assertEquals(Intent.ACTION_MAIN, back.action)
        assertTrue(back.categories.contains(Intent.CATEGORY_LAUNCHER))
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        assertEquals(flags, back.flags and (flags or clearFlags))
    }

    @Test fun `Eden with no launcher activity is started anew`() {
        val g = game("switch")
        start(g)
        assertNotNull(start(g).data)
    }

    @Test fun `another game in the same emulator takes its place, another emulator does not`() {
        val a = game("gba", 1); val b = game("gba", 2); val c = game("gc")
        start(a); start(c)
        assertEquals(setOf(a.stableKey, c.stableKey), open.open.value.keys)
        start(b)
        assertEquals(setOf(b.stableKey, c.stableKey), open.open.value.keys)
        // Going back to the first starts it afresh.
        assertEquals(StartKind.New, kindOf(a))
    }

    private fun kindOf(g: Game, choice: EmulatorChoice? = null) = (launcher().prepare(g, choice) as EmulatorLauncher.Prepared.Go).ready.kind

    @Test fun `a reboot, an update or an uninstall closes the game`() {
        val g = game("gba")
        val pkg = packageOf("retroarch")
        for (change in listOf<() -> Unit>({ boot++ }, { updated[pkg] = 2L }, { updated[pkg] = null })) {
            updated.clear()
            start(g)
            assertTrue(g.stableKey in open.open.value)
            change()
            open.refresh()
            assertTrue("dropped", open.open.value.isEmpty())
            assertNull("removed from storage", open.record(pkg))
            assertFalse(launcher().continues(g))
        }
    }

    @Test fun `A goes back to the emulator and package the game is open in`() {
        val g = game("psx")
        val other = registry.system("psx")!!.emulators[1]
        start(g, other)
        val ready = (launcher().prepare(g) as EmulatorLauncher.Prepared.Go).ready
        assertEquals(other.emulator, ready.emulator.id)
        assertEquals(StartKind.Continue, ready.kind)
        assertTrue(launcher().continues(g))
        assertTrue("Y with the same core is Continue", launcher().continues(g, other))
        assertFalse(launcher().continues(g, registry.system("psx")!!.emulators[0]))
        assertFalse("another core is New", launcher().continues(g, other.copy(vars = mapOf("core" to "x"))))
    }

    @Test fun `the package the game is open in is kept when a preferred one is installed later`() {
        val targets = registry.emulator("retroarch")!!.targets.map { it.`package` }
        val pm = shadowOf(app.packageManager)
        for (t in registry.emulator("retroarch")!!.targets.dropLast(1)) pm.removeActivity(ComponentName(t.`package`, t.activity))
        val g = game("gba")
        start(g)
        assertEquals(targets.last(), context.starts.last().component!!.packageName)
        install()
        assertEquals(targets.last(), start(g).component!!.packageName)
    }

    @Test fun `a refused, failed or cancelled start writes nothing and closes nothing`() {
        // Cancelled: prepare alone, as when B stops the animation.
        launcher().prepare(game("gc"))
        context.refuse = { true }
        assertTrue(launcher().launch(game("gba")) is LaunchResult.Failed)
        // Refused: nothing installed.
        shadowOf(app.packageManager).let { pm -> registry.emulator("cemu")!!.targets.forEach { pm.addActivityIfNotPresent(ComponentName(it.`package`, it.activity)); pm.removeActivity(ComponentName(it.`package`, it.activity)) } }
        assertTrue(launcher().launch(game("wiiu")) is LaunchResult.NotInstalled)
        assertTrue(open.open.value.isEmpty())
        assertTrue("$closed", closed.isEmpty())
    }

    @Test fun `a Continue that throws is tried once more as a new start, closing nothing`() {
        val g = game("gc")
        start(g)
        closed.clear()
        context.starts.clear()
        var tries = 0
        context.refuse = { tries++; it.flags and clearFlags == 0 }
        assertTrue(launcher().launch(g) is LaunchResult.Launched)
        assertEquals(2, tries)
        assertEquals(clearFlags, context.starts.single().flags and clearFlags)
        assertTrue("the emulator holds this game", closed.isEmpty())
        context.refuse = { true }
        assertTrue(launcher().launch(g) is LaunchResult.Failed)
        assertTrue(closed.isEmpty())
    }

    @Test fun `a switch or a Start over that Android would refuse closes nothing`() {
        start(game("gc", 1))
        closed.clear()
        val target = registry.emulator("dolphin")!!.targets.first()
        shadowOf(app.packageManager).addOrUpdateActivity(exported(target.`package`, target.activity, false))
        context.refuse = { true }
        assertTrue(launcher().launch(game("gc", 2)) is LaunchResult.Failed)
        assertTrue(launcher().launch(game("gc", 1), startOver = true) is LaunchResult.Failed)
        assertTrue("$closed", closed.isEmpty())
    }

    @Test fun `once the emulator is closed, a start that then fails leaves nothing saying Continue there`() {
        start(game("gc", 1))
        closed.clear()
        context.refuse = { true }
        assertTrue(launcher().launch(game("gc", 2)) is LaunchResult.Failed)
        assertEquals(listOf(packageOf("dolphin")), closed)
        assertTrue(OpenGames(app).open.value.isEmpty())
    }

    /** As [game], listed under another tree: the ROM folder was picked again. */
    private fun repicked(system: String) = game(system).let { it.copy(uri = it.uri.replace("tree/primary%3Aroms", "tree/primary%3A")) }

    @Test fun `after the ROM folder is picked again, Continue sends what the game was started with`() {
        launcherActivity(packageOf("eden"))
        for (system in listOf("gc", "psp", "wiiu", "n3ds", "ps2", "switch")) {
            val first = start(game(system))
            closed.clear()
            val again = start(repicked(system))
            assertEquals(system, 0, again.flags and clearFlags)
            assertTrue("$system: ${again.data}", system == "switch" || again.filterEquals(first))
            assertEquals(system, first.extras?.keySet()?.sorted()?.map { "${first.extras?.get(it)}" }.takeIf { system != "switch" }, again.extras?.keySet()?.sorted()?.map { "${again.extras?.get(it)}" }.takeIf { system != "switch" })
            assertTrue(system, closed.isEmpty())
            assertEquals("still remembered as started", StartKind.Continue, kindOf(repicked(system)))
        }
        // Start over uses the folder as it is now.
        assertTrue(start(repicked("psp"), startOver = true).data.toString().contains("tree/primary%3A/"))
    }

    @Test fun `with the earlier folder's permission gone, Continue goes back without it`() {
        start(game("psp"))
        context.starts.clear()
        context.refuse = { it.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0 }
        assertTrue(launcher().launch(repicked("psp")) is LaunchResult.Launched)
        val sent = context.starts.single()
        assertEquals(0, sent.flags and (clearFlags or Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
        assertNull(sent.clipData)
    }

    @Test fun `after the emulator is opened as an app, the next Continue puts the game back on top`() {
        val g = game("gba")
        start(g)
        assertEquals(0, start(g).flags and Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        open.openedAsApp(packageOf("retroarch"))
        assertTrue(g.stableKey in open.open.value)
        assertTrue(start(g).flags and Intent.FLAG_ACTIVITY_REORDER_TO_FRONT != 0)
        assertEquals("only the next one", 0, start(g).flags and Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
    }

    @Test fun `with nothing remembered, a switching emulator is closed before a new start`() {
        for (system in listOf("gc", "wiiu")) {
            closed.clear()
            start(game(system))
            assertEquals(system, 1, closed.size)
        }
    }

    @Test fun `neither Eden nor Dolphin is reordered after being opened as an app`() {
        launcherActivity(packageOf("eden"))
        for ((system, emulator) in listOf("switch" to "eden", "gc" to "dolphin")) {
            val g = game(system)
            start(g)
            open.openedAsApp(packageOf(emulator))
            assertEquals(emulator, 0, start(g).flags and Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
    }

    @Test fun `with the earlier folder's permission gone for good, the new start uses the folder as it is now`() {
        start(game("psp"))
        context.starts.clear()
        context.refuse = { it.data.toString().contains("tree/primary%3Aroms") }
        assertTrue(launcher().launch(repicked("psp")) is LaunchResult.Launched)
        assertTrue(context.starts.single().data.toString().contains("tree/primary%3A/"))
        assertEquals(repicked("psp").uri, open.records.single().uri)
    }

    @Test fun `a game that would be started anew does not count as Continue`() {
        val g = game("gba")
        start(g)
        assertTrue(launcher().continues(g))
        open.save(open.records.single().copy(signature = "other"))
        assertFalse(launcher().continues(g))
    }

    @Test fun `a template that reads the ROM file is not read to answer Continue`() {
        val (system, choice) = perEmulator.first { it.second.emulator == "gamenative" }
        val g = gameIn(system, choice)
        start(g)
        java.io.File(app.cacheDir, "Game.steam").writeText("570\n") // reading it would say this is a new start
        assertTrue(launcher().continues(g))
    }

    @Test fun `only a changed launch template drops a remembered game, not its flags`() {
        start(game("gba"))
        val launch = registry.emulator("retroarch")!!.launch
        open.dropOutdated { launch.copy(flags = listOf("CLEAR_TOP")).template() }
        assertEquals(1, open.records.size)
        open.dropOutdated { launch.copy(action = "changed").template() }
        assertTrue(open.open.value.isEmpty())
    }

    @Test fun `only a switching New start and Start over close the emulator, and a refusal is swallowed`() {
        val wii = game("gc"); val gba = game("gba")
        start(gba); start(gba); start(game("gba", 2)); start(gba)
        assertTrue("RetroArch is never closed for a start", closed.isEmpty())
        start(game("gc", 2))
        assertEquals("Dolphin may hold a game Wii-S never saw", listOf(packageOf("dolphin")), closed)
        closed.clear()
        start(wii)
        assertEquals(listOf(packageOf("dolphin")), closed)
        start(wii)
        assertEquals("not for Continue", 1, closed.size)
        start(gba, startOver = true)
        assertEquals(packageOf("retroarch"), closed.last())
        val refusing = launcher { throw SecurityException("no") }
        start(wii, startOver = true, with = refusing)
    }

    @Test fun `what is open survives a new process, and bad data means nothing open`() {
        val g = game("gba")
        start(g)
        assertEquals(setOf(g.stableKey), store().open.value.keys)
        prefs.edit().putString("com.retroarch.aarch64", "{not json").putInt("junk", 3).commit()
        assertTrue(store().open.value.isEmpty())
    }

    @Test fun `wiis_open is left out of backups and device transfers`() {
        val xml = java.io.File("src/main/res/xml/data_extraction_rules.xml").readText()
        assertTrue("wiis_open.xml" in xml.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>"))
        assertTrue("wiis_open.xml" in xml.substringAfter("<device-transfer>").substringBefore("</device-transfer>"))
    }

    @Test fun `the report says how each emulator resumes, with no game in it`() {
        val g = game("gba")
        start(g)
        val diagnostics = EmulatorDiagnostics(app, registry, open)
        val before = diagnostics.report(diagnostics.run())
        assertTrue(before, "resume intent, game remembered: yes" in before)
        assertTrue(before, "resume front, game remembered: no" in before)
        assertTrue(before, "launch mode standard" in before)
        assertTrue(before, "Don't keep activities: off" in before)
        assertFalse(before, "Game1" in before || "Game 1" in before || "roms" in before)
        Settings.Global.putInt(app.contentResolver, Settings.Global.ALWAYS_FINISH_ACTIVITIES, 1)
        assertTrue("Don't keep activities: on" in diagnostics.report(diagnostics.run()))
    }

    @Test fun `a Continue intent never clears, whatever the spec says`() {
        val spec = (launcher().prepare(game("gc")) as EmulatorLauncher.Prepared.Go).ready.spec
        assertTrue(spec.clearTask && spec.clearTop)
        assertEquals(0, spec.toIntent(StartKind.Continue).flags and clearFlags)
    }
}
