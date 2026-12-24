@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package app.wiis.launcher.screenshots

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.launcher.home.CollectionEntry
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.Section
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import app.wiis.system.DeviceStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Breaker, round 2, sixth pass (7557efd, 2e3dca3): the collection count's size at large text.
 * Each test states what the app should do; a failing one is a break.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerR2Break6Test {
    @get:Rule val compose = createComposeRule()

    private val noArt = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    private fun settle() = repeat(30) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(15) }

    private fun game(title: String) = Game("sample:nds/$title", "sample", title, title, "$title.rom", "nds", 1)

    /**
     * The collection count is 11 sp up to a font scale of 1.5, then 12 / scale sp, so above 1.5 it is drawn
     * at 12 dp. At 1.5 it is drawn at 16.5 dp; at 1.75 (a larger text setting) it is drawn at 12 dp, so the
     * count gets smaller as the text setting goes up. It should not get smaller at a bigger setting.
     */
    @Test fun collectionCountIsNoSmallerAtLargerFontScale() {
        var scale by mutableStateOf(1.5f)
        val titles = listOf("Star Courier", "Coral Drift", "Night Market", "Pixel Quest")
        val state = HomeUiState(
            section = Section.Collections,
            library = LibraryStatus.Ready,
            games = titles.map(::game),
            collections = listOf(CollectionEntry("c:1", "Favourites", titles.map(::game), suggested = false)),
        )
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, scale)) {
                WiisTheme(spec = ThemeSpec().resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalImageSource provides noArt, LocalSettingsMotion provides MotionLevel.Off) {
                        HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), NoActions) { _, _ -> }
                    }
                }
            }
        }
        settle()
        fun countDp(): Float {
            val node = compose.onAllNodesWithText("4 games", useUnmergedTree = true).fetchSemanticsNodes().single()
            val out = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
            return out.single().layoutInput.style.fontSize.value * scale
        }
        val at15 = countDp()
        scale = 1.75f
        settle()
        val at175 = countDp()
        assertTrue("the count is drawn at ${at15}dp at 1.5 and ${at175}dp at 1.75", at175 >= at15)
    }
}
