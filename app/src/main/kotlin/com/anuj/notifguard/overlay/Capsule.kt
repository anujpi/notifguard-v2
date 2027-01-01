package com.anuj.notifguard.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.components.drawCordShadow
import com.anuj.notifguard.ui.components.drawSocket
import com.anuj.notifguard.ui.theme.CordColors
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal typealias Drag = Animatable<Offset, AnimationVector2D>

internal fun Drag() = Animatable(Offset.Zero, Offset.VectorConverter)

/** Margin either side of the plate, and air between the camera and its top. */
internal val Edge = 10.dp
private val Gap = 10.dp

/** The widest it swings, about the camera. */
private const val SWING = 3f

/** The clear edge meant for other apps runs this far onto the plate, thinning away. */
private val Taper = 7.dp

/** The socket's centre from the plate's top left corner. */
internal val SocketX = 36.dp
internal val SocketY = 38.dp
private val SocketRadius = 25.dp

/** Where the text starts. */
internal val TextStart = 74.dp

/** No further than the gap, or the plate would start over the camera and its cord over the words. */
private val Fall = Gap

/** Room under the plate for a lower corner to swing down into, and no more: it depends on the width. */
private fun Modifier.swingRoom() = layout { measurable, constraints ->
    val plate = measurable.measure(constraints)
    // And the outer half of the rim.
    val drop = ceil(plate.width / 2 * sin(SWING * PI.toFloat() / 180) + 1.dp.toPx()).toInt()
    layout(plate.width, plate.height + drop) { plate.place(0, 0) }
}

/** How a hung plate is moving: the cord drops, the plate follows it and swings once from the camera. */
internal class Hang(reduced: Boolean) {
    /** How far down from the camera the cord has got. */
    val cord = Animatable(if (reduced) 1f else 0f)
    /** How far above its place the plate is, in falls. */
    val lift = Animatable(if (reduced) 0f else 1f)
    /** The swing, in parts of [SWING]. */
    val swing = Animatable(0f)
    /** Nothing of the plate is drawn before this is 1, and then all of it. */
    val plate = Animatable(if (reduced) 1f else 0f)
    val fade = Animatable(if (reduced) 0f else 1f)
    val press = Animatable(0f)
    /** How many falls take the whole plate past the top of the screen. */
    var exit = 12f

    /** [sway] = how much of the swing it lands with. */
    suspend fun enter(reduced: Boolean, sway: Float = 1f) = coroutineScope {
        if (reduced) {
            fade.animateTo(1f, tween(220))
            return@coroutineScope
        }
        launch { cord.animateTo(1f, tween(60, easing = easeIn)) }
        // The cord gets there first; the plate comes already hung on it.
        delay(60)
        plate.snapTo(1f)
        launch { lift.animateTo(0f, spring(0.62f, 520f)) }
        delay(60)
        swing.snapTo(sway)
        swing.animateTo(0f, spring(0.3f, 130f))
    }

    /** Reeled up past the top edge. */
    suspend fun reel(reduced: Boolean) {
        if (reduced) {
            fade.animateTo(0f, tween(160))
            return
        }
        swing.stop()
        coroutineScope {
            // Once the socket is off the screen, what is left of the cord goes back into the camera.
            launch {
                delay(130)
                cord.animateTo(0f, tween(130))
            }
            lift.animateTo(exit, tween(260, easing = easeIn))
        }
    }

    /** Thrown: the plate comes off its cord, which runs back up into the camera. */
    suspend fun letGo() = coroutineScope {
        launch { cord.animateTo(0f, tween(180, easing = easeIn)) }
        fade.animateTo(0f, tween(230))
    }
}

/**
 * A green plate hung from the camera by the sender's cord, which goes into a socket at its left.
 * A group has three thin cords that meet there. The cords run above the plate and down its left
 * margin, never over what is written on it.
 */
@Composable
internal fun HungPlate(
    stage: Stage,
    colors: CordColors,
    group: Boolean,
    hang: Hang,
    drag: Drag,
    gestures: Modifier,
    modifier: Modifier = Modifier,
    act: Act? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val board = LocalBoard.current
    val top = with(LocalDensity.current) { plateTop(stage).toDp() }
    Box(modifier.fillMaxWidth().padding(start = Edge, end = Edge, top = top).swingRoom()) {
        Box(
            Modifier
                .fillMaxWidth()
                .then(gestures)
                .onSizeChanged { act?.plate = it }
                .graphicsLayer {
                    // Cords reach outside the plate; an offscreen alpha layer would cut them off.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    alpha = hang.fade.value
                    translationX = drag.value.x
                    translationY = drag.value.y + plateShift(hang, act)
                    rotationZ = plateTurn(hang, act)
                    transformOrigin = TransformOrigin(
                        (stage.holeX - Edge.toPx()) / size.width.coerceAtLeast(1f),
                        (stage.holeY - top.toPx()) / size.height.coerceAtLeast(1f),
                    )
                }
                .drawWithCache {
                    val d = 1.dp.toPx()
                    hang.exit = (top.toPx() + size.height + 24 * d) / Fall.toPx()
                    val radius = CornerRadius(10 * d)
                    val plate = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, radius)) }
                    val rim = Stroke(2 * d)
                    val bare = SolidColor(Color.White)
                    val taper = Brush.verticalGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), startY = -d, endY = Taper.toPx())
                    val cords = Path()
                    val stroke = CordStroke((if (group) 4.6f else 9f) * d)
                    val socket = Offset(SocketX.toPx(), SocketY.toPx())
                    val holeX = stage.holeX - Edge.toPx()
                    val holeY = stage.holeY - top.toPx()
                    val props = act?.let { Props(it, colors, plate, Offset(holeX, holeY), d) }
                    onDrawWithContent {
                        val reach = hang.cord.value
                        // The camera stays put while the plate moves under it.
                        val cx = holeX - drag.value.x
                        val cy = holeY - drag.value.y - plateShift(hang, act)
                        cords.rewind()
                        if (props?.cords(cords, cx, cy, reach) == true) {
                            // It runs its own.
                        } else if (group) {
                            for (i in -1..1) cords.hangingCord(cx, cy, socket.x + i * 9 * d, socket.y - abs(i) * 2 * d, i * 7 * d, reach, d)
                        } else {
                            cords.hangingCord(cx, cy, socket.x, socket.y, 0f, reach, d)
                        }
                        val hung = hang.plate.value > 0f
                        if (hung) {
                            props?.run { behind(cx, cy, reach) }
                            drawPath(plate, board.ground)
                            drawPath(plate, board.line, style = rim)
                            clipPath(plate) { drawCordShadow(cords, stroke) }
                        }
                        // One cord over rim and plate alike; only its clear edge, meant for other apps, thins away.
                        drawPath(cords, if (hung) taper else bare, style = stroke.halo)
                        if (hung) drawSocket(socket, SocketRadius.toPx(), board.line)
                        drawCord(cords, colors, stroke, lift = 0f)
                        if (hung) {
                            props?.run { front() }
                            drawContent()
                        }
                        if (reach > 0f) {
                            if (stage.camera) drawCircle(Color.Black, stage.holeRadius, Offset(cx, cy)) else drawSocket(Offset(cx, cy), 9 * d, board.line)
                        }
                    }
                },
            content = content,
        )
    }
}

/** From the top of the window to the plate's own top, in pixels. */
internal fun Density.plateTop(stage: Stage) =
    // A socket drawn for want of a camera is wider than the spot it stands on.
    stage.holeY + (if (stage.camera) stage.holeRadius else 9.dp.toPx()) + Gap.toPx()

/** How far the plate is from its place, apart from a finger dragging it. */
internal fun Density.plateShift(hang: Hang, act: Act?) =
    -hang.lift.value * Fall.toPx() + hang.press.value * 3.dp.toPx() + (act?.dip ?: 0f) * density

/** Degrees about the camera. */
internal fun plateTurn(hang: Hang, act: Act?) = SWING * hang.swing.value.coerceIn(-1f, 1f) + (act?.tilt ?: 0f)

/** The control points of a hanging cord, from the camera to the socket: eight numbers, x then y. */
internal fun hanging(cx: Float, cy: Float, sx: Float, sy: Float, spread: Float, d: Float): FloatArray {
    val tall = ((sy - cy) / (69 * d)).coerceIn(0f, 1.6f)
    val wide = cx - sx
    return floatArrayOf(
        cx, cy,
        cx - wide * 0.1f, cy + (36 * d + spread) * tall,
        sx + wide * 0.1f + spread * 1.4f, min(sy - 68 * d * tall + spread * 0.9f, max(sy, cy)),
        sx, sy,
    )
}

/**
 * From the camera at ([cx], [cy]) out along the top and down into the socket at ([sx], [sy]),
 * stopping [reach] of the way. [spread] parts a group's cords on the way.
 */
private fun Path.hangingCord(cx: Float, cy: Float, sx: Float, sy: Float, spread: Float, reach: Float, d: Float) {
    if (reach > 0f) curve(hanging(cx, cy, sx, sy, spread, d), reach)
}

/** The first [reach] of the curve through [p], see [hanging]. */
internal fun Path.curve(p: FloatArray, reach: Float = 1f) {
    val t = reach.coerceIn(0f, 1f)
    val abx = mix(p[2], p[4], t)
    val aby = mix(p[3], p[5], t)
    val x1 = mix(p[0], p[2], t)
    val y1 = mix(p[1], p[3], t)
    val x2 = mix(x1, abx, t)
    val y2 = mix(y1, aby, t)
    val x3 = mix(x2, mix(abx, mix(p[4], p[6], t), t), t)
    val y3 = mix(y2, mix(aby, mix(p[5], p[7], t), t), t)
    moveTo(p[0], p[1])
    cubicTo(x1, y1, x2, y2, x3, y3)
}

/** Downward pull that gets heavier the further it goes. */
private fun rubber(distance: Float, limit: Float) = limit * (1 - 1 / (distance * 0.55f / limit + 1))

/** [leaving] = it is on its way out, and a touch must not stop it there. */
internal fun Modifier.bannerGestures(
    drag: Drag,
    scope: CoroutineScope,
    leaving: () -> Boolean,
    onPressed: (Boolean) -> Unit,
    onTap: () -> Unit,
    onPull: () -> Unit,
    onThrow: (target: Offset, velocity: Velocity) -> Unit,
) = pointerInput(drag) {
    awaitEachGesture {
        val down = awaitFirstDown()
        if (leaving()) return@awaitEachGesture
        onPressed(true)
        val tracker = VelocityTracker()
        tracker.addPosition(down.uptimeMillis, down.position)
        var total = Offset.Zero
        var sideways: Boolean? = null
        // The banner can change under the finger, which cuts the gesture off: no longer held, but not a tap either.
        var cut = false
        try {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                cut = !change.pressed && change.isConsumed
                tracker.addPosition(change.uptimeMillis, change.position)
                total += change.positionChange()
                change.consume()
                if (sideways == null && total.getDistance() > viewConfiguration.touchSlop) sideways = abs(total.x) > abs(total.y)
                sideways?.let { horizontal ->
                    val to = when {
                        horizontal -> Offset(total.x, 0f)
                        total.y < 0 -> Offset(0f, total.y)
                        else -> Offset(0f, rubber(total.y, 90.dp.toPx()))
                    }
                    scope.launch { drag.snapTo(to) }
                }
                if (!change.pressed) break
            }
        } finally {
            onPressed(false)
        }
        if (leaving()) return@awaitEachGesture
        if (cut) {
            scope.launch { drag.animateTo(Offset.Zero, spring(0.62f, 420f)) }
            return@awaitEachGesture
        }
        val velocity = tracker.calculateVelocity()
        val fling = 800.dp.toPx()
        when {
            sideways == null -> onTap()
            sideways == true && (abs(total.x) > size.width * 0.32f || abs(velocity.x) > fling && velocity.x * total.x > 0) ->
                onThrow(Offset(if (total.x > 0) size.width * 1.2f else -size.width * 1.2f, 0f), velocity)
            sideways == false && (total.y < -36.dp.toPx() || velocity.y < -fling) ->
                onThrow(Offset(0f, -size.height - 120.dp.toPx()), velocity)
            else -> {
                if (sideways == false && total.y > 40.dp.toPx()) onPull()
                scope.launch { drag.animateTo(Offset.Zero, spring(0.62f, 420f)) }
            }
        }
    }
}
