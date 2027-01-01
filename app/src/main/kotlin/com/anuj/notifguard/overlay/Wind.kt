package com.anuj.notifguard.overlay

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.components.drawCordBase
import com.anuj.notifguard.ui.components.drawCordShine
import com.anuj.notifguard.ui.components.drawSocket
import com.anuj.notifguard.ui.theme.CordColors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

internal const val WIND_MILLIS = 1600
private const val SECONDS = WIND_MILLIS / 1000f

// In seconds. The two snaps fall on the strong pulses of the "Two beats" vibration.
private const val CAUGHT = 0.12f
private const val SNAP = 0.22f
private const val AGAIN = 0.72f
private const val SNAP_AGAIN = 0.86f
private const val FREED = 0.94f
private const val GONE = 1.14f
private const val STILL = 1.5f

/** Points along the part from the edge, the part wound on, and the loose end. */
private const val STANDING = 40
private const val WOUND = 150
private const val END = 24

/*
 * Angles are degrees round the camera, clockwise from its right. The cord arrives at the bottom,
 * makes one turn and more, steps outward at the upper right, makes the second and hangs from the right.
 */
private const val FIRST = 90f
private const val STEP_FROM = 450f
private const val STEP_TO = 720f
private const val LAST = 1080f
/** Where the first throw leaves the end. */
private const val ONCE = 470f

/** How much of the end hangs, in dp. */
private const val HANGS = 30f

internal class WindScene(s: Stage) {
    val strand = Strand(STANDING + WOUND + END)

    private val lens = if (s.camera) s.holeRadius / s.dp else 9f
    /** Two turns have to fit above the camera, so the cord is as thick as that room allows. */
    val width = ((s.holeY / s.dp - 0.4f - lens) / 2.33f).coerceIn(3.6f, 5f)
    val stroke = CordStroke(width * s.dp)
    /** For the turn laid over the first: a round end would show where it lifts off. */
    val over = CordStroke(width * s.dp, StrokeCap.Butt)
    val inner = lens + width * 0.5f
    val outer = inner + width * 1.18f
    /** A drawn socket can sit as low as the turns need; the camera cannot move. */
    val centreY = if (s.camera) s.holeY else maxOf(s.holeY, (outer + width * 0.7f) * s.dp)
    /** Where the turns may reach above the centre, in dp. A big lens pushes them down instead of off the screen. */
    val room = centreY / s.dp - width * 0.6f
    /** The far end, in dp from the camera: off the right edge, below the status bar. */
    val farX = s.width / (2 * s.dp) + 8f
    val farY = s.statusBar / s.dp + 30f - s.holeY / s.dp
}

/** A cord thrown from the right edge that catches the camera and winds round it twice. */
internal fun DrawScope.drawWind(progress: Float, s: Stage, colors: CordColors) {
    val scene = s.wind
    val t = progress.coerceIn(0f, 1f) * SECONDS
    if (t <= 0f) return hole(s, scene)
    val strand = scene.strand
    val d = s.dp

    // How far each turn still stands off from tight, and the give after it snaps in.
    val loose = 30f * (1 - t.span(0.15f, SNAP, easeIn)) + give(t - SNAP, 1.9f) + give(t - SNAP_AGAIN, 0.8f)
    val wide = 19f * (1 - t.span(0.78f, SNAP_AGAIN, easeIn)) + give(t - SNAP_AGAIN, 1.5f)
    // The weight of each snap, felt by everything.
    val drop = -give(t - SNAP, 2.6f) - give(t - SNAP_AGAIN, 1.4f)

    val head = head(t)
    val innerX = loose * 0.3f
    var x = 0f
    var y = 0f

    fun set(i: Int) {
        strand.x[i] = s.holeX + x * d
        strand.y[i] = scene.centreY + y * d
    }

    /** A point of the turns at [angle]. */
    fun turn(angle: Float) {
        val step = angle.span(STEP_FROM, STEP_TO, easeInOut)
        val slack = mix(loose, wide, step)
        val cx = slack * 0.3f
        var r = mix(scene.inner, scene.outer, step) + slack
        val a = angle * PI.toFloat() / 180
        // With too little room overhead a turn is drawn down and away from the top edge.
        val spare = (r - scene.room).coerceAtLeast(0f)
        val cy = maxOf(slack * 0.85f, spare) + drop
        x = cx + r * cos(a)
        y = cy + r * sin(a)
    }

    // The standing part, from off the edge to the bottom of the first turn.
    val joinX = innerX
    // The same sum as [turn] makes at its start, also while a snap has pulled the turn past tight.
    val joinY = maxOf(loose * 0.85f, (scene.inner + loose - scene.room).coerceAtLeast(0f)) + drop + scene.inner + loose
    val reach = if (t < CAUGHT) t.span(0f, CAUGHT, easeIn) else 1f
    val freed = t.span(FREED, GONE, easeIn)
    // Taut at each snap, and sagging under its own weight between them.
    val taut = maxOf(pull(t - SNAP), 0.8f * pull(t - SNAP_AGAIN))
    val sag = (mix(16f, 30f, t.span(SNAP, 0.6f, easeInOut)) - 20f * t.span(AGAIN, SNAP_AGAIN)) * (1 - taut) + 34f * freed
    val shiver = give(t - SNAP - 0.015f, 5f) + give(t - SNAP_AGAIN - 0.015f, 3f)
    val run = scene.farX - joinX
    val p1x = scene.farX - run * 0.32f
    val p1y = mix(scene.farY + sag, mix(scene.farY, joinY, 0.33f), taut)
    val p2x = joinX + run * 0.36f
    val p2y = joinY + mix(sag * 0.45f, (scene.farY - joinY) * 0.12f, taut)
    val from = freed
    for (i in 0 until STANDING) {
        val u = mix(from, reach, i / (STANDING - 1f))
        val v = 1 - u
        x = v * v * v * scene.farX + 3 * v * v * u * p1x + 3 * v * u * u * p2x + u * u * u * joinX
        y = v * v * v * scene.farY + 3 * v * v * u * p1y + 3 * v * u * u * p2y + u * u * u * joinY
        // A wave thrown down it on the way in, and the shiver each snap sends back.
        val arch = sin(u * PI.toFloat())
        val thrown = 11f * sin(u * 7.5f - t * 44f) * arch * (1 - t.span(0.08f, 0.2f))
        y += thrown + shiver * arch * sin(u * 2 * PI.toFloat())
        // The turn begins level, so the last stretch into it levels out too, whatever the cord is doing.
        val near = u * u * u
        y = joinY + (y - joinY) * (1 - near * near)
        set(i)
    }

    var endX = strand.x[STANDING - 1]
    var endY = strand.y[STANDING - 1]
    var points = STANDING
    val caught = t >= CAUGHT
    var tailX = 0f
    var tailY = 0f
    if (caught) {
        for (i in 0 until WOUND) {
            turn(FIRST + (head - FIRST) * i / (WOUND - 1f))
            set(STANDING + i)
        }
        points += WOUND

        // The loose end: flung out while it flies round, dropping when it stops, and swinging to rest.
        turn(head - 1f)
        val wasX = x
        val wasY = y
        turn(head)
        var px = x
        var py = y
        // The way the turn is really going: while it is still wide it spirals, and that is not square to the radius.
        val round = (head + 90f) * PI.toFloat() / 180
        val off = atan2(py - wasY, px - wasX) - round
        val tangent = round + off - 2 * PI.toFloat() * kotlin.math.round(off / (2 * PI.toFloat()))
        // Down, the nearest way round from the way the turn is going.
        val down = PI.toFloat() / 2 + 2 * PI.toFloat() * kotlin.math.round((tangent - PI.toFloat() / 2) / (2 * PI.toFloat()))
        val grown = t.span(CAUGHT, SNAP)
        val rests = t.span(FREED, STILL, easeInOut)
        val hanging = maxOf(t.span(SNAP, SNAP + 0.2f, easeOut) * (1 - t.span(AGAIN, AGAIN + 0.05f)), t.span(SNAP_AGAIN - 0.02f, 1.02f, easeOut))
        val swing = swing(t - SNAP - 0.03f, 0.7f) * (1 - t.span(AGAIN - 0.08f, AGAIN)) + swing(t - SNAP_AGAIN, 0.95f) * (1 - rests)
        val length = mix(30f, HANGS, maxOf(rests, t.span(SNAP, 0.4f) * 0.25f)) * grown
        val step = length / END
        for (i in 0 until END) {
            val u = (i + 1f) / END
            val flung = tangent - 0.5f * u + 0.5f * length / (scene.outer + wide) * u
            // How it lies at rest: a slow S, so it hangs like flex and not like a rod.
            val lies = down + 0.2f * sin(u * 2 * PI.toFloat()) * rests
            // It leaves the turn the way the turn was going, and bends down from there: anything else is a kink.
            val a = mix(flung, lies, hanging * smooth((u * 2).coerceAtMost(1f))) - swing * u
            px += cos(a) * step
            py += sin(a) * step
            x = px
            y = py
            set(STANDING + WOUND + i)
        }
        points += END
        endX = strand.x[points - 1]
        endY = strand.y[points - 1]
        tailX = endX - strand.x[points - 4]
        tailY = endY - strand.y[points - 4]
    }

    strand.filled = points
    val w = scene.stroke.width
    // Index of the point at [angle] along the turns.
    fun at(angle: Float) = STANDING + (angle - FIRST) / (head - FIRST).coerceAtLeast(1f) * (WOUND - 1)
    val second = caught && head > STEP_TO
    val last = points - 1f
    // The last stub of the standing part would be only its tip, stuck out of the coil.
    val drawnIn = freed > 0.92f ||
        freed > 0.5f && hypot(strand.x[0] - strand.x[STANDING - 1], strand.y[0] - strand.y[STANDING - 1]) < 4.5f * w
    if (freed < 1f || caught) {
        val start = if (drawnIn) STANDING.toFloat() else 0f
        drawCord(strand.path(start, if (second) at(STEP_TO) else last), colors, scene.stroke, lift = 0f, halo = Color.White)
    }
    if (second) {
        // The second turn lies over the first. Its edge starts where the first's leaves off, or the ring would look cut.
        drawPath(strand.path(minOf(at(STEP_TO), last), last), Color.White, style = scene.over.halo)
        // It begins lying exactly on the first. Cut square, its dark edge would show there as a line, so that starts later
        // and its shine a little before.
        drawPath(strand.path(minOf(at(STEP_FROM + 20f), last), last), colors.shade, style = scene.over.outer)
        drawCordBase(strand.path(at(STEP_FROM), last), colors, scene.over)
        drawCordShine(strand.path(at(STEP_FROM - 10f), last), colors, scene.over)
    }
    if (caught) {
        drawTip(endX, endY, tailX, tailY, w)
    } else {
        val i = STANDING - 1
        drawTip(endX, endY, strand.x[i] - strand.x[i - 2], strand.y[i] - strand.y[i - 2], w)
    }
    if (freed > 0f && !drawnIn) drawTip(strand.x[0], strand.y[0], strand.x[0] - strand.x[2], strand.y[0] - strand.y[2], w)
    hole(s, scene)
}

private fun DrawScope.hole(s: Stage, scene: WindScene) =
    if (s.camera) drawHole(s) else drawSocket(Offset(s.holeX, scene.centreY), 9 * s.dp, Color.White)

/** How far round the loose end has got. */
private fun head(t: Float): Float = when {
    // The first throw, then the little it carries past.
    t < SNAP -> mix(FIRST, ONCE, t.span(CAUGHT, SNAP))
    t < AGAIN -> ONCE + 16f * t.span(SNAP, 0.4f, easeOut)
    // The second, gathering speed and running out.
    else -> mix(ONCE + 16f, LAST, t.span(AGAIN, SNAP_AGAIN + 0.04f, easeInOut))
}

/** A spring let go at 0: in past tight, back out, and still. */
private fun give(since: Float, depth: Float): Float =
    if (since <= 0f) 0f else -depth * sin(since * 2 * PI.toFloat() / 0.13f) * exp(-since / 0.07f) * (1 - since.span(0.22f, 0.3f))

/** 1 as a snap lands, dying as the cord goes slack again. */
private fun pull(since: Float): Float = when {
    since < -0.06f -> 0f
    since < 0f -> 1 + since / 0.06f
    else -> exp(-since / 0.1f) * (1 - since.span(0.25f, 0.4f))
}

/** The loose end as a pendulum, thrown out by [reach] radians. */
private fun swing(since: Float, reach: Float): Float =
    if (since <= 0f) 0f else reach * sin(since * 2 * PI.toFloat() / 0.36f) * exp(-since / 0.2f)
