@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.wiis.launcher.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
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
