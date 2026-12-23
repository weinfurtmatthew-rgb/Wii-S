package app.wiis.system

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.os.Process
import android.os.UserHandle
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppEntry(
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
) {
    val key: String get() = component.flattenToShortString()
}

/** How starting an app went: it started, it isn't installed any more, or Android refused. */
enum class AppLaunch { Started, NotFound, Refused }

/**
 * Installed launchable apps, kept current through LauncherApps callbacks (no polling).
 * Icons load lazily off the main thread and are cached at a fixed pixel size.
 */
class AppRepository(
    context: Context,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Where the list comes from; tests give their own. Null: Android's LauncherApps. */
    private val loadApps: (() -> List<AppEntry>)? = null,
) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val ownPackage = context.packageName
    private val iconSizePx = (context.resources.displayMetrics.density * 72).toInt()
    private val iconCache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = refresh(packageName)
        override fun onPackageAdded(packageName: String, user: UserHandle) = refresh(packageName)
        override fun onPackageChanged(packageName: String, user: UserHandle) = refresh(packageName)
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refresh(null)
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refresh(null)
    }

    /** One request waits here while a load runs, so loads never overlap and the last request is the last result. */
    private val refreshQueue = Channel<Unit>(Channel.CONFLATED)

    fun start() {
        launcherApps.registerCallback(callback)
        scope.launch(io) {
            for (request in refreshQueue) {
                try {
                    _apps.value = (loadApps ?: ::loadFromAndroid)()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Android's service was busy or went away (a SecurityException, a DeadObjectException): the list stays as it was.
                }
            }
        }
        refresh(null)
    }

    /** Reads the list again (an app was installed, removed or changed). */
    fun refresh(changedPackage: String? = null) {
        if (changedPackage != null) synchronized(iconCache) {
            iconCache.snapshot().keys.filter { it.startsWith("$changedPackage/") }.forEach(iconCache::remove)
        }
        refreshQueue.trySend(Unit)
    }

    private fun loadFromAndroid(): List<AppEntry> =
        launcherApps.getActivityList(null, Process.myUserHandle())
            .filter { it.componentName.packageName != ownPackage }
            .map { AppEntry(it.label.toString(), it.componentName, it.user) }
            .sortedBy { it.label.lowercase() }

    suspend fun icon(entry: AppEntry): Bitmap? {
        synchronized(iconCache) { iconCache.get(entry.key) }?.let { return it }
        return withContext(io) {
            val info = launcherApps.resolveActivity(
                android.content.Intent(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
                    .setComponent(entry.component),
                entry.user,
            ) ?: return@withContext null
            info.getIcon(0).toBitmap(iconSizePx, iconSizePx).also { bmp ->
                synchronized(iconCache) { iconCache.put(entry.key, bmp) }
            }
        }
    }

    /** Starts [entry], on [displayId] when given (the caller's own screen), else wherever Android puts it. Never throws. */
    fun launch(entry: AppEntry, displayId: Int? = null): AppLaunch = attemptLaunch(onNotFound = { refresh(null) }) {
        val options = displayId?.let { android.app.ActivityOptions.makeBasic().setLaunchDisplayId(it).toBundle() }
        launcherApps.startMainActivity(entry.component, entry.user, null, options)
    }
}

/**
 * Runs [start] and says how it went. An app that was uninstalled meanwhile is [AppLaunch.NotFound]
 * ([onNotFound] runs, to read the list again); anything else Android throws (a SecurityException, an
 * IllegalArgumentException for a user that is gone) is [AppLaunch.Refused]. Never throws.
 */
fun attemptLaunch(onNotFound: () -> Unit = {}, start: () -> Unit): AppLaunch = try {
    start()
    AppLaunch.Started
} catch (e: ActivityNotFoundException) {
    onNotFound()
    AppLaunch.NotFound
} catch (e: RuntimeException) {
    AppLaunch.Refused
}
