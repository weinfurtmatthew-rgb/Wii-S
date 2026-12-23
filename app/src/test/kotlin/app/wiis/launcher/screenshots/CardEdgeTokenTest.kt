package app.wiis.launcher.screenshots

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.companion.CompanionScreen
import app.wiis.launcher.graph
import app.wiis.launcher.Focus
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.Section
import app.wiis.launcher.settings.SettingsBottom
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.SettingsTree
import app.wiis.launcher.settings.cardColour
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import app.wiis.system.DeviceStatus
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Tester: the console-colour edge on every game card is the token (2 dp: `tile.systemRing` for Home tiles and the bottom cover, `shape.cardEdgeWidth`
 * for the Settings cards). Each surface is drawn with the shipped values and with 12 / 10 dp, and the edge's width is measured in pixels (2 px per dp).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class CardEdgeTokenTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph get() = app.graph
    private val colours = HashMap<String, Int>()

    private val images = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.GREEN) }
        override suspend fun icon(app: AppEntry): Bitmap? = null
    }

    @Before fun off() { graph.setLaunchAnimation("off") }
    @After fun close() { graph.shared.closeSettings(); graph.setLaunchAnimation("on"); graph.shared.setFocus(Focus.None) }

    private fun spec(ring: Int, edge: Int) = ThemeSpec().let { it.copy(tile = it.tile.copy(systemRing = ring), shape = it.shape.copy(cardEdgeWidth = edge)) }

    private fun game(n: Int, system: String = "nds") = Game("sample:$system/$n", "sample", "$n", "Edge Game $n", "$n.rom", system, 1)

    @Test fun `the shipped theme has 2 dp edges, from the asset and from the defaults`() {
        val shipped = graph.themes.spec.value
        assertEquals(2, shipped.tile.systemRing)
        assertEquals(2, shipped.shape.cardEdgeWidth)
        assertEquals(2, ThemeSpec().tile.systemRing)
        assertEquals(2, ThemeSpec().shape.cardEdgeWidth)
        assertEquals("the focus ring is unchanged", 3, shipped.shape.focusRingWidth)
    }

    private fun settle() = repeat(30) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }

    private fun capture(name: String): Bitmap {
        settle()
        val f = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots", "$name.png").also { it.parentFile!!.mkdirs() }
        compose.onRoot().captureRoboImage(f.path)
        return BitmapFactory.decodeFile(f.path)
    }

    private fun close(a: Int, b: Int) = listOf(16, 8, 0).all { s -> kotlin.math.abs(((a shr s) and 255) - ((b shr s) and 255)) <= 6 }

    /** Pixels of [colour] in the first run of it at or after [from] on row [y] (looking no further than [reach]). */
    private fun run(img: Bitmap, from: Int, y: Int, colour: Int, reach: Int = 60): Int {
        var x = maxOf(0, from)
        while (x < from + reach && !close(img.getPixel(x, y), colour)) x++
        var n = 0
        while (x < img.width && close(img.getPixel(x, y), colour)) { x++; n++ }
        return n
    }

    private fun homeState() = HomeUiState(
        section = Section.Games, library = LibraryStatus.Ready,
        hero = game(0), pinned = listOf(game(1), game(2), game(3)),
    )

    private fun home(ring: Int): Pair<Int, Int> {
        var colour = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = spec(ring, 2), fonts = settingsFonts(), feedback = UiFeedback.None) {
                colour = LocalWiis.current.systemColor("nds").toArgb()
                CompositionLocalProvider(LocalImageSource provides images) {
                    HeroHomeScreen(homeState(), DeviceStatus(batteryPercent = 76, online = true, wifi = true), NoActions) { _, _ -> }
                }
            }
        }
        val img = capture("edge-home-$ring")
        fun width(title: String): Int {
            val b = compose.onAllNodes(SemanticsMatcher("art of $title") { it.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.contains(title) }, useUnmergedTree = true)
                .fetchSemanticsNodes().first().boundsInRoot
            return run(img, b.left.toInt() - 1, ((b.top + b.bottom) / 2).toInt(), colour)
        }
        return width("Edge Game 2") to width("Edge Game 0")
    }

    private fun assertEdge(what: String, px: Int, dp: Int) = assertTrue("$what: $px px for $dp dp", kotlin.math.abs(px - dp * 2) <= 1)

    @Test fun `home tiles and the hero card draw a 2 dp edge`() { val (tile, hero) = home(2); assertEdge("pinned tile", tile, 2); assertEdge("hero card", hero, 2) }
    @Test fun `home tiles and the hero card follow the ring token`() { val (tile, hero) = home(12); assertEdge("pinned tile", tile, 12); assertEdge("hero card", hero, 12) }

    private fun cover(ring: Int): Int {
        var colour = 0
        graph.shared.closeSettings()
        graph.shared.setFocus(Focus.OnGame(game(1)))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = spec(ring, 2), fonts = settingsFonts(), feedback = UiFeedback.None) {
                colour = LocalWiis.current.systemColor("nds").toArgb()
                CompositionLocalProvider(LocalImageSource provides images) { CompanionScreen() }
            }
        }
        val img = capture("edge-cover-$ring")
        val b = compose.onAllNodes(SemanticsMatcher("cover art") { it.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.contains("Edge Game 1") }, useUnmergedTree = true)
            .fetchSemanticsNodes().first().boundsInRoot
        return run(img, b.left.toInt() - 1, ((b.top + b.bottom) / 2).toInt(), colour)
    }

    @Config(qualifiers = "w538dp-h468dp-land-xhdpi") @Test fun `the bottom cover draws a 2 dp edge`() = assertEdge("cover", cover(2), 2)
    @Config(qualifiers = "w538dp-h468dp-land-xhdpi") @Test fun `the bottom cover follows the ring token`() = assertEdge("cover", cover(12), 12)

    private fun landing(edge: Int): List<Int> {
        graph.shared.openSettings(SettingsRoute())
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = spec(2, edge), fonts = settingsFonts(), feedback = UiFeedback.None) {
                SettingsTree.cards.forEach { colours[it.title] = cardColour(it).toArgb() }
                val r by graph.shared.settings.collectAsState()
                r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
            }
        }
        val img = capture("edge-landing-$edge")
        // The cards that do not have focus (the first is focused and shows the focus ring instead).
        return SettingsTree.cards.drop(1).map { card ->
            val b = compose.onAllNodes(hasText(card.title, substring = true) and hasClickAction()).fetchSemanticsNodes().single().boundsInRoot
            run(img, b.left.toInt() - 1, b.bottom.toInt() - 70, colours.getValue(card.title))
        }
    }

    @Test fun `the landing cards draw a 2 dp edge`() = landing(2).forEach { assertEdge("landing card", it, 2) }
    @Test fun `the landing cards follow the card edge token`() = landing(10).forEach { assertEdge("landing card", it, 10) }

    private fun bottomCard(edge: Int): Int {
        var colour = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = spec(2, edge), fonts = settingsFonts(), feedback = UiFeedback.None) {
                colour = cardColour(SettingsTree.cards.first()).toArgb()
                SettingsBottom(SettingsRoute())
            }
        }
        val img = capture("edge-bottom-card-$edge")
        // The card spans the screen less 20 dp each side; its middle rows hold only its own padding at the far left.
        val y = (img.height * 0.55f).toInt()
        return run(img, 38, y, colour)
    }

    @Config(qualifiers = "w538dp-h468dp-land-xhdpi") @Test fun `the bottom settings card draws a 2 dp edge`() = assertEdge("bottom card", bottomCard(2), 2)
    @Config(qualifiers = "w538dp-h468dp-land-xhdpi") @Test fun `the bottom settings card follows the card edge token`() = assertEdge("bottom card", bottomCard(10), 10)
}
