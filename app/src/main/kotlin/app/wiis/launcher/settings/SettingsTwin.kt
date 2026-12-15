package app.wiis.launcher.settings

import app.wiis.launcher.settings.controls.rememberSystemControls
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wiis.designsystem.Illustration
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.TileIcon
import app.wiis.designsystem.WiisTile
import app.wiis.designsystem.glassBox
import app.wiis.launcher.graph
import app.wiis.launcher.settings.controls.LocalTouchScreen
import app.wiis.launcher.settings.rows.RowDetail
import app.wiis.launcher.settings.rows.bottomFade
import app.wiis.launcher.settings.rows.SettingsPage
import app.wiis.launcher.settings.rows.muted
import app.wiis.launcher.settings.rows.rememberChoice
import app.wiis.launcher.settings.rows.rememberConfirm
import app.wiis.launcher.settings.rows.strong

/**
 * The bottom screen while Settings is open on top: the same place, for touch. Every tap that moves
 * updates SharedState.settings with by = Bottom (the top screen's focus follows); anything that
 * needs an Activity is sent to the top screen as a SettingsCommand.
 */
@Composable
fun SettingsTwin(route: SettingsRoute) {
    val graph = LocalContext.current.graph
    val controls = rememberSystemControls()
    val host = remember(controls) { SettingsHost(graph, controls, SettingsScreenSide.Bottom, graph.shared::sendSettingsCommand) }
    CompositionLocalProvider(LocalSettingsHost provides host, LocalTouchScreen provides true) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
                TwinHeader(route)
                Spacer(Modifier.height(10.dp))
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        route.page != null -> SettingsPage(route.page, Modifier.fillMaxSize())
                        route.card != null -> TwinCard(route)
                        else -> TwinLanding()
                    }
                }
            }
            when (val p = route.popup) {
                is SettingsPopup.Choice -> TwinChoice(p.id)
                is SettingsPopup.Confirm -> TwinConfirm(p.id)
                // Typing: CompanionScreen shows the keyboard while SharedState.text is set.
                is SettingsPopup.Text, null -> Unit
            }
        }
    }
}

/** A tap target with a light press, for the twin's own buttons and rows. */
@Composable
private fun Tap(onClick: () -> Unit, modifier: Modifier = Modifier, fill: Color = Color.Transparent, shape: RoundedCornerShape = RoundedCornerShape(14.dp), content: @Composable () -> Unit) {
    WiisTile(onClick = onClick, shape = shape, fill = fill, fillFocused = fill, ring = false, grow = false, elevated = false, modifier = modifier) {
        Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.CenterStart) { content() }
    }
}

@Composable
private fun TwinHeader(route: SettingsRoute) {
    val style = LocalWiis.current
    val host = LocalSettingsHost.current
    val (crumb, title) = breadcrumb(route)
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Tap(
            onClick = {
                if (route.popup is SettingsPopup.Text) host.graph.shared.setText(null)
                val back = route.back()
                if (back == null) host.graph.shared.closeSettings() else host.move { back }
            },
            modifier = Modifier.height(48.dp),
            fill = style.glassFill,
            shape = RoundedCornerShape(24.dp),
        ) {
            Text("‹ Back", style = strong(14).copy(color = style.glassText), modifier = Modifier.padding(horizontal = 14.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(crumb, style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 13.sp, color = style.textMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(title, style = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 24.sp, color = style.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Tap(
            onClick = { host.graph.shared.closeSettings() },
            modifier = Modifier.height(48.dp),
            fill = style.tabActiveFill,
            shape = RoundedCornerShape(24.dp),
        ) {
            Text("Done", style = strong(14).copy(color = style.tabActiveText), modifier = Modifier.padding(horizontal = 18.dp))
        }
    }
}

@Composable
private fun TwinLanding() {
    val style = LocalWiis.current
    val host = LocalSettingsHost.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingsTree.cards.forEach { card ->
            Tap(
                onClick = { host.move { SettingsRoute(card = card.id, row = host.session.lastRow[card.id] ?: card.rows.first().id) } },
                modifier = Modifier.fillMaxWidth().height(110.dp),
                fill = style.glassFill,
                shape = RoundedCornerShape(22.dp),
            ) {
                Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Illustration(card.art, Modifier.size(120.dp, 86.dp), style.glassText, style.accent)
                    Spacer(Modifier.width(16.dp))
                    BoxWithConstraints(Modifier.weight(1f)) {
                        val textWidth = maxWidth
                        Column {
                            Text(card.title, style = strong(18), maxLines = 1)
                            Text(wholeItems(card.rows.map { it.title }, muted(13), textWidth), style = muted(13), maxLines = 2)
                        }
                    }
                    Text("›", style = strong(22).copy(color = style.glassTextMuted))
                }
            }
        }
    }
}

@Composable
private fun TwinCard(route: SettingsRoute) {
    val style = LocalWiis.current
    val host = LocalSettingsHost.current
    val card = SettingsTree.card(route.card) ?: return
    val values = rememberSettingsValues()
    val rowId = route.row?.takeIf { id -> card.rows.any { it.id == id } } ?: card.rows.first().id
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .width(190.dp)
                .fillMaxHeight()
                .glassBox(style, RoundedCornerShape(20.dp))
                .padding(6.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            card.rows.forEach { row ->
                val on = row.id == rowId
                val fg = if (on) style.tabActiveText else style.glassText
                Tap(
                    onClick = { host.move { it.copy(row = row.id) } },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    fill = if (on) style.tabActiveFill else Color.Transparent,
                ) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        TileIcon(row.icon, 18.dp, fg)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(row.title, style = strong(14).copy(color = fg), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            rowValue(row.id, values)?.let {
                                Text(it, style = muted(11).copy(color = if (on) fg.copy(alpha = 0.75f) else style.glassTextMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        RowDetail(rowId, Modifier.weight(1f).fillMaxHeight())
    }
}

/** Under the twin's header (10 + 48 + 10 dp): a sheet never covers it. */
private val SheetTop = 68.dp

/**
 * A sheet over the twin: the screen dimmed, a glass panel in the middle of what is below the
 * header, as tall as its content up to that room; a tap outside closes it. The panel's [list]
 * part scrolls when the panel is capped.
 */
@Composable
private fun Sheet(content: @Composable ColumnScope.() -> Unit) {
    val style = LocalWiis.current
    val host = LocalSettingsHost.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (style.glassIsDark) 0.55f else 0.4f))
            .clickable(remember { MutableInteractionSource() }, indication = null) { host.closePopup() },
    ) {
        Box(Modifier.fillMaxSize().padding(top = SheetTop, bottom = 10.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .widthIn(max = 440.dp)
                    .padding(horizontal = 16.dp)
                    .glassBox(style, RoundedCornerShape(24.dp))
                    .clickable(remember { MutableInteractionSource() }, indication = null) { }
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { content() }
        }
    }
}

@Composable
private fun TwinChoice(id: String) {
    val style = LocalWiis.current
    val host = LocalSettingsHost.current
    val choice = rememberChoice(id) ?: return
    Sheet {
        Text(choice.title, style = strong(17))
        val scroll = rememberScrollState()
        Column(Modifier.weight(1f, fill = false).bottomFade(scroll).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            choice.options.forEach { o ->
                val on = o.id == choice.current
                Tap(
                    onClick = { choice.pick(o.id); host.closePopup() },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    fill = if (on) style.glassText.copy(alpha = 0.1f) else Color.Transparent,
                ) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(o.title, style = strong(15))
                            if (o.line.isNotEmpty()) Text(o.line, style = muted(12), maxLines = 1)
                        }
                        if (on) Text("✓", style = strong(16))
                    }
                }
            }
        }
    }
}

@Composable
private fun TwinConfirm(id: String) {
    val style = LocalWiis.current
    val host = LocalSettingsHost.current
    val confirm = rememberConfirm(id) ?: return
    Sheet {
        Text(confirm.title, style = strong(17))
        if (confirm.line.isNotEmpty()) Text(confirm.line, style = muted(13))
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tap({ host.closePopup() }, Modifier.weight(1f).height(52.dp), fill = style.glassText.copy(alpha = 0.08f), shape = RoundedCornerShape(26.dp)) {
                Text("Cancel", style = strong(14), modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            Tap({ host.closePopup(); confirm.run() }, Modifier.weight(1.4f).height(52.dp), fill = style.tabActiveFill, shape = RoundedCornerShape(26.dp)) {
                Text(
                    if (confirm.handsOff) "${confirm.action} ↗" else confirm.action,
                    style = strong(14).copy(color = style.tabActiveText),
                    maxLines = 2,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                )
            }
        }
    }
}
