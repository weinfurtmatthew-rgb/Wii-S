package app.wiis.launcher.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.ui.ConsoleMark
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Every console's corner tab with its white drawing. Images: console-tabs-*.png. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class ConsoleTabScreenshots {
    @get:Rule val compose = createComposeRule()

    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private val consoles = listOf(
        "nes", "snes", "n64", "gb", "gbc", "gba", "nds", "n3ds", "gc",
        "wii", "wiiu", "switch", "genesis", "psx", "ps2", "psp", "xbox360", "steam",
    )

    private fun tabs(dark: Boolean) {
        compose.setContent {
            WiisTheme(spec = ThemeSpec().resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val style = LocalWiis.current
                Column(Modifier.fillMaxSize().background(style.background).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    for (row in consoles.chunked(6)) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        for (id in row) Box(Modifier.size(116.dp, 120.dp).background(style.glassFill)) {
                            ConsoleMark(id)
                            Text(id, Modifier.align(Alignment.BottomCenter).padding(8.dp), color = style.textMuted)
                        }
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage(File(outDir, "console-tabs-${if (dark) "dark" else "light"}.png").path)
    }

    @Test fun light() = tabs(false)

    @Test fun dark() = tabs(true)
}
