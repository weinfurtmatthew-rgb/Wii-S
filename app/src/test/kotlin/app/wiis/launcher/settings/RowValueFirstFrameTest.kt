package app.wiis.launcher.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A row value that is too long must not draw even for one frame (decided in layout, not after it). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class RowValueFirstFrameTest {
    @get:Rule val compose = createComposeRule()
    private var value by mutableStateOf("Off")
    private val long = "A very long network name that cannot fit in this row at all"

    private fun content() = compose.setContent {
        Box(Modifier.width(70.dp)) { SettingsRowItem(SettingsRow("wifi", "Wi-Fi", "wifi"), value, false, Modifier) {} }
    }

    @Test fun longValueNeverDrawsOnFirstFrame() {
        value = long
        compose.mainClock.autoAdvance = false
        content()
        compose.mainClock.advanceTimeByFrame()
        assertNotDrawn()
    }

    @Test fun valueChangingToLongNeverDrawsOnFirstFrame() {
        value = "Off"
        content()
        check(rowSemantics() == "Wi-Fi#Off")
        compose.mainClock.autoAdvance = false
        value = long
        // Step frame by frame to the first one that no longer shows the old value: that is the new value's first frame.
        var frames = 0
        while (rowSemantics() != "Wi-Fi#$long") {
            check(++frames < 20) { "value never changed" }
            compose.mainClock.advanceTimeByFrame()
        }
        assertNotDrawn()
    }

    @Test fun shownValueIsReadOnce() {
        value = "Off"
        content()
        val r = rowSemantics()
        check(r == "Wi-Fi#Off") { r }
        val nodes = valueNodes()
        check(nodes.size == 1) { "one value node, was ${nodes.size}" }
        check(nodes[0].layoutInfo.isPlaced) { "a fitting value is placed" }
        check(nodes[0].size.width > 0) { "a fitting value has width, was ${nodes[0].size}" }
    }

    @Test fun longValueChangingToShortShowsAgain() {
        value = long
        content()
        check(valueNodes().none { it.layoutInfo.isPlaced && it.size.width > 0 }) { "long value hidden" }
        value = "Off"
        compose.waitForIdle()
        val nodes = valueNodes()
        check(nodes.size == 1 && nodes[0].layoutInfo.isPlaced && nodes[0].size.width > 0) { "short value shown again: ${nodes.map { it.size }}" }
        check(rowSemantics() == "Wi-Fi#Off")
    }

    @Test fun valueShowsExactlyWhenItFitsAndHidesOnePixelOver() {
        var widthPx by mutableStateOf(2000)
        value = "Off"
        compose.setContent {
            val d = LocalDensity.current
            Box(Modifier.width(with(d) { widthPx.toDp() })) { SettingsRowItem(SettingsRow("wifi", "Wi-Fi", "wifi"), value, false, Modifier) {} }
        }
        fun shown(): Boolean {
            compose.waitForIdle()
            return valueNodes().any { it.layoutInfo.isPlaced && it.size.width > 0 }
        }
        check(shown()) { "fits when wide" }
        val fullWidth = valueNodes().single().size.width
        // Narrow one pixel at a time: the value must vanish at the first width that is one px too small.
        var w = 2000
        while (shown()) { widthPx = --w; check(w > 0) { "never hid" } }
        val hiddenAt = w
        widthPx = hiddenAt + 1
        check(shown()) { "fits exactly at ${hiddenAt + 1}px" }
        check(valueNodes().single().size.width == fullWidth) { "whole value at the boundary" }
        widthPx = hiddenAt
        check(!shown()) { "one px over hides at ${hiddenAt}px" }
        widthPx = hiddenAt - 40
        check(!shown()) { "stays hidden when narrower" }
        widthPx = hiddenAt + 1
        check(shown()) { "returns at the boundary" }
    }

    @Test fun hiddenValueIsStillInTheRowSemantics() {
        value = long
        content()
        val r = rowSemantics()
        check(r == "Wi-Fi#$long") { r }
    }

    private fun rowSemantics(): String {
        val n = compose.onAllNodes(hasText("Wi-Fi")).fetchSemanticsNodes().single()
        val c = n.config
        val text = c.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("|")
        return text + "#" + c.getOrNull(SemanticsProperties.StateDescription)
    }

    private fun valueNodes() = compose.onAllNodesWithTag("rowValue", useUnmergedTree = true).fetchSemanticsNodes()

    private fun assertNotDrawn() {
        val nodes = valueNodes()
        nodes.forEach {
            check(!it.layoutInfo.isPlaced) { "value was placed (drawn) at ${it.size}" }
        }
    }
}
