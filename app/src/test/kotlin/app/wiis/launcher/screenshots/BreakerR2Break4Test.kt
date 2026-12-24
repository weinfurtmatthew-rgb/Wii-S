@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package app.wiis.launcher.screenshots

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.emulator.Game
import app.wiis.launcher.Focus
import app.wiis.launcher.graph
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeModel
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.Section
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.controls.LocalSettingsHost
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.settings.controls.PreviewSettingsHost
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import app.wiis.system.DeviceStatus
import app.wiis.system.controls.PreviewSystemControls
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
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
 * Breaker, round 2, fourth pass (f286564) at the Thor's own top-screen width (833 × 468 dp): the Jump back in
 * card with pinned games at 1×, 1.3× and 2×, and the bottom Details with a long name. Controls: these hold.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerR2Break4Test {
    @get:Rule val compose = createComposeRule()
    private val spec = ThemeSpec()

    private val noArt = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    @After fun reset() = RuntimeEnvironment.setFontScale(1f)

    private fun game(sys: String, title: String) = Game("sample:$sys/$title", "sample", title, title, "$title.rom", sys, 1)

    private val hero = game("nds", "Castlevania Dawn of Sorrow Deluxe Collector's Edition Remastered Anniversary")
    private val pins = listOf(
        game("gc", "Supercalifragilisticexpialidocious Adventure Quest"),
        game("ps2", "Kite Festival"),
        game("n64", "Pneumonoultramicroscopic Racers 3000"),
        game("gba", "ドラゴンクエストモンスターズテリーのワンダーランド"),
        game("nds", "Star Courier Extended Edition"),
        game("n3ds", "Lumen Island Remaster"),
    )
    private val names = mapOf("n64" to "Nintendo 64", "gba" to "Game Boy Advance", "nds" to "Nintendo DS", "n3ds" to "Nintendo 3DS", "gc" to "GameCube", "ps2" to "PlayStation 2")

    private fun homeState(pinned: List<Game>): HomeUiState {
        val library = listOf(hero) + pins
        val systems = HomeModel.systems(library, names, emptyMap(), spec.layout.systemOrder)
        return HomeUiState(
            section = Section.Games,
            library = LibraryStatus.Ready,
            apps = emptyList<AppEntry>(),
            hero = hero,
            heroPlayedMillis = (3 * 60 + 12) * 60_000L,
            pinned = pinned,
            systems = systems,
            allPreview = HomeModel.allTilePreview(hero, pinned, systems),
            systemSamples = HomeModel.systemSamples(library, { 0L }, { false }, hero),
            heroFocus = null,
            dock = emptyList<AppEntry>(),
        )
    }

    private fun settle() = repeat(30) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }

    private fun renderHome(state: HomeUiState, scale: Float) {
        RuntimeEnvironment.setFontScale(scale)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalImageSource provides noArt) {
                        HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), NoActions) { _, _ -> }
                    }
                }
            }
        }
        settle()
    }

    /** The name, "Played" line and chip lie inside the card's glass panel (the card less its 10 dp inset, 20 px at xhdpi). */
    private fun assertJumpBackInsideCard(tag: String) {
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val card = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.boundsInRoot }.filter { it != root }.maxBy { it.width * it.height }
        val panel = Rect(card.left + 20f, card.top + 20f, card.right - 20f, card.bottom - 20f)
        val outside = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes().mapNotNull { n ->
                val t = n.config[SemanticsProperties.Text].joinToString { it.text }
                val b = n.boundsInRoot
                when {
                    !(t.startsWith("Castlevania") || t.startsWith("Played") || t == "Jump back in") -> null
                    b.top >= panel.top - 0.5f && b.bottom <= panel.bottom + 0.5f && b.left >= panel.left - 0.5f && b.right <= panel.right + 0.5f -> null
                    else -> "'$t' at $b"
                }
            }
        assertTrue("$tag: glass panel at $panel, text outside it: $outside", outside.isEmpty())
    }

    @Test fun jumpBackInsideItsPanelAt1xWithPins() { renderHome(homeState(pins), 1f); assertJumpBackInsideCard("wide 1x, pins") }
    @Test fun jumpBackInsideItsPanelAt13xWithPins() { renderHome(homeState(pins), 1.3f); assertJumpBackInsideCard("wide 1.3x, pins") }
    @Test fun jumpBackInsideItsPanelAt2xWithPins() { renderHome(homeState(pins), 2f); assertJumpBackInsideCard("wide 2x, pins") }

    /** The bottom screen's Details: the name takes what the rest of the column leaves, so Pin stays on the screen. */
    private fun bottomDetails(scale: Float, tag: String) {
        RuntimeEnvironment.setFontScale(scale)
        val graph = ApplicationProvider.getApplicationContext<Application>().graph
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(
                    LocalSystemControls provides PreviewSystemControls(), LocalSettingsHost provides PreviewSettingsHost(),
                    LocalSettingsMotion provides MotionLevel.Off, LocalImageSource provides noArt,
                ) {
                    Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { app.wiis.launcher.companion.CompanionScreen() }
                }
            }
        }
        for (g in listOf(hero, pins[0], pins[3])) {
            graph.shared.setFocus(Focus.OnGame(g))
            settle()
            val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
            val pin = compose.onAllNodes(hasText("Pin"), useUnmergedTree = true).fetchSemanticsNodes().single()
            assertTrue("$tag: Pin for '${g.title}' is drawn at ${pin.boundsInRoot}, below the screen ${root.bottom}", pin.boundsInRoot.bottom <= root.bottom + 1)
        }
    }

    @Test fun bottomDetailsKeepPinOnScreenAt1x() = bottomDetails(1f, "bottom 1x")
    @Test fun bottomDetailsKeepPinOnScreenAt2x() = bottomDetails(2f, "bottom 2x")
}
