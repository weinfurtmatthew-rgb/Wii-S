package app.wiis.launcher.settings.quick

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import app.wiis.designsystem.LocalWiis
import app.wiis.launcher.home.PopupLayer
import app.wiis.launcher.settings.SettingsRoute

/**
 * Quick settings on the top screen: hold Start. B, Back or Start closes it ([onClose]);
 * a row that needs the full Settings calls [onOpenSettings] with where to go.
 *
 * STUB until the quick panel is built.
 */
@Composable
fun QuickPanel(onClose: () -> Unit, onOpenSettings: (SettingsRoute) -> Unit) {
    PopupLayer(onDismiss = onClose, width = 320.dp) { Text("Quick settings", style = LocalWiis.current.body) }
}
