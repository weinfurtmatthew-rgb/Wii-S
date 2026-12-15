package app.wiis.launcher.settings.quick

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.wiis.designsystem.LocalWiis

/** The bottom screen's Quick settings page (swiped to, after Stats and Achievements). STUB. */
@Composable
fun QuickPage() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Quick settings", style = LocalWiis.current.label) }
}
