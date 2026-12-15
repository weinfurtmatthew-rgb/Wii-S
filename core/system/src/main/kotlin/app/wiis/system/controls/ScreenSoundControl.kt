package app.wiis.system.controls

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Resources
import android.database.ContentObserver
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

/**
 * Brightness, auto-brightness and screen timeout (Settings.System, watched with a ContentObserver).
 *
 * Changing them needs "Modify system settings" (`WRITE_SETTINGS`, granted on Android's page for
 * Wii-S, never by a dialog); without it every setter returns false. This is the top screen's
 * brightness only: the bottom screen's backlight is AYN's own and has no public setting.
 * While auto-brightness is on, Android treats a written value as a hint and keeps adjusting.
 */
internal class ScreenControl(private val app: Context) {
    private val resolver = app.contentResolver
    val state = MutableStateFlow(ScreenState())
    private var registered = false

    /** The setting's range Android's own slider spans (1..255 unless the device says otherwise). */
    private val range: IntRange by lazy { deviceBrightnessRange() }

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) = read()
    }

    fun canWrite(): Boolean = runCatching { Settings.System.canWrite(app) }.getOrDefault(false)

    fun read() {
        val value = runCatching { Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS) }.getOrNull()
        val auto = runCatching {
            Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        }.getOrNull()
        val timeout = runCatching { Settings.System.getLong(resolver, Settings.System.SCREEN_OFF_TIMEOUT) }.getOrNull()
        state.update { s ->
            // Keep the slider's own position when it maps to the stored value (no snapping back).
            val brightness = when {
                value == null -> s.brightness
                BrightnessCurve.toValue(s.brightness, range.first, range.last) == value -> s.brightness
                else -> BrightnessCurve.toPosition(value, range.first, range.last)
            }
            s.copy(brightness = brightness, auto = auto ?: s.auto, timeoutMillis = timeout ?: s.timeoutMillis)
        }
    }

    fun register() {
        if (!registered) {
            runCatching {
                listOf(Settings.System.SCREEN_BRIGHTNESS, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_OFF_TIMEOUT)
                    .forEach { resolver.registerContentObserver(Settings.System.getUriFor(it), false, observer) }
            }.onSuccess { registered = true }
        }
        read()
    }

    fun unregister() {
        if (registered) runCatching { resolver.unregisterContentObserver(observer) }
        registered = false
    }

    fun setBrightness(position: Float): Boolean {
        if (!canWrite()) return false
        val p = position.coerceIn(0f, 1f)
        val ok = runCatching {
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, BrightnessCurve.toValue(p, range.first, range.last))
        }.getOrDefault(false)
        if (ok) state.update { it.copy(brightness = p) }
        return ok
    }

    fun setAuto(on: Boolean): Boolean {
        if (!canWrite()) return false
        val mode = if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        val ok = runCatching { Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, mode) }.getOrDefault(false)
        if (ok) state.update { it.copy(auto = on) }
        return ok
    }

    fun setTimeout(millis: Long): Boolean {
        if (!canWrite() || millis <= 0 || millis > Int.MAX_VALUE) return false
        val ok = runCatching { Settings.System.putInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT, millis.toInt()) }.getOrDefault(false)
        if (ok) state.update { it.copy(timeoutMillis = millis) }
        return ok
    }

    /**
     * Android 13 keeps the slider's range as floats (config_screenBrightnessSettingMinimumFloat /
     * MaximumFloat) and maps the 1..255 setting onto 0..1 linearly. Read them when the platform
     * exposes them; otherwise the full 1..255.
     */
    @SuppressLint("DiscouragedApi") // the framework's own config values have no public API
    private fun deviceBrightnessRange(): IntRange = runCatching {
        val res = Resources.getSystem()
        fun float(name: String): Float? {
            val id = res.getIdentifier(name, "dimen", "android")
            return if (id != 0) res.getFloat(id) else null
        }
        val min = float("config_screenBrightnessSettingMinimumFloat")
        val max = float("config_screenBrightnessSettingMaximumFloat")
        if (min == null || max == null || min !in 0f..1f || max !in 0f..1f || max <= min) return@runCatching DEFAULT_RANGE
        fun toInt(f: Float) = (BrightnessCurve.MIN + f * (BrightnessCurve.MAX - BrightnessCurve.MIN)).roundToInt()
        toInt(min)..toInt(max)
    }.getOrDefault(DEFAULT_RANGE).let { if (it.last > it.first) it else DEFAULT_RANGE }

    private companion object {
        val DEFAULT_RANGE = BrightnessCurve.MIN..BrightnessCurve.MAX
    }
}

/**
 * Media volume (STREAM_MUSIC). Changing it needs no permission. [SoundState.muted] is the device's
 * ringer being on silent or vibrate. Watched via the (unofficial but long-standing)
 * "android.media.VOLUME_CHANGED_ACTION" broadcast and the ringer-mode broadcast.
 */
internal class SoundControl(private val app: Context) {
    private val audio: AudioManager? = app.getSystemService(AudioManager::class.java)
    val state = MutableStateFlow(SoundState())
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = read()
    }

    fun read() {
        val am = audio ?: return
        runCatching {
            state.value = SoundState(
                volume = am.getStreamVolume(AudioManager.STREAM_MUSIC),
                max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1),
                muted = am.ringerMode != AudioManager.RINGER_MODE_NORMAL,
            )
        }
    }

    fun register() {
        if (!registered) {
            val filter = IntentFilter().apply {
                addAction(VOLUME_CHANGED_ACTION)
                addAction(STREAM_MUTE_CHANGED_ACTION)
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            }
            runCatching { ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_EXPORTED) }
                .onSuccess { registered = true }
        }
        read()
    }

    fun unregister() {
        if (registered) runCatching { app.unregisterReceiver(receiver) }
        registered = false
    }

    /** No flags: Android's own volume bar doesn't appear over Wii-S's slider. */
    fun setVolume(level: Int) {
        val am = audio ?: return
        val target = level.coerceIn(0, state.value.max)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
            .onSuccess { state.update { it.copy(volume = target) } }
        read()
    }

    private companion object {
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        const val STREAM_MUTE_CHANGED_ACTION = "android.media.STREAM_MUTE_CHANGED_ACTION"
    }
}
