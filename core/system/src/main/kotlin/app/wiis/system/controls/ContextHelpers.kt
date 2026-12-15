package app.wiis.system.controls

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

internal fun Context.has(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/** True when some activity would open [intent] (Android's screens differ between builds). */
internal fun Context.resolves(intent: Intent): Boolean = runCatching {
    packageManager.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())) != null
}.getOrDefault(false)
