package app.wiis.launcher.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.launcher.AppGraph
import app.wiis.launcher.controller.HomeButtonService
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsBottom
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.Access
import app.wiis.system.controls.PreviewSystemControls
import app.wiis.system.controls.SystemControls

// What the three HomeButton screen tests share: Settings, Controllers, driven by the controller.

/** The Home button service: switched on in Android, and bound. */
internal fun setHomeButton(controls: PreviewSystemControls, enabled: Boolean, connected: Boolean = enabled) {
    HomeButtonService.connected.value = connected
    controls.access.value = Access(nearby = true, writeSettings = true, home = true, homeButton = enabled)
}

/** Settings, Controllers with a controller in use; [bottom] shows the other screen's side of it. */
internal fun ComposeContentTestRule.showControllers(
    graph: AppGraph,
    controls: SystemControls,
    dark: Boolean = false,
    popup: SettingsPopup? = null,
    bottom: Boolean = false,
) {
    graph.shared.openSettings(SettingsRoute("thor", "controllers", popup = popup))
    mainClock.autoAdvance = false
    setContent {
        val inputMode = LocalInputModeManager.current
        var ready by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
        if (ready) {
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(LocalSystemControls provides controls, LocalSettingsMotion provides MotionLevel.Off) {
                    val r by graph.shared.settings.collectAsState()
                    r?.let {
                        if (bottom) Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { SettingsBottom(it) }
                        else SettingsScreen(it, onClose = {}, onPickRomFolder = {})
                    }
                }
            }
        }
    }
    settle()
}

internal fun ComposeContentTestRule.settle() = repeat(20) { mainClock.advanceTimeBy(100); waitForIdle(); Thread.sleep(10) }

@OptIn(ExperimentalTestApi::class)
internal fun ComposeContentTestRule.press(key: Key) {
    onNode(isFocused()).performKeyInput { pressKey(key) }
    settle()
}

internal fun ComposeContentTestRule.focused(): SemanticsNode? = onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()

private fun texts(n: SemanticsNode): List<String> =
    n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.children.flatMap(::texts)

internal fun ComposeContentTestRule.focusedText() = focused()?.let(::texts)?.joinToString(" ") ?: "nothing"

/** Moves down the pane until the focused control says [label]. */
internal fun ComposeContentTestRule.downTo(label: String) {
    repeat(14) {
        if (label in focusedText()) return
        press(Key.DirectionDown)
    }
    error("never reached '$label', on '${focusedText()}'")
}
