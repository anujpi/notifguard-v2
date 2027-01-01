package com.anuj.notifguard.overlay

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import com.anuj.notifguard.ui.theme.CordColors
import com.anuj.notifguard.ui.theme.Rubber

/*
 * The cat and the sloth, in the person's own colour, drawn with flat shapes. Units are dp: the caller scales. Both have
 * a white edge, so they hold on any app behind them.
 */

private fun round(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)

private val edge = round(3.4f)
private val line13 = round(1.3f)
private val line18 = round(1.8f)
private val line20 = round(2f)

private fun oval(x: Float, y: Float, rx: Float, ry: Float) = Rect(x - rx, y - ry, x + rx, y + ry)

private fun DrawScope.oval(color: Color, x: Float, y: Float, rx: Float, ry: Float = rx) =
    drawOval(color, Offset(x - rx, y - ry), Size(rx * 2, ry * 2))

private fun DrawScope.stroke(color: Color, x1: Float, y1: Float, x2: Float, y2: Float, width: Float) =
    drawLine(color, Offset(x1, y1), Offset(x2, y2), width, StrokeCap.Round)

/** An eye with a glint; shut, a short line. */
private fun DrawScope.eye(x: Float, y: Float, r: Float, open: Float) {
    if (open < 0.15f) return stroke(Rubber, x - r, y + r * 0.1f, x + r, y + r * 0.1f, r * 0.62f)
    oval(Rubber, x, y, r * 0.82f, r * open)
    oval(Color.White, x - r * 0.26f, y - r * 0.36f * open, r * 0.3f, r * 0.3f * open)
}

/** Part of a circle: up for eyes shut with pleasure, down for a smile. */
private fun DrawScope.bow(x: Float, y: Float, r: Float, style: Stroke, up: Boolean) {
    val middle = y + if (up) r * 0.45f else -r * 0.45f
    drawArc(Rubber, if (up) 201.6f else 21.6f, 136.8f, false, Offset(x - r, middle - r), Size(r * 2, r * 2), style = style)
}

private val catHead = Path().apply {
    moveTo(-20f, 4f)
    cubicTo(-21f, -4f, -20f, -12f, -18.5f, -20f)
    quadraticTo(-17.5f, -22.5f, -15f, -20.5f)
    lineTo(-7.5f, -13.5f)
    quadraticTo(0f, -15f, 7.5f, -13.5f)
    lineTo(15f, -20.5f)
    quadraticTo(17.5f, -22.5f, 18.5f, -20f)
    cubicTo(20f, -12f, 21f, -4f, 20f, 4f)
    cubicTo(19f, 14f, 10f, 18f, 0f, 18f)
    cubicTo(-10f, 18f, -19f, 14f, -20f, 4f)
    close()
}
private val catEars = Path().apply {
    for (s in listOf(-1f, 1f)) {
        moveTo(s * 16.3f, -16.5f)
        lineTo(s * 10.8f, -11.6f)
        lineTo(s * 17f, -8f)
        close()
    }
}
private val catNose = Path().apply {
    moveTo(-2f, 5.6f)
    lineTo(2f, 5.6f)
    lineTo(0f, 7.8f)
    close()
}
private val catMouth = Path().apply {
    moveTo(-3.6f, 9f)
    quadraticTo(-1.8f, 11.4f, 0f, 8.4f)
    quadraticTo(1.8f, 11.4f, 3.6f, 9f)
}

/** About its own middle. [look] is where the eyes are turned. */
internal fun DrawScope.drawCatHead(k: CordColors, look: Offset, open: Float, pleased: Boolean) {
    drawPath(catHead, Color.White, style = edge)
    drawPath(catHead, k.base)
    drawPath(catEars, k.shade)
    for (x in -1..1) stroke(k.shade, x * 4f, -12.6f, x * 4f, if (x == 0) -8f else -9.5f, 1.8f)
    for (s in -1..1 step 2) {
        if (pleased) bow(s * 8f, 1.5f, 3.6f, line20, up = true) else eye(s * 8f + look.x, 1.5f + look.y, 3.7f, open)
    }
    withTransform({ translate(look.x * 0.7f, look.y * 0.6f) }) {
        drawPath(catNose, Rubber)
        drawPath(catMouth, Rubber, style = line13)
    }
}

private val arm = Path()
private val armOuter = round(9.5f)
private val armInner = round(7.6f)
private val armEdge = round(12.5f)

/**
 * Both front paws on the plate's top edge, the left one out at [paw] as far as [reach] says, the right one up at the
 * tail as far as [swat] says. [cat] is its middle. The outline [plate] is in pixels, [d] to the dp.
 */
internal fun DrawScope.drawCatPaws(k: CordColors, plate: Path, d: Float, cat: Float, reach: Float, paw: Float, swat: Float) {
    val y = mix(3f, -8f, reach)
    fun outside(draw: DrawScope.() -> Unit) = withTransform({
        scale(1 / d, 1 / d, Offset.Zero)
        clipPath(plate, ClipOp.Difference)
        scale(d, d, Offset.Zero)
    }) { draw() }
    if (reach > 0.02f) {
        // One bend, from behind the plate over to the face. The body is behind the plate, so the arm is too: only the paw lies on it.
        arm.rewind()
        arm.moveTo(cat - 11, 6f)
        arm.quadraticTo(mix(cat - 14, (cat - 12 + paw) / 2, reach), mix(3f, -11f, reach), paw, y)
        outside {
            drawPath(arm, Color.White, style = armEdge)
            drawPath(arm, k.shade, style = armOuter)
            drawPath(arm, k.base, style = armInner)
        }
    }
    val other = cat + 14 + swat * 12
    val high = 3 - swat * 15
    if (swat > 0.02f) {
        arm.rewind()
        arm.moveTo(cat + 11, 6f)
        arm.quadraticTo(cat + 22, mix(6f, -3f, swat), other, high)
        outside {
            drawPath(arm, Color.White, style = armEdge)
            drawPath(arm, k.shade, style = armOuter)
            drawPath(arm, k.base, style = armInner)
        }
    }
    for ((x, top) in listOf(paw to y, other to high)) withTransform({ translate(x, top) }) {
        withTransform({ translate(-x, -top) }) { outside { oval(Color.White, x, top, 7.9f, 6.5f) } }
        drawPaw(k)
    }
}

/** One front paw over an edge at y = 0. */
internal fun DrawScope.drawPaw(k: CordColors) {
    oval(k.shade, 0f, 0.5f, 6.6f, 5.4f)
    oval(k.base, -0.2f, -0.2f, 6.2f, 4.8f)
    stroke(k.shade, -1.9f, 1.4f, -1.9f, 3.9f, 1.1f)
    stroke(k.shade, 1.7f, 1.4f, 1.7f, 3.9f, 1.1f)
}

private val claws = Path().apply {
    for (x in -1..1) {
        // Up in front of the cord and hooked over the back of it.
        moveTo(x * 3.6f, 3f)
        cubicTo(x * 3.6f - 0.5f, -5f, x * 3.6f + 1.5f, -8.5f, x * 3.6f + 3f, -5f)
    }
}
private val clawEdge = round(3.8f)
private val clawLine = round(2f)

/** A hand on a cord that runs through y = 0: a paw below it and three claws hooked over it, in the person's colour. */
internal fun DrawScope.drawClaws(k: CordColors) {
    oval(Color.White, 0f, 3.8f, 7f, 5.2f)
    drawPath(claws, Color.White, style = clawEdge)
    drawPath(claws, k.shade, style = clawLine)
    oval(k.shade, 0f, 3.8f, 5.6f, 3.8f)
    oval(k.base, -0.3f, 3.3f, 5f, 3.1f)
}

private val left = Path()
private val right = Path()
private val slothArmEdge = round(11.6f)
private val slothArmOuter = round(8.2f)
private val slothArmInner = round(6.4f)
private val slothHead = Path().apply { addOval(oval(0f, 0f, 17f, 14.5f)) }

/**
 * A sloth hanging from y = 0 by both hands, 13 either side of the middle. [stretch] dp longer than at ease, [wave] 1 = the right hand
 * is off and swinging [swing] either way, [lids] 1 = eyes shut.
 */
internal fun DrawScope.drawSloth(k: CordColors, stretch: Float, lean: Float, wave: Float, swing: Float, lids: Float, turn: Float) {
    val head = 27 + stretch
    val body = head + 17
    val tip = Offset(mix(13f, 27f, wave) + swing * 8 * wave, mix(0f, head - 13 + kotlin.math.abs(swing) * 4, wave))
    fun Path.arm(s: Float, hand: Offset, free: Float) {
        rewind()
        moveTo(s * 9.5f, head + 9)
        cubicTo(s * 17, head + 4, s * mix(16f, 23f, free), mix(head * 0.55f, head - 1, free), hand.x, hand.y)
    }
    left.arm(-1f, Offset(-13f, 0f), 0f)
    right.arm(1f, tip, wave)
    rotate(lean, Offset.Zero) {
        val rx = 14.5f - stretch * 0.05f
        val ry = 13.5f + stretch * 0.08f
        // The white edge of all of it first.
        for (a in listOf(left, right)) drawPath(a, Color.White, style = slothArmEdge)
        oval(Color.White, 0f, body, rx + 1.7f, ry + 1.7f)
        for (s in -1..1 step 2) oval(Color.White, s * 8f, body + 12, 6.7f, 5.9f)
        rotate(turn, Offset(0f, head)) { oval(Color.White, 0f, head, 18.7f, 16.2f) }
        for (s in -1..1 step 2) oval(k.shade, s * 8f, body + 12, 5f, 4.2f)
        oval(k.base, 0f, body, rx, ry)
        oval(lerp(k.shine, Color.White, 0.65f), 0f, body + 3, 8.6f, 8f)
        for (a in listOf(left, right)) {
            drawPath(a, k.shade, style = slothArmOuter)
            drawPath(a, k.base, style = slothArmInner)
        }
        if (wave > 0) withTransform({
            translate(tip.x, tip.y)
            rotate(24 * wave + 14 * swing * wave, Offset.Zero)
        }) { drawClaws(k) }
        withTransform({
            translate(0f, head)
            rotate(turn, Offset.Zero)
        }) { slothFace(k, lids, wave > 0.6f) }
    }
}

private fun DrawScope.slothFace(k: CordColors, lids: Float, pleased: Boolean) {
    drawPath(slothHead, k.base)
    clipPath(slothHead) {
        oval(lerp(k.shine, Color.White, 0.65f), 0f, 2.5f, 13.2f, 10.2f)
        for (s in -1..1 step 2) rotate(s * 24f, Offset(s * 7.6f, 1.8f)) { oval(k.shade, s * 7.6f, 1.8f, 5.6f, 3.7f) }
    }
    for (s in -1..1 step 2) {
        if (pleased) {
            bow(s * 6.4f, 1.4f, 2.6f, line18, up = true)
        } else {
            eye(s * 6.4f, 1f, 2.9f, 1f)
            clipRect(s * 6.4f - 4, -3f, s * 6.4f + 4, -2 + 5.2f * lids) { oval(k.shade, s * 6.4f, 1f, 2.9f, 3.4f) }
        }
    }
    oval(Rubber, 0f, 5.6f, 2.6f, 1.8f)
    bow(0f, 7.3f, if (pleased) 4.4f else 3.6f, line13, up = false)
    for (x in listOf(-2.4f, 0f, 2.4f)) stroke(k.shade, x, -13.4f, x * 0.8f, -10.6f, 1.7f)
}
