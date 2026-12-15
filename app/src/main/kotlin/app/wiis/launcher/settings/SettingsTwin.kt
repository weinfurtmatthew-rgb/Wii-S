package app.wiis.launcher.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.wiis.designsystem.LocalWiis

/**
 * The bottom screen while Settings is open on top: the same place, for touch. Taps move
 * SharedState.settings (with by = Bottom) and change settings directly.
 *
 * STUB until the settings pages are built.
 */
@Composable
fun SettingsTwin(route: SettingsRoute) {
    val style = LocalWiis.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("Settings: ${route.card ?: "home"} / ${route.row ?: ""}", style = style.label)
    }
}
