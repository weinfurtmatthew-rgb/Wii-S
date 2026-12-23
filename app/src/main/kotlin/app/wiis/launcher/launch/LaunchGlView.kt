package app.wiis.launcher.launch

import android.content.Context
import android.graphics.PixelFormat
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.View
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay

/**
 * One window's 3D layer: a translucent OpenGL ES 3.0 surface above the interface, cleared to nothing, premultiplied. It is parked at
 * 1x1 dp (drawing nothing, taking no touch) until a sequence runs, then fills its window and swallows touches. Never focusable and
 * hidden from accessibility.
 */
// The only constructor is the stage's, which hands it a renderer; nothing inflates this view from XML.
@android.annotation.SuppressLint("ViewConstructor")
class LaunchGlView(
    context: Context,
    val side: LaunchSide,
    private val renderer: LaunchRenderer,
    private val onLost: (Boolean) -> Unit,
) : GLSurfaceView(context) {

    @Volatile private var swallowing = false

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(LaunchEglConfigChooser())
        setEGLContextFactory(LaunchEglContextFactory())
        holder.setFormat(PixelFormat.TRANSLUCENT)
        setZOrderOnTop(true)
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        // The context goes with the window: a view that Home stops holds no GPU memory.
        preserveEGLContextOnPause = false
        try {
            val m = resources.displayMetrics
            LaunchGlReport.fact(side, "display", "rotation ${context.display?.rotation ?: -1}, density ${m.density}, ${m.widthPixels}x${m.heightPixels} px")
        } catch (e: RuntimeException) { LaunchGlReport.fact(side, "display", "unknown") }
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
        // Parked: out of the window until a run begins.
        visibility = View.GONE
        LaunchGlReport.fact(side, "view", "hidden")
        // The listener only reports whether the view is swallowing; it takes no click, so there is nothing for performClick to do.
        @android.annotation.SuppressLint("ClickableViewAccessibility")
        val swallow = OnTouchListener { _, _ -> swallowing }
        setOnTouchListener(swallow)
    }

    /** True while a sequence runs: the view draws every frame and swallows every touch. */
    fun setActive(active: Boolean) {
        swallowing = active
        val wanted = if (active) RENDERMODE_CONTINUOUSLY else RENDERMODE_WHEN_DIRTY
        if (renderMode != wanted) renderMode = wanted
        if (!active) requestRender()
    }

    val isSwallowingTouches: Boolean get() = swallowing

    /** True between [onPause] and [onResume]: the render thread is stopped. */
    @Volatile var isPaused = false
        private set

    override fun onPause() { isPaused = true; super.onPause() }
    override fun onResume() { isPaused = false; super.onResume() }

    /** The window stopped: its context goes (see preserveEGLContextOnPause), so the programs will be built again on resume. */
    fun goneCold() = renderer.cold()

    /** The renderer has its context and programs (see [LaunchRenderer.warm]). */
    val isWarm: Boolean get() = renderer.warm

    /**
     * Shows the view while a sequence runs (and for the moment after, while its last frame clears) and hides it otherwise. A surface that sits on top
     * keeps showing its last buffer until a new one is posted, so once a run is over the view is taken out of the window: nothing stale can stay up.
     * Hiding asks for one more (clearing) frame first.
     */
    fun setShown(shown: Boolean) {
        val wanted = if (shown) View.VISIBLE else View.GONE
        if (visibility == wanted) return
        if (!shown) requestRender()
        visibility = wanted
        LaunchGlReport.fact(side, "view", if (shown) "visible" else "hidden")
    }

    /** True while the view is in the window (not hidden). */
    val isInWindow: Boolean get() = visibility == View.VISIBLE

    override fun dispatchTouchEvent(event: MotionEvent): Boolean = if (swallowing) { super.dispatchTouchEvent(event); true } else false

    override fun surfaceCreated(holder: SurfaceHolder) {
        super.surfaceCreated(holder)
        onLost(false)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        // Hiding the view (after a run) destroys its surface too; that is not why drawing stopped, so the real reason stays.
        if (visibility == View.VISIBLE) LaunchGlReport.fact(side, "stop", "the surface was destroyed")
        onLost(true)
        super.surfaceDestroyed(holder)
    }

}

private const val EGL_CONTEXT_CLIENT_VERSION = 0x3098
private const val EGL_RENDERABLE_TYPE = 0x3040
private const val EGL_OPENGL_ES2_BIT = 0x0004
private const val EGL_OPENGL_ES3_BIT = 0x0040

/** 8888 with a 16-bit depth buffer, 4x multisampling if the device has it, else without; OpenGL ES 3 first. */
internal class LaunchEglConfigChooser : GLSurfaceView.EGLConfigChooser {
    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        for (msaa in intArrayOf(4, 0)) {
            for (renderable in intArrayOf(EGL_OPENGL_ES3_BIT, EGL_OPENGL_ES2_BIT)) {
                val attrs = ArrayList<Int>().apply {
                    addAll(listOf(EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_ALPHA_SIZE, 8, EGL10.EGL_DEPTH_SIZE, 16, EGL_RENDERABLE_TYPE, renderable))
                    if (msaa > 0) addAll(listOf(EGL10.EGL_SAMPLE_BUFFERS, 1, EGL10.EGL_SAMPLES, msaa))
                    add(EGL10.EGL_NONE)
                }.toIntArray()
                val count = IntArray(1)
                if (!egl.eglChooseConfig(display, attrs, null, 0, count) || count[0] <= 0) continue
                val configs = arrayOfNulls<EGLConfig>(count[0])
                if (!egl.eglChooseConfig(display, attrs, configs, count[0], count)) continue
                // The first with a true 8888 colour buffer.
                configs.filterNotNull().firstOrNull { c -> intArrayOf(EGL10.EGL_RED_SIZE, EGL10.EGL_ALPHA_SIZE).all { v -> value(egl, display, c, v) == 8 } }?.let { return it }
            }
        }
        throw IllegalArgumentException("No usable EGL config")
    }

    private fun value(egl: EGL10, display: EGLDisplay, config: EGLConfig, attribute: Int): Int {
        val v = IntArray(1)
        return if (egl.eglGetConfigAttrib(display, config, attribute, v)) v[0] else 0
    }
}

/**
 * Makes an OpenGL ES 3 context; if the device cannot, an ES 2 one stands in so the view's thread does not die. The renderer then
 * finds ES 3 missing and marks itself unavailable.
 */
internal class LaunchEglContextFactory : GLSurfaceView.EGLContextFactory {
    override fun createContext(egl: EGL10, display: EGLDisplay, config: EGLConfig): EGLContext {
        val three = egl.eglCreateContext(display, config, EGL10.EGL_NO_CONTEXT, intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 3, EGL10.EGL_NONE))
        if (three != null && three != EGL10.EGL_NO_CONTEXT) return three
        return egl.eglCreateContext(display, config, EGL10.EGL_NO_CONTEXT, intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 2, EGL10.EGL_NONE))
    }

    override fun destroyContext(egl: EGL10, display: EGLDisplay, context: EGLContext) {
        egl.eglDestroyContext(display, context)
    }
}

/** The four things the probe asks of EGL, so the check can be tested without it (the unit-test classpath has no EGL classes). */
internal interface EglPort {
    /** The display, or null when there is none. */
    fun display(): Any?
    fun initialize(display: Any): Boolean
    /** A usable config, or null when there is none. */
    fun config(display: Any): Any?
    /** A context for the config, or null when none could be made. */
    fun createContext(display: Any, config: Any): Any?
    fun destroyContext(display: Any, context: Any)
}

/**
 * Asks EGL, on the calling thread, whether a view could get a config and a context: the view's own thread dies on either failing.
 * Throws [IllegalStateException] with a short reason (never a path or an account) when it could not.
 */
internal object LaunchEglProbe {
    fun check(egl: EglPort = RealEgl()) {
        val display = egl.display() ?: throw IllegalStateException("No EGL display")
        // The display is shared with the process: it is initialised (a no-op when it already is) and never terminated here.
        if (!egl.initialize(display)) throw IllegalStateException("EGL did not start")
        val config = egl.config(display) ?: throw IllegalStateException("No usable EGL config")
        val context = egl.createContext(display, config) ?: throw IllegalStateException("No EGL context")
        egl.destroyContext(display, context)
    }

    private class RealEgl : EglPort {
        private val egl = EGLContext.getEGL() as EGL10
        override fun display(): Any? = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)?.takeIf { it != EGL10.EGL_NO_DISPLAY }
        override fun initialize(display: Any) = egl.eglInitialize(display as EGLDisplay, IntArray(2))
        override fun config(display: Any): Any? = try { LaunchEglConfigChooser().chooseConfig(egl, display as EGLDisplay) } catch (e: IllegalArgumentException) { null }
        override fun createContext(display: Any, config: Any): Any? =
            LaunchEglContextFactory().createContext(egl, display as EGLDisplay, config as EGLConfig)?.takeIf { it != EGL10.EGL_NO_CONTEXT }
        override fun destroyContext(display: Any, context: Any) = LaunchEglContextFactory().destroyContext(egl, display as EGLDisplay, context as EGLContext)
    }
}
