package com.anuj.notifguard.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.BannerStyle
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.ui.components.Face
import com.anuj.notifguard.ui.components.GROUP_FRONT
import com.anuj.notifguard.ui.components.drawFace
import com.anuj.notifguard.ui.theme.CordColors
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * How a picked person's or group's banner arrives. The name and message are in place from the first frame; only the
 * face, and whoever brings it, takes its time. Everything here is in dp from the plate's top left corner, and in
 * milliseconds from the moment the plate shows.
 */

/** Long enough for every animation to be over. */
private const val REST = 100_000f

private const val SX = 36f
private const val SY = 38f

/** The face's radius; a group's two are smaller and stand either side of the socket's middle. */
private const val FACE = 19f
private const val SMALL = FACE * GROUP_FRONT
private const val APART = FACE - SMALL

/** One showing of one banner. [full] is the whole animation; otherwise the short one, for a chat that is already going. */
class Act(banner: Banner, internal val full: Boolean, private val reduced: Boolean) {
    internal val style: BannerStyle = if (banner is Banner.Private) banner.contact.privateStyle.onAPlate ?: BannerStyle.MARBLE else banner.contact.bannerStyle
    internal val group: Boolean = banner is Banner.Group
    internal val hang = Hang(reduced)
    internal val drag = Drag()
    internal var plate by mutableStateOf(IntSize.Zero)

    /** Where the camera is from the plate's corner when it hangs still, in dp. Set before anything is drawn. */
    internal var hole = Offset(182f, -16f)

    private val clock = Animatable(if (reduced) REST else 0f)
    internal val t: Float get() = clock.value

    private val marble = Marble(full, group)
    private val cat = Cat(full, group)

    private val length = when (style) {
        BannerStyle.MARBLE -> marble.end
        BannerStyle.CAT -> cat.end
        BannerStyle.SLOTH -> if (full) SLOTH_GONE else 650f
    }

    /** How much lower the plate hangs, in dp, to leave the sloth room on the cord. It stays there: words don't move. */
    internal val drop: Float = if (style == BannerStyle.SLOTH && full && !reduced) SLOTH_ROOM else 0f

    /** The plate, in degrees about the camera and dp downwards, on top of its own swing. */
    internal val tilt: Float
        get() = when (style) {
            BannerStyle.MARBLE -> marble.tilt(t)
            BannerStyle.CAT -> if (full) -0.9f * kick(t - cat.land, 0.25f, 260f) else 0f
            BannerStyle.SLOTH -> 0f
        }
    internal val dip: Float
        get() = when (style) {
            BannerStyle.MARBLE -> 3 * kick(t - marble.land, 0.3f, 800f)
            // The face lands on it, and later the cat's swat at the cord pulls on it.
            BannerStyle.CAT -> if (full) 5 * kick(t - cat.land, 0.35f, 900f) + 3 * kick(t - cat.bat - 60, 0.3f, 900f) else 0f
            BannerStyle.SLOTH -> 0f
        }

    /** The face; for a group [rear] is the one behind, and gets there first. */
    internal fun face(rear: Boolean): Disc = when (style) {
        BannerStyle.MARBLE -> marble.face(t, rear, hole)
        BannerStyle.CAT -> cat.face(t, rear)
        BannerStyle.SLOTH -> resting(group, rear)
    }

    internal suspend fun enter() = coroutineScope {
        launch { hang.enter(reduced) }
        if (reduced) return@coroutineScope
        launch {
            clock.animateTo(length, tween(length.toInt(), easing = LinearEasing))
            clock.snapTo(REST)
        }
    }

    internal suspend fun leave() = hang.reel(reduced)
}

/** The same animation with a plate under it, for the ones that have one. */
internal val PrivateStyle.onAPlate: BannerStyle?
    get() = when (this) {
        PrivateStyle.MARBLE -> BannerStyle.MARBLE
        PrivateStyle.CAT -> BannerStyle.CAT
        PrivateStyle.SLOTH -> BannerStyle.SLOTH
        else -> null
    }

@Composable
internal fun rememberAct(banner: Banner, full: Boolean = true): Act {
    val reduced = LocalReducedMotion.current
    return remember { Act(banner, full, reduced) }
}

/** Who has written lately. Somebody's whole animation is for the first message after a quiet while, not for all of a chat. */
internal class Repeats {
    private val last = HashMap<Long, Long>()

    fun isFirst(id: Long, now: Long): Boolean {
        val before = last.put(id, now)
        return before == null || now - before > QUIET_MILLIS
    }

    fun saw(id: Long, now: Long) {
        last[id] = now
    }

    private companion object {
        const val QUIET_MILLIS = 3 * 60_000L
    }
}

/** A face on its way: its centre, its radius, and how far it has turned, in degrees. Radius 0 = not there yet. */
internal class Disc(val x: Float, val y: Float, val r: Float, val turn: Float)

private fun resting(group: Boolean, rear: Boolean) = when {
    !group -> Disc(SX, SY, FACE, 0f)
    rear -> Disc(SX + APART, SY, SMALL, 0f)
    else -> Disc(SX - APART, SY, SMALL, 0f)
}

// Springs as functions of time, so any moment of an animation can be drawn without playing up to it.

/** 0 to 1 and over, settling: [damping] below 1. */
internal fun spring(ms: Float, damping: Float, stiffness: Float): Float {
    if (ms <= 0) return 0f
    val s = ms / 1000
    val w = sqrt(stiffness)
    val d = w * sqrt(1 - damping * damping)
    return 1 - exp(-damping * w * s) * (cos(d * s) + damping * w / d * sin(d * s))
}

/** One knock, dying away. */
internal fun kick(ms: Float, damping: Float, stiffness: Float): Float {
    if (ms <= 0) return 0f
    val s = ms / 1000
    val w = sqrt(stiffness)
    return exp(-damping * w * s) * sin(w * sqrt(1 - damping * damping) * s)
}

internal fun smooth(k: Float) = k * k * (3 - 2 * k)
private fun out(k: Float) = 1 - (1 - k) * (1 - k)

/** 1, and for a moment after [at] down to 0 and back: an eyelid. */
internal fun blink(t: Float, at: Float, millis: Float): Float {
    val k = t.span(at, at + millis)
    return if (k <= 0 || k >= 1) 1f else kotlin.math.abs(2 * k - 1)
}

/**
 * The face rolls out of the camera along the plate's edge, drops into the socket and rattles to rest, pulling its cord
 * behind it. Of a group's two, the one behind goes first. Short: only the drop.
 */
private class Marble(private val full: Boolean, private val group: Boolean) {
    private val size = if (group) 10.5f else 13f
    private val start = if (full) 90f else -420f
    private val rattle = if (full) 400f else 240f
    val land = landing(rear = false)
    val end = land + rattle

    private fun from(rear: Boolean) = start + if (group && !rear) 100f else 0f
    private fun landing(rear: Boolean) = from(rear) + OUT + ROLL + DROP

    fun tilt(t: Float) = if (!full) 0f else -(spring(t - start, 0.7f, 260f) - spring(t - 420, 0.8f, 320f))

    /** How far it has dropped, then how far its cord has gone over to hanging. */
    fun settled(t: Float, rear: Boolean) = t.span(landing(rear) - DROP, landing(rear)) + t.span(landing(rear), landing(rear) + 260)

    /** Its cord shows once it is clear of the lens. */
    fun trails(t: Float, rear: Boolean) = t >= from(rear) + OUT

    fun rolled(t: Float, rear: Boolean) = t.span(from(rear) + OUT, from(rear) + OUT + 200)

    fun face(t: Float, rear: Boolean, hole: Offset): Disc {
        val a = from(rear)
        val b = a + OUT
        val c = b + ROLL
        val l = c + DROP
        val home = resting(group, rear)
        val rim = -size - 1
        return when {
            t < a -> Disc(hole.x, hole.y, 0f, 0f)
            t < b -> t.span(a, b).let { Disc(hole.x - 8 * it, mix(hole.y, rim, it * it), mix(4f, size, it), 200f) }
            t < c -> {
                val q = t.span(b, c)
                val x = mix(hole.x - 8, EDGE, mix(q, q * q, 0.72f))
                // It rolls without slipping, and comes out upright at the end of its drop.
                Disc(x, rim, size, LAST + (x - EDGE) / size * 180 / PI.toFloat())
            }
            t < l -> {
                val q = t.span(c, l)
                Disc(mix(EDGE, home.x + swirlX(0f), q * q * q), mix(rim, home.y + swirlY(0f), q * q), mix(size, home.r * 0.9f, q * q), LAST * (1 - q))
            }
            t < l + rattle -> {
                val q = t.span(l, l + rattle)
                Disc(home.x + swirlX(q), home.y + swirlY(q), home.r * mix(0.9f, 1f, out(t.span(l, l + 120))), -16 * sin(q * 9) * (1 - q))
            }
            else -> home
        }
    }

    /** Round the inside of the socket, closer each time. */
    private fun swirl(q: Float) = (1 - q).pow(1.6f) * 6
    private fun swirlX(q: Float) = cos(q * 15 - 0.7f) * swirl(q)
    private fun swirlY(q: Float) = sin(q * 15 - 0.7f) * swirl(q) * 0.85f

    private companion object {
        const val OUT = 60f
        const val ROLL = 360f
        const val DROP = 120f
        /** Where it goes over the edge, clear of the clock. */
        const val EDGE = 70f
        const val LAST = 55f
    }
}

/**
 * A cat sits on the plate's edge, its tail the cord from the camera and the face on the same cord's end. It pushes the
 * face, looks at you, pushes it off the edge into its socket, then swats the cord once and stays, pleased. Of a group's
 * two, each push gets rid of one. Short: it is done already.
 */
private class Cat(val full: Boolean, val group: Boolean) {
    private val size = if (group) 9.5f else 12.5f
    val land = if (full) 870f else 0f
    val bat = 1_200f
    val end = if (full) 1_800f else 380f

    /** It is there from the first frame; it only settles. */
    fun bob(t: Float) = 2.5f * kick(t, 0.3f, 300f)
    fun smiles(t: Float) = t > if (full) 1_420 else 240
    fun open(t: Float) = min(blink(t, 390f, 110f), blink(t, 600f, 100f))

    /** At the face, and not at you. */
    fun aside(t: Float) = if (!full) 0f else maxOf(t.span(420f, 480f) - t.span(575f, 620f), t.span(680f, 720f) - t.span(1_080f, 1_140f))
    fun down(t: Float) = if (!full) 0f else t.span(790f, 840f) - t.span(1_080f, 1_140f)
    fun push(t: Float) = if (!full) 0f else out(t.span(480f, 570f)) * 8 + t.span(700f, 765f).let { it * it } * 11
    fun reach(t: Float) = if (!full) 0f else out(t.span(430f, 490f)) - smooth(t.span(820f, 960f))
    /** The other paw, up at the tail and away again. */
    fun swat(t: Float) = if (!full) 0f else out(t.span(bat - 110, bat)) - smooth(t.span(bat + 90, bat + 230))

    /** How far the swat has the cord out of line, in dp, [along] it from the camera. */
    fun twang(t: Float, along: Float): Float {
        val since = t - bat
        if (!full || since <= 0) return 0f
        return 6 * sin(since / 28 - along * 4) * exp(-since / 130) * sin(along * PI.toFloat()) * since.span(0f, 30f) * (1 - since.span(420f, 560f))
    }

    private fun drop(rear: Boolean) = if (rear) 560f else land - 120

    /** 0 while the face stands on the edge, 1 once it is in its socket. */
    fun settled(t: Float, rear: Boolean) = if (!full) 1f else t.span(drop(rear), drop(rear) + 120)

    fun face(t: Float, rear: Boolean): Disc {
        val home = resting(group, rear)
        if (!full || t >= land + 400) return home
        val drop = drop(rear)
        val hit = drop + 120
        val edge = -size - 1
        val stood = if (rear) 68f else 86f
        if (t < drop) return Disc(stood - push(t), edge, size, -push(t))
        val q = t.span(drop, hit)
        val from = stood - push(drop)
        val squash = 1 - 0.08f * kick(t - hit, 0.3f, 1_500f)
        // Off the edge first, and only then across: it must not pass over the clock.
        return Disc(mix(from, home.x, q.pow(1.6f)), mix(edge, home.y, q.pow(1.6f)), mix(size, home.r, q * q) * squash, -28 * (1 - q) * if (q > 0) 1f else 0f)
    }
}

/** Points along a cord that is laid out a point at a time. */
private const val POINTS = 64

/** Draws whoever brings the face, and their cords. [plate] is the plate's outline, [hole] the camera's place. */
internal class Props(private val act: Act, private val colors: CordColors, private val plate: Path, hole: Offset, private val d: Float) {
    private val marble = Marble(act.full, act.group)
    private val cat = Cat(act.full, act.group)

    /** The cat's and the sloth's cords, in pixels: one row a strand. */
    private val xs = Array(3) { FloatArray(POINTS) }
    private val ys = Array(3) { FloatArray(POINTS) }
    /** Where each sloth's two hands are, and how far along its cord its middle. */
    private val hands = Array(3) { FloatArray(4) }

    init {
        act.hole = Offset(hole.x / d, hole.y / d)
    }

    /** True when it has put its own cords in [path]. */
    fun cords(path: Path, cx: Float, cy: Float, reach: Float): Boolean {
        when (act.style) {
            BannerStyle.CAT -> catCords(path, cx, cy, reach)
            BannerStyle.SLOTH -> slothCords(path, cx, cy, reach)
            BannerStyle.MARBLE -> {
                if (act.t >= marble.end) return false
                if (act.group) {
                    for (i in -1..1) trail(path, cx, cy, reach, rear = i == 1, i * 9f, -2f * i * i, i * 7f)
                } else {
                    trail(path, cx, cy, reach, rear = false, 0f, 0f, 0f)
                }
            }
        }
        return true
    }

    /** Fills [count] points of strand [k] from [at] with the curve from ([x0], [y0]) to ([x3], [y3]). */
    private fun lay(k: Int, at: Int, count: Int, x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
        for (i in 0 until count) {
            val u = i / (count - 1f)
            val v = 1 - u
            xs[k][at + i] = v * v * v * x0 + 3 * v * v * u * x1 + 3 * v * u * u * x2 + u * u * u * x3
            ys[k][at + i] = v * v * v * y0 + 3 * v * v * u * y1 + 3 * v * u * u * y2 + u * u * u * y3
        }
    }

    /** Strand [k] as far as [reach] of its points; a new piece starts at [gap]. */
    private fun Path.strand(k: Int, reach: Float, gap: Int = 0) {
        val last = (reach.coerceIn(0f, 1f) * (POINTS - 1)).toInt()
        if (last <= 0) return
        moveTo(xs[k][0], ys[k][0])
        for (i in 1..last) if (i == gap) moveTo(xs[k][i], ys[k][i]) else lineTo(xs[k][i], ys[k][i])
    }

    /** From the camera to the cat, its tail, and on from under its other paw to the face it pushes. */
    private fun catCords(path: Path, cx: Float, cy: Float, reach: Float) {
        val t = act.t
        val half = POINTS / 2
        val sway = cat.bob(t)
        for (k in 0..if (act.group) 1 else 0) {
            val off = if (act.group) (k * 2 - 1) * 3.5f else 0f
            lay(
                k, 0, half, cx, cy, cx - 16 * d, cy + (15 + off + sway) * d,
                (CAT + 38) * d, (-19 + off - sway) * d, (CAT + 11) * d, (-10 + off * 0.5f) * d,
            )
            for (i in 0 until half) ys[k][i] += cat.twang(t, i / (half - 1f)) * d
            val rear = k == 1
            val disc = act.face(rear)
            val q = cat.settled(t, rear)
            // From inside the cat, clear of the plate: an end lower down would lie on it, with a shadow.
            val x = (CAT - 11) * d
            val y = -9 * d
            lay(
                k, half, half, x, y, x - 20 * d, y - 2 * d,
                (disc.x + mix(18f, 2f, q)) * d, (disc.y - mix(4f, 44f, q)) * d, disc.x * d, disc.y * d,
            )
            path.strand(k, reach, gap = half)
        }
    }

    /**
     * The sender's cord, let out level above the plate so that somebody can hang from it; it sags under whoever does and
     * springs back once they have gone. A group's three strands carry three of them.
     */
    private fun slothCords(path: Path, cx: Float, cy: Float, reach: Float) {
        val t = act.t
        val strands = if (act.group) 3 else 1
        val sloths = sloths(act.group)
        for (k in 0 until strands) {
            val i = if (act.group) k - 1 else 0
            val sx = SocketX.value * d + i * 9 * d
            val sy = SocketY.value * d - abs(i) * 2 * d
            if (act.drop > 0) {
                lay(k, 0, POINTS, cx, cy, cx - 40 * d, cy + 8 * d, sx + 10 * d, cy + 4 * d, sx, sy)
                // A group's strands part a little on the way and meet again at both ends.
                for (n in 0 until POINTS) ys[k][n] += i * 4 * d * sin(PI.toFloat() * n / (POINTS - 1))
            } else {
                val p = hanging(cx, cy, sx, sy, i * 7 * d, d)
                lay(k, 0, POINTS, p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7])
            }
        }
        for ((n, s) in sloths.withIndex()) {
            val k = if (act.group) n else 0
            val own = t - s.late
            val gone = if (act.full) smooth(own.span(LEAVES, LEFT)) else smooth(t.span(400f, 500f))
            // It goes hand over hand back along the cord, into the camera.
            val along = if (act.full) s.at * (1 - gone) else s.at
            val middle = at(xs[k], along)
            val rest = at(xs[k], s.at)
            val weight = if (act.full) (6 + 2.5f * kick(own - 70, 0.16f, 210f)) * s.size / 0.66f else 3f
            val back = 3.5f * kick(own - if (act.full) LEFT - 60 else 470f, 0.3f, 900f)
            for (j in 1 until POINTS - 1) {
                ys[k][j] += d * (weight * (1 - gone) * bell(xs[k][j] - middle) - back * bell(xs[k][j] - rest)) *
                    minOf(1f, j / 6f, (POINTS - 1 - j) / 6f)
            }
            val wide = 13 * s.size * (1 - gone * gone) * d
            hands[n][0] = middle - wide
            hands[n][1] = heightAt(k, middle - wide)
            hands[n][2] = middle + wide
            hands[n][3] = heightAt(k, middle + wide)
        }
        for (k in 0 until strands) path.strand(k, reach)
    }

    /** 1 where the weight is, level with the cord again 48 dp either side. */
    private fun bell(off: Float): Float {
        val u = (off / (48 * d)).coerceIn(-1f, 1f)
        return (1 - u * u) * (1 - u * u)
    }

    private fun at(v: FloatArray, along: Float): Float {
        val i = along.coerceIn(0f, 1f) * (POINTS - 1)
        val k = i.toInt().coerceAtMost(POINTS - 2)
        return mix(v[k], v[k + 1], i - k)
    }

    /** How low strand [k] is at [x]; it runs from right to left all the way. */
    private fun heightAt(k: Int, x: Float): Float {
        var i = 0
        while (i < POINTS - 2 && xs[k][i + 1] > x) i++
        val span = xs[k][i] - xs[k][i + 1]
        val part = if (span > 0f) ((xs[k][i] - x) / span).coerceIn(0f, 1f) else 0f
        return mix(ys[k][i], ys[k][i + 1], part)
    }

    /** From the camera to the rolling face, going over to the way a cord hangs once it has dropped. */
    private fun trail(path: Path, cx: Float, cy: Float, reach: Float, rear: Boolean, dx: Float, dy: Float, spread: Float) {
        val t = act.t
        if (!marble.trails(t, rear) || reach <= 0) return
        val disc = act.face(rear)
        val settled = marble.settled(t, rear)
        val p = hanging(cx, cy, (SX + dx) * d, (SY + dy) * d, spread * d, d)
        val hangs = smooth(((settled - 0.3f) / 1.7f).coerceIn(0f, 1f))
        val rolled = marble.rolled(t, rear)
        val x = disc.x * d
        p[2] = mix(mix(cx, cx - 14 * d, rolled), p[2], hangs)
        p[3] = mix(mix(cy, -3 * d, rolled), p[3], hangs)
        p[4] = mix(min(cx, x + 38 * d * rolled), p[4], hangs)
        p[5] = mix(mix(disc.y * d, -4 * d, rolled), p[5], hangs)
        val end = (settled - 1).coerceIn(0f, 1f)
        p[6] = mix(x, p[6], end)
        p[7] = mix(disc.y * d, p[7], end)
        // It comes out with the face, not ahead of it; only on the way out is it reeled in.
        path.curve(p, if (t < marble.land) 1f else reach)
    }

    /** Over the plate and the cords, under the face and the words. */
    fun DrawScope.front() {
        // A white edge only where there is an app behind it.
        clipPath(plate, ClipOp.Difference) {
            for (rear in if (act.group) listOf(true, false) else listOf(false)) {
                val disc = act.face(rear)
                if (disc.r > 0 && disc.y < 20) drawCircle(Color.White, (disc.r + 1.6f) * d, Offset(disc.x * d, disc.y * d))
            }
        }
        when (act.style) {
            BannerStyle.MARBLE -> Unit
            BannerStyle.CAT -> catAbove()
            BannerStyle.SLOTH -> slothsOn()
        }
    }

    private fun DrawScope.catAbove() {
        val t = act.t
        val aside = cat.aside(t)
        val reach = cat.reach(t)
        val tilt = -6 * aside + if (cat.smiles(t)) 3 else 0
        // As high as it can sit with its ears on the screen.
        val y = -8f - 1.5f * reach + cat.bob(t)
        // Its body is behind the plate, so only what is above the edge shows.
        clipPath(plate, ClipOp.Difference) {
            withTransform({
                translate(CAT * d, y * d)
                rotate(tilt, Offset.Zero)
                scale(0.82f * d, 0.82f * d, Offset.Zero)
            }) { drawCatHead(colors, Offset(-3.6f * aside, 1.6f * cat.down(t) + 0.4f * aside), cat.open(t), cat.smiles(t)) }
        }
        withTransform({ scale(d, d, Offset.Zero) }) {
            drawCatPaws(colors, plate, d, CAT, reach, mix(CAT - 15, CAT - 28, reach) - cat.push(t) * reach, cat.swat(t))
        }
    }

    private fun DrawScope.slothsOn() {
        val t = act.t
        for ((n, s) in sloths(act.group).withIndex()) {
            val hand = hands[n]
            if (!act.full) {
                // Only the claws, hooked on the cord, and then they let go.
                val grown = 1 - smooth(t.span(400f, 500f))
                if (grown > 0) for (side in 0..1) withTransform({
                    translate(hand[side * 2], hand[side * 2 + 1])
                    scale(d * grown * 0.9f, d * grown * 0.9f, Offset.Zero)
                }) { drawClaws(colors) }
                continue
            }
            val own = t - s.late
            val size = s.size * (1 - smooth(own.span(LEAVES, LEFT)).let { it * it })
            if (size < 0.18f) continue
            val wave = lifted(t, s)
            val calm = 1 - own.span(900f, 1_200f)
            val dx = hand[2] - hand[0]
            val dy = hand[3] - hand[1]
            withTransform({
                translate((hand[0] + hand[2]) / 2, (hand[1] + hand[3]) / 2)
                rotate(atan2(dy, dx) * 180 / PI.toFloat(), Offset.Zero)
                scale(d * size, d * size, Offset.Zero)
            }) {
                drawSloth(
                    colors,
                    stretch = (8 * kick(own - 70, 0.16f, 210f)).coerceAtLeast(-9f),
                    lean = 12 * kick(own - 60, 0.13f, 70f) * calm - 9 * wave,
                    wave = wave,
                    swing = sin(own.span(640f, 1_120f) * 2 * PI.toFloat()),
                    lids = mix(0.25f, 0.62f, smooth(own.span(400f, 650f))) * (1 - 0.7f * wave),
                    turn = 11 * smooth(own.span(400f, 650f)) * (1 - wave) - 8 * wave,
                )
                for (side in -1..1 step 2) if (side == -1 || wave <= 0f) withTransform({ translate(side * 13f, 0f) }) { drawClaws(colors) }
            }
        }
    }

    private companion object {
        /** The middle of the cat, along the plate. */
        const val CAT = 123f
    }
}

/** The face wherever it is just now. At rest it is the same [Face] as everywhere else. */
@Composable
internal fun ActFace(act: Act, colors: CordColors, mark: String?) {
    val gap = remember { Path() }
    val home = resting(act.group, rear = false)
    val front = (home.r * 2).dp
    Box(
        Modifier.drawBehind {
            if (!act.group) return@drawBehind
            val d = density
            val rear = act.face(rear = true)
            if (rear.r <= 0) return@drawBehind
            val over = act.face(rear = false)
            gap.rewind()
            if (over.r > 0) gap.addOval(Rect(Offset(over.x * d, over.y * d), (over.r + FACE * 0.1f) * d))
            clipPath(gap, ClipOp.Difference) { drawFace(Offset(rear.x * d, rear.y * d), rear.r * d, colors) }
        },
    ) {
        Face(
            colors, mark, front,
            Modifier
                .offset((home.x - home.r).dp, (home.y - home.r).dp)
                .graphicsLayer {
                    val disc = act.face(rear = false)
                    translationX = (disc.x - home.x) * density
                    translationY = (disc.y - home.y) * density
                    scaleX = disc.r / home.r
                    scaleY = scaleX
                    rotationZ = disc.turn
                    alpha = if (disc.r > 0) 1f else 0f
                },
        )
    }
}

/** How far along the cord a sloth holds on, from the camera; its size; and how long after the first it does things. */
private class Sloth(val at: Float, val size: Float, val late: Float)

private val one = listOf(Sloth(0.3f, 0.66f, 0f))
private val three = listOf(Sloth(0.17f, 0.56f, 0f), Sloth(0.35f, 0.62f, 70f), Sloth(0.52f, 0.5f, 130f))
private fun sloths(group: Boolean) = if (group) three else one

/** The room a hanging sloth takes between the camera and the plate, in dp. */
private const val SLOTH_ROOM = 30f
/** When one sets off back along the cord, and when the camera has it. */
private const val LEAVES = 1_270f
private const val LEFT = 1_650f
/** All of them are gone and the cord has stopped by now. */
private const val SLOTH_GONE = 2_100f

/** How far the waving hand is from the cord. */
private fun lifted(t: Float, s: Sloth) = smooth(t.span(480 + s.late, 660 + s.late)) - smooth(t.span(1_120 + s.late, 1_260 + s.late))
