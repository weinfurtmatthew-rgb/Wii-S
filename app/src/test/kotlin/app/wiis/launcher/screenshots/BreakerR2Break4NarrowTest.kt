@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package app.wiis.launcher.screenshots

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeModel
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.Section
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import app.wiis.system.DeviceStatus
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
 * Breaker, round 2, fourth pass (f286564): the Jump back in card on a narrow top screen (420 dp, as a larger
 * display size gives), with pinned games and large text. At 2× the name and the chip spill out of the card's
 * glass panel: the pinned row shortens the card, and the chip drops below the name at this width.
 * The 2× test with pins fails until that is fixed; the others hold.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w420dp-h468dp-land-xhdpi")
class BreakerR2Break4NarrowTest {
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
        val file = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots", "r2-break4-home-narrow-${scale}x-pins${state.pinned.size}.png")
        file.parentFile?.mkdirs()
        compose.onRoot().captureRoboImage(file.path)
    }

    /**
     * The name, its "Played" line and the chip lie inside the card's glass panel: the card less its 10 dp
     * inset (20 px on the xhdpi qualifier). Text that spills out of the panel draws over the card's edge.
     */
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

    @Test fun jumpBackInsideItsPanelAt1x() { renderHome(homeState(pins), 1f); assertJumpBackInsideCard("narrow 1x, pins") }
    @Test fun jumpBackInsideItsPanelAt13x() { renderHome(homeState(pins), 1.3f); assertJumpBackInsideCard("narrow 1.3x, pins") }
    @Test fun jumpBackInsideItsPanelAt13xWithoutPins() { renderHome(homeState(emptyList()), 1.3f); assertJumpBackInsideCard("narrow 13x, no pins") }
    @Test fun jumpBackInsideItsPanelAt13xWithPins() { renderHome(homeState(pins), 1.3f); assertJumpBackInsideCard("narrow 13x, pins") }
}
