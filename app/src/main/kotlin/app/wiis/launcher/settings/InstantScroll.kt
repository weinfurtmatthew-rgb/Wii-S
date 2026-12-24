@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.wiis.launcher.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import app.wiis.launcher.theme.MotionLevel
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Motion Off: focus moving to something cut off by [scroll] puts it in view at once, with no
 * glide. Goes right after that verticalScroll. Calm and Normal keep Compose's own scroll. [spec]
 * says how far to go, for a scroll with rules of its own; else it is Compose's usual shortest way.
 */
@Composable
fun Modifier.instantWhenOff(scroll: ScrollState, spec: BringIntoViewSpec? = null): Modifier =
    if (rememberMotionLevel() == MotionLevel.Off) this then InstantScrollElement(scroll, spec) else this

/** A press's scroll by [by] px: a glide, or with Motion Off there at once. */
suspend fun ScrollState.pressScrollBy(by: Float, level: MotionLevel) {
    if (level == MotionLevel.Off) scrollBy(by) else animateScrollBy(by)
}

private data class InstantScrollElement(val scroll: ScrollState, val spec: BringIntoViewSpec?) : ModifierNodeElement<InstantScrollNode>() {
    override fun create() = InstantScrollNode(scroll, spec)
    override fun update(node: InstantScrollNode) { node.scroll = scroll; node.spec = spec }
}

private class InstantScrollNode(var scroll: ScrollState, var spec: BringIntoViewSpec?) : Modifier.Node(), BringIntoViewModifierNode {
    /** Handled here: the request does not go on to the scroll, which would animate it. */
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) {
        if (!isAttached || !childCoordinates.isAttached) return
        val wanted = boundsProvider() ?: return
        val top = requireLayoutCoordinates().localPositionOf(childCoordinates, wanted.topLeft).y
        val offset = top - scroll.value
        val distance = (spec ?: Shortest).calculateScrollDistance(offset, wanted.height, scroll.viewportSize.toFloat())
        scroll.scrollTo(scroll.value + distance.roundToInt())
    }
}

/** Stay when already in view, or covering it; else the shorter way, as Compose does. */
private object Shortest : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val after = offset + size - containerSize
        return when {
            (offset >= 0f && after <= 0f) || (offset < 0f && after > 0f) -> 0f
            abs(offset) < abs(after) -> offset
            else -> after
        }
    }
}

// A lazy list has no place of its own inside its scroll for that node, so each item gets one.

/** The lazy list's own bounds: what its items are brought into. */
class InstantViewport { var coords: LayoutCoordinates? = null }

/** Null unless Motion is Off, and then the two modifiers below do nothing. */
@Composable
fun rememberInstantViewport(): InstantViewport? {
    val off = rememberMotionLevel() == MotionLevel.Off
    val viewport = remember { InstantViewport() }
    return viewport.takeIf { off }
}

/** Last on the lazy list's modifier. */
fun Modifier.instantViewport(viewport: InstantViewport?): Modifier = if (viewport == null) this else onPlaced { viewport.coords = it }

/** On each item of the list with [state]: focus moving to it puts it in view at once. [spec] as for [instantWhenOff]. */
fun Modifier.instantItem(viewport: InstantViewport?, state: ScrollableState, spec: BringIntoViewSpec? = null, horizontal: Boolean = false): Modifier =
    if (viewport == null) this else this then InstantItemElement(viewport, state, spec, horizontal)

private data class InstantItemElement(val viewport: InstantViewport, val state: ScrollableState, val spec: BringIntoViewSpec?, val horizontal: Boolean) : ModifierNodeElement<InstantItemNode>() {
    override fun create() = InstantItemNode(viewport, state, spec, horizontal)
    override fun update(node: InstantItemNode) { node.viewport = viewport; node.state = state; node.spec = spec; node.horizontal = horizontal }
}

private class InstantItemNode(var viewport: InstantViewport, var state: ScrollableState, var spec: BringIntoViewSpec?, var horizontal: Boolean) :
    Modifier.Node(), BringIntoViewModifierNode {
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) {
        val list = viewport.coords?.takeIf { it.isAttached } ?: return
        if (!isAttached || !childCoordinates.isAttached) return
        val wanted = boundsProvider() ?: return
        val at = list.localPositionOf(childCoordinates, wanted.topLeft)
        val distance = (spec ?: Shortest).calculateScrollDistance(
            if (horizontal) at.x else at.y,
            if (horizontal) wanted.width else wanted.height,
            (if (horizontal) list.size.width else list.size.height).toFloat(),
        )
        if (distance != 0f) state.scrollBy(distance)
        // On to whatever holds this list (a row inside a column); the list itself has nothing left to do.
        if (isAttached && childCoordinates.isAttached) {
            val here = Rect(requireLayoutCoordinates().localPositionOf(childCoordinates, wanted.topLeft), wanted.size)
            bringIntoView { here }
        }
    }
}
