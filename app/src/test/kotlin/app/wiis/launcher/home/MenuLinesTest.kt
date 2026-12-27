package app.wiis.launcher.home

import android.content.ComponentName
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.TILE_ICON_PATHS
import app.wiis.emulator.Game
import app.wiis.system.AppEntry
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Every Select menu, whatever has focus: each line has its own icon and none ends in "…". */
@RunWith(AndroidJUnit4::class)
class MenuLinesTest {
    private val actions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(HeroActions::class.java)) { _, _, _ -> null } as HeroActions
    private val game = Game("sample:nds/a", "sample", "A", "A", "a.rom", "nds", 1)
    private val mine = CollectionEntry("c:1", "Mine", listOf(game), suggested = false)
    private val series = CollectionEntry("s:a", "A series", listOf(game), suggested = true)

    private val app by lazy { AppEntry("Browser", ComponentName("a.b", "a.b.Main"), Process.myUserHandle()) }

    private fun lines(f: Focused, state: HomeUiState = HomeUiState()) = menuFor(f, state, actions, {}, {}, {}, {}, {}, {})

    private fun tile(kind: String, ref: String = "") = BoardTile(1, kind, ref, Board.sizesFor(kind).first())

    @Test fun everyLineHasAnIconAndNoEllipsis() {
        val inCollection = HomeUiState(view = HomeView.InCollection(mine.id), collections = listOf(mine))
        val kinds = listOf(Board.CLOCK, Board.RANDOM, Board.ACHIEVEMENTS, Board.HTML, Board.SHORTCUT, Board.ANDROID, Board.COLLECTION)
        val menus = listOf(
            lines(Focused.Hero(game)), lines(Focused.InGrid(game), inCollection), lines(Focused.Collection(mine)),
            lines(Focused.Collection(series)), lines(Focused.Cell(0, 0)), lines(Focused.None),
            lines(Focused.Pinned(game)), lines(Focused.System(SystemEntry("nds", "Nintendo DS", 1))),
            lines(Focused.DockApp(app), HomeUiState(dock = listOf(app))), lines(Focused.AppTile(app)),
            lines(Focused.Tile(tile(Board.APP, "1"), app = app)), lines(Focused.Tile(tile(Board.GAME, "1"), game = game)),
        ) + kinds.map { lines(Focused.Tile(tile(it, "1"), game = game.takeIf { _ -> it == Board.RANDOM }, collection = mine)) }
        for (entry in menus.flatten()) {
            assertTrue("no icon for '${entry.label}': ${entry.icon}", entry.icon == "apps" || entry.icon in TILE_ICON_PATHS)
            assertTrue("'${entry.label}' ends in an ellipsis", "…" !in entry.label)
        }
        assertEquals("apps", menus[8].single { it.label == "Change app" }.icon)
        assertEquals("Remove from Mine", menus[1].single { it.icon == "collectionRemove" }.label)
    }
}
