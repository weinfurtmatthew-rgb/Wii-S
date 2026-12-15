package app.wiis.launcher.settings.quick

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.designsystem.BatteryIcon
import app.wiis.designsystem.LocalUiFeedback
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.UiEvent
import app.wiis.designsystem.glassBox
import app.wiis.launcher.settings.SettingsCommand
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.sound.menuSoundsPlay
import app.wiis.launcher.settings.controls.ControlIcon
import app.wiis.launcher.settings.controls.LocalTouchScreen
import app.wiis.launcher.settings.controls.SettingButton
import app.wiis.launcher.settings.controls.SettingChoiceRow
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

    CompositionLocalProvider(LocalTouchScreen provides true) {
        Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth().height(TileHeight), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val wifiHidden = !access.nearby && wifi.connection?.ssid == null && QuickValues.wifiOn(wifi)
                QuickTile(
                    "Wi-Fi", if (wifiHidden) ALLOW else QuickValues.wifi(wifi), "wifi",
                    on = QuickValues.wifiOn(wifi) && !wifiHidden,
                    locked = wifiHidden,
                    onClick = { host.openSettings(if (wifiHidden) WIFI else WIFI_NETWORKS) },
                    modifier = Modifier.weight(1f),
                )
                QuickTile(
                    "Bluetooth", if (!access.nearby && bluetooth.on) ALLOW else QuickValues.bluetooth(bluetooth), "bluetooth",
                    on = bluetooth.on && access.nearby,
                    locked = !access.nearby && bluetooth.on,
                    onClick = { host.openSettings(if (!access.nearby) BLUETOOTH else BLUETOOTH_DEVICES) },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(Modifier.fillMaxWidth().height(TileHeight), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // Apps can't switch airplane mode: Android's Internet panel opens on the top screen.
                QuickTile(
                    "Airplane mode", if (wifi.airplane) "On" else "Off", "airplane",
                    on = wifi.airplane,
                    handsOff = true,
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
                SettingSlider("Brightness", screen.brightness, { controls.setBrightness(it) }, QuickValues.percent(screen.brightness), icon = "display")
            } else {
                SettingChoiceRow("Brightness", ALLOW, { host.openSettings(SCREEN) }, icon = "display")
            }
            val volume = QuickValues.volume(sound)
            SettingSlider("Volume", volume, { controls.setVolume((it * sound.max).roundToInt()) }, QuickValues.percent(volume), step = 1f / sound.max.coerceAtLeast(1), icon = "sound")
            Row(Modifier.fillMaxWidth().height(56.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                BatteryCard(power.percent, QuickValues.batteryLine(power), Modifier.weight(1f).fillMaxHeight())
                SettingButton("All settings", { host.openSettings(SettingsRoute()) }, primary = true, modifier = Modifier.width(170.dp))
            }
        }
    }
}

private val TileHeight = 84.dp

/**
 * One of the four big tiles: its icon in a round well, its name and state. Lit (the active tab's
 * fill) when the thing is on, like a phone's quick settings.
 */
@Composable
private fun QuickTile(
    name: String,
    state: String,
    icon: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    handsOff: Boolean = false,
    /** Android hasn't allowed Wii-S this yet: the tile looks off and carries a small lock. */
    locked: Boolean = false,
) {
    val style = LocalWiis.current
    val feedback = LocalUiFeedback.current
    val shape = RoundedCornerShape(style.spec.glass.radius.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val fg = if (on) style.tabActiveText else style.glassText
    val muted = if (on) style.tabActiveText.copy(alpha = 0.72f) else style.glassTextMuted
    Box(
        modifier
            .fillMaxHeight()
            .graphicsLayer {
                val s = if (pressed) style.spec.motion.pressScale.coerceIn(0.8f, 1f).let { 1f - (1f - it) / 2 } else 1f
                scaleX = s; scaleY = s
            }
            .then(if (on) Modifier.clip(shape).background(style.tabActiveFill) else Modifier.glassBox(style, shape).clip(shape))
            .clickable(interactionSource = interaction, indication = null) { feedback.emit(UiEvent.Select); onClick() }
            .padding(horizontal = 14.dp),
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).background(fg.copy(alpha = if (on) 0.16f else 0.07f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { ControlIcon(icon, 22.dp, fg) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = fg), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(state, style = TextStyle(fontFamily = style.fonts.body, fontSize = 13.sp, color = muted), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (locked) ControlIcon("lock", 15.dp, muted, Modifier.align(Alignment.TopEnd).padding(top = 12.dp))
        else if (handsOff) ControlIcon("handsOff", 13.dp, muted, Modifier.align(Alignment.TopEnd).padding(top = 12.dp))
    }
}

/** The battery: its icon and percent, a bar, then charging and temperature. */
@Composable
private fun BatteryCard(percent: Int?, line: String, modifier: Modifier = Modifier) {
    val style = LocalWiis.current
    val shape = RoundedCornerShape(style.spec.glass.radius.dp)
    Row(modifier.glassBox(style, shape).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        BatteryIcon(24.dp, style.glassText, percent)
        Spacer(Modifier.width(10.dp))
        Text(
            percent?.let { "$it%" } ?: "–",
            style = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = style.glassText),
            maxLines = 1,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(style.glassText.copy(alpha = 0.12f))) {
                Box(
                    Modifier
                        .fillMaxWidth(((percent ?: 0) / 100f).coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(style.accent),
                )
            }
            Text(line, style = TextStyle(fontFamily = style.fonts.body, fontSize = 12.sp, color = style.glassTextMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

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
