package app.wiis.launcher.screenshots

import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.SettingsTree
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.BluetoothState
import app.wiis.system.controls.BtDevice
import app.wiis.system.controls.BtKind
import app.wiis.system.controls.PreviewSystemControls
import app.wiis.system.controls.WifiBand
import app.wiis.system.controls.WifiNetwork
import app.wiis.system.controls.WifiSecurity
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** The Settings lists (a card's rows, and the RowList pages) after a finger's drag or fling. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class Round3SettingsSettleTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    private val networks = List(14) { WifiNetwork("Network ${it + 10}", bars = 3, security = WifiSecurity.Personal, band = WifiBand.Ghz5) }
    private val netNames = networks.map { it.ssid }

    private var bluetooth: BluetoothState? = null

    private fun show(route: SettingsRoute, fontScale: Float = 1f, dark: Boolean = false, motion: MotionLevel? = null) {
        graph.setAppearance(if (dark) "dark" else "light")
        graph.shared.openSettings(route)
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                    WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                        val controls = remember { bluetooth?.let { PreviewSystemControls(networks = networks, bluetooth = it) } ?: PreviewSystemControls(networks = networks) }
                        CompositionLocalProvider(LocalSystemControls provides controls, LocalSettingsMotion provides motion) {
                            val r by graph.shared.settings.collectAsState()
                            r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                        }
                    }
                }
            }
        }
        repeat(3) {
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
            Thread.sleep(20)
        }
    }

    private fun frame() { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
    private fun frames(n: Int = 150) = repeat(n) { frame() }
    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        frames(60)
    }

    // The list is the first scroller with the row in it: the detail beside it comes after.
    private fun listNode(first: String) = compose.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText(first, substring = true)))[0]
    private fun row(name: String): SemanticsNode = compose.onAllNodes(hasClickAction() and hasText(name, substring = true)).fetchSemanticsNodes().first()
    private fun focusedText() = compose.onNode(isFocused()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("|") { it.text }

    /** How far each row's top is from where a resting row's top sits, in px. */
    private fun offsets(names: List<String>, first: String, inset: Float): List<Float> {
        val top = listNode(first).fetchSemanticsNode().positionInRoot.y + inset
        return names.map { n -> (if (n == "Paired" || n == "Found nearby") compose.onAllNodes(hasText(n)).fetchSemanticsNodes().first() else row(n)).positionInRoot.y - top }
    }

    private fun assertARowAtTheTop(names: List<String>, first: String, inset: Float) {
        val o = offsets(names, first, inset)
        assertTrue("rests between rows: $o", o.any { abs(it) <= 1.5f })
    }

    private fun drag(first: String, by: Float, steps: Int, pause: Long = 400) {
        val list = listNode(first)
        list.performTouchInput { down(center) }
        repeat(steps) { list.performTouchInput { moveBy(Offset(0f, by.dp.toPx())) }; frame() }
        list.performTouchInput { advanceEventTime(pause); up() }
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)

    private fun wholeInList(name: String, first: String): Boolean {
        val l = listNode(first).fetchSemanticsNode()
        val r = row(name)
        return r.positionInRoot.y >= l.positionInRoot.y - 1.5f && r.positionInRoot.y + r.size.height <= l.positionInRoot.y + l.size.height + 1.5f
    }

    /** Down through every row and Up again: in order, one at a time, each whole when focused. */
    private fun walk(names: List<String>, first: String) {
        compose.onAllNodes(hasClickAction() and hasText(names[0], substring = true))[0].performSemanticsAction(SemanticsActions.RequestFocus)
        frames(60)
        (names.indices.toList() + names.indices.reversed().drop(1)).forEachIndexed { step, i ->
            if (step > 0) press(if (step < names.size) Key.DirectionDown else Key.DirectionUp)
            assertTrue("step $step: wanted ${names[i]}, focus on ${focusedText()}", names[i] in focusedText())
            assertTrue("step $step: ${names[i]} is focused but not whole in view", wholeInList(names[i], first))
        }
    }

    private val thor = SettingsTree.card("thor")!!.rows.map { it.title }

    private fun cardRows(scale: Float, dark: Boolean, tag: String) {
        show(SettingsRoute("thor"), scale, dark)
        compose.mainClock.autoAdvance = false
        shot("r3-settings-card-$tag-start")
        drag(thor[0], -6f, 12)
        // Each frame from the release on: kept to look at.
        repeat(10) { shot("r3-settings-card-$tag-release$it"); frame() }
        frames()
        shot("r3-settings-card-$tag-settled")
        assertARowAtTheTop(thor, thor[0], 0f)
        repeat(3) { drag(thor[0], -30f, 8); frames() }
        assertARowAtTheTop(thor, thor[0], 0f)
        assertTrue("the last row is cut at the end", wholeInList(thor.last(), thor[0]))
        shot("r3-settings-card-$tag-end")
    }

    @Test fun `a card's rows rest on a row after a drag`() = cardRows(1f, false, "1x")
    @Test fun `a card's rows rest on a row after a drag at large text in dark`() = cardRows(1.3f, true, "13x-dark")

    @Test fun `a card's rows keep their D-pad order`() {
        show(SettingsRoute("thor"))
        compose.mainClock.autoAdvance = false
        walk(thor, thor[0])
    }

    @Test fun `a card's rows keep their D-pad order at large text after drags`() {
        show(SettingsRoute("thor"), 1.3f, true)
        compose.mainClock.autoAdvance = false
        walk(thor, thor[0])
        // A drag leaves focus on the first row, now above the list: Down goes on from it, Up comes back to it.
        repeat(2) { drag(thor[0], -20f, 8); frames() }
        press(Key.DirectionDown)
        assertTrue(focusedText(), thor[1] in focusedText())
        assertTrue("${thor[1]} not whole", wholeInList(thor[1], thor[0]))
        assertARowAtTheTop(thor, thor[0], 0f)
        press(Key.DirectionUp)
        assertTrue(focusedText(), thor[0] in focusedText())
        assertTrue("${thor[0]} not whole", wholeInList(thor[0], thor[0]))
    }

    private fun wifi(scale: Float, dark: Boolean, tag: String) {
        show(SettingsRoute("thor", "wifi", page = "networks"), scale, dark)
        compose.mainClock.autoAdvance = false
        val inset = 6f * 2
        shot("r3-settings-wifi-$tag-start")
        drag(netNames[0], -6f, 14)
        repeat(8) { shot("r3-settings-wifi-$tag-release$it"); frame() }
        frames()
        shot("r3-settings-wifi-$tag-settled")
        assertARowAtTheTop(netNames, netNames[0], inset)
        // A fling.
        drag(netNames[0], -25f, 4, pause = 0); frames()
        assertARowAtTheTop(netNames, netNames[0], inset)
        repeat(6) { drag(netNames[0], -30f, 8); frames() }
        assertARowAtTheTop(netNames, netNames[0], inset)
        assertTrue("the last network is cut at the end", wholeInList(netNames.last(), netNames[0]))
    }

    @Test fun `the Wi-Fi page rests on a row after a drag`() = wifi(1f, false, "1x")
    @Test fun `the Wi-Fi page rests on a row after a drag at large text in dark`() = wifi(1.3f, true, "13x-dark")

    @Test fun `the Wi-Fi page keeps its D-pad order`() {
        show(SettingsRoute("thor", "wifi", page = "networks"), 1.3f)
        compose.mainClock.autoAdvance = false
        walk(netNames, netNames[0])
    }

    @Test fun `with motion off the Wi-Fi page is on the row at once`() {
        show(SettingsRoute("thor", "wifi", page = "networks"), motion = MotionLevel.Off)
        compose.mainClock.autoAdvance = false
        drag(netNames[0], -6f, 14)
        frames(4)
        val before = offsets(netNames, netNames[0], 12f)
        frames(60)
        assertEquals(before, offsets(netNames, netNames[0], 12f))
        assertARowAtTheTop(netNames, netNames[0], 12f)
    }

    @Test fun `a press that stops the Wi-Fi glide does not leave it between rows, nor click`() {
        show(SettingsRoute("thor", "wifi", page = "networks"))
        compose.mainClock.autoAdvance = false
        drag(netNames[0], -6f, 14)
        frames(4)
        val list = listNode(netNames[0])
        list.performTouchInput { down(center) }
        frames(30)
        list.performTouchInput { cancel() }
        frames()
        assertARowAtTheTop(netNames, netNames[0], 12f)
        assertEquals(null, graph.shared.settings.value?.popup)
    }

    @Test fun `the sounds page rests on a row after a drag at large text`() {
        show(SettingsRoute("wiis", "sounds", page = "events"), 1.3f, true)
        compose.mainClock.autoAdvance = false
        val labels = listOf("Move", "Select", "Back", "Switch tab", "Start a game", "Error", "Edge bump", "Fly", "Click", "Power-on")
        shot("r3-settings-sounds-13x-dark-start")
        val scrolls = !wholeInList(labels.last(), labels[0])
        println("sounds page scrolls at 1.3x: $scrolls")
        drag(labels[0], -6f, 12); frames()
        shot("r3-settings-sounds-13x-dark-settled")
        if (scrolls) assertARowAtTheTop(labels, labels[0], 12f)
    }

    @Test fun `the Devices page, with headings among its rows, rests on one of them`() {
        val devices = List(12) { BtDevice("00:11:22:33:44:%02d".format(it), "Device ${it + 10}", BtKind.Controller) }
        bluetooth = BluetoothState(available = true, on = true, paired = devices)
        show(SettingsRoute("thor", "bluetooth", page = "devices"))
        compose.mainClock.autoAdvance = false
        val names = devices.map { it.name }
        walk(names, names[0])
        repeat(5) { drag(names[0], -30f, 8); frames() }
        drag(names[0], 6f, 12); frames()
        assertARowAtTheTop(names + "Paired" + "Found nearby", names[0], 12f)
    }

    // Guards the two frames between the lift and the glide.
    @Test fun `a row cut at the edge stays drawn between the finger lifting and the glide`() {
        show(SettingsRoute("thor", "wifi", page = "networks"))
        compose.mainClock.autoAdvance = false
        drag(netNames[0], -6f, 14)
        val blank = (0 until 6).flatMap { at ->
            val file = File.createTempFile("cut", ".png")
            compose.onRoot().captureRoboImage(file.path)
            val image = BitmapFactory.decodeFile(file.path)
            file.delete()
            val scale = image.width / compose.onRoot().fetchSemanticsNode().size.width.toFloat()
            val box = listNode(netNames[0]).fetchSemanticsNode()
            val top = box.positionInRoot.y
            val bottom = top + box.size.height
            val gone = netNames.filter { name ->
                val row = row(name)
                // Rows with most of their words in view.
                val from = maxOf(row.positionInRoot.y, top)
                val to = minOf(row.positionInRoot.y + row.size.height, bottom)
                to - from > row.size.height * 0.7f && (from.toInt() until to.toInt()).none { y ->
                    (row.positionInRoot.x.toInt() until (row.positionInRoot.x + 300).toInt()).any { x -> Color.luminance(image.getPixel((x * scale).toInt(), (y * scale).toInt())) < 0.2f }
                }
            }
            frame()
            gone.map { "frame $at: $it" }
        }
        assertEquals("rows blank after the finger lifted", emptyList<String>(), blank)
    }

    @Test fun `a tap that stops the glide opens nothing, and the list still ends on a row`() {
        show(SettingsRoute("thor", "wifi", page = "networks"))
        compose.mainClock.autoAdvance = false
        drag(netNames[0], -6f, 14)
        frames(4)
        val before = offsets(listOf(netNames[4]), netNames[0], 12f)
        frame()
        assertTrue("no glide under way", offsets(listOf(netNames[4]), netNames[0], 12f) != before)
        val list = listNode(netNames[0])
        list.performTouchInput { down(center) }
        frame()
        list.performTouchInput { up() }
        frames()
        assertEquals(null, graph.shared.settings.value?.popup)
        assertARowAtTheTop(netNames, netNames[0], 12f)
    }

    /** On, then back by less than a row: it ends further back, never turning round on the way. */
    private fun goesBack(route: SettingsRoute, names: List<String>, inset: Float, scale: Float, dark: Boolean, motion: MotionLevel? = null) {
        show(route, scale, dark, motion)
        compose.mainClock.autoAdvance = false
        repeat(4) { drag(names[0], -30f, 8); frames() }
        val name = names.last()
        val at = { row(name).positionInRoot.y }
        val start = at()
        val seen = mutableListOf(start)
        val list = listNode(names[0])
        list.performTouchInput { down(center) }
        repeat(5) { list.performTouchInput { moveBy(Offset(0f, 6.dp.toPx())) }; frame(); seen += at() }
        list.performTouchInput { advanceEventTime(400); up() }
        repeat(150) { frame(); seen += at() }
        assertTrue("turned round: ${seen.distinct()}", seen.zipWithNext().all { (a, b) -> b >= a - 0.5f })
        assertTrue("undone: from $start to ${seen.last()}", seen.last() > start + 10f)
        assertARowAtTheTop(names, names[0], inset)
    }

    @Test fun `the Wi-Fi page dragged back settles on back`() = goesBack(SettingsRoute("thor", "wifi", page = "networks"), netNames, 12f, 1f, false)
    @Test fun `the Wi-Fi page dragged back goes back with motion off`() = goesBack(SettingsRoute("thor", "wifi", page = "networks"), netNames, 12f, 1.3f, true, MotionLevel.Off)
    @Test fun `a card's rows dragged back settle on back`() = goesBack(SettingsRoute("thor"), thor, 0f, 1.3f, true)

    @Test fun `a card's top row is not blank between the lift and the glide`() {
        show(SettingsRoute("thor"), 1.3f, true)
        compose.mainClock.autoAdvance = false
        drag(thor[0], -6f, 12)
        val name = thor[1]
        val blank = (0 until 8).filter {
            val file = File.createTempFile("cut", ".png")
            compose.onRoot().captureRoboImage(file.path)
            val image = BitmapFactory.decodeFile(file.path)
            file.delete()
            val scale = image.width / compose.onRoot().fetchSemanticsNode().size.width.toFloat()
            val r = row(name)
            val from = maxOf(r.positionInRoot.y, listNode(thor[0]).fetchSemanticsNode().positionInRoot.y)
            val to = r.positionInRoot.y + r.size.height
            // Light words on the dark card.
            val drawn = to - from < r.size.height * 0.7f || (from.toInt() until to.toInt()).any { y ->
                (r.positionInRoot.x.toInt() until (r.positionInRoot.x + 300).toInt()).any { x -> Color.luminance(image.getPixel((x * scale).toInt(), (y * scale).toInt())) > 0.5f }
            }
            frame()
            !drawn
        }
        assertEquals("$name blank in frames $blank", emptyList<Int>(), blank)
    }
}
