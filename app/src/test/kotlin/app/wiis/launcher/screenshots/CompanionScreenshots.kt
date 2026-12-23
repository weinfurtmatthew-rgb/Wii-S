package app.wiis.launcher.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisFonts
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.designsystem.LocalWiis
import app.wiis.emulator.Game
import app.wiis.emulator.ra.RaAchievement
import app.wiis.emulator.ra.RaCompletionEntry
import app.wiis.emulator.ra.RaGameProgress
import app.wiis.emulator.ra.RaResult
import app.wiis.launcher.companion.AchievementsPage
import app.wiis.launcher.companion.CompanionPage
import app.wiis.launcher.companion.CompanionPager
import app.wiis.launcher.companion.GameStatsPage
import app.wiis.launcher.companion.PageIcon
import app.wiis.launcher.companion.PlayFact
import app.wiis.launcher.companion.SystemDetailsPage
import app.wiis.launcher.companion.SystemStatsPage
import app.wiis.launcher.stats.GameStats
import app.wiis.launcher.stats.History
import app.wiis.launcher.stats.Played
import app.wiis.launcher.stats.SystemStats
import app.wiis.launcher.stats.Week
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The bottom screen's pages (538 × 468 dp) with sample stats and achievements. Run with -Pscreenshots. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class)
class CompanionScreenshots {
    @get:Rule val compose = createComposeRule()
    private val spec = ThemeSpec()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val min = 60_000L
    private val pages = listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements)

    private val now = 1_763_150_000_000L // Fri 14 Nov 2026, evening
    private val history = History(
        weeks = listOf(0, 0, 0, 0, 0, 0, 18, 25, 0, 30, 49, 70).map { it * min },
        weekSessions = listOf(0, 0, 0, 0, 0, 0, 1, 1, 0, 2, 2, 3),
        weekGames = listOf(0, 0, 0, 0, 0, 0, 1, 1, 0, 1, 1, 1),
        months = List(10) { 0L } + listOf(73 * min, 119 * min),
    )
    private val recent = listOf(23L, 17L, 12L, 17L).mapIndexed { i, m -> val start = now - (i * 26L + 3) * 3_600_000L; Played("sample:nds/Star Courier", "nds", start, start + m * min) }
    private val gameStats = GameStats(192 * min, 9, 21 * min, 51 * min, 1_759_400_000_000, now, Week(listOf(0, 35, 0, 0, 20, 15, 0).map { it * min }, 4), history, recent)
    private val sample = listOf(
        Triple("First Steps", "Finish the opening chapter", 78), Triple("Night Flight", "Make a delivery after dark", 52), Triple("Full Satchel", "Carry ten parcels at once", 41),
        Triple("No Detours", "Finish a route without stopping once", 18), Triple("Early Bird", "Deliver before sunrise", 63), Triple("Collector", "Find every stamp in one town", 27),
        Triple("Rain or Shine", "Deliver a parcel in a thunderstorm", 22), Triple("Long Haul", "Fly 1,000 km in total", 9), Triple("Perfect Week", "Seven days without a late parcel", 12),
        Triple("Postmaster", "Reach the top rank at the post office", 6), Triple("Secret Path", "Discover the hidden valley", 15), Triple("Completionist", "Unlock everything else", 3),
    )
    private val progress = RaGameProgress(1, "Star Courier", "Nintendo DS", null, sample.mapIndexed { i, (n, d, rate) ->
        RaAchievement(i, n, d, listOf(5, 10, 10, 25, 5, 10, 25, 50, 10, 25, 10, 50)[i], "b$i", i, if (i in listOf(0, 1, 4, 5, 10, 2)) String.format(java.util.Locale.US, "2026-11-%02d %02d:%02d:00", 10 - i % 9, 18 + i % 4, (i * 7) % 60) else null, null, numAwarded = rate * 2)
    }, numDistinctPlayers = 200)
    private val facts = listOf(
        PlayFact(PageIcon.Clock, "Total time", "3.2 h"), PlayFact(PageIcon.Play, "Sessions", "9"), PlayFact(PageIcon.Calendar, "Last played", "Today"),
    )
    private fun game(t: String, s: String) = Game("sample:$s/$t", "sample", t, t, "$t.rom", s, 1)

    @Test fun gameStats() = shoot("bottom-1-game-stats", 1) { GameStatsPage(gameStats, LocalWiis.current.systemColor("nds")) }
    @Test fun gameStatsDark() = shoot("bottom-2-game-stats-dark", 1, dark = true) { GameStatsPage(gameStats, LocalWiis.current.systemColor("nds")) }
    @Test fun gameAchievements() = shoot("bottom-3-game-achievements", 2) { AchievementsPage(RaResult.OfGame(progress), LocalWiis.current.systemColor("nds"), {}, {}, game("Star Courier", "nds"), facts = facts) }
    @Test fun gameAchievementsDark() = shoot("bottom-4-game-achievements-dark", 2, dark = true) { AchievementsPage(RaResult.OfGame(progress), LocalWiis.current.systemColor("nds"), {}, {}, game("Star Courier", "nds"), facts = facts) }
    @Test fun notSetUp() = shoot("bottom-5-not-set-up", 2) { AchievementsPage(RaResult.NotSetUp, LocalWiis.current.systemColor("nds"), {}, {}) }
    @Test fun systemDetails() = shoot("bottom-6-system-details", 0) { SystemDetailsPage("nds", "Nintendo DS", 6, 4, "melonDS") }
    @Test fun systemStats() = shoot("bottom-7-system-stats", 1) {
        SystemStatsPage(SystemStats(366 * min, 4, 6, listOf(game("Star Courier", "nds") to 192 * min, game("Puzzle Parade", "nds") to 95 * min, game("Garden Days", "nds") to 41 * min), gameStats.week, history.copy(weeks = history.weeks.map { it * 2 }, weekGames = listOf(0, 0, 0, 0, 0, 0, 2, 1, 0, 3, 2, 2)), 18, now), "Nintendo DS", LocalWiis.current.systemColor("nds"))
    }
    @Test fun systemAchievements() = shoot("bottom-8-system-achievements", 2) {
        AchievementsPage(
            RaResult.OfSystem("Nintendo DS", listOf(Triple("Star Courier", 6, "beaten-softcore"), Triple("Puzzle Parade", 12, "mastered"), Triple("Sky Mail", 7, null), Triple("Tiny Tactics", 2, null)).mapIndexed { i, (t, n, award) ->
                RaCompletionEntry(i, t, null, 18, "Nintendo DS", 12, n, 0, "2026-11-1${4 - i} 10:00:00", highestAwardKind = award)
            }),
            LocalWiis.current.systemColor("nds"), {}, {}, systemId = "nds",
            facts = listOf(PlayFact(PageIcon.Clock, "Total time", "6.1 h"), PlayFact(PageIcon.Games, "Games played", "4 of 6"), PlayFact(PageIcon.Calendar, "Last played", "Today")),
        )
    }

    @Test fun systemStatsWeek() = shoot("bottom-9-system-stats-week", 1, spec = ThemeSpec().let { it.copy(companion = it.companion.copy(chartRange = "week")) }) {
        SystemStatsPage(SystemStats(366 * min, 4, 6, listOf(game("Star Courier", "nds") to 192 * min, game("Puzzle Parade", "nds") to 95 * min, game("Garden Days", "nds") to 41 * min), gameStats.week, history, 18, now), "Nintendo DS", LocalWiis.current.systemColor("nds"))
    }

    // ---- Polish round 1: large text, long values, every state ----

    private val hour = 60 * min
    private val manyRecent = (0 until 8).map { i -> val start = now - (i * 26L + 3) * 3_600_000L; Played("sample:nds/Star Courier", "nds", start, start + (95 + i * 7) * min) }
    private val bigGame = gameStats.copy(totalMillis = 1234 * hour + 30 * min, sessions = 1234, averageMillis = hour, recent = manyRecent.take(6))
    private val bigSystem = SystemStats(
        1234 * hour, 128, 4000,
        listOf(game("The Extraordinarily Long Adventures of the Night Courier", "nds") to 612 * hour, game("Puzzle Parade", "nds") to 95 * min, game("Garden Days", "nds") to 41 * min),
        gameStats.week, history, 1800, now,
    )

    private fun tinted(id: String, content: @androidx.compose.runtime.Composable (Color) -> Unit): @androidx.compose.runtime.Composable () -> Unit = {
        val style = LocalWiis.current
        content(style.spec.readableOnGlass(if (id == "all") style.accent else style.systemColor(id)))
    }

    private fun statsShots(tag: String, dark: Boolean, scale: Float) {
        shoot("polish-stats-game-$tag", 1, dark, scale = scale, content = tinted("nds") { GameStatsPage(bigGame, it) })
    }

    @Test fun statsGameLarge13() = statsShots("1.3x-light", false, 1.3f)
    @Test fun statsGameLarge2() = statsShots("2x-light", false, 2f)
    @Test fun statsGameLarge2Dark() = statsShots("2x-dark", true, 2f)
    @Test fun statsGameBig() = statsShots("big-light", false, 1f)
    @Test fun statsConsole13() = shoot("polish-stats-console-1.3x", 1, scale = 1.3f, content = tinted("n64") { SystemStatsPage(bigSystem, "Nintendo 64", it) })
    @Test fun statsConsole2() = shoot("polish-stats-console-2x", 1, scale = 2f, content = tinted("wii") { SystemStatsPage(bigSystem, "Wii", it) })
    @Test fun statsAllDark() = shoot("polish-stats-all-dark", 1, dark = true, content = tinted("all") { SystemStatsPage(bigSystem, "all systems", it) })
    @Test fun statsNotPlayed() = shoot("polish-stats-not-played", 1, content = tinted("nds") { GameStatsPage(gameStats.copy(totalMillis = 0, sessions = 0, recent = emptyList()), it) })
    @Test fun statsNotPlayedDark() = shoot("polish-stats-not-played-dark", 1, dark = true, content = tinted("nds") { GameStatsPage(gameStats.copy(totalMillis = 0, sessions = 0, recent = emptyList()), it) })
    /** Played before sessions were logged: a total, and nothing to count. */
    @Test fun statsNoSessions() = shoot("polish-stats-no-sessions", 1, content = tinted("gb") { GameStatsPage(gameStats.copy(sessions = 0, averageMillis = 0, history = History.EMPTY, recent = emptyList()), it) })
    @Test fun statsOneSession() = shoot("polish-stats-one-session", 1, content = tinted("psx") { GameStatsPage(gameStats.copy(sessions = 1, recent = recent.take(1)), it) })
    @Test fun statsNoLine() = shoot("polish-stats-no-sparkline", 1, spec = ThemeSpec().let { it.copy(companion = it.companion.copy(sparklines = false)) }, content = tinted("nds") { GameStatsPage(bigGame, it) })

    private val longProgress = progress.copy(
        achievements = progress.achievements.mapIndexed { i, a -> if (i == 1) a.copy(title = "A very long achievement title that goes on and on past the end of the row", description = "And a description long enough to take its two lines and still want more room than that.") else a },
    )

    private fun gameList(name: String, dark: Boolean = false, scale: Float = 1f, p: RaGameProgress = progress, after: () -> Unit = {}) =
        shoot(name, 2, dark, scale = scale, after = after) { AchievementsPage(RaResult.OfGame(p), LocalWiis.current.systemColor("nds"), {}, {}, game("Star Courier", "nds"), facts = facts) }

    private fun more(): Int = compose.onAllNodesWithText(" more", substring = true).fetchSemanticsNodes().singleOrNull()
        ?.config?.getOrNull(SemanticsProperties.Text)?.first()?.text?.substringBefore(' ')?.toInt() ?: 0

    private fun swipe(dy: Float) {
        compose.onNodeWithText("Night Flight", substring = true, useUnmergedTree = true).assertExists()
        compose.onRoot().performTouchInput { swipe(Offset(300f, 800f), Offset(300f, 800f - dy), 300) }
        repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
    }

    @Test fun achievementsTopAndScrolled() {
        var atTop = 0
        var moved = 0
        gameList("polish-achievements-scrolled", after = {
            atTop = more()
            compose.onRoot().captureRoboImage(File(outDir, "polish-achievements-top.png").path)
            swipe(300f)
            moved = more()
        })
        assertTrue("rows left out at the top: $atTop", atTop > 0)
        assertTrue("fewer below after scrolling: $atTop then $moved", moved < atTop)
    }

    @Test fun achievementsEnd() {
        var left = -1
        gameList("polish-achievements-end", after = {
            repeat(8) { compose.onRoot().performTouchInput { swipe(Offset(300f, 850f), Offset(300f, 350f), 100) }; repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() } }
            left = more()
        })
        assertEquals(0, left)
    }

    @Test fun achievements13() = gameList("polish-achievements-1.3x", scale = 1.3f, p = longProgress)
    @Test fun achievements2() = gameList("polish-achievements-2x", scale = 2f, p = longProgress)
    @Test fun achievements2Dark() = gameList("polish-achievements-2x-dark", dark = true, scale = 2f, p = longProgress)
    @Test fun achievementsNothingHere() = gameList("polish-achievements-empty-filter", p = progress.copy(achievements = progress.achievements.map { it.copy(dateEarned = null, dateEarnedHardcore = null) }), after = {
        compose.onNodeWithText("Unlocked").performClick()
        repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onNodeWithText("Nothing here").assertExists()
    })

    private val manyGames = RaResult.OfSystem("all systems", (0 until 12).map { RaCompletionEntry(it, "Game number ${it + 1}", null, 18, "Nintendo DS", 12, it, 0, "2026-11-10 10:00:00", highestAwardKind = null) })

    @Test fun achievementsConsoleLong() = shoot("polish-achievements-console", 2) {
        AchievementsPage(manyGames, LocalWiis.current.systemColor("gb"), {}, {}, systemId = "all", facts = facts)
    }
    @Test fun achievementsConsoleLongDark2() = shoot("polish-achievements-console-2x-dark", 2, dark = true, scale = 2f) {
        AchievementsPage(manyGames, LocalWiis.current.systemColor("gb"), {}, {}, systemId = "all", facts = facts)
    }

    @Test fun detailsAllDark() = shoot("polish-details-all-dark", 0, dark = true) { SystemDetailsPage("all", "All games", 22, 6, null, allColor = LocalWiis.current.systemColor("gba")) }

    private fun shoot(
        name: String, page: Int, dark: Boolean = false, spec: ThemeSpec = this.spec, scale: Float = 1f, after: () -> Unit = {},
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) { WiisTheme(spec = spec.resolve(dark), fonts = fonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(LocalImageSource provides images) {
                    val style = LocalWiis.current
                    Box(Modifier.fillMaxSize().wiisBackground(style)) {
                        val state = rememberPagerState(initialPage = page) { pages.size }
                        CompanionPager(pages, state, showClock = true) { p -> if (pages.indexOf(p) == page) content() }
                    }
                }
            } }
        }
        repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
        after()
        compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
    }

    private fun fonts(): WiisFonts {
        val dir = System.getProperty("wiis.fonts")?.let(::File)?.takeIf { it.isDirectory } ?: return WiisFonts()
        val fonts = dir.listFiles().orEmpty().mapNotNull { f -> Regex("Poppins-(\\d+)\\.ttf").matchEntire(f.name)?.let { Font(f, FontWeight(it.groupValues[1].toInt())) } }
        return if (fonts.isEmpty()) WiisFonts() else WiisFonts(FontFamily(fonts), FontFamily(fonts))
    }

    private val images = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap? = null
        override suspend fun remote(url: String, sizePx: Int): Bitmap {
            val locked = url.contains("_lock")
            return Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).also { b ->
                val c = Canvas(b)
                c.drawColor(if (locked) 0xFF8C8A99.toInt() else spec.systemColor("nds").toArgb())
                c.drawCircle(32f, 32f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
            }
        }
    }
}
