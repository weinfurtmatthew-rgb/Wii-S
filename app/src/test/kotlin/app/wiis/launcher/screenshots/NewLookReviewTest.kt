package app.wiis.launcher.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.emulator.EmulatorChoice
import app.wiis.emulator.Game
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.EmulatorOption
import app.wiis.launcher.home.EmulatorPicker
import app.wiis.launcher.home.EmulatorPickerDialog
import app.wiis.launcher.home.NameEntry
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The new look's popups: the ring round a name field, the pickers' edges, the trimmed choice list, what a screen reader gets. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class NewLookReviewTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val out = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @After fun close() { graph.shared.closeSettings(); graph.setAppearance("system"); RuntimeEnvironment.setFontScale(1f) }

    private fun show(dark: Boolean, content: @androidx.compose.runtime.Composable () -> Unit) {
        graph.setAppearance(if (dark) "dark" else "light")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { content() }
            }
        }
        repeat(30) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle() }
    }

    private fun shot(name: String): android.graphics.Bitmap {
        val file = File(out, "$name.png")
        compose.onRoot().captureRoboImage(file.path)
        return android.graphics.BitmapFactory.decodeFile(file.path)
    }

    private fun popup() = compose.onNodeWithTag("popup").fetchSemanticsNode()

    // ---- The ring round a popup's text field -------------------------------------------------------

    /** The pixels left of the focused name field, at mid height, from its edge outwards. */
    private fun besideField(dark: Boolean): List<Int> {
        show(dark) { NameEntry("New collection", "Racing", {}, {}) }
        val field = compose.onNodeWithText("Racing").fetchSemanticsNode().boundsInRoot
        val bitmap = shot("newlook-field-ring${if (dark) "-dark" else ""}")
        return (1..8).map { bitmap.getPixel(field.left.toInt() - it, field.center.y.toInt()) }
    }

    @Test fun aFocusedFieldWearsTheRingAndItsLine() {
        val px = besideField(false)
        val said = px.joinToString { Integer.toHexString(it) }
        assertTrue(said, px[0] == 0xFF23212D.toInt() && px[1] == 0xFF23212D.toInt())
        assertTrue(said, px.subList(3, 8).all { it == 0xFF3FD39A.toInt() })
    }

    @Test fun aFocusedFieldWearsTheRingInDarkMode() {
        val px = besideField(true)
        assertTrue(px.joinToString { Integer.toHexString(it) }, px.none { it == 0xFF23212D.toInt() } && px[4] == 0xFF3FD39A.toInt())
    }

    // ---- The pickers' edges ------------------------------------------------------------------------

    private fun picker(dark: Boolean) {
        val game = Game("sample:gba/a", "sample", "a", "Star Courier", "a.rom", "gba", 1)
        val options = (1..3).map { EmulatorOption(EmulatorChoice("e$it"), "Emulator $it", true) }
        show(dark) {
            Box(Modifier.fillMaxSize().clickable {}) { androidx.compose.material3.Text("Behind") }
            EmulatorPickerDialog(EmulatorPicker(game, options), {}, {})
        }
    }

    @Test fun rowsAndCancelEndWhereThePopupsPaddingDoes() {
        picker(false)
        shot("newlook-picker-edges")
        val box = popup().boundsInRoot
        val rows = compose.onAllNodes(isFocusable().and(hasAnyAncestor(hasTestTag("popup")))).fetchSemanticsNodes()
            .map { it.boundsInRoot }.filter { it.height > 40f }
        val cancel = compose.onNodeWithText("Cancel").fetchSemanticsNode().boundsInRoot
        for (row in rows.filter { it.width > box.width / 2 }) {
            assertEquals("left of $row in $box", box.left + 36f, row.left, 2f)
            assertEquals("right of $row in $box", box.right - 36f, row.right, 2f)
        }
        assertEquals(box.right - 36f, cancel.right, 2f)
    }

    @Test fun rowsAndCancelInDarkMode() { picker(true); shot("newlook-picker-edges-dark") }

    // ---- What a screen reader gets -----------------------------------------------------------------

    @Test fun aPickerIsNamedAndGoneThroughAsOneGroup() {
        picker(false)
        val config = popup().config
        assertEquals("Play Star Courier with…", config[SemanticsProperties.PaneTitle])
        assertTrue(config[SemanticsProperties.IsTraversalGroup])
    }

    @Test fun behindASettingsPopupThereIsNothingToRead() {
        graph.shared.openSettings(SettingsRoute("thor", "storage").copy(popup = SettingsPopup.Confirm("storage.clearArt")))
        show(false) {
            val r by graph.shared.settings.collectAsState()
            r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
        }
        assertEquals("Clear box art?", popup().config[SemanticsProperties.PaneTitle])
        compose.onNodeWithText("Cancel").assertExists()
        // The list's row behind the popup.
        compose.onNode(hasText("Bluetooth")).assertDoesNotExist()
    }

    // ---- The choice list is only as tall as its whole rows -----------------------------------------

    private fun choiceList(dark: Boolean) {
        RuntimeEnvironment.setFontScale(1.3f)
        graph.shared.openSettings(SettingsRoute("thor", "screen").copy(popup = SettingsPopup.Choice("screen.timeout", "120000")))
        show(dark) {
            val r by graph.shared.settings.collectAsState()
            r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
        }
        val box = popup().boundsInRoot
        val all = compose.onAllNodes(isFocusable().and(hasAnyAncestor(hasTestTag("popup")))).fetchSemanticsNodes()
        val whole = all.filter { it.boundsInRoot.height >= it.size.height - 1 && it.boundsInRoot.bottom <= box.bottom }.map { it.boundsInRoot }
        shot("newlook-choice-list-trimmed${if (dark) "-dark" else ""}")
        assertTrue("the list does not overflow: ${whole.size} rows", whole.size < 6)
        val under = box.bottom - whole.maxOf { it.bottom }
        assertTrue("a band of $under px under the last whole row (padding is 36)", under <= 40f)
    }

    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun theChoiceListHasNoBlankBand() = choiceList(false)
    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun theChoiceListHasNoBlankBandInDarkMode() = choiceList(true)

    /** Six options: the list, which stops 8 dp short of the hint pill as the cards do, with whole rows. */
    private fun choiceListClearsThePill(scale: Float) {
        RuntimeEnvironment.setFontScale(scale)
        graph.shared.openSettings(SettingsRoute("thor", "screen").copy(popup = SettingsPopup.Choice("screen.timeout", "120000")))
        show(false) {
            val r by graph.shared.settings.collectAsState()
            r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
        }
        shot("newlook-choice-list-over-pill-${if (scale > 1f) "13x" else "1x"}")
        val box = popup().boundsInRoot
        val pill = compose.onNodeWithTag(app.wiis.launcher.ui.HINT_PILL_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("the popup ends at ${box.bottom}, the hint pill starts at ${pill.top}", box.bottom <= pill.top - 16f + 1f)
        assertTrue("and starts on the screen: ${box.top}", box.top >= 0f)
        compose.onAllNodes(isFocusable().and(hasAnyAncestor(hasTestTag("popup")))).fetchSemanticsNodes()
            .map { it.boundsInRoot to it.size.height }
            .filter { it.first.height > 0f && it.first.bottom <= box.bottom }
            .also { rows -> assertTrue("a row shows", rows.isNotEmpty()) }
    }

    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun aLongChoiceListStopsAboveTheHintPill() = choiceListClearsThePill(1f)
    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun aLongChoiceListStopsAboveTheHintPillAtLargeText() = choiceListClearsThePill(1.3f)
}
