package com.anuj.notifguard.overlay

import androidx.compose.runtime.produceState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.PrivateReveal
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.ui.components.Face
import com.anuj.notifguard.ui.components.Time
import com.anuj.notifguard.ui.theme.CordColors
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.cord
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val WAITING_MILLIS = 7_000L
private const val PEEK_MILLIS = 6_000L
private const val HURRIED_MILLIS = 1_500L
private const val HURRIED_PEEK_MILLIS = 3_500L
private const val SHADES = 9
/** The most one frame moves the animation on. When the phone stalls it waits, and is not over before anyone saw it. */
private const val LONGEST_STEP = 50_000_000L

/** The full-width animation. It never takes touches; [onSettled] hands over to what rests, [onDone] removes it. */
@Composable
internal fun PrivateLight(style: PrivateStyle, stage: Stage, colors: CordColors, onSettled: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val lit = remember(colors) { colors.lit(context.heldAlpha()) }
    var progress by remember { mutableFloatStateOf(0f) }
    val settled by rememberUpdatedState(onSettled)
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) { stage.prepare(style) }
        // Its own clock: the phone's animation setting would end it before it began.
        val whole = style.durationMillis * 1_000_000L
        var played = 0L
        var last = withFrameNanos { it }
        while (played < whole) withFrameNanos {
            played += (it - last).coerceIn(0, LONGEST_STEP)
            last = it
            progress = (played.toFloat() / whole).coerceAtMost(1f)
        }
        settled()
        // The resting piece is drawn at this strength; let it get on screen before this goes.
        repeat(2) { withFrameNanos {} }
        done()
    }
    Canvas(Modifier.fillMaxSize()) { drawPrivate(style, progress, stage, lit) }
}

/**
 * What the animation leaves by the camera, and the message it can open into. Shows no name, ever.
 * [settled] is false while the animation is still running; the spot is tappable either way. When the words are to be
 * shown, the plate with them is there from the first frame, and [act] brings its face.
 */
@Composable
internal fun PrivateHandle(
    entry: BannerQueue.Entry,
    stage: Stage,
    settled: Boolean,
    onUnfold: () -> Unit,
    onGone: () -> Unit,
    onLeaving: () -> Unit = {},
    act: Act? = null,
    hurried: Boolean = false,
) {
    val banner = entry.banner as Banner.Private
    val colors = banner.contact.aura.cord
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val gone by rememberUpdatedState(onGone)
    val unfold by rememberUpdatedState(onUnfold)
    var unfolded by remember { mutableStateOf(banner.reveal == PrivateReveal.SHOW_MESSAGE) }
    var pressed by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val rest = remember { Animatable(0f) }
    // From the strength the animation was held at, up to full.
    val rise = remember { Animatable(0f) }
    val context = LocalContext.current
    val held = remember { context.heldAlpha() }
    val shades = remember(colors) {
        val lit = colors.lit(held)
        Array(SHADES) { CordColors(lerp(lit.base, colors.base, it / (SHADES - 1f))) }
    }
    val hang = remember { act?.hang ?: Hang(reduced) }
    val drag = remember { act?.drag ?: Drag() }
    val style = banner.contact.privateStyle
    val prepared by produceState(false, stage) {
        withContext(Dispatchers.Default) { stage.prepare(style) }
        value = true
    }

    fun reveal() {
        if (unfolded || leaving) return
        unfolded = true
        unfold()
        scope.launch { drag.snapTo(Offset.Zero) }
        scope.launch { hang.enter(reduced) }
    }

    suspend fun retract() {
        if (leaving) return
        leaving = true
        onLeaving()
        try {
            if (unfolded) act?.leave() ?: hang.reel(reduced) else rest.animateTo(0f, tween(220))
        } finally {
            gone()
        }
    }

    fun tap() {
        if (leaving) return
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (banner.reveal == PrivateReveal.TAP_TO_PEEK && !unfolded) {
            reveal()
        } else {
            banner.onOpen()
            scope.launch { retract() }
        }
    }

    LaunchedEffect(Unit) {
        if (unfolded) act?.enter() ?: hang.enter(reduced)
    }
    LaunchedEffect(settled) {
        if (!settled || unfolded) return@LaunchedEffect
        rest.snapTo(1f)
        rise.animateTo(1f, tween(300, delayMillis = 32))
    }
    LaunchedEffect(unfolded, pressed, entry) {
        if (pressed || leaving) return@LaunchedEffect
        delay(if (unfolded) PEEK_MILLIS else WAITING_MILLIS)
        scope.launch { retract() }
    }
    LaunchedEffect(hurried, settled, unfolded, pressed) {
        if (!hurried || !settled || pressed || leaving) return@LaunchedEffect
        delay(if (unfolded) HURRIED_PEEK_MILLIS else HURRIED_MILLIS)
        scope.launch { retract() }
    }

    val gestures = Modifier
        .bannerGestures(
            drag, scope, { leaving },
            onPressed = {
                pressed = it
                scope.launch { hang.press.animateTo(if (it) 1f else 0f, spring(0.6f, 900f)) }
            },
            onTap = ::tap,
            onPull = ::reveal,
            onThrow = { target, velocity ->
                leaving = true
                onLeaving()
                scope.launch {
                    try {
                        launch { if (unfolded) hang.letGo() else rest.animateTo(0f, tween(220)) }
                        drag.animateTo(target, spring(1f, 300f), Offset(velocity.x, velocity.y))
                    } finally {
                        gone()
                    }
                }
            },
        )
        .semantics {
            contentDescription = "Private message"
            onClick("Open") {
                tap()
                true
            }
        }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        if (!unfolded) {
            Box(Modifier.size(96.dp, with(density) { stage.restHeight.toDp() }).then(gestures)) {
                Canvas(
                    Modifier.fillMaxSize().graphicsLayer {
                        alpha = rest.value * mix(held, 1f, rise.value)
                        translationX = drag.value.x
                        translationY = drag.value.y + hang.press.value * 2.dp.toPx()
                    },
                ) {
                    if (!prepared) return@Canvas
                    val shade = shades[(rise.value * (SHADES - 1)).roundToInt()]
                    translate(left = size.width / 2 - stage.holeX) { drawPrivate(style, 1f, stage, shade) }
                }
                if (entry.count > 1 && settled) {
                    // Below and beside what rests, which is widest higher up.
                    Box(Modifier.align(Alignment.BottomEnd).padding(end = 2.dp)) { CountBadge(entry.count, loose = true) }
                }
            }
        } else {
            HungPlate(stage, colors, false, hang, drag, gestures, act = act) { PrivateContent(colors, banner.text, entry.count, act) }
        }
    }
}

/** The message and nothing about who sent it: no name, initial or symbol. */
@Composable
private fun PrivateContent(colors: CordColors, text: String, count: Int, act: Act?) {
    val face = 38.dp
    Box(Modifier.fillMaxWidth().heightIn(min = 78.dp), contentAlignment = Alignment.CenterStart) {
        if (act != null) Box(Modifier.align(Alignment.TopStart)) { ActFace(act, colors, null) }
        else Face(colors, null, face, Modifier.align(Alignment.TopStart).offset(x = SocketX - face / 2, y = SocketY - face / 2))
        Column(
            Modifier.fillMaxWidth().padding(start = TextStart, end = 14.dp, top = 13.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (count > 1) Time("$count messages")
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                color = LocalBoard.current.ink,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
