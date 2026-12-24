package app.wiis.launcher.screenshots

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.PreviewSystemControls
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** Settings panes changed in round 1, at large text: what they say is whole (needs -Pscreenshots, for the real font). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class PolishR1SettingsTextBreakTest {
    @get:Rule val compose = createComposeRule()

    private fun securityPatchNameIsWhole(scale: Float, locale: Locale) = isWhole("help" to "about", "Security patch", scale, locale)

    private fun isWhole(row: Pair<String, String>, text: String, scale: Float, locale: Locale) {
        val before = Locale.getDefault()
        Locale.setDefault(locale)
        try {
            val graph = ApplicationProvider.getApplicationContext<WiisApplication>().graph
            graph.shared.openSettings(SettingsRoute(row.first, row.second))
            compose.mainClock.autoAdvance = false
            compose.setContent {
                val inputMode = LocalInputModeManager.current
                var ready by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
                if (ready) {
                    val spec by graph.themes.spec.collectAsState()
                    val d = LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                        WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                            CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
                                val r by graph.shared.settings.collectAsState()
                                r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                            }
                        }
                    }
                }
            }
            repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
            val layout = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layout)
            val l = layout.first()
            val cut = l.hasVisualOverflow || (0 until l.lineCount).any { l.isLineEllipsized(it) }
            assertFalse("\"$text\" is cut at ${scale}x in $locale", cut)
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test fun `en-US at 1x`() = securityPatchNameIsWhole(1f, Locale.US)
    @Test fun `en-US at 13x`() = securityPatchNameIsWhole(1.3f, Locale.US)
    @Test fun `es-ES at 1_3x`() = securityPatchNameIsWhole(1.3f, Locale("es", "ES"))

    @Test fun `the bottom screen's line at 13x`() = isWhole("wiis" to "bottom", "Turning it on also undoes", 1.3f, Locale.US)
}
