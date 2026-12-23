package app.wiis.launcher.launch

import app.wiis.designsystem.LaunchTokens
import app.wiis.designsystem.launch.LaunchFamily
import app.wiis.designsystem.launch.LaunchMode
import app.wiis.designsystem.launch.SceneParams
import app.wiis.designsystem.launch.TileRect

internal val TOKENS = LaunchTokens()

internal fun testParams(mode: LaunchMode = LaunchMode.On, family: LaunchFamily = LaunchFamily.Cart, single: Boolean = true, tile: TileRect? = TileRect(100.0, 120.0, 196.0, 196.0), dark: Boolean = false) =
    SceneParams(TOKENS, mode, family, dark, single, tile)

internal fun testRun(
    id: Long = 1, mode: LaunchMode = LaunchMode.On, startedAt: Double = 0.0, needsBottom: Boolean = false, picturesReady: Boolean = true,
    family: LaunchFamily = LaunchFamily.Cart,
) = LaunchRun(
    id = id, gameKey = "g$id", title = "Game", params = testParams(mode, family, single = !needsBottom), systemColor = 0xFFE60012.toInt(),
    cardRadiusDp = 18f, card = null, art = null, picturesReady = picturesReady, startedAtMs = startedAt, needsBottom = needsBottom,
)

/** A run that has drawn its first frame at [at] (the clock started there). */
internal fun LaunchSequence.playing(run: LaunchRun = testRun(), at: Double = 0.0): LaunchRun {
    check(begin(run))
    check(frameDrawn(LaunchSide.Top, run.id, at))
    return current!!
}

/** Gives the IO threads (prepare, start, art) their turn while the main looper runs, for the view-model tests. */
internal fun settleIo() { repeat(20) { Thread.sleep(5); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() } }
