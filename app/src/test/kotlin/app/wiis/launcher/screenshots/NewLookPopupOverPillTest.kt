package app.wiis.launcher.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.ui.HINT_PILL_TAG
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Check 13: every choice popup, cards or list, stops 8 dp above the Settings hint pill, and every option is
 * reached whole. On the Thor's top screen and the narrow size, at three text sizes.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class NewLookPopupOverPillTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val out = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @After fun close() { graph.shared.closeSettings(); RuntimeEnvironment.setFontScale(1f) }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle() }

    private val choices = listOf(
        Triple("theme.appearance", "wiis", "theme"), Triple("time.clock", "thor", "time"), Triple("motion.level", "wiis", "clock"),
        Triple("launch.anim", "wiis", "clock"), Triple("screen.timeout", "thor", "screen"), Triple("bottom.method", "wiis", "bottom"),
        Triple("home.mode", "thor", "controllers"),
    )

    private fun everyChoice(size: String, scale: Float) {
        RuntimeEnvironment.setFontScale(scale)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            val spec by graph.themes.spec.collectAsState()
            val route by graph.shared.settings.collectAsState()
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { route?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) } }
            }
        }
        val wrong = mutableListOf<String>()
        for ((id, card, row) in choices) {
            graph.shared.openSettings(SettingsRoute(card, row)); repeat(2) { settle() }
            graph.shared.openSettings(SettingsRoute(card, row).copy(popup = SettingsPopup.Choice(id, null))); repeat(3) { settle() }
            fun popups() = compose.onAllNodes(hasTestTag("popup")).fetchSemanticsNodes()
            if (popups().size != 1) { wrong += "$id: ${popups().size} popups"; graph.shared.closeSettings(); settle(); continue }
            fun look(step: String) {
                val box = popups().single().boundsInRoot
                val pill = compose.onAllNodes(hasTestTag(HINT_PILL_TAG), useUnmergedTree = true).fetchSemanticsNodes().singleOrNull()
                // Behind a popup the pill is dropped from the semantics tree, so its place is read before (below).
                if (pill != null) pillTop = pill.boundsInRoot.top
                if (box.bottom > pillTop - 16f + 1f) wrong += "$id $step: popup ends at ${box.bottom}, pill starts at $pillTop"
                if (box.top < 0f) wrong += "$id $step: popup starts at ${box.top}"
                val f = compose.onAllNodes(isFocused()).fetchSemanticsNodes().singleOrNull()
                // A tall card may fade under the title (the approved card rule), so only list rows must be whole in height.
                val cut = f != null && id !in cardIds && f.boundsInRoot.height < f.size.height - 1.5f
                if (f == null || cut || f.boundsInRoot.width < f.size.width - 1.5f) wrong += "$id $step: the focused option is not whole (${f?.boundsInRoot?.height} of ${f?.size?.height})"
                else if (f.boundsInRoot.bottom > box.bottom + 1f) wrong += "$id $step: the focused option runs past the popup"
            }
            pillTop = 0f
            look("open")
            compose.onRoot().captureRoboImage(File(out, "tester-pill-$size-$scale-$id.png").path)
            val count = compose.onAllNodes(isFocusable().and(hasAnyAncestor(hasTestTag("popup")))).fetchSemanticsNodes().size
            for (k in listOf(Key.DirectionDown, Key.DirectionRight, Key.DirectionUp, Key.DirectionLeft)) repeat(maxOf(count, 6)) {
                compose.onNode(isFocused()).performKeyInput { pressKey(k) }; settle(); look("$k ${it + 1}")
            }
            graph.shared.closeSettings(); repeat(2) { settle() }
        }
        assertTrue(wrong.distinct().joinToString("\n"), wrong.isEmpty())
    }

    private var pillTop = 0f
    private val cardIds = setOf("theme.appearance", "motion.level", "launch.anim", "home.mode")

    @Test fun thor() = everyChoice("thor", 1f)
    @Test fun thorAt115() = everyChoice("thor", 1.15f)
    @Test fun thorAt13() = everyChoice("thor", 1.3f)
    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun narrow() = everyChoice("narrow", 1f)
    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun narrowAt115() = everyChoice("narrow", 1.15f)
    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun narrowAt13() = everyChoice("narrow", 1.3f)
}
