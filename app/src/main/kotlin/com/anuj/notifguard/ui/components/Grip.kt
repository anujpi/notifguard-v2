package com.anuj.notifguard.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** This close to its socket a plug is held by it. */
private val Hold = 16.dp

/** The plug a finger has hold of, or that is still swinging to where it was let go. One at a time. */
@Stable
class Grip internal constructor(private val scope: CoroutineScope) {
    internal var id by mutableStateOf<Long?>(null)
        private set
    private val spot = Animatable(Offset.Zero, Offset.VectorConverter)
    private var settling: Job? = null

    /** From its socket's centre, in pixels. */
    internal val at get() = spot.value

    internal fun take(id: Long, from: Offset) {
        settling?.cancel()
        this.id = id
        move(from)
    }

    internal fun move(to: Offset) {
        scope.launch { spot.snapTo(to) }
    }

    /** Springs to [rest], and is held there until [done], so that the page can't draw it back where it was in between. */
    internal fun letGo(rest: Offset, still: Boolean, done: () -> Boolean) {
        settling = scope.launch {
            if (still) spot.snapTo(rest) else spot.animateTo(rest, spring(0.42f, 420f, Offset(0.5f, 0.5f)))
            withTimeoutOrNull(1_000) { snapshotFlow(done).first { it } }
            id = null
        }
    }
}

@Composable
fun rememberGrip(): Grip {
    val scope = rememberCoroutineScope()
    return remember { Grip(scope) }
}

/**
 * Lets a finger pull the plug out of the socket in this space and push it back in. It starts on a pull sideways or a long
 * press, as a stroke up or down here still scrolls the page.
 *
 * @param loose where the plug hangs when it is out, from its socket
 * @param anyWay a pull in any direction starts it, for a space that is only the plug's
 * @param onPlug called when it is let go somewhere else than it was: true in its socket, false out of it
 */
fun Modifier.pluggable(
    grip: Grip,
    id: Long,
    plugged: Boolean,
    loose: DpOffset = DpOffset(LooseX.dp, LooseY.dp),
    hold: Dp = Hold,
    anyWay: Boolean = false,
    onPlug: (Boolean) -> Unit,
): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val still = LocalReducedMotion.current
    val now by rememberUpdatedState(plugged)
    val change by rememberUpdatedState(onPlug)
    pointerInput(grip, id, loose, hold) {
        val hangs = Offset(loose.x.toPx(), loose.y.toPx())
        val near = hold.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var start = Offset.Zero
            val first: PointerInputChange = try {
                withTimeout(viewConfiguration.longPressTimeoutMillis) {
                    if (anyWay) awaitTouchSlopOrCancellation(down.id) { pulled, over ->
                        pulled.consume()
                        start = over
                    } else awaitHorizontalTouchSlopOrCancellation(down.id) { pulled, over ->
                        pulled.consume()
                        start = Offset(over, 0f)
                    }
                } ?: return@awaitEachGesture
            } catch (_: PointerEventTimeoutCancellationException) {
                down
            }
            val was = now
            // Caught while it still swings, it goes on from there.
            val swinging = grip.id == id
            var raw = (if (swinging) grip.at else if (was) Offset.Zero else hangs) + start
            var held = !swinging && raw.getDistance() < near
            // Held by its socket it gives a little, and then it comes out at once.
            fun shown() = if (held) raw * 0.25f else raw
            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
            grip.take(id, shown())
            fun follow(to: PointerInputChange) {
                raw += to.positionChange()
                to.consume()
                val inside = raw.getDistance() < near
                if (inside != held) {
                    held = inside
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                }
                grip.move(shown())
            }
            val dropped = drag(first.id) { follow(it) }
            // A long press isn't a tap as well.
            currentEvent.changes.forEach { it.consume() }
            // Taken over by something else, such as a second finger's scroll: as it was.
            val into = if (dropped) held else was
            grip.letGo(if (into) Offset.Zero else hangs, still) { now == into || !dropped }
            if (into != was) change(into)
        }
    }
}
