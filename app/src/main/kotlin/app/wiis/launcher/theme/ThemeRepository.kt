package app.wiis.launcher.theme

import android.content.Context
import android.net.Uri
import android.text.format.DateFormat
import androidx.core.content.edit
import app.wiis.designsystem.ThemeSpec
import app.wiis.emulator.art.readCapped
import app.wiis.emulator.art.writeAtomically
import app.wiis.launcher.SaveFailedException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * This device's own choices that win over the theme (Settings › Wii-S › Clock, hints & motion and
 * Date & time): stored in prefs, the theme file stays as it is. Null: as the theme says.
 */
/** How much Settings animates (Wii-S › Clock, hints & motion): Off is instant, Calm fades, Normal grows popups and Settings out of the status pill and slides pages. */
enum class MotionLevel(val id: String, val title: String) {
    Off("off", "Off"), Calm("calm", "Calm"), Normal("normal", "Normal");

    companion object {
        fun of(id: String?): MotionLevel? = entries.firstOrNull { it.id == id }
    }
}

data class DeviceLook(
    /** "android" (Android's 12/24-hour setting), "12" or "24". */
    val clock: String = CLOCK_ANDROID,
    val hints: Boolean? = null,
    /** The old "Reduce motion" switch, still stored: on means Calm, off means Normal. */
    val reduceMotion: Boolean? = null,
    /** The chosen motion strength; null: not chosen, so Android's "remove animations" and the theme decide. */
    val motion: MotionLevel? = null,
    val showDate: Boolean? = null,
) {
    /** [spec] with these choices applied; [android24] is Android's own 24-hour setting. */
    fun applyTo(spec: ThemeSpec, android24: Boolean, systemAnimationsOff: Boolean = false): ThemeSpec = spec.copy(
        header = spec.header.copy(
            clock24h = when (clock) { "12" -> false; "24" -> true; else -> android24 },
            showDate = showDate ?: spec.header.showDate,
        ),
        hints = spec.hints.copy(show = hints ?: spec.hints.show),
        // Everything else in Wii-S treats Off and Calm as "reduce motion".
        motion = spec.motion.copy(reduceMotion = level(spec, systemAnimationsOff) != MotionLevel.Normal),
    )

    /** The strength in force: the choice, else Off when Android removes animations, else the theme's own say. */
    fun level(spec: ThemeSpec, systemAnimationsOff: Boolean): MotionLevel =
        motion ?: when {
            systemAnimationsOff -> MotionLevel.Off
            spec.motion.reduceMotion -> MotionLevel.Calm
            else -> MotionLevel.Normal
        }

    companion object {
        const val CLOCK_ANDROID = "android"
    }
}

/**
 * The active theme: an imported theme.json (exported from the Design Workbench) if there is one,
 * otherwise the built-in proposal in assets/theme/default.json, with this device's [DeviceLook]
 * applied over it. Every screen reads [spec], so the device's choices reach them all.
 */
class ThemeRepository(private val context: Context) {
    private val file = File(context.filesDir, "theme.json")
    private val prefs by lazy { context.getSharedPreferences("wiis", Context.MODE_PRIVATE) }

    private val _theme = MutableStateFlow(load())

    /** The theme as its file says, before the device's own choices. */
    val theme: StateFlow<ThemeSpec> = _theme.asStateFlow()

    private val _look = MutableStateFlow(loadLook())
    val look: StateFlow<DeviceLook> = _look.asStateFlow()

    private var android24 = android24()
    private var animationsOff = systemAnimationsOff()

    /** Android's "Remove animations" is on (Launch animation counts it as Off until a choice is made). */
    val systemAnimationsOff: Boolean get() = animationsOff

    private val _spec = MutableStateFlow(_look.value.applyTo(_theme.value, android24, animationsOff))

    private val _motion = MutableStateFlow(_look.value.level(_theme.value, animationsOff))

    /** How much Settings animates now (see [MotionLevel]). */
    val motion: StateFlow<MotionLevel> = _motion.asStateFlow()

    /** What the screens draw from: the theme with the device's choices applied. */
    val spec: StateFlow<ThemeSpec> = _spec.asStateFlow()

    val isImported: Boolean get() = file.exists()

    fun builtIn(): ThemeSpec =
        ThemeSpec.parse(context.assets.open("theme/default.json").bufferedReader().use { it.readText() })

    private fun load(): ThemeSpec =
        if (file.exists()) runCatching { ThemeSpec.parse(file.readText()) }.getOrElse { builtIn() } else builtIn()

    /**
     * Reads, validates, saves and only then activates a theme file. The previous theme stays, on
     * screen and on disk, if the file is invalid or can't be saved.
     */
    fun import(uri: Uri): Result<ThemeSpec> = runCatching {
        val text = context.contentResolver.openInputStream(uri)?.use { input ->
            try {
                String(input.readCapped(limit = MAX_BYTES))
            } catch (e: app.wiis.emulator.art.TooBigException) {
                throw IllegalArgumentException("That file is too large to be a theme.")
            }
        } ?: error("Couldn't open that file.")
        val spec = ThemeSpec.parse(text)
        require(spec.schema <= SUPPORTED_SCHEMA) { "This theme needs a newer version of Wii-S." }
        try {
            writeAtomically(file, ThemeSpec.encode(spec).toByteArray())
        } catch (e: java.io.IOException) {
            throw SaveFailedException("Couldn't save the theme. The storage may be full.")
        }
        _theme.value = spec
        publish()
        spec
    }

    fun reset() {
        file.delete()
        _theme.value = builtIn()
        publish()
    }

    /** Changes this device's own choices (they're kept until changed again). */
    fun setLook(change: (DeviceLook) -> DeviceLook) {
        val next = change(_look.value)
        prefs.edit {
            putString(KEY_CLOCK, next.clock)
            putBool(KEY_HINTS, next.hints)
            // The old switch keeps its key, so an older Wii-S reading it still sees something sensible.
            putBool(KEY_MOTION, next.motion?.let { it != MotionLevel.Normal } ?: next.reduceMotion)
            if (next.motion == null) remove(KEY_LEVEL) else putString(KEY_LEVEL, next.motion.id)
            putBool(KEY_DATE, next.showDate)
        }
        _look.value = next
        publish()
    }

    /** Android's 12/24-hour setting may have changed (coming back from Android's settings). */
    fun refreshDeviceClock() {
        val now = android24()
        val off = systemAnimationsOff()
        if (now != android24 || off != animationsOff) { android24 = now; animationsOff = off; publish() }
    }

    /** Android's own 12/24-hour setting. */
    fun androidUses24Hour(): Boolean = android24

    private fun publish() {
        _spec.value = _look.value.applyTo(_theme.value, android24, animationsOff)
        _motion.value = _look.value.level(_theme.value, animationsOff)
    }

    /** Android's "Remove animations" (or an animation scale of 0) is on. */
    private fun systemAnimationsOff(): Boolean = runCatching {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)

    private fun android24(): Boolean = runCatching { DateFormat.is24HourFormat(context) }.getOrDefault(false)

    private fun loadLook(): DeviceLook = runCatching {
        DeviceLook(
            clock = prefs.getString(KEY_CLOCK, null) ?: DeviceLook.CLOCK_ANDROID,
            hints = prefs.getBool(KEY_HINTS),
            reduceMotion = prefs.getBool(KEY_MOTION),
            // A stored strength wins; before it existed, the old switch said Calm (on) or Normal (off).
            motion = MotionLevel.of(prefs.getString(KEY_LEVEL, null)) ?: prefs.getBool(KEY_MOTION)?.let { if (it) MotionLevel.Calm else MotionLevel.Normal },
            showDate = prefs.getBool(KEY_DATE),
        )
    }.getOrDefault(DeviceLook())

    private fun android.content.SharedPreferences.getBool(key: String): Boolean? = if (contains(key)) getBoolean(key, false) else null

    private fun android.content.SharedPreferences.Editor.putBool(key: String, value: Boolean?) {
        if (value == null) remove(key) else putBoolean(key, value)
    }

    private companion object {
        const val MAX_BYTES = 1_000_000
        const val SUPPORTED_SCHEMA = 4
        const val KEY_CLOCK = "look_clock"
        const val KEY_HINTS = "look_hints"
        const val KEY_MOTION = "look_reduce_motion"
        const val KEY_LEVEL = "look_motion_level"
        const val KEY_DATE = "look_show_date"
    }
}
