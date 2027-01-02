package com.anuj.notifguard.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Density
import com.anuj.notifguard.ui.theme.cord
import kotlinx.coroutines.withContext

private val Dark = Color(0xFF101214)
private val DarkRow = Color(0xFF2A2E33)

/** How much of a phone's top it shows, in dp. */
private const val ACROSS = 384f
private const val DEEP = 212f

/** The real banner on a small phone's top, over a dark app. Tap to play it again. */
@Composable
fun BannerPreview(banner: Banner, modifier: Modifier = Modifier) {
    var plays by remember { mutableIntStateOf(0) }
    val replay = { plays++; Unit }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .aspectRatio(ACROSS / DEEP)
            .clipToBounds()
            .background(Dark)
            .clickable(remember { MutableInteractionSource() }, null, onClick = replay)
            .clearAndSetSemantics {
                contentDescription = "Preview"
                onClick("Play again") {
                    replay()
                    true
                }
            },
    ) {
        val width = constraints.maxWidth.toFloat()
        val stage = remember(width) { Stage.preview(width, across = ACROSS) }
        CompositionLocalProvider(LocalDensity provides Density(stage.dp, 1f)) {
            Box(Modifier.matchParentSize().drawBehind { behind(stage) })
            key(plays, banner.contact.bannerStyle, banner is Banner.Group) {
                AlwaysMoving {
                    val act = rememberAct(banner)
                    LaunchedEffect(act) { withContext(OwnPace) { act.enter() } }
                    BannerPlate(BannerQueue.Entry(0, banner, 1), stage, act, Modifier)
                }
            }
        }
    }
}

private fun DrawScope.behind(stage: Stage) {
    val d = stage.dp
    for (i in 0..3) {
        val top = (50 + i * 58) * d
        drawCircle(DarkRow, 20 * d, Offset(34 * d, top + 20 * d))
        drawRoundRect(DarkRow, Offset(66 * d, top + 7 * d), Size((90 + i * 53 % 70) * d, 9 * d), CornerRadius(4.5f * d))
        drawRoundRect(DarkRow, Offset(66 * d, top + 25 * d), Size((180 + i * 47 % 90) * d, 9 * d), CornerRadius(4.5f * d))
    }
    drawCircle(Color.Black, stage.holeRadius, Offset(stage.holeX, stage.holeY))
}
