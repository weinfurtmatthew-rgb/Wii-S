package app.wiis.launcher.settings.keyboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.wiis.designsystem.LocalWiis
import app.wiis.launcher.settings.TextEntry

/**
 * A keyboard on the bottom screen while a text field is open on top (the bottom window can't
 * take Android's keyboard). Keys change SharedState.text; Done sets [TextEntry.done]. STUB.
 */
@Composable
fun BottomKeyboard(entry: TextEntry) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(entry.label, style = LocalWiis.current.label) }
}
