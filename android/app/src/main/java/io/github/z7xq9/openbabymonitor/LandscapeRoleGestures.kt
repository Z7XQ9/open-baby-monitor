package io.github.z7xq9.openbabymonitor

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Home owns role-navigation gestures in landscape. Read the absolute finger
 * displacement in the current screen's coordinate system at Initial pass,
 * before a nested vertical scroller can claim the gesture.
 * Negative Y is up, positive Y is down, in either landscape rotation.
 */
@Composable
internal fun Modifier.landscapeHomeRoleGesture(
    onChild: () -> Unit,
    onParent: () -> Unit
): Modifier {
    val childAction = rememberUpdatedState(onChild)
    val parentAction = rememberUpdatedState(onParent)
    return this.pointerInput(Unit) {
        val activation = maxOf(24.dp.toPx(), viewConfiguration.touchSlop)
        val completion = 40.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val origin = down.position
            var vertical = false
            var rejected = false
            var cancelled = false
            var displacementY = 0f
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (event.changes.any { it.id != down.id && it.pressed }) cancelled = true
                val dx = change.position.x - origin.x
                val dy = change.position.y - origin.y
                displacementY = dy
                if (!vertical && !rejected && !cancelled) {
                    if (abs(dx) >= activation && abs(dx) > abs(dy)) rejected = true
                    else if (abs(dy) >= activation && abs(dy) > abs(dx)) vertical = true
                }
                if (vertical) change.consume()
                if (!change.pressed) {
                    if (!cancelled && vertical && abs(displacementY) >= completion) {
                        if (displacementY < 0f) childAction.value() else parentAction.value()
                    }
                    break
                }
            }
        }
    }
}

/** Keep the parent page's existing upward return without native pager swipes.
 * Its content scroller has priority; the title/footer and unconsumed drags
 * provide a return gesture, in addition to the explicit exit button.
 */
@Composable
internal fun Modifier.landscapeParentReturnGesture(onReturn: () -> Unit): Modifier {
    val action = rememberUpdatedState(onReturn)
    return this.pointerInput(Unit) {
        var dy = 0f
        detectVerticalDragGestures(
            onDragStart = { dy = 0f },
            onDragCancel = { dy = 0f },
            onDragEnd = {
                if (dy <= -40.dp.toPx()) action.value()
                dy = 0f
            },
            onVerticalDrag = { _, amount -> dy += amount }
        )
    }
}
