package app.wiis.launcher.companion

import android.app.Presentation
import android.os.Bundle
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.wiis.launcher.ui.WiisRoot
import app.wiis.launcher.ui.textCapped

/**
 * The bottom screen as a presentation window owned by the top-screen home ("window" method).
 *
 * Android draws presentation windows above every app's activities on that display. Other
 * dual-screen launchers on the Thor may keep one on the bottom screen, which hides an activity
 * placed there (the "app" method, [CompanionActivity]); a presentation of our own, shown last, sits
 * on top of theirs. It never takes key focus, so the controller keeps driving the top screen.
 */
class CompanionPresentation(private val owner: ComponentActivity, display: Display) : Presentation(owner, display), LifecycleOwner {

    // This window stays on screen while a game covers the top one: its lifecycle is its own, not Home's, and follows
    // whether it is shown and its display is on.
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry

    override fun onStart() {
        super.onStart()
        follow()
    }

    override fun onDisplayChanged() {
        super.onDisplayChanged()
        follow()
    }

    /** Resumed while its display is on; only created while it is off (the device asleep), so nothing is drawn or collected. */
    private fun follow() {
        if (registry.currentState == Lifecycle.State.DESTROYED) return
        registry.currentState = if (display.state == Display.STATE_OFF) Lifecycle.State.CREATED else Lifecycle.State.RESUMED
    }

    override fun onStop() {
        registry.currentState = Lifecycle.State.DESTROYED
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        val view = ComposeView(context.textCapped()).apply {
            setViewTreeLifecycleOwner(this@CompanionPresentation)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setContent { WiisRoot { CompanionScreen() } }
        }
        setContentView(view)
        // Compose looks for these from the window's root view.
        window?.decorView?.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeSavedStateRegistryOwner(owner)
            it.setViewTreeViewModelStoreOwner(owner)
        }
    }
}
