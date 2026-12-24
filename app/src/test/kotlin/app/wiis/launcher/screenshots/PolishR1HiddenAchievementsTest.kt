package app.wiis.launcher.screenshots

import app.wiis.launcher.companion.AchievementsPage
import app.wiis.launcher.companion.CompanionPage
import app.wiis.launcher.companion.CompanionPager
import app.wiis.launcher.companion.PageIcon
import app.wiis.launcher.companion.PlayFact
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.emulator.ra.RaAchievement
import app.wiis.emulator.ra.RaGameProgress
import app.wiis.emulator.ra.RaResult
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Production polish, round 1: at large text every achievement must still be reachable (needs -Pscreenshots). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-mdpi", application = Application::class)
class PolishR1HiddenAchievementsTest {
    @get:Rule val compose = createComposeRule()
    private val pages = listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements)

    /** One flat colour per badge, so a drawn row can be told from a hidden one in the pixels. */
    private val colours = intArrayOf(
        0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFF00.toInt(),
        0xFFFF00FF.toInt(), 0xFF00FFFF.toInt(), 0xFF804000.toInt(), 0xFF008040.toInt(),
    )
    private val progress = RaGameProgress(
        1, "Star Courier", "Nintendo DS", null,
        colours.indices.map { i ->
            RaAchievement(
                i, "Award $i",
                if (i % 2 == 0) "Win." else "Deliver every parcel in every town without a single late one, then go back.",
                10, "b$i", i, "2026-11-0${8 - i} 18:00:00", null, numAwarded = 50,
            )
        },
        numDistinctPlayers = 200,
    )
    private val facts = listOf(
        PlayFact(PageIcon.Clock, "Total time", "3.2 h"), PlayFact(PageIcon.Play, "Sessions", "9"), PlayFact(PageIcon.Calendar, "Last played", "Today"),
    )

    private val images = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap? = null
        override suspend fun remote(url: String, sizePx: Int): Bitmap {
            val i = Regex("b(\\d)").find(url.substringAfterLast('/'))?.groupValues?.get(1)?.toInt()
            return Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).also { it.eraseColor(if (i == null) 0xFF777777.toInt() else colours[i]) }
        }
    }

    private fun show(page: Int, scale: Float, content: @Composable () -> Unit) {
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalImageSource provides images) {
                        Box(Modifier.fillMaxSize()) {
                            val state = rememberPagerState(initialPage = page) { pages.size }
                            CompanionPager(pages, state, showClock = true) { p -> if (pages.indexOf(p) == page) content() }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun badgesDrawn(): Set<Int> {
        val file = File.createTempFile("ach", ".png")
        compose.onRoot().captureRoboImage(file.path)
        val bitmap = android.graphics.BitmapFactory.decodeFile(file.path).also { file.delete() }
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val seen = pixels.toHashSet()
        return colours.indices.filter { colours[it] in seen }.toSet()
    }

    private fun achievements(scale: Float) = show(2, scale) {
        AchievementsPage(RaResult.OfGame(progress), LocalWiis.current.systemColor("nds"), {}, {}, Game("sample:nds/s", "sample", "Star Courier", "Star Courier", "s.rom", "nds", 1), facts = facts)
    }

    /** Slow drags of under a row, from the top to past the end, noting every badge that was ever drawn. */
    private fun everyBadge(scale: Float) {
        achievements(scale)
        val ever = badgesDrawn().toMutableSet()
        repeat(24) {
            compose.onRoot().performTouchInput { swipe(Offset(150f, 440f), Offset(150f, 355f), 1_500) }
            compose.waitForIdle()
            ever += badgesDrawn()
        }
        assertEquals("achievements drawn at some point from top to end at ${scale}x", colours.indices.toSet(), ever)
    }

    /** The same drags reach all of them at 1x: the control for the test below. */
    @Test fun `at 1x every achievement can be brought into view`() = everyBadge(1f)

    @Test fun `at 13x every achievement can be brought into view`() = everyBadge(1.3f)
}
