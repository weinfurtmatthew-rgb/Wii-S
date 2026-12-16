package app.wiis.launcher

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * Where an error thrown in a background job of [AppGraph.scope] ends up, instead of Android's
 * crash handler. It logs the exception's class and the first frame inside Wii-S, and never the
 * message: an HttpURLConnection error carries the full URL, which can hold a RetroAchievements key.
 */
object BackgroundErrors {
    private const val TAG = "WiisBackground"

    /** One line for [e]: its class name and the first stack frame in app.wiis. No message. */
    fun describe(e: Throwable): String {
        val frame = e.stackTrace.firstOrNull { it.className.startsWith("app.wiis") }
        return e.javaClass.name + (frame?.let { " at ${it.className}.${it.methodName}(${it.fileName}:${it.lineNumber})" } ?: "")
    }

    /** Sink for the log line; tests replace it. */
    @Volatile var log: (String) -> Unit = { line -> runCatching { Log.w(TAG, line) } }

    fun report(e: Throwable) {
        if (e is CancellationException) return
        runCatching { log(describe(e)) }
    }

    /** Runs [block]; a failure is reported and swallowed (a cancellation still passes), so a loop that calls this keeps going. */
    inline fun guarded(block: () -> Unit) {
        try { block() } catch (e: CancellationException) { throw e } catch (e: Throwable) { report(e) }
    }

    val handler: CoroutineExceptionHandler = CoroutineExceptionHandler { _, e -> report(e) }
}

/** A save that failed (usually a full disk); the message is the text to show, with nothing from the system in it. */
class SaveFailedException(message: String) : java.io.IOException(message)
