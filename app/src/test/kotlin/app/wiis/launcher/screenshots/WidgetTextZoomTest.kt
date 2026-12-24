package app.wiis.launcher.screenshots

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.wiis.launcher.home.WidgetFolder
import app.wiis.launcher.home.sandboxedWebView
import app.wiis.launcher.ui.textCapped
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Your own HTML widgets get the text size Wii-S's own words get: the system's, up to 1.3x. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class WidgetTextZoomTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @After fun reset() = RuntimeEnvironment.setFontScale(1f)

    private fun zoom(systemScale: Float): Int {
        RuntimeEnvironment.setFontScale(systemScale)
        val folder = WidgetFolder(app.contentResolver, Uri.parse("content://widgets/tree/root"))
        val view = sandboxedWebView(app.textCapped(), folder, "Clock/index.html", 200, 100, dark = false, interactive = false, onClose = {})
        return view.settings.textZoom.also { view.destroy() }
    }

    @Test fun atSystem2xAWidgetsTextStopsAt130() = assertEquals(130, zoom(2f))
    @Test fun at1xAWidgetsTextIsItsOwnSize() = assertEquals(100, zoom(1f))
}
