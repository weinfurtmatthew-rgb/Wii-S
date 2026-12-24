package app.wiis.launcher.companion

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** "Show the date" on: the bottom screen's clock must leave its page tabs a finger's width. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-mdpi", application = Application::class)
class PolishR1TabsDateBreakTest {
    @get:Rule val compose = createComposeRule()
    private val pages = listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements, CompanionPage.Quick)

    private fun tabs(scale: Float, locale: Locale) {
        val before = Locale.getDefault()
        Locale.setDefault(locale)
        try {
            val spec = ThemeSpec().let { it.copy(header = it.header.copy(showDate = true)) }
            compose.setContent {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                    WiisTheme(spec = spec, fonts = app.wiis.launcher.screenshots.settingsFonts(), feedback = UiFeedback.None) {
                        Box(Modifier.fillMaxSize()) {
                            CompanionPager(pages, rememberPagerState { pages.size }, showClock = true) { }
                        }
                    }
                }
            }
            compose.waitForIdle()
            val widths = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot.width }
            assertTrue("tabs at ${scale}x in $locale are $widths dp wide; a touch target needs 44", widths.size == 4 && widths.all { it >= 43.5f })
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test fun `control - en-US at 1x`() = tabs(1f, Locale.US)
    @Test fun `pt-BR at 13x`() = tabs(1.3f, Locale("pt", "BR"))
    @Test fun `en-US at 13x`() = tabs(1.3f, Locale.US)
}
