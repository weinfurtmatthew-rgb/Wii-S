@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package app.wiis.launcher.screenshots

import android.content.ComponentName
import android.graphics.Bitmap
import android.os.Process
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.emulator.ra.RaRecent
import app.wiis.launcher.home.Board
import app.wiis.launcher.home.BoardTile
import app.wiis.launcher.home.BoardUi
import app.wiis.launcher.home.LocalWidgetRenderers
import app.wiis.launcher.home.WidgetName
import app.wiis.launcher.home.WidgetNote
import app.wiis.launcher.home.WidgetPaths
import app.wiis.launcher.home.WidgetRenderers
import app.wiis.launcher.home.CollectionEntry
import app.wiis.launcher.home.HeroFocus
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.RecentUnlocks
import app.wiis.launcher.home.Section
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import app.wiis.system.DeviceStatus
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every kind of tile below Home, in every state, with short and very long words, with and without
 * art, in every size it comes in, and every kind of collection card, at 1x and 1.3x (the most Wii-S grows
 * its text to).
 * A line of text is never cut by its box or its tile, broken inside a word or drawn over another,
 * and ends in "…" only where DESIGN.md says so: a name too long even at its smallest. Every unlock
 * shown has its title, and no caption is larger than the name or value beside it.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class EveryTileTextTest {
    @get:Rule val compose = createComposeRule()

    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    /** Names that may end in "…", once set as small as they go. */
    private val tooLong = listOf(
        "Supercalifragilisticexpialidocious Anniversary",
        "Pneumonoultramicroscopicsilicovolcanoconiosis",
        "The Legend of the Long Game: A Very Extended Anniversary Collection Edition Deluxe",
    )
    private val names = listOf("Pac", "Lumen Island") + tooLong

    private var withArt = false
    private val images = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? =
            if (withArt) Bitmap.createBitmap(sizePx.coerceAtLeast(1), sizePx.coerceAtLeast(1), Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF4A78C8.toInt()) } else null
        override suspend fun icon(app: AppEntry): Bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF7A62D8.toInt()) }
    }

    private fun game(title: String) = Game("sample:nds/$title", "sample", title, title, "$title.rom", "nds", 1)
    private fun app(label: String) = AppEntry(label, ComponentName("sample.${label.filter { it.isLetter() }.lowercase()}", "sample.Main"), Process.myUserHandle())
    private val apps = listOf("Maps", "Play Store", "Files").map(::app) + tooLong.map(::app)

    private fun entry(id: String, name: String, count: Int, suggested: Boolean) =
        CollectionEntry(id, name, (1..count).map { game("Game $it") }, suggested)

    /** One page of the board: its tiles and what the whole page shares. */
    private class Page(val name: String, val tiles: List<Triple<String, String, String>>, val state: (HomeUiState) -> HomeUiState = { it })

    private fun specs(kind: String, refs: List<String>) = refs.flatMap { ref -> Board.sizesFor(kind).map { Triple(kind, ref, it) } }

    /** The tiles split so each page's fit the 6 x 3 places. */
    private fun pages(name: String, tiles: List<Triple<String, String, String>>, state: (HomeUiState) -> HomeUiState = { it }): List<Page> {
        val out = mutableListOf<MutableList<Triple<String, String, String>>>()
        for (tile in tiles) {
            val last = out.lastOrNull()
            if (last != null && fits(last + tile)) last += tile else out += mutableListOf(tile)
        }
        return out.mapIndexed { i, page -> Page("$name-$i", page, state) }
    }

    private fun laid(tiles: List<Triple<String, String, String>>) =
        Board.normalize(tiles.mapIndexed { i, (kind, ref, size) -> BoardTile(700 + i, kind, ref, size) }, 6, 3)

    private fun fits(tiles: List<Triple<String, String, String>>) = Board.layout(laid(tiles), 6, 3).let { placed -> placed.size == tiles.size && placed.all { it.w to it.h == Board.cells(it.tile.size) && it.row + it.h <= 3 } }

    private fun boardPages(): List<Page> {
        val games = names.map(::game)
        fun recent(title: String, from: String) = RaRecent(1, title, "", 25, "1", 1, from, "Nintendo DS", "2026-11-20 18:04:11", true)
        val unlocks = listOf(
            "loading" to RecentUnlocks.Loading,
            "signin" to RecentUnlocks.NotSetUp,
            "failed" to RecentUnlocks.Failed("HTTP 503"),
            "failed-long" to RecentUnlocks.Failed("Unable to resolve host \"retroachievements.org\": No address associated with hostname"),
            "failed-huge" to RecentUnlocks.Failed("The server answered with something that is not a list of unlocks. ".repeat(5)),
            "none" to RecentUnlocks.Ready(emptyList()),
            "short" to RecentUnlocks.Ready(listOf(recent("Ok", "Pac"), recent("Second Wind", "Paper Pilots"), recent("First Flight", "Lumen Island"))),
            "long" to RecentUnlocks.Ready(tooLong.map { recent(it, it) }),
            // A word too long for any line: the fallback line shows, not the word broken.
            "failed-address" to RecentUnlocks.Failed("Failed to connect to retroachievements.org/[2606:4700:20::681a:f2a]:443"),
            "mixed" to RecentUnlocks.Ready(listOf(recent(tooLong[2], tooLong[2]), recent("Second Wind", tooLong[0]), recent("Third", "Sky Garden"))),
        )
        val out = mutableListOf<Page>()
        for (art in listOf(false, true)) {
            val tag = if (art) "art" else "noart"
            out += pages("game-$tag", specs(Board.GAME, games.map { it.uri }))
            for (g in games) {
                val n = names.indexOf(g.title)
                out += pages("picks-$tag-$n", specs(Board.RANDOM, listOf("")) + specs(Board.LAST_PLAYED, listOf(""))) { s ->
                    s.copy(hero = g, heroPlayedMillis = (123 * 60 + 45) * 60_000L, board = s.board.copy(random = g))
                }
            }
        }
        // (With no game at all the page below Home cannot be reached, so "Nothing played yet" is never seen.)
        out += pages("none-to-play", specs(Board.RANDOM, listOf("")) + specs(Board.GAME, listOf("gone")) + specs(Board.COLLECTION, listOf("gone")))
        out += pages("apps", specs(Board.APP, apps.map { it.key } + "gone/.Main"))
        out += pages("shortcuts", specs(Board.SHORTCUT, Board.SHORTCUTS + apps.map { "emu:${it.component.packageName}" } + "emu:gone"))
        out += pages("collections", specs(Board.COLLECTION, names.indices.map { "c:$it" }))
        out += pages("clock", specs(Board.CLOCK, listOf("")))
        // Widgets, as Wii-S's own words for them: the name of one not running, and its notes.
        out += pages("html", specs(Board.HTML, names + NOTE))
        out += pages("android", specs(Board.ANDROID, names.indices.map { "${900 + it}" } + "999")) { s ->
            s.copy(board = s.board.copy(widgetLabels = names.indices.associate { "${900 + it}" to names[it] }))
        }
        for ((tag, week) in listOf("empty" to emptyList(), "some" to listOf(3_600_000L, 0L, 7_200_000L, 60_000L, 9_000_000L, 0L, 0L), "huge" to List(7) { 23 * 3_600_000L + 59 * 60_000L })) {
            out += pages("week-$tag", specs(Board.WEEK, listOf(""))) { s -> s.copy(board = s.board.copy(week = week, today = 4)) }
        }
        for ((tag, state) in unlocks) {
            out += pages("ach-$tag", specs(Board.ACHIEVEMENTS, listOf(""))) { s -> s.copy(board = s.board.copy(achievements = state)) }
        }
        return out
    }

    private fun boardState(page: Page): HomeUiState {
        val games = names.map(::game)
        val tiles = laid(page.tiles)
        val base = HomeUiState(
            section = Section.Games,
            library = LibraryStatus.Ready,
            games = games,
            apps = apps,
            // Home needs a game to jump back into, or there is no page below it.
            hero = games.first(),
            collections = names.mapIndexed { i, n -> entry("c:$i", n, listOf(1, 4, 999)[i % 3], false) },
            board = BoardUi(tiles = tiles, cols = 6, rows = 3, games = games.associateBy { it.uri }),
            // The last tile holds focus: a focused tile is drawn lifted, so the others are measured flat.
            heroFocus = HeroFocus(HomeViewModel.boardKey(tiles.last { !Board.isGap(it) }.id), 1L),
        )
        return page.state(base)
    }

    private fun cardPages(): List<Pair<String, HomeUiState>> = listOf(false, true).map { suggested ->
        val cards = names.mapIndexed { i, n -> entry("c:$i", n, listOf(1, 4, 12)[i % 3], suggested) } +
            listOf(entry("c:a", "Tiny", 2, true), entry("c:b", "Island and Lantern", 3, suggested), entry("c:c", "Favourites", 999, suggested))
        "cards-${if (suggested) "suggested" else "kept"}" to HomeUiState(
            section = Section.Collections,
            library = LibraryStatus.Ready,
            games = names.map(::game),
            collections = cards,
            heroFocus = HeroFocus(HomeViewModel.colKey("c:0"), 1L),
        )
    }

    private fun settle() = repeat(12) { compose.mainClock.advanceTimeBy(150); compose.waitForIdle(); Thread.sleep(10) }

    private var shown by mutableStateOf<HomeUiState?>(null)

    private fun start() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            val state = shown
            if (ready && state != null) {
                WiisTheme(spec = ThemeSpec().resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    val widgets = WidgetRenderers(
                        html = { ref, _, _, modifier -> if (ref == NOTE) WidgetNote("Choose your widgets folder in Wii-S settings → Widgets.", modifier) else WidgetName("code", WidgetPaths.name(ref)) },
                        android = { id, _ -> if (state.board.widgetLabels["$id"] == null) WidgetNote("This widget is gone. Remove the tile, then add it again.", androidx.compose.ui.Modifier) else WidgetName("widget", state.board.widgetLabels.getValue("$id")) },
                    )
                    CompositionLocalProvider(LocalImageSource provides images, LocalSettingsMotion provides MotionLevel.Off, LocalWidgetRenderers provides widgets) {
                        // A new screen for each page, so nothing is left over from the last one.
                        androidx.compose.runtime.key(state) {
                            HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), NoActions) { _, _ -> }
                        }
                    }
                }
            }
        }
    }

    /** Wii-S's own words for a tile, which must be drawn (not left out) on every tile that has them to say. */
    private val always = listOf("App not installed", "Emulator not installed", "Game not found", "Collection not found", "No games yet", "Android settings", "Nothing unlocked in the last 30 days", "Press A to sign in",
        "RetroAchievements", "Sign in to RetroAchievements", "Press A to set it up in Wii-S settings.", "Couldn't load achievements.", "Recent achievements", "App", "Emulator", "Everything else", "Nothing yet", "This week", "Loading…")

    /** A tile's small lines: none may be set larger than a name or value on the same tile. */
    private val captions = Regex("Random|Last played|Played .*|(Last played · )?Played .*|This week|Collection|\\d+ games?|Recent achievements|Unlocks|Latest achievement|.* · \\d+ pts|App|Emulator|Everything else")

    private fun check(page: String, state: HomeUiState, scale: Float, wanted: Int, problems: MutableList<String>) {
        val unlocks = (state.board.achievements as? RecentUnlocks.Ready)?.items.orEmpty()
        val titles = names + unlocks.map { it.title }
        // The focused tile is drawn lifted: a little room for it.
        val lifted = compose.onAllNodes(androidx.compose.ui.test.isFocused()).fetchSemanticsNodes().map { it.boundsInRoot }
        val tiles = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
        val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
            .mapNotNull { n ->
                if (!n.layoutInfo.isPlaced) return@mapNotNull null
                val out = mutableListOf<TextLayoutResult>()
                n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
                val l = out.firstOrNull() ?: return@mapNotNull null
                if (l.layoutInput.text.text.isEmpty()) return@mapNotNull null
                val centre = n.positionInRoot.let { it.copy(it.x + n.size.width / 2f, it.y + n.size.height / 2f) }
                val tile = tiles.filter { it.contains(centre) }.minByOrNull { it.width * it.height } ?: return@mapNotNull null
                Triple(n, l, if (tile in lifted) tile.inflate(10 * compose.density.density) else tile)
            }
        val onPage = tiles.count { it.top > 60 * compose.density.density && it.bottom < 405 * compose.density.density }
        if (onPage < wanted) problems += "$page: $onPage of $wanted tiles are on screen"
        // The dock and the header are clickable too; the page's own tiles start under the header.
        val inPage = texts.filter { (_, _, tile) -> tile.top > 60 * compose.density.density && tile.bottom < 405 * compose.density.density }
        if (inPage.isEmpty()) problems += "$page: nothing is drawn"
        // Spoken but not drawn: one of Wii-S's own lines left out of its tile.
        val silent = compose.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.layoutInfo.isPlaced }
            .flatMap { it.config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription] }
        for (words in silent) if (words in always) problems += "$page: '$words' is left out"
        for ((node, l, tile) in inPage) {
            val text = l.layoutInput.text.text
            val at = "$page: '$text'"
            val bounds = node.boundsInRoot
            if (l.multiParagraph.height > l.size.height + 1.5f || bounds.height < l.size.height - 1.5f || bounds.width < l.size.width - 1.5f) {
                problems += "$at is cut: ${bounds.width} x ${bounds.height} of ${l.size.width} x ${l.multiParagraph.height} px"
            }
            if (bounds.left < tile.left - 1f || bounds.right > tile.right + 1f || bounds.top < tile.top - 1f || bounds.bottom > tile.bottom + 1f) problems += "$at runs out of its tile: $bounds in $tile"
            if (!l.layoutInput.softWrap && l.multiParagraph.intrinsics.maxIntrinsicWidth > l.size.width + 1.5f) problems += "$at is wider than its box"
            val ellipsis = (0 until l.lineCount).any { l.isLineEllipsized(it) } || (text.endsWith("…") && text != "Loading…")
            if (l.multiParagraph.didExceedMaxLines && !ellipsis) problems += "$at loses words with no ellipsis"
            if (ellipsis) {
                val start = text.removeSuffix("…")
                // Cut by CoverName (its own "…") or by the text itself: only a name too long at its smallest.
                // A cover with no art has its own rule (DESIGN.md): its name, in white, goes down to 12 sp, then ends in "…".
                val cover = l.layoutInput.style.color == androidx.compose.ui.graphics.Color.White && l.layoutInput.style.fontSize.value <= 12.05f
                // The achievements tile: an unlock's title is a name and, at 1x, its other lines keep their ellipsis.
                val unlockTitle = unlocks.any { it.title.startsWith(start) && it.title.length > 3 } && l.layoutInput.style.fontSize.value * scale <= 12.05f
                if (cover || unlockTitle || (scale == 1f && page.startsWith("ach-"))) Unit
                else if (tooLong.none { it.startsWith(start) }) problems += "$at ends in \"…\""
                else if (l.layoutInput.style.fontSize.value * scale > maxOf(12f, 12f * scale) + 0.1f) problems += "$at ends in \"…\" at ${l.layoutInput.style.fontSize.value * scale} dp, before it is set small"
            }
            for (i in 1 until l.lineCount) {
                val from = l.getLineStart(i)
                if (from > 0 && from < text.length && !text[from - 1].isWhitespace() && text[from - 1] != '-') problems += "$at is broken inside a word"
            }
        }
        fun isName(text: String) = text.length > 1 && titles.any { it == text || (text.endsWith("…") && it.startsWith(text.removeSuffix("…"))) }
        for ((tile, group) in inPage.groupBy { it.third }) {
            fun size(t: TextLayoutResult) = t.layoutInput.style.fontSize.value * scale
            // The week's total is the value its caption stands beside.
            val named = group.filter { val text = it.second.layoutInput.text.text; isName(text) || (page.startsWith("week-") && text != "This week" && text.length > 1) }
            val name = named.minOfOrNull { size(it.second) } ?: continue
            for ((_, l, _) in group) {
                val text = l.layoutInput.text.text
                if (!isName(text) && captions.matches(text) && size(l) > name + 0.05f) problems += "$page: '$text' at ${size(l)} dp is larger than the name beside it, $name dp, in $tile"
            }
        }
        // Every unlock shown has its title, and a tile with unlocks to list never shows its header alone.
        if (page.startsWith("ach-") && unlocks.isNotEmpty()) {
            val rows = compose.onAllNodes(androidx.compose.ui.test.hasTestTag("unlock"), useUnmergedTree = true).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
            val listing = laid(state.board.tiles.map { Triple(it.kind, it.ref, it.size) }).count { !Board.isGap(it) && Board.cells(it.size).first > 1 }
            if (rows.size < listing) problems += "$page: ${rows.size} unlocks on $listing tiles that list them"
            for (row in rows) {
                val shownTitle = inPage.any { (node, l, _) -> isName(l.layoutInput.text.text) && row.boundsInRoot.contains(node.boundsInRoot.center) }
                if (!shownTitle) problems += "$page: an unlock at ${row.boundsInRoot} has no title"
                // The words shown stand centred on the badge, which is centred in its row: a line left out takes no room.
                val words = inPage.map { it.first.boundsInRoot }.filter { row.boundsInRoot.contains(it.center) }
                if (words.isNotEmpty()) {
                    val off = ((words.minOf { it.top } + words.maxOf { it.bottom }) / 2 - row.boundsInRoot.center.y) / compose.density.density
                    if (kotlin.math.abs(off) > 1f) problems += "$page: an unlock's words are $off dp off its badge's centre"
                }
            }
        }
        for (i in inPage.indices) for (j in i + 1 until inPage.size) {
            val a = inPage[i].first.boundsInRoot
            val b = inPage[j].first.boundsInRoot
            val across = minOf(a.right, b.right) - maxOf(a.left, b.left)
            val down = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
            if (across > 1.5f && down > 1.5f) problems += "$page: '${inPage[i].second.layoutInput.text.text}' is over '${inPage[j].second.layoutInput.text.text}'"
        }
    }

    private fun run(scale: Float, list: List<Pair<String, HomeUiState>>, art: (String) -> Boolean) {
        RuntimeEnvironment.setFontScale(scale)
        try {
            val problems = mutableListOf<String>()
            start()
            for ((name, state) in list) {
                withArt = art(name)
                shown = state
                settle()
                compose.onRoot().captureRoboImage(File(outDir, "every-${"%g".format(scale).take(3)}x-$name.png").path)
                check(name, state, scale, state.board.tiles.count { !Board.isGap(it) }.takeIf { it > 0 } ?: state.collections.size, problems)
            }
            File(outDir, "every-${"%g".format(scale).take(3)}x-${list.first().first}.txt").writeText(problems.joinToString("\n"))
            check(problems.isEmpty()) { "$scale: ${problems.size} problems\n" + problems.distinct().take(60).joinToString("\n") }
        } finally {
            RuntimeEnvironment.setFontScale(1f)
        }
    }

    private fun board(scale: Float) = run(scale, boardPages().map { it.name to boardState(it) }) { it.contains("-art-") }
    private fun cards(scale: Float) = run(scale, cardPages().flatMap { (n, s) -> listOf("$n-noart" to s, "$n-art" to s) }) { it.endsWith("-art") }

    @Test fun everyTileAt1x() = board(1f)
    @Test fun everyTileAt13x() = board(1.3f)

    @Test fun everyCardAt1x() = cards(1f)
    @Test fun everyCardAt13x() = cards(1.3f)

    private companion object { const val NOTE = "note" }
}
