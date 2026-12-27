package app.wiis.launcher.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.colouredFace
import app.wiis.designsystem.glassBox
import app.wiis.designsystem.raisedShadow
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Breaker 2: the kept shadow and face layers must not go stale. Run with -Pscreenshots. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w400dp-h300dp-land-xhdpi", application = Application::class)
class BreakerNewLookCacheTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private data class Look(val dark: Boolean, val size: Int, val radius: Int, val face: Color, val all: Boolean, val rest: Float)

    /** Each change on a living card must look the same as that card built afresh. */
    @Test fun aChangedCardLooksLikeAFreshOne() {
        var look by mutableStateOf(Look(false, 100, 18, Color.Red, false, 8f))
        var generation by mutableStateOf(0)
        compose.setContent {
            val base = ThemeSpec()
            val spec = base.resolve(look.dark).let { it.copy(gloss = it.gloss.copy(shadowRest = look.rest)) }
            androidx.compose.runtime.key(generation) {
                WiisTheme(spec = spec, feedback = UiFeedback.None) {
                    val style = LocalWiis.current
                    val shape = RoundedCornerShape(look.radius.dp)
                    Box(Modifier.fillMaxSize().background(Color.Gray)) {
                        Box(Modifier.offset(30.dp, 30.dp).size(look.size.dp).glassBox(style, shape))
                        Box(Modifier.offset(200.dp, 30.dp).size(look.size.dp).raisedShadow(style, shape).background(look.face, shape).colouredFace(style, shape, look.face, look.all))
                    }
                }
            }
        }
        fun frame(name: String): IntArray {
            compose.waitForIdle()
            val file = File(outDir, "$name.png")
            compose.onRoot().captureRoboImage(file.path)
            val b = android.graphics.BitmapFactory.decodeFile(file.path)
            return IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        }
        frame("breaker2-cache-start")
        val steps = listOf<(Look) -> Look>(
            { it.copy(dark = true) }, { it.copy(size = 140) }, { it.copy(radius = 40) }, { it.copy(face = Color.Blue) },
            { it.copy(all = true) }, { it.copy(rest = 30f) }, { it.copy(dark = false) }, { it.copy(size = 60) },
        )
        for ((i, step) in steps.withIndex()) {
            look = step(look)
            val changed = frame("breaker2-cache-$i-changed")
            generation++
            val fresh = frame("breaker2-cache-$i-fresh")
            assertEquals("pixels that differ from a fresh card after step $i ($look)", 0, changed.indices.count { changed[it] != fresh[it] })
        }
    }
}
