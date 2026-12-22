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
    // Warm-up: a view that is out of the window has no surface, so no context, and the shaders would be built inside the run's pre-roll. For a moment
    // after the window resumes the view is kept in the window at 1 dp (it draws only a cleared frame) until its programs are built, then hidden.
    var warming by remember(view) { mutableStateOf(true) }
    LaunchedEffect(view, warming) {
        if (!warming) return@LaunchedEffect
        var waited = 0L
        // Up to 1.5 s while a surface exists (the programs are being built); a window that has no surface after 0.3 s is not coming up soon, so the view is hidden.
        while (!view.isWarm && waited < (if (view.holder.surface?.isValid == true) WARM_MAX_MS else WARM_NO_SURFACE_MS)) { delay(WARM_POLL_MS); waited += WARM_POLL_MS }
        warming = false
    }
    DisposableEffect(view, lifecycle) {
        graph.shared.setStage(side, true)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    view.onResume()
                    warming = true
                    // Back from a stop: the view follows the sequence again (a run that ended while this window was stopped left it hidden).
                    val running = graph.shared.launch.current != null
                    view.setActive(running); view.setShown(true) // a run, or the warm-up
                }
                // A paused window (the emulator is opening over Home) keeps drawing: the glow, the fade and the black hold run until the window is covered.
                Lifecycle.Event.ON_PAUSE -> LaunchGlReport.fact(side, "stop", "the window paused")
                // A stopped window is no longer drawn to and its lifecycle-aware collection of the run (and its frame clock) has stopped, so the run ending would never reach the view: hide it, then stop its thread.
                Lifecycle.Event.ON_STOP -> { view.setActive(false); view.setShown(false); view.onPause(); view.goneCold() }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            graph.shared.setStage(side, false)
            view.onPause()
        }
    }
    AndroidView(
        factory = { view },
        modifier = if (active || filling) Modifier.fillMaxSize() else Modifier.size(1.dp),
        update = { it.setActive(active); it.setShown(active || filling || warming) },
    )
}

private const val PARK_DELAY_MS = 120L
private const val WARM_POLL_MS = 50L
private const val WARM_MAX_MS = 1500L
private const val WARM_NO_SURFACE_MS = 300L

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
