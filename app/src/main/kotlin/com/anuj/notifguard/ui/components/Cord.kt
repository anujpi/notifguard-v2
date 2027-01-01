package com.anuj.notifguard.ui.components

import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import com.anuj.notifguard.ui.theme.CordColors
import com.anuj.notifguard.ui.theme.Paint
import com.anuj.notifguard.ui.theme.Rubber
import com.anuj.notifguard.ui.theme.Steel
import com.anuj.notifguard.ui.theme.SteelDark

/*
 * Cords, plugs and sockets, drawn with flat paths and strokes. Nothing here allocates: build the
 * Path and the CordStroke once (remember, or drawWithCache), then move the path's points per frame.
 */

/** The strokes for a cord [width] pixels thick. */
class CordStroke(val width: Float, cap: StrokeCap = StrokeCap.Round) {
    internal val outer = Stroke(width, cap = cap, join = StrokeJoin.Round)
    internal val inner = Stroke(width * 0.77f, cap = cap, join = StrokeJoin.Round)
    internal val shine = Stroke(width * 0.16f, cap = cap, join = StrokeJoin.Round)
    internal val ribbon = Stroke(width * 0.92f, cap = cap, join = StrokeJoin.Round)
    internal val groove = Stroke(width * 0.48f, cap = cap, join = StrokeJoin.Round)
    internal val core = Stroke(width * 0.26f, cap = cap, join = StrokeJoin.Round)
    /** An edge, so the cord holds on any app behind it, and on yellow. */
    internal val halo = Stroke(width * 1.34f, cap = cap, join = StrokeJoin.Round)
}

private val Shadow = Color(0x33000000)

/** The shadow alone, for cords that lie together: draw every shadow first, then every cord with lift 0. */
fun DrawScope.drawCordShadow(path: Path, stroke: CordStroke) =
    translate(stroke.width * 0.24f, stroke.width * 0.55f) { drawPath(path, Shadow, style = stroke.outer) }

/** A group's cord: three strands side by side in one sheath's width, so it bends and bundles like any other. */
fun DrawScope.drawRibbon(path: Path, colors: CordColors, stroke: CordStroke, halo: Color = Color.Unspecified) {
    if (halo != Color.Unspecified) drawPath(path, halo, style = stroke.halo)
    drawPath(path, colors.shade, style = stroke.outer)
    drawPath(path, colors.base, style = stroke.ribbon)
    drawPath(path, colors.shade, style = stroke.groove)
    drawPath(path, colors.base, style = stroke.core)
}

/**
 * @param lift how far the cord hangs in front of the board: moves its shadow. 0 draws none.
 * @param halo colour of the clear edge, for cords drawn over other apps.
 */
fun DrawScope.drawCord(path: Path, colors: CordColors, stroke: CordStroke, lift: Float = 1f, halo: Color = Color.Unspecified) {
    val w = stroke.width
    if (lift > 0f) translate(w * 0.24f * lift, w * 0.55f * lift) { drawPath(path, Shadow, style = stroke.outer) }
    if (halo != Color.Unspecified) drawPath(path, halo, style = stroke.halo)
    drawPath(path, colors.shade, style = stroke.outer)
    drawCordBase(path, colors, stroke)
    drawCordShine(path, colors, stroke)
}

/** The layers of a cord over its dark edge. */
internal fun DrawScope.drawCordBase(path: Path, colors: CordColors, stroke: CordStroke) =
    translate(-stroke.width * 0.06f, -stroke.width * 0.07f) { drawPath(path, colors.base, style = stroke.inner) }

internal fun DrawScope.drawCordShine(path: Path, colors: CordColors, stroke: CordStroke) =
    translate(-stroke.width * 0.2f, -stroke.width * 0.22f) { drawPath(path, colors.shine, style = stroke.shine) }

/**
 * A cord that only passes through: flat and thin, one stroke. The full cord, with its light and shadow, is for where
 * somebody is connected right now: Home, a banner, the private animation, the top of a person's page.
 */
fun DrawScope.drawPassing(path: Path, colors: CordColors, stroke: CordStroke) = drawPath(path, colors.base, style = stroke.outer)

/** A plug lying on its side in its own units: tip at x = -19, cord leaves at x = [TAIL]. */
private object Plug {
    val tip = Path().apply { moveTo(-16f, -4f); lineTo(-6f, -4f); lineTo(-6f, 4f); lineTo(-16f, 4f); lineTo(-19f, 0f); close() }
    val grip = body(0f)
    val gripLit = body(3f)

    private fun body(cut: Float) = Path().apply {
        moveTo(13f, -11f)
        lineTo(32f, -11f)
        quadraticTo(38f, -11f, 41f, -6f)
        lineTo(53f, -6f)
        lineTo(53f, 6f - cut)
        lineTo(41f, 6f - cut)
        quadraticTo(38f, 11f - cut, 32f, 11f - cut)
        lineTo(13f, 11f - cut)
        quadraticTo(10f, 11f - cut, 10f, 8f - cut)
        lineTo(10f, -8f)
        quadraticTo(10f, -11f, 13f, -11f)
        close()
    }
}

/** Where the cord joins the plug, in plug units from its seat. */
const val TAIL = 51f

/** A cord this many times the plug's unit scale fits its tail. */
const val TAIL_WIDTH = 12f

/**
 * @param at the seat: the point that lines up with a socket's centre
 * @param unit pixels per plug unit; density gives a 72 dp plug, tip included
 * @param degrees 0 points the tip left, 90 up, 180 right, -90 down
 * @param seated true hides the tip, which is then inside the socket
 * @param halo clear edge over other apps. Draw the plug with it, then the cord, then the plug again without, so the
 *   edge doesn't cut across where they join.
 */
fun DrawScope.drawPlug(at: Offset, colors: CordColors, unit: Float, degrees: Float = 0f, seated: Boolean = false, halo: Color = Color.Unspecified) {
    withTransform({
        translate(at.x, at.y)
        rotate(degrees, Offset.Zero)
        scale(unit, unit, Offset.Zero)
    }) {
        if (halo != Color.Unspecified) {
            drawPath(Plug.grip, halo, style = PlugHalo)
            // A seated plug has no edge towards its socket.
            if (!seated) {
                drawRect(halo, Offset(-9f, -7f), Size(21f, 14f))
                drawPath(Plug.tip, halo, style = PlugHalo)
            }
        }
        if (!seated) drawPath(Plug.tip, SteelDark)
        val sleeve = if (seated) -3f else -7f
        drawRect(Steel, Offset(sleeve, -5f), Size(11f - sleeve, 10f))
        drawRect(SteelDark, Offset(sleeve, 2f), Size(11f - sleeve, 3f))
        if (!seated) drawRect(Rubber, Offset(-4f, -5f), Size(2f, 10f))
        drawPath(Plug.grip, colors.shade)
        drawPath(Plug.gripLit, colors.base)
        for (i in 0..2) drawRect(colors.shade, Offset(16f + i * 6f, -6f), Size(2f, 10f))
        // A collar where the cord goes in, so cords of any width end in something.
        drawRoundRect(colors.shade, Offset(50f, -7.5f), Size(5f, 15f), CornerRadius(1.5f))
    }
}

private val PlugHalo = Stroke(5f, join = StrokeJoin.Round)

/** An opening in the board. [rim] must stand out from the board, or an empty socket can't be seen. */
fun DrawScope.drawSocket(at: Offset, radius: Float, rim: Color) {
    drawCircle(rim, radius, at)
    drawCircle(Rubber, radius * 0.915f, at)
    drawCircle(Color.Black, radius * 0.42f, at)
}

/** Reused by [drawShutter]; drawing is single threaded. */
private val shutterClip = Path()

/** The keyhole's slot, on a cover of radius 1: a little wider at the bottom. Its round head is drawn apart, so they can't cancel. */
private val keySlot = Path().apply { moveTo(-0.08f, -0.1f); lineTo(0.08f, -0.1f); lineTo(0.135f, 0.36f); lineTo(-0.135f, 0.36f); close() }

/**
 * The one lock: a round steel cover with a rim and a lower shadow line, over a socket, with a keyhole. Home's small lock,
 * the vault's door and the page with no screen lock are all this. [open] 0..1 slides the cover up out of the way.
 */
fun DrawScope.drawShutter(at: Offset, radius: Float, rim: Color, open: Float = 0f) {
    drawSocket(at, radius, rim)
    if (open >= 1f) return
    val r = radius * 0.82f
    shutterClip.rewind()
    shutterClip.addOval(Rect(at, radius * 0.915f))
    clipPath(shutterClip) {
        translate(0f, -2f * radius * open) {
            // The thickness shows below, and the light catches the top.
            drawCircle(SteelDark, r, at)
            drawCircle(Paint, r * 0.93f, Offset(at.x, at.y - r * 0.07f))
            drawCircle(Steel, r * 0.92f, Offset(at.x, at.y - r * 0.04f))
            // A raised rim, dark above and lit below.
            drawCircle(SteelDark, r * 0.72f, at)
            drawCircle(Paint, r * 0.66f, Offset(at.x, at.y + r * 0.035f))
            drawCircle(Steel, r * 0.66f, at)
            // The keyhole, with light along its foot.
            slot(Paint, Offset(at.x, at.y + r * 0.035f), r)
            drawCircle(Rubber, r * 0.17f, Offset(at.x, at.y - r * 0.17f))
            slot(Rubber, at, r)
        }
    }
}

private fun DrawScope.slot(color: Color, at: Offset, r: Float) = withTransform({
    translate(at.x, at.y)
    scale(r, r, Offset.Zero)
}) { drawPath(keySlot, color) }

/** A plug seen end on: how a person looks anywhere small. */
fun DrawScope.drawFace(at: Offset, radius: Float, colors: CordColors) {
    drawCircle(colors.shade, radius, at)
    drawCircle(colors.base, radius * 0.93f, Offset(at.x - radius * 0.02f, at.y - radius * 0.06f))
}

/** How big the front plug of a group is, beside a person's. */
const val GROUP_FRONT = 0.8f

private val behind = Path()

/** A group's plug: another just like it behind, with a gap between them, so it is two things and not one and a shadow. */
fun DrawScope.drawGroupFace(at: Offset, radius: Float, colors: CordColors) {
    val r = radius * GROUP_FRONT
    val front = Offset(at.x - radius + r, at.y)
    behind.rewind()
    behind.addOval(Rect(front, r + maxOf(radius * 0.1f, 1.5f * density)))
    clipPath(behind, ClipOp.Difference) { drawFace(Offset(at.x + radius - r, at.y), r, colors) }
    drawFace(front, r, colors)
}

/** A switch seen from the front: a slot and a cap that slides. [on] 0..1 is where the cap is. */
fun DrawScope.drawLever(on: Float, line: Color, cap: Color, ribs: Color) {
    val h = size.height
    val round = CornerRadius(h * 0.17f)
    val edge = h * 0.035f
    drawRoundRect(line, size = size, cornerRadius = round)
    drawRoundRect(Rubber, Offset(edge, edge), Size(size.width - edge * 2, h - edge * 2), CornerRadius(h * 0.14f))
    val inset = h * 0.13f
    val slot = h * 0.16f
    drawRoundRect(Color.Black, Offset(inset * 2, (h - slot) / 2), Size(size.width - inset * 4, slot), CornerRadius(slot / 2))
    drawRoundRect(cap, Offset(inset * 2, (h - slot) / 2), Size((size.width - inset * 4) * on, slot), CornerRadius(slot / 2))
    val w = h * 0.72f
    val x = inset + (size.width - inset * 2 - w) * on
    val capRound = CornerRadius(h * 0.11f)
    drawRoundRect(ribs, Offset(x, inset), Size(w, h - inset * 2 + edge), capRound)
    drawRoundRect(cap, Offset(x, inset), Size(w, h - inset * 2 - h * 0.05f), capRound)
    for (i in -1..1) drawRect(ribs, Offset(x + w / 2 + i * w * 0.18f - w * 0.03f, h * 0.31f), Size(w * 0.06f, h * 0.34f))
}
