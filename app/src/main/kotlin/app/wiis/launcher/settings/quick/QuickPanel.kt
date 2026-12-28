package app.wiis.launcher.settings.quick

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import app.wiis.designsystem.lineBox
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.BoxWithConstraints
import app.wiis.launcher.settings.rows.scrollFade
import app.wiis.launcher.settings.instantWhenOff
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.designsystem.BatteryIcon
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.glassBox
import app.wiis.launcher.ui.regionalDate
import app.wiis.launcher.settings.LocalCardColour
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.balloonLayer
import app.wiis.launcher.settings.rememberMotionLevel
import app.wiis.launcher.sound.menuSoundsPlay
import app.wiis.launcher.settings.controls.SettingButton
import app.wiis.launcher.settings.controls.SettingChoiceRow
import app.wiis.launcher.settings.controls.SettingSlider
import app.wiis.launcher.settings.controls.SettingSwitch
import app.wiis.launcher.settings.controls.rememberSettingsHost
import app.wiis.launcher.settings.controls.rememberSystemControls
import app.wiis.launcher.ui.rememberClockText
import app.wiis.system.controls.AndroidScreen
import kotlinx.coroutines.delay
import java.util.Date
import kotlin.math.roundToInt

/** The panel's width and its gap to the screen's edges (docs: 320 dp, full height minus 16 dp). */
private val PanelWidth = 320.dp
private val PanelMargin = 16.dp
private val PanelPadding = 16.dp
/** The focus ring reaches 4 dp out of its row: 6 dp between rows keeps it off the next one. */
private val PanelGap = 6.dp
private val PanelRow = 42.dp
private val PanelValueWidth = 34.dp

/**
 * Quick settings on the top screen: hold Start. B, Back or Start closes it ([onClose]);
 * a row that needs the full Settings calls [onOpenSettings] with where to go.
 *
 * A glass panel at the right edge slides in over Home (dimmed 25%); focus stays inside it and
 * starts on Brightness.
 */
@Composable
fun QuickPanel(
    onClose: () -> Unit,
    onOpenSettings: (SettingsRoute) -> Unit,
    /** How far the panel has inflated (1 open); a [BalloonHost] animates it. */
    progress: () -> Float = { 1f },
    /** The status pill it grows from (null: the top right corner). */
    origin: androidx.compose.ui.geometry.Rect? = null,
    /** On its way out: it takes no focus, keys or taps, so what is underneath is live again. */
    closing: Boolean = false,
) {
    val style = LocalWiis.current
    val level = rememberMotionLevel()
    val scroll = rememberScrollState()
    val controls = rememberSystemControls()
    val host = rememberSettingsHost()
    val context = LocalContext.current
    // Watch the device while the panel shows; re-read it when Wii-S comes back from Android's page.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(controls, lifecycle) {
        controls.start()
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) controls.refresh() }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            controls.stop()
        }
    }
    val screen by controls.screen.collectAsStateWithLifecycle()
    val sound by controls.sound.collectAsStateWithLifecycle()
    val wifi by controls.wifi.collectAsStateWithLifecycle()
    val bluetooth by controls.bluetooth.collectAsStateWithLifecycle()
    val power by controls.power.collectAsStateWithLifecycle()
    val access by controls.access.collectAsStateWithLifecycle()
    val appearance by host.appearance.collectAsStateWithLifecycle()
    val muted by host.soundsMuted.collectAsStateWithLifecycle()
    val forceOn by host.soundsForceOn.collectAsStateWithLifecycle()
    val soundsOn = menuSoundsPlay(style.spec.sounds.enabled, muted, forceOn)

    BackHandler(enabled = !closing, onBack = onClose)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }

    // Sliders and switches fill with the pill colour, whatever the theme's accent.
    CompositionLocalProvider(LocalCardColour provides style.tabActiveFill) {
    Box(
        Modifier
            .fillMaxSize()
            // Home stays visible, dimmed 25%.
            .drawBehind { drawRect(Color.Black.copy(alpha = 0.25f * progress().coerceIn(0f, 1f))) }
            .then(if (closing) Modifier.focusProperties { canFocus = false } else Modifier.pointerInput(Unit) { detectTapGestures { onClose() } }),
    ) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(PanelMargin)
                .width(PanelWidth)
                .fillMaxHeight()
                .balloonLayer(progress, origin, level)
                // B closes it here, before Android turns B into Back (and in tests, which have no Back).
                .onPreviewKeyEvent { e ->
                    if (!closing && e.type == KeyEventType.KeyDown && (e.key == Key.ButtonB || e.key == Key.Back || e.key == Key.Escape)) { onClose(); true } else false
                }
                // Focus never leaves the panel while it is open; closing, it lets go to whoever had it before.
                .focusProperties { onExit = { if (!closing) cancelFocusChange() } }
                .focusGroup()
                .semantics {
                    paneTitle = "Quick settings"
                    isTraversalGroup = true
                }
                .glassBox(style, RoundedCornerShape(24.dp))
                .pointerInput(Unit) { detectTapGestures { } }
                // With large text the rows are taller than the panel: a cut one fades rather than showing a sliver.
                .scrollFade(scroll)
                .verticalScroll(scroll)
                .instantWhenOff(scroll)
                .padding(PanelPadding),
            verticalArrangement = Arrangement.spacedBy(PanelGap),
        ) {
            PanelHeader(power.percent, QuickValues.battery(power), Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp))
            if (access.writeSettings) {
                SettingSlider(
                    "Brightness", screen.brightness, { controls.setBrightness(it) }, QuickValues.percent(screen.brightness),
                    modifier = Modifier.focusRequester(first), icon = "display",
                    showLabel = false, ringThumb = true, height = PanelRow, valueWidth = PanelValueWidth,
                )
            } else {
                // Android has to allow Wii-S to change the brightness; its page opens over Wii-S
                // (on a device without that page the row only says so).
                val allow = remember(controls) { controls.androidScreen(AndroidScreen.WriteSettings) }
                SettingChoiceRow(
                    "Brightness", if (allow != null) "Allow" else "Not allowed",
                    onClick = { allow?.let { runCatching { context.startActivity(Intent(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } },
                    modifier = Modifier.focusRequester(first), icon = "display", handsOff = allow != null, enabled = allow != null, height = PanelRow,
                )
            }
            val volume = QuickValues.volume(sound)
            SettingSlider(
                "Volume", volume, { controls.setVolume((it * sound.max).roundToInt()) }, QuickValues.percent(volume),
                step = 1f / sound.max.coerceAtLeast(1), icon = "sound",
                showLabel = false, ringThumb = true, height = PanelRow, valueWidth = PanelValueWidth,
            )
            SettingChoiceRow("Wi-Fi", QuickValues.wifi(wifi), { onOpenSettings(SettingsRoute("thor", "wifi", page = "networks")) }, icon = "wifi", height = PanelRow, tight = true)
            SettingChoiceRow("Bluetooth", QuickValues.bluetooth(bluetooth), { onOpenSettings(SettingsRoute("thor", "bluetooth", page = "devices")) }, icon = "bluetooth", height = PanelRow, tight = true)
            SettingChoiceRow("Light or dark", QuickValues.appearanceLabel(appearance), { host.setAppearance(QuickValues.nextAppearance(appearance)) }, icon = "moon", height = PanelRow, tight = true)
            SettingSwitch("Menu sounds", soundsOn, { on -> host.setMenuSounds(on) }, icon = "music", height = PanelRow, tight = true)
            SettingButton("All settings", { onOpenSettings(SettingsRoute()) }, primary = true, modifier = Modifier.padding(top = 4.dp))
        }
    }
    }
}

/** The time large, the date under it, and the battery at the right. */
@Composable
private fun PanelHeader(percent: Int?, battery: String, modifier: Modifier = Modifier) {
    val style = LocalWiis.current
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(60_000 - value % 60_000) }
    }
    val time = rememberClockText().substringAfterLast("  ")
    // The last two words of the date stay together, so a number is never alone on a line.
    val date = regionalDate("EEEEMMMMd", now).let { d -> d.lastIndexOf(' ').let { i -> if (i < 0) d else d.substring(0, i) + "\u00a0" + d.substring(i + 1) } }
    val dateStyle = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = style.glassTextMuted)
    val batteryStyle = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = style.glassText)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // The date sits beside the battery while both fit; with large text it takes the whole width under it.
        val beside = with(LocalDensity.current) {
            measurer.measure(date, dateStyle).size.width + measurer.measure(battery, batteryStyle).size.width + 38.dp.roundToPx() <= constraints.maxWidth
        }
        val clock: @Composable () -> Unit = {
            // The line is 1.05 of the size, as in the workbench: the font's own line is half as tall again, and the panel would scroll.
            Text(time, style = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.Bold, fontSize = 28.sp, color = style.glassText), maxLines = 1, modifier = Modifier.lineBox((28 * 1.05f).sp))
        }
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    clock()
                    if (beside) Text(date, style = dateStyle)
                }
                Spacer(Modifier.width(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BatteryIcon(22.dp, style.glassText, percent)
                    Spacer(Modifier.width(6.dp))
                    Text(battery, style = batteryStyle)
                }
            }
            if (!beside) Text(date, style = dateStyle)
        }
    }
}
