package app.wiis.launcher.settings

import app.wiis.system.controls.AndroidScreen

/**
 * Where Settings is, shared by both screens through SharedState.settings (null there: closed).
 * The top screen moves it with the controller and the bottom screen's Back with touch; each
 * screen draws whatever it says, so they always show the same place.
 *
 *  - [card] null: the landing page with the three cards; [row] is the highlighted card.
 *  - [card] set, [page] null: that card's rows on the left, [row]'s detail on the right.
 *  - [page] set: a page opened from [row] (Wi-Fi → "networks", Bluetooth → "devices"…); [item]
 *    is what's highlighted there.
 *  - [popup] set: a popup over any of these.
 *
 * [by] says which screen moved last: when the bottom screen moves it, the top screen moves its
 * focus to match (and not the other way round, so they don't chase each other).
 */
data class SettingsRoute(
    val card: String? = null,
    val row: String? = null,
    val page: String? = null,
    val item: String? = null,
    val popup: SettingsPopup? = null,
    val by: SettingsScreenSide = SettingsScreenSide.Top,
) {
    /** One step back: popup → page → card → landing (with the card highlighted) → closed (null). */
    fun back(): SettingsRoute? = when {
        popup != null -> copy(popup = null)
        page != null -> copy(page = null, item = null)
        card != null -> SettingsRoute(card = null, row = card, by = by)
        else -> null
    }

    companion object {
        /** The settings ids used before 0.7.0 ("theme", "ra"…), so old callers land on the right row. */
        fun forOldPage(page: String?): SettingsRoute = when (page) {
            null -> SettingsRoute()
            "theme" -> SettingsRoute("wiis", "theme")
            "sounds" -> SettingsRoute("wiis", "sounds")
            "art" -> SettingsRoute("wiis", "art")
            "widgets" -> SettingsRoute("wiis", "widgets")
            "ra" -> SettingsRoute("help", "ra")
            "report" -> SettingsRoute("help", "report")
            else -> SettingsTree.rowById(page)?.let { (card, row) -> SettingsRoute(card.id, row.id) } ?: SettingsRoute()
        }
    }
}

enum class SettingsScreenSide { Top, Bottom }

/** A popup over Settings. [id] names what it's for (a row id, or "<row>.<what>"). */
sealed interface SettingsPopup {
    val id: String

    /** Pick one of [options]; [selected] is the current one. */
    data class Choice(override val id: String, val selected: String?) : SettingsPopup

    /** "Are you sure?" for something that can't be undone; Cancel is highlighted first. */
    data class Confirm(override val id: String) : SettingsPopup

    /** Typing: the text itself is in SharedState.text, so the bottom screen's keyboard can type it. */
    data class Text(override val id: String) : SettingsPopup

    /** A few facts and the buttons for them (a box art source). */
    data class Info(override val id: String) : SettingsPopup
}

/**
 * A text field being typed into (a Wi-Fi password, an API key, a name). Both screens show it;
 * the bottom screen's keyboard and the top screen's Android keyboard both change [text].
 */
data class TextEntry(
    val id: String,
    val label: String,
    val text: String = "",
    val masked: Boolean = false,
    /** What the keyboard's done key says: "Join", "Save"… */
    val action: String = "Done",
    /** Set when Done is pressed on either screen; the owner reads it and clears the entry. */
    val done: Boolean = false,
)

/** The longest text either keyboard takes (UTF-16 units, as String.length). */
const val TEXT_ENTRY_MAX = 200

/** The first [max] characters at most, never keeping half of a character that takes two (an emoji). */
fun String.takeWhole(max: Int): String = if (length <= max) this else take(if (max > 0 && this[max - 1].isHighSurrogate()) max - 1 else max)

/** A password or a key: it starts hidden, and both screens offer a Show switch. */
val TextEntry.secret: Boolean get() = id.contains("password") || id.endsWith(".key")

/**
 * Something only the top screen can do (it hosts the Activity): Android's screens and panels,
 * permission questions, file pickers. The bottom screen sends these through SharedState.
 */
sealed interface SettingsCommand {
    data class OpenAndroid(val screen: AndroidScreen) : SettingsCommand
    /** Android's "Save this network?" sheet for a network the bottom screen picked. */
    data class JoinWifi(val ssid: String, val password: String?) : SettingsCommand
    data object TurnOnBluetooth : SettingsCommand
    data object AskNearby : SettingsCommand
    /** A folder picker: "art", "widgets" or "roms". */
    data class PickFolder(val what: String) : SettingsCommand
    /** A file picker: "theme", or "sound:<event>" for a menu sound. */
    data class PickFile(val what: String) : SettingsCommand
    /** Android's Location screen (Wi-Fi networks are listed only while Location is on). */
    data object OpenLocation : SettingsCommand
    /** A web page in the browser (where to get an API key). */
    data class OpenUrl(val url: String) : SettingsCommand
    /** Android's share sheet with [text] (the report). */
    data class Share(val text: String) : SettingsCommand
}

data class SettingsCard(
    val id: String,
    val title: String,
    /** The card's line drawing (core/designsystem Illustrations). */
    val art: String,
    /** The card's own colour: "card:" and the id of one of the theme's system colours, kept 3:1 readable on the glass (docs/DESIGN.md › Settings feel). */
    val colour: String,
    val rows: List<SettingsRow>,
)

data class SettingsRow(
    val id: String,
    val title: String,
    /** A line icon id (TILE_ICON_PATHS). */
    val icon: String,
    /** True when its main button opens an Android (or AYN) screen rather than doing it in Wii-S. */
    val handsOff: Boolean = false,
)

/** Every card and row, in order. Each row's detail and value are drawn by the settings UI. */
object SettingsTree {
    val cards: List<SettingsCard> = listOf(
        SettingsCard(
            "thor", "My Thor", art = "thor", colour = "card:recent",
            rows = listOf(
                SettingsRow("wifi", "Wi-Fi", "wifi"),
                SettingsRow("bluetooth", "Bluetooth", "bluetooth"),
                SettingsRow("controllers", "Controllers", "gamepad"),
                SettingsRow("screen", "Screen", "display"),
                SettingsRow("sound", "Sound", "sound"),
                SettingsRow("battery", "Battery", "battery"),
                SettingsRow("storage", "Storage", "storage"),
                SettingsRow("time", "Date & time", "clock", handsOff = true),
            ),
        ),
        SettingsCard(
            "wiis", "Wii-S", art = "wiis", colour = "card:snes",
            rows = listOf(
                SettingsRow("theme", "Theme", "palette"),
                SettingsRow("clock", "Clock, hints & motion", "clock"),
                SettingsRow("sounds", "Menu sounds", "music"),
                SettingsRow("art", "Box art", "image"),
                SettingsRow("widgets", "Widgets", "widget"),
                SettingsRow("games", "Games folder", "folder"),
                SettingsRow("bottom", "Bottom screen", "screens"),
                SettingsRow("homeapp", "Home app", "home"),
            ),
        ),
        SettingsCard(
            "help", "Accounts & help", art = "help", colour = "card:nes",
            rows = listOf(
                SettingsRow("ra", "RetroAchievements", "trophy"),
                SettingsRow("report", "Report a problem", "report"),
                SettingsRow("about", "About", "info"),
                SettingsRow("android", "Android settings", "settings", handsOff = true),
            ),
        ),
    )

    fun card(id: String?): SettingsCard? = cards.firstOrNull { it.id == id }

    fun rowById(id: String?): Pair<SettingsCard, SettingsRow>? =
        cards.firstNotNullOfOrNull { c -> c.rows.firstOrNull { it.id == id }?.let { c to it } }
}
