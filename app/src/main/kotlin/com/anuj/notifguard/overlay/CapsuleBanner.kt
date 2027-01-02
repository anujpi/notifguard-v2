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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.NameText
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.initial
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SHOW_MILLIS = 5_000L
private const val HURRIED_MILLIS = 2_500L
private const val EXPANDED_MILLIS = 9_000L

/** The person and group banner: a plate let down from the camera on the sender's cord. */
@Composable
fun CapsuleBanner(
    entry: BannerQueue.Entry,
    stage: Stage,
    onGone: () -> Unit,
    modifier: Modifier = Modifier,
    act: Act = rememberAct(entry.banner),
    onLeaving: () -> Unit = {},
    /** Others are waiting for their turn. */
    hurried: Boolean = false,
) {
    val banner = entry.banner
    val reduced = LocalReducedMotion.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val gone by rememberUpdatedState(onGone)
    val hang = act.hang
    val drag = act.drag
    var pressed by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val enough = rememberEnough()
    Announce(entry)

    LaunchedEffect(Unit) { act.enter() }

    suspend fun retract() {
        if (leaving) return
        leaving = true
        onLeaving()
        try {
            act.leave()
        } finally {
            gone()
        }
    }

    LaunchedEffect(entry, pressed, expanded) {
        if (pressed || leaving) return@LaunchedEffect
        delay(enough(if (expanded) EXPANDED_MILLIS else SHOW_MILLIS))
        // Its own scope: a late touch must not strand a half-retracted plate.
        scope.launch { retract() }
    }
    LaunchedEffect(hurried, pressed, expanded) {
        if (!hurried || pressed || expanded || leaving) return@LaunchedEffect
        delay(enough(HURRIED_MILLIS))
        scope.launch { retract() }
    }

    fun open() {
        if (leaving) return
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        banner.onOpen()
        scope.launch { retract() }
    }

    // Always the one shown now: a banner can change in place.
    val answer = when (banner) {
        is Banner.Person -> banner.answer
        is Banner.Group -> banner.answer
        is Banner.Private -> null
    }
    var canAnswer by remember { mutableStateOf(false) }
    LaunchedEffect(entry, expanded) { canAnswer = expanded && answer?.ready?.invoke() == true }

    /** The app's reply sheet, or the chat if it can't be answered from there any more. */
    fun reply() {
        if (leaving) return
        if (answer?.ready?.invoke() != true) return open()
        answer.open()
        scope.launch { retract() }
    }

    val gestures = Modifier
        .bannerGestures(
            drag, scope, { leaving },
            onPressed = {
                pressed = it
                scope.launch { hang.press.animateTo(if (it) 1f else 0f, spring(0.6f, 900f)) }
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
                    try {
                        launch { hang.letGo() }
                        drag.animateTo(target, spring(1f, 300f), Offset(velocity.x, velocity.y))
                    } finally {
                        gone()
                    }
                }
            },
        )
        .semantics {
            onClick("Open chat") {
                open()
                true
            }
            dismiss("Dismiss") {
                scope.launch { retract() }
                true
            }
            // A screen reader can't pull it open, so it is offered the reply as it stands.
            if (answer != null) customActions = listOf(CustomAccessibilityAction("Reply") { reply(); true })
        }
    BannerPlate(entry, stage, act, gestures, modifier, expanded, if (canAnswer) ::reply else null)
}

/** The plate and everything on it, without what makes it come and go. */
@Composable
internal fun BannerPlate(
    entry: BannerQueue.Entry,
    stage: Stage,
    act: Act,
    gestures: Modifier,
    modifier: Modifier = Modifier,
    expanded: Boolean = false,
    onReply: (() -> Unit)? = null,
) {
    val banner = entry.banner
    HungPlate(stage, banner.cord, banner is Banner.Group, act.hang, act.drag, gestures, modifier, act) {
        BannerContent(entry, expanded, act, onReply)
    }
}

@Composable
private fun BannerContent(entry: BannerQueue.Entry, expanded: Boolean, act: Act, onReply: (() -> Unit)?) {
    val banner = entry.banner
    val board = LocalBoard.current
    val contact = banner.contact
    val group = banner as? Banner.Group
    val (title, body, appLabel) = when (banner) {
        is Banner.Person -> Triple(contact.name, banner.text, banner.appLabel)
        is Banner.Group -> Triple(banner.groupName, banner.text, banner.appLabel)
        is Banner.Private -> Triple("", banner.text, "")
    }
    Box(Modifier.fillMaxWidth().heightIn(min = 78.dp)) {
        ActFace(act, banner.cord, contact.symbol ?: contact.initial)
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = TextStart, end = 14.dp, top = 11.dp, bottom = 13.dp)
                .animateContentSize(spring(0.8f, 380f)),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            val name: @Composable (Modifier) -> Unit = {
                NameText(title, it, MaterialTheme.typography.titleLarge, maxLines = if (group != null) 2 else 1)
            }
            val from: @Composable (Modifier) -> Unit = {
                Row(it, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        appLabel,
                        Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.bodySmall,
                        color = board.sub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (entry.count > 1) CountBadge(entry.count)
                }
            }
            // With large text there isn't room for both: the name gets the line to itself.
            if (LocalDensity.current.fontScale > 1.15f) {
                name(Modifier.fillMaxWidth())
                from(Modifier)
            } else {
                Row {
                    name(Modifier.weight(1f))
                    from(Modifier.widthIn(max = 150.dp).padding(start = 10.dp, top = 5.dp))
                }
            }
            AnimatedContent(
                body,
                transitionSpec = { (fadeIn(tween(160, 60)) + slideInVertically(tween(220)) { it / 3 }) togetherWith fadeOut(tween(80)) },
                label = "message",
            ) { text ->
                Text(
                    buildAnnotatedString {
                        if (group != null) {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(group.senderName) }
                            append("  ")
                        }
                        append(text)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = board.ink,
                    textAlign = TextAlign.Start,
                    maxLines = if (expanded) 6 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // With the column's own 3 dp, 8 dp under the words.
            if (onReply != null) PlateButton("Reply", Modifier.padding(top = 5.dp), ButtonTone.FLAT, onClick = onReply)
        }
    }
}

/**
 * How many are waiting, on a small white plate that jumps when it changes. [loose] is for one that sits
 * on another app with no plate under it: green, with an edge, so it holds on white as well as black.
 */
@Composable
internal fun CountBadge(count: Int, loose: Boolean = false) {
    val board = LocalBoard.current
    val bump = remember { Animatable(1f) }
    var seen by remember { mutableStateOf(count) }
    LaunchedEffect(count) {
        if (seen == count) return@LaunchedEffect
        seen = count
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
            .background(if (loose) board.ground else board.ink, RoundedCornerShape(5.dp))
            .border(2.dp, if (loose) board.line else board.ink, RoundedCornerShape(5.dp))
            .widthIn(min = 22.dp)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("$count", style = MaterialTheme.typography.bodySmall, color = if (loose) board.ink else board.onInk)
    }
}
