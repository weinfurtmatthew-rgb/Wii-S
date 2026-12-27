@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package app.wiis.launcher.screenshots

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.settings.SETTINGS_HELP
import app.wiis.launcher.settings.SettingsBottom
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.TextEntry
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.SettingsTree
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.system.controls.PreviewSystemControls
import com.github.takahirom.roborazzi.captureRoboImage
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

/** Round 2 in Settings: choice popups at large text, the bottom screen's card, detail pane fades, the help lines. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class PolishRound2SettingsTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    @After fun reset() = RuntimeEnvironment.setFontScale(1f)

    private fun show(route: SettingsRoute, fontScale: Float = 1f, screen: String? = null, bottom: Boolean = false, dark: Boolean = false, settleAfter: Boolean = true) {
        screen?.let(RuntimeEnvironment::setQualifiers)
        RuntimeEnvironment.setFontScale(fontScale)
        graph.setAppearance(if (dark) "dark" else "light")
        graph.shared.openSettings(route)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(bottom) }
            if (!bottom) LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
                        val r by graph.shared.settings.collectAsState()
                        r?.let { if (bottom) SettingsBottom(it) else SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                    }
                }
            }
        }
        if (settleAfter) settle()
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }
    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
    private fun dp(px: Float) = px / compose.density.density

    private fun cards() = compose.onAllNodesWithContentDescription("Current", useUnmergedTree = true).fetchSemanticsNodes().size

    private fun popup(id: String, current: String, fontScale: Float, screen: String? = null) =
        show(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice(id, current)), fontScale, screen)

    @Test fun launchAnimationIsAListWhereItsCardsWouldHideTheirTitles() {
        popup("launch.anim", "short", 1.3f, "w641dp-h300dp-land-xhdpi")
        assertEquals("cards drawn", 0, cards())
        val focused = compose.onNode(isFocused()).fetchSemanticsNode()
        val words = focused.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }
        assertTrue("focus on the current row: $words", words.startsWith("On") && "✓" in words)
        shot("r2-popup-launch-list-641-13x")
    }

    @Test fun popupsKeepTheirCardsOnTheThor() { popup("launch.anim", "on", 1f); assertEquals(1, cards()) }
    @Test fun popupsKeepTheirCardsOnTheThorAt13x() { popup("launch.anim", "on", 1.3f); assertEquals(1, cards()); shot("r2-popup-launch-cards-833-13x") }
    @Test fun motionKeepsItsCardsAt13x() { popup("motion.level", "normal", 1.3f); assertEquals(1, cards()) }

    /** The card names the row, says what it is for, and every button is at least 44 dp; nothing overlaps. */
    private fun bottomCard(name: String, route: SettingsRoute, title: String, line: String, fontScale: Float = 1f, dark: Boolean = false) {
        show(route, fontScale, "w538dp-h468dp-land-xhdpi", bottom = true, dark = dark)
        shot(name)
        fun node(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().last()
        fun layout(text: String): TextLayoutResult {
            val out = mutableListOf<TextLayoutResult>()
            node(text).config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
            return out.first()
        }
        for (text in listOf(title, line)) assertTrue("$name: '$text' is cut", !layout(text).didOverflowHeight && (0 until layout(text).lineCount).none(layout(text)::isLineEllipsized))
        val done = node(if (route.card == null) "Close Settings" else "Done").boundsInRoot
        assertTrue("$name: title over the line", node(title).boundsInRoot.bottom <= node(line).boundsInRoot.top + 1)
        assertTrue("$name: the card runs into the buttons", node(line).boundsInRoot.bottom <= done.top + 1)
    }

    @Test fun bottomLanding() = bottomCard("r2-bottom-landing", SettingsRoute(row = "thor"), "My Thor", SETTINGS_HELP.getValue("thor"))
    @Test fun bottomRow() = bottomCard("r2-bottom-row", SettingsRoute("thor", "screen"), "Screen", SETTINGS_HELP.getValue("screen"))
    @Test fun bottomRowDark() = bottomCard("r2-bottom-row-dark", SettingsRoute("thor", "battery"), "Battery", SETTINGS_HELP.getValue("battery"), dark = true)
    @Test fun bottomRowAt13x() = bottomCard("r2-bottom-row-13x", SettingsRoute("wiis", "clock"), "Clock, hints & motion", SETTINGS_HELP.getValue("clock"), fontScale = 1.3f)
    @Test fun bottomPopup() = bottomCard("r2-bottom-popup", SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("launch.anim", "on")), "Clock, hints & motion", SETTINGS_HELP.getValue("clock"))
    @Test fun bottomPage() = bottomCard("r2-bottom-page", SettingsRoute("thor", "wifi", page = "networks"), "Wi-Fi networks", SETTINGS_HELP.getValue("wifi"))

    /** Going down a long detail pane: the focused control never sits under either 28 dp fade. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun theFocusedControlIsNeverUnderAFade() {
        show(SettingsRoute("thor", "controllers"), 1.3f)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        settle()
        var scrolled = 0
        for (i in 0..6) {
            val focused = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
            val pane = compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
                .single { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) && it.boundsInRoot.left <= focused.left && it.boundsInRoot.right >= focused.right }
            val range = pane.config[SemanticsProperties.VerticalScrollAxisRange]
            if (range.value() > 0f) { scrolled++; assertTrue("under the top fade: ${dp(focused.top - pane.boundsInRoot.top)}", dp(focused.top - pane.boundsInRoot.top) >= 28f) }
            if (range.value() < range.maxValue()) assertTrue("under the bottom fade: ${dp(pane.boundsInRoot.bottom - focused.bottom)}", dp(pane.boundsInRoot.bottom - focused.bottom) >= 28f)
            if (i == 3) shot("r2-detail-fade")
            compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
            settle()
        }
        assertTrue("the pane never scrolled", scrolled > 0)
    }

    // ---- Tester, round 2: Motion Off, the fades going both ways, large text, the list's focus ----

    private fun paneFor(focused: androidx.compose.ui.geometry.Rect) = compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
        .single { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) && it.boundsInRoot.left <= focused.left && it.boundsInRoot.right >= focused.right }

    /** Motion Off: a popup is in its place a frame after it opens (its cards drawn, its focus taken) and does not move afterwards. */
    @Test fun testerMotionOffPopupIsFinalAfterOneFrame() {
        show(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("launch.anim", "on")), settleAfter = false)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(50)
        compose.waitForIdle()
        val cardsFirst = cards()
        val first = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        val later = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
        assertEquals("cards one frame in", 1, cardsFirst)
        assertTrue("the popup moved after its first frame: $first -> $later", kotlin.math.abs(first.left - later.left) < 0.5f &&
            kotlin.math.abs(first.top - later.top) < 0.5f && kotlin.math.abs(first.width - later.width) < 0.5f)
    }

    /** Cards that may give way to the list are not seen: until that is decided, nothing of the popup is drawn. */
    @Test fun nothingOfAPopupIsSeenBeforeItsLayoutIsDecided() {
        show(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("launch.anim", "short")), 1.3f, "w641dp-h300dp-land-xhdpi", settleAfter = false)
        var undecided = 0
        repeat(20) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            if (cards() == 0) return@repeat
            undecided++
            val file = File(outDir, "r2-popup-undecided.png")
            compose.onRoot().captureRoboImage(file.path)
            val drawn = android.graphics.BitmapFactory.decodeFile(file.path)
            // The popup's card is pure white in the light theme; the dimmed page behind it is not.
            val white = (0 until drawn.width step 4).sumOf { x -> (0 until drawn.height step 4).count { y -> drawn.getPixel(x, y) == android.graphics.Color.WHITE } }
            assertTrue("frame $it shows the cards before the layout is decided ($white white points)", white < 500)
        }
        assertTrue("no frame with the cards composed was seen", undecided > 0)
    }

    /** Show on the bottom keyboard unmasks the shared entry that the top popup's switch reads; a new password starts hidden. */
    @Test fun testerShowOnTheKeyboardIsTheSharedMaskedValue() {
        graph.shared.setText(TextEntry("wifi.password:Home-5G", "Password for Home-5G", "correct horse", masked = true, action = "Join"))
        RuntimeEnvironment.setQualifiers("w538dp-h468dp-land-xhdpi")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val entry by graph.shared.text.collectAsState()
            WiisTheme(spec = app.wiis.designsystem.ThemeSpec().resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(app.wiis.launcher.settings.controls.LocalSystemControls provides PreviewSystemControls(), app.wiis.launcher.settings.controls.LocalSettingsHost provides app.wiis.launcher.settings.controls.PreviewSettingsHost()) {
                    entry?.let { app.wiis.launcher.settings.keyboard.KeyboardPanel(it, onEdit = { change -> graph.shared.editText(change) }, onCancel = {}) }
                }
            }
        }
        settle()
        compose.onNodeWithText("Show").performClick()
        settle()
        assertEquals("the shared entry is still masked", false, graph.shared.text.value?.masked)
        compose.onNodeWithText("Hide").assertExists()
        assertEquals("the typed text changed", "correct horse", graph.shared.text.value?.text)
        graph.shared.setText(TextEntry("wifi.password:Other", "Password for Other", "", masked = true, action = "Join"))
        assertEquals("a new password starts hidden", true, graph.shared.text.value?.masked)
        graph.shared.setText(null)
    }

    /** Motion Off: a scroll that a press starts is already at its place when the press returns. */
    @Test fun testerMotionOffScrollIsFinalAtOnce() {
        show(SettingsRoute("thor", "controllers"), fontScale = 1.3f)
        var checked = false
        for (i in 0 until 12) {
            val before = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
            val scrollBefore = paneFor(before).config[SemanticsProperties.VerticalScrollAxisRange].value()
            compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
            compose.waitForIdle()
            val scrolledNow = paneFor(compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot).config[SemanticsProperties.VerticalScrollAxisRange].value()
            if (scrolledNow == scrollBefore) continue
            val immediate = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
            compose.mainClock.advanceTimeBy(2_000)
            compose.waitForIdle()
            val settled = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
            assertTrue("the scroll went on after the press: $immediate -> $settled", kotlin.math.abs(immediate.top - settled.top) < 0.5f)
            checked = true
            break
        }
        assertTrue("the pane never scrolled", checked)
    }

    /** Walks a long pane down and then up. At every stop the focused control is clear of the top and bottom fades (when more lies that way). */
    private fun walkTheFades(fontScale: Float) {
        show(SettingsRoute("thor", "controllers"), fontScale)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        settle()
        var stops = 0
        var scrolledDown = 0
        var scrolledUp = 0
        for (dir in listOf(Key.DirectionDown, Key.DirectionUp)) {
            var last: androidx.compose.ui.geometry.Rect? = null
            var same = 0
            while (same < 2 && stops < 60) {
                val focused = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
                val pane = paneFor(focused)
                val range = pane.config[SemanticsProperties.VerticalScrollAxisRange]
                if (range.value() > 0f) {
                    scrolledDown++
                    assertTrue("under the top fade at stop $stops: ${dp(focused.top - pane.boundsInRoot.top)} dp", dp(focused.top - pane.boundsInRoot.top) >= 28f)
                }
                if (range.value() < range.maxValue()) {
                    assertTrue("under the bottom fade at stop $stops: ${dp(pane.boundsInRoot.bottom - focused.bottom)} dp", dp(pane.boundsInRoot.bottom - focused.bottom) >= 28f)
                }
                if (dir == Key.DirectionUp && range.value() > 0f) scrolledUp++
                same = if (focused == last) same + 1 else 0
                last = focused
                compose.onNode(isFocused()).performKeyInput { pressKey(dir) }
                settle()
                stops++
            }
        }
        assertTrue("the pane never scrolled down", scrolledDown > 0)
        assertTrue("the pane never scrolled back up with the focus above the fade", scrolledUp > 0)
        if (fontScale == 1f) shot("r2-detail-fade-up-1x")
    }

    @Test fun testerFadesDownAndUpAt1x() = walkTheFades(1f)
    @Test fun testerFadesDownAndUpAt13x() = walkTheFades(1.3f)

    @Test fun testerBottomLandingAt13x() = bottomCard("r2-bottom-landing-13x", SettingsRoute(row = "thor"), "My Thor", SETTINGS_HELP.getValue("thor"), fontScale = 1.3f)
    @Test fun testerBottomRowAt13x() = bottomCard("r2-bottom-row-13x", SettingsRoute("thor", "screen"), "Screen", SETTINGS_HELP.getValue("screen"), fontScale = 1.3f)

    /** The list opens on the row that is on: its mark and its focus. */
    @Test fun testerTheListFocusesTheRowThatIsOn() {
        graph.setLaunchAnimation("short")
        popup("launch.anim", "short", 1.3f, "w641dp-h300dp-land-xhdpi")
        assertEquals("cards drawn", 0, cards())
        val focused = compose.onNode(isFocused()).fetchSemanticsNode()
        val words = focused.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }
        assertTrue("focus is not on Short with its mark: '$words'", words.startsWith("Short") && "✓" in words)
    }

    /** Motion Off: Down on the report is there at once. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun motionOffReportScrollIsFinalAtOnce() {
        show(SettingsRoute("help", "report", page = "report"), 1.3f)
        fun at() = compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
            .mapNotNull { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) }.maxBy { it.maxValue() }.value()
        // The report is read on a real background thread: wait for it before pressing.
        var waited = 0
        while (compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().none { (it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.maxValue?.invoke() ?: 0f) > 0f } && waited++ < 20) settle()
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        val now = at()
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        assertTrue("the report did not scroll", at() > 0f)
        assertEquals("the scroll went on after the press", at(), now, 0.5f)
    }

    // ---- The list popup's fade, and focus after a choice -------------------------------------------

    /** A list too long for its popup fades out at the bottom: the row crossing that edge is all but gone there. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun aLongListFadesAtTheBottom() {
        popup("screen.timeout", "30000", 1.3f, "w641dp-h300dp-land-xhdpi")
        val inList = hasScrollAction() and androidx.compose.ui.test.hasAnyDescendant(hasText("10 minutes"))
        fun list() = compose.onNode(inList, useUnmergedTree = true).fetchSemanticsNode()
        assertTrue("the list does not scroll", list().config[SemanticsProperties.VerticalScrollAxisRange].maxValue() > 0f)
        val bottom = list().boundsInRoot.bottom
        // Put the middle of a row's words on the list's bottom edge.
        val words = compose.onAllNodesWithText("10 minutes", useUnmergedTree = true).fetchSemanticsNodes().single()
        val by = words.positionInRoot.y + words.size.height / 2f - bottom
        compose.onNode(inList, useUnmergedTree = true).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }
        settle()
        shot("r2-popup-list-fade-13x")
        val image = android.graphics.BitmapFactory.decodeFile(File(outDir, "r2-popup-list-fade-13x.png").path)
        fun light(x: Int, y: Int) = android.graphics.Color.luminance(image.getPixel(x, y))
        val from = words.positionInRoot.x.toInt()
        val to = from + words.size.width
        // The darkest the words get just above the edge, against the popup behind them.
        val behind = light(to + 8, bottom.toInt() - 3)
        val darkest = (bottom.toInt() - 6 until bottom.toInt() - 1).maxOf { y -> (from until to).maxOf { x -> kotlin.math.abs(light(x, y) - behind) } }
        assertTrue("words are still strong at the bottom edge: $darkest", darkest < 0.2f)
    }

    /** After a choice the popup closes and focus is back on the control that opened it. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun focusReturnsToTheRowAfterAChoice() {
        show(SettingsRoute("wiis", "clock"))
        fun words() = compose.onNode(isFocused()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }
        fun press(key: Key) { compose.onNode(isFocused()).performKeyInput { pressKey(key) }; settle() }
        press(Key.ButtonA)
        var tries = 0
        while (!words().startsWith("Launch animation") && tries++ < 12) press(Key.DirectionDown)
        assertTrue("never reached the control: ${words()}", words().startsWith("Launch animation"))
        press(Key.ButtonA)
        assertTrue("no popup", graph.shared.settings.value?.popup != null)
        press(Key.DirectionRight)
        press(Key.ButtonA)
        assertEquals("the popup is still open", null, graph.shared.settings.value?.popup)
        assertEquals("short", graph.launchAnimation.value)
        assertTrue("focus is not back on the control: ${words()}", words().startsWith("Launch animation"))
    }

    /** One help line for every card and row, the same words as the workbench's ST_HELP. */
    @Test fun helpLinesAreTheWorkbenchs() {
        val workbench = generateSequence(File(".").absoluteFile) { it.parentFile }.map { File(it, "design/workbench.html") }.first { it.isFile }.readText()
        val block = workbench.substringAfter("const ST_HELP = {").substringBefore("\n};")
        val theirs = Regex("(\\w+): \"((?:[^\"\\\\]|\\\\.)*)\"").findAll(block).associate { it.groupValues[1] to it.groupValues[2] }
        assertEquals(theirs, SETTINGS_HELP)
        val ids = SettingsTree.cards.flatMap { c -> listOf(c.id) + c.rows.map { it.id } }
        assertEquals(ids.toSet(), SETTINGS_HELP.keys)
    }
}
