package app.wiis.launcher.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisFonts
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.emulator.Game
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.Section
import app.wiis.launcher.home.SystemEntry
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.SettingsScreenSide
import app.wiis.launcher.settings.SettingsTree
import app.wiis.launcher.settings.SettingsBottom
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.settings.TextEntry
import app.wiis.system.AppEntry
import app.wiis.system.DeviceStatus
import app.wiis.system.controls.Access
import app.wiis.system.controls.PreviewSystemControls
import app.wiis.system.controls.SystemControls
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

/** The theme's fonts from -PwiisFonts (Poppins), as the other screenshot tests use. */
internal fun settingsFonts(): WiisFonts {
    val dir = System.getProperty("wiis.fonts")?.let(::File)?.takeIf { it.isDirectory } ?: return WiisFonts()
    val fonts = dir.listFiles().orEmpty().mapNotNull { f -> Regex("Poppins-(\\d+)\\.ttf").matchEntire(f.name)?.let { Font(f, FontWeight(it.groupValues[1].toInt())) } }
    return if (fonts.isEmpty()) WiisFonts() else WiisFonts(FontFamily(fonts), FontFamily(fonts))
}

/** The app's theme (light or dark) around [content], in controller mode, with a pretend device. */
private fun ComposeContentTestRule.showWith(controls: SystemControls, dark: Boolean, motion: MotionLevel = MotionLevel.Off, content: @Composable () -> Unit) {
    graph.setAppearance(if (dark) "dark" else "light")
    mainClock.autoAdvance = false
    setContent {
        val inputMode = LocalInputModeManager.current
        var ready by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
        if (ready) {
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(LocalSystemControls provides controls, LocalSettingsMotion provides motion) { content() }
            }
        }
    }
}

private fun ComposeContentTestRule.settle(steps: Int = 20) = repeat(steps) { mainClock.advanceTimeBy(100); waitForIdle(); Thread.sleep(10) }

/**
 * The top screen's Settings (833 × 468 dp) with a pretend Thor (PreviewSystemControls): the landing
 * page, each card's rows with a detail, the pages, the popups, light and dark; and moving through
 * it with the controller. Run with -Pscreenshots; images land in app/build/screenshots/.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class SettingsScreenshots {
    @get:Rule val compose = createComposeRule()

    private var closed = 0

    @After fun resetFontScale() { RuntimeEnvironment.setFontScale(1f) }

    private fun open(route: SettingsRoute, controls: SystemControls = PreviewSystemControls(), dark: Boolean = false) {
        graph.shared.openSettings(route)
        compose.showWith(controls, dark) {
            val r by graph.shared.settings.collectAsState()
            r?.let { SettingsScreen(it, onClose = { closed++; graph.shared.closeSettings() }, onPickRomFolder = {}) }
        }
        compose.settle()
    }

    private fun shot(name: String) {
        compose.settle()
        compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
    }

    /** Moves Settings as the bottom screen would (the top screen's focus follows). */
    private fun moveTo(route: SettingsRoute) {
        graph.shared.moveSettings { route.copy(by = SettingsScreenSide.Bottom) }
        compose.settle()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.mainClock.advanceTimeBy(80)
        compose.waitForIdle()
    }

    private fun focusedText(): String {
        val nodes = compose.onAllNodes(isFocused()).fetchSemanticsNodes()
        if (nodes.isEmpty()) return "nothing"
        val texts = mutableListOf<String>()
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
            n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }?.forEach { texts += it.text }
            n.children.forEach(::walk)
        }
        walk(nodes.first())
        return texts.joinToString(" ")
    }

    @Test fun landing() { open(SettingsRoute()); shot("settings-01-landing") }
    /** The "g" of the landing title keeps its tail: ink reaches well below the baseline (the bottom of the "S"), in light and dark. Also pins the baseline, so the title does not move. */
    @Test fun landingTitleKeepsItsDescender() = titleKeepsItsDescender(false, "settings-01-landing")
    @Test fun landingTitleKeepsItsDescenderDark() = titleKeepsItsDescender(true, "settings-02-landing-dark")

    private fun titleKeepsItsDescender(dark: Boolean, name: String) {
        run {
            open(SettingsRoute(), dark = dark); shot(name)
            val b = android.graphics.BitmapFactory.decodeFile(File(outDir, "$name.png").path)
            val lum = { x: Int, y: Int -> val p = b.getPixel(x, y); ((p shr 16) and 255) + ((p shr 8) and 255) + (p and 255) }
            val bg = lum(10, 10)
            val ink = { x: Int, y: Int -> kotlin.math.abs(lum(x, y) - bg) > 240 }
            // The title sits at the top left (2x): "S" is the first glyph, the "g" the second to last.
            fun bottomOf(x0: Int, x1: Int): Int { var last = -1; for (y in 40 until 150) for (x in x0 until x1) if (ink(x, y)) last = y; return last }
            val sBottom = bottomOf(56, 84)
            val gBottom = bottomOf(210, 252)
            check(sBottom > 0 && gBottom > 0) { "$name: no title ink found" }
            println("TITLE $name sBottom=$sBottom gBottom=$gBottom")
            check(sBottom in 107..113) { "$name: the title moved (S ends at $sBottom px, 2x; was 110)" }
            check(gBottom - sBottom >= 8) { "$name: the g reaches only ${gBottom - sBottom}px (2x) below the baseline; its tail is clipped" }
        }
    }

    @Test fun landingDark() { open(SettingsRoute(row = "wiis"), dark = true); shot("settings-02-landing-dark") }

    /** Every row's detail, card by card. */
    @Test fun cards() {
        open(SettingsRoute("thor", "wifi"))
        SettingsTree.cards.forEachIndexed { c, card ->
            card.rows.forEachIndexed { r, row ->
                moveTo(SettingsRoute(card.id, row.id))
                shot("settings-1${c}-${card.id}-${r}-${row.id}")
            }
        }
    }

    @Test fun cardDark() { open(SettingsRoute("thor", "battery"), dark = true); shot("settings-03-card-dark") }
    @Test fun cardWiisDark() { open(SettingsRoute("wiis", "theme"), dark = true); shot("settings-04-wiis-dark") }

    @Test fun wifiNetworks() { open(SettingsRoute("thor", "wifi", page = "networks")); shot("settings-20-wifi-networks") }

    @Test fun wifiWithoutPermission() {
        open(SettingsRoute("thor", "wifi", page = "networks"), PreviewSystemControls(access = Access(nearby = false, writeSettings = true, home = true)))
        shot("settings-21-wifi-no-permission")
    }

    @Test fun password() {
        graph.shared.setText(TextEntry("wifi.password:Home-2.4", "Password for Home-2.4", "hunter22", masked = true, action = "Join"))
        open(SettingsRoute("thor", "wifi", page = "networks", item = "Home-2.4", popup = SettingsPopup.Text("wifi.password:Home-2.4")))
        shot("settings-22-password-popup")
    }

    @Test fun bluetoothDevices() { open(SettingsRoute("thor", "bluetooth", page = "devices")); shot("settings-23-bluetooth-devices") }
    @Test fun controllerTest() {
        open(SettingsRoute("thor", "controllers", page = "test"))
        graph.settingsSession.test.pressed.value = setOf("A", "R1", "Left")
        graph.settingsSession.test.sticks.value = app.wiis.launcher.settings.rows.StickState(lx = 0.8f, ly = -0.4f, rt = 0.6f)
        shot("settings-24-controller-test")
    }

    /** Tester, round 2, fifth pass: the letters on the drawn buttons keep their size at 1.3x and 2x, as at 1x. */
    private fun controllerTestAt(scale: Float, tag: String, dark: Boolean = false) {
        RuntimeEnvironment.setFontScale(scale)
        open(SettingsRoute("thor", "controllers", page = "test"), dark = dark)
        graph.settingsSession.test.pressed.value = setOf("A", "R1", "Left")
        graph.settingsSession.test.sticks.value = app.wiis.launcher.settings.rows.StickState(lx = 0.8f, ly = -0.4f, rt = 0.6f)
        shot("tester-r2-5-controller-test-$tag")
    }

    @Test fun controllerTestLettersAt1x() = controllerTestAt(1f, "1x")
    @Test fun controllerTestLettersAt13x() = controllerTestAt(1.3f, "1.3x")
    @Test fun controllerTestLettersAt2x() = controllerTestAt(2f, "2x")
    @Test fun controllerTestLettersDarkAt2x() = controllerTestAt(2f, "2x-dark", dark = true)

    @Test fun screenWithoutPermission() {
        open(SettingsRoute("thor", "screen"), PreviewSystemControls(access = Access(nearby = true, writeSettings = false, home = true)))
        shot("settings-25-screen-no-permission")
    }

    @Test fun soundEvents() { open(SettingsRoute("wiis", "sounds", page = "events")); shot("settings-26-sound-events") }
    @Test fun artSources() { open(SettingsRoute("wiis", "art", page = "sources")); shot("settings-27-art-sources") }
    @Test fun report() { open(SettingsRoute("help", "report", page = "report")); shot("settings-28-report") }

    @Test fun choicePopup() { open(SettingsRoute("wiis", "theme", popup = SettingsPopup.Choice("theme.appearance", "theme"))); shot("settings-30-choice-cards") }
    @Test fun choicePopupDark() { open(SettingsRoute("wiis", "theme", popup = SettingsPopup.Choice("theme.appearance", "theme")), dark = true); shot("settings-30-choice-cards-dark") }
    @Test fun choiceMotion() { open(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("motion.level", "normal"))); shot("settings-33-choice-motion") }
    @Test fun launchAnimation() { open(SettingsRoute("wiis", "clock")); shot("settings-35-clock-launch") }
    @Test fun launchAnimationDark() { open(SettingsRoute("wiis", "clock"), dark = true); shot("settings-35-clock-launch-dark") }
    @Test fun choiceLaunch() { open(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("launch.anim", "on"))); shot("settings-36-choice-launch") }
    @Test fun choiceLaunchDark() { open(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("launch.anim", "short")), dark = true); shot("settings-36-choice-launch-dark") }
    /** No 2-line minimum on the grey text: a one-line text takes one line, a long one takes its own (fix: "no minimum line count, up to 4"). */
    @Test fun choiceCardTextHangsAtItsOwnLength() {
        open(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("launch.anim", "on")))
        compose.settle()
        fun h(t: String) = compose.onAllNodes(hasText(t), useUnmergedTree = true).fetchSemanticsNodes().last { it.boundsInRoot.top > 300f && it.boundsInRoot.top < 900f }.boundsInRoot.height
        val one = h("Instant, as before")
        val long = h("Straight to the slot, then the glow. About 1 second")
        val longest = h("Cartridge flies to the middle, drops into the slot, then a glow. About 2 seconds")
        check(long >= 2.5f * one) { "the short text does not take just its own line: one line $one, three lines $long" }
        check(longest >= 3.3f * one && longest <= 4.8f * one) { "the long text is cut off or padded: one line $one, four lines $longest" }
    }

    @Test fun choiceMotionDark() { open(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("motion.level", "calm")), dark = true); shot("settings-33-choice-motion-dark") }
    @Test fun choiceIcons() { open(SettingsRoute("wiis", "bottom", popup = SettingsPopup.Choice("bottom.method", "window"))); shot("settings-34-choice-icons") }
    @Test fun choiceLaunchFont13() { RuntimeEnvironment.setFontScale(1.3f); open(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("launch.anim", "on"))); shot("settings-36-choice-launch-font1.3") }
    @Test fun choiceLaunchFont2() { RuntimeEnvironment.setFontScale(2f); open(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("launch.anim", "on"))); shot("settings-36-choice-launch-font2.0") }
    @Test fun choiceLaunchFont2Dark() { RuntimeEnvironment.setFontScale(2f); open(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("launch.anim", "on")), dark = true); shot("settings-36-choice-launch-font2.0-dark") }
    @Test fun choiceAppearanceFont13() { RuntimeEnvironment.setFontScale(1.3f); open(SettingsRoute("wiis", "theme", popup = SettingsPopup.Choice("theme.appearance", "theme"))); shot("settings-30-choice-cards-font1.3") }
    @Test fun choiceAppearanceFont2() { RuntimeEnvironment.setFontScale(2f); open(SettingsRoute("wiis", "theme", popup = SettingsPopup.Choice("theme.appearance", "theme"))); shot("settings-30-choice-cards-font2.0") }
    @Test fun choiceMotionFont13() { RuntimeEnvironment.setFontScale(1.3f); open(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("motion.level", "normal"))); shot("settings-33-choice-motion-font1.3") }
    @Test fun choiceMotionFont2() { RuntimeEnvironment.setFontScale(2f); open(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("motion.level", "normal"))); shot("settings-33-choice-motion-font2.0") }
    @Test fun choiceIconsFont2() { RuntimeEnvironment.setFontScale(2f); open(SettingsRoute("wiis", "bottom", popup = SettingsPopup.Choice("bottom.method", "window"))); shot("settings-34-choice-icons-font2.0") }

    /**
     * Every card's icon and title sit at the same height, whatever the length of the text under them.
     * The two cards that are not focused must match exactly; the focused one grows a little (its
     * ring), so it may only be a few pixels off.
     */
    @Test fun choiceCardTitlesAlignAtTheTop() = titlesAlign(0)
    @Test fun choiceCardTitlesAlignAtTheTopShortFocused() = titlesAlign(1)
    @Test fun choiceCardTitlesAlignAtTheTopOffFocused() = titlesAlign(2)

    private fun titlesAlign(focused: Int) {
        val names = listOf("On", "Short", "Off")
        open(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("launch.anim", "on")))
        press(Key.DirectionRight, focused)
        compose.settle()
        val tops = names.map { t ->
            compose.onAllNodes(hasText(t), useUnmergedTree = true).fetchSemanticsNodes()
                .last { it.boundsInRoot.top > 300f && it.boundsInRoot.top < 700f }.boundsInRoot.top
        }
        val still = tops.filterIndexed { i, _ -> i != focused }
        check(still.max() - still.min() == 0f) { "card titles are at different heights (${names[focused]} focused): $tops" }
        check(kotlin.math.abs(tops[focused] - still.first()) < 12f) { "the focused card's title is too far off (${names[focused]} focused): $tops" }
    }

    /** Every card in a popup is as tall as the tallest one, at the normal font size and at 2x. */
    @Test fun choiceCardsAreAllTheSameHeight() = cardsEven(1f)
    @Test fun choiceCardsAreAllTheSameHeightAtDoubleFont() = cardsEven(2f)

    private fun cardsEven(fontScale: Float) {
        RuntimeEnvironment.setFontScale(fontScale)
        open(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("launch.anim", "on")))
        press(Key.DirectionRight, 2) // the last card is focused: it grows, the others do not
        compose.settle()
        val cards = compose.onAllNodes(androidx.compose.ui.test.isFocusable(), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.boundsInRoot.width in 250f..560f && it.boundsInRoot.height > 150f }.sortedBy { it.boundsInRoot.left }
        check(cards.size == 3) { "expected three cards, found ${cards.size}" }
        val heights = cards.take(2).map { it.boundsInRoot.height }
        check(heights.max() - heights.min() < 1f) { "cards differ in height at font scale $fontScale: $heights" }
        check(cards[2].boundsInRoot.height >= heights[0] - 1f) { "the focused card is shorter at font scale $fontScale" }
    }

    /** The grey caption of a card that is not focused reads at 4.5:1 or better against the card (the card is dimmed, not the text), light and dark. */
    @Test fun choiceCaptionContrastLight() = captionContrast(false)
    @Test fun choiceCaptionContrastDark() = captionContrast(true)

    private fun captionContrast(dark: Boolean) {
        val name = "caption-contrast-${if (dark) "dark" else "light"}"
        open(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("launch.anim", "on")), dark = dark)
        shot(name)
        val bmp = android.graphics.BitmapFactory.decodeFile(File(outDir, "$name.png").path)
        // "Straight to the slot, then the glow. About 1 second": the middle card, not focused.
        val b = compose.onAllNodes(hasText("Straight to the slot, then the glow. About 1 second"), useUnmergedTree = true).fetchSemanticsNodes().last().boundsInRoot
        fun lum(c: Int): Double {
            fun ch(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }
            return 0.2126 * ch((c shr 16) and 255) + 0.7152 * ch((c shr 8) and 255) + 0.0722 * ch(c and 255)
        }
        var lo = 2.0; var hi = -1.0; var bg = 0.0
        for (y in b.top.toInt() until b.bottom.toInt()) for (x in b.left.toInt() until b.right.toInt()) {
            val l = lum(bmp.getPixel(x, y)); lo = minOf(lo, l); hi = maxOf(hi, l)
        }
        // The card behind the words is the most common value; the words are the far end.
        val corner = lum(bmp.getPixel(b.left.toInt() + 1, b.top.toInt() + 1))
        val ink = if (kotlin.math.abs(hi - corner) > kotlin.math.abs(lo - corner)) hi else lo
        bg = corner
        val ratio = (maxOf(ink, bg) + 0.05) / (minOf(ink, bg) + 0.05)
        println("CAPTION $name contrast=$ratio")
        check(ratio >= 4.5) { "$name: the caption on an unfocused card is only $ratio:1 (needs 4.5:1)" }
    }

    /**
     * An unfocused card dims only its fill (4.5 percent against the focused card's 12): the fill differs between the focused card and the others, and
     * the words stay at full strength (the title of an unfocused card is as far from its fill as the focused card's is from its own).
     */
    @Test fun choiceUnfocusedCardDimsOnlyItsFillLight() = unfocusedDimsFillOnly(false)
    @Test fun choiceUnfocusedCardDimsOnlyItsFillDark() = unfocusedDimsFillOnly(true)

    private fun unfocusedDimsFillOnly(dark: Boolean) {
        val name = "dim-fill-${if (dark) "dark" else "light"}"
        open(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("launch.anim", "on")), dark = dark)
        shot(name)
        val bmp = android.graphics.BitmapFactory.decodeFile(File(outDir, "$name.png").path)
        fun lum(c: Int): Double {
            fun ch(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }
            return 0.2126 * ch((c shr 16) and 255) + 0.7152 * ch((c shr 8) and 255) + 0.0722 * ch(c and 255)
        }
        val cards = compose.onAllNodes(androidx.compose.ui.test.isFocusable(), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.boundsInRoot.width in 250f..560f && it.boundsInRoot.height > 150f }.sortedBy { it.boundsInRoot.left }
        check(cards.size == 3) { "expected three cards, found ${cards.size}" }
        // The fill at the same inner spot of the focused (first) and an unfocused (second) card, clear of the icon and the check mark.
        fun fillAt(i: Int) = lum(bmp.getPixel((cards[i].boundsInRoot.left + 56f).toInt(), (cards[i].boundsInRoot.top + 40f).toInt()))
        val focusedFill = fillAt(0); val unfocusedFill = fillAt(1)
        println("DIMFILL $name focused=$focusedFill unfocused=$unfocusedFill")
        check(kotlin.math.abs(focusedFill - unfocusedFill) > 0.012) { "$name: the unfocused card's fill ($unfocusedFill) is not dimmed against the focused card's ($focusedFill)" }
        // The title of the unfocused card is at full strength: its ink against its fill is at least 4.5:1, and about what the focused card's is.
        fun ink(title: String, i: Int): Pair<Double, Double> {
            val b = compose.onAllNodes(hasText(title), useUnmergedTree = true).fetchSemanticsNodes().last { it.boundsInRoot.top > 300f && it.boundsInRoot.top < 700f }.boundsInRoot
            var lo = 2.0; var hi = -1.0
            for (y in b.top.toInt() until b.bottom.toInt()) for (x in b.left.toInt() until b.right.toInt()) { val l = lum(bmp.getPixel(x, y)); lo = minOf(lo, l); hi = maxOf(hi, l) }
            val fill = fillAt(i)
            val far = if (kotlin.math.abs(hi - fill) > kotlin.math.abs(lo - fill)) hi else lo
            return (maxOf(far, fill) + 0.05) / (minOf(far, fill) + 0.05) to far
        }
        val on = ink("On", 0).first; val short = ink("Short", 1).first
        println("DIMFILL $name titleContrast on=$on short=$short")
        check(short >= 4.5) { "$name: the unfocused title is only $short:1" }
        check(short >= on * 0.9) { "$name: the unfocused title ($short:1) is dimmer than the focused one ($on:1)" }
    }
    @Test fun choiceList() { open(SettingsRoute("thor", "screen", popup = SettingsPopup.Choice("screen.timeout", null))); shot("settings-31-choice-list") }
    @Test fun confirmPopup() { open(SettingsRoute("thor", "storage", popup = SettingsPopup.Confirm("storage.clearArt"))); shot("settings-32-confirm") }

    // ---- With the controller ----

    /** A opens a card, Right goes into the detail, B back to the row, B to the landing page, B closes. */
    @Test fun navigation() {
        open(SettingsRoute())
        check(focusedText().startsWith("My Thor")) { "landing: ${focusedText()}" }
        press(Key.DirectionRight)
        check(graph.shared.settings.value?.row == "wiis") { "Right on the landing page: ${graph.shared.settings.value}" }
        press(Key.DirectionLeft)
        press(Key.ButtonA); compose.settle(5)
        check(graph.shared.settings.value?.card == "thor") { "A: ${graph.shared.settings.value}" }
        check(focusedText().startsWith("Wi-Fi")) { "card: ${focusedText()}" }
        press(Key.DirectionDown); compose.settle(3)
        check(graph.shared.settings.value?.row == "bluetooth") { "Down: ${graph.shared.settings.value}" }
        press(Key.DirectionRight); compose.settle(3)
        val inDetail = focusedText()
        check(!inDetail.startsWith("Bluetooth") && inDetail != "nothing") { "Right: $inDetail" }
        shot("settings-40-nav-detail")
        press(Key.ButtonB); compose.settle(3)
        check(focusedText().startsWith("Bluetooth")) { "B in the detail: ${focusedText()}" }
        press(Key.ButtonB); compose.settle(3)
        check(graph.shared.settings.value?.card == null && graph.shared.settings.value?.row == "thor") { "B on a row: ${graph.shared.settings.value}" }
        press(Key.ButtonB); compose.settle(3)
        check(closed == 1 && graph.shared.settings.value == null) { "B on the landing page: closed=$closed ${graph.shared.settings.value}" }
    }

    /** L1/R1 go to the previous and next card, wrapping, each on its remembered row. */
    @Test fun shoulderButtons() {
        open(SettingsRoute("thor", "battery"))
        press(Key.ButtonR1); compose.settle(3)
        check(graph.shared.settings.value?.card == "wiis") { "R1: ${graph.shared.settings.value}" }
        press(Key.ButtonR1); compose.settle(3)
        check(graph.shared.settings.value?.card == "help") { "R1 again: ${graph.shared.settings.value}" }
        press(Key.ButtonR1); compose.settle(3)
        check(graph.shared.settings.value == SettingsRoute("thor", "battery")) { "R1 wraps to My Thor's last row: ${graph.shared.settings.value}" }
        press(Key.ButtonL1); compose.settle(3)
        check(graph.shared.settings.value?.card == "help") { "L1 wraps back: ${graph.shared.settings.value}" }
    }

    /** The bottom screen moving Settings (by = Bottom) moves the top screen's focus. */
    @Test fun twinMovesTop() {
        open(SettingsRoute("thor", "wifi"))
        moveTo(SettingsRoute("thor", "storage"))
        check(focusedText().startsWith("Storage")) { "after the bottom screen moved: ${focusedText()}" }
    }

    /** Start opens Settings from Home and closes it again; B and Back stay inside it. */
    @Test fun startOpensAndCloses() {
        var state by mutableStateOf(HomeUiState(section = Section.Games, library = LibraryStatus.Ready))
        val actions = object : HeroActions by NoActions {
            override fun onStart() = if (graph.shared.settings.value == null) graph.shared.openSettings() else graph.shared.closeSettings()
            override fun closeSettings() = graph.shared.closeSettings()
        }
        graph.shared.closeSettings()
        compose.showWith(PreviewSystemControls(), dark = false) {
            val r by graph.shared.settings.collectAsState()
            HeroHomeScreen(state.copy(settings = r), DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { route, close ->
                SettingsScreen(route, onClose = close, onPickRomFolder = {})
            }
        }
        compose.settle()
        @OptIn(ExperimentalTestApi::class)
        compose.onRoot().performKeyInput { pressKey(Key.ButtonStart) }
        compose.settle()
        check(graph.shared.settings.value?.card == null && graph.shared.settings.value != null) { "Start: ${graph.shared.settings.value}" }
        press(Key.ButtonA); compose.settle(5)
        check(graph.shared.settings.value?.card == "thor") { "A: ${graph.shared.settings.value}" }
        press(Key.ButtonR1); compose.settle(3)
        check(graph.shared.settings.value?.card == "wiis") { "R1 reaches Settings: ${graph.shared.settings.value}" }
        press(Key.ButtonB); compose.settle(3)
        check(graph.shared.settings.value?.card == null) { "B: ${graph.shared.settings.value}" }
        @OptIn(ExperimentalTestApi::class)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonStart) }
        compose.settle()
        check(graph.shared.settings.value == null) { "Start again: ${graph.shared.settings.value}" }
        state = state.copy()
    }
}

/**
 * The bottom screen while Settings is open on top (538 × 468 dp): hints only. Landing, a card, a
 * page, a popup, the keyboard for a text popup; Back moves the shared place like B does.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi")
class SettingsBottomScreenshots {
    @get:Rule val compose = createComposeRule()

    private fun open(route: SettingsRoute, dark: Boolean = false, text: TextEntry? = null) {
        graph.shared.openSettings(route)
        text?.let { graph.shared.setText(it) }
        compose.showWith(PreviewSystemControls(), dark) { app.wiis.launcher.companion.CompanionScreen() }
        compose.settle()
    }

    private fun shot(name: String) {
        compose.settle()
        compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
    }

    @Test fun landing() { open(SettingsRoute()); shot("bottom-settings-1-landing") }
    @Test fun landingDark() { open(SettingsRoute(), dark = true); shot("bottom-settings-2-landing-dark") }
    @Test fun card() { open(SettingsRoute("thor", "wifi")); shot("bottom-settings-3-card-wifi") }
    @Test fun cardDark() { open(SettingsRoute("wiis", "theme"), dark = true); shot("bottom-settings-4-card-theme-dark") }
    @Test fun page() { open(SettingsRoute("thor", "wifi", page = "networks")); shot("bottom-settings-5-wifi-networks") }
    @Test fun popup() { open(SettingsRoute("thor", "screen", popup = SettingsPopup.Choice("screen.timeout", null))); shot("bottom-settings-6-choice") }
    @Test fun keyboard() {
        open(
            SettingsRoute("thor", "wifi", page = "networks", popup = SettingsPopup.Text("wifi.password")),
            text = TextEntry("wifi.password", "Password for Home-5G", "hunter2", masked = true, action = "Join"),
        )
        shot("bottom-settings-7-keyboard")
    }
    @Test fun keyboardDark() {
        open(
            SettingsRoute("thor", "wifi", page = "networks", popup = SettingsPopup.Text("wifi.password")),
            dark = true,
            text = TextEntry("wifi.password", "Password for Home-5G", "", masked = true, action = "Join"),
        )
        shot("bottom-settings-8-keyboard-dark")
    }

    /** Back steps the shared place back like B does; on the landing page it closes Settings. Touch targets are at least 44 dp. */
    @Test fun backAndDone() {
        open(SettingsRoute("thor", "wifi", page = "networks"))
        val density = compose.density
        for (label in listOf("‹ Back", "Done")) {
            val size = compose.onNode(hasText(label)).fetchSemanticsNode().size
            val dp = with(density) { size.height.toDp().value }
            check(dp >= 44f) { "$label is only $dp dp tall" }
        }
        compose.onNode(hasText("‹ Back")).performClick(); compose.settle(5)
        check(graph.shared.settings.value?.page == null && graph.shared.settings.value?.card == "thor") { "Back from a page: ${graph.shared.settings.value}" }
        compose.onNode(hasText("‹ Back")).performClick(); compose.settle(5)
        check(graph.shared.settings.value?.card == null) { "Back from a card: ${graph.shared.settings.value}" }
        compose.onNode(hasText("Close Settings")).performClick(); compose.settle(5)
        check(graph.shared.settings.value == null) { "Close: ${graph.shared.settings.value}" }
    }

    @Test fun doneClosesSettings() {
        open(SettingsRoute("help", "about"))
        compose.onNode(hasText("Done")).performClick(); compose.settle(5)
        check(graph.shared.settings.value == null) { "Done: ${graph.shared.settings.value}" }
    }
}

internal object NoActions : HeroActions {
    override fun selectSection(section: Section) = Unit
    override fun cycleSection(delta: Int) = Unit
    override fun onStart() = Unit
    override fun openSystem(id: String) = Unit
    override fun closeView() = false
    override fun openCollection(id: String) = Unit
    override fun focusCollection(entry: app.wiis.launcher.home.CollectionEntry) = Unit
    override fun keepCollection(id: String) = Unit
    override fun renameCollection(id: String, name: String) = Unit
    override fun hideCollection(id: String) = Unit
    override fun addToCollection(id: String, game: Game) = Unit
    override fun removeFromCollection(id: String, game: Game) = Unit
    override fun createCollection(name: String, game: Game) = Unit
    override fun openSettings(page: String?) = Unit
    override fun closeSettings() = Unit
    override fun focusGame(game: Game) = Unit
    override fun focusSystem(entry: SystemEntry) = Unit
    override fun focusApp(app: AppEntry) = Unit
    override fun launchGame(game: Game) = Unit
    override fun openPicker(game: Game) = Unit
    override fun togglePin(game: Game, fromRow: Boolean) = Unit
    override fun launchApp(app: AppEntry) = Unit
    override fun openDockPicker(slot: Int) = Unit
    override fun focusApplied() = Unit
    override fun quietMoves() = Unit
    override fun pickFolder() = Unit
    override fun rescan() = Unit
}
