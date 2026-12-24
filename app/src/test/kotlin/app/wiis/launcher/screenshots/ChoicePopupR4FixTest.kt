package app.wiis.launcher.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.choicePictureFit
import app.wiis.launcher.settings.rows.scrollFade
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Launch round 2, fix round 4: choice popup picture on narrow cards, edge fade of a scrolling row, the 140 dp floor only where there is room, and the
 * focused-card pictures (1x, 1.3x, 2x, light and dark, narrow). Screenshots land in the screenshots folder.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
@OptIn(ExperimentalTestApi::class)
class ChoicePopupR4FixTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    @After fun close() { graph.shared.closeSettings(); RuntimeEnvironment.setFontScale(1f); RuntimeEnvironment.setQualifiers("+w833dp-h468dp-land-xhdpi"); graph.setAppearance("light") }

    private fun open(id: String, current: String, fontScale: Float, screen: String = "w833dp-h468dp", dark: Boolean = false) {
        RuntimeEnvironment.setQualifiers("+$screen-land-xhdpi")
        RuntimeEnvironment.setFontScale(fontScale)
        graph.setAppearance(if (dark) "dark" else "light")
        graph.shared.openSettings(SettingsRoute("wiis", "clock").copy(popup = SettingsPopup.Choice(id, current)))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            // Keyboard input mode, as a controller's: the focused card shows its ring.
            val inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
            androidx.compose.runtime.LaunchedEffect(Unit) { inputMode.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val r by graph.shared.settings.collectAsState()
                r?.let { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) }
            }
        }
        repeat(60) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle(); Thread.sleep(10) }
    }

    private fun shot(name: String) {
        val dir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
        compose.onRoot().captureRoboImage(File(dir, "$name.png").path)
    }

    private fun popup() = compose.onNode(hasTestTag("popup"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    private fun hintTop() = compose.onAllNodes(hasText("Back"), useUnmergedTree = true).fetchSemanticsNodes().maxOf { it.boundsInRoot.top }

    @Test fun `the picture shrinks only on a card too narrow for the check mark`() {
        assertEquals("a wide card is unchanged", 1f, choicePictureFit(176.dp, 76.dp), 0f)
        assertEquals("a 144 dp card is the edge", 1f, choicePictureFit(144.dp, 76.dp), 0f)
        assertEquals("a 123 dp card (the narrow screen's)", (123 - 68) / 76f, choicePictureFit(123.dp, 76.dp), 0.001f)
        assertEquals("an icon fits from 108 dp", 1f, choicePictureFit(108.dp, 40.dp), 0f)
        assertEquals("never under 0.4", 0.4f, choicePictureFit(60.dp, 76.dp), 0f)
    }

    @Test fun `the 140 dp floor holds where there is room and the popup still ends clear of the hint bar`() {
        open("theme.appearance", "light", 1.3f, "w833dp-h200dp")
        val p = popup()
        assertTrue("popup ${p.height} px tall, at least 280", p.height >= 280f - 0.5f)
        assertTrue("popup ends at ${p.bottom}, the hint bar starts at ${hintTop()}", p.bottom <= hintTop())
        assertTrue("and does not start above the screen: ${p.top}", p.top >= -0.5f)
    }

    @Test fun `with almost no room the hint bar wins and the popup shrinks below the floor`() {
        open("theme.appearance", "light", 1.3f, "w833dp-h160dp")
        assertTrue("popup ends at ${popup().bottom}, the hint bar starts at ${hintTop()}", popup().bottom <= hintTop())
    }

    @Test fun `the scroll fade shows on the edge that has more beyond it`() {
        val tall = 40
        lateinit var scroll: androidx.compose.foundation.ScrollState
        compose.setContent {
            scroll = rememberScrollState()
            Box(Modifier.size(100.dp, tall.dp).background(Color.White).scrollFade(scroll).verticalScroll(scroll)) { Box(Modifier.fillMaxWidth().height(200.dp).background(Color.Red)) }
        }
        compose.waitForIdle()
        fun px(y: Int): Int {
            val f = File.createTempFile("fade", ".png")
            compose.onRoot().captureRoboImage(f.path)
            val img = android.graphics.BitmapFactory.decodeFile(f.path); f.delete()
            return img.getPixel(img.width / 2, y).let { (it shr 8) and 255 }   // green: 0 for solid red, up to 255 for white
        }
        val h = 40 * 2 - 1   // xhdpi
        assertTrue("at the start the top is solid red", px(0) < 20)
        assertTrue("and the bottom fades out (more below)", px(h) > 200)
        runBlocking { scroll.scrollTo(scroll.maxValue) }; compose.waitForIdle()
        assertTrue("at the end the top fades (more above)", px(0) > 200)
        assertTrue("and the bottom is solid red", px(h) < 20)
    }

    @Test fun `an animation turned Off forgets a failed renderer`() {
        graph.reportLaunchRenderer(app.wiis.launcher.launch.LaunchRendererStatus.Unavailable("Test"))
        assertTrue(graph.shared.launchRenderer.value is app.wiis.launcher.launch.LaunchRendererStatus.Unavailable)
        graph.setLaunchAnimation("off")
        assertTrue("forgotten", graph.shared.launchRenderer.value is app.wiis.launcher.launch.LaunchRendererStatus.Unknown)
        graph.setLaunchAnimation("on")
    }

    @Test fun `the fade is 28 dp deep`() {
        lateinit var scroll: androidx.compose.foundation.ScrollState
        compose.setContent {
            scroll = rememberScrollState()
            Box(Modifier.size(100.dp, 120.dp).background(Color.White).scrollFade(scroll).verticalScroll(scroll)) { Box(Modifier.fillMaxWidth().height(400.dp).background(Color.Red)) }
        }
        compose.waitForIdle()
        val f = File.createTempFile("fade28", ".png")
        compose.onRoot().captureRoboImage(f.path)
        val img = android.graphics.BitmapFactory.decodeFile(f.path); f.delete()
        fun g(fromBottom: Int) = (img.getPixel(img.width / 2, 240 - 1 - fromBottom) shr 8) and 255
        assertTrue("solid above the 28 dp band: ${g(60)}", g(60) < 10)
        assertEquals("half way at 14 dp", 128f, g(28).toFloat(), 20f)
        assertTrue("gone at the edge: ${g(0)}", g(0) > 240)
    }

    @Test fun `shot launch narrow 1x light`() = one("launch-narrow-1.0x", "launch.anim", "on", 1f, false, "w641dp-h468dp")
    @Test fun `shot launch narrow 1_3x light`() = one("launch-narrow-1.3x", "launch.anim", "on", 1.3f, false, "w641dp-h468dp")
    @Test fun `shot launch narrow 1_3x dark`() = one("launch-narrow-1.3x", "launch.anim", "on", 1.3f, true, "w641dp-h468dp")
    @Test fun `shot launch narrow 13x dark`() = one("launch-narrow-2.0x", "launch.anim", "on", 1.3f, true, "w641dp-h468dp")
    @Test fun `shot appearance narrow 1_3x light`() = one("appearance-narrow-1.3x", "theme.appearance", "light", 1.3f, false, "w641dp-h468dp")

    private fun one(name: String, id: String, current: String, scale: Float, dark: Boolean, screen: String = "w833dp-h468dp") {
        open(id, current, scale, screen, dark); shot("choice-r4-$name-${if (dark) "dark" else "light"}")
    }
    @Test fun `shot launch 1x light`() = one("launch-1.0x", "launch.anim", "on", 1f, false)
    @Test fun `shot launch 1x dark`() = one("launch-1.0x", "launch.anim", "on", 1f, true)
    @Test fun `shot launch 1_3x light`() = one("launch-1.3x", "launch.anim", "on", 1.3f, false)
    @Test fun `shot launch 1_3x dark`() = one("launch-1.3x", "launch.anim", "on", 1.3f, true)
    @Test fun `shot launch 13x light`() = one("launch-2.0x", "launch.anim", "on", 1.3f, false)
    @Test fun `shot launch 13x dark`() = one("launch-2.0x", "launch.anim", "on", 1.3f, true)
    @Test fun `shot appearance 1x light`() = one("appearance-1.0x", "theme.appearance", "light", 1f, false)
    @Test fun `shot appearance 1x dark`() = one("appearance-1.0x", "theme.appearance", "light", 1f, true)
    @Test fun `shot appearance 1_3x light`() = one("appearance-1.3x", "theme.appearance", "light", 1.3f, false)
    @Test fun `shot appearance 1_3x dark`() = one("appearance-1.3x", "theme.appearance", "light", 1.3f, true)
    @Test fun `shot appearance 13x light`() = one("appearance-2.0x", "theme.appearance", "light", 1.3f, false)
    @Test fun `shot appearance 13x dark`() = one("appearance-2.0x", "theme.appearance", "light", 1.3f, true)
    @Test fun `shot appearance narrow light`() = one("appearance-narrow", "theme.appearance", "light", 1f, false, "w641dp-h468dp")
    @Test fun `shot appearance narrow dark`() = one("appearance-narrow", "theme.appearance", "light", 1f, true, "w641dp-h468dp")
    @Test fun `shot appearance narrow 13x light`() = one("appearance-narrow-2.0x", "theme.appearance", "light", 1.3f, false, "w641dp-h468dp")
    @Test fun `shot appearance narrow 13x dark`() = one("appearance-narrow-2.0x", "theme.appearance", "light", 1.3f, true, "w641dp-h468dp")
}
