package app.wiis.launcher.launch

import android.content.Intent
import android.content.pm.PackageInfo
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.OpenRecord
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.MenuEntry
import app.wiis.launcher.home.QuickMenu
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Continue playing: what the review asked for. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ContinueReviewTest {
    @get:Rule val compose = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()

    @Test fun `picking another ROM folder keeps the grant an open game was started with`() {
        val old = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3Aroms")
        val unused = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3Aunused")
        val rw = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        app.contentResolver.takePersistableUriPermission(old, rw)
        app.contentResolver.takePersistableUriPermission(unused, rw)
        val pkg = "com.retroarch.aarch64"
        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = pkg })
        val graph = app.graph
        val boot = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, 0)
        val updated = app.packageManager.getPackageInfo(pkg, 0).lastUpdateTime
        graph.openGames.save(OpenRecord(pkg, "key", "sig", "retroarch", emptyMap(), boot, updated, 1L, uri = "$old/document/primary%3Aroms%2FGame.gba"))

        HomeViewModel(graph).onFolderPicked(Uri.parse("content://com.android.externalstorage.documents/tree/primary%3A"))

        val held = app.contentResolver.persistedUriPermissions.map { it.uri }
        assertTrue("$held", old in held)
        assertFalse("$held", unused in held)
    }

    @Test fun `the question on the menu row is announced`() {
        compose.setContent {
            WiisTheme(spec = ThemeSpec().resolve(false), feedback = UiFeedback.None) {
                QuickMenu("Game", "System", listOf(MenuEntry("Start over", "restart", confirm = "Press again to start over") {}), onDismiss = {})
            }
        }
        compose.onNodeWithText("Start over").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
        compose.onNodeWithText("Start over").performClick()
        compose.onNodeWithText("Press again to start over")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }
}
