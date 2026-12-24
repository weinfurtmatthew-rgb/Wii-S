package app.wiis.launcher.settings.rows

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.glassBox
import app.wiis.launcher.settings.LocalSettingsHost
import app.wiis.launcher.settings.controls.LocalTouchScreen
import kotlinx.coroutines.flow.MutableStateFlow

/** Sticks (-1..1) and triggers (0..1) as the controller test last saw them. */
data class StickState(val lx: Float = 0f, val ly: Float = 0f, val rx: Float = 0f, val ry: Float = 0f, val lt: Float = 0f, val rt: Float = 0f)

/** What the controller test shows (one per process, so both screens draw the same presses). */
class ControllerTestState {
    val pressed = MutableStateFlow<Set<String>>(emptySet())
    val sticks = MutableStateFlow(StickState())

    fun reset() { pressed.value = emptySet(); sticks.value = StickState() }

    companion object {
        /** The name drawn for a key, or null for keys the drawing doesn't have. */
        fun nameOf(key: Key): String? = when (key) {
            Key.ButtonA -> "A"; Key.ButtonB -> "B"; Key.ButtonX -> "X"; Key.ButtonY -> "Y"
            Key.ButtonL1 -> "L1"; Key.ButtonR1 -> "R1"; Key.ButtonL2 -> "L2"; Key.ButtonR2 -> "R2"
            Key.ButtonThumbLeft -> "L3"; Key.ButtonThumbRight -> "R3"
            Key.ButtonStart -> "Start"; Key.ButtonSelect -> "Select"
            Key.DirectionUp -> "Up"; Key.DirectionDown -> "Down"; Key.DirectionLeft -> "Left"; Key.DirectionRight -> "Right"
            else -> null
        }
    }
}

/**
 * Settings › Controllers › Test buttons and sticks: a drawing of the Thor's controls; buttons light
 * up while pressed, the sticks and triggers move. Holding B for a second leaves (on top).
 */
@Composable
fun ControllerTestPage(modifier: Modifier = Modifier) {
    val host = LocalSettingsHost.current
    val style = LocalWiis.current
    val test = host.session.test
    val pressed by test.pressed.collectAsStateWithLifecycle()
    val sticks by test.sticks.collectAsStateWithLifecycle()
    val touch = LocalTouchScreen.current
    val measurer = rememberTextMeasurer()
    val label = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth().glassBox(style, RoundedCornerShape(24.dp)).padding(12.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawPad(pressed, sticks, style.glassText, style.glassTextMuted, style.glassFill, measurer, label)
            }
        }
        Text(
            if (touch) "Press the Thor's buttons: they light up here and on the top screen. Hold B on the controller to leave."
            else "Press any button or move a stick. Hold B for a second to leave.",
            style = muted(12),
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

/** The Thor's controls on a 320 × 150 grid, centred and scaled into the canvas. */
private fun DrawScope.drawPad(pressed: Set<String>, s: StickState, ink: Color, faint: Color, paper: Color, measurer: TextMeasurer, label: TextStyle) {
    val u = minOf(size.width / 320f, size.height / 150f)
    val ox = (size.width - 320f * u) / 2f
    val oy = (size.height - 150f * u) / 2f
    fun p(x: Float, y: Float) = Offset(ox + x * u, oy + y * u)
    val line = Stroke(2f * u)
    fun on(name: String) = name in pressed

    fun button(name: String, x: Float, y: Float, w: Float, h: Float, r: Float, text: String = name, level: Float = 0f) {
        val lit = on(name) || level > 0.05f
        val fill = if (lit) ink.copy(alpha = if (on(name)) 1f else 0.25f + 0.75f * level) else paper
        drawRoundRect(fill, p(x, y), Size(w * u, h * u), CornerRadius(r * u))
        drawRoundRect(if (lit) ink else faint, p(x, y), Size(w * u, h * u), CornerRadius(r * u), style = line)
        // The letters keep their size at large text: the drawn buttons do not grow.
        val t = measurer.measure(text, label.copy(fontSize = label.fontSize * ((u / 1.6f).coerceIn(0.6f, 1.4f) / fontScale), color = if (on(name)) paper else ink))
        drawText(t, topLeft = p(x + w / 2, y + h / 2) - Offset(t.size.width / 2f, t.size.height / 2f))
    }

    // Shoulders and triggers along the top edge.
    button("L2", 14f, 0f, 46f, 14f, 6f, level = s.lt)
    button("L1", 66f, 0f, 46f, 14f, 6f)
    button("R1", 208f, 0f, 46f, 14f, 6f)
    button("R2", 260f, 0f, 46f, 14f, 6f, level = s.rt)
    // The body, with the bottom screen in the middle.
    drawRoundRect(faint, p(4f, 22f), Size(312f * u, 126f * u), CornerRadius(26f * u), style = line)
    drawRoundRect(faint.copy(alpha = 0.5f), p(108f, 36f), Size(104f * u, 72f * u), CornerRadius(8f * u), style = line)

    // Left: stick above the D-pad. Right: A B X Y above the right stick.
    stick(p(56f, 58f), 18f * u, s.lx, s.ly, on("L3"), ink, faint, paper, line)
    button("Up", 46f, 88f, 18f, 16f, 4f, "▲")
    button("Down", 46f, 122f, 18f, 16f, 4f, "▼")
    button("Left", 28f, 105f, 18f, 16f, 4f, "◀")
    button("Right", 64f, 105f, 18f, 16f, 4f, "▶")
    button("Y", 238f, 50f, 22f, 22f, 11f)
    button("X", 260f, 32f, 22f, 22f, 11f)
    button("B", 260f, 68f, 22f, 22f, 11f)
    button("A", 282f, 50f, 22f, 22f, 11f)
    stick(p(264f, 116f), 16f * u, s.rx, s.ry, on("R3"), ink, faint, paper, line)
    button("Select", 120f, 120f, 36f, 14f, 7f)
    button("Start", 164f, 120f, 36f, 14f, 7f)
}

private fun DrawScope.stick(c: Offset, r: Float, x: Float, y: Float, clicked: Boolean, ink: Color, faint: Color, paper: Color, line: Stroke) {
    drawCircle(paper, r, c)
    drawCircle(faint, r, c, style = line)
    val moved = kotlin.math.abs(x) > 0.08f || kotlin.math.abs(y) > 0.08f
    val knob = c + Offset(x.coerceIn(-1f, 1f) * r * 0.55f, y.coerceIn(-1f, 1f) * r * 0.55f)
    drawCircle(if (clicked || moved) ink else faint.copy(alpha = 0.6f), r * 0.42f, knob)
}
