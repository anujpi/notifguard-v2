package com.anuj.notifguard.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import com.anuj.notifguard.ui.theme.LocalBoard

/** The press of a row: the board sinks under the finger, with a tick. Plates have their own, see [PlateButton]. */
fun Modifier.pressable(
    role: Role = Role.Button,
    label: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val low = LocalBoard.current.low
    drawBehind { if (pressed) drawRect(low) }.clickable(source, indication = null, enabled = enabled, onClickLabel = label, role = role) {
        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
        onClick()
    }
}

/** From the first design, where lists faded in. Now it only shows its content; remove the calls. */
@Composable
fun Appear(index: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Box(modifier) { content() }
