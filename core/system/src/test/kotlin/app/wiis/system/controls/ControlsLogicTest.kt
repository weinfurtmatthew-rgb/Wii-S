package app.wiis.system.controls

import android.os.BatteryManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BrightnessCurveTest {
    @Test fun endpoints() {
        assertEquals(0f, BrightnessCurve.toPosition(1), 1e-4f)
        assertEquals(1f, BrightnessCurve.toPosition(255), 1e-3f)
        assertEquals(1, BrightnessCurve.toValue(0f))
        assertEquals(255, BrightnessCurve.toValue(1f))
    }

    @Test fun halfwayIsATwelfthOfTheLight() {
        // HLG: position R (0.5) is linear 1/12 of the range.
        assertEquals(1 + 254 / 12f, BrightnessCurve.toValue(0.5f).toFloat(), 1f)
        assertEquals(0.5f, BrightnessCurve.toPosition(1 + 254 / 12), 0.01f)
    }

    @Test fun monotonicAndRoundTrips() {
        var last = -1f
        for (v in 1..255) {
            val p = BrightnessCurve.toPosition(v)
            assertTrue("position rises at $v", p > last)
            last = p
            assertTrue("round trip $v", abs(BrightnessCurve.toValue(p) - v) <= 1)
        }
    }

    @Test fun outOfRangeIsClamped() {
        assertEquals(0f, BrightnessCurve.toPosition(0), 0f)
        assertEquals(1f, BrightnessCurve.toPosition(400), 1e-3f)
        assertEquals(255, BrightnessCurve.toValue(3f))
        assertEquals(1, BrightnessCurve.toValue(-1f))
    }

    @Test fun customRange() {
        assertEquals(10, BrightnessCurve.toValue(0f, 10, 200))
        assertEquals(200, BrightnessCurve.toValue(1f, 10, 200))
        assertEquals(0f, BrightnessCurve.toPosition(10, 10, 200), 1e-4f)
    }
}

class WifiLogicTest {
    @Test fun signalBars() {
        assertEquals(listOf(0, 1, 2, 3, 4), (0..4).map { WifiLogic.bars(it, 4) })
        assertEquals(listOf(0, 1, 2, 2, 3, 4), (0..5).map { WifiLogic.bars(it, 5) })
        assertEquals(4, WifiLogic.bars(9, 4))
        assertEquals(0, WifiLogic.bars(-1, 4))
        assertEquals(0, WifiLogic.bars(3, 0))
    }

    @Test fun bandFromFrequency() {
        assertEquals(WifiBand.Ghz24, WifiLogic.band(2412))
        assertEquals(WifiBand.Ghz24, WifiLogic.band(2484))
        assertEquals(WifiBand.Ghz5, WifiLogic.band(5180))
        assertEquals(WifiBand.Ghz5, WifiLogic.band(5825))
        assertEquals(WifiBand.Ghz6, WifiLogic.band(5955))
        assertEquals(WifiBand.Ghz6, WifiLogic.band(7115))
        assertNull(WifiLogic.band(0))
        assertNull(WifiLogic.band(60480))
    }

    @Test fun ssidCleaning() {
        assertEquals("Home", WifiLogic.cleanSsid("\"Home\""))
        assertEquals("a1b2", WifiLogic.cleanSsid("a1b2"))
        assertNull(WifiLogic.cleanSsid("<unknown ssid>"))
        assertNull(WifiLogic.cleanSsid("\"\""))
        assertNull(WifiLogic.cleanSsid(null))
    }

    @Test fun securityFromCapabilities() {
        assertEquals(WifiSecurity.Personal, WifiLogic.securityFromCapabilities("[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]"))
        assertEquals(WifiSecurity.Personal, WifiLogic.securityFromCapabilities("[RSN-PSK+SAE-CCMP][ESS]"))
        assertEquals(WifiSecurity.Wpa3, WifiLogic.securityFromCapabilities("[RSN-SAE-CCMP][ESS][MFPR]"))
        assertEquals(WifiSecurity.Enterprise, WifiLogic.securityFromCapabilities("[WPA2-EAP/SHA1-CCMP][ESS]"))
        assertEquals(WifiSecurity.Enterprise, WifiLogic.securityFromCapabilities("[RSN-EAP_SUITE_B_192-GCMP-256]"))
        assertEquals(WifiSecurity.Open, WifiLogic.securityFromCapabilities("[ESS]"))
        assertEquals(WifiSecurity.Open, WifiLogic.securityFromCapabilities("[RSN-OWE-CCMP][ESS]"))
        assertEquals(WifiSecurity.Open, WifiLogic.securityFromCapabilities(""))
        assertEquals(WifiSecurity.Other, WifiLogic.securityFromCapabilities("[WEP][ESS]"))
        assertEquals(WifiSecurity.Other, WifiLogic.securityFromCapabilities("[WAPI-PSK-SMS4]"))
        assertTrue(WifiLogic.enhancedOpenFromCapabilities("[RSN-OWE-CCMP][ESS]"))
        assertFalse(WifiLogic.enhancedOpenFromCapabilities("[ESS]"))
    }

    @Test fun securityFromTypes() {
        // WifiInfo.SECURITY_TYPE_*: OPEN 0, WEP 1, PSK 2, EAP 3, SAE 4, OWE 6, WAPI_PSK 7, EAP_WPA3_ENTERPRISE 9.
        assertNull(WifiLogic.securityFromTypes(intArrayOf()))
        assertNull(WifiLogic.securityFromTypes(null))
        assertEquals(WifiSecurity.Open, WifiLogic.securityFromTypes(intArrayOf(0)))
        assertEquals(WifiSecurity.Open, WifiLogic.securityFromTypes(intArrayOf(6)))
        assertEquals(WifiSecurity.Personal, WifiLogic.securityFromTypes(intArrayOf(2)))
        assertEquals(WifiSecurity.Personal, WifiLogic.securityFromTypes(intArrayOf(2, 4)))
        assertEquals(WifiSecurity.Wpa3, WifiLogic.securityFromTypes(intArrayOf(4)))
        assertEquals(WifiSecurity.Enterprise, WifiLogic.securityFromTypes(intArrayOf(3, 9)))
        assertEquals(WifiSecurity.Other, WifiLogic.securityFromTypes(intArrayOf(1)))
        assertEquals(WifiSecurity.Other, WifiLogic.securityFromTypes(intArrayOf(7)))
        assertTrue(WifiLogic.enhancedOpenFromTypes(intArrayOf(6)))
        assertFalse(WifiLogic.enhancedOpenFromTypes(intArrayOf(0, 6)))
    }

    private fun ap(ssid: String?, rssi: Int, bars: Int, security: WifiSecurity = WifiSecurity.Personal, band: WifiBand? = WifiBand.Ghz5) =
        ScanEntry(ssid, rssi, bars, security, band)

    @Test fun groupingAndSorting() {
        val entries = listOf(
            ap("Home", -70, 2, band = WifiBand.Ghz24),
            ap("Home", -50, 4),
            ap("", -40, 4),
            ap("\u0000\u0000", -40, 4),
            ap(null, -40, 4),
            ap("cafe", -60, 3, WifiSecurity.Open),
            ap("Bistro", -61, 3, WifiSecurity.Open),
            ap("Office", -80, 1, WifiSecurity.Enterprise),
            ap("Neighbour", -45, 4),
        )
        val grouped = WifiLogic.group(entries, connectedSsid = "Office")
        assertEquals(listOf("Office", "Home", "Neighbour", "Bistro", "cafe"), grouped.map { it.ssid })
        assertTrue(grouped.first().connected)
        assertEquals(1, grouped.count { it.connected })
        val home = grouped.first { it.ssid == "Home" }
        assertEquals(4, home.bars)
        assertEquals(WifiBand.Ghz5, home.band)
        assertEquals(WifiSecurity.Enterprise, grouped.first().security)
    }

    @Test fun groupingWithoutConnection() {
        val grouped = WifiLogic.group(listOf(ap("B", -50, 3), ap("a", -50, 3)), connectedSsid = null)
        assertEquals(listOf("a", "B"), grouped.map { it.ssid })
        assertTrue(grouped.none { it.connected })
    }

    @Test fun enhancedOpenFollowsTheStrongest() {
        val entries = listOf(
            ScanEntry("Guest", -50, 4, WifiSecurity.Open, null, enhancedOpen = true),
            ScanEntry("Guest", -70, 2, WifiSecurity.Open, null, enhancedOpen = false),
            ScanEntry("Plain", -50, 4, WifiSecurity.Open, null),
        )
        assertEquals(setOf("Guest"), WifiLogic.enhancedOpenNames(entries))
    }

    @Test fun passwords() {
        assertTrue(WifiLogic.isValidPassword(WifiSecurity.Open, null))
        assertFalse(WifiLogic.isValidPassword(WifiSecurity.Personal, null))
        assertFalse(WifiLogic.isValidPassword(WifiSecurity.Personal, "short"))
        assertTrue(WifiLogic.isValidPassword(WifiSecurity.Personal, "longenough"))
        assertTrue(WifiLogic.isValidPassword(WifiSecurity.Personal, "g".repeat(63)))
        assertFalse(WifiLogic.isValidPassword(WifiSecurity.Personal, "g".repeat(64)))
        // A 64-digit hex key is not a passphrase: setWpa2Passphrase only takes 8..63 characters.
        assertFalse(WifiLogic.isValidPassword(WifiSecurity.Personal, "0123456789abcdef".repeat(4)))
        assertTrue(WifiLogic.isValidPassword(WifiSecurity.Personal, "with spaces & symbols!"))
        assertFalse(WifiLogic.isValidPassword(WifiSecurity.Personal, "pässwörtlang"))
        assertFalse(WifiLogic.isValidPassword(WifiSecurity.Wpa3, "x"))
        assertTrue(WifiLogic.isValidPassword(WifiSecurity.Wpa3, "x".repeat(8)))
        assertFalse(WifiLogic.isValidPassword(WifiSecurity.Wpa3, "x".repeat(64)))
        assertTrue(isAcceptableWifiPassword(WifiSecurity.Personal, "longenough"))
        assertFalse(isAcceptableWifiPassword(WifiSecurity.Personal, "0123456789abcdef".repeat(4)))
        assertFalse(WifiLogic.isValidPassword(WifiSecurity.Wpa3, ""))
        assertFalse(WifiLogic.isValidPassword(WifiSecurity.Enterprise, "whatever123"))
        assertFalse(WifiLogic.isValidPassword(WifiSecurity.Other, "whatever123"))
    }
}

class BluetoothLogicTest {
    @Test fun kindFromClass() {
        assertEquals(BtKind.Controller, BluetoothLogic.kind(0x0508, "Pad")) // peripheral gamepad
        assertEquals(BtKind.Controller, BluetoothLogic.kind(0x0504, null)) // joystick
        assertEquals(BtKind.Keyboard, BluetoothLogic.kind(0x0540, null))
        assertEquals(BtKind.Keyboard, BluetoothLogic.kind(0x05C0, null)) // keyboard + pointing
        assertEquals(BtKind.Mouse, BluetoothLogic.kind(0x0580, null))
        assertEquals(BtKind.Headphones, BluetoothLogic.kind(0x0418, null))
        assertEquals(BtKind.Headphones, BluetoothLogic.kind(0x0404, null))
        assertEquals(BtKind.Speaker, BluetoothLogic.kind(0x0414, null))
        assertEquals(BtKind.Phone, BluetoothLogic.kind(0x020C, null))
        assertEquals(BtKind.Computer, BluetoothLogic.kind(0x010C, null))
        assertEquals(BtKind.Watch, BluetoothLogic.kind(0x0704, null))
        assertEquals(BtKind.Other, BluetoothLogic.kind(0x1F00, null))
    }

    @Test fun nameFillsInWhenTheClassSaysNothing() {
        assertEquals(BtKind.Controller, BluetoothLogic.kind(0x1F00, "Xbox Wireless Controller"))
        assertEquals(BtKind.Controller, BluetoothLogic.kind(null, "8BitDo Ultimate 2"))
        assertEquals(BtKind.Headphones, BluetoothLogic.kind(0x0500, "Pixel Buds Pro"))
        assertEquals(BtKind.Speaker, BluetoothLogic.kind(null, "Big Speaker"))
        assertEquals(BtKind.Other, BluetoothLogic.kind(null, null))
        // The class wins when it says something.
        assertEquals(BtKind.Speaker, BluetoothLogic.kind(0x0414, "Controller Speaker"))
    }

    @Test fun pairedSortAndBattery() {
        val sorted = BluetoothLogic.sortPaired(
            listOf(BtDevice("1", "b", BtKind.Other), BtDevice("2", "A", BtKind.Other), BtDevice("3", "z", BtKind.Other, connected = true)),
        )
        assertEquals(listOf("z", "A", "b"), sorted.map { it.name })
        assertEquals(50, BluetoothLogic.battery(50))
        assertNull(BluetoothLogic.battery(-1))
        assertNull(BluetoothLogic.battery(-100))
        assertNull(BluetoothLogic.battery(null))
    }
}

class DeviceLogicTest {
    @Test fun handheldSettingsNames() {
        assertTrue(HandheldMatch.looksLikeHandheldSettings("com.ayn.settings", "com.ayn.settings.Main"))
        assertTrue(HandheldMatch.looksLikeHandheldSettings("com.odin.odinsettings", null))
        assertTrue(HandheldMatch.looksLikeHandheldSettings("com.android.settings", "com.android.settings.ayn.AynSettingsActivity"))
        assertFalse(HandheldMatch.looksLikeHandheldSettings("com.android.settings", "com.android.settings.Settings"))
        assertFalse(HandheldMatch.looksLikeHandheldSettings("com.ayn.launcher", "com.ayn.launcher.Main"))
        assertFalse(HandheldMatch.looksLikeHandheldSettings("com.coding.settings", null))
    }

    @Test fun builtInControllerNames() {
        assertTrue(ControllersControl.looksBuiltIn("AYN Thor Controller"))
        assertTrue(ControllersControl.looksBuiltIn("Odin Controller"))
        assertFalse(ControllersControl.looksBuiltIn("Xbox Wireless Controller"))
        assertFalse(ControllersControl.looksBuiltIn(null))
    }

    @Test fun batteryPlugAndHealth() {
        assertEquals(Plug.Charger, PowerControl.plugFrom(BatteryManager.BATTERY_PLUGGED_AC))
        assertEquals(Plug.Usb, PowerControl.plugFrom(BatteryManager.BATTERY_PLUGGED_USB))
        assertEquals(Plug.Wireless, PowerControl.plugFrom(BatteryManager.BATTERY_PLUGGED_WIRELESS))
        assertNull(PowerControl.plugFrom(0))
        assertEquals(BatteryHealth.Good, PowerControl.healthFrom(BatteryManager.BATTERY_HEALTH_GOOD))
        assertEquals(BatteryHealth.Unknown, PowerControl.healthFrom(12345))
    }
}
