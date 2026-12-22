package app.wiis.system.controls

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings

/**
 * Intents for Android's screens and panels, or null when this build doesn't have one.
 *
 * Panels, the role request and the Wi-Fi "Save this network?" sheet stay in Wii-S's task (no
 * NEW_TASK): Android reads the calling app from them, so start HomeRole with
 * startActivityForResult / an ActivityResultLauncher. Full Settings pages and the handheld's own
 * app open in their own task, so Back returns to Wii-S and Wii-S's task isn't filled with them.
 */
internal class AndroidScreens(private val app: Context) {
    @Volatile private var handheld: Intent? = null
    @Volatile private var handheldLooked = false

    fun intent(screen: AndroidScreen): Intent? = runCatching { build(screen)?.takeIf { app.resolves(it) } }.getOrNull()

    /** Forget the handheld app lookup (an app may have been installed). */
    fun reset() {
        handheldLooked = false
        handheld = null
    }

    private fun page(action: String) = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun packageUri() = Uri.fromParts("package", app.packageName, null)

    private fun build(screen: AndroidScreen): Intent? = when (screen) {
        AndroidScreen.WifiPanel -> Intent(Settings.Panel.ACTION_WIFI)
        AndroidScreen.InternetPanel -> Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        AndroidScreen.VolumePanel -> Intent(Settings.Panel.ACTION_VOLUME)
        AndroidScreen.Wifi -> page(Settings.ACTION_WIFI_SETTINGS)
        AndroidScreen.Bluetooth -> page(Settings.ACTION_BLUETOOTH_SETTINGS)
        AndroidScreen.Airplane -> page(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
        AndroidScreen.Display -> page(Settings.ACTION_DISPLAY_SETTINGS)
        AndroidScreen.Sound -> page(Settings.ACTION_SOUND_SETTINGS)
        AndroidScreen.Battery -> page(Intent.ACTION_POWER_USAGE_SUMMARY)
        AndroidScreen.BatterySaver -> page(Settings.ACTION_BATTERY_SAVER_SETTINGS)
        AndroidScreen.Storage -> page(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        AndroidScreen.DateTime -> page(Settings.ACTION_DATE_SETTINGS)
        AndroidScreen.Language -> page(Settings.ACTION_LOCALE_SETTINGS)
        AndroidScreen.WriteSettings -> page(Settings.ACTION_MANAGE_WRITE_SETTINGS).setData(packageUri())
        AndroidScreen.AppDetails -> page(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(packageUri())
        AndroidScreen.HomeApp -> page(Settings.ACTION_HOME_SETTINGS)
        AndroidScreen.HomeRole -> app.getSystemService(RoleManager::class.java)
            ?.takeIf { it.isRoleAvailable(RoleManager.ROLE_HOME) }
            ?.createRequestRoleIntent(RoleManager.ROLE_HOME)
        AndroidScreen.Accessibility -> page(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        AndroidScreen.Handheld -> handheldIntent()
        AndroidScreen.SystemUpdate -> page(ACTION_SYSTEM_UPDATE_SETTINGS)
        AndroidScreen.Settings -> page(Settings.ACTION_SETTINGS)
    }

    private fun handheldIntent(): Intent? {
        if (!handheldLooked) {
            handheld = runCatching { findHandheld() }.getOrNull()
            handheldLooked = true
        }
        return handheld?.let(::Intent)
    }

    /** AYN's settings app: a known package, any launchable AYN/Odin "settings", or one AYN puts in Android's Settings. */
    private fun findHandheld(): Intent? {
        val pm = app.packageManager
        KNOWN_PACKAGES.firstNotNullOfOrNull { pkg -> runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() }
            ?.let { return it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        val flags = PackageManager.ResolveInfoFlags.of(0)
        val launchable = runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), flags)
        }.getOrDefault(emptyList())
        val injected = runCatching { pm.queryIntentActivities(Intent(ACTION_SETTINGS_INJECTED), flags) }.getOrDefault(emptyList())
        val match = (launchable + injected).firstOrNull {
            val info = it.activityInfo ?: return@firstOrNull false
            info.exported && HandheldMatch.looksLikeHandheldSettings(info.packageName, info.name)
        }?.activityInfo ?: return null
        return Intent(Intent.ACTION_MAIN)
            .setComponent(ComponentName(match.packageName, match.name))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private companion object {
        const val ACTION_SYSTEM_UPDATE_SETTINGS = "android.settings.SYSTEM_UPDATE_SETTINGS"
        /** Activities other apps add to Android's Settings list. */
        const val ACTION_SETTINGS_INJECTED = "com.android.settings.action.EXTRA_SETTINGS"
        val KNOWN_PACKAGES = listOf("com.ayn.settings", "com.odin.settings", "com.ayn.odinsettings", "com.odin.odinsettings")
    }
}

/** Pure name test for the handheld's settings app, unit-tested. */
internal object HandheldMatch {
    fun looksLikeHandheldSettings(packageName: String, activityName: String?): Boolean {
        val segments = packageName.lowercase().split('.') + activityName.orEmpty().lowercase().split('.')
        val vendor = segments.any { it.startsWith("ayn") || it.startsWith("odin") }
        val settings = "setting" in packageName.lowercase() || "setting" in activityName.orEmpty().lowercase()
        return vendor && settings
    }
}
