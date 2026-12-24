package app.wiis.launcher.settings.quick

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import app.wiis.designsystem.WiisStyle
import app.wiis.launcher.settings.rows.bottomFade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.em
import app.wiis.launcher.settings.LocalCardColour
import app.wiis.launcher.settings.SettingsTree
import app.wiis.launcher.settings.cardColour
import app.wiis.launcher.settings.controls.rowLabel
import app.wiis.launcher.settings.controls.rowValue
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.designsystem.BatteryIcon
import app.wiis.designsystem.LocalUiFeedback
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.UiEvent
import app.wiis.designsystem.glass
import app.wiis.designsystem.glassBox
import app.wiis.launcher.settings.SettingsCommand
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.sound.menuSoundsPlay
import app.wiis.launcher.settings.controls.ControlIcon
import app.wiis.launcher.settings.controls.LocalTouchScreen
import app.wiis.launcher.settings.controls.SettingButton
import app.wiis.launcher.settings.controls.SettingSlider
import app.wiis.launcher.settings.controls.rememberSettingsHost
import app.wiis.launcher.settings.controls.rememberSystemControls
import app.wiis.system.controls.AndroidScreen
import kotlin.math.roundToInt

/** Where the bottom screen's taps open Settings on top. */
private val WIFI = SettingsRoute("thor", "wifi")
private val WIFI_NETWORKS = SettingsRoute("thor", "wifi", page = "networks")
private val BLUETOOTH = SettingsRoute("thor", "bluetooth")
private val BLUETOOTH_DEVICES = SettingsRoute("thor", "bluetooth", page = "devices")
private val SCREEN = SettingsRoute("thor", "screen")

/** What a control says when Android hasn't allowed Wii-S something yet (it's asked on the top screen). */
private const val ALLOW = "Allow on the top screen"

/**
 * The bottom screen's Quick settings page (swiped to, after Stats and Achievements), for touch:
 * Wi-Fi, Bluetooth, Airplane mode and Menu sounds as four tiles, Brightness and Volume sliders, the
 * battery, and All settings. Anything that needs Android opens Settings on the top screen.
 *
 * [visible]: the page is showing (the pager also composes its neighbours); the device is only
 * watched while it is.
 */
@Composable
fun QuickPage(visible: Boolean = true, modifier: Modifier = Modifier) {
    val controls = rememberSystemControls()
    val host = rememberSettingsHost()
    DisposableEffect(controls, visible) {
        if (visible) controls.start()
        onDispose { if (visible) controls.stop() }
    }
    val screen by controls.screen.collectAsStateWithLifecycle()
    val sound by controls.sound.collectAsStateWithLifecycle()
    val wifi by controls.wifi.collectAsStateWithLifecycle()
    val bluetooth by controls.bluetooth.collectAsStateWithLifecycle()
    val power by controls.power.collectAsStateWithLifecycle()
    val access by controls.access.collectAsStateWithLifecycle()
    val muted by host.soundsMuted.collectAsStateWithLifecycle()
    val forceOn by host.soundsForceOn.collectAsStateWithLifecycle()
    val soundsOn = menuSoundsPlay(LocalWiis.current.spec.sounds.enabled, muted, forceOn)

    val style = LocalWiis.current
    CompositionLocalProvider(LocalTouchScreen provides true, LocalCardColour provides style.tabActiveFill) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            // All settings sits at the foot of the page; with large text the page is taller and scrolls.
            val scroll = rememberScrollState()
            // Both sliders' tracks start at the same x: each name gets the wider one's room.
            val measurer = rememberTextMeasurer()
            val nameStyle = sliderName(style)
            val nameRoom = with(LocalDensity.current) {
                maxOf(listOf("Brightness", "Volume").maxOf { measurer.measure(it, nameStyle, softWrap = false, maxLines = 1).size.width }.toDp(), SliderNameRoom)
            }
            // With large text, a card cut by the foot of the page fades out rather than showing a sliver.
            Column(Modifier.fillMaxSize().bottomFade(scroll).verticalScroll(scroll).heightIn(min = maxHeight), verticalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(Gap)) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                        val wifiHidden = !access.nearby && wifi.connection?.ssid == null && QuickValues.wifiOn(wifi)
                        QuickTile(
                            "Wi-Fi", if (wifiHidden) ALLOW else QuickValues.wifi(wifi), "wifi",
                            on = QuickValues.wifiOn(wifi) && !wifiHidden,
                            onClick = { host.openSettings(if (wifiHidden) WIFI else WIFI_NETWORKS) },
                            modifier = Modifier.weight(1f),
                        )
                        QuickTile(
                            "Bluetooth", if (!access.nearby && bluetooth.on) ALLOW else QuickValues.bluetooth(bluetooth), "bluetooth",
                            on = bluetooth.on && access.nearby,
                            onClick = { host.openSettings(if (!access.nearby) BLUETOOTH else BLUETOOTH_DEVICES) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                        // Apps can't switch airplane mode: Android's Internet panel opens on the top screen.
                        QuickTile(
                            "Airplane mode", (if (wifi.airplane) "On" else "Off") + " · Android's panel", "airplane",
                            on = wifi.airplane,
                            onClick = { host.handOff(WIFI, SettingsCommand.OpenAndroid(AndroidScreen.InternetPanel)) },
                            modifier = Modifier.weight(1f),
                        )
                        QuickTile(
                            "Menu sounds", if (soundsOn) "On" else "Off", "music",
                            on = soundsOn,
                            onClick = { host.setMenuSounds(!soundsOn) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (access.writeSettings) {
                        SliderCard("Brightness", screen.brightness, { controls.setBrightness(it) }, QuickValues.percent(screen.brightness), "display", nameRoom)
                    } else {
                        AllowCard("Brightness", "display") { host.openSettings(SCREEN) }
                    }
                    val volume = QuickValues.volume(sound)
                    SliderCard("Volume", volume, { controls.setVolume((it * sound.max).roundToInt()) }, QuickValues.percent(volume), "sound", nameRoom, step = 1f / sound.max.coerceAtLeast(1))
                    BatteryCard(power.percent, QuickValues.batteryLine(power), Modifier.fillMaxWidth())
                }
                SettingButton("All settings", { host.openSettings(SettingsRoute()) }, primary = true, modifier = Modifier.padding(top = Gap))
            }
        }
    }
}

private val Gap = 10.dp
private val TileHeight = 74.dp
private val TileWell = 42.dp
private const val CARD_RADIUS = 16
private val SliderHeight = 44.dp
private val BatteryHeight = 48.dp
/** The names on the page stop growing past this font scale. */
private const val NAME_MAX_SCALE = 1.3f

/**
 * One of the four big tiles: its icon in a round well, its name and state. The card stays white; only the well turns dark when the thing is
 * on. A tile grows taller when its state needs two lines.
 */
@Composable
private fun QuickTile(name: String, state: String, icon: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val style = LocalWiis.current
    val feedback = LocalUiFeedback.current
    val shape = RoundedCornerShape(style.spec.glass.radius.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val fontScale = LocalDensity.current.fontScale
    val nameScale = if (fontScale > NAME_MAX_SCALE) NAME_MAX_SCALE / fontScale else 1f
    Box(
        modifier
            .fillMaxHeight()
            .heightIn(min = TileHeight)
            .graphicsLayer {
                val s = if (pressed) style.spec.motion.pressScale.coerceIn(0.8f, 1f).let { 1f - (1f - it) / 2 } else 1f
                scaleX = s; scaleY = s
            }
            .glassBox(style, shape)
            .clip(shape)
            .clickable(interactionSource = interaction, indication = null) { feedback.emit(UiEvent.Select); onClick() }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(TileWell).background(if (on) style.tabActiveFill else style.glassText.copy(alpha = 0.09f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { ControlIcon(icon, 22.dp, if (on) style.tabActiveText else style.glassText) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = (15 * nameScale).sp, lineHeight = 1.3.em, color = style.glassText))
                // Capped like the name, so it never outgrows it; two lines at most, then "…" (a long network name).
                Text(state, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = (12 * nameScale).sp, lineHeight = 1.3.em, color = style.glassTextMuted))
            }
        }
    }
}

private val SliderNameRoom = 78.dp
private fun sliderName(style: WiisStyle) = rowLabel(style).copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp)

/** A slider on a card of its own: icon, name, track, number. */
@Composable
private fun SliderCard(label: String, value: Float, onChange: (Float) -> Unit, valueText: String, icon: String, nameRoom: Dp, step: Float = 0.05f) {
    val style = LocalWiis.current
    SettingSlider(
        label, value, onChange, valueText,
        // The line is drawn over the card's edge, so the card stays 44 dp.
        modifier = Modifier.glass(style, RoundedCornerShape(CARD_RADIUS.dp)),
        step = step, icon = icon, ringThumb = true, height = SliderHeight, fill = Color.Transparent, radius = CARD_RADIUS,
        labelMin = nameRoom, labelStyle = sliderName(style), valueWidth = 38.dp,
    )
}

/** A control Android hasn't allowed yet: its name, and where to allow it (under the name when they don't share a line). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AllowCard(label: String, icon: String, onClick: () -> Unit) {
    val style = LocalWiis.current
    val feedback = LocalUiFeedback.current
    val shape = RoundedCornerShape(CARD_RADIUS.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = SliderHeight)
            .glassBox(style, shape)
            .clip(shape)
            .clickable { feedback.emit(UiEvent.Select); onClick() }
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ControlIcon(icon, 20.dp, style.glassText)
        Spacer(Modifier.width(12.dp))
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            Text(label, style = rowLabel(style).copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp))
            Text(ALLOW, style = rowValue(style).copy(fontWeight = FontWeight.SemiBold))
        }
    }
}

/** The battery: its icon and percent, a bar, then charging and temperature (under the bar when they don't share its line). */
@Composable
private fun BatteryCard(percent: Int?, line: String, modifier: Modifier = Modifier) {
    val style = LocalWiis.current
    val shape = RoundedCornerShape(CARD_RADIUS.dp)
    val value = percent?.let { "$it%" } ?: "–"
    val valueStyle = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = style.glassText)
    val lineStyle = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = style.glassTextMuted)
    val fill = SettingsTree.card("thor")?.let { cardColour(it) } ?: style.accent
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.heightIn(min = BatteryHeight).glassBox(style, shape).padding(horizontal = 16.dp, vertical = 6.dp), contentAlignment = Alignment.CenterStart) {
        val beside = with(LocalDensity.current) {
            val words = measurer.measure(value, valueStyle).size.width + measurer.measure(line, lineStyle).size.width
            words + (22.dp + 14.dp * 3 + BAR_MIN).roundToPx() <= constraints.maxWidth
        }
        val bar: @Composable (Modifier) -> Unit = { m ->
            Box(m.height(10.dp).clip(RoundedCornerShape(5.dp)).background(style.glassText.copy(alpha = 0.12f))) {
                Box(Modifier.fillMaxWidth(((percent ?: 0) / 100f).coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(fill))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            BatteryIcon(22.dp, style.glassText, percent)
            BasicText(value, style = valueStyle, maxLines = 1)
            if (beside) {
                bar(Modifier.weight(1f))
                BasicText(line, style = lineStyle, maxLines = 1)
            } else {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    bar(Modifier.fillMaxWidth())
                    BasicText(line, style = lineStyle)
                }
            }
        }
    }
}

/** The shortest the battery's bar gets beside its line. */
private val BAR_MIN = 60.dp

/**
 * The Quick page over the artDock layout (its dock's quick-settings button): a title, a close
 * button, then the page itself.
 */
@Composable
fun QuickSheet(onClose: () -> Unit, modifier: Modifier = Modifier) {
    val style = LocalWiis.current
    val feedback = LocalUiFeedback.current
    Column(modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Quick settings",
                style = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = style.text),
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            Box(
                Modifier
                    .size(44.dp)
                    .glassBox(style, CircleShape)
                    .clip(CircleShape)
                    .clickable { feedback.emit(UiEvent.Back); onClose() }
                    .semantics { contentDescription = "Close" },
                contentAlignment = Alignment.Center,
            ) { ControlIcon("close", 20.dp, style.glassText) }
        }
        QuickPage(visible = true, modifier = Modifier.weight(1f))
    }
}
