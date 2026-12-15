package app.wiis.launcher.settings

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.wiis.launcher.graph
import app.wiis.launcher.home.PopupLayer
import app.wiis.launcher.system.SettingsPanel

/**
 * Settings on the top screen, full screen over Home, drawn from [route] (shared with the bottom
 * screen). B steps back one level ([SettingsRoute.back]); [onClose] when that leaves Settings.
 *
 * STUB: shows the 0.6 popup until the new Settings replace it.
 */
@Composable
fun SettingsScreen(route: SettingsRoute, onClose: () -> Unit, onPickRomFolder: () -> Unit) {
    val graph = LocalContext.current.graph
    val old = when (route.row) { "theme", "sounds", "art", "widgets", "ra", "report" -> route.row; else -> "theme" }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = (maxHeight.value - 56 - 36).toInt().coerceAtLeast(240)
        PopupLayer(onDismiss = onClose, width = (maxWidth - 48.dp).coerceAtMost(800.dp)) {
            SettingsPanel(old, onPage = { graph.shared.openSettings(SettingsRoute.forOldPage(it)) }, onPickRomFolder = onPickRomFolder, height = height.dp)
        }
    }
}
