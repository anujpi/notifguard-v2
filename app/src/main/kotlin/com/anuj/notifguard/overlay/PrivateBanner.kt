package com.anuj.notifguard.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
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
import com.anuj.notifguard.ui.components.Orb
import com.anuj.notifguard.ui.components.rememberAmbientTime
import com.anuj.notifguard.ui.theme.AuraColors
import com.anuj.notifguard.ui.theme.GuardColors
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.colors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val WAITING_MILLIS = 7_000L
private const val PEEK_MILLIS = 6_000L

/** The full-width light show. It never takes touches; [onSettled] hands over to the orb, [onDone] removes it. */
@Composable
internal fun PrivateLight(style: PrivateStyle, stage: Stage, colors: AuraColors, onSettled: () -> Unit, onDone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    val time = rememberAmbientTime()
    val settled by rememberUpdatedState(onSettled)
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(style.durationMillis, easing = LinearEasing))
        settled()
        fade.animateTo(0f, tween(280))
        done()
    }
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }) {
        drawPrivate(style, progress.value, time.floatValue, stage, colors)
    }
}

/**
 * The orb resting by the camera, and the message it can unfold into. Shows no name, ever.
 * [settled] is false while the light show is still running; the spot is tappable either way.
 */
@Composable
internal fun PrivateHandle(
    entry: BannerQueue.Entry,
    stage: Stage,
    settled: Boolean,
    onUnfold: () -> Unit,
    onGone: () -> Unit,
    onLeaving: () -> Unit = {},
) {
    val banner = entry.banner as Banner.Private
    val colors = banner.contact.aura.colors
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val gone by rememberUpdatedState(onGone)
    val unfold by rememberUpdatedState(onUnfold)
    var unfolded by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val orb = remember { Animatable(0f) }
    val grow = remember { Animatable(0f) }
    val content = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    val press = remember { Animatable(1f) }
    val drag = remember { Drag() }

    fun reveal() {
        if (unfolded || leaving) return
        unfolded = true
        unfold()
        scope.launch { grow.animateTo(1f, if (reduced) tween(1) else spring(0.68f, 280f)) }
        scope.launch { content.animateTo(1f, tween(480, delayMillis = 110)) }
    }

    suspend fun retract() {
        if (leaving) return
        leaving = true
        onLeaving()
        if (unfolded) {
            scope.launch { content.animateTo(0f, tween(130)) }
            grow.animateTo(0f, tween(if (reduced) 1 else 280, easing = easeInOut))
        }
        fade.animateTo(0f, tween(220))
        gone()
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

    LaunchedEffect(settled) {
        if (!settled) return@LaunchedEffect
        orb.animateTo(1f, tween(if (reduced) 500 else 240))
        if (banner.reveal == PrivateReveal.SHOW_MESSAGE) reveal()
    }
    LaunchedEffect(unfolded, pressed, entry) {
        if (pressed || leaving) return@LaunchedEffect
        delay(if (unfolded) PEEK_MILLIS else WAITING_MILLIS)
        scope.launch { retract() }
    }

    val orbCentre = with(density) { stage.orbY.toDp() }
    val gestures = Modifier
        .bannerGestures(
            drag, scope,
            onPressed = {
                pressed = it
                scope.launch { press.animateTo(if (it) 0.94f else 1f, spring(0.6f, 600f)) }
            },
            onTap = ::tap,
            onPull = ::reveal,
            onThrow = { target, velocity ->
                leaving = true
                onLeaving()
                scope.launch {
                    launch { fade.animateTo(0f, tween(220)) }
                    drag.animateTo(target, spring(1f, 300f), Offset(velocity.x, velocity.y))
                    gone()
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
        .graphicsLayer {
            compositingStrategy = CompositingStrategy.ModulateAlpha
            alpha = fade.value
            translationX = drag.value.x
            translationY = drag.value.y
            scaleX = press.value
            scaleY = press.value
        }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        if (!unfolded) {
            Box(
                Modifier.offset(y = orbCentre - 28.dp).size(56.dp).then(gestures),
                contentAlignment = Alignment.Center,
            ) {
                // Sized so its body matches the one the light show leaves behind.
                Orb(banner.contact.aura, 56.dp, Modifier.graphicsLayer {
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    alpha = orb.value
                }, banner.contact.symbol, energy = 0.85f)
                if (entry.count > 1 && settled) Box(Modifier.align(Alignment.TopEnd)) { CountBadge(entry.count) }
            }
        } else {
            val top = with(density) { stage.statusBar.toDp() } + 6.dp
            Box(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = top, bottom = 14.dp)) {
                Box(
                    Modifier.fillMaxWidth().then(gestures).glassCapsule(
                        colors, orbX = 40.dp,
                        from = {
                            with(density) {
                                val r = 24.dp.toPx()
                                val c = Offset(stage.orbX - 10.dp.toPx(), stage.orbY - top.toPx())
                                Rect(c.x - r, c.y - r, c.x + r, c.y + r)
                            }
                        },
                        wide = { grow.value },
                        tall = { grow.value },
                    ),
                ) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(start = 12.dp, end = 20.dp, top = 12.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // The same orb, sliding from the camera to its seat as the glass opens around it.
                        val slide = Modifier.graphicsLayer {
                            val left = 1 - grow.value.coerceAtMost(1f)
                            translationX = left * (stage.orbX - 50.dp.toPx())
                            translationY = left * (stage.orbY - top.toPx() - 40.dp.toPx())
                        }
                        Orb(banner.contact.aura, 56.dp, slide, banner.contact.symbol, energy = 1f)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (entry.count > 1) "${entry.count} messages, just for you" else "Just for you",
                                Modifier.stagger(1) { content.value },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.core,
                            )
                            Text(
                                banner.text,
                                Modifier.stagger(2) { content.value },
                                style = MaterialTheme.typography.bodyLarge,
                                color = GuardColors.Text,
                                maxLines = 5,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

