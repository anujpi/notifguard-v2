package com.anuj.notifguard.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.BannerStyle
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.Face
import com.anuj.notifguard.ui.components.GROUP_FRONT
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.components.drawFace
import com.anuj.notifguard.ui.theme.CordColors
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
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

    /** 1 once the cat has ducked behind the plate to leave with it. */
    internal val duck = Animatable(0f)

    private val marble = Marble(full, group)
    private val cat = Cat(full, group)

    private val length = when (style) {
        BannerStyle.MARBLE -> marble.end
        BannerStyle.CAT -> cat.end
        BannerStyle.SLOTH -> if (full) SLOTH_UP else 650f
    }

    /** Something hangs below the plate, over the app in use. */
    internal val hangs = style == BannerStyle.SLOTH && full && !reduced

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
            BannerStyle.CAT -> if (full) 5 * kick(t - cat.land, 0.35f, 900f) else 0f
            BannerStyle.SLOTH -> 0f
        }

    /** The face; for a group [rear] is the one behind, and gets there first. */
    internal fun face(rear: Boolean): Disc = when (style) {
        BannerStyle.MARBLE -> marble.face(t, rear, hole)
        BannerStyle.CAT -> cat.face(t, rear)
        BannerStyle.SLOTH -> resting(group, rear)
    }

    internal suspend fun enter() = coroutineScope {
        launch { hang.enter(reduced, if (style == BannerStyle.SLOTH) 0.8f else 0.2f) }
        if (reduced) return@coroutineScope
        launch {
            clock.animateTo(length, tween(length.toInt(), easing = LinearEasing))
            clock.snapTo(REST)
        }
    }

    internal suspend fun leave() = coroutineScope {
        launch { duck.animateTo(1f, tween(if (reduced) 0 else 110)) }
        hang.reel(reduced)
    }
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
                Disc(mix(EDGE, home.x + swirlX(0f), q.pow(1.7f)), mix(rim, home.y + swirlY(0f), q * q), mix(size, home.r * 0.9f, q), LAST * (1 - q))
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
        const val EDGE = 64f
        const val LAST = 55f
    }
}

/**
 * A cat looks over the plate, pushes the face, looks at you, and pushes it off the edge into its socket. Then it stays,
 * pleased. The cord is its tail. Of a group's two, each push gets rid of one. Short: it is done already.
 */
private class Cat(val full: Boolean, val group: Boolean) {
    private val size = if (group) 9.5f else 15f
    val land = if (full) 870f else 0f
    val end = if (full) 1_500f else 380f

    fun up(t: Float) = spring(t - if (full) 190 else 20, 0.8f, if (full) 300f else 420f)
    fun smiles(t: Float) = t > if (full) 1_190 else 240
    fun open(t: Float) = min(blink(t, 390f, 110f), blink(t, 600f, 100f))

    /** At the face, and not at you. */
    fun aside(t: Float) = if (!full) 0f else maxOf(t.span(420f, 480f) - t.span(575f, 620f), t.span(680f, 720f) - t.span(1_080f, 1_140f))
    fun down(t: Float) = if (!full) 0f else t.span(790f, 840f) - t.span(1_080f, 1_140f)
    fun push(t: Float) = if (!full) 0f else out(t.span(480f, 570f)) * 8 + t.span(700f, 765f).let { it * it } * 12
    fun reach(t: Float) = if (!full) 0f else out(t.span(430f, 490f)) - smooth(t.span(820f, 960f))

    fun face(t: Float, rear: Boolean): Disc {
        val home = resting(group, rear)
        if (!full || t >= land + 400) return home
        val drop = if (rear) 560f else land - 120
        val hit = drop + 120
        val edge = -size - 1
        val stood = if (rear) 63f else 82f
        if (t < 40) return Disc(stood, edge, 0f, 0f)
        if (t < drop) return Disc(stood - push(t), edge, size * out(t.span(40f, 110f)), -push(t))
        val q = t.span(drop, hit)
        val from = stood - push(drop)
        val squash = 1 - 0.08f * kick(t - hit, 0.3f, 1_500f)
        // Off the edge first, and only then across: it must not pass over the clock.
        return Disc(mix(from, home.x, q.pow(1.4f)), mix(edge, home.y, q * q), mix(size, home.r, q * q) * squash, -28 * (1 - q) * if (q > 0) 1f else 0f)
    }
}

/** Draws whoever brings the face, and the cord if it isn't hanging yet. [plate] is the plate's outline, [hole] the camera's place. */
internal class Props(private val act: Act, private val colors: CordColors, private val plate: Path, hole: Offset, private val d: Float) {
    private val shadeStroke = CordStroke(8 * d)
    private val tail = Path()
    private val marble = Marble(act.full, act.group)
    private val cat = Cat(act.full, act.group)

    init {
        act.hole = Offset(hole.x / d, hole.y / d)
    }

    /** True when it has put its own cords in [path], or wants none. */
    fun cords(path: Path, cx: Float, cy: Float, reach: Float): Boolean {
        if (act.style == BannerStyle.CAT) return true
        if (act.style != BannerStyle.MARBLE || act.t >= marble.end) return false
        if (act.group) {
            for (i in -1..1) trail(path, cx, cy, reach, rear = i == 1, i * 9f, -2f * i * i, i * 7f)
        } else {
            trail(path, cx, cy, reach, rear = false, 0f, 0f, 0f)
        }
        return true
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

    /** Before the plate, so the plate covers it. */
    fun DrawScope.behind(cx: Float, cy: Float, reach: Float) {
        if (act.style != BannerStyle.CAT) return
        val t = act.t
        val up = cat.up(t) * (1 - act.duck.value)
        val sway = 7 * kick(t - 320, 0.12f, 120f) + 5 * kick(t - 1_150, 0.14f, 150f)
        tail.rewind()
        tail.curve(floatArrayOf(cx, cy, cx - 20 * d, cy + (16 + sway) * d, (CAT + 38) * d, (-15 - sway + (1 - up) * 24) * d, (CAT + 11) * d, (1 + (1 - up) * 24) * d), reach)
        drawCord(tail, colors, shadeStroke, lift = 0f, halo = Color.White)
        val aside = cat.aside(t)
        val tilt = -6 * aside + if (cat.smiles(t)) 3 else 0
        // As high as it can sit with its ears on the screen.
        val y = -9.5f - 1.5f * cat.reach(t) + (1 - up) * 42
        withTransform({
            translate(CAT * d, y * d)
            rotate(tilt, Offset.Zero)
            scale(0.82f * d, 0.82f * d, Offset.Zero)
        }) { drawCatHead(colors, Offset(-3.6f * aside, 1.6f * cat.down(t) + 0.4f * aside), cat.open(t), cat.smiles(t)) }
    }

    /** Over the plate, under the face and the words. */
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
            BannerStyle.CAT -> {
                val up = ((cat.up(act.t) - 0.35f) / 0.5f).coerceIn(0f, 1f) * (1 - act.duck.value)
                if (up > 0) withTransform({ scale(d, d, Offset.Zero) }) {
                    val reach = cat.reach(act.t)
                    drawCatPaws(colors, plate, d, CAT, reach, mix(CAT - 15, CAT - 28, reach) - cat.push(act.t) * reach, up)
                }
            }
            BannerStyle.SLOTH -> for (s in sloths(act.group)) {
                // They come over the edge with the sloth and slip off after it has gone.
                val grown = if (act.full) 1 - smooth(act.t.span(SLOTH_UP - 290 + s.late, SLOTH_UP - 190 + s.late)) else act.t.span(20f, 120f) - act.t.span(520f, 640f)
                if (grown <= 0) continue
                val x = size.width / d + s.x
                for (side in -1..1 step 2) {
                    // Off the edge, that hand is drawn with its claws below.
                    if (side == 1 && act.full && lifted(act.t, s) > 0) continue
                    withTransform({
                        translate((x + side * 13 * s.size) * d, size.height)
                        scale(d * s.size * grown, d * s.size * grown, Offset.Zero)
                    }) { drawClaws(edge = true) }
                }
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

/** A sloth's place from the plate's right edge, its size, and how long after the first it does things. */
private class Sloth(val x: Float, val size: Float, val late: Float)

private val one = listOf(Sloth(-74f, 0.94f, 0f))
private val three = listOf(Sloth(-136f, 0.74f, 0f), Sloth(-90f, 0.86f, 70f), Sloth(-43f, 0.68f, 130f))
private fun sloths(group: Boolean) = if (group) three else one

/** All of them are up behind the plate by now. */
private const val SLOTH_UP = 1_750f

/** How far the waving hand is from the edge. */
private fun lifted(t: Float, s: Sloth) = smooth(t.span(480 + s.late, 660 + s.late)) - smooth(t.span(1_120 + s.late, 1_260 + s.late))

/**
 * Sloths that came down holding on to the plate. They wave once, slowly, and climb up behind it. Full width and in the
 * camera's place like the banner, but under it: see [Act.hangs]. [onDone] = nothing left to draw.
 */
@Composable
internal fun Dangling(act: Act, stage: Stage, colors: CordColors, onDone: () -> Unit) {
    val context = LocalContext.current
    val lit = remember(colors) { colors.lit(context.heldAlpha()) }
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(act) {
        snapshotFlow { act.t }.first { it >= SLOTH_UP }
        done()
    }
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = act.hang.fade.value }) {
        val t = act.t
        if (act.plate == IntSize.Zero || t >= SLOTH_UP) return@Canvas
        val d = density
        val down = plateShift(act.hang, act)
        val corner = Offset(Edge.toPx() + act.plate.width, plateTop(stage) + act.plate.height)
        withTransform({
            translate(act.drag.value.x, act.drag.value.y + down)
            rotate(plateTurn(act.hang, act), Offset(stage.holeX, stage.holeY))
            translate(corner.x, corner.y)
        }) {
            for (s in sloths(act.group)) {
                val own = t - s.late
                val wave = lifted(t, s)
                val calm = 1 - own.span(900f, 1_200f)
                withTransform({
                    translate(s.x * d, 0f)
                    scale(d * s.size, d * s.size, Offset.Zero)
                }) {
                    drawSloth(
                        lit,
                        stretch = (8 * kick(own - 70, 0.16f, 210f)).coerceAtLeast(-9f),
                        climb = smooth(own.span(1_270f, 1_600f)),
                        lean = 12 * kick(own - 60, 0.13f, 70f) * calm - 9 * wave,
                        wave = wave,
                        swing = sin(own.span(640f, 1_120f) * 2 * PI.toFloat()),
                        lids = mix(0.25f, 0.62f, smooth(own.span(400f, 650f))) * (1 - 0.7f * wave),
                        turn = 11 * smooth(own.span(400f, 650f)) * (1 - wave) - 8 * wave,
                    )
                }
            }
        }
    }
}
