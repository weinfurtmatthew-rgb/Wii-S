package app.wiis.launcher.launch

import app.wiis.designsystem.launch.LaunchMode

/** Settings › Clock, hints & motion › Launch animation. Independent of Motion. */
enum class LaunchSetting(val id: String, val title: String) {
    On("on", "On"),
    Short("short", "Short"),
    Off("off", "Off"),
    ;

    /** The timeline this plays; Off has none (it is today's instant launch). */
    val mode: LaunchMode? get() = when (this) { On -> LaunchMode.On; Short -> LaunchMode.Short; Off -> null }

    companion object {
        fun of(id: String?): LaunchSetting? = entries.firstOrNull { it.id == id }

        /**
         * What a launch does: the choice if there is one (an explicit On or Short wins), else On, except that
         * Android's "remove animations" counts as Off until a choice is made.
         */
        fun effective(chosen: String?, systemAnimationsOff: Boolean): LaunchSetting =
            of(chosen) ?: if (systemAnimationsOff) Off else On
    }
}

/** The 3D renderer's state for this process, shown in Settings › Report. */
sealed interface LaunchRendererStatus {
    /** No window has made a context yet. */
    data object Unknown : LaunchRendererStatus
    data class Ok(val glVersion: String, val firstFrameMs: Long?) : LaunchRendererStatus
    /** The renderer could not start (no GL 3.0, a shader or EGL error, out of memory, a missing library): launches use the Off path. */
    data class Unavailable(val reason: String) : LaunchRendererStatus
    /**
     * A draw check found nothing drawn in one run: that launch goes the plain way, the renderer stays available (the next launch tries again; a second verdict
     * in a row makes it [Unavailable]). [count] is how many launches in a row have had a verdict (always 1 here: the second is [Unavailable]); every run's first frame
     * reports Ok again, so each verdict is a change of value and Home sees it.
     */
    data class Rejected(val reason: String, val count: Int) : LaunchRendererStatus

    /** The one line the Report shows. */
    fun line(): String = when (this) {
        Unknown -> "Launch renderer: not started yet"
        is Ok -> "Launch renderer: OK ($glVersion" + (firstFrameMs?.let { ", first frame $it ms" } ?: "") + ")"
        is Unavailable -> "Launch renderer: off ($reason)"
        is Rejected -> "Launch renderer: a draw check failed once ($reason); the animation stays on and is checked again on the next launch"
    }
}
