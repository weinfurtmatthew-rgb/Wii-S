package app.wiis.launcher.ui

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.activity.ComponentActivity

/** Wii-S stops growing its text past this, whatever the system's text size is set to (DESIGN.md). */
const val MAX_FONT_SCALE = 1.3f

/** What a window must override to keep to [MAX_FONT_SCALE], or null where the system is within it. */
private fun Context.textCap(): Configuration? =
    if (resources.configuration.fontScale > MAX_FONT_SCALE) Configuration().apply { fontScale = MAX_FONT_SCALE } else null

/**
 * This context with its text kept to [MAX_FONT_SCALE], for a window that is not a [WiisActivity]'s own.
 * Views, dialogs and popups made from it take the cap with them.
 */
fun Context.textCapped(): Context {
    val cap = textCap() ?: return this
    val base = this
    return object : ContextThemeWrapper(base, 0) {
        // A theme reads its sizes through the resources it was made from, so it is made from the capped ones.
        private val cappedTheme by lazy { resources.newTheme().apply { setTo(base.theme) } }
        override fun getTheme() = cappedTheme
    }.apply { applyOverrideConfiguration(cap) }
}

/** Every Wii-S activity: the one place its text size is capped, for all it draws and every dialog it opens. */
abstract class WiisActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        newBase.textCap()?.let(::applyOverrideConfiguration)
    }
}
