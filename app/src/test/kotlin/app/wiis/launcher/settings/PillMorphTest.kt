package app.wiis.launcher.settings

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The formulas of the pill morph (docs/DESIGN.md › 0.9.1). */
class PillMorphTest {
    private val pill = Rect(649f, 22f, 808f, 53f)
    private val panel = Rect(497f, 16f, 817f, 452f)
    private val screen = Size(833f, 468f)
    private val full = Rect(0f, 0f, 833f, 468f)
    private fun near(a: Float, b: Float) = assertEquals(a, b, 0.001f)

    @Test fun segIsClampedToItsEnds() {
        near(0f, seg(-1f, 0.2f, 0.4f)); near(0.5f, seg(0.3f, 0.2f, 0.4f)); near(1f, seg(2f, 0.2f, 0.4f))
    }

    @Test fun theGlassGrowsFromPillToPanelAndShowsItsOvershoot() {
        assertEquals(pill, lerp(pill, panel, 0f))
        assertEquals(panel, lerp(pill, panel, 1f))
        assertTrue(lerp(pill, panel, 1.09f).left < panel.left)
        near(15.5f, QuickMorph.radius(31f, 24f, 0f))
        near(24f, QuickMorph.radius(31f, 24f, 1.09f))
    }

    @Test fun contentsArriveLateAndRise() {
        near(0f, QuickMorph.contentAlpha(0.55f)); near(1f, QuickMorph.contentAlpha(0.98f))
        near(1f, QuickMorph.contentRise(0.55f)); near(0f, QuickMorph.contentRise(1f))
    }

    @Test fun wifiGoesByAQuarterAndTheDateSooner() {
        near(1f, QuickMorph.wifiAlpha(0f)); near(0f, QuickMorph.wifiAlpha(0.25f)); near(0f, QuickMorph.dateAlpha(0.15f))
    }

    /** The flyers never overshoot; the battery gets down out of the way and the time goes across later. */
    @Test fun travel() {
        near(1f, QuickMorph.travel(1.09f))
        near(0f, QuickMorph.timeAcross(0.15f)); near(1f, QuickMorph.timeAcross(1f))
        near(1f, QuickMorph.batteryDown(0.2f)); near(0.5f, QuickMorph.batteryDown(0.1f))
        // Across before the panel's date starts to show, so the battery never crosses it.
        near(0f, QuickMorph.batteryAcross(0.1f)); near(1f, QuickMorph.batteryAcross(0.55f)); near(0f, QuickMorph.contentAlpha(0.55f))
    }

    /** Exactly one style shows at any point, swapping half way, so the text is never doubled or faint. */
    @Test fun theTextSwapsStyleHalfWay() {
        near(1f, QuickMorph.pillStyleAlpha(0.49f)); near(0f, QuickMorph.pillStyleAlpha(0.5f))
        near(0f, QuickMorph.headerStyleAlpha(0.49f)); near(1f, QuickMorph.headerStyleAlpha(0.5f))
        for (i in 0..109) {
            val p = i / 100f
            near(1f, QuickMorph.pillStyleAlpha(p) + QuickMorph.headerStyleAlpha(p))
        }
    }

    @Test fun theShapeStretchesFromThePillToTheScreen() {
        val morph = PillMorph()
        val (start, r0) = morph.shape(pill, screen, 0f, 24f)
        assertEquals(pill, start); near(15.5f, r0)
        assertEquals(full to 0f, morph.shape(pill, screen, 1f, 24f))
        val (half, r) = morph.shape(pill, screen, 0.5f, 24f)
        assertEquals(lerp(pill, full, 0.5f), half)
        // The corner follows the shape's own shorter side: still a pill shape half way.
        near(minOf(half.width, half.height) / 2f * (1f - 0.125f), r)
    }

    @Test fun pageRimAndContentsKeepTheirWindows() {
        near(0f, Stretch.pageAlpha(0.3f)); near(1f, Stretch.pageAlpha(0.85f))
        near(1f, Stretch.rimAlpha(0.85f)); near(0f, Stretch.rimAlpha(1f))
        near(1f, Stretch.contentsAlpha(0f)); near(0f, Stretch.contentsAlpha(0.25f))
    }

    @Test fun theContentsStartOnThePillAndRideTheEndEdge() {
        val size = Size(pill.width, pill.height)
        assertEquals(pill.topLeft, Stretch.contentsAt(pill, size, 0f, rtl = false))
        val grown = lerp(pill, full, 0.2f)
        assertEquals(grown.right - pill.width, Stretch.contentsAt(grown, size, 0.2f, rtl = false).x, 0.001f)
        assertEquals(grown.left, Stretch.contentsAt(grown, size, 0.2f, rtl = true).x, 0.001f)
        assertEquals(Offset(0f, 0f).y, Stretch.contentsAt(full, size, 1f, rtl = false).y, 0.001f)
    }

    /** From the panel the shape starts as the panel; a close part way through ends in the pill, with no jump. */
    @Test fun fromThePanelAndBackIntoThePill() {
        val morph = PillMorph()
        morph.openFrom(panel)
        val (start, r0) = morph.shape(pill, screen, 0f, 24f)
        assertEquals(panel, start); near(24f, r0)
        near(0.25f, morph.dim(0f))
        val mid = morph.shape(pill, screen, 0.5f, 24f)
        morph.closing(0.5f)
        assertEquals(mid, morph.shape(pill, screen, 0.5f, 24f))
        assertEquals(pill, morph.shape(pill, screen, 0f, 24f).first)
        near(0f, morph.dim(0f))
        // Turned round again, it keeps the mix it has.
        val again = morph.shape(pill, screen, 0.2f, 24f)
        morph.reopening(0.2f)
        assertEquals(again, morph.shape(pill, screen, 0.2f, 24f))
        assertEquals(full, morph.shape(pill, screen, 1f, 24f).first)
    }
}
