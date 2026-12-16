package app.wiis.launcher.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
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
        assertNotDrawn(long)
    }

    @Test fun valueChangingToLongNeverDrawsOnFirstFrame() {
        value = "Off"
        content()
        compose.onNodeWithText("Off").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        value = long
        // Step frame by frame to the first one that no longer shows the old value: that is the new value's first frame.
        var frames = 0
        while (compose.onAllNodesWithText("Off", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) {
            check(++frames < 20) { "value never changed" }
            compose.mainClock.advanceTimeByFrame()
        }
        assertNotDrawn(long)
    }

    private fun assertNotDrawn(text: String) {
        val nodes = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes()
        nodes.forEach {
            check(!it.layoutInfo.isPlaced) { "value was placed (drawn) at ${it.size}" }
        }
    }
}
