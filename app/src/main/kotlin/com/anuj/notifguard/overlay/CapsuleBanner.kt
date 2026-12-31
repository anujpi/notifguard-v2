package com.anuj.notifguard.overlay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.ui.components.Orb
import com.anuj.notifguard.ui.theme.GuardColors
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.colors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SHOW_MILLIS = 5_000L
private const val EXPANDED_MILLIS = 9_000L

/** Fades and lifts the [index]th piece of content in after the one before it. */
internal fun Modifier.stagger(index: Int, progress: () -> Float) = graphicsLayer {
    val t = progress().span(index * 0.18f, 0.55f + index * 0.18f, easeOut)
    // ModulateAlpha: an offscreen layer would square off an orb's halo.
    compositingStrategy = CompositingStrategy.ModulateAlpha
    alpha = t
    translationY = (1 - t) * 10.dp.toPx()
}

/** The person and group banner: a capsule that pours out of the camera and retracts into it. */
@Composable
fun CapsuleBanner(
    entry: BannerQueue.Entry,
    stage: Stage,
    onGone: () -> Unit,
    modifier: Modifier = Modifier,
    onLeaving: () -> Unit = {},
) {
    val banner = entry.banner
    val colors = banner.contact.aura.colors
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val gone by rememberUpdatedState(onGone)
    val wide = remember { Animatable(if (reduced) 1f else 0f) }
    val tall = remember { Animatable(if (reduced) 1f else 0f) }
    val content = remember { Animatable(if (reduced) 1f else 0f) }
    val fade = remember { Animatable(0f) }
    val press = remember { Animatable(1f) }
    val drag = remember { Drag() }
    var pressed by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        launch { fade.animateTo(1f, tween(if (reduced) 220 else 40)) }
        launch { wide.animateTo(1f, spring(0.72f, 190f)) }
        launch {
            delay(70)
            tall.animateTo(1f, spring(0.56f, 250f))
        }
        content.animateTo(1f, tween(520, delayMillis = 130))
    }

    /** Retracts into the camera. */
    suspend fun retract() {
        if (leaving) return
        leaving = true
        onLeaving()
        if (!reduced) {
            scope.launch { content.animateTo(0f, tween(130)) }
            scope.launch {
                delay(50)
                wide.animateTo(0f, tween(300, easing = easeInOut))
            }
            scope.launch { tall.animateTo(0f, tween(300, easing = easeInOut)) }
            delay(250)
        }
        fade.animateTo(0f, tween(120))
        gone()
    }

    LaunchedEffect(entry, pressed, expanded) {
        if (pressed || leaving) return@LaunchedEffect
        delay(if (expanded) EXPANDED_MILLIS else SHOW_MILLIS)
        // Its own scope: a late touch must not strand a half-retracted capsule.
        scope.launch { retract() }
    }

    fun open() {
        if (leaving) return
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        banner.onOpen()
        scope.launch { retract() }
    }

    val top = with(density) { stage.statusBar.toDp() } + 6.dp
    Box(modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = top, bottom = 14.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .bannerGestures(
                    drag, scope,
                    onPressed = {
                        pressed = it
                        scope.launch { press.animateTo(if (it) 0.97f else 1f, spring(0.6f, 600f)) }
                    },
                    onTap = ::open,
                    onPull = {
                        if (!expanded) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        expanded = true
                    },
                    onThrow = { target, velocity ->
                        leaving = true
                        onLeaving()
                        scope.launch {
                            launch { fade.animateTo(0f, tween(230)) }
                            drag.animateTo(target, spring(1f, 300f), Offset(velocity.x, velocity.y))
                            gone()
                        }
                    },
                )
                .semantics {
                    onClick("Open chat") {
                        open()
                        true
                    }
                }
                .graphicsLayer {
                    // The capsule draws outside its bounds while emerging; an offscreen alpha layer would clip it.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    alpha = fade.value
                    translationX = drag.value.x
                    translationY = drag.value.y
                    scaleX = press.value
                    scaleY = press.value
                }
                .glassCapsule(
                    colors, orbX = 40.dp,
                    from = {
                        with(density) {
                            val r = stage.holeRadius
                            val c = Offset(stage.holeX - 10.dp.toPx(), stage.holeY - top.toPx())
                            Rect(c.x - r * 3.2f, c.y - r * 1.35f, c.x + r * 3.2f, c.y + r * 1.35f)
                        }
                    },
                    wide = { wide.value },
                    tall = { tall.value },
                ),
        ) {
            BannerContent(entry, expanded) { content.value }
        }
    }
}

@Composable
private fun BannerContent(entry: BannerQueue.Entry, expanded: Boolean, progress: () -> Float) {
    val banner = entry.banner
    val colors = banner.contact.aura.colors
    val group = banner as? Banner.Group
    val (title, body, appLabel) = when (banner) {
        is Banner.Person -> Triple(banner.contact.name, banner.text, banner.appLabel)
        is Banner.Group -> Triple(banner.groupName, banner.text, banner.appLabel)
        is Banner.Private -> Triple("", banner.text, "")
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(start = 12.dp, end = 18.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Orb(banner.contact.aura, 56.dp, Modifier.stagger(0, progress), banner.contact.symbol, energy = 0.95f)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).animateContentSize(spring(0.8f, 380f))) {
            Row(Modifier.stagger(1, progress), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineMedium.copy(fontStyle = FontStyle.Italic, fontSize = MaterialTheme.typography.headlineMedium.fontSize * 0.94f),
                    color = GuardColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(appLabel, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall, color = GuardColors.Muted, maxLines = 1)
                if (entry.count > 1) CountBadge(entry.count)
            }
            AnimatedContent(
                body,
                Modifier.stagger(2, progress),
                transitionSpec = { (fadeIn(tween(220, 60)) + slideInVertically(tween(260)) { it / 3 }) togetherWith fadeOut(tween(100)) },
                label = "message",
            ) { text ->
                Text(
                    buildAnnotatedString {
                        if (group != null) {
                            withStyle(SpanStyle(color = colors.core, fontWeight = FontWeight.SemiBold)) { append(group.senderName) }
                            append(": ")
                        }
                        append(text)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = GuardColors.Text.copy(alpha = 0.86f),
                    maxLines = if (expanded) 6 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun CountBadge(count: Int) {
    val bump = remember { Animatable(1f) }
    LaunchedEffect(count) {
        bump.snapTo(1.35f)
        bump.animateTo(1f, spring(0.45f, 420f))
    }
    Box(
        Modifier
            .padding(start = 8.dp)
            .graphicsLayer {
                scaleX = bump.value
                scaleY = bump.value
            }
            .background(GuardColors.Text, CircleShape)
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("$count", style = MaterialTheme.typography.labelMedium, color = GuardColors.Ink)
    }
}
