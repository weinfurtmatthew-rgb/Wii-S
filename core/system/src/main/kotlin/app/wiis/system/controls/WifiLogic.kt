package app.wiis.system.controls

import android.net.wifi.WifiInfo

/** One access point from a scan, already reduced to what Settings shows. */
internal data class ScanEntry(
    /** As Android reports it: empty (or NULs) for hidden networks. */
    val ssid: String?,
    val rssi: Int,
    val bars: Int,
    val security: WifiSecurity,
    val band: WifiBand?,
    /** OWE ("Enhanced open"): no password, but joining needs the OWE flag. */
    val enhancedOpen: Boolean = false,
)

/** Pure Wi-Fi rules (no Android calls), unit-tested. */
internal object WifiLogic {
    const val MAX_BARS = 4
    private const val UNKNOWN_SSID = "<unknown ssid>"

    /** A WifiInfo SSID without its quotes; null when Android hides it ("<unknown ssid>") or it's empty. */
    fun cleanSsid(raw: String?): String? {
        if (raw == null) return null
        val unquoted = if (raw.length >= 2 && raw.first() == '"' && raw.last() == '"') raw.substring(1, raw.length - 1) else raw
        return unquoted.takeIf { it.isNotBlank() && it != UNKNOWN_SSID && !isHidden(it) }
    }

    /** Hidden networks scan with an empty name, or a run of NUL characters. */
    fun isHidden(ssid: String?): Boolean = ssid.isNullOrEmpty() || ssid.all { it == '\u0000' } || ssid.isBlank()

    /** Android's signal level (0..[maxLevel]) as 0..4 bars, rounded. */
    fun bars(level: Int, maxLevel: Int): Int {
        if (maxLevel <= 0) return 0
        val clamped = level.coerceIn(0, maxLevel)
        return ((clamped * MAX_BARS + maxLevel / 2) / maxLevel).coerceIn(0, MAX_BARS)
    }

    /** The band a channel's centre frequency (MHz) is in. */
    fun band(frequencyMhz: Int): WifiBand? = when (frequencyMhz) {
        in 2400..2500 -> WifiBand.Ghz24
        in 4900..5924 -> WifiBand.Ghz5
        in 5925..7125 -> WifiBand.Ghz6
        else -> null
    }

    /**
     * Security from Android 13's `ScanResult.getSecurityTypes()` (WifiInfo.SECURITY_TYPE_*).
     * Transition networks (PSK + SAE) count as [WifiSecurity.Personal]: a WPA2 passphrase joins them.
     * Null when the list is empty (then use [securityFromCapabilities]).
     */
    fun securityFromTypes(types: IntArray?): WifiSecurity? {
        if (types == null || types.isEmpty()) return null
        val set = types.toSet()
        return when {
            set.any { it in ENTERPRISE_TYPES } -> WifiSecurity.Enterprise
            WifiInfo.SECURITY_TYPE_PSK in set -> WifiSecurity.Personal
            WifiInfo.SECURITY_TYPE_SAE in set -> WifiSecurity.Wpa3
            WifiInfo.SECURITY_TYPE_OPEN in set || WifiInfo.SECURITY_TYPE_OWE in set -> WifiSecurity.Open
            else -> WifiSecurity.Other // WEP, WAPI, DPP only
        }
    }

    /** True when the only way in is OWE (enhanced open), so the join needs the OWE flag. */
    fun enhancedOpenFromTypes(types: IntArray?): Boolean =
        types != null && WifiInfo.SECURITY_TYPE_OWE in types && WifiInfo.SECURITY_TYPE_OPEN !in types

    /** Security from the older capabilities string, e.g. "[WPA2-PSK-CCMP][RSN-PSK+SAE-CCMP][ESS]". */
    fun securityFromCapabilities(capabilities: String?): WifiSecurity {
        val c = capabilities.orEmpty().uppercase()
        return when {
            "WAPI" in c -> WifiSecurity.Other
            "EAP" in c || "OSEN" in c -> WifiSecurity.Enterprise
            "PSK" in c -> WifiSecurity.Personal
            "SAE" in c -> WifiSecurity.Wpa3
            "WEP" in c -> WifiSecurity.Other
            else -> WifiSecurity.Open // "OWE", "[ESS]", or nothing
        }
    }

    fun enhancedOpenFromCapabilities(capabilities: String?): Boolean {
        val c = capabilities.orEmpty().uppercase()
        return "OWE" in c && "OWE_TRANSITION" !in c && securityFromCapabilities(c) == WifiSecurity.Open
    }

    /**
     * One entry per name (hidden ones skipped), the strongest access point for each; the connected
     * network first, then by bars, then by name.
     */
    fun group(entries: List<ScanEntry>, connectedSsid: String?): List<WifiNetwork> =
        entries.filter { !isHidden(it.ssid) }
            .groupBy { it.ssid!! }
            .map { (ssid, aps) ->
                val best = aps.maxBy { it.rssi }
                WifiNetwork(ssid, best.bars, best.security, best.band, connected = connectedSsid != null && ssid == connectedSsid)
            }
            .sortedWith(
                compareByDescending<WifiNetwork> { it.connected }
                    .thenByDescending { it.bars }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.ssid },
            )

    /** Names whose strongest access point is OWE-only. */
    fun enhancedOpenNames(entries: List<ScanEntry>): Set<String> =
        entries.filter { !isHidden(it.ssid) }.groupBy { it.ssid!! }
            .filterValues { aps -> aps.maxBy { it.rssi }.enhancedOpen }.keys

    /**
     * Whether Android will accept [password] for a network with [security]: WPA2 needs 8..63
     * printable ASCII characters (or 64 hex digits), WPA3 at least one; open networks need none.
     * Enterprise and other kinds can't be joined from Wii-S at all.
     */
    fun isValidPassword(security: WifiSecurity, password: String?): Boolean = when (security) {
        WifiSecurity.Open -> true
        WifiSecurity.Personal -> password != null &&
            ((password.length in 8..63 && password.isPrintableAscii()) || (password.length == 64 && password.all { it.isHexDigit() }))
        WifiSecurity.Wpa3 -> password != null && password.length in 1..128 && password.isPrintableAscii()
        WifiSecurity.Enterprise, WifiSecurity.Other -> false
    }

    private fun String.isPrintableAscii() = all { it.code in 0x20..0x7E }
    private fun Char.isHexDigit() = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    private val ENTERPRISE_TYPES = setOf(
        WifiInfo.SECURITY_TYPE_EAP,
        WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT,
        WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE,
        WifiInfo.SECURITY_TYPE_OSEN,
        WifiInfo.SECURITY_TYPE_PASSPOINT_R1_R2,
        WifiInfo.SECURITY_TYPE_PASSPOINT_R3,
        WifiInfo.SECURITY_TYPE_WAPI_CERT,
    )
}

/** Public check for the password popup: Android rejects anything else (see [WifiLogic.isValidPassword]). */
fun isAcceptableWifiPassword(security: WifiSecurity, password: String?): Boolean = WifiLogic.isValidPassword(security, password)
