package app.wiis.launcher.launch

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.launcher.AppGraph
import kotlinx.coroutines.delay

/**
 * One window's 3D layer, composed over the interface. With Launch animation Off (or a renderer that cannot start) nothing is composed:
 * no view, no context. Otherwise one view is parked at 1x1 dp (drawing nothing, taking no touch) and fills the window while a sequence
 * runs, then, once its last frame has cleared, is taken out of the window (hidden) until the next run: a surface on top would otherwise keep its last buffer.
 */
@Composable
fun LaunchStage(side: LaunchSide, onViewLost: (Boolean) -> Unit = {}) {
    // No graph (a preview or a test of a single screen): no 3D layer.
    val graph = LocalLaunchGraph.current ?: return
    val chosen by graph.launchAnimation.collectAsStateWithLifecycle()
    val status by graph.shared.launchRenderer.collectAsStateWithLifecycle()
    // The setting and Android's "remove animations" are read here, so turning the animation Off removes the view.
    val setting = LaunchSetting.effective(chosen, graph.themes.systemAnimationsOff)
    if (setting == LaunchSetting.Off || status is LaunchRendererStatus.Unavailable) return
    StageContent(graph, side, onViewLost)
}

@Composable
private fun StageContent(graph: AppGraph, side: LaunchSide, onViewLost: (Boolean) -> Unit) {
    val run by graph.shared.launch.run.collectAsStateWithLifecycle()
    val active = run != null
    // Parked again a moment after the last frame (which clears the screen), not at once.
    var filling by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (active) filling = true else { delay(PARK_DELAY_MS); filling = false }
    }
    val context = LocalContext.current
    // TalkBack: one polite "Starting {title}" when a run begins (top window only, so it is said once). The 3D view itself stays hidden from accessibility.
    val runId = run?.id
    LaunchedEffect(runId) { run?.let { if (side == LaunchSide.Top) announceStarting(context, it.title) } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = remember(side) {
        try {
            // Ask EGL first, here on the main thread: a device that cannot give a config or a context would kill the view's own thread.
            val probeStart = System.nanoTime()
            graph.launchEglProbe()
            LaunchGlReport.probeMs = (System.nanoTime() - probeStart) / 1_000_000
            val assets = LaunchAssets(context.assets)
            val renderer = LaunchRenderer(side, assets, graph.shared.launch, LaunchTime::now, graph::reportLaunchRenderer)
            LaunchGlView(context, side, renderer, onViewLost)
        } catch (e: Exception) {
            // No 3D layer on this device: launching takes the Off path from now on.
            graph.reportLaunchRenderer(LaunchRendererStatus.Unavailable(e.javaClass.simpleName))
            null
        } catch (e: LinkageError) {
            // The EGL classes or a library are missing: the same.
            graph.reportLaunchRenderer(LaunchRendererStatus.Unavailable(e.javaClass.simpleName))
            null
        }
    } ?: return
    DisposableEffect(view, lifecycle) {
        graph.shared.setStage(side, true)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> { LaunchGlReport.fact(side, "stop", "the window paused"); view.onPause() }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onResume()
        onDispose {
            lifecycle.removeObserver(observer)
            graph.shared.setStage(side, false)
            view.onPause()
        }
    }
    AndroidView(
        factory = { view },
        modifier = if (active || filling) Modifier.fillMaxSize() else Modifier.size(1.dp),
        update = { it.setActive(active); it.setShown(active || filling) },
    )
}

private const val PARK_DELAY_MS = 120L

/** One polite announcement for screen readers ("Starting {title}"); nothing is sent when no screen reader is on. */
internal fun announceStarting(context: android.content.Context, title: String) {
    val manager = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java) ?: return
    if (!manager.isEnabled) return
    val event = android.view.accessibility.AccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_ANNOUNCEMENT)
    event.packageName = context.packageName
    event.className = "app.wiis.launcher.launch.LaunchStage"
    event.text.add("Starting $title")
    manager.sendAccessibilityEvent(event)
}
