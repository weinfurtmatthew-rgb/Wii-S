package app.wiis.launcher.screenshots

import android.content.ComponentName
import android.os.Process
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsActions
import androidx.core.view.ViewCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.EmulatorChoice
import app.wiis.emulator.Game
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.home.DockPicker
import app.wiis.launcher.home.DockPickerDialog
import app.wiis.launcher.home.EmulatorOption
import app.wiis.launcher.home.EmulatorPicker
import app.wiis.launcher.home.EmulatorPickerDialog
import app.wiis.system.DeviceStatus
import app.wiis.launcher.graph
import app.wiis.system.AppEntry
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What Android's screen reader is really given (its node provider, not the semantics tree) behind a popup over Home. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class NewLookScreenReaderTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<WiisApplication>()

    @After fun close() { context.graph.shared.closeSettings() }

    private fun dockShownToAScreenReader(popup: SettingsPopup?): List<String> =
        given(popup, settingsOpen = true).filter { it in listOf("Music", "Camera", "Files", "Jump back in") }

    /** Everything Android's screen reader is given. [over] is drawn over Home, as the route draws the pickers. */
    private fun given(popup: SettingsPopup?, settingsOpen: Boolean, picker: EmulatorPicker? = null, dockPicker: DockPicker? = null): List<String> {
        val manager = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        shadowOf(manager).setEnabled(true)
        shadowOf(manager).setTouchExplorationEnabled(true)
        val graph = context.graph
        val dock = listOf("Music", "Camera", "Files").map { AppEntry(it, ComponentName("sample.${it.lowercase()}", "sample.Main"), Process.myUserHandle()) }
        if (settingsOpen) graph.shared.openSettings(SettingsRoute("thor", "storage").copy(popup = popup))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            val spec by graph.themes.spec.collectAsState()
            val route by graph.shared.settings.collectAsState()
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                HeroHomeScreen(
                    HomeUiState(library = LibraryStatus.Ready, dock = dock, settings = route, picker = picker, dockPicker = dockPicker),
                    DeviceStatus(batteryPercent = 76, online = true, wifi = true), NoHero,
                ) { r, close -> SettingsScreen(r, onClose = close, onPickRomFolder = {}) }
                picker?.let { EmulatorPickerDialog(it, {}, {}) }
                dockPicker?.let { DockPickerDialog(it, null, {}, {}) }
            }
        }
        repeat(40) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        val root = compose.onRoot().fetchSemanticsNode()
        val view = (root.root as ViewRootForTest).view
        val provider = ViewCompat.getAccessibilityDelegate(view)!!.getAccessibilityNodeProvider(view)!!
        val given = mutableListOf<String>()
        fun walk(n: SemanticsNode) {
            val words = n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            val info = provider.createAccessibilityNodeInfo(n.id)
            if (info != null && info.isVisibleToUser) given += words
            n.children.forEach(::walk)
        }
        walk(root)
        println("GIVEN popup=$popup: $given")
        return given
    }

    @Test fun aPickerHidesEverythingBehindIt() {
        val game = Game("sample:gba/a", "sample", "a", "Star Courier", "a.rom", "gba", 1)
        val words = given(null, settingsOpen = false, EmulatorPicker(game, listOf(EmulatorOption(EmulatorChoice("e1"), "Emulator 1", true))))
        if ("Quick settings" in words) {
            // What a screen reader's double tap on it does.
            compose.onNodeWithContentDescription("Quick settings").performSemanticsAction(SemanticsActions.OnClick)
            repeat(40) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
            println("GIVEN after double tap: panes " + compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).fetchSemanticsNodes().map { it.config[SemanticsProperties.PaneTitle] })
        }
        assertTrue("given: $words", words.toSet() == setOf("Play Star Courier with\u2026", "Emulator 1", "Cancel"))
    }

    @Test fun aSettingsPopupOverHomeHidesHomesDock() {
        val given = dockShownToAScreenReader(SettingsPopup.Confirm("storage.clearArt"))
        assertTrue("Home behind the popup is given to the screen reader: $given", given.isEmpty())
    }

    private val pickerGame = Game("sample:gba/a", "sample", "a", "Star Courier", "a.rom", "gba", 1)
    private val emulator = EmulatorPicker(pickerGame, listOf(EmulatorOption(EmulatorChoice("e1"), "Emulator 1", true)))
    private val emulatorOnly = setOf("Play Star Courier with\u2026", "Emulator 1", "Cancel")

    @Test fun aDockPickerHidesEverythingBehindIt() {
        val apps = listOf(AppEntry("Alpha", ComponentName("sample.alpha", "sample.Main"), Process.myUserHandle()))
        val words = given(null, settingsOpen = false, dockPicker = DockPicker(0, apps))
        assertTrue("given: $words", words.toSet() == setOf("App for this spot", "Alpha", "Cancel"))
    }

    @Test fun aPickerOverSettingsHidesEverythingBehindIt() {
        val words = given(null, settingsOpen = true, picker = emulator)
        assertTrue("given: $words", words.toSet() == emulatorOnly)
    }

    @Test fun aPickerOverASettingsPopupHidesEverythingBehindIt() {
        val words = given(SettingsPopup.Confirm("storage.clearArt"), settingsOpen = true, picker = emulator)
        assertTrue("given: $words", words.toSet() == emulatorOnly)
    }

    private object NoHero : HeroActions by NoHeroActionsProxy
}

private val NoHeroActionsProxy: HeroActions = java.lang.reflect.Proxy.newProxyInstance(
    HeroActions::class.java.classLoader, arrayOf(HeroActions::class.java),
) { _, method, _ -> if (method.returnType == Boolean::class.javaPrimitiveType) false else null } as HeroActions
