package app.wiis.launcher.settings

import app.wiis.system.controls.BluetoothState
import app.wiis.system.controls.BtDevice
import app.wiis.system.controls.BtKind
import app.wiis.system.controls.Controller
import app.wiis.system.controls.PowerState
import app.wiis.system.controls.ScreenState
import app.wiis.system.controls.StorageSpace
import app.wiis.system.controls.StorageState
import app.wiis.system.controls.WifiConnection
import app.wiis.system.controls.WifiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import app.wiis.launcher.SharedState
import app.wiis.system.controls.WifiSecurity
import app.wiis.system.controls.isAcceptableWifiPassword
import org.junit.Test

class SettingsRouteTest {
    @Test fun backWalksPopupPageCardLandingClosed() {
        val r = SettingsRoute("thor", "wifi", page = "networks", item = "Home", popup = SettingsPopup.Confirm("x"))
        val noPopup = r.back()!!
        assertNull(noPopup.popup)
        assertEquals("networks", noPopup.page)
        val noPage = noPopup.back()!!
        assertNull(noPage.page)
        assertNull(noPage.item)
        assertEquals("thor", noPage.card)
        val landing = noPage.back()!!
        assertNull(landing.card)
        assertEquals("thor", landing.row)
        assertNull(landing.back())
    }

    @Test fun backKeepsWhoMovedLast() {
        val r = SettingsRoute("wiis", "theme", by = SettingsScreenSide.Bottom)
        assertEquals(SettingsScreenSide.Bottom, r.back()!!.by)
    }

    @Test fun oldPagesLandOnTheirRows() {
        assertEquals(SettingsRoute(), SettingsRoute.forOldPage(null))
        assertEquals(SettingsRoute("wiis", "theme"), SettingsRoute.forOldPage("theme"))
        assertEquals(SettingsRoute("help", "ra"), SettingsRoute.forOldPage("ra"))
        assertEquals(SettingsRoute("thor", "wifi"), SettingsRoute.forOldPage("wifi"))
        assertEquals(SettingsRoute(), SettingsRoute.forOldPage("nonsense"))
    }

    @Test fun everyRowBelongsToOneCard() {
        val ids = SettingsTree.cards.flatMap { c -> c.rows.map { it.id } }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(8, SettingsTree.card("thor")!!.rows.size)
        assertEquals(8, SettingsTree.card("wiis")!!.rows.size)
        assertEquals(4, SettingsTree.card("help")!!.rows.size)
    }
}

class SettingsValuesTest {
    private val base = SettingsValues()

    @Test fun wifi() {
        assertEquals("Not available", rowValue("wifi", base))
        assertEquals("Off", rowValue("wifi", base.copy(wifi = WifiState(enabled = false))))
        assertEquals("Airplane mode", rowValue("wifi", base.copy(wifi = WifiState(enabled = false, airplane = true))))
        assertEquals("Not connected", rowValue("wifi", base.copy(wifi = WifiState(enabled = true))))
        assertEquals("Home-5G", rowValue("wifi", base.copy(wifi = WifiState(enabled = true, connection = WifiConnection("Home-5G", 3, true)))))
        assertEquals("Name hidden", rowValue("wifi", base.copy(wifi = WifiState(enabled = true, connection = WifiConnection(null, 3, true)))))
    }

    @Test fun bluetooth() {
        assertEquals("Off", rowValue("bluetooth", base.copy(bluetooth = BluetoothState(available = true, on = false))))
        assertEquals("On", rowValue("bluetooth", base.copy(bluetooth = BluetoothState(available = true, on = true))))
        val two = listOf(BtDevice("a", "A", BtKind.entries.first(), connected = true), BtDevice("b", "B", BtKind.entries.first(), connected = true))
        assertEquals("On · 2 connected", rowValue("bluetooth", base.copy(bluetooth = BluetoothState(available = true, on = true, paired = two))))
    }

    @Test fun controllers() {
        val thor = Controller(1, "Thor", builtIn = true)
        val pad = Controller(2, "Pad", builtIn = false)
        assertEquals("None", controllersValue(emptyList()))
        assertEquals("Thor", controllersValue(listOf(thor)))
        assertEquals("Thor + 1", controllersValue(listOf(thor, pad)))
        assertEquals("1 connected", controllersValue(listOf(pad)))
    }

    @Test fun deviceRows() {
        assertEquals("62%", rowValue("screen", base.copy(screen = ScreenState(brightness = 0.62f))))
        assertEquals("Auto", rowValue("screen", base.copy(screen = ScreenState(auto = true))))
        assertEquals("76% · Charging", rowValue("battery", base.copy(power = PowerState(percent = 76, charging = true))))
        assertEquals("76%", rowValue("battery", base.copy(power = PowerState(percent = 76))))
        val gb = 1024L * 1024 * 1024
        assertEquals("301 GB free", rowValue("storage", base.copy(storage = StorageState(listOf(StorageSpace("Internal", false, 512 * gb, 301 * gb))))))
    }

    @Test fun wiisRows() {
        assertEquals("Hints on · Motion Calm", rowValue("clock", base.copy(hints = true, motion = app.wiis.launcher.theme.MotionLevel.Calm)))
        assertEquals("On", rowValue("sounds", base.copy(menuSounds = true)))
        assertEquals("Off", rowValue("art", base.copy(artOn = false)))
        assertEquals("On · 1 source", rowValue("art", base.copy(artSources = 1)))
        assertEquals("On · 3 sources", rowValue("art", base.copy(artSources = 3)))
        assertEquals("No folder", rowValue("widgets", base))
        assertEquals("Roms", rowValue("games", base.copy(romFolder = "Roms")))
        assertEquals("Off", rowValue("bottom", base.copy(bottomShown = false)))
        assertEquals("Not signed in", rowValue("ra", base))
        assertEquals("Wii-S 0.7.0", rowValue("about", base.copy(version = "0.7.0")))
        assertNull(rowValue("report", base))
        assertNull(rowValue("android", base))
    }

    @Test fun bytesAndPercent() {
        assertEquals("880 B", formatBytes(880))
        assertEquals("4 KB", formatBytes(4096))
        assertEquals("4.2 MB", formatBytes((4.2 * 1024 * 1024).toLong()))
        assertEquals("0%", percent(-1f))
        assertEquals("100%", percent(2f))
    }
}

class SettingsSharedStateTest {
    private val typing = TextEntry("wifi.password:Home", "Password for Home", masked = true, action = "Join")

    @Test fun cancelOnTheBottomKeyboardClosesTheTextPopup() {
        val shared = SharedState()
        shared.setText(typing)
        shared.openSettings(SettingsRoute("thor", "wifi", page = "networks", popup = SettingsPopup.Text(typing.id)))
        shared.setText(null)
        assertNull(shared.settings.value?.popup)
        assertEquals("networks", shared.settings.value?.page)
    }

    @Test fun openingSettingsAndLeavingTheTextPopupForgetTheField() {
        val shared = SharedState()
        shared.setText(typing)
        shared.openSettings(SettingsRoute("thor", "wifi"))
        assertNull(shared.text.value)

        shared.setText(typing)
        shared.moveSettings { it.copy(popup = SettingsPopup.Text(typing.id)) }
        assertNotNull(shared.text.value)
        shared.moveSettings { it.copy(popup = null) }
        assertNull(shared.text.value)
    }

    @Test fun aCommandSentBeforeTheTopScreenListensIsKeptUntilTaken() {
        val shared = SharedState()
        shared.openSettings(SettingsRoute("thor", "wifi"))
        shared.sendSettingsCommand(SettingsCommand.AskNearby)
        shared.sendSettingsCommand(SettingsCommand.OpenLocation)
        assertEquals(listOf(SettingsCommand.AskNearby, SettingsCommand.OpenLocation), shared.takeSettingsCommands())
        assertTrue(shared.takeSettingsCommands().isEmpty())
        shared.sendSettingsCommand(SettingsCommand.AskNearby)
        shared.closeSettings()
        assertTrue(shared.takeSettingsCommands().isEmpty())
    }
}

class WifiPasswordTest {
    @Test fun theProblemAgreesWithWhatAndroidAccepts() {
        val cases = listOf("", "short", "longenough", "x".repeat(63), "x".repeat(64), "0123456789abcdef".repeat(4), "pässwörtlang")
        for (security in listOf(WifiSecurity.Personal, WifiSecurity.Wpa3)) {
            for (password in cases) {
                assertEquals("$security '$password'", isAcceptableWifiPassword(security, password), wifiPasswordProblem(security, password) == null)
            }
        }
        assertNull(wifiPasswordProblem(WifiSecurity.Open, null))
    }

    @Test fun theLandingPageHasNoCrumb() {
        assertEquals("" to "Settings", breadcrumb(SettingsRoute()))
        assertEquals("Settings" to "My Thor", breadcrumb(SettingsRoute(card = "thor", row = "wifi")))
    }
}
