package app.wiis.launcher.screenshots

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisFonts
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.LibrarySnapshot
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.FontRepository
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.PreviewSystemControls
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Tester screenshots for the audit fixes: check 42 (Games folder note M2) and check 35 (bundled Poppins draws like the files the other screenshots use). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class AuditFixScreenshots {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    private fun settle(steps: Int = 20) = repeat(steps) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }

    private fun gamesFolder(unreadable: List<String>, truncated: Boolean, dark: Boolean, name: String, expect: String) {
        graph.prefs.edit(commit = true) { putString(HomeViewModel.KEY_ROOT, "content://x/tree/primary%3AROMs") }
        graph.libraryStore.save(LibrarySnapshot("content://x/tree/primary%3AROMs", 1L, emptyList(), truncated = truncated, unreadable = unreadable))
        graph.setAppearance(if (dark) "dark" else "light")
        graph.shared.openSettings(SettingsRoute("wiis", "games"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
                        val r by graph.shared.settings.collectAsState()
                        r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                    }
                }
            }
        }
        settle()
        compose.onNodeWithText(expect, substring = true).assertIsDisplayed()
        compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
    }

    private val m2 = "Couldn't read \"snes\", \"psx\" and 2 more, so some games may be missing. Try Look for new games again."
    private val four = listOf("snes", "psx", "n64", "gba")

    @Test fun gamesFolderUnreadableLight() = gamesFolder(four, true, false, "audit-01-games-unreadable-light", m2)
    @Test fun gamesFolderUnreadableDark() = gamesFolder(four, true, true, "audit-02-games-unreadable-dark", m2)
    @Test fun gamesFolderOneUnreadableDark() = gamesFolder(listOf("snes"), true, true, "audit-03-games-one-unreadable-dark", "Couldn't read \"snes\", so some games may be missing.")
    @Test fun gamesFolderVeryBigLight() = gamesFolder(emptyList(), true, false, "audit-04-games-very-big-light", "The folder is very big")

    // ---- check 35: the bundled family against the files the screenshots use ----

    @Test fun bundledPoppinsDrawsLikeTheScreenshotFonts() {
        val weights = listOf(400, 500, 600, 700)
        val dir = System.getProperty("wiis.fonts")?.let(::File)?.takeIf { it.isDirectory }
        assertTrue("-PwiisFonts is needed", dir != null)
        val reference = FontFamily(weights.map { Font(File(dir, "Poppins-$it.ttf"), FontWeight(it)) })
        var family by mutableStateOf<FontFamily>(FontRepository.BUNDLED_POPPINS)
        compose.setContent {
            Column(Modifier.background(Color.White).padding(12.dp)) {
                for (w in weights) Text("Poppins $w  The quick brown fox jumps over 0123456789", style = TextStyle(fontFamily = family, fontWeight = FontWeight(w), fontSize = 20.sp, color = Color.Black))
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(File(outDir, "audit-10-bundled-poppins.png").path)
        val bundled = BitmapFactory.decodeFile(File(outDir, "audit-10-bundled-poppins.png").path)
        family = reference
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(File(outDir, "audit-11-opt-poppins.png").path)
        val opt = BitmapFactory.decodeFile(File(outDir, "audit-11-opt-poppins.png").path)
        assertTrue("same size", bundled.width == opt.width && bundled.height == opt.height)
        var differing = 0
        for (y in 0 until bundled.height) for (x in 0 until bundled.width) if (bundled.getPixel(x, y) != opt.getPixel(x, y)) differing++
        assertTrue("$differing pixels differ between the bundled fonts and /opt", differing == 0)
        var ink = 0
        for (y in 0 until bundled.height) for (x in 0 until bundled.width) if (bundled.getPixel(x, y) != Color.White.toArgb()) ink++
        assertTrue("ink $ink", ink > 5_000)
    }
}
