package app.wiis.launcher.controller

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.role.RoleManager
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.InputDevice
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeActivity
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The accessibility service that lets a controller's Home or Guide button go to Wii-S from a game
 * or app. It asks for key events only: no window content and no accessibility events. Android
 * hands it every button press, so it acts on that one button (see [HomeButtonLogic]) and keeps,
 * writes and sends nothing.
 */
class HomeButtonService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())

    private val logic = HomeButtonLogic(object : HomeButtonLogic.Env {
        override val pressMode: Boolean get() = graph.homeButtonMode.value == HOME_MODE_PRESS
        override val holdMs: Long get() = graph.themes.spec.value.motion.holdMs.toLong()

        override fun canGoHome(): Boolean =
            (application as? WiisApplication)?.isRunning == true &&
                !graph.shared.homeInFront &&
                getSystemService(PowerManager::class.java).isInteractive &&
                !getSystemService(KeyguardManager::class.java).isKeyguardLocked

        override fun vendorId(deviceId: Int): Int = InputDevice.getDevice(deviceId)?.vendorId ?: 0
        override fun deviceExists(deviceId: Int): Boolean = InputDevice.getDevice(deviceId) != null
        override fun postDelayed(task: Runnable, delayMs: Long) { handler.postDelayed(task, delayMs) }
        override fun cancel(task: Runnable) = handler.removeCallbacks(task)
        override fun goHome() = this@HomeButtonService.goHome()
    })

    override fun onServiceConnected() {
        connected.value = true
    }

    override fun onKeyEvent(event: KeyEvent): Boolean = try {
        logic.onKey(event.keyCode, event.action, event.deviceId, event.flags, event.repeatCount)
    } catch (e: Exception) {
        false
    }

    /**
     * Wii-S Home on the top screen, whichever screen was touched last. Android's own Home action
     * goes to the focused screen, so it is only the fallback.
     *
     * The intent follows the Home role. Android 13 keeps a HomeActivity opened as Home and one
     * opened as an app in tasks of different types, and MAIN/HOME would add a second one beside
     * the latter.
     */
    internal fun goHome() {
        try {
            val home = Intent(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true) {
                home.addCategory(Intent.CATEGORY_HOME).setPackage(packageName)
            } else {
                home.addCategory(Intent.CATEGORY_LAUNCHER).setClass(this, HomeActivity::class.java)
            }
            startActivity(home, ActivityOptions.makeBasic().setLaunchDisplayId(graph.shared.topDisplayId).toBundle())
        } catch (e: Exception) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    private fun disconnect() {
        connected.value = false
        logic.clear()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    companion object {
        /** Android has the service bound. It can be switched on in Android and still not be (after a crash). */
        internal val connected = MutableStateFlow(false)
    }
}

/** The stored values of Settings › Controllers › Go Home on. */
internal const val HOME_MODE_HOLD = "hold"
internal const val HOME_MODE_PRESS = "press"
