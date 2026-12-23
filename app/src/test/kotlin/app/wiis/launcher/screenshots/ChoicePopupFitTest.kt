package app.wiis.launcher.screenshots

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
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

/**
 * The choice popups' two layouts: cards while every word fits its card, else the list (641 dp wide at 2x, four options). Where the cards
 * stay and are taller than their row, the row opens at its very end.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class ChoicePopupFitTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    @After fun close() { graph.shared.closeSettings(); RuntimeEnvironment.setFontScale(1f); RuntimeEnvironment.setQualifiers("+w833dp-h468dp-land-xhdpi") }

    private val current = mapOf("theme.appearance" to "light", "time.clock" to "12", "motion.level" to "normal", "launch.anim" to "on", "bottom.method" to "window")

    private fun open(id: String, scale: Float, screen: String = "w833dp-h468dp", dark: Boolean = false) {
        RuntimeEnvironment.setQualifiers("+$screen-land-xhdpi")
        RuntimeEnvironment.setFontScale(scale)
        graph.setAppearance(if (dark) "dark" else "light")
        graph.shared.openSettings(SettingsRoute("wiis", "clock").copy(popup = SettingsPopup.Choice(id, current.getValue(id))))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val r by graph.shared.settings.collectAsState()
                r?.let { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) }
            }
        }
        repeat(40) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle(); Thread.sleep(5) }
    }

    /** Cards are tall; a list row is 44 dp (88 px). */
    private fun isList() = compose.onNode(isFocused(), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height < 120f

    private fun range() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true)
        .fetchSemanticsNodes().map { it.config[SemanticsProperties.VerticalScrollAxisRange] }.filter { it.maxValue() > 0f }

    private fun shot(name: String) {
        val dir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
        compose.onRoot().captureRoboImage(File(dir, "$name.png").path)
    }

    /** At the Thor's own width every popup with up to four options keeps its cards. */
    private fun cardsAt833(scale: Float) {
        val lists = current.keys.filter { id ->
            graph.shared.closeSettings()
            graph.shared.openSettings(SettingsRoute("wiis", "clock").copy(popup = SettingsPopup.Choice(id, current.getValue(id))))
            repeat(40) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle(); Thread.sleep(5) }
            isList()
        }
        assertEquals("lists at 833 dp, ${scale}x", emptyList<String>(), lists)
    }

    @Test fun `every popup keeps its cards at 833 dp, 1x`() { open("theme.appearance", 1f); cardsAt833(1f) }
    @Test fun `every popup keeps its cards at 833 dp, 1_3x`() { open("theme.appearance", 1.3f); cardsAt833(1.3f) }
    @Test fun `every popup keeps its cards at 833 dp, 2x`() { open("theme.appearance", 2f); cardsAt833(2f) }

    private fun list(dark: Boolean, screen: String) {
        open("theme.appearance", 2f, screen, dark)
        assertTrue("four cards cannot hold their words here", isList())
        shot("choice-fit-list-$screen-${if (dark) "dark" else "light"}")
        val popup = compose.onNode(hasTestTag("popup"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val bar = compose.onAllNodes(hasText("Back"), useUnmergedTree = true).fetchSemanticsNodes().maxOf { it.boundsInRoot.top }
        assertTrue("the popup ends at ${popup.bottom}, the hint bar starts at $bar", popup.bottom <= bar)
    }

    @Test fun `appearance at 641 dp and 2x is a list, light`() = list(false, "w641dp-h468dp")
    @Test fun `appearance at 641 dp and 2x is a list, dark`() = list(true, "w641dp-h468dp")
    @Test fun `on a short screen the list stays clear of the hint bar`() = list(false, "w641dp-h320dp")

    @Test fun `appearance at 641 dp and 1x keeps its cards`() { open("theme.appearance", 1f, "w641dp-h468dp"); assertTrue(!isList()) }

    /** Three cards still fit their words at 641 dp and 2x, and are taller than the row. */
    private fun opensAtEnd(id: String, dark: Boolean) {
        open(id, 2f, "w641dp-h468dp", dark)
        assertTrue("$id keeps its cards", !isList())
        shot("choice-fit-end-${id.substringBefore('.')}-${if (dark) "dark" else "light"}")
        val r = range().last()
        assertEquals("$id opens at the row's very end", r.maxValue(), r.value(), 0.5f)
    }

    @Test fun `launch at 641 dp and 2x opens at the card's end, light`() = opensAtEnd("launch.anim", false)
    @Test fun `launch at 641 dp and 2x opens at the card's end, dark`() = opensAtEnd("launch.anim", true)
}
