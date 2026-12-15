package app.wiis.launcher.settings.controls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import app.wiis.launcher.AppGraph
import app.wiis.launcher.graph
import app.wiis.launcher.settings.SettingsCommand
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.TextEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * The Wii-S side of the quick settings and the bottom keyboard: device-level preferences
 * (appearance, menu sounds) and what the bottom screen asks of the top one. The app's is backed
 * by AppGraph; tests provide a [PreviewSettingsHost] through [LocalSettingsHost].
 */
interface SettingsHost {
    /** "theme" (as the theme says), "system", "light" or "dark". */
    val appearance: StateFlow<String>
    fun setAppearance(value: String)

    /** Menu sounds off on this device (Wii-S's own switch, over the theme). */
    val soundsMuted: StateFlow<Boolean>
    fun setSoundsMuted(muted: Boolean)

    /** Menu sounds were turned on on this device, over a theme that has them off. */
    val soundsForceOn: StateFlow<Boolean> get() = MutableStateFlow(false)

    /** Settings › Menu sounds' switch: on (even over a theme with sounds off) or off. */
    fun setMenuSounds(on: Boolean) = setSoundsMuted(!on)

    /** Opens Settings on the top screen at [route] (from either screen). */
    fun openSettings(route: SettingsRoute)

    /**
     * From the bottom screen: opens Settings on top at [route], then has the top screen run
     * [command] (an Android screen, a permission). The command waits in SharedState until the top
     * screen's Settings is showing and takes it.
     */
    fun handOff(route: SettingsRoute, command: SettingsCommand)

    /** The text being typed (SharedState.text). */
    val text: StateFlow<TextEntry?>
    fun editText(change: (TextEntry) -> TextEntry)
    fun setText(entry: TextEntry?)
}

val LocalSettingsHost = staticCompositionLocalOf<SettingsHost?> { null }

/** [LocalSettingsHost], or the app's own when none is provided. */
@Composable
fun rememberSettingsHost(): SettingsHost {
    LocalSettingsHost.current?.let { return it }
    val context = LocalContext.current
    return remember(context) { GraphSettingsHost(context.graph) }
}

/** The app's [SettingsHost]: AppGraph's preferences and SharedState. */
class GraphSettingsHost(private val graph: AppGraph) : SettingsHost {
    override val appearance: StateFlow<String> get() = graph.appearance
    override fun setAppearance(value: String) = graph.setAppearance(value)
    override val soundsMuted: StateFlow<Boolean> get() = graph.sounds.muted
    override fun setSoundsMuted(muted: Boolean) = graph.sounds.setMuted(muted)
    override val soundsForceOn: StateFlow<Boolean> get() = graph.sounds.forceOn
    override fun setMenuSounds(on: Boolean) = graph.sounds.setMenuSounds(on)
    override fun openSettings(route: SettingsRoute) = graph.shared.openSettings(route)

    override fun handOff(route: SettingsRoute, command: SettingsCommand) {
        graph.shared.openSettings(route)
        graph.shared.sendSettingsCommand(command)
    }

    override val text: StateFlow<TextEntry?> get() = graph.shared.text
    override fun editText(change: (TextEntry) -> TextEntry) = graph.shared.editText(change)
    override fun setText(entry: TextEntry?) = graph.shared.setText(entry)
}

/** A [SettingsHost] that only keeps state, for screenshot tests and samples. */
class PreviewSettingsHost(appearance: String = "theme", muted: Boolean = false, text: TextEntry? = null, forceOn: Boolean = false) : SettingsHost {
    override val appearance = MutableStateFlow(appearance)
    override val soundsMuted = MutableStateFlow(muted)
    override val soundsForceOn = MutableStateFlow(forceOn)
    override val text = MutableStateFlow(text)

    /** Where Settings was opened, newest last. */
    val opened = mutableListOf<SettingsRoute>()

    /** Commands sent to the top screen, newest last. */
    val commands = mutableListOf<SettingsCommand>()

    override fun setAppearance(value: String) { appearance.value = value }
    override fun setSoundsMuted(muted: Boolean) { soundsMuted.value = muted }
    override fun setMenuSounds(on: Boolean) { soundsMuted.value = !on; soundsForceOn.value = on }
    override fun openSettings(route: SettingsRoute) { opened += route }
    override fun handOff(route: SettingsRoute, command: SettingsCommand) { opened += route; commands += command }
    override fun editText(change: (TextEntry) -> TextEntry) = text.update { it?.let(change) }
    override fun setText(entry: TextEntry?) { text.value = entry }
}
