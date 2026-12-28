package app.wiis.launcher.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.SettingsTree
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.PreviewSystemControls
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** A Settings card shows as many whole rows as it did on 0.8.8: seven, and six at 1.3x. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class NewLookCardRowsTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val out = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @After fun close() { graph.shared.closeSettings(); RuntimeEnvironment.setFontScale(1f) }

    private fun settle() = repeat(25) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(3) }

    private fun wholeRows(scale: Float, expected: Int) {
        RuntimeEnvironment.setFontScale(scale)
        graph.setAppearance("light")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
                    Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) {
                        val r by graph.shared.settings.collectAsState()
                        r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                    }
                }
            }
        }
        for (card in SettingsTree.cards.filter { it.rows.size > 6 }) {
            graph.shared.openSettings(SettingsRoute(card.id, card.rows.first().id)); settle()
            val file = File(out, "newlook-cardrows-${card.id}-$scale.png")
            compose.onRoot().captureRoboImage(file.path)
            val picture = android.graphics.BitmapFactory.decodeFile(file.path)
            val texts = compose.onAllNodes(SemanticsMatcher("text") { it.config.getOrNull(SemanticsProperties.Text) != null }, useUnmergedTree = true).fetchSemanticsNodes()
            // A list draws nothing of a row it cannot show whole, though the row keeps its place: look for its ink.
            val whole = card.rows.filter { row ->
                texts.any { n ->
                    val b = n.boundsInRoot
                    n.config[SemanticsProperties.Text].joinToString { it.text }.startsWith(row.title) && b.left < picture.width / 3 &&
                        b.height >= n.size.height - 1.5f &&
                        (b.top.toInt() until b.bottom.toInt()).any { y -> (b.left.toInt() until b.right.toInt()).any { x -> android.graphics.Color.luminance(picture.getPixel(x, y)) < 0.15f } }
                }
            }
            assertEquals("${card.id} at ${scale}x shows ${whole.map { it.title }}", expected, whole.size)
        }
    }

    @Test fun sevenRows() = wholeRows(1f, 7)
    @Test fun sevenRowsAtMediumText() = wholeRows(1.15f, 7)
    @Test fun sixRowsAtLargeText() = wholeRows(1.3f, 6)
}
