@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package app.wiis.launcher.screenshots

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import app.wiis.launcher.home.DockPickerDialog
import app.wiis.launcher.home.DockPicker
import androidx.compose.runtime.Composable
import org.junit.Assert.assertTrue
import app.wiis.emulator.EmulatorChoice
import app.wiis.launcher.home.EmulatorOption
import app.wiis.launcher.home.EmulatorPicker
import app.wiis.launcher.home.EmulatorPickerDialog
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.semantics.getOrNull
import app.wiis.launcher.settings.SettingsRoute
import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Process
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisFonts
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.mix
import app.wiis.emulator.Game
import app.wiis.emulator.ra.RaRecent
import app.wiis.launcher.home.Board
import app.wiis.launcher.home.BoardEdit
import app.wiis.launcher.home.BoardTile
import app.wiis.launcher.home.BoardUi
import app.wiis.launcher.home.CollectionEntry
import app.wiis.launcher.home.RecentUnlocks
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HeroFocus
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeModel
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.HomeView
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.Section
import app.wiis.launcher.home.SystemEntry
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import app.wiis.system.DeviceStatus
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Renders the Draft 3 top screen at the Thor's size (833 × 468 dp) with the workbench's sample
 * library and stand-in covers, so the result can be laid next to the workbench mockup.
 *
 *   ./gradlew :app:testDebugUnitTest -Pscreenshots -PwiisFonts=<folder with Fredoka-700.ttf, Nunito-400.ttf…>
 *
 * Images land in app/build/screenshots/.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi", application = Application::class)
class HeroScreenshots {
    @get:Rule val compose = createComposeRule()

    private val spec = ThemeSpec()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun homeHero() = shoot("top-1-home-hero", home(focus = HomeViewModel.KEY_HERO))

    @Test fun homeSystem() = shoot("top-2-home-system", home(focus = HomeViewModel.sysKey("nds")))

    @Test fun homePinned() = shoot("top-3-home-pinned", home(focus = HomeViewModel.pinKey(game("gc", "Coral Drift"))))

    @Test fun homeNav() = shoot("top-4-home-nav", home(focus = HomeViewModel.navKey(Section.Apps)))

    @Test fun systemView() {
        val games = HomeModel.gamesFor("nds", library)
        shoot("top-5-system-nds", home(focus = HomeViewModel.gridKey(games.first())).copy(view = HomeView.InSystem("nds"), viewGames = games))
    }

    @Test fun apps() = shoot("top-6-apps", home(focus = null).copy(section = Section.Apps))

    @Test fun homeHeroDark() = shoot("top-7-home-hero-dark", home(focus = HomeViewModel.KEY_HERO), dark = true)

    @Test fun homeSystemDark() = shoot("top-8-home-system-dark", home(focus = HomeViewModel.sysKey("nds")), dark = true)

    /** Nothing pinned yet: the bottom row is one card that says how to pin. */
    @Test fun homeNoPins() = shoot("top-9-home-no-pins", home(focus = HomeViewModel.KEY_HERO, pinned = emptyList()))

    /** The systems grid moved down to its third row: rows 2 and 3, nothing of row 1 above them. */
    @Test fun homeThirdRow() = shoot("top-10-home-third-row", home(focus = HomeViewModel.sysKey("ps2")))

    /** The last pinned game: the row scrolls whole tiles, the first ones leave completely. */
    @Test fun homeLastPin() = shoot("top-11-home-last-pin", home(focus = HomeViewModel.pinKey(game("ps2", "Kite Festival"))))

    /** Many apps: only rows that fit completely, nothing cut off above the dock. */
    @Test fun appsMany() = shoot(
        "top-12-apps-many",
        home(focus = null).copy(section = Section.Apps, apps = (1..22).map { app(appColors.keys.elementAt(it % appColors.size) + " $it") }),
    )

    // ---- Collections and the Select menu (0.6.0) -------------------------------------------------

    private val sampleCollections: List<CollectionEntry> by lazy {
        fun pick(vararg titles: String) = titles.map { t -> library.first { it.title == t } }
        listOf(
            CollectionEntry("c:1", "Favourites", pick("Star Courier", "Coral Drift", "Night Market", "Pixel Quest"), suggested = false),
            CollectionEntry("s:k:tiny", "Tiny", pick("Tiny Kingdom", "Tiny Tactics"), suggested = false),
            CollectionEntry("s:t:paper", "Paper", pick("Paper Pilots", "Paper Planets"), suggested = true),
            CollectionEntry("s:t:sky", "Sky", pick("Sky Garden", "Sky Mail"), suggested = true),
            CollectionEntry("s:t:lantern", "Island and Lantern", pick("Lumen Island", "Lantern Keep", "Hover Cup"), suggested = true),
        )
    }

    private fun collectionsHome(focus: String?) = home(focus = focus).copy(section = Section.Collections, collections = sampleCollections)

    @Test fun collections() = shoot("top-16-collections", collectionsHome(HomeViewModel.colKey("c:1")))

    @Test fun collectionsSuggested() = shoot("top-17-collections-suggested", collectionsHome(HomeViewModel.colKey("s:t:paper")))

    @Test fun collectionsEmpty() = shoot("top-18-collections-empty", home(focus = null).copy(section = Section.Collections))

    @Test fun collectionView() {
        val c = sampleCollections.first()
        shoot("top-19-collection-open", collectionsHome(HomeViewModel.gridKey(c.games.first())).copy(view = HomeView.InCollection(c.id), viewGames = c.games))
    }

    /** Select on a game, on a collection, then Add to collection from the game's menu. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun selectMenus() {
        val live = Live(home(focus = HomeViewModel.KEY_HERO).copy(collections = sampleCollections))
        render({ live.state }, live)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonSelect) }
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "top-20-menu-game.png").path)
        // Down to Add to collection, A.
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        settle()
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "top-21-add-to-collection.png").path)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonB) }
        settle()
        check(where(live) == "Star Courier @ 28,78") { "focus after closing: ${where(live)}" }
        live.selectSection(Section.Collections)
        live.state = live.state.copy(heroFocus = HeroFocus(HomeViewModel.colKey("s:t:paper"), 77L))
        settle()
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonSelect) }
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "top-22-menu-collection.png").path)
    }

    /** Start: the settings popup over Home (its pages come from the app; the test shows the frame). */
    @Test fun settingsPopup() = shoot("top-23-settings-frame", home(focus = HomeViewModel.KEY_HERO).copy(settings = SettingsRoute()))

    /** X on the Jump back in card, then X on that game in the row: pinned, then unpinned. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun pinWithX() {
        var state by mutableStateOf(home(focus = HomeViewModel.KEY_HERO, pinned = emptyList()))
        val actions = object : HeroActions by NoActions {
            override fun togglePin(game: Game, fromRow: Boolean) {
                val pinned = if (state.pinned.any { it.uri == game.uri }) state.pinned.filter { it.uri != game.uri } else listOf(game) + state.pinned
                state = state.copy(pinned = pinned, heroFocus = if (fromRow) HeroFocus(HomeViewModel.KEY_HERO, 9L) else state.heroFocus)
            }
            override fun focusApplied() { state = state.copy(heroFocus = null) }
        }
        render({ state }, actions)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonX) }
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "top-13-pinned-with-x.png").path)
        check(state.pinned.map { it.title } == listOf("Star Courier")) { "pinned: ${state.pinned.map { it.title }}" }
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "top-14-pin-focused.png").path)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonX) }
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "top-15-unpinned.png").path)
        check(state.pinned.isEmpty()) { "still pinned: ${state.pinned.map { it.title }}" }
    }

    // ---- The page below Home (0.6.1) ---------------------------------------------------------------

    /** The sample page: every kind of tile, six by three, full. */
    private val sampleBoard: BoardUi by lazy {
        var id = 1
        fun t(kind: String, ref: String = "", size: String = Board.sizesFor(kind).first()) = BoardTile(id++, kind, ref, size)
        val tiles = listOf(
            t(Board.CLOCK), t(Board.LAST_PLAYED, size = "2x2"), t(Board.WEEK),
            t(Board.RANDOM), t(Board.SHORTCUT, "wifi"), t(Board.ACHIEVEMENTS, size = "2x1"),
            t(Board.COLLECTION, "c:1"), t(Board.GAME, game("gc", "Coral Drift").uri), t(Board.APP, app("Music").key), t(Board.APP, app("Camera").key), t(Board.SHORTCUT, "bluetooth"),
        )
        BoardUi(
            tiles = Board.normalize(tiles, 6, 3),
            games = mapOf(game("gc", "Coral Drift").uri to library.first { it.title == "Coral Drift" }),
            random = library.first { it.title == "Lumen Island" },
            week = listOf(45L, 0L, 80L, 20L, 130L, 0L, 0L).map { it * 60_000L },
            today = 4,
            achievements = RecentUnlocks.Ready(
                listOf(
                    RaRecent(1, "First Flight", "", 5, "1", 1, "Paper Pilots", "Nintendo 64", "2026-11-20 18:04:11", false),
                    RaRecent(2, "Night Owl", "", 10, "2", 2, "Night Market", "PlayStation 2", "2026-11-19 22:40:00", true),
                    RaRecent(3, "Green Thumb", "", 25, "3", 3, "Garden Days", "Nintendo DS", "2026-11-18 09:12:00", false),
                ),
            ),
        )
    }

    private fun boardKey(kind: String, ref: String = "") = HomeViewModel.boardKey(sampleBoard.tiles.first { it.kind == kind && (ref.isEmpty() || it.ref == ref) }.id)

    private fun withBoard(focus: String?) = home(focus = focus).copy(collections = sampleCollections, board = sampleBoard, games = library.sortedBy { it.title })

    @Test fun boardPage() = shoot("top-24-board", withBoard(boardKey(Board.CLOCK)))

    /**
     * With no art at all (the covers above are stand-ins that paint their own band and title): the app's own
     * cards, where the Jump back in card draws no title under its caption and no tile has a band at its top.
     */
    @Test fun newLookNoArtHome() = shoot("newlook-noart-home", home(focus = HomeViewModel.KEY_HERO).also { ratios.clear() })

    @Test fun newLookNoArtBoard() = shoot("newlook-noart-board", withBoard(boardKey(Board.CLOCK)).also { ratios.clear() })

    /** The clock's date at both sizes in German at the largest text: the short form if the long one doesn't fit, never cut. */
    @Test fun clockDateNeverCutInGermanAtLargestText() {
        org.robolectric.RuntimeEnvironment.setQualifiers("+de-rDE")
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        val before = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.GERMANY)
        try {
            val tiles = Board.normalize(listOf(BoardTile(1, Board.CLOCK, "", "2x1"), BoardTile(2, Board.CLOCK, "", "2x2")), 6, 3)
            shoot("top-24b-clock-de-13x", withBoard(HomeViewModel.boardKey(1)).copy(board = sampleBoard.copy(tiles = tiles)))
            val now = System.currentTimeMillis()
            val short = app.wiis.launcher.ui.regionalDate("EEEMMMd", now)
            val long = app.wiis.launcher.ui.regionalDate("EEEEMMMMd", now)
            var seen = 0
            for (text in listOf(short, long)) {
                compose.onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().forEach { node ->
                    val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(layout)
                    val l = layout.first()
                    check(l.getLineRight(0) <= l.size.width + 1 && !l.didOverflowHeight) { "'$text' is cut: ${l.getLineRight(0)} in ${l.size}" }
                    val bottom = node.boundsInRoot.bottom - node.positionInRoot.y
                    check(bottom >= node.size.height - 1) { "'$text' is clipped by its tile" }
                    seen++
                }
            }
            check(seen == 2) { "expected two dates, saw $seen" }
        } finally {
            org.robolectric.RuntimeEnvironment.setFontScale(1f)
            java.util.Locale.setDefault(before)
        }
    }

    @Test fun boardPageDark() = shoot("top-25-board-dark", withBoard(boardKey(Board.WEEK)), dark = true)

    @Test fun boardEmpty() = shoot("top-26-board-empty", withBoard("board:empty").copy(board = BoardUi()))

    /** Down from the pinned row: Home slides up and the page below slides in; Up slides it back. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun boardSlide() {
        val live = Live(withBoard(HomeViewModel.pinKey(game("gc", "Coral Drift"))))
        render({ live.state }, live)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        for ((i, at) in listOf(60L, 140L, 240L).withIndex()) {
            compose.mainClock.advanceTimeBy(if (i == 0) at else at - listOf(60L, 140L, 240L)[i - 1])
            compose.waitForIdle()
            compose.onRoot().captureRoboImage(File(outDir, "board-slide-${i + 1}.png").path)
        }
        settle()
        val down = where(live)
        compose.onRoot().captureRoboImage(File(outDir, "board-slide-4.png").path)
        val up = walk(live, Key.DirectionUp, 1)
        settle()
        println("NAV board slide: down $down | up ${up.joinToString()}")
        check(down.startsWith("tile:")) { "Down from the pinned row: $down" }
        check(up.first().startsWith("Coral Drift")) { "Up from the page below: $up" }
    }

    /** Around the page: across its rows, down to the dock, up from the dock, and B back to Home. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun boardNavigation() {
        val live = Live(withBoard(boardKey(Board.CLOCK)))
        render({ live.state }, live)
        val right = walk(live, Key.DirectionRight, 3)
        val down = walk(live, Key.DirectionDown, 3)
        val up = walk(live, Key.DirectionUp, 1)
        val left = walk(live, Key.DirectionLeft, 5)
        val upTop = walk(live, Key.DirectionUp, 3)
        println("NAV board: right ${right.joinToString(" | ")} || down ${down.joinToString(" | ")} || up from the dock ${up.joinToString()} || left ${left.joinToString(" | ")} || up ${upTop.joinToString(" | ")}")
        check(right.map { it.substringBefore(" @") } == listOf("tile:lastPlayed", "tile:week", "tile:week")) { "right: $right" }
        check(down[0].startsWith("tile:achievements") && down[2].startsWith("dock")) { "down: $down" }
        check(up.first().startsWith("tile:")) { "up from the dock: $up" }
        check(upTop.last().startsWith("Lumen Island") || upTop.any { !it.startsWith("tile:") }) { "up to Home: $upTop" }
        // B from the page below: back to Home where focus was.
        live.state = live.state.copy(heroFocus = HeroFocus(boardKey(Board.CLOCK), 50L))
        settle()
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonB) }
        settle()
        println("NAV board B: ${where(live)}")
        check(!where(live).startsWith("tile:")) { "B below Home: ${where(live)}" }
    }

    /** Hold Down from Jump back in: the pinned row, the page below row by row, then the dock. */
    @Test fun boardHoldDown() {
        val live = Live(withBoard(HomeViewModel.KEY_HERO))
        render({ live.state }, live)
        val trail = walk(live, Key.DirectionDown, 10)
        println("NAV board hold down: " + trail.joinToString(" | "))
        check(trail[0].startsWith("Tiny Kingdom") && trail[1].startsWith("tile:")) { "down: $trail" }
        check(trail.takeLast(3).all { it.startsWith("dock") }) { "held down: $trail" }
    }

    /**
     * Hold A on Random game: it lifts and the D-pad carries it (Wi-Fi makes room), Y makes it
     * wider, A puts it down; the page stays in arranging, with its outlines; B is done.
     */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun boardHoldToArrange() {
        val live = Live(withBoard(boardKey(Board.RANDOM)))
        render({ live.state }, live)
        compose.onNode(isFocused()).performKeyInput { keyDown(Key.ButtonA) }
        compose.mainClock.advanceTimeBy(spec.motion.holdMs + 100L)
        compose.waitForIdle()
        compose.onNode(isFocused()).performKeyInput { keyUp(Key.ButtonA) }
        settle()
        check(live.state.board.edit?.carrying != null) { "hold A: ${live.state.board.edit}" }
        compose.onRoot().captureRoboImage(File(outDir, "top-27-board-carry.png").path)
        walk(live, Key.DirectionRight, 1)
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "top-28-board-carry-moved.png").path)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonY) }
        settle()
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        settle()
        val placed = Board.layout(live.state.board.tiles, 6, 3).first { it.tile.kind == Board.RANDOM }
        println("ARRANGE random now at ${placed.col},${placed.row} ${placed.w}x${placed.h}; edit ${live.state.board.edit}")
        check(live.state.board.edit == BoardEdit(sticky = true)) { "after A: ${live.state.board.edit}" }
        check(Board.fits(live.state.board.tiles, 6, 3)) { "a tile fell off the page" }
        compose.onRoot().captureRoboImage(File(outDir, "top-29-board-arranging.png").path)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonB) }
        settle()
        check(live.state.board.edit == null) { "B: ${live.state.board.edit}" }
    }

    /** Select on a tile: its menu (Move, Size, Remove, Add a tile here…), then the Add picker and its widgets. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun boardMenus() {
        val live = Live(withBoard(boardKey(Board.APP, app("Music").key)))
        render({ live.state }, live)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonSelect) }
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "top-30-board-menu.png").path)
        // Open, Move, Size, Remove, Add a tile here…
        walk(live, Key.DirectionDown, 4)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "top-31-board-add.png").path)
        walk(live, Key.DirectionDown, 3)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "top-32-board-add-widgets.png").path)
    }

    /** Arranging after removing a tile: its cell shows "+", which adds a tile there. */
    @Test fun boardPlus() {
        val gone = sampleBoard.tiles.first { it.kind == Board.SHORTCUT && it.ref == "bluetooth" }
        val tiles = Board.remove(app.wiis.launcher.home.BoardFile(sampleBoard.tiles), gone.id, 6, 3).tiles
        shoot("top-33-board-plus", withBoard(HomeViewModel.cellKey(5, 2)).copy(board = sampleBoard.copy(tiles = tiles, edit = BoardEdit(sticky = true))))
    }

    // ---- Widgets on the page below Home (0.6.2) ------------------------------------------------------

    /** The sample page with an HTML widget (2×2) and an Android widget (2×1) in place of Last played and This week. */
    private val widgetBoard: BoardUi by lazy {
        val tiles = sampleBoard.tiles.map { t ->
            when (t.kind) {
                Board.LAST_PLAYED -> t.copy(kind = Board.HTML, ref = "Night Sky/index.html")
                Board.WEEK -> t.copy(kind = Board.ANDROID, ref = "17")
                else -> t
            }
        }
        sampleBoard.copy(tiles = tiles, widgetLabels = mapOf("17" to "Weather"))
    }

    @Test fun boardWidgets() = shoot("top-34-board-widgets", withBoard(boardKey(Board.CLOCK)).copy(board = widgetBoard))

    /** A on the HTML widget: it opens full screen; B closes it and focus is back on its tile. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun htmlWidgetFullScreen() {
        val html = widgetBoard.tiles.first { it.kind == Board.HTML }
        val live = Live(withBoard(HomeViewModel.boardKey(html.id)).copy(board = widgetBoard))
        render({ live.state }, live)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "top-35-html-full-screen.png").path)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonB) }
        settle()
        check(where(live).startsWith("tile:html")) { "after B: ${where(live)}" }
    }

    /** Add: HTML widgets before a folder is chosen, and the installed Android widgets. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun addWidgets() {
        val choices = listOf(
            app.wiis.launcher.home.AndroidWidgetChoice(ComponentName("sample.weather", "sample.Weather"), "Weather", "Sky Forecast", 180, 80),
            app.wiis.launcher.home.AndroidWidgetChoice(ComponentName("sample.music", "sample.Player"), "Now playing", "Music", 180, 80),
            app.wiis.launcher.home.AndroidWidgetChoice(ComponentName("sample.notes", "sample.Note"), "Sticky note", "Notes", 110, 110),
        )
        val live = Live(withBoard(boardKey(Board.APP, app("Music").key)).copy(androidWidgets = choices))
        render({ live.state }, live)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonSelect) }
        settle()
        walk(live, Key.DirectionDown, 4)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "top-36-add-categories.png").path)
        walk(live, Key.DirectionDown, 4)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "top-37-add-html-no-folder.png").path)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonB) }
        settle()
        walk(live, Key.DirectionDown, 1)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "top-38-add-android.png").path)
    }

    // ---- Navigation audit: the controller paths, as fast as a held button repeats ---------------

    /** The home screen driven like the view model drives it, with a trail of what took focus. */
    private inner class Live(initial: HomeUiState) : HeroActions by NoActions {
        var state by mutableStateOf(initial)
        var last = ""
        private var token = 100L
        override fun selectSection(section: Section) {
            state = state.copy(section = section, view = HomeView.Home, viewGames = emptyList(), heroFocus = if (section == Section.Games) HeroFocus(HomeViewModel.KEY_HERO, token++) else null)
        }
        override fun cycleSection(delta: Int) { val o = Section.entries; selectSection(o[(o.indexOf(state.section) + delta).mod(o.size)]) }
        override fun openSystem(id: String) {
            val list = HomeModel.gamesFor(id, library)
            state = state.copy(view = HomeView.InSystem(id), viewGames = list, heroFocus = list.firstOrNull()?.let { HeroFocus(HomeViewModel.gridKey(it), token++) })
        }
        override fun closeView(): Boolean {
            val v = state.view as? HomeView.InSystem ?: return false
            state = state.copy(view = HomeView.Home, viewGames = emptyList(), heroFocus = HeroFocus(HomeViewModel.sysKey(v.systemId), token++))
            return true
        }
        override fun openSettings(page: String?) { state = state.copy(settings = SettingsRoute.forOldPage(page)) }
        override fun closeSettings() { state = state.copy(settings = null) }
        override fun focusGame(game: Game) { last = game.title }
        override fun focusSystem(entry: SystemEntry) { last = entry.name }
        override fun focusApp(app: AppEntry) { last = app.label }
        override fun focusApplied() { state = state.copy(heroFocus = null) }
        override fun focusBoardTile(tile: BoardTile) { last = "tile:" + tile.kind }
        override fun boardPickUp(id: Int, sticky: Boolean) {
            state = state.copy(board = state.board.copy(edit = BoardEdit(sticky || state.board.edit?.sticky == true, id)))
        }
        override fun boardStep(dx: Int, dy: Int): Boolean {
            val b = state.board
            val id = b.edit?.carrying ?: return false
            val next = Board.step(b.tiles, id, dx, dy, b.cols, b.rows) ?: return false
            state = state.copy(board = b.copy(tiles = next))
            return true
        }
        override fun boardDrop() {
            val e = state.board.edit ?: return
            state = state.copy(board = state.board.copy(edit = if (e.sticky) e.copy(carrying = null) else null))
        }
        override fun boardEndEdit() { state = state.copy(board = state.board.copy(edit = null)) }
        override fun boardResize(id: Int): Boolean {
            val b = state.board
            val next = Board.resize(b.tiles, id, b.cols, b.rows)
            state = state.copy(board = b.copy(tiles = next))
            return next != b.tiles
        }
    }

    /** "title @ x,y" of the focused element, in dp. */
    private fun where(live: Live): String {
        val nodes = compose.onAllNodes(isFocused()).fetchSemanticsNodes()
        if (nodes.isEmpty()) return "nothing"
        val b = nodes.first().boundsInRoot
        val d = compose.density.density
        val y = (b.top / d).roundToInt()
        val label = if (y > 390) "dock" else live.last
        return "$label @ ${(b.left / d).roundToInt()},$y"
    }

    /** [times] presses of [key], [gapMs] apart (a held button repeats about every 50 ms). */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    private fun walk(live: Live, key: Key, times: Int, gapMs: Long = 50): List<String> = List(times) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.mainClock.advanceTimeBy(gapMs)
        compose.waitForIdle()
        where(live)
    }

    /**
     * Hold Down from Jump back in: the first pinned game, the page below (here empty: its one
     * card), then the dock, and it stays there (0.5.4 bounced along the row).
     */
    @Test fun navHoldDown() {
        val live = Live(home(focus = HomeViewModel.KEY_HERO))
        render({ live.state }, live)
        val trail = walk(live, Key.DirectionDown, 16)
        println("NAV hold down from the card: " + trail.joinToString(" | "))
        check(trail.first().startsWith("Tiny Kingdom")) { "card down: ${trail.first()}" }
        check(trail.drop(2).all { it.startsWith("dock") }) { "held down: $trail" }
        compose.onRoot().captureRoboImage(File(outDir, "nav-1-hold-down.png").path)
    }

    /** Up from the right end of the pinned row goes to what is above it, not to the far-left column. */
    @Test fun navUpFromRowEnd() {
        val live = Live(home(focus = HomeViewModel.sysKey("ps2")))
        render({ live.state }, live)
        println("NAV start: " + where(live))
        val down = walk(live, Key.DirectionDown, 1)
        val right = walk(live, Key.DirectionRight, 9)
        val up = walk(live, Key.DirectionUp, 4)
        println("NAV row end: down ${down.joinToString()} | right ${right.joinToString(" | ")} | up ${up.joinToString(" | ")}")
        check(up.first().startsWith("Nintendo DS")) { "up from the row's end: ${up.first()}" }
    }

    /** Hold Up from the dock: the pinned row, then the card or a system above it, then it stays. */
    @Test fun navHoldUpFromDock() {
        val live = Live(home(focus = HomeViewModel.navKey(Section.Collections)))
        render({ live.state }, live)
        val trail = walk(live, Key.DirectionUp, 10)
        println("NAV hold up from the dock: " + trail.joinToString(" | "))
        check(!trail.last().startsWith("dock") && trail.takeLast(4).toSet().size == 1) { "held up: $trail" }
    }

    /** Inside All games: two rows; holding Down and Up keeps the column, then the dock. */
    @Test fun navAllGames() {
        val live = Live(home(focus = HomeViewModel.KEY_HERO))
        render({ live.state }, live)
        live.openSystem(HomeModel.ALL)
        settle()
        walk(live, Key.DirectionRight, 2)
        val down = walk(live, Key.DirectionDown, 8)
        val up = walk(live, Key.DirectionUp, 8)
        println("NAV all games: down ${down.joinToString(" | ")} || up ${up.joinToString(" | ")}")
        val column = { t: String -> t.substringAfter("@ ").substringBefore(",") }
        val inGrid = (down + up).filter { !it.startsWith("dock") }
        check(inGrid.map(column).toSet().size == 1) { "column changed: $inGrid" }
        compose.onRoot().captureRoboImage(File(outDir, "nav-2-all-games.png").path)
    }

    /** Everything else on Home and Apps, printed for review (NAV lines in the test log). */
    @Test fun navAudit() {
        val live = Live(home(focus = HomeViewModel.KEY_HERO))
        render({ live.state }, live)
        fun log(name: String, key: Key, times: Int, gap: Long = 50) = println("NAV $name: " + walk(live, key, times, gap).joinToString(" | "))
        log("card right", Key.DirectionRight, 5)
        log("grid down", Key.DirectionDown, 4)
        log("up from below", Key.DirectionUp, 5)
        log("left to the card", Key.DirectionLeft, 4)
        log("down to the row", Key.DirectionDown, 1)
        log("row right", Key.DirectionRight, 10)
        log("row left", Key.DirectionLeft, 10)
        log("to the dock", Key.DirectionDown, 2)
        log("dock right", Key.DirectionRight, 10)
        log("dock up", Key.DirectionUp, 4)
        log("back down", Key.DirectionDown, 4)
        log("dock left", Key.DirectionLeft, 10)
        log("dock up from the left", Key.DirectionUp, 4)
        live.selectSection(Section.Apps)
        settle()
        println("NAV opened apps: " + where(live))
        log("apps down", Key.DirectionDown, 4)
        log("apps up", Key.DirectionUp, 4)
        log("apps right", Key.DirectionRight, 6)
        log("apps down again", Key.DirectionDown, 3)
        log("apps up from the dock", Key.DirectionUp, 3)
    }

    // ---- Round 2: six covers across, the empty collections card, the empty page ------------------

    private fun tiles(minSide: Float, maxSide: Float): List<androidx.compose.ui.geometry.Rect> {
        val d = compose.density.density
        return compose.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes()
            .map { androidx.compose.ui.geometry.Rect(it.boundsInRoot.left / d, it.boundsInRoot.top / d, it.boundsInRoot.right / d, it.boundsInRoot.bottom / d) }
            .filter { it.width in minSide..maxSide && kotlin.math.abs(it.width - it.height) < 2 && it.top > 40 }
    }

    /** All games at [screen]: six across, [rows] whole rows. */
    private fun allGames(screen: String, rows: Int, name: String? = null) {
        org.robolectric.RuntimeEnvironment.setQualifiers(screen)
        val games = HomeModel.gamesFor(HomeModel.ALL, library)
        val state = home(focus = null).copy(view = HomeView.InSystem(HomeModel.ALL), viewGames = games)
        render({ state }, NoActions)
        val found = tiles(60f, 140f).filter { it.bottom < compose.onRoot().fetchSemanticsNode().size.height / compose.density.density - 60 }
        val columns = found.map { it.left.roundToInt() }.distinct().sorted()
        check(columns.size == 6) { "columns at $screen: $columns" }
        check(found.map { it.top.roundToInt() }.distinct().size == rows) { "rows at $screen: ${found.map { it.top.roundToInt() }.distinct()}" }
        name?.let { compose.onRoot().captureRoboImage(File(outDir, "$it.png").path) }
    }

    @Test fun sixAcrossOnTheThor() {
        allGames("w833dp-h468dp-land-xhdpi", 2, "r2-grid-833")
        val found = tiles(60f, 140f).filter { it.bottom < 400 }
        check(found.minOf { it.left }.roundToInt() == 28) { "first cover at ${found.minOf { it.left }}" }
        check(kotlin.math.abs(found.maxOf { it.right } - (833 - 28)) <= 1.5f) { "last cover ends at ${found.maxOf { it.right }}" }
    }
    @Test fun sixAcrossAt731() = allGames("w731dp-h411dp-land-xhdpi", 2)
    @Test fun sixAcrossAt960() = allGames("w960dp-h540dp-land-xhdpi", 2)
    @Test fun sixAcrossAt686() = allGames("w686dp-h386dp-land-xhdpi", 2)
    @Test fun sixAcrossAt641() = allGames("w641dp-h360dp-land-xhdpi", 1, "r2-grid-641")

    @Test fun collectionsAreFourAcross() {
        render({ collectionsHome(HomeViewModel.colKey("c:1")) }, NoActions)
        val d = compose.density.density
        val cards = compose.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes()
            .map { it.boundsInRoot.width / d to it.boundsInRoot.height / d }
        val whole = cards.count { kotlin.math.abs(it.first - 180) <= 1 && kotlin.math.abs(it.second - 136) <= 1 }
        check(whole >= 3) { "cards: $cards" }
        compose.onRoot().captureRoboImage(File(outDir, "r2-collections-833.png").path)
    }

    private fun emptyCollections(focus: Boolean = true, games: Boolean = true) =
        home(focus = if (focus) HomeViewModel.KEY_NO_COLLECTIONS else null).copy(section = Section.Collections, games = if (games) library else emptyList())

    /** The pill's words are drawn whole, inside the card, with the card's text above them and not over them. */
    private fun checkEmptyCard(name: String, dark: Boolean = false) {
        render({ emptyCollections() }, NoActions, dark)
        compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
        val pill = compose.onNode(androidx.compose.ui.test.hasText("See all games"), useUnmergedTree = true).fetchSemanticsNode()
        val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        pill.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(layout)
        check(layout.first().let { it.lineCount == 1 && it.getLineRight(0) <= it.size.width + 1 && !it.didOverflowHeight }) { "$name: the pill's words are cut" }
        check(pill.boundsInRoot.height >= layout.first().size.height - 1) { "$name: the pill's words are clipped" }
        val card = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
        check(pill.boundsInRoot.bottom <= card.bottom && pill.boundsInRoot.right <= card.right) { "$name: pill ${pill.boundsInRoot} outside $card" }
        compose.onAllNodes(androidx.compose.ui.test.hasText("Make your first collection"), useUnmergedTree = true).fetchSemanticsNodes().forEach {
            check(it.boundsInRoot.bottom <= pill.boundsInRoot.top + 1) { "$name: the title runs into the pill" }
        }
    }

    @Test fun emptyCollectionsCard() = checkEmptyCard("r2-empty-collections")
    @Test fun emptyCollectionsCardDark() = checkEmptyCard("r2-empty-collections-dark", dark = true)
    @Test fun emptyCollectionsCardAt13x() { org.robolectric.RuntimeEnvironment.setFontScale(1.3f); try { checkEmptyCard("r2-empty-collections-13x") } finally { org.robolectric.RuntimeEnvironment.setFontScale(1f) } }
    @Test fun emptyCollectionsCardAt641() { org.robolectric.RuntimeEnvironment.setQualifiers("w641dp-h360dp-land-xhdpi"); checkEmptyCard("r2-empty-collections-641") }

    /** A opens All games where B comes back to; Select opens Settings; X and Y do nothing. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun emptyCollectionsKeys() {
        val calls = ArrayList<String>()
        val actions = object : HeroActions by NoActions {
            override fun openSystemFrom(id: String, back: String) { calls += "open $id $back" }
            override fun openSettings(page: String?) { calls += "settings" }
            override fun togglePin(game: Game, fromRow: Boolean) { calls += "pin" }
            override fun openPicker(game: Game) { calls += "picker" }
        }
        var state by mutableStateOf(emptyCollections())
        render({ state }, actions)
        for (key in listOf(Key.ButtonX, Key.ButtonY, Key.ButtonA, Key.ButtonSelect)) {
            compose.onNode(isFocused()).performKeyInput { pressKey(key) }
            settle()
        }
        check(calls == listOf("open ${HomeModel.ALL} ${HomeViewModel.KEY_NO_COLLECTIONS}", "settings")) { "$calls" }
    }

    /** X pins a game in All games opened from Collections too. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun xPinsInAllGamesFromCollections() {
        val calls = ArrayList<String>()
        val actions = object : HeroActions by NoActions { override fun togglePin(game: Game, fromRow: Boolean) { calls += game.title } }
        val games = HomeModel.gamesFor(HomeModel.ALL, library)
        val state = home(focus = HomeViewModel.gridKey(games.first())).copy(section = Section.Collections, view = HomeView.InSystem(HomeModel.ALL, HomeViewModel.KEY_NO_COLLECTIONS), viewGames = games)
        render({ state }, actions)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonX) }
        settle()
        check(calls == listOf(games.first().title)) { "$calls" }
    }

    @Test fun noGamesNoPill() {
        render({ emptyCollections(focus = false, games = false) }, NoActions)
        check(compose.onAllNodes(androidx.compose.ui.test.hasText("See all games")).fetchSemanticsNodes().isEmpty())
        compose.onRoot().captureRoboImage(File(outDir, "r2-empty-collections-no-games.png").path)
    }

    private fun emptyBoard(name: String, dark: Boolean = false) {
        render({ withBoard("board:empty").copy(board = BoardUi()) }, NoActions, dark)
        compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
        val title = compose.onNode(androidx.compose.ui.test.hasText("Add a tile"), useUnmergedTree = true).fetchSemanticsNode()
        val sub = compose.onNode(androidx.compose.ui.test.hasText("Game, app or widget"), useUnmergedTree = true).fetchSemanticsNode()
        val card = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
        check(title.boundsInRoot.bottom <= sub.boundsInRoot.top + 1 && sub.boundsInRoot.bottom <= card.bottom) { "$name: ${title.boundsInRoot} ${sub.boundsInRoot} in $card" }
        check(sub.boundsInRoot.height >= sub.size.height - 1) { "$name: the label is clipped" }
    }

    @Test fun emptyBoardCard() = emptyBoard("r2-board-empty")
    @Test fun emptyBoardCardDark() = emptyBoard("r2-board-empty-dark", dark = true)
    @Test fun emptyBoardCardAt13x() { org.robolectric.RuntimeEnvironment.setFontScale(1.3f); try { emptyBoard("r2-board-empty-13x") } finally { org.robolectric.RuntimeEnvironment.setFontScale(1f) } }

    /** Add a tile: the kinds in order, none with "…". */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun addATileOrder() {
        val live = Live(withBoard("board:empty").copy(board = BoardUi()))
        render({ live.state }, live)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        settle()
        val names = listOf("Games", "Apps", "Collections", "Widgets", "Your own widgets", "Android widgets", "Shortcuts")
        val tops = names.map { n ->
            val found = compose.onAllNodes(androidx.compose.ui.test.hasText(n)).fetchSemanticsNodes().filter { it.boundsInRoot.width > 0 }
            check(found.isNotEmpty()) { "no line '$n'" }
            found.maxOf { it.boundsInRoot.top }
        }
        check(tops == tops.sorted()) { "order: ${names.zip(tops)}" }
        check(compose.onNode(isFocused()).fetchSemanticsNode().config.toString().contains("Games")) { "focus starts on Games" }
        compose.onRoot().captureRoboImage(File(outDir, "r2-add-a-tile.png").path)
    }

    // ---- Sample data (design/workbench.html: LIB, RECENT, APPS, DOCK) ------------------------

    private val lib = listOf(
        "n64" to listOf("Tiny Kingdom" to 1.42f, "Rally Rush 64" to 1.42f, "Moon Base" to 1.42f, "Paper Pilots" to null),
        "gba" to listOf("Pixel Quest" to 1f, "Sky Garden" to 1f, "Rail Rider" to null),
        "nds" to listOf("Star Courier" to 1.1f, "Puzzle Parade" to 1.1f, "Garden Days" to 1.1f, "Pocket Atlas" to null, "Sky Mail" to 1.1f, "Tiny Tactics" to 1.1f),
        "n3ds" to listOf("Lumen Island" to 1.1f, "Paper Planets" to 1.1f),
        "gc" to listOf("Coral Drift" to 0.71f, "Lantern Keep" to 0.71f, "Hover Cup" to 0.71f),
        "ps2" to listOf("Night Market" to 0.71f, "Iron Tide" to 0.71f, "Echo Run" to null, "Kite Festival" to 0.71f),
    )
    private val recentOrder = listOf("nds" to 0, "n64" to 0, "gc" to 0, "ps2" to 0, "gba" to 0, "n3ds" to 0, "nds" to 2, "gc" to 1, "ps2" to 3)
    private val names = mapOf(
        "n64" to "Nintendo 64", "gba" to "Game Boy Advance", "nds" to "Nintendo DS",
        "n3ds" to "Nintendo 3DS", "gc" to "GameCube", "ps2" to "PlayStation 2",
    )
    private val ratios = mutableMapOf<String, Float?>()
    private val library: List<Game> = lib.flatMap { (sys, games) ->
        games.map { (title, ratio) -> game(sys, title).also { ratios[it.uri] = ratio } }
    }

    private fun game(sys: String, title: String) = Game("sample:$sys/$title", "sample", title, title, "$title.rom", sys, 1)

    private val appColors = mapOf(
        "Browser" to 0xFF3FB4E8, "Video" to 0xFFE5484D, "Store" to 0xFF3DBA74, "Music" to 0xFF9A6BFF, "Files" to 0xFFF2A33A,
        "Settings" to 0xFF6F7DFF, "Camera" to 0xFF5BBF7A, "Clock" to 0xFFF07E4B, "Gallery" to 0xFF45C2B1,
    )

    private fun app(label: String) = AppEntry(label, ComponentName("sample.${label.lowercase()}", "sample.Main"), Process.myUserHandle())

    /** [pinned]: the bottom row; by default the workbench's recent games after the first. */
    private fun home(focus: String?, pinned: List<Game>? = null): HomeUiState {
        val played = recentOrder.mapIndexed { i, (sys, n) -> lib.first { it.first == sys }.second[n].first to (1_000L - i) }.toMap()
        val (hero, recent) = HomeModel.heroAndRecent(library, { played[it.title] ?: 0L }, spec.layout.recentCount, spec.layout.showRecent)
        val systems = HomeModel.systems(library, names, emptyMap(), spec.layout.systemOrder)
        return HomeUiState(
            section = Section.Games,
            library = LibraryStatus.Ready,
            apps = listOf("Settings", "Files", "Browser", "Music", "Camera", "Store", "Clock", "Gallery").map(::app),
            hero = hero,
            heroPlayedMillis = (3 * 60 + 12) * 60_000L,
            pinned = pinned ?: recent,
            systems = systems,
            allPreview = HomeModel.allTilePreview(hero, recent, systems),
            heroFocus = focus?.let { HeroFocus(it, 1L) },
            dock = listOf("Browser", "Video", "Store", "Music", "Files").map(::app),
        )
    }

    // ---- Rendering --------------------------------------------------------------------------

    /** R1 on Home: frames of the pill gliding to Apps while the labels fold and unfold. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun dockGlide() {
        var state by mutableStateOf(home(focus = HomeViewModel.KEY_HERO))
        val actions = object : HeroActions by NoActions {
            override fun cycleSection(delta: Int) {
                val order = Section.entries
                state = state.copy(section = order[(order.indexOf(state.section) + delta + order.size) % order.size], heroFocus = null)
            }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                WiisTheme(spec = spec, fonts = fonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalImageSource provides images) {
                        HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { _, _ -> }
                    }
                }
            }
        }
        repeat(30) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(15) }
        compose.onRoot().captureRoboImage(File(outDir, "dock-0.png").path)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonR1) }
        var t = 0L
        for (at in listOf(16L, 50L, 100L, 150L, 200L, 300L, 500L)) {
            compose.mainClock.advanceTimeBy(at - t); t = at
            compose.waitForIdle()
            compose.onRoot().captureRoboImage(File(outDir, "dock-$at.png").path)
        }
    }

    // ---- Tester, polish round 1: every console's drawing on a Home tile (check 1) ----------------

    private fun allConsoles(dark: Boolean, tag: String) {
        val ids = spec.systemColors.keys.toList() - "recent"
        val entries = ids.map { SystemEntry(it, names[it] ?: it, 3) }
        val games = ids.map { game(it, "Sample $it") }
        val live = Live(home(focus = HomeViewModel.sysKey(ids.first())).copy(systems = entries))
        render({ live.state }, live, dark)
        compose.onRoot().captureRoboImage(File(outDir, "polish-home-consoles-$tag-0.png").path)
        // Walk down the grid a page at a time, so that all eighteen are drawn in one of the frames.
        for ((n, id) in listOf(ids[8], ids[14], ids.last()).withIndex()) {
            live.state = live.state.copy(heroFocus = HeroFocus(HomeViewModel.sysKey(id), 500L + n))
            settle()
            compose.onRoot().captureRoboImage(File(outDir, "polish-home-consoles-$tag-${n + 1}.png").path)
        }
    }

    @Test fun polishAllConsolesLight() = allConsoles(false, "light")
    @Test fun polishAllConsolesDark() = allConsoles(true, "dark")

    // ---- The new look: Home at large text, and with the hints off ------------------------------------

    private fun newLook(name: String, dark: Boolean, fontScale: Float = 1f, look: ThemeSpec = spec) {
        org.robolectric.RuntimeEnvironment.setFontScale(fontScale)
        try {
            render({ home(focus = HomeViewModel.sysKey("nds")) }, NoActions, dark, look = look)
            compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
        } finally { org.robolectric.RuntimeEnvironment.setFontScale(1f) }
    }

    @Test fun newLookHomeAt13x() = newLook("newlook-home-13x", false, 1.3f)
    @Test fun newLookHomeDarkAt13x() = newLook("newlook-home-13x-dark", true, 1.3f)

    @Test fun newLookHintsOffHasNoPill() {
        newLook("newlook-home-nohints", false, look = spec.copy(hints = spec.hints.copy(show = false)))
        compose.onAllNodes(androidx.compose.ui.test.hasText("Open"), useUnmergedTree = true).assertCountEquals(0)
    }

    // ---- Breaker, the new look -----------------------------------------------------------------------

    /** A theme for a dark background (light text on it) with white glass, as the drafts before Draft 4 were. */
    private val lightTextTheme = ThemeSpec.parse(
        """{"schema":3,"name":"Mine",
        "colors":{"backgroundStyle":"solid","background":"#15141E","text":"#FFFFFF","textMuted":"#D9D4E6","hintBadge":"#1E1B27","hintBadgeText":"#FFFFFF"},
        "glass":{"fill":"#FFFFFF","opacity":0.82,"text":"#1E1B27","textMuted":"#5E5870"}}""",
    )

    /** The hint words now sit on the glass pill; they must still be readable there (they were, on the background). */
    @Test fun breakerImportedThemeHintsAreReadableInTheirPill() {
        render({ home(focus = HomeViewModel.sysKey("nds")) }, NoActions, look = lightTextTheme)
        compose.onRoot().captureRoboImage(File(outDir, "breaker-lighttext-home.png").path)
        val node = compose.onAllNodes(androidx.compose.ui.test.hasText("Open"), useUnmergedTree = true)[0]
        val file = File(outDir, "breaker-lighttext-hint.png")
        node.captureRoboImage(file.path)
        val bmp = android.graphics.BitmapFactory.decodeFile(file.path)
        var lo = 1.0
        var hi = 0.0
        for (x in 0 until bmp.width) for (y in 0 until bmp.height) {
            val l = android.graphics.Color.luminance(bmp.getPixel(x, y)).toDouble()
            lo = min(lo, l); hi = max(hi, l)
        }
        val ratio = (hi + 0.05) / (lo + 0.05)
        check(ratio >= 4.5) { "the hint 'Open' is ${"%.2f".format(ratio)}:1 against its own pill" }
    }

    /** Plan check 6: a focused console tile's shadow on flat white must fade out, not stop at a line. */
    @Test fun breakerSystemTileShadowIsNotCutByTheGrid() {
        val flat = spec.copy(colors = spec.colors.copy(backgroundStyle = "solid", background = "#FFFFFF"))
        render({ home(focus = HomeViewModel.sysKey("nds")) }, NoActions, look = flat)
        val file = File(outDir, "breaker-clip-home.png")
        compose.onRoot().captureRoboImage(file.path)
        val bmp = android.graphics.BitmapFactory.decodeFile(file.path)
        // Under the middle of the focused tile (bottom row, third column), from past its ring to just above the pinned row.
        val x = 1458
        val column = (586..608).map { y -> y to android.graphics.Color.red(bmp.getPixel(x, y)) }
        println("SHADOW column at x=$x: $column")
        val step = column.zipWithNext().maxBy { (a, b) -> abs(b.second - a.second) }
        check(abs(step.second.second - step.first.second) <= 4) { "the shadow stops at y=${step.second.first}: ${step.first.second} -> ${step.second.second}" }
    }

    /** Plan check 8: mid-way through a section change the cards keep their shadows. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun breakerShadowsThroughASectionChange() {
        val live = Live(collectionsHome(null).copy(section = Section.Games, heroFocus = HeroFocus(HomeViewModel.KEY_HERO, 1L)))
        render({ live.state }, live)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonR1) }
        var t = 0L
        for (at in listOf(16L, 48L, 96L, 144L, 200L, 260L, 320L, 400L)) {
            compose.mainClock.advanceTimeBy(at - t); t = at
            compose.waitForIdle()
            compose.onRoot().captureRoboImage(File(outDir, "breaker-section-$at.png").path)
        }
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "breaker-section-end.png").path)
        // How much darker the screen is just left of the second row's first card than 12 dp further out.
        fun shadowAt(name: String, cardLeft: Int): Int {
            val bmp = android.graphics.BitmapFactory.decodeFile(File(outDir, name).path)
            return android.graphics.Color.red(bmp.getPixel(cardLeft - 24, 580)) - android.graphics.Color.red(bmp.getPixel(cardLeft - 2, 580))
        }
        val rest = shadowAt("breaker-section-end.png", 56)
        // 96 ms in, the page is still 38 dp to the right of where it lands, so the card's edge is at x = 132.
        val moving = shadowAt("breaker-section-96.png", 132)
        check(rest >= 10) { "no shadow at rest to compare with: $rest" }
        check(moving >= rest / 3) { "the card's side shadow is $rest levels at rest and $moving while the page fades in" }
    }

    /** Breaker 2: the grid's longer clip must not let a scrolling row of consoles run into the pinned row. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun breakerScrollingConsolesStayOutOfThePinnedRow() {
        val live = Live(home(focus = HomeViewModel.sysKey("nds")))
        render({ live.state }, live)
        fun frame(name: String): android.graphics.Bitmap {
            val file = File(outDir, "$name.png")
            compose.onRoot().captureRoboImage(file.path)
            return android.graphics.BitmapFactory.decodeFile(file.path)
        }
        val rest = frame("breaker2-scroll-rest")
        // Points in the gaps between pinned tiles, under each console column, 14 dp into the pinned row.
        val points = listOf(950 to 640, 1178 to 640, 1406 to 640)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        var worst = 0
        var at = ""
        var t = 0
        for (ms in listOf(16, 32, 48, 64, 80, 96, 128, 160, 200)) {
            compose.mainClock.advanceTimeBy((ms - t).toLong()); t = ms
            compose.waitForIdle()
            val now = frame("breaker2-scroll-$ms")
            for ((x, y) in points) {
                val a = rest.getPixel(x, y)
                val b = now.getPixel(x, y)
                val d = maxOf(
                    abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)),
                    abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)),
                    abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b)),
                )
                if (d > worst) { worst = d; at = "$ms ms at $x,$y: #%06X was #%06X".format(b and 0xFFFFFF, a and 0xFFFFFF) }
            }
        }
        check(worst <= 40) { "a console tile is drawn in the pinned row while the grid scrolls ($at)" }
    }

    /** Breaker 2: while a page fades in, a solid console drawing stays solid: its fill and line must not add up into a frame. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun breakerSolidDrawingsStaySolidWhileFading() {
        val live = Live(home(focus = null).copy(section = Section.Apps))
        render({ live.state }, live)
        live.selectSection(Section.Games)
        // How much the colour varies inside the first book of All games, on a row through its middle.
        fun unevenness(name: String): Int {
            val file = File(outDir, "$name.png")
            compose.onRoot().captureRoboImage(file.path)
            val bmp = android.graphics.BitmapFactory.decodeFile(file.path)
            fun red(x: Int) = android.graphics.Color.red(bmp.getPixel(x, 250))
            val from = if (name.endsWith("rest")) 830 else 640
            val tile = red(from)
            val start = (from until from + 120).first { tile - red(it) > 25 }
            val end = (start until from + 140).first { tile - red(it) <= 25 }
            // The first book only, clear of its soft edge.
            val inside = (start + 1 until start + 20).map(::red)
            println("BOOK $name x=$start..$end: $inside")
            return inside.max() - inside.min()
        }
        compose.mainClock.advanceTimeBy(64)
        compose.waitForIdle()
        val fading = unevenness("breaker2-book-fading")
        settle()
        val rest = unevenness("breaker2-book-rest")
        check(rest <= 6) { "the book is not flat at rest: $rest" }
        check(fading <= 12) { "the solid book varies by $fading levels inside while the page fades (flat at rest: $rest)" }
    }

    private fun gridScroll(): Float = compose.onNode(
        androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange),
    ).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value()

    private fun manyConsoles(): HomeUiState {
        val base = home(focus = null)
        return base.copy(systems = base.systems + (1..8).map { SystemEntry("extra$it", "Extra $it", 1) })
    }

    /** Breaker 3: one finger drag goes on scrolling after the row it started on has left the window. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun breakerTouchDragKeepsScrollingPastItsFirstRow() {
        render({ manyConsoles() }, NoActions)
        val grid = compose.onNode(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))
        val box = grid.fetchSemanticsNode().boundsInRoot
        // Down on a console of the first row, then up by far more than the grid is tall.
        val start = androidx.compose.ui.geometry.Offset(box.left + box.width / 6f, box.top + box.height * 0.2f)
        compose.onRoot().performTouchInput { down(start) }
        for (k in 1..60) {
            compose.onRoot().performTouchInput { moveTo(androidx.compose.ui.geometry.Offset(start.x, start.y - k * 10f), delayMillis = 16) }
            compose.mainClock.advanceTimeBy(16)
            compose.waitForIdle()
            if (k % 5 == 0) println("DRAG finger=${k * 10}px grid=${gridScroll()}")
        }
        compose.onRoot().performTouchInput { up() }
        settle()
        val moved = gridScroll()
        println("DRAG end grid=$moved box=$box")
        check(moved >= 450f) { "the finger moved 600 px but the consoles stopped at $moved px" }
    }

    /** Breaker 3: with the six consoles of the sample library, one drag reaches the last row and leaves it in place. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun breakerTouchDragReachesTheLastRowOfTheSampleLibrary() {
        render({ home(focus = null) }, NoActions)
        val box = compose.onNode(
            androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange),
        ).fetchSemanticsNode().boundsInRoot
        val end = compose.onNode(
            androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange),
        ).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].maxValue()
        val start = androidx.compose.ui.geometry.Offset(box.left + box.width / 6f, box.top + box.height * 0.2f)
        compose.onRoot().performTouchInput { down(start) }
        for (k in 1..60) {
            compose.onRoot().performTouchInput { moveTo(androidx.compose.ui.geometry.Offset(start.x, start.y - k * 10f), delayMillis = 16) }
            compose.mainClock.advanceTimeBy(16)
            compose.waitForIdle()
        }
        compose.onRoot().performTouchInput { up() }
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "breaker3-drag-stuck.png").path)
        check(gridScroll() == end) { "the finger moved 600 px but the consoles stopped at ${gridScroll()} of $end px, between two rows" }
    }

    private fun render(state: () -> HomeUiState, actions: HeroActions, dark: Boolean = false, motionOff: Boolean = false, look: ThemeSpec = spec, over: @Composable () -> Unit = {}) {
        val theme = look.resolve(dark)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                WiisTheme(spec = theme, fonts = fonts(), feedback = UiFeedback.None) {
                    backs = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                    CompositionLocalProvider(
                        LocalImageSource provides images,
                        // Quick settings reads the device: a made-up one here, with no app around.
                        app.wiis.launcher.settings.controls.LocalSystemControls provides app.wiis.system.controls.PreviewSystemControls(),
                        app.wiis.launcher.settings.controls.LocalSettingsHost provides app.wiis.launcher.settings.controls.PreviewSettingsHost(),
                        app.wiis.launcher.settings.LocalSettingsMotion provides if (motionOff) app.wiis.launcher.theme.MotionLevel.Off else null,
                    ) {
                        HeroHomeScreen(state(), DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { _, _ -> }
                        // What HeroHomeRoute draws over the screen.
                        over()
                    }
                }
            }
        }
        settle()
    }

    private var backs: androidx.activity.OnBackPressedDispatcher? = null

    private fun settle() = repeat(30) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(15) }

    private fun shoot(name: String, state: HomeUiState, dark: Boolean = false) {
        val theme = spec.resolve(dark)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            // Controller mode first, as on the Thor once a button has been pressed: in touch mode
            // Android doesn't let tiles take focus.
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                inputMode.requestInputMode(InputMode.Keyboard)
                ready = true
            }
            if (ready) {
                WiisTheme(spec = theme, fonts = fonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalImageSource provides images) {
                        HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), NoActions) { _, _ -> }
                    }
                }
            }
        }
        // Let focus land, springs settle and the background blur (off the main thread) finish.
        repeat(40) {
            compose.mainClock.advanceTimeBy(100)
            compose.waitForIdle()
            Thread.sleep(15)
        }
        val focused = compose.onAllNodes(isFocused()).fetchSemanticsNodes().size
        check(state.heroFocus == null || focused == 1) { "$name: expected one focused element, found $focused" }
        compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
    }

    private fun fonts(): WiisFonts {
        val dir = System.getProperty("wiis.fonts")?.let(::File)?.takeIf { it.isDirectory } ?: return WiisFonts()
        fun family(name: String): FontFamily {
            val fonts = dir.listFiles().orEmpty()
                .mapNotNull { f -> Regex("$name-(\\d+)\\.ttf").matchEntire(f.name)?.let { Font(f, FontWeight(it.groupValues[1].toInt())) } }
            return if (fonts.isEmpty()) FontFamily.Default else FontFamily(fonts)
        }
        return WiisFonts(display = family(spec.type.displayFont.replace(" ", "")), body = family(spec.type.bodyFont.replace(" ", "")))
    }

    private val images = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = ratios[game.uri]?.let { cover(game, it, sizePx) }
        override suspend fun icon(app: AppEntry): Bitmap = appIcon(app)
    }

    /** The workbench's stand-in cover (coverHtml): gradient, a sun-like disc, a band with the system, the title. */
    private fun cover(game: Game, ratio: Float, longest: Int): Bitmap {
        val w = if (ratio >= 1f) longest else (longest * ratio).roundToInt()
        val h = if (ratio >= 1f) (longest / ratio).roundToInt() else longest
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val color = spec.systemColor(game.systemId)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val dx = 0.342f * w // 160deg
        paint.shader = LinearGradient(w / 2f - dx / 2, 0f, w / 2f + dx / 2, h.toFloat(), mix(color, Color.White, 0.25f).toArgb(), mix(color, Color.Black, 0.35f).toArgb(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null
        val seed = fnv(game.title)
        val x = 20 + (seed % 60)
        val y = 20 + ((seed shr 8) % 50)
        val r = 25 + ((seed shr 16) % 30)
        val top = h * 0.13f
        paint.color = mix(color, Color(0xFFFFD24A), 0.5f).toArgb()
        c.drawCircle(w * x / 100f, top + (h - top) * y / 100f, hypot(w.toFloat(), h - top) / 1.4142f * r / 100f, paint)
        paint.color = 0x59000000
        // A square card cuts a tall picture's top: the band starts where the card does.
        val cut = (h - w).coerceAtLeast(0) / 2f
        c.drawRect(0f, cut, w.toFloat(), cut + top, paint)
        paint.color = android.graphics.Color.WHITE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = top * 0.55f
        // In the middle of the band, as in the workbench: a crop, a card's round corner and the console tab leave it whole.
        val inset = (w - h).coerceAtLeast(0) / 2f
        paint.textAlign = Paint.Align.CENTER
        c.drawText(game.systemId.uppercase(), w / 2f, cut + top * 0.72f, paint)
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = min(max(w / 9f, 22f), w / 6f)
        paint.setShadowLayer(0f, 0f, paint.textSize * 0.12f, 0x59000000)
        val words = game.title.split(" ")
        var line = ""
        val lines = mutableListOf<String>()
        for (word in words) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(next) > min(w, h) * 0.86f && line.isNotEmpty()) { lines += line; line = word } else line = next
        }
        lines += line
        lines.reversed().forEachIndexed { i, text -> c.drawText(text, inset + w * 0.07f, h - (h - w).coerceAtLeast(0) / 2f - min(w, h) * 0.12f - i * paint.textSize * 1.05f, paint) }
        return bmp
    }

    private fun appIcon(app: AppEntry): Bitmap {
        val size = 144
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = (appColors[app.label] ?: 0xFF777777).toInt()
        c.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), size * 0.3f, size * 0.3f, paint)
        paint.color = android.graphics.Color.WHITE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = size * 0.45f
        paint.textAlign = Paint.Align.CENTER
        c.drawText(app.label.take(1), size / 2f, size * 0.66f, paint)
        return bmp
    }

    private fun fnv(s: String): Int {
        var h = 2166136261L
        for (ch in s) {
            h = h xor ch.code.toLong()
            h = (h * 16777619L) and 0xFFFFFFFFL
        }
        return (h and 0x7FFFFFFF).toInt()
    }

    // ---- The 3D launch sequence: the tile it has taken over, and the locked buttons (checks 15, 16, 50) ----------

    /** While the 3D card stands in for the tile it is drawn clear (it stays composed, so focus stays on it). */
    @Test fun launchTileHidden() {
        val base = home(focus = HomeViewModel.KEY_HERO)
        shoot("launch-top-1-hero-tile-hidden", base.copy(launching = base.hero, launchAnimated = true, launchLocked = true, launchHidden = base.hero!!.stableKey))
    }

    @Test fun launchTileHiddenDark() {
        val base = home(focus = HomeViewModel.KEY_HERO)
        shoot("launch-top-2-hero-tile-hidden-dark", base.copy(launching = base.hero, launchAnimated = true, launchLocked = true, launchHidden = base.hero!!.stableKey), dark = true)
    }

    /** The tile in the row below the hero is the one hidden. */
    @Test fun launchPinnedTileHidden() {
        val base = home(focus = HomeViewModel.pinKey(game("gc", "Coral Drift")))
        val g = game("gc", "Coral Drift")
        shoot("launch-top-3-pinned-tile-hidden", base.copy(launching = g, launchAnimated = true, launchLocked = true, launchHidden = g.stableKey))
    }

    /** With the sequence on but idle, Home looks exactly as it did (the 3D layer is parked and draws nothing). */
    @Test fun launchIdleLooksTheSame() = shoot("launch-top-4-idle-hero", home(focus = HomeViewModel.KEY_HERO))
    @Test fun launchIdleLooksTheSameDark() = shoot("launch-top-5-idle-hero-dark", home(focus = HomeViewModel.KEY_HERO), dark = true)

    // ---- Tester, round 2: checks the builder's own tests did not make ------------------------------

    /** The collection cards on screen, in dp. */
    private fun collectionCards(): List<androidx.compose.ui.geometry.Rect> {
        val d = compose.density.density
        return compose.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes()
            .map { it.boundsInRoot }
            .filter { it.width / d in 100f..260f && it.height / d in 90f..160f }
            .map { androidx.compose.ui.geometry.Rect(it.left / d, it.top / d, it.right / d, it.bottom / d) }
    }

    /** Four across on the screen's edges (title and status pill), each card [cardWidth] wide; [cardHeight] checked when given. */
    private fun fourAcross(screenWidth: Float, cardWidth: Float, cardHeight: Float?) {
        render({ collectionsHome(HomeViewModel.colKey("c:1")) }, NoActions)
        val cards = collectionCards()
        check(cards.map { it.left.roundToInt() }.distinct().size == 4) { "columns: ${cards.map { it.left }}" }
        check(cards.all { kotlin.math.abs(it.width - cardWidth) <= 1f }) { "widths: ${cards.map { it.width }}" }
        cardHeight?.let { h -> check(cards.all { kotlin.math.abs(it.height - h) <= 1f }) { "heights: ${cards.map { it.height }}" } }
        check(kotlin.math.abs(cards.minOf { it.left } - 28f) <= 1f) { "first card at ${cards.minOf { it.left }}" }
        check(kotlin.math.abs(cards.maxOf { it.right } - (screenWidth - 28f)) <= 1f) { "last card ends at ${cards.maxOf { it.right }}" }
    }

    @Test fun testerCollectionsFourAcrossAt833() { fourAcross(833f, 180f, 136f); compose.onRoot().captureRoboImage(File(outDir, "r2-collections-833-check.png").path) }
    @Test fun testerCollectionsFourAcrossAt960() { org.robolectric.RuntimeEnvironment.setQualifiers("w960dp-h540dp-land-xhdpi"); fourAcross(960f, 212f, 136f) }
    @Test fun testerCollectionsFourAcrossAt641() { org.robolectric.RuntimeEnvironment.setQualifiers("w641dp-h360dp-land-xhdpi"); fourAcross(641f, 132f, null) }

    /**
     * A focused tile in the outer columns and the outer rows lies inside the grid's own bounds, so its focus room is not clipped.
     * Each step moves the focus with the controller's state, as the app does.
     */
    @Test fun testerEdgeTilesAreNotCutByTheirGrid() {
        val games = HomeModel.gamesFor(HomeModel.ALL, library)
        var state by mutableStateOf(home(focus = null).copy(view = HomeView.InSystem(HomeModel.ALL), viewGames = games))
        render({ state }, NoActions)
        val d = compose.density.density
        listOf(5, 6, 11).forEachIndexed { step, index ->
            state = state.copy(heroFocus = HeroFocus(HomeViewModel.gridKey(games[index]), 500L + step))
            settle()
            val f = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
            val grid = compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).fetchSemanticsNodes()
                .map { it.boundsInRoot }.filter { it.contains(f.center) }.minByOrNull { it.width * it.height }
            check(grid != null) { "no grid around focus $f" }
            val tol = 0.5f * d
            check(f.left >= grid.left - tol && f.right <= grid.right + tol && f.top >= grid.top - tol && f.bottom <= grid.bottom + tol) {
                "focused tile ${games[index].title} at $f is outside its grid $grid"
            }
            check(f.left >= 0f && f.right <= compose.onRoot().fetchSemanticsNode().size.width.toFloat()) { "focused tile ${games[index].title} off the screen: $f" }
            if (step == 0) compose.onRoot().captureRoboImage(File(outDir, "r2-grid-833-edge-focus.png").path)
        }
    }

    /** Down keeps the column: from column 3 of row 1 to column 3 of row 2 (tile 114 dp, gap 18, left edge 28 dp). */
    @Test fun testerDownKeepsTheColumn() {
        val games = HomeModel.gamesFor(HomeModel.ALL, library)
        var state by mutableStateOf(home(focus = null).copy(view = HomeView.InSystem(HomeModel.ALL), viewGames = games))
        render({ state }, NoActions)
        state = state.copy(heroFocus = HeroFocus(HomeViewModel.gridKey(games[2]), 600L))
        settle()
        val d = compose.density.density
        val before = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
        compose.onNode(isFocused()).performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionDown) }
        settle()
        val after = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
        check(kotlin.math.abs((after.left - before.left) / d) <= 2f) { "column moved: ${before.left / d} -> ${after.left / d}" }
        check(after.top > before.top + 100 * d) { "focus did not go down a row: ${before.top / d} -> ${after.top / d}" }
    }

    /** Every node whose text matches [re] (the test API has no regex matcher here). */
    private fun textMatching(re: Regex) = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Text), useUnmergedTree = true)
        .fetchSemanticsNodes().filter { n -> n.config[androidx.compose.ui.semantics.SemanticsProperties.Text].any { re.matches(it.text) } }

    /** Add a tile: every line has its count, except "Your own widgets" with no folder, and its icon. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun testerAddATileLinesHaveCounts() {
        val live = Live(withBoard("board:empty").copy(board = BoardUi()))
        render({ live.state }, live)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        settle()
        val d = compose.density.density
        val counts = textMatching(Regex("^\\d+$")).map { it.boundsInRoot }
        for (line in listOf("Games", "Apps", "Collections", "Widgets", "Android widgets", "Shortcuts")) {
            val label = compose.onAllNodes(androidx.compose.ui.test.hasText(line), useUnmergedTree = true).fetchSemanticsNodes()
                .map { it.boundsInRoot }.filter { it.width > 0 }.maxBy { it.top }
            val sameRow = counts.count { kotlin.math.abs((it.center.y - label.center.y) / d) < 12f && it.left > label.left }
            check(sameRow == 1) { "'$line' has $sameRow counts" }
        }
        val own = compose.onAllNodes(androidx.compose.ui.test.hasText("Your own widgets"), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.maxBy { it.top }
        check(counts.none { kotlin.math.abs((it.center.y - own.center.y) / d) < 12f && it.left > own.left }) { "'Your own widgets' shows a count with no folder" }
    }

    // ---- The nameplate: whole words, clear of the wordmark and the status pill -----------------------

    private val longTitle = "The Legend of the Long Game: A Very Extended Anniversary Collection Edition"

    private fun nameplate(fontScale: Float, name: String) {
        org.robolectric.RuntimeEnvironment.setFontScale(fontScale)
        try {
            val long = game("nds", longTitle)
            val games = listOf(long) + HomeModel.gamesFor(HomeModel.ALL, library)
            render({ home(focus = HomeViewModel.gridKey(long)).copy(view = HomeView.InSystem(HomeModel.ALL), viewGames = games) }, NoActions)
            compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
            val plate = compose.onAllNodes(androidx.compose.ui.test.hasText("…", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
                .single { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.first()?.startsWith("$longTitle, ") == true }
            val shown = plate.config[androidx.compose.ui.semantics.SemanticsProperties.Text].first().text.removeSuffix("…")
            check(longTitle.startsWith(shown) && longTitle.removePrefix(shown).first() in " :") { "cut inside a word: '$shown'" }
            val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            plate.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(layout)
            check(!layout.first().hasVisualOverflow) { "'$shown…' is cut again" }
            val d = compose.density.density
            fun box(text: String) = compose.onAllNodes(androidx.compose.ui.test.hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
            // 12 dp clear, and the pill's own 20 dp of padding inside that.
            val left = (plate.boundsInRoot.left - box("Wii-s").right) / d
            val right = (box("76%").left - plate.boundsInRoot.right) / d
            check(left >= 32f && right >= 32f) { "too close: $left dp and $right dp" }
        } finally { org.robolectric.RuntimeEnvironment.setFontScale(1f) }
    }

    @Test fun nameplateCutsALongNameAtAWord() = nameplate(1f, "r2-nameplate-long")
    @Test fun nameplateCutsALongNameAtAWordAt13x() = nameplate(1.3f, "r2-nameplate-long-13x")

    // ---- Round 2, the reviewer's findings --------------------------------------------------------

    private fun layoutOf(text: String): androidx.compose.ui.text.TextLayoutResult {
        val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onAllNodes(androidx.compose.ui.test.hasText(text), useUnmergedTree = true).fetchSemanticsNodes().first()
            .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(out)
        return out.first()
    }

    private fun textBox(text: String) = compose.onAllNodes(androidx.compose.ui.test.hasText(text), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot

    private fun atFontScale(scale: Float, block: () -> Unit) {
        org.robolectric.RuntimeEnvironment.setFontScale(scale)
        try { block() } finally { org.robolectric.RuntimeEnvironment.setFontScale(1f) }
    }

    @Test fun allGamesHeadingIsWholeAt13x() = atFontScale(1.3f) {
        val games = HomeModel.gamesFor(HomeModel.ALL, library)
        render({ home(focus = HomeViewModel.gridKey(games.first())).copy(view = HomeView.InSystem(HomeModel.ALL), viewGames = games) }, NoActions)
        compose.onRoot().captureRoboImage(File(outDir, "r2-grid-heading-13x.png").path)
        // A row too low for the words gives them less height than their line needs.
        val l = layoutOf("All games")
        check(!l.didOverflowHeight && l.size.height >= l.multiParagraph.height.toInt()) { "the heading has ${l.size.height} px for a line of ${l.multiParagraph.height}" }
        check(textBox("All games").height >= l.size.height - 1) { "the heading is clipped by its row" }
    }

    /** Motion Off: after each press the focused tile is where it stays, one frame later. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    private fun noGlide(initial: HomeUiState, keys: List<Key>) {
        val live = Live(initial)
        render({ live.state }, live, motionOff = true)
        fun centre() = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot.center
        keys.forEachIndexed { i, key ->
            compose.onNode(isFocused()).performKeyInput { pressKey(key) }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(48)
            compose.waitForIdle()
            val early = centre()
            settle()
            val late = centre()
            check((early - late).getDistance() < 1f) { "press $i ($key) glided: $early -> $late" }
        }
    }

    private val downUp = listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.DirectionUp, Key.DirectionUp)

    @Test fun motionOffSystemsGridIsInstant() = noGlide(home(focus = HomeViewModel.KEY_HERO), listOf(Key.DirectionRight, Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.DirectionUp, Key.DirectionUp))

    @Test fun motionOffPinsRowIsInstant() = noGlide(
        home(focus = HomeViewModel.pinKey(game("gc", "Coral Drift")), pinned = library.take(12)).let { it.copy(heroFocus = HeroFocus(HomeViewModel.pinKey(library.first()), 5L)) },
        List(9) { Key.DirectionRight },
    )

    @Test fun motionOffGamesGridIsInstant() {
        val games = HomeModel.gamesFor(HomeModel.ALL, library)
        noGlide(home(focus = HomeViewModel.gridKey(games.first())).copy(view = HomeView.InSystem(HomeModel.ALL), viewGames = games), downUp)
    }

    @Test fun motionOffCollectionsAreInstant() {
        val many = (0 until 20).map { sampleCollections[it % sampleCollections.size].copy(id = "c:$it", name = "Set $it") }
        noGlide(collectionsHome(HomeViewModel.colKey("c:0")).copy(collections = many), downUp)
    }

    @Test fun motionOffAppsGridIsInstant() = noGlide(
        home(focus = null).copy(section = Section.Apps, apps = (1..30).map { app(appColors.keys.elementAt(it % appColors.size) + " $it") }),
        downUp,
    )

    @Test fun collectionNamesLineUpWithAndWithoutSuggested() {
        render({ collectionsHome(HomeViewModel.colKey("c:1")) }, NoActions)
        check(textBox("Tiny").top == textBox("Paper").top) { "${textBox("Tiny").top} and ${textBox("Paper").top}" }
        check(compose.onAllNodes(androidx.compose.ui.test.hasText("Suggested"), useUnmergedTree = true).fetchSemanticsNodes().size == 3)
    }

    private val emptyBody = "On a game, press Select"

    private fun body(): androidx.compose.ui.text.TextLayoutResult {
        val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNode(androidx.compose.ui.test.hasText(emptyBody, substring = true), useUnmergedTree = true).fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(out)
        return out.first()
    }

    @Test fun emptyCollectionsLeavesNoWordAlone() {
        render({ emptyCollections() }, NoActions)
        val l = body()
        val last = l.layoutInput.text.text.substring(l.getLineStart(l.lineCount - 1)).trim()
        check(' ' in last) { "'$last' is alone on the last line" }
    }

    /** A nameplate of one [word] at [scale]: the size it is drawn at, in sp, and whether it is ellipsized. */
    private fun nameplateWord(word: String, scale: Float, name: String): Pair<Float, Boolean> {
        val long = game("nds", word)
        val games = listOf(long) + HomeModel.gamesFor(HomeModel.ALL, library)
        var found = 0f to false
        atFontScale(scale) {
            render({ home(focus = HomeViewModel.gridKey(long)).copy(view = HomeView.InSystem(HomeModel.ALL), viewGames = games) }, NoActions)
            compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
            // The nameplate's text is the single line in the header (the card's cover may be one line too, further down).
            val header = 80 * compose.density.density
            val layouts = compose.onAllNodes(androidx.compose.ui.test.hasText(word), useUnmergedTree = true).fetchSemanticsNodes().filter { it.boundsInRoot.top < header }.mapNotNull { node ->
                val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
                out.firstOrNull()?.takeIf { it.layoutInput.maxLines == 1 }
            }
            val l = layouts.single()
            found = l.layoutInput.style.fontSize.value to l.isLineEllipsized(0)
        }
        return found
    }

    @Test fun aLongWordInTheNameplateIsSetSmaller() {
        val (size, cut) = nameplateWord("Pneumonoultramicroscopicsilicovolcanoconio", 1.3f, "r2-nameplate-word-13x")
        check(!cut && size >= 12f && size < spec.type.tileTitleSize) { "$size sp, cut $cut" }
    }

    @Test fun aWordTooLongForTheNameplateStopsAt12SpAndEndsInDots() {
        val (size, cut) = nameplateWord("Pneumonoultramicroscopicsilicovolcanoconiosisandthensome", 1.3f, "r2-nameplate-word-floor-13x")
        check(cut && size == 12f) { "$size sp, cut $cut" }
    }

    /** All games at 1.3x with cards that have no art; each name is checked in its real grid tile: whole words only, below the console tab. */
    @Test fun coverNamesBreakOnlyAtSpacesAndKeepBelowTheTabAt13x() = atFontScale(1.3f) {
        val titles = listOf("Castlevania", "Castlevania Dawn of Sorrow", "The Castlevania Collection", "Echo Run", "Paper Pilots")
        val games = listOf(game("gc", "Coral Drift")) + titles.map { game("nds", it) }
        render({ home(focus = HomeViewModel.gridKey(games.first())).copy(view = HomeView.InSystem(HomeModel.ALL), viewGames = games) }, NoActions)
        compose.onRoot().captureRoboImage(File(outDir, "r2-grid-cover-names-13x.png").path)
        val d = compose.density.density
        val tiles = compose.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
            .filter { it.width / d in 80f..118f && kotlin.math.abs(it.width - it.height) < 2f }
        for (title in titles) {
            val node = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
                .fetchSemanticsNodes().single { n ->
                    n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.first() == title ||
                        n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.first()?.text == title
                }
            val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(out)
            val l = out.first()
            val text = l.layoutInput.text.text
            for (i in 1 until l.lineCount) {
                val start = l.getLineStart(i)
                check(text[start - 1] == ' ') { "'$title' breaks inside a word: '${text.substring(0, start)}|${text.substring(start)}'" }
            }
            val tile = tiles.single { it.contains(node.boundsInRoot.center) }
            check(node.boundsInRoot.top >= tile.top + 28f * d - 1f) { "'$title' starts ${(node.boundsInRoot.top - tile.top) / d} dp down, under the 28 dp console tab" }
        }
    }

    // ---- Round 2 plan checks 7, 16, 18 and 20 -----------------------------------------------------

    private fun has(text: String) = compose.onAllNodes(androidx.compose.ui.test.hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun focusedWords() = compose.onNode(isFocused()).fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }
    private fun press(key: Key) { compose.onNode(isFocused()).performKeyInput { pressKey(key) }; settle() }

    // ---- The Select menu (production polish, round 3) ----------------------------------------------

    /** Every line of the open menu, top to bottom: focus reaches it, drawn whole inside the popup with its words uncut. */
    private fun menuLines(): List<String> {
        val seen = mutableListOf<String>()
        while (focusedWords() !in seen) {
            seen += focusedWords()
            val row = compose.onNode(isFocused()).fetchSemanticsNode()
            val popup = compose.onNode(androidx.compose.ui.test.hasTestTag("popup")).fetchSemanticsNode().boundsInRoot
            val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
            check(popup.top >= 0f && popup.bottom <= root.bottom) { "the menu leaves the screen: $popup" }
            check(row.boundsInRoot.height >= row.size.height - 1 && popup.contains(row.boundsInRoot.center)) { "'${focusedWords()}' is not whole" }
            val words = compose.onAllNodes(
                androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) and
                    androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isFocused()),
                useUnmergedTree = true,
            ).fetchSemanticsNodes()
            for (n in words) {
                val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                n.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(out)
                val l = out.first()
                check((0 until l.lineCount).none(l::isLineEllipsized) && !l.didOverflowHeight) { "cut in '${focusedWords()}'" }
            }
            press(Key.DirectionDown)
        }
        return seen
    }

    private fun openMenu(state: HomeUiState, scale: Float, dark: Boolean = false): Live {
        org.robolectric.RuntimeEnvironment.setFontScale(scale)
        val live = Live(state)
        render({ live.state }, live, dark = dark)
        press(Key.ButtonSelect)
        return live
    }

    private fun menuShot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "r3-menu-$name.png").path)

    /** A Random game tile has the longest menu: taller than the screen, it scrolls by whole lines under its title. */
    private fun randomTileMenu(scale: Float, dark: Boolean, name: String = "") {
        try {
            openMenu(withBoard(boardKey(Board.RANDOM)), scale, dark)
            check(has("Below Home")) { "no subtitle" }
            menuShot("${name}random-${scale}x-${if (dark) "dark" else "light"}")
            val lines = menuLines()
            check(lines.size == 9 && lines.last().startsWith("Wii-s settings")) { "$lines" }
            menuShot("${name}random-end-${scale}x-${if (dark) "dark" else "light"}")
        } finally {
            org.robolectric.RuntimeEnvironment.setFontScale(1f)
        }
    }

    @Test fun randomTileMenuAt1x() = randomTileMenu(1f, false)
    @Test fun randomTileMenuAt13x() = randomTileMenu(1.3f, false)
    @Test fun randomTileMenuDarkAt13x() = randomTileMenu(1.3f, true)

    /** Too tall even drawn tight: it scrolls, with an arrow at each end that hides lines. */
    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun randomTileMenuOnASmallScreenAt13x() = randomTileMenu(1.3f, false, "small-")

    @Test fun aShortMenuIsOnlyAsTallAsItsLines() {
        openMenu(home(focus = HomeViewModel.sysKey("nds")), 1f)
        val popup = compose.onNode(androidx.compose.ui.test.hasTestTag("popup")).fetchSemanticsNode().size.height / compose.density.density
        check(popup < 220f) { "Open and Wii-s settings in a $popup dp popup" }
        menuShot("console-1x-light")
    }

    /** Size stays in the menu with focus, and its value at the right follows. */
    @Test fun sizeCyclesInPlace() {
        // A clock alone on the page, so there is room to grow.
        val alone = BoardUi(tiles = Board.normalize(listOf(BoardTile(1, Board.CLOCK, "", Board.sizesFor(Board.CLOCK).first())), 6, 3))
        val live = openMenu(withBoard(HomeViewModel.boardKey(1)).copy(board = alone), 1f)
        while (!focusedWords().startsWith("Size")) press(Key.DirectionDown)
        val before = focusedWords()
        val size = live.state.board.tiles.first { it.kind == Board.CLOCK }.size
        press(Key.ButtonA)
        val after = live.state.board.tiles.first { it.kind == Board.CLOCK }.size
        check(after != size) { "no new size" }
        check(focusedWords() == "Size ${app.wiis.launcher.home.sizeLabel(after)}") { "was '$before', now '${focusedWords()}'" }
        menuShot("size-1x-light")
    }

    /** A game in a collection with the longest name Wii-S allows: the line wraps; one word too wide to show says which list instead. */
    private fun longCollectionMenu(name: String, scale: Float, says: String, shot: String) {
        try {
            val games = sampleCollections.first().games
            val c = CollectionEntry("c:9", name, games, suggested = false)
            val state = home(focus = HomeViewModel.gridKey(games.first())).copy(section = Section.Collections, collections = listOf(c), view = HomeView.InCollection(c.id), viewGames = games)
            openMenu(state, scale)
            val lines = menuLines()
            check(lines.any { it == says }) { "no '$says' in $lines" }
            menuShot(shot)
        } finally {
            org.robolectric.RuntimeEnvironment.setFontScale(1f)
        }
    }

    private val longName = "The longest ever collection of my games"

    @Test fun aLongCollectionNameIsWholeAt13x() = longCollectionMenu(longName, 1.3f, "Remove from $longName", "long-collection-1.3x-light")

    @Test fun aCollectionNameOfOneHugeWordIsLeftOutAt13x() =
        longCollectionMenu("W".repeat(40), 1.3f, "Remove from collection", "one-word-collection-1.3x-light")

    /** The size every text saying [words] is set at, in sp. */
    private fun sizesOf(words: androidx.compose.ui.test.SemanticsMatcher): List<Float> =
        compose.onAllNodes(words, useUnmergedTree = true).fetchSemanticsNodes().map { n ->
            val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            n.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(out)
            out.first().layoutInput.style.fontSize.value
        }

    private fun iconsInCells() = compose.onAllNodes(androidx.compose.ui.test.hasTestTag(app.wiis.launcher.ui.CELL_ICON_TAG), useUnmergedTree = true).fetchSemanticsNodes().size

    /** Cards whose names differ a lot in length, with no art anywhere. */
    private fun unevenCollections(): HomeUiState {
        val games = sampleCollections.first().games
        val names = listOf("Mine", "The longest ever collection of my games", "W".repeat(40), "Racing")
        return collectionsHome(focus = null).copy(collections = names.mapIndexed { i, n -> CollectionEntry("c:$i", n, games.take(1 + i), suggested = i != 0) })
    }

    private fun oneSizeAcrossTheGrid(scale: Float, dark: Boolean) {
        try {
            org.robolectric.RuntimeEnvironment.setFontScale(scale)
            val live = Live(unevenCollections())
            render({ live.state }, live, dark = dark)
            val counts = sizesOf(androidx.compose.ui.test.hasText("game", substring = true) and androidx.compose.ui.test.hasText("Suggested").not())
            val badges = sizesOf(androidx.compose.ui.test.hasText("Suggested"))
            check(counts.size >= 4 && counts.distinct().size == 1) { "count sizes $counts" }
            check(badges.size >= 2 && badges.distinct().size == 1) { "badge sizes $badges" }
            compose.onRoot().captureRoboImage(File(outDir, "r3-collections-${scale}x-${if (dark) "dark" else "light"}.png").path)
        } finally {
            org.robolectric.RuntimeEnvironment.setFontScale(1f)
        }
    }

    @Test fun collectionSizesAt1x() = oneSizeAcrossTheGrid(1f, false)
    @Test fun collectionSizesAt13x() = oneSizeAcrossTheGrid(1.3f, false)
    @Test fun collectionSizesDarkAt13x() = oneSizeAcrossTheGrid(1.3f, true)

    /** A cell with no art shows its title, or, where the title has no room, the console's faint icon; never both, never neither. */
    private fun mosaicCells(title: String, named: Boolean) {
        val games = (1..4).map { game("n3ds", "$title$it") }
        val live = Live(collectionsHome(focus = null).copy(collections = listOf(CollectionEntry("c:1", "Mine", games, suggested = false))))
        render({ live.state }, live)
        val shown = games.count { has(it.title) }
        check(shown == if (named) 4 else 0) { "$shown titles drawn" }
        check(iconsInCells() == 4 - shown) { "${iconsInCells()} icons beside $shown titles" }
        compose.onRoot().captureRoboImage(File(outDir, "r3-cells-${if (named) "named" else "icons"}.png").path)
    }

    @Test fun aCellWithNoNameShowsItsConsole() = mosaicCells("Extraordinarilylongunbrokentitle".repeat(2), named = false)
    @Test fun aNamedCellShowsNoIcon() = mosaicCells("Go", named = true)

    /** Check 7: the card has focus on entering, the hints are A Select and B Home, and B goes Home. (Select: emptyCollectionsKeys.) */
    @Test fun emptyCollectionsHintsAndB() {
        val live = Live(emptyCollections())
        render({ live.state }, live)
        check("See all games" in focusedWords()) { "focus is not on the card: '${focusedWords()}'" }
        check(has("Select") && has("Home")) { "hints A Select, B Home" }
        // Android turns B into Back.
        compose.runOnUiThread { backs!!.onBackPressed() }
        settle()
        check(live.state.section == Section.Games) { "B stayed on ${live.state.section}" }
    }

    /** Round 3, check 4: inside each kind the line under the title is "Add a tile"; B goes back a step. */
    @Test fun everyAddATileKindSaysAddATile() {
        val empty = withBoard("board:empty").copy(board = BoardUi())
        render({ empty }, Live(empty))
        press(Key.ButtonA)
        // The popup's own words: the empty card behind it says both lines too.
        fun inPopup(text: String) = compose.onAllNodes(
            androidx.compose.ui.test.hasText(text) and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("popup")),
            useUnmergedTree = true,
        ).fetchSemanticsNodes().isNotEmpty()
        val categories = mutableListOf<String>()
        repeat(12) {
            val name = focusedWords()
            if (categories.any { name == it }) return@repeat
            categories += name
            press(Key.ButtonA)
            check(inPopup("Add a tile") && !inPopup("Below Home") && !inPopup("B to go back")) { "inside '$name' the subtitle is not 'Add a tile'" }
            // A screen reader hears the kind's name, the title shown.
            check(paneTitles().singleOrNull()?.let { name.startsWith(it) } == true) { "inside '$name' the pane is named ${paneTitles()}" }
            press(Key.ButtonB)
            check(inPopup("Below Home")) { "B did not go back to the kinds from '$name'" }
            check(paneTitles() == listOf("Add a tile")) { "on the kinds the pane is named ${paneTitles()}" }
            press(Key.DirectionDown)
        }
        check(categories.size >= 4) { "only saw $categories" }
    }

    /** Check 16: the card opens Add a tile; with a tile there is no card; with the last one gone it is back with focus. */
    @Test fun emptyBoardGoesAndComesBack() {
        val empty = withBoard("board:empty").copy(board = BoardUi())
        val live = Live(empty)
        render({ live.state }, live)
        press(Key.ButtonA)
        check(has("Below Home") && has("Shortcuts")) { "A did not open Add a tile" }
        press(Key.ButtonB)
        live.state = withBoard(boardKey(Board.CLOCK)).copy(heroFocus = HeroFocus(boardKey(Board.CLOCK), 700L))
        settle()
        check(!has("Add a tile")) { "the empty card is still there with tiles placed" }
        live.state = empty.copy(heroFocus = HeroFocus(HomeViewModel.KEY_EMPTY_BOARD, 701L))
        settle()
        check("Add a tile" in focusedWords()) { "focus is not on the card: '${focusedWords()}'" }
    }

    /** Check 16: arranging an empty page still shows a "+" cell in every place. */
    @Test fun arrangingAnEmptyBoardShowsItsCells() {
        var state by mutableStateOf(withBoard("board:empty").copy(board = BoardUi()))
        render({ state }, NoActions)
        fun clickable() = compose.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes().size
        val before = clickable()
        state = state.copy(board = state.board.copy(edit = BoardEdit(true, null)), heroFocus = HeroFocus(HomeViewModel.cellKey(0, 0), 710L))
        settle()
        val cells = clickable() - before + 1
        check(cells == state.board.cols * state.board.rows) { "$cells cells" }
        check(!has("Add a tile")) { "the card is still drawn while arranging" }
    }

    /** Check 18: B inside a kind goes back to that kind's line; B again closes, and the card has focus again. */
    @Test fun addATileBackAndClose() {
        val live = Live(withBoard("board:empty").copy(board = BoardUi()))
        render({ live.state }, live)
        press(Key.ButtonA)
        press(Key.DirectionDown)
        check(focusedWords().startsWith("Apps")) { focusedWords() }
        press(Key.ButtonA)
        check(has("Add a tile")) { "not inside Apps" }
        press(Key.ButtonB)
        check(focusedWords().startsWith("Apps")) { "B did not return to the Apps line: '${focusedWords()}'" }
        press(Key.ButtonB)
        check(!has("Shortcuts")) { "B did not close Add a tile" }
        check("Add a tile" in focusedWords()) { "focus is not back on the card: '${focusedWords()}'" }
    }

    /** Home with Quick settings open, by holding Start as a player does. */
    private fun quickPanelOpen(settled: Boolean = true) {
        render({ home(focus = HomeViewModel.KEY_HERO) }, NoActions)
        compose.onNode(isFocused()).performKeyInput { keyDown(Key.ButtonStart) }
        compose.mainClock.advanceTimeBy(spec.motion.holdMs + 40L)
        compose.waitForIdle()
        compose.onNode(isFocused()).performKeyInput { keyUp(Key.ButtonStart) }
        if (settled) settle()
    }

    private fun panelIsOpen() = has("All settings")

    /** Check 20: focus cannot leave the panel, whichever way it is pushed. */
    @Test fun quickPanelKeepsFocus() {
        quickPanelOpen()
        check(panelIsOpen())
        for (key in List(8) { Key.DirectionUp } + List(8) { Key.DirectionDown } + listOf(Key.DirectionLeft, Key.DirectionRight)) {
            press(key)
            check(panelIsOpen()) { "$key closed the panel" }
            val at = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot.left / compose.density.density
            check(at > 833f - 16f - 320f) { "$key took focus out of the panel, to $at dp" }
        }
    }

    /** Check 20: B and Start close it. */
    @Test fun quickPanelClosesWithB() { quickPanelOpen(); press(Key.ButtonB); check(!panelIsOpen()) }
    @Test fun quickPanelClosesWithStart() { quickPanelOpen(); press(Key.ButtonStart); check(!panelIsOpen()) }

    /** Check 20: a tap outside closes it. */
    @Test fun quickPanelClosesWithATapOutside() {
        quickPanelOpen()
        compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.2f, height * 0.5f)) }
        settle()
        check(!panelIsOpen())
    }

    /** Check 20: B while the panel is still ballooning out closes it too. */
    @Test fun quickPanelClosesDuringTheBalloon() {
        quickPanelOpen(settled = false)
        compose.mainClock.advanceTimeBy(48)
        compose.waitForIdle()
        check(panelIsOpen()) { "not opening yet" }
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonB) }
        settle()
        check(!panelIsOpen())
    }

    private object NoActions : HeroActions {
        override fun selectSection(section: Section) = Unit
        override fun cycleSection(delta: Int) = Unit
        override fun onStart() = Unit
        override fun openSystem(id: String) = Unit
        override fun closeView() = false
        override fun openCollection(id: String) = Unit
        override fun focusCollection(entry: CollectionEntry) = Unit
        override fun keepCollection(id: String) = Unit
        override fun renameCollection(id: String, name: String) = Unit
        override fun hideCollection(id: String) = Unit
        override fun addToCollection(id: String, game: Game) = Unit
        override fun removeFromCollection(id: String, game: Game) = Unit
        override fun createCollection(name: String, game: Game) = Unit
        override fun openSettings(page: String?) = Unit
        override fun closeSettings() = Unit
        override fun focusGame(game: Game) = Unit
        override fun focusSystem(entry: SystemEntry) = Unit
        override fun focusApp(app: AppEntry) = Unit
        override fun launchGame(game: Game) = Unit
        override fun openPicker(game: Game) = Unit
        override fun togglePin(game: Game, fromRow: Boolean) = Unit
        override fun launchApp(app: AppEntry) = Unit
        override fun openDockPicker(slot: Int) = Unit
        override fun focusApplied() = Unit
        override fun quietMoves() = Unit
        override fun pickFolder() = Unit
        override fun rescan() = Unit
    }

    // ---- Breaker, round 2: each check below is meant to fail until the fault is fixed ----

    /**
     * At 1.3x (833 x 468) the empty page's nameplate title must be drawn whole. The bold line "This page is empty" is cut to
     * "This page is ..." by the nameplate's 420 dp cap (HeroHome.kt, Nameplate). The picture is written beside the test results.
     */
    @Test fun breakerNameplateTitleAt13x() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        try {
            render({ withBoard("board:empty").copy(board = BoardUi()) }, NoActions)
            compose.onRoot().captureRoboImage(File(outDir, "breaker-nameplate-13x.png").path)
            val title = compose.onNode(androidx.compose.ui.test.hasText("This page is empty"), useUnmergedTree = true).fetchSemanticsNode()
            val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            title.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(layout)
            check(layout.isNotEmpty()) { "no text layout for the nameplate title" }
            check(!layout.first().hasVisualOverflow) { "at 1.3x the nameplate title 'This page is empty' is cut with '...'" }
        } finally { org.robolectric.RuntimeEnvironment.setFontScale(1f) }
    }

    // ---- Tester, round 2, third pass: cover names with no art at 1x, 1.3x and 2x on every surface ----

    /** Names with no box art: a 60-letter word, ten short words, emoji, and the two from the brief. */
    private val noArtNames = listOf(
        "Castlevania", "Paper Pilots", "Castlevania Dawn of Sorrow", "Wiisolongword".repeat(5).take(60),
        "One Two Three Four Five Six Seven Eight Nine Ten", "Rocket 🚀 Dream 🌙 Lunar",
    )

    /** Every node that draws [title] as a name, with the text layout the node reports. */
    private fun nameNodes(title: String) = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        .fetchSemanticsNodes().filter { n ->
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.first() == title ||
                n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.first()?.text == title
        }

    private fun drawnText(node: androidx.compose.ui.semantics.SemanticsNode): androidx.compose.ui.text.TextLayoutResult? {
        val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
        return out.firstOrNull()
    }

    private fun clickableTiles() = compose.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }

    /**
     * The name of [title] on screen, inside a clickable tile: whole words only (every line after the first starts after a space),
     * inside its tile, and below the console tab when [tab] is set. Returns the tile's bounds in dp for the picture log.
     */
    private fun checkCoverName(title: String, where: String, tab: Boolean, above: Float? = null, wholeOnly: Boolean = false) {
        // A collection's cell shows the whole name or none: left out, the node is empty and keeps the name for screen readers.
        if (wholeOnly && nameNodes(title).any { drawnText(it)?.layoutInput?.text?.text == "" }) return
        val d = compose.density.density
        val tiles = clickableTiles()
        val node = nameNodes(title).firstOrNull { n -> tiles.any { it.contains(n.boundsInRoot.center) } }
            ?: error("$where: '$title' is not drawn inside a tile on screen")
        val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(out)
        val l = out.first()
        val text = l.layoutInput.text.text
        if (wholeOnly) {
            check(text == title && !l.isLineEllipsized(l.lineCount - 1)) { "$where: '$title' is shown cut: '$text'" }
            check(node.boundsInRoot.height >= l.size.height - 1 && !l.didOverflowHeight) { "$where: '$title' is clipped: ${node.boundsInRoot.height / d} of ${l.size.height / d} dp show" }
        }
        for (i in 1 until l.lineCount) {
            val start = l.getLineStart(i)
            check(text[start - 1] == ' ') { "$where: '$title' breaks inside a word: '${text.substring(0, start)}|${text.substring(start)}'" }
        }
        val b = node.boundsInRoot
        val tile = tiles.filter { it.contains(b.center) }.minBy { it.width * it.height }
        check(b.bottom <= tile.bottom + 0.5f && b.right <= tile.right + 0.5f && b.left >= tile.left - 0.5f) {
            "$where: '$title' runs out of its tile by ${(b.bottom - tile.bottom) / d} dp below"
        }
        above?.let { line -> check(b.bottom <= line + 0.5f) { "$where: '$title' runs ${(b.bottom - line) / d} dp into the card's name below it" } }
        if (tab) {
            val under = (spec.tile.consoleIconSize + 10) * d
            check(b.top >= tile.top + under - 1f) {
                "$where: '$title' starts ${(b.top - tile.top) / d} dp down in a ${tile.width / d} x ${tile.height / d} dp tile, above the ${spec.tile.consoleIconSize + 10} dp console tab"
            }
        }
    }

    /**
     * One name at a time in a grid tile, in the pins row, and on a collection card, then all of them together for the picture.
     * One render per test (a test can set its content once): the state is swapped under it.
     */
    private fun noArtSurfaces(scale: Float, tag: String) = atFontScale(scale) {
        val live = Live(home(focus = HomeViewModel.KEY_HERO))
        render({ live.state }, live)
        val problems = mutableListOf<String>()
        for (title in noArtNames) {
            val games = listOf(game("gc", "Coral Drift"), game("nds", title))
            live.state = home(focus = HomeViewModel.gridKey(games.first())).copy(view = HomeView.InSystem(HomeModel.ALL), viewGames = games)
            settle()
            problems += runCatching { checkCoverName(title, "grid $tag", tab = true) }.exceptionOrNull()?.message.orEmpty()
        }
        val all = noArtNames.map { game("nds", it) }
        live.state = home(focus = HomeViewModel.gridKey(all.first())).copy(view = HomeView.InSystem(HomeModel.ALL), viewGames = all)
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "tester-r2-grid-names-$tag.png").path)

        for ((i, title) in noArtNames.withIndex()) {
            val pins = listOf(game("nds", title), game("gc", "Coral Drift"))
            // The other pin has focus: a focused tile is drawn larger, which would move its name.
            live.state = home(focus = HomeViewModel.pinKey(pins.last()), pinned = pins)
            settle()
            compose.onRoot().captureRoboImage(File(outDir, "tester-r2-pin-$tag-$i.png").path)
            val side = spec.layout.recentTileSize * compose.density.density
            val square = clickableTiles().filter { kotlin.math.abs(it.height - side) < side * 0.1f && kotlin.math.abs(it.width - it.height) < 2f }
            if (scale > 1f && square.size < 2) problems += "pins $tag: the pinned tiles are squeezed: ${clickableTiles().map { "${it.width}x${it.height}" }}"
            problems += runCatching { checkCoverName(title, "pins $tag", tab = true) }.exceptionOrNull()?.message.orEmpty()
        }

        for (title in noArtNames) {
            val shelf = CollectionEntry("c:tester", "Shelf", listOf(game("nds", title), game("gc", "Coral Drift")), false)
            live.state = collectionsHome(HomeViewModel.colKey("c:tester")).copy(collections = listOf(shelf))
            settle()
            val nameTop = nameNodes("Shelf").firstOrNull()?.boundsInRoot?.top ?: error("collection $tag: the card's name is not drawn")
            problems += runCatching { checkCoverName(title, "collection $tag", tab = false, above = nameTop, wholeOnly = true) }.exceptionOrNull()?.message.orEmpty()
        }
        val shelves = noArtNames.mapIndexed { i, t -> CollectionEntry("c:n$i", t, listOf(game("nds", t), game("gc", "Coral Drift")), false) }
        live.state = collectionsHome(HomeViewModel.colKey("c:n0")).copy(collections = shelves)
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "tester-r2-collections-names-$tag.png").path)
        check(problems.none { it.isNotEmpty() }) { problems.filter { it.isNotEmpty() }.joinToString("\n") }
    }

    /** The Jump back in card: its name is one line under the art, so it may end in dots but never breaks inside a word. */
    private fun noArtJumpBack(scale: Float, tag: String) = atFontScale(scale) {
        val live = Live(home(focus = HomeViewModel.KEY_HERO))
        render({ live.state }, live)
        val problems = mutableListOf<String>()
        for ((i, title) in noArtNames.withIndex()) {
            live.state = home(focus = HomeViewModel.KEY_HERO).copy(hero = game("nds", title))
            settle()
            compose.onRoot().captureRoboImage(File(outDir, "tester-r2-jump-back-$tag-$i.png").path)
            problems += runCatching {
                checkCoverName(title, "jump back $tag", tab = false)
                // The chip "Jump back in" sits beside the title and the "Played" line; none of the three may overlap.
                val chips = compose.onAllNodes(androidx.compose.ui.test.hasText("Jump back in"), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
                // The "Played" line, measured without its box: a line that does not fit runs on under the chip (a Text does not clip it).
                val measurer = androidx.compose.ui.text.TextMeasurer(androidx.compose.ui.text.font.createFontFamilyResolver(org.robolectric.RuntimeEnvironment.getApplication()), compose.density, androidx.compose.ui.unit.LayoutDirection.Ltr, 4)
                val played = compose.onAllNodes(androidx.compose.ui.test.hasText("Played", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
                val playedRuns = played.map { n ->
                    val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    n.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(out)
                    val l = out.first()
                    val natural = measurer.measure(l.layoutInput.text, l.layoutInput.style).size.width.toFloat()
                    val b = n.boundsInRoot
                    androidx.compose.ui.geometry.Rect(b.left, b.top, b.left + natural, b.bottom)
                }
                check(chips.isNotEmpty() && played.isNotEmpty()) { "jump back $tag: found ${chips.size} chips and ${played.size} 'Played' lines" }
                val texts = nameNodes(title).map { it.boundsInRoot } + playedRuns
                for (chip in chips) for (t in texts) check(!chip.overlaps(t)) { "jump back $tag: '$title' chip $chip overlaps $t" }
                // Beside the chip the words keep 8 dp clear of it, and a name of several words is cut after one, never inside.
                val clear = 8 * compose.density.density
                for (chip in chips) for (t in texts) check(!chip.inflate(clear - 1).overlaps(t)) { "jump back $tag: '$title' chip $chip touches $t" }
                for (node in nameNodes(title).filter { n -> chips.any { it.top - n.boundsInRoot.bottom < 100 * compose.density.density && it.left < n.boundsInRoot.right + 600 } }) {
                    val l = drawnText(node) ?: continue
                    val shown = l.layoutInput.text.text
                    if (l.layoutInput.maxLines != 1 || ' ' !in title) continue
                    check(!l.isLineEllipsized(0)) { "jump back $tag: '$title' is cut inside a word by the line's end" }
                    if (shown != title) check(title.startsWith(shown.dropLast(1)) && title[shown.length - 1] == ' ') { "jump back $tag: '$title' is cut inside a word: '$shown'" }
                }
            }.exceptionOrNull()?.message.orEmpty()
        }
        check(problems.none { it.isNotEmpty() }) { problems.filter { it.isNotEmpty() }.joinToString("\n") }
    }

    /** The page below Home: game tiles of every size with long names and no art. */
    private fun noArtBoard(scale: Float, tag: String) = atFontScale(scale) {
        val games = noArtNames.map { game("nds", it) }
        val tiles = Board.normalize(
            listOf(
                BoardTile(1, Board.GAME, games[2].uri, "1x1"), BoardTile(2, Board.GAME, games[3].uri, "1x1"), BoardTile(3, Board.GAME, games[4].uri, "2x1"),
                BoardTile(4, Board.GAME, games[3].uri, "2x2"), BoardTile(5, Board.GAME, games[3].uri, "2x1"), BoardTile(6, Board.LAST_PLAYED, "", "2x1"), BoardTile(7, Board.RANDOM, "", "1x1"),
            ),
            6, 3,
        )
        val board = BoardUi(tiles = tiles, games = games.associateBy { it.uri }, random = games[0])
        render({ home(focus = HomeViewModel.boardKey(1)).copy(board = board, hero = games[5]) }, NoActions)
        compose.onRoot().captureRoboImage(File(outDir, "r2-names-board-$tag.png").path)
    }

    @Test fun noArtBoardAt1x() = noArtBoard(1f, "1x")
    @Test fun noArtBoardAt13x() = noArtBoard(1.3f, "1.3x")

    @Test fun noArtNamesOn1xSurfaces() = noArtSurfaces(1f, "1x")
    @Test fun noArtNamesOn13xSurfaces() = noArtSurfaces(1.3f, "1.3x")
    @Test fun noArtJumpBackAt1x() = noArtJumpBack(1f, "1x")
    @Test fun noArtJumpBackAt13x() = noArtJumpBack(1.3f, "1.3x")

    /** A letter on a fixed-size disc keeps its size at large text: the disc does not grow round it. */
    @Test fun jumpBackAndPinHintLettersFitTheirDiscsAt13x() = atFontScale(1.3f) {
        render({ home(focus = HomeViewModel.KEY_HERO, pinned = emptyList()) }, NoActions)
        compose.onRoot().captureRoboImage(File(outDir, "r2-badge-letters-13x.png").path)
        for ((letter, disc) in listOf("A" to 20, "X" to 40)) {
            val l = layoutOf(letter)
            val px = with(compose.density) { androidx.compose.ui.unit.Dp(disc.toFloat()).toPx() }
            check(l.multiParagraph.height <= px && !l.didOverflowHeight) { "$letter is ${l.multiParagraph.height} px tall on a disc of $px" }
        }
    }

    private fun chipBox() = compose.onAllNodes(androidx.compose.ui.test.hasTestTag("tile-chip"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot

    /** The chip on a small random-game tile starts beside the console tab, not over it. */
    @Test fun randomChipLeavesTheConsoleTabClear() {
        render({ withBoard(boardKey(Board.CLOCK)) }, NoActions)
        compose.onRoot().captureRoboImage(File(outDir, "r2-random-chip.png").path)
        val word = textBox("Random")
        val tile = compose.onAllNodes(androidx.compose.ui.test.hasText("Random")).fetchSemanticsNodes().first().boundsInRoot
        val tab = with(compose.density) { androidx.compose.ui.unit.Dp((spec.tile.consoleIconSize + 10).toFloat()).toPx() }
        check(word.width > 0f) { "the chip has no word" }
        val chip = chipBox().left - tile.left
        check(chip >= tab) { "the chip starts $chip px into a tile whose tab is $tab px wide" }
    }

    /**
     * Breaker, round 2, fifth pass: the chip starts 33 dp in on a small random-game tile (the tab is 28 dp, then 5).
     * Its word has less room than before, so at larger text the word may go, leaving the dice alone. A tile
     * that kept its word at 1.3x before should keep it now.
     */
    private fun randomWordAt(scale: Float, tag: String) = atFontScale(scale) {
        render({ withBoard(boardKey(Board.CLOCK)) }, NoActions)
        compose.onRoot().captureRoboImage(File(outDir, "r2-break5-random-chip-$tag.png").path)
        val words = compose.onAllNodes(androidx.compose.ui.test.hasText("Random"), useUnmergedTree = true).fetchSemanticsNodes()
        check(words.isNotEmpty()) { "at $tag the random tile's chip has no word: the dice alone" }
    }

    @Test fun randomWordStaysOnTheSmallTileAt1x() = randomWordAt(1f, "1x")
    @Test fun randomWordStaysOnTheSmallTileAt115x() = randomWordAt(1.15f, "1.15x")
    @Test fun randomWordStaysOnTheSmallTileAt13x() = randomWordAt(1.3f, "1.3x")

    /** The week's total and a wide collection's lines: whole or not shown, never cut by the tile. */
    private fun boardWordsWhole(scale: Float, tag: String) = atFontScale(scale) {
        render({ withBoard(boardKey(Board.CLOCK)) }, NoActions)
        compose.onRoot().captureRoboImage(File(outDir, "r2-board-words-$tag.png").path)
        for (text in listOf("This week", "4 h 35 min", "Collection", "4 games")) {
            for (node in compose.onAllNodes(androidx.compose.ui.test.hasText(text), useUnmergedTree = true).fetchSemanticsNodes()) {
                val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(out)
                val l = out.first()
                if (node.boundsInRoot.height == 0f) continue
                check(!l.didOverflowHeight && !l.isLineEllipsized(l.lineCount - 1) && l.size.height >= l.multiParagraph.height.toInt()) { "'$text' is cut at $tag: ${l.size} for ${l.multiParagraph.height}" }
            }
        }
        check(compose.onAllNodes(androidx.compose.ui.test.hasText("4 h 35 min"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) { "no total at $tag" }
    }

    @Test fun boardWordsWholeAt1x() = boardWordsWhole(1f, "1x")
    @Test fun boardWordsWholeAt13x() = boardWordsWhole(1.3f, "1.3x")

    /** Tiles of the other sizes below Home: the ones with the most lines to lose at large text. */
    private fun tilesOf(first: Int, vararg tiles: Triple<String, String, String>) =
        sampleBoard.copy(tiles = Board.normalize(tiles.mapIndexed { i, (kind, size, ref) -> BoardTile(first + i, kind, ref, size) }, 6, 3))

    /** Home's pages, the collections and the board at large text: no line of text is cut by its box or its tile. */
    private fun nothingCut(scale: Float, tag: String) = atFontScale(scale) {
        val big = tilesOf(
            100, Triple(Board.WEEK, "2x2", ""), Triple(Board.COLLECTION, "2x2", "c:1"), Triple(Board.ACHIEVEMENTS, "2x2", ""),
            Triple(Board.APP, "2x1", app("Music").key), Triple(Board.RANDOM, "2x1", ""), Triple(Board.CLOCK, "1x1", ""),
        )
        val small = tilesOf(
            200, Triple(Board.ACHIEVEMENTS, "1x1", ""), Triple(Board.SHORTCUT, "2x1", "wifi"), Triple(Board.LAST_PLAYED, "2x1", ""),
            Triple(Board.APP, "1x1", app("Settings").key), Triple(Board.APP, "1x1", app("Camera").key), Triple(Board.SHORTCUT, "1x1", "bluetooth"),
        )
        val live = Live(home(focus = HomeViewModel.KEY_HERO))
        render({ live.state }, live)
        val problems = mutableListOf<String>()
        val states = listOf(
            "collections" to collectionsHome(HomeViewModel.colKey("c:1")),
            "board" to withBoard(boardKey(Board.CLOCK)),
            "big" to withBoard(HomeViewModel.boardKey(100)).copy(board = big),
            "small" to withBoard(HomeViewModel.boardKey(200)).copy(board = small),
        )
        for ((name, state) in states) {
            live.state = state
            settle()
            compose.onRoot().captureRoboImage(File(outDir, "r2-nothing-cut-$tag-$name.png").path)
            val texts = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
            for (node in texts) {
                val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(out)
                val l = out.firstOrNull() ?: continue
                val shown = node.boundsInRoot
                // Off the screen (another page) or empty: nothing to read.
                // (The nameplate, above the page, keeps its line in a box of the font size on purpose.)
                if (l.layoutInput.text.text.isEmpty() || shown.height <= 0f || shown.width <= 0f || shown.bottom < 75 * compose.density.density) continue
                if (!l.layoutInput.softWrap && l.multiParagraph.intrinsics.maxIntrinsicWidth > l.size.width + 1.5f) problems += "$name: '${l.layoutInput.text.text}' wants ${l.multiParagraph.intrinsics.maxIntrinsicWidth} px, has ${l.size.width}"
                // A line taller than its box, or a box cut by its tile. (An ellipsis alone is the designed cut.)
                // Words dropped past the last line with no "…" to say so.
                if (l.layoutInput.softWrap && l.multiParagraph.didExceedMaxLines && !l.isLineEllipsized(l.lineCount - 1)) problems += "$name: '${l.layoutInput.text.text}' loses words with no ellipsis"
                if (l.multiParagraph.height > l.size.height + 1.5f || shown.height < l.size.height - 1.5f) problems += "$name: '${l.layoutInput.text.text}' shows ${shown.height} of ${l.multiParagraph.height} px"
            }
        }
        // A wide game tile keeps its name whole: set smaller before any "…".
        live.state = states.last().second
        settle()
        for (title in listOf("Star Courier", "Settings", "Camera")) {
            check(compose.onAllNodes(androidx.compose.ui.test.hasText(title), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) { "$tag: $title is cut" }
        }
        check(problems.isEmpty()) { "$tag\n" + problems.joinToString("\n") }
    }

    @Test fun nothingCutAt13x() = nothingCut(1.3f, "1.3x")

    /** The collection names line up from card to card, with a badge or without, at large text. */
    @Test fun collectionNamesLineUpAt13x() = atFontScale(1.3f) {
        render({ collectionsHome(null) }, NoActions)
        val tops = listOf("Favourites", "Tiny", "Paper", "Sky").map { textBox(it).top }
        check(tops.maxOf { it } - tops.minOf { it } <= 1.5f) { "names at $tops" }
    }

    /** A button's badge grows with its letter and stays at least as wide as it is tall. */
    private fun hintBadges(scale: Float) = atFontScale(scale) {
        compose.setContent {
            WiisTheme(spec = spec.resolve(false), fonts = fonts(), feedback = UiFeedback.None) {
                androidx.compose.foundation.layout.Column {
                    for (button in listOf("A", "X", "B", "I", "L1")) app.wiis.launcher.ui.Hint(button, "Open", androidx.compose.ui.Modifier.testTag("hint-$button"))
                }
            }
        }
        for (button in listOf("A", "X", "B", "I", "L1")) {
            // The badge is the box around the letter: its width is what the word after it leaves.
            val row = compose.onNode(androidx.compose.ui.test.hasTestTag("hint-$button")).fetchSemanticsNode().boundsInRoot
            val word = compose.onAllNodes(androidx.compose.ui.test.hasText("Open") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("hint-$button")), useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot
            val width = word.left - row.left - 6 * compose.density.density
            check(width >= row.height - 1.5f) { "the $button badge is $width x ${row.height} px at $scale" }
        }
    }

    @Test fun hintBadgesAreNeverTallOvalsAt13x() = hintBadges(1.3f)

    // ---- Tester, round 2, fourth pass: the pinned row with no, one and many pins, at 1x, 1.3x and 2x ----

    /** Pinned tiles stay 96 dp square at large text; the hero and the consoles give up height. Names on them stay whole words. */
    private fun pinCount(scale: Float, tag: String) = atFontScale(scale) {
        val many = noArtNames.map { game("nds", it) } + listOf(game("gc", "Coral Drift"), game("ps2", "Kite Festival"))
        val problems = mutableListOf<String>()
        val live = Live(home(focus = HomeViewModel.KEY_HERO, pinned = emptyList()))
        render({ live.state }, live)
        for ((n, pins) in listOf("none" to emptyList<Game>(), "one" to many.take(1), "many" to many)) {
            live.state = home(focus = HomeViewModel.KEY_HERO, pinned = pins)
            settle()
            compose.onRoot().captureRoboImage(File(outDir, "tester-r2-pincount-$tag-$n.png").path)
            if (pins.isEmpty()) continue
            val d = compose.density.density
            val side = spec.layout.recentTileSize * d
            val sizes = clickableTiles().map { "${it.width / d}x${it.height / d}" }
            println("PINCOUNT $tag $n: tiles ${sizes.joinToString(" ")}")
            // At 1x the pinned tiles are 96 x 88 dp, as before this round (the change only applies above 1x), so only large text is held to square.
            val squares = clickableTiles().filter { kotlin.math.abs(it.height - side) < side * 0.1f && kotlin.math.abs(it.width - it.height) < 2f }
            if (scale > 1f && squares.size < minOf(pins.size, 2)) problems += "pins $tag $n: the pinned tiles are not ${spec.layout.recentTileSize} dp square: $sizes"
            for (title in pins.map { it.title }.filter { t -> nameNodes(t).isNotEmpty() }) {
                problems += runCatching { checkCoverName(title, "pins $tag $n", tab = true) }.exceptionOrNull()?.message.orEmpty()
            }
        }
        check(problems.none { it.isNotEmpty() }) { problems.filter { it.isNotEmpty() }.joinToString("\n") }
    }

    @Test fun pinCountAt1x() = pinCount(1f, "1x")
    @Test fun pinCountAt13x() = pinCount(1.3f, "1.3x")

    /** A collection cell shows a game's whole name or none, for CJK, emoji and a space-free name too (no art). */
    private fun cellNames(scale: Float, tag: String) = atFontScale(scale) {
        val cjk = listOf("ドラゴンクエストモンスターズテリーのワンダーランド", "Rocket 🚀 Dream 🌙 Lunar", "Wiisolongword".repeat(5).take(60), "Castlevania Dawn of Sorrow")
        val live = Live(home(focus = HomeViewModel.colKey("c:c0")).copy(section = Section.Collections, collections = cjk.mapIndexed { i, t -> CollectionEntry("c:c$i", "Shelf $i", listOf(game("nds", t), game("gc", "Coral Drift")), false) }))
        render({ live.state }, live)
        compose.onRoot().captureRoboImage(File(outDir, "tester-r2-4-cells-$tag.png").path)
        val problems = mutableListOf<String>()
        for (title in cjk) {
            problems += runCatching { checkCoverName(title, "cell $tag", tab = false, wholeOnly = true) }.exceptionOrNull()?.message.orEmpty()
        }
        check(problems.none { it.isNotEmpty() }) { problems.filter { it.isNotEmpty() }.joinToString("\n") }
    }

    @Test fun cellNamesAt1x() = cellNames(1f, "1x")
    @Test fun cellNamesAt13x() = cellNames(1.3f, "1.3x")

    // ---- Tester, round 2, fifth pass: badge letters at 1x and 1.3x, the Random chip at each text size ----

    /** The size a letter is drawn at, in dp: its sp size times the text scale (1 sp is 1 dp times the text scale). */
    private fun letterDp(letter: String): Float = layoutOf(letter).layoutInput.style.fontSize.value * compose.density.fontScale

    /** The A on Jump back in keeps 11 dp at every text size; the X on the pin hint is 13 or 17 dp, never the text size's larger one. */
    private fun badgeLetters(scale: Float, tag: String, dark: Boolean = false) = atFontScale(scale) {
        render({ home(focus = HomeViewModel.KEY_HERO, pinned = emptyList()) }, NoActions, dark = dark)
        compose.onRoot().captureRoboImage(File(outDir, "tester-r2-5-badge-letters-$tag.png").path)
        val a = letterDp("A")
        val x = letterDp("X")
        check(abs(a - 11f) <= 1f) { "$tag: the A is $a dp; it is drawn at 11 dp on its 20 dp disc" }
        check(x in 12f..18f) { "$tag: the X is $x dp; it is drawn at 13 or 17 dp on its disc" }
    }

    @Test fun badgeLettersAt1x() = badgeLetters(1f, "1x")
    @Test fun badgeLettersAt13x() = badgeLetters(1.3f, "1.3x")
    @Test fun badgeLettersDarkAt1x() = badgeLetters(1f, "1x-dark", dark = true)

    /** The chip sits beside the console tab, 5 dp after it, and where there is no tab, 7 dp from the corner. Where the word does not fit, only the icon shows: checked on the screenshot. */
    private fun randomChip(scale: Float, tag: String, tab: Boolean, dark: Boolean = false) = atFontScale(scale) {
        val look = if (tab) spec else spec.copy(tile = spec.tile.copy(consoleIcon = "badge"))
        render({ withBoard(boardKey(Board.CLOCK)) }, NoActions, dark = dark, look = look)
        compose.onRoot().captureRoboImage(File(outDir, "tester-r2-5-random-chip-$tag-${if (tab) "tab" else "no-tab"}${if (dark) "-dark" else ""}.png").path)
        val word = compose.onAllNodes(androidx.compose.ui.test.hasText("Random"), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
        if (word == null) {
            println("tester-r2-5 random chip $tag tab=$tab: the word does not fit, the icon stands alone")
            return@atFontScale
        }
        // The tile is the merged node that holds the word. The chip has no icon where the word alone fits.
        val tile = compose.onAllNodes(androidx.compose.ui.test.hasText("Random")).fetchSemanticsNodes().first().boundsInRoot
        val start = (chipBox().left - tile.left) / compose.density.density
        if (tab) {
            val tabDp = (spec.tile.consoleIconSize + 10).toFloat()
            check(start >= tabDp) { "$tag: the chip starts $start dp into the tile, past a tab $tabDp dp wide" }
        } else {
            check(abs(start - 7f) <= 0.5f) { "$tag: without a tab the chip starts $start dp in, not 7 dp" }
        }
    }

    @Test fun randomChipBesideTabAt1x() = randomChip(1f, "1x", tab = true)
    @Test fun randomChipBesideTabAt13x() = randomChip(1.3f, "1.3x", tab = true)
    @Test fun randomChipWithoutTabAt1x() = randomChip(1f, "1x", tab = false)
    @Test fun randomChipWithoutTabAt13x() = randomChip(1.3f, "1.3x", tab = false)
    @Test fun randomChipBesideTabDarkAt1x() = randomChip(1f, "1x", tab = true, dark = true)

    // ---- Tester, round 2, sixth pass (7557efd, 2e3dca3): words set smaller or left out on the board, collections and menus ----

    private val semText = androidx.compose.ui.semantics.SemanticsProperties.Text
    private val semDesc = androidx.compose.ui.semantics.SemanticsProperties.ContentDescription

    /** Each text on screen that is placed and has a size, with its layout. */
    private fun placedTexts(): List<Pair<String, androidx.compose.ui.text.TextLayoutResult>> =
        compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes().mapNotNull { n ->
                if (!n.layoutInfo.isPlaced || n.size.width <= 0 || n.size.height <= 0) return@mapNotNull null
                val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                n.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(out)
                out.firstOrNull()?.let { it.layoutInput.text.text to it }
            }

    /** The size a text is drawn at, in dp: its sp size times the text scale. */
    private fun dpOf(l: androidx.compose.ui.text.TextLayoutResult) = l.layoutInput.style.fontSize.value * compose.density.fontScale

    /** Whether any node in the tree (shown, or only spoken, placed or not) has [words] as its text or content description. */
    private fun anyNodeSays(words: String): Boolean =
        compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(semText), useUnmergedTree = true).fetchSemanticsNodes()
            .any { n -> n.config[semText].any { it.text.contains(words) } } ||
            compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(semDesc), useUnmergedTree = true).fetchSemanticsNodes()
                .any { n -> n.config[semDesc].any { it.contains(words) } }

    /** The boards and collections of the sixth pass: each with the words its tiles should keep or speak. */
    private fun sixthPassStates(): List<Triple<String, HomeUiState, List<String>>> {
        val big = tilesOf(
            100, Triple(Board.WEEK, "2x2", ""), Triple(Board.COLLECTION, "2x2", "c:1"), Triple(Board.ACHIEVEMENTS, "2x2", ""),
            Triple(Board.APP, "2x1", app("Music").key), Triple(Board.RANDOM, "2x1", ""), Triple(Board.CLOCK, "1x1", ""),
        )
        val small = tilesOf(
            200, Triple(Board.ACHIEVEMENTS, "1x1", ""), Triple(Board.SHORTCUT, "2x1", "wifi"), Triple(Board.LAST_PLAYED, "2x1", ""),
            Triple(Board.APP, "1x1", app("Settings").key), Triple(Board.APP, "1x1", app("Camera").key), Triple(Board.SHORTCUT, "1x1", "bluetooth"),
        )
        val longGame = game("ps2", "The Legend of the Long Game: A Very Extended Anniversary Collection Edition Deluxe")
        val wide = sampleBoard.copy(
            tiles = Board.normalize(
                listOf(BoardTile(300, Board.GAME, longGame.uri, "2x1"), BoardTile(301, Board.LAST_PLAYED, "", "2x1"), BoardTile(302, Board.COLLECTION, "c:1", "2x1"), BoardTile(303, Board.SHORTCUT, "wifi", "2x1")),
                6, 3,
            ),
            games = sampleBoard.games + (longGame.uri to longGame),
        )
        val unlocks = sampleBoard.copy(
            tiles = tilesOf(400, Triple(Board.ACHIEVEMENTS, "2x2", ""), Triple(Board.ACHIEVEMENTS, "1x1", ""), Triple(Board.ACHIEVEMENTS, "2x1", "")).tiles,
            achievements = RecentUnlocks.Ready(
                listOf(
                    RaRecent(11, "Thirty Perfect Dungeon Runs In The Hardest Mode Available", "", 50, "11", 11, "The Legend of the Long Game: A Very Extended Anniversary Collection", "Nintendo DS", "2026-11-20 18:04:11", true),
                    RaRecent(12, "Second Wind", "", 5, "12", 12, "Paper Pilots", "Nintendo 64", "2026-11-19 22:40:00", false),
                    RaRecent(13, "Third", "", 10, "13", 13, "Sky Garden", "Nintendo DS", "2026-11-18 09:12:00", false),
                ),
            ),
        )
        return listOf(
            Triple("collections", collectionsHome(HomeViewModel.colKey("c:1")), listOf("Favourites")),
            Triple("suggested", collectionsHome(HomeViewModel.colKey("s:t:paper")), listOf("Suggested")),
            Triple("big", withBoard(HomeViewModel.boardKey(100)).copy(board = big), listOf("This week", "Recent achievements")),
            Triple("small", withBoard(HomeViewModel.boardKey(200)).copy(board = small), listOf("Unlocks", "Android settings", "Played")),
            Triple("wide", withBoard(HomeViewModel.boardKey(300)).copy(board = wide), listOf("Collection", "Android settings", "4 games")),
            Triple("unlocks", withBoard(HomeViewModel.boardKey(400)).copy(board = unlocks), listOf("Recent achievements", "Unlocks", "Latest achievement")),
        )
    }

    /** Every state of the sixth pass at [scale], light or dark: a picture of each, for the eye. */
    private fun sixthPass(scale: Float, dark: Boolean) = atFontScale(scale) {
        val live = Live(home(focus = HomeViewModel.KEY_HERO))
        render({ live.state }, live, dark)
        for ((name, state, _) in sixthPassStates()) {
            live.state = state
            settle()
            compose.onRoot().captureRoboImage(File(outDir, "tester-r2-6-$name-${"%g".format(scale)}x${if (dark) "-dark" else ""}.png").path)
        }
    }

    /** At large text no word on the board, the collections or the menus is drawn below 12 dp, but a button's letter keeps its size. */
    private fun shrunkWordsStayAt12dp(scale: Float, dark: Boolean) {
        val problems = mutableListOf<String>()
        atFontScale(scale) {
            val live = Live(home(focus = HomeViewModel.KEY_HERO))
            render({ live.state }, live, dark)
            for ((name, state, _) in sixthPassStates()) {
                live.state = state
                settle()
                for ((text, l) in placedTexts()) {
                    val dp = dpOf(l)
                    if (text.length > 1 && dp < 11.9f) problems += "$name: '$text' is drawn at ${"%.2f".format(dp)} dp"
                }
            }
        }
        check(problems.isEmpty()) { "${"%g".format(scale)}x${if (dark) " dark" else ""}:\n" + problems.joinToString("\n") }
    }

    @Test fun shrunkWordsStayAt12dpAt13x() = shrunkWordsStayAt12dp(1.3f, dark = false)
    @Test fun shrunkWordsStayAt12dpAt13xDark() = shrunkWordsStayAt12dp(1.3f, dark = true)

    /** Pictures of every state at 1x, 1.3x and 2x, light and dark, for the eye. */
    private fun sixthPassPictures(scale: Float, dark: Boolean) = sixthPass(scale, dark)

    @Test fun sixthPassPicturesAt1x() = sixthPassPictures(1f, false)
    @Test fun sixthPassPicturesAt1xDark() = sixthPassPictures(1f, true)
    @Test fun sixthPassPicturesAt13x() = sixthPassPictures(1.3f, false)
    @Test fun sixthPassPicturesAt13xDark() = sixthPassPictures(1.3f, true)

    /** The achievements tile at large text: no line is cut with "…"; each is set smaller to 12 dp, or left out. */
    private fun unlocksWhole(scale: Float, dark: Boolean) {
        val problems = mutableListOf<String>()
        atFontScale(scale) {
            val live = Live(home(focus = HomeViewModel.KEY_HERO))
            render({ live.state }, live, dark)
            val state = sixthPassStates().single { it.first == "unlocks" }.second
            live.state = state
            settle()
            compose.onRoot().captureRoboImage(File(outDir, "tester-r2-6-unlocks-check-${"%g".format(scale)}x${if (dark) "-dark" else ""}.png").path)
            for ((text, l) in placedTexts()) {
                if (listOf("Thirty", "Legend of", "Second Wind", "Paper Pilots", "Sky Garden", "Third").none { text.contains(it) }) continue
                // An unlock's title is a name: two lines, and "…" only once set as small as it goes.
                val cut = text.endsWith("…") || (0 until l.lineCount).any { l.isLineEllipsized(it) }
                if (cut && (" pts" in text || dpOf(l) > 12.05f)) problems += "'$text' is cut with an ellipsis, where it should be set smaller to 12 dp or left out"
                if (dpOf(l) < 11.9f) problems += "'$text' is drawn at ${"%.2f".format(dpOf(l))} dp"
            }
        }
        check(problems.isEmpty()) { "${"%g".format(scale)}x${if (dark) " dark" else ""}:\n" + problems.joinToString("\n") }
    }

    @Test fun unlocksWholeAt13x() = unlocksWhole(1.3f, dark = false)

    /** The clock alone on a small tile keeps its last digit at every text size. */
    @Test fun clockTimeFitsItsTileAt1x() = clockFits(1f)
    @Test fun clockTimeFitsItsTileAt13x() = clockFits(1.3f)

    private fun clockFits(scale: Float) = atFontScale(scale) {
        // A 1x1 clock (the sample board's own clock is 2x1), at the top left of a page with other tiles.
        val page = withBoard(HomeViewModel.boardKey(500)).copy(board = tilesOf(500, Triple(Board.CLOCK, "1x1", ""), Triple(Board.WEEK, "2x2", ""), Triple(Board.APP, "1x1", app("Music").key)))
        val live = Live(home(focus = HomeViewModel.KEY_HERO))
        render({ live.state }, live)
        live.state = page
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "tester-r2-6-clock-1x1-${"%g".format(scale)}x.png").path)
        val times = placedTexts().filter { Regex("\\d{1,2}:\\d{2}").matches(it.first) }
        check(times.isNotEmpty()) { "no clock time is drawn at $scale" }
        for ((text, l) in times) check(l.multiParagraph.maxIntrinsicWidth <= l.size.width + 1.5f && !l.isLineEllipsized(0)) { "'$text' is cut at $scale: ${l.size.width} px for ${l.multiParagraph.maxIntrinsicWidth} px" }
    }

    /** The name of a wide tile comes first: set smaller to 12 dp before any "…", and the short lines are whole or left out. */
    private fun wideWordsWhole(scale: Float, dark: Boolean) {
        val problems = mutableListOf<String>()
        atFontScale(scale) {
            val live = Live(home(focus = HomeViewModel.KEY_HERO))
            render({ live.state }, live, dark)
            live.state = sixthPassStates().single { it.first == "wide" }.second
            settle()
            compose.onRoot().captureRoboImage(File(outDir, "tester-r2-6-wide-${"%g".format(scale)}x${if (dark) "-dark" else ""}.png").path)
            for ((text, l) in placedTexts()) {
                // The tile's name is two lines; the nameplate above the page is one line and keeps its own rule.
                if (text.endsWith("…") && text.contains("Legend") && l.lineCount >= 2 && dpOf(l) > 12.05f) problems += "name '$text' is cut at ${"%.2f".format(dpOf(l))} dp, before it is set to 12 dp"
                if ((text.startsWith("Played") || text == "Android settings") && (text.endsWith("…") || l.isLineEllipsized(0))) problems += "'$text' is cut, not whole or left out"
                // At 1x these lines are their usual 11 sp (or 12 sp); the floor applies to the larger text only.
                if (scale > 1f && (text.startsWith("Played") || text == "Android settings") && dpOf(l) < 11.9f) problems += "'$text' is drawn at ${"%.2f".format(dpOf(l))} dp"
            }
        }
        check(problems.isEmpty()) { "${"%g".format(scale)}x${if (dark) " dark" else ""}:\n" + problems.joinToString("\n") }
    }

    @Test fun wideWordsWholeAt1x() = wideWordsWhole(1f, dark = false)
    @Test fun wideWordsWholeAt13x() = wideWordsWhole(1.3f, dark = false)
    @Test fun wideWordsWholeAt13xDark() = wideWordsWhole(1.3f, dark = true)

    /** Every word the sixth pass's states draw is on screen or spoken: a short line left out still has its content description. */
    private fun leftOutWordsStillSpoken(scale: Float) {
        val missing = mutableListOf<String>()
        atFontScale(scale) {
            val live = Live(home(focus = HomeViewModel.KEY_HERO))
            render({ live.state }, live, dark = false)
            for ((name, state, words) in sixthPassStates()) {
                live.state = state
                settle()
                for (w in words) if (!anyNodeSays(w)) missing += "$name: '$w' is neither drawn nor spoken"
            }
        }
        check(missing.isEmpty()) { "${"%g".format(scale)}x:\n" + missing.joinToString("\n") }
    }

    @Test fun leftOutWordsStillSpokenAt1x() = leftOutWordsStillSpoken(1f)
    @Test fun leftOutWordsStillSpokenAt13x() = leftOutWordsStillSpoken(1.3f)

    /** Collection cards: the game count never shrinks as the text grows (never larger than the name), and "Suggested" fits beside it, whole. */
    private fun collectionCountAndBadge(scale: Float, dark: Boolean) {
        val problems = mutableListOf<String>()
        atFontScale(scale) {
            val live = Live(home(focus = HomeViewModel.colKey("s:t:paper")))
            render({ live.state }, live, dark)
            live.state = sixthPassStates().first { it.first == "suggested" }.second
            settle()
            compose.onRoot().captureRoboImage(File(outDir, "tester-r2-6-cards-${"%g".format(scale)}x${if (dark) "-dark" else ""}.png").path)
            val counts = placedTexts().filter { Regex("\\d+ games?").matches(it.first) }
            if (counts.isEmpty()) problems += "no game count is drawn"
            val wanted = minOf(11f * scale, 16.5f)
            for ((text, l) in counts) if (kotlin.math.abs(dpOf(l) - wanted) > 0.1f) problems += "'$text' is drawn at ${"%.2f".format(dpOf(l))} dp, not ${"%.1f".format(wanted)}"
            val badge = placedTexts().filter { it.first == "Suggested" }
            if (badge.isEmpty()) problems += "'Suggested' is not whole on the card (a cut or left-out badge)"
            for ((text, l) in badge) if (l.multiParagraph.maxIntrinsicWidth > l.size.width + 1.5f || l.isLineEllipsized(0)) problems += "'$text' is cut"
        }
        check(problems.isEmpty()) { "${"%g".format(scale)}x${if (dark) " dark" else ""}:\n" + problems.joinToString("\n") }
    }

    @Test fun collectionCountAndSuggestedAt1x() = collectionCountAndBadge(1f, dark = false)
    @Test fun collectionCountAndSuggestedAt13x() = collectionCountAndBadge(1.3f, dark = false)

    /** The Add a tile menu: a second text shows only where it fits beside the label with 10 dp between; a dropped one leaves its label whole. */
    private fun menuSecondText(scale: Float, dark: Boolean) {
        val problems = mutableListOf<String>()
        atFontScale(scale) {
            val live = Live(withBoard("board:empty").copy(board = BoardUi()))
            render({ live.state }, live, dark)
            compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
            settle()
            compose.onRoot().captureRoboImage(File(outDir, "tester-r2-6-add-a-tile-${"%g".format(scale)}x${if (dark) "-dark" else ""}.png").path)
            val d = compose.density.density
            val placed = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(semText), useUnmergedTree = true).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
            fun textOf(n: androidx.compose.ui.semantics.SemanticsNode) = n.config[semText].firstOrNull()?.text.orEmpty()
            val counts = placed.filter { Regex("\\d+").matches(textOf(it)) }
            for (line in listOf("Games", "Apps", "Collections", "Widgets", "Android widgets", "Shortcuts")) {
                val labelNode = placed.filter { textOf(it) == line || (textOf(it).endsWith("…") && line.startsWith(textOf(it).dropLast(1))) }.maxByOrNull { it.boundsInRoot.top }
                if (labelNode == null) { problems += "'$line' is not drawn"; continue }
                val label = labelNode.boundsInRoot
                val count = counts.firstOrNull { abs(it.boundsInRoot.center.y - label.center.y) < 12 * d && it.boundsInRoot.left > label.left }
                if (count == null) {
                    if (textOf(labelNode).endsWith("…")) problems += "'$line' is cut and its count is left out"
                    if (scale <= 1f) problems += "'$line' has no count at 1x"
                    continue
                }
                val gap = (count.boundsInRoot.left - label.right) / d
                if (gap < 10f - 0.5f) problems += "'$line' and its count have ${"%.1f".format(gap)} dp between them, not 10"
                if (textOf(count).isEmpty()) problems += "a count beside '$line' is empty"
            }
        }
        check(problems.isEmpty()) { "${"%g".format(scale)}x${if (dark) " dark" else ""}:\n" + problems.joinToString("\n") }
    }

    @Test fun menuSecondTextAt1x() = menuSecondText(1f, dark = false)
    @Test fun menuSecondTextAt13x() = menuSecondText(1.3f, dark = false)
    @Test fun menuSecondTextAt13xDark() = menuSecondText(1.3f, dark = true)

    /** The Random tile's chip: the word and the dice, the word alone where they don't both fit, the dice alone where not even the word does. */
    private fun randomChipKeepsWordOrDice(scale: Float, dark: Boolean = false) {
        val problems = mutableListOf<String>()
        atFontScale(scale) {
            render({ withBoard(boardKey(Board.CLOCK)) }, NoActions, dark = dark)
            compose.onRoot().captureRoboImage(File(outDir, "tester-r2-6-random-${"%g".format(scale)}x${if (dark) "-dark" else ""}.png").path)
            val d = compose.density.density
            val chip = chipBox()
            val wordNode = compose.onAllNodes(androidx.compose.ui.test.hasText("Random"), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
            val tile = clickableTiles().first { it.contains(chip.center) }
            if (chip.right > tile.right + 0.5f) problems += "the chip runs past its tile"
            if (wordNode != null) {
                val word = wordNode.boundsInRoot.width / d
                val extra = chip.width / d - word
                // 14 dp of padding alone; 30 dp with the dice (12 dp) and its gap (4 dp).
                if (!(abs(extra - 14f) <= 1f || abs(extra - 30f) <= 1f)) problems += "the word is ${"%.1f".format(word)} dp with ${"%.1f".format(extra)} dp around it"
                if (scale >= 1.15f && abs(extra - 14f) > 1f) problems += "at ${"%g".format(scale)}x the dice are kept beside the word; DESIGN says the word alone here"
            } else {
                val width = chip.width / d
                if (abs(width - 26f) > 1f) problems += "without its word the chip is ${"%.1f".format(width)} dp, not the 26 dp of the dice alone"
                if (compose.onAllNodes(androidx.compose.ui.test.hasTestTag("tile-chip") and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(semDesc), useUnmergedTree = true).fetchSemanticsNodes().none { it.config[semDesc].contains("Random") }) problems += "the chip without its word does not speak 'Random'"
            }
        }
        check(problems.isEmpty()) { "${"%g".format(scale)}x${if (dark) " dark" else ""}:\n" + problems.joinToString("\n") }
    }

    @Test fun randomChipWordOrDiceAt1x() = randomChipKeepsWordOrDice(1f)
    @Test fun randomChipWordOrDiceAt115x() = randomChipKeepsWordOrDice(1.15f)
    @Test fun randomChipWordOrDiceAt13x() = randomChipKeepsWordOrDice(1.3f)
    @Test fun randomChipWordOrDiceAt13xDark() = randomChipKeepsWordOrDice(1.3f, dark = true)

    // ---- Tester, round 2, seventh pass (c8bb2d1): achievements tiles 2x1 and 2x2, collection count and "Suggested" ----

    private val t7Short = listOf(
        RaRecent(31, "Second Wind", "", 5, "31", 31, "Paper Pilots", "Nintendo 64", "2026-11-19 22:40:00", false),
        RaRecent(32, "Third", "", 10, "32", 32, "Sky Garden", "Nintendo DS", "2026-11-18 09:12:00", false),
        RaRecent(33, "Ok", "", 1, "33", 33, "Pac", "Nintendo DS", "2026-11-17 08:00:00", false),
    )
    private val t7Long = listOf(
        RaRecent(41, "Thirty Perfect Dungeon Runs In The Hardest Mode Available To Anyone Who Dares Try", "", 50, "41", 41, "The Legend of the Long Game: A Very Extended Anniversary Collection Edition Deluxe", "Nintendo DS", "2026-11-20 18:04:11", true),
        RaRecent(42, "Supercalifragilisticexpialidocious Mastery Trial Of Every Single Hidden Secret", "", 25, "42", 42, "Supercalifragilistic Adventures: Remastered Director's Cut Extended Edition", "Nintendo 64", "2026-11-19 22:40:00", false),
        RaRecent(43, "Third", "", 10, "43", 43, "Sky Garden", "Nintendo DS", "2026-11-18 09:12:00", false),
    )

    /** One achievements tile of [size] (2x1 or 2x2) on the board, with the short or the very long unlocks. */
    private fun t7Tile(size: String, long: Boolean): BoardUi =
        sampleBoard.copy(
            tiles = tilesOf(600, Triple(Board.ACHIEVEMENTS, size, "")).tiles,
            achievements = RecentUnlocks.Ready(if (long) t7Long else t7Short),
        )

    /** The tile the achievements are drawn in: the smallest clickable tile around one of its words, and the words inside it. */
    private fun t7TileTexts(texts: List<Triple<String, androidx.compose.ui.semantics.SemanticsNode, androidx.compose.ui.text.TextLayoutResult>>): Pair<androidx.compose.ui.geometry.Rect?, List<Triple<String, androidx.compose.ui.semantics.SemanticsNode, androidx.compose.ui.text.TextLayoutResult>>> {
        val words = (t7Short + t7Long).flatMap { listOf(it.title, it.gameTitle) } + listOf("Latest achievement")
        val inside = texts.filter { (t, _, _) -> words.any { t == it } || t.contains(" pts") }
        val tiles = clickableTiles()
        val tile = inside.mapNotNull { (_, n, _) ->
            val c = n.boundsInRoot.center
            tiles.filter { it.contains(c) }.minByOrNull { it.width * it.height }
        }.minByOrNull { it.width * it.height }
        if (tile == null) return null to emptyList()
        return tile to texts.filter { (_, n, _) -> tile.contains(n.boundsInRoot.center) }
    }

    /** Every text in the achievements tile is whole (no "…", no line cut) and at least 12 dp above 1x, inside its tile, and no two overlap. */
    private fun t7Achievements(size: String, long: Boolean, scale: Float, dark: Boolean) {
        val problems = mutableListOf<String>()
        val log = StringBuilder()
        atFontScale(scale) {
            val live = Live(home(focus = HomeViewModel.KEY_HERO))
            render({ live.state }, live, dark)
            live.state = withBoard(HomeViewModel.boardKey(600)).copy(board = t7Tile(size, long))
            settle()
            val name = "tester-r2-7-ach-$size${if (long) "-long" else ""}-${"%g".format(scale)}x${if (dark) "-dark" else ""}"
            compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
            val (tile, texts) = t7TileTexts(tester7Texts())
            if (tile == null) problems += "the achievements tile is not found on screen"
            log.append("tile ${tile}\n")
            for ((text, node, l) in texts) {
                val b = node.boundsInRoot
                log.append("'$text' ${"%.2f".format(dpOf(l))}dp lines=${l.lineCount} ellipsized=${(0 until l.lineCount).any { l.isLineEllipsized(it) }}\n")
                if (text.length <= 1) continue
                if (scale > 1f) {
                    // An unlock's title is a name: "…" once set as small as it goes; no other line.
                    val title = listOf("Thirty", "Supercali", "Legend", "The ").any { text.startsWith(it) }
                    if ((text.endsWith("…") || (0 until l.lineCount).any { l.isLineEllipsized(it) }) && !(title && dpOf(l) <= 12.05f)) problems += "'$text' is cut with an ellipsis"
                    if (dpOf(l) < 11.9f) problems += "'$text' is drawn at ${"%.2f".format(dpOf(l))} dp, below 12 dp"
                }
                if (tile != null && (b.left < tile.left - 0.5f || b.right > tile.right + 0.5f || b.top < tile.top - 0.5f || b.bottom > tile.bottom + 0.5f)) problems += "'$text' runs out of its tile"
            }
            for (i in texts.indices) for (j in i + 1 until texts.size) {
                val a = texts[i].second.boundsInRoot; val c = texts[j].second.boundsInRoot
                val w = minOf(a.right, c.right) - maxOf(a.left, c.left); val h = minOf(a.bottom, c.bottom) - maxOf(a.top, c.top)
                if (w > 1f && h > 1f) problems += "'${texts[i].first}' overlaps '${texts[j].first}'"
            }
        }
        java.io.File(outDir, "tester-r2-7-ach-$size${if (long) "-long" else ""}-${"%g".format(scale)}x${if (dark) "-dark" else ""}.txt").writeText(log.toString())
        check(problems.isEmpty()) { "$size ${if (long) "long" else "short"} ${"%g".format(scale)}x${if (dark) " dark" else ""}:\n" + problems.joinToString("\n") }
    }

    private fun tester7Texts(): List<Triple<String, androidx.compose.ui.semantics.SemanticsNode, androidx.compose.ui.text.TextLayoutResult>> =
        compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes().mapNotNull { n ->
                if (!n.layoutInfo.isPlaced || n.size.width <= 0 || n.size.height <= 0) return@mapNotNull null
                val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                n.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(out)
                out.firstOrNull()?.let { Triple(it.layoutInput.text.text, n, it) }
            }

    @Test fun t7Ach2x1Short1x() = t7Achievements("2x1", false, 1f, false)
    @Test fun t7Ach2x1Short1xDark() = t7Achievements("2x1", false, 1f, true)
    @Test fun t7Ach2x1Short13x() = t7Achievements("2x1", false, 1.3f, false)
    @Test fun t7Ach2x1Short13xDark() = t7Achievements("2x1", false, 1.3f, true)
    @Test fun t7Ach2x1Long1x() = t7Achievements("2x1", true, 1f, false)
    @Test fun t7Ach2x1Long1xDark() = t7Achievements("2x1", true, 1f, true)
    @Test fun t7Ach2x1Long13x() = t7Achievements("2x1", true, 1.3f, false)
    @Test fun t7Ach2x1Long13xDark() = t7Achievements("2x1", true, 1.3f, true)
    @Test fun t7Ach2x2Short1x() = t7Achievements("2x2", false, 1f, false)
    @Test fun t7Ach2x2Short1xDark() = t7Achievements("2x2", false, 1f, true)
    @Test fun t7Ach2x2Short13x() = t7Achievements("2x2", false, 1.3f, false)
    @Test fun t7Ach2x2Short13xDark() = t7Achievements("2x2", false, 1.3f, true)
    @Test fun t7Ach2x2Long1x() = t7Achievements("2x2", true, 1f, false)
    @Test fun t7Ach2x2Long1xDark() = t7Achievements("2x2", true, 1f, true)
    @Test fun t7Ach2x2Long13x() = t7Achievements("2x2", true, 1.3f, false)
    @Test fun t7Ach2x2Long13xDark() = t7Achievements("2x2", true, 1.3f, true)

    /** The collection card at [scale]: the count grows to 16.5 dp and stays; "Suggested" is whole beside it, with the gap, or left out where there is no room. */
    private fun t7Collection(scale: Float, dark: Boolean) {
        val problems = mutableListOf<String>()
        val log = StringBuilder()
        atFontScale(scale) {
            val live = Live(home(focus = HomeViewModel.colKey("s:t:paper")))
            render({ live.state }, live, dark)
            live.state = collectionsHome(HomeViewModel.colKey("s:t:paper"))
            settle()
            compose.onRoot().captureRoboImage(File(outDir, "tester-r2-7-cards-${"%g".format(scale)}x${if (dark) "-dark" else ""}.png").path)
            val d = compose.density.density
            val texts = tester7Texts()
            val counts = texts.filter { Regex("\\d+ games?").matches(it.first) }
            val badges = texts.filter { it.first == "Suggested" }
            if (counts.isEmpty()) problems += "no game count is drawn"
            val wanted = minOf(11f * scale, 16.5f)
            for ((t, _, l) in counts) {
                log.append("'$t' ${"%.2f".format(dpOf(l))}dp\n")
                if (abs(dpOf(l) - wanted) > 0.1f) problems += "'$t' is drawn at ${"%.2f".format(dpOf(l))} dp, not ${"%.2f".format(wanted)}"
            }
            if (badges.isEmpty()) problems += "'Suggested' is left out on every card at ${"%g".format(scale)}x"
            for ((t, n, l) in badges) {
                log.append("'$t' ${"%.2f".format(dpOf(l))}dp\n")
                if (l.multiParagraph.maxIntrinsicWidth > l.size.width + 1.5f || (0 until l.lineCount).any { l.isLineEllipsized(it) }) problems += "'$t' is cut"
                if (scale > 1f && dpOf(l) < 11.9f) problems += "'$t' is drawn at ${"%.2f".format(dpOf(l))} dp, below 12 dp"
                // The count in the same row, just before the badge.
                val row = counts.filter { (_, cn, _) -> cn.boundsInRoot.right <= n.boundsInRoot.left + 1f && abs(cn.boundsInRoot.center.y - n.boundsInRoot.center.y) < 10 * d }
                    .maxByOrNull { it.second.boundsInRoot.right }
                if (row == null) { problems += "'$t' has no count beside it"; continue }
                val gap = (n.boundsInRoot.left - row.second.boundsInRoot.right) / d
                log.append("gap count->badge ${"%.2f".format(gap)} dp\n")
                // The row's 8 dp, plus the badge's 8 dp side padding; 4 + 4 above 1.3x. A little tolerance for text bounds.
                val expect = if (scale > 1.3f) 8f else 16f
                if (abs(gap - expect) > 1.5f) problems += "gap between count and badge is ${"%.1f".format(gap)} dp, not ${expect} dp"
            }
        }
        java.io.File(outDir, "tester-r2-7-cards-${"%g".format(scale)}x${if (dark) "-dark" else ""}.txt").writeText(log.toString())
        check(problems.isEmpty()) { "${"%g".format(scale)}x${if (dark) " dark" else ""}:\n" + problems.joinToString("\n") }
    }

    @Test fun t7Cards1x() = t7Collection(1f, false)
    @Test fun t7Cards1xDark() = t7Collection(1f, true)
    @Test fun t7Cards13x() = t7Collection(1.3f, false)
    @Test fun t7Cards13xDark() = t7Collection(1.3f, true)

    // ---- The new look, the reviewer's first pass: art, state marks and the picker popups ---------------

    private fun pixels(name: String): Bitmap {
        val file = File(outDir, "$name.png")
        compose.onRoot().captureRoboImage(file.path)
        return android.graphics.BitmapFactory.decodeFile(file.path)
    }

    /** A clock (focused), a clock at rest and a game, one place each. */
    private fun threeTiles(edit: BoardEdit?): HomeUiState {
        val tiles = listOf(BoardTile(1, Board.CLOCK, "", "1x1"), BoardTile(2, Board.CLOCK, "", "1x1"), BoardTile(3, Board.GAME, game("gc", "Coral Drift").uri, "1x1"))
        return withBoard(HomeViewModel.boardKey(1)).copy(board = sampleBoard.copy(tiles = Board.normalize(tiles, 6, 3), edit = edit))
    }

    /** The bounds of the board tile [places] to the right of the focused one. */
    private fun tileBeside(places: Int): androidx.compose.ui.geometry.Rect {
        val first = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
        val all = compose.onAllNodes(androidx.compose.ui.test.isFocusable()).fetchSemanticsNodes().map { it.boundsInRoot }
        return all.filter { kotlin.math.abs(it.center.y - first.center.y) < 20f && it.left > first.right - 20f }.sortedBy { it.left }[places - 1]
    }

    /** The pixels [depth] px inside each side of [r], along its middle third: top, bottom, left, right. */
    private fun sides(shot: Bitmap, r: androidx.compose.ui.geometry.Rect, depth: Int): List<List<Int>> {
        val xs = (r.left + r.width / 3).toInt()..(r.right - r.width / 3).toInt()
        val ys = (r.top + r.height / 3).toInt()..(r.bottom - r.height / 3).toInt()
        val left = kotlin.math.round(r.left).toInt(); val top = kotlin.math.round(r.top).toInt()
        val right = kotlin.math.round(r.right).toInt(); val bottom = kotlin.math.round(r.bottom).toInt()
        return listOf(
            xs.map { shot.getPixel(it, top + depth) }, xs.map { shot.getPixel(it, bottom - 1 - depth) },
            ys.map { shot.getPixel(left + depth, it) }, ys.map { shot.getPixel(right - 1 - depth, it) },
        )
    }

    private fun near(pixel: Int, colour: Int) = kotlin.math.abs(android.graphics.Color.red(pixel) - android.graphics.Color.red(colour)) <= 6 &&
        kotlin.math.abs(android.graphics.Color.green(pixel) - android.graphics.Color.green(colour)) <= 6 &&
        kotlin.math.abs(android.graphics.Color.blue(pixel) - android.graphics.Color.blue(colour)) <= 6

    private fun gameOutlineIsWhole(dark: Boolean) {
        render({ threeTiles(null) }, NoActions, dark)
        val shot = pixels("newlook-board-art-outline${if (dark) "-dark" else ""}")
        val theme = spec.resolve(dark)
        val colour = android.graphics.Color.parseColor(theme.systemColors.getValue("gc"))
        val r = tileBeside(2)
        // 2 dp at 2x: all four of its pixel rows, on all four sides, the lip and the rim nowhere over it.
        for (depth in 0..3) sides(shot, r, depth).forEachIndexed { side, line ->
            val wrong = line.count { !near(it, colour) }
            assertTrue("side $side, $depth px in: $wrong of ${line.size} are not the console's colour (${Integer.toHexString(line.first())})", wrong == 0)
        }
    }

    @Test fun newLookGameTileOutlineIsOverNothing() = gameOutlineIsWhole(false)
    @Test fun newLookGameTileOutlineIsOverNothingDark() = gameOutlineIsWhole(true)

    private fun dashesAreOverTheLip(dark: Boolean) {
        render({ threeTiles(BoardEdit(sticky = true)) }, NoActions, dark)
        val shot = pixels("newlook-board-arranging-lip${if (dark) "-dark" else ""}")
        // 3 px in is inside the 2 dp lip at the foot: the dashed line shows there on every side, as dashes and gaps.
        sides(shot, tileBeside(1), 3).forEachIndexed { side, line ->
            val reds = line.map { android.graphics.Color.red(it) }
            assertTrue("side $side shows no dashes: ${reds.min()}..${reds.max()}", reds.max() - reds.min() >= 40)
        }
    }

    @Test fun newLookArrangingDashesShowOnEverySide() = dashesAreOverTheLip(false)
    @Test fun newLookArrangingDashesShowOnEverySideDark() = dashesAreOverTheLip(true)

    /** Y on a game: the emulator picker takes focus, B closes it, and focus is back on the game. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun newLookEmulatorPickerGivesFocusBack() {
        var state by mutableStateOf(home(focus = HomeViewModel.KEY_HERO))
        var dismissed = 0
        val options = listOf(EmulatorOption(EmulatorChoice("one"), "First emulator", true), EmulatorOption(EmulatorChoice("two"), "Second emulator", true))
        render({ state }, NoActions) {
            state.picker?.let { p -> EmulatorPickerDialog(p, {}, { dismissed++; state = state.copy(picker = null) }) }
        }
        val before = compose.onNode(isFocused()).fetchSemanticsNode().id
        state = state.copy(heroFocus = null, picker = EmulatorPicker(game("gc", "Coral Drift"), options))
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "newlook-picker-over-home.png").path)
        assertTrue("the first emulator has focus", focusedWords() == "First emulator")
        press(Key.ButtonB)
        assertTrue("B closed it", dismissed == 1 && state.picker == null)
        assertTrue("focus is back on the game", compose.onNode(isFocused()).fetchSemanticsNode().id == before)
    }

    /** Select on a game, then B: the menu closes and focus is on the same game, not another of its list. */
    private fun menuGivesFocusBack(start: HomeUiState) {
        render({ start }, NoActions)
        val before = compose.onNode(isFocused()).fetchSemanticsNode().id
        press(Key.ButtonSelect)
        compose.onNode(androidx.compose.ui.test.hasTestTag("popup")).assertExists()
        press(Key.ButtonB)
        assertTrue("focus is back on the game", compose.onNode(isFocused()).fetchSemanticsNode().id == before)
    }

    @Test fun newLookSelectMenuGivesFocusBackToAPinnedGame() {
        val pinned = lib.first().second.take(5).map { game(lib.first().first, it.first) }
        menuGivesFocusBack(home(focus = HomeViewModel.pinKey(pinned[3]), pinned = pinned))
    }

    @Test fun newLookSelectMenuGivesFocusBackToAGameInTheGrid() {
        val games = lib.flatMap { (system, all) -> all.map { game(system, it.first) } }.take(12)
        menuGivesFocusBack(home(focus = HomeViewModel.gridKey(games[7])).copy(view = app.wiis.launcher.home.HomeView.InSystem("gba"), viewGames = games))
    }

    // ---- Tester: the dock picker on the real Home -----------------------------------------------------

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    private fun dockPickerOnHome(current: Int, close: Key) {
        val many = (1..30).map { AppEntry("App $it", android.content.ComponentName("sample.app$it", "sample.Main"), android.os.Process.myUserHandle()) }
        var state by mutableStateOf(home(focus = HomeViewModel.dockKey(0)).copy(dock = listOf(many[current])))
        var chosen: String? = null
        render({ state }, NoActions) {
            state.dockPicker?.let { p ->
                DockPickerDialog(p, state.dock.getOrNull(p.slot), { chosen = it.label; state = state.copy(dockPicker = null) }, { state = state.copy(dockPicker = null) })
            }
        }
        fun where() = compose.onAllNodes(isFocused()).fetchSemanticsNodes().joinToString { n ->
            "\"" + n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text } +
                "\" " + n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription).orEmpty() + " at " + n.boundsInRoot
        }
        val spot = where()
        state = state.copy(dockPicker = DockPicker(0, many))
        settle()
        val inPopup = compose.onAllNodes(isFocused() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("popup"))).fetchSemanticsNodes().size
        compose.onRoot().captureRoboImage(File(outDir, "tester-dock-picker-home-$current.png").path)
        assertTrue("focus is in the picker (current app is number ${current + 1}); focus is ${where()}", inPopup == 1)
        press(close)
        assertTrue("the picker closed", state.dockPicker == null)
        compose.onRoot().captureRoboImage(File(outDir, "tester-dock-picker-after-$current.png").path)
        assertTrue("focus was $spot; after closing it is ${where()}", where() == spot)
    }

    @Test fun testerDockPickerGivesFocusBackAfterB() = dockPickerOnHome(0, Key.ButtonB)
    @Test fun testerDockPickerGivesFocusBackAfterPicking() = dockPickerOnHome(0, Key.ButtonA)
    @Test fun testerDockPickerHasFocusWhenTheAppIsFarDown() = dockPickerOnHome(27, Key.ButtonB)

    // ---- Tester: every popup gives focus back to the very item, from each kind of item ----------------

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun testerEveryPopupGivesFocusBackFromEveryKindOfItem() = focusBackMatrix(false)

    /** The same with motion off, where the quick panel goes at once. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun testerEveryPopupGivesFocusBackWithMotionOff() = focusBackMatrix(true)

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    private fun focusBackMatrix(motionOff: Boolean) {
        val pinned = lib.first().second.take(5).map { game(lib.first().first, it.first) }
        val games = lib.flatMap { (system, all) -> all.map { game(system, it.first) } }.take(12)
        val dock = listOf("Music", "Camera", "Files").map { app(it) }
        val starts = linkedMapOf(
            "hero" to home(focus = HomeViewModel.KEY_HERO),
            "system" to home(focus = HomeViewModel.sysKey("nds")),
            "pinned" to home(focus = HomeViewModel.pinKey(pinned[3]), pinned = pinned),
            "dock app 2" to home(focus = HomeViewModel.dockKey(2)).copy(dock = dock),
            "nav" to home(focus = HomeViewModel.navKey(Section.Apps)),
            "collection" to collectionsHome(HomeViewModel.colKey(sampleCollections[1].id)),
            "game in a system" to home(focus = HomeViewModel.gridKey(games[7])).copy(view = app.wiis.launcher.home.HomeView.InSystem("gba"), viewGames = games),
            "board clock" to withBoard(boardKey(Board.CLOCK)),
            "board random" to withBoard(boardKey(Board.RANDOM)),
            "board app" to withBoard(boardKey(Board.APP, app("Music").key)),
        )
        val live = Live(starts.getValue("hero"))
        render({ live.state }, live, motionOff = motionOff)
        fun at() = compose.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.id to it.boundsInRoot }
        fun popups() = compose.onAllNodes(androidx.compose.ui.test.hasTestTag("popup")).fetchSemanticsNodes().size
        val wrong = mutableListOf<String>()
        var token = 900L
        for ((name, start) in starts) {
            live.state = start.copy(heroFocus = start.heroFocus?.let { HeroFocus(it.key, token++) })
            settle()
            val before = at()
            if (before.size != 1) { wrong += "$name: ${before.size} focused at the start"; continue }
            press(Key.ButtonSelect)
            // Select on a tab opens Settings, not a menu.
            if (name == "nav") press(Key.ButtonB) else if (popups() == 0) wrong += "$name: Select opened no menu" else {
                press(Key.ButtonB); settle()
                if (popups() != 0) wrong += "$name: B left the menu open"
                if (at() != before) wrong += "$name after the Select menu: $before now ${at()}"
            }
            live.state = start.copy(heroFocus = start.heroFocus?.let { HeroFocus(it.key, token++) })
            settle()
            val again = at()
            compose.onNode(isFocused()).performKeyInput { keyDown(Key.ButtonStart) }
            repeat(15) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
            compose.onNode(isFocused()).performKeyInput { keyUp(Key.ButtonStart) }
            settle()
            val opened = compose.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.id } != again.map { it.first }
            if (!opened) wrong += "$name: holding Start opened nothing" else {
                press(Key.ButtonB); settle()
                if (at() != again) wrong += "$name after the quick panel: $again now ${at()}"
            }
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    // ---- Every animated close gives focus back: Settings shrinking into the pill, with motion on ------

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    private fun settingsGiveFocusBack(motionOff: Boolean) {
        val pinned = lib.first().second.take(5).map { game(lib.first().first, it.first) }
        val live = Live(home(focus = HomeViewModel.pinKey(pinned[3]), pinned = pinned))
        render({ live.state }, live, motionOff = motionOff)
        fun at() = compose.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.id to it.boundsInRoot }
        val before = at()
        // Opened as the bottom screen does it: the view model's route appears, no key on the top screen.
        live.state = live.state.copy(settings = app.wiis.launcher.settings.SettingsRoute())
        settle()
        live.state = live.state.copy(settings = null)
        settle()
        assertTrue("$before, now ${at()}", at() == before)
    }

    @Test fun newLookSettingsFromTheBottomScreenGiveFocusBack() = settingsGiveFocusBack(false)
    @Test fun newLookSettingsFromTheBottomScreenGiveFocusBackWithMotionOff() = settingsGiveFocusBack(true)

    // ---- The ring's line along the dock, and the console drawing beside a page's title ------------

    private fun dockRing(name: String, dark: Boolean): Int {
        render({ home(focus = HomeViewModel.dockKey(0)) }, NoActions, dark)
        val bounds = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
        val file = File(outDir, "$name.png")
        compose.onRoot().captureRoboImage(file.path)
        return android.graphics.BitmapFactory.decodeFile(file.path).getPixel(bounds.left.toInt() - 1, bounds.center.y.toInt())
    }

    @Test fun newLookDockRingHasItsLine() = assertEquals(0xFF23212D.toInt(), dockRing("newlook-ring-dock", false))
    @Test fun newLookDockRingDarkHasNoLine() = assertNotEquals(0xFF23212D.toInt(), dockRing("newlook-ring-dock-dark", true))

    private fun systemPage(id: String, name: String, dark: Boolean) {
        val games = lib.first().second.map { game(lib.first().first, it.first) }
        shoot(name, home(focus = HomeViewModel.gridKey(games.first())).copy(view = HomeView.InSystem(id), viewGames = games), dark)
    }

    @Test fun newLookPageTitleDrawing() = systemPage("gc", "newlook-title-gc", false)
    @Test fun newLookPageTitleDrawingDark() = systemPage("gc", "newlook-title-gc-dark", true)

    // ---- Tester, review fixes: what a screen reader gets, and pickers that do not grow --------------

    private fun popupNodes() = compose.onAllNodes(androidx.compose.ui.test.hasTestTag("popup")).fetchSemanticsNodes()

    /** Every text or description a screen reader could reach that is not inside a popup. */
    private fun readableOutsidePopups(): List<String> {
        val found = mutableListOf<String>()
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
            if (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) == "popup") return
            if (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.PaneTitle) != null) return
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.forEach { found += it.text }
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.forEach { found += it }
            n.children.forEach(::walk)
        }
        // The merged tree, as a screen reader gets it: what clearAndSetSemantics drops is not in it.
        walk(compose.onRoot().fetchSemanticsNode())
        return found
    }

    private fun paneTitles() = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.PaneTitle))
        .fetchSemanticsNodes().map { it.config[androidx.compose.ui.semantics.SemanticsProperties.PaneTitle] }

    private fun check(wrong: MutableList<String>, name: String, title: String) {
        val titles = paneTitles()
        if (titles != listOf(title)) wrong += "$name: pane titles $titles, wanted $title"
        val outside = readableOutsidePopups()
        if (outside.isNotEmpty()) wrong += "$name: readable behind the popup: ${outside.take(12)} (${outside.size})"
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun testerEveryHomePopupIsNamedAndHidesWhatIsBehind() {
        val dock = listOf("Music", "Camera", "Files").map { app(it) }
        val start = home(focus = HomeViewModel.KEY_HERO).copy(dock = dock)
        val live = Live(start)
        render({ live.state }, live, over = {
            live.state.picker?.let { p -> app.wiis.launcher.home.EmulatorPickerDialog(p, {}, {}) }
            live.state.dockPicker?.let { p -> DockPickerDialog(p, dock[0], {}, {}) }
        })
        val wrong = mutableListOf<String>()
        assertTrue("the control: Home itself can be read", readableOutsidePopups().contains("Music") || readableOutsidePopups().size > 3)
        val hero = compose.onNode(isFocused()).fetchSemanticsNode()
        press(Key.ButtonSelect)
        val menuTitle = paneTitles().firstOrNull().orEmpty()
        check(wrong, "Select menu", menuTitle)
        assertTrue("the menu is named for the game", menuTitle.isNotEmpty() && menuTitle != "Wii-s")
        compose.onNodeWithText("Add to collection").performClick(); settle()
        check(wrong, "Add to collection", "Add to collection")
        compose.onNodeWithText("New collection").performClick(); settle()
        check(wrong, "Name entry", "New collection")
        press(Key.ButtonB)
        assertTrue("name entry closed", popupNodes().isEmpty())
        assertTrue("Home can be read again once the popup is gone", readableOutsidePopups().size > 3)
        compose.onNode(isFocused()).performKeyInput { keyDown(Key.ButtonStart) }
        repeat(15) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onNode(isFocused()).performKeyInput { keyUp(Key.ButtonStart) }
        settle()
        check(wrong, "Quick settings", "Quick settings")
        press(Key.ButtonB)
        live.state = live.state.copy(dockPicker = DockPicker(0, dock)); settle()
        if (paneTitles() != listOf("App for this spot")) wrong += "Dock picker: pane titles ${paneTitles()}"
        live.state = live.state.copy(dockPicker = null); settle()
        val g = lib.first().let { game(it.first, it.second.first().first) }
        live.state = live.state.copy(picker = app.wiis.launcher.home.EmulatorPicker(g, listOf(app.wiis.launcher.home.EmulatorOption(app.wiis.emulator.EmulatorChoice("e1"), "Emulator 1", true)))); settle()
        if (paneTitles() != listOf("Play ${g.title} with\u2026")) wrong += "Emulator picker: pane titles ${paneTitles()}"
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    /**
     * Moves through a picker with the D-pad. The ring is drawn with the thing it is round, so a grown row, cell or
     * Cancel pushes it out: unfocused bounds plus the ring's gap and width (4 dp, 8 px) is where its sides must be.
     * Pixels, not semantics bounds, which do not include the scale.
     */
    private fun noGrowth(wrong: MutableList<String>, name: String, keys: List<Key>) {
        val seen = mutableSetOf<Int>()
        fun note(step: Int) {
            val f = compose.onAllNodes(isFocused()).fetchSemanticsNodes().singleOrNull() ?: run { wrong += "$name step $step: no one focus"; return }
            seen += f.id
            val file = File(outDir, "tester-picker-growth.png")
            compose.onRoot().captureRoboImage(file.path)
            val bmp = android.graphics.BitmapFactory.decodeFile(file.path)
            val b = f.boundsInRoot
            fun mint(x: Int, y: Int) = bmp.getPixel(x, y).let { kotlin.math.abs(android.graphics.Color.red(it) - 0x3F) < 24 && kotlin.math.abs(android.graphics.Color.green(it) - 0xD3) < 24 && kotlin.math.abs(android.graphics.Color.blue(it) - 0x9A) < 24 }
            val y = b.center.y.toInt()
            val left = (b.left.toInt() - 40..b.left.toInt()).firstOrNull { mint(it, y) }
            val right = (b.right.toInt() + 39 downTo b.right.toInt()).firstOrNull { mint(it, y) }
            if (left == null || right == null) wrong += "$name step $step: no ring beside $b"
            else if (b.left - left > 9.5f || right + 1 - b.right > 9.5f) wrong += "$name step $step: the ring stands ${b.left - left} px left and ${right + 1 - b.right} px right of $b (8 unless grown)"
        }
        note(0)
        keys.forEachIndexed { i, k -> press(k); note(i + 1) }
        if (seen.size < 4) wrong += "$name: the D-pad reached only ${seen.size} things"
    }

    private fun emulatorFocus(dark: Boolean) {
        val g = lib.first().let { game(it.first, it.second.first().first) }
        val options = (1..3).map { app.wiis.launcher.home.EmulatorOption(app.wiis.emulator.EmulatorChoice("e$it"), "Emulator $it", true) }
        var picker by mutableStateOf<app.wiis.launcher.home.EmulatorPicker?>(null)
        render({ home(focus = HomeViewModel.KEY_HERO) }, NoActions, dark, over = {
            picker?.let { p -> app.wiis.launcher.home.EmulatorPickerDialog(p, {}, {}) }
        })
        picker = app.wiis.launcher.home.EmulatorPicker(g, options); settle()
        val suffix = if (dark) "-dark" else ""
        compose.onRoot().captureRoboImage(File(outDir, "tester-picker-emulator-row$suffix.png").path)
        val wrong = mutableListOf<String>()
        noGrowth(wrong, "emulator picker", listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.DirectionUp))
        press(Key.DirectionDown)
        compose.onRoot().captureRoboImage(File(outDir, "tester-picker-emulator-cancel$suffix.png").path)
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun testerEmulatorPickerDoesNotGrowOnFocus() = emulatorFocus(false)
    @Test fun testerEmulatorPickerDoesNotGrowOnFocusDark() = emulatorFocus(true)

    private fun dockFocus(dark: Boolean) {
        val many = (1..8).map { AppEntry("App $it", android.content.ComponentName("sample.app$it", "sample.Main"), android.os.Process.myUserHandle()) }
        var picker by mutableStateOf<DockPicker?>(null)
        render({ home(focus = HomeViewModel.KEY_HERO) }, NoActions, dark, over = {
            picker?.let { p -> DockPickerDialog(p, many[0], {}, {}) }
        })
        picker = DockPicker(0, many); settle()
        val suffix = if (dark) "-dark" else ""
        compose.onRoot().captureRoboImage(File(outDir, "tester-picker-dock-cell$suffix.png").path)
        val box = popupNodes().single().boundsInRoot
        val cells = compose.onAllNodes(androidx.compose.ui.test.isFocusable() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("popup")))
            .fetchSemanticsNodes().map { it.boundsInRoot }
        val cancel = compose.onNodeWithText("Cancel").fetchSemanticsNode().boundsInRoot
        assertEquals("cells start 18 dp in", box.left + 36f, cells.minOf { it.left }, 2f)
        assertEquals("cells end 18 dp in", box.right - 36f, cells.maxOf { it.right }, 2f)
        assertEquals("Cancel ends where they end", box.right - 36f, cancel.right, 2f)
        val wrong = mutableListOf<String>()
        noGrowth(wrong, "dock picker", listOf(Key.DirectionRight, Key.DirectionRight, Key.DirectionDown, Key.DirectionLeft, Key.DirectionDown, Key.DirectionDown))
        compose.onRoot().captureRoboImage(File(outDir, "tester-picker-dock-end$suffix.png").path)
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun testerDockPickerDoesNotGrowOnFocus() = dockFocus(false)
    @Test fun testerDockPickerDoesNotGrowOnFocusDark() = dockFocus(true)
}
