package app.wiis.launcher.companion

import org.junit.Assert.assertEquals
import org.junit.Test

/** The Play time chart's x labels stay between the plot's left edge and the right edge. */
class ChartLabelXTest {
    @Test fun `a label with room is centred on its bar`() =
        assertEquals(90f, chartLabelX(centre = 100f, width = 20, left = 40f, right = 300f), 0f)

    @Test fun `a wide first label starts at the plot, not under the y labels`() =
        assertEquals(40f, chartLabelX(centre = 45f, width = 30, left = 40f, right = 300f), 0f)

    @Test fun `a wide last label ends at the right edge`() =
        assertEquals(270f, chartLabelX(centre = 298f, width = 30, left = 40f, right = 300f), 0f)
}
