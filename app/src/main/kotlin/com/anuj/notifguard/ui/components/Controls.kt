package com.anuj.notifguard.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.ui.theme.AnekTight
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.Paint
import com.anuj.notifguard.ui.theme.PlateShape
import com.anuj.notifguard.ui.theme.Rubber
import com.anuj.notifguard.ui.theme.SteelDark
import com.anuj.notifguard.ui.theme.YellowBoard
import com.anuj.notifguard.ui.theme.cord
import com.anuj.notifguard.ui.theme.moving

val Side = 24.dp

/** A contact's plug, end on. */
@Composable
fun Avatar(contact: Contact, size: Dp, modifier: Modifier = Modifier, energy: Float = 1f) = Face(contact, size, modifier)

/** Separates things of different kinds. Between rows of the same kind, leave space instead. */
@Composable
fun Hairline(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.5.dp).background(LocalBoard.current.low))

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier.semantics { heading() },
    style = MaterialTheme.typography.headlineMedium,
    color = LocalBoard.current.ink,
)

@Composable
fun Note(text: String, modifier: Modifier = Modifier, color: Color = LocalBoard.current.sub, align: TextAlign? = null) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = color, textAlign = align)

/** A clock time or day. Figures are tabular, so a column of them lines up on the right. */
@Composable
fun Time(text: String, modifier: Modifier = Modifier, strong: Boolean = false) = Text(
    text,
    modifier,
    style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (strong) FontWeight.Bold else FontWeight.Medium),
    color = if (strong) LocalBoard.current.ink else LocalBoard.current.sub,
    maxLines = 1,
    softWrap = false,
)

/** A name. Long ones get narrower before they wrap, and wrap before they are cut. */
@Composable
fun NameText(name: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.headlineLarge, maxLines: Int = 1, color: Color = LocalBoard.current.ink) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val room = constraints.maxWidth
        val fitting = remember(name, style, room, measurer) {
            if (room == Constraints.Infinity || measurer.measure(name, style, softWrap = false, maxLines = 1).size.width <= room) style
            else style.copy(fontFamily = AnekTight, letterSpacing = TextUnit.Unspecified)
        }
        Text(name, style = fitting, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun IconTap(glyph: Glyph, label: String, modifier: Modifier = Modifier, tint: Color = LocalBoard.current.ink, onClick: () -> Unit) {
    Box(
        modifier.size(48.dp).clip(PlateShape).pressable(onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { GlyphIcon(glyph, tint = tint, size = 24.dp) }
}

/** Back on the left, an optional action on the right. Sits below the camera. */
@Composable
fun TopBar(onBack: (() -> Unit)?, action: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = Side, top = 8.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconTap(Glyph.BACK, "Back", onClick = onBack)
        Spacer(Modifier.weight(1f))
        action()
    }
}

@Composable
fun ScreenTitle(title: String, modifier: Modifier = Modifier) = Text(
    title,
    modifier.padding(horizontal = Side).semantics { heading() },
    style = MaterialTheme.typography.displayMedium,
    color = LocalBoard.current.ink,
)

/** SOLID: the one thing to do here. LINE: anything else. DANGER: deletes something; always says what. */
enum class ButtonTone { SOLID, LINE, DANGER }

/** A plate on the board. Filled ones stand proud of it and go down when pressed. */
@Composable
fun PlateButton(
    text: String,
    modifier: Modifier = Modifier,
    tone: ButtonTone = ButtonTone.SOLID,
    enabled: Boolean = true,
    glyph: Glyph? = null,
    onClick: () -> Unit,
) {
    val board = LocalBoard.current
    val haptic = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val flat = tone == ButtonTone.LINE || !enabled
    val down by animateDpAsState(if (pressed && !flat) 3.dp else 0.dp, moving(tween(60)), label = "press")
    val fill = when {
        flat -> if (pressed) board.low else Color.Transparent
        tone == ButtonTone.DANGER -> Rubber
        else -> board.ink
    }
    val ink = when {
        !enabled -> board.sub
        tone == ButtonTone.DANGER -> Paint
        tone == ButtonTone.LINE -> board.ink
        else -> board.onInk
    }
    // The side of the plate, seen under it.
    val side = when {
        tone == ButtonTone.DANGER -> Color.Black
        board.isLight -> Color.Black
        else -> SteelDark
    }
    Box(
        modifier
            .clickable(source, null, enabled, role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            }
            .drawBehind { if (!flat) drawRoundRect(side, Offset(0f, 8.dp.toPx()), Size(size.width, size.height - 8.dp.toPx()), CornerRadius(8.dp.toPx())) }
            .padding(bottom = 3.dp),
        propagateMinConstraints = true,
    ) {
        Row(
            Modifier
                .offset { IntOffset(0, down.roundToPx()) }
                .background(fill, PlateShape)
                .then(if (flat) Modifier.border(2.dp, board.line, PlateShape) else Modifier)
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (glyph != null) {
                GlyphIcon(glyph, tint = ink, size = 20.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, color = ink, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The old name for [PlateButton]. */
@Composable
fun PillButton(
    text: String,
    modifier: Modifier = Modifier,
    tone: ButtonTone = ButtonTone.SOLID,
    enabled: Boolean = true,
    glyph: Glyph? = null,
    onClick: () -> Unit,
) = PlateButton(text, modifier, tone, enabled, glyph, onClick)

/** One of several filters or small choices on a row that scrolls or wraps. */
@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, dot: Aura? = null, role: Role = Role.RadioButton, onClick: () -> Unit) {
    val board = LocalBoard.current
    Row(
        modifier
            .heightIn(min = 48.dp)
            .background(if (selected) board.ink else Color.Transparent, PlateShape)
            .border(2.dp, if (selected) board.ink else board.line, PlateShape)
            .selectable(selected, remember { MutableInteractionSource() }, null, role = role, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) Face(dot.cord, null, 14.dp, Modifier.padding(end = 0.dp))
        if (dot != null) Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (selected) board.onInk else board.ink, maxLines = 1, softWrap = false)
    }
}

/** Two or three exclusive options sharing one track. The chosen one is a white plate. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, disabled: Set<T> = emptySet()) {
    val board = LocalBoard.current
    val index = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val at by animateFloatAsState(index.toFloat(), moving(spring(0.85f, 700f)), label = "segment")
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Min).background(board.low, PlateShape).border(2.dp, board.line, PlateShape).selectableGroup()
            .drawBehind {
                val w = size.width / options.size
                drawRoundRect(board.ink, Offset(w * at, 0f), Size(w, size.height), CornerRadius(8.dp.toPx()))
            },
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            val off = value in disabled
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .selectable(on, remember { MutableInteractionSource() }, null, !off, Role.RadioButton) { onSelect(value) }
                    .heightIn(min = 50.dp)
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (off) {
                    GlyphIcon(Glyph.LOCK, tint = board.sub, size = 18.dp)
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) board.onInk else if (off) board.sub else board.ink,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RowText(title: String, detail: String?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = LocalBoard.current.ink)
        if (detail != null) Note(detail)
    }
}

@Composable
fun ToggleRow(title: String, detail: String?, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier
            .fillMaxWidth()
            .toggleable(checked, remember { MutableInteractionSource() }, null, role = Role.Switch) {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                onChange(it)
            }
            .heightIn(min = 60.dp)
            .padding(horizontal = Side, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, detail, Modifier.weight(1f))
        Spacer(Modifier.width(16.dp))
        SmallLever(checked)
    }
}

@Composable
fun LinkRow(title: String, detail: String?, modifier: Modifier = Modifier, value: String? = null, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().pressable(onClick = onClick).heightIn(min = 60.dp).padding(horizontal = Side, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, detail, Modifier.weight(1f))
        if (value != null) Text(value, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium, color = LocalBoard.current.ink)
        GlyphIcon(Glyph.NEXT, Modifier.padding(start = 6.dp), LocalBoard.current.sub, 20.dp)
    }
}

/** A single radio row. For a list of them use [PlugChoice], which moves one plug between sockets. */
@Composable
fun RadioRow(title: String, detail: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect).padding(horizontal = Side, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, detail, Modifier.weight(1f))
        Spacer(Modifier.width(16.dp))
        SocketCheck(selected)
    }
}

/** A hole cut in the board, with an edge you can see. */
@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
) {
    val board = LocalBoard.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    BasicTextField(
        value,
        onChange,
        modifier.fillMaxWidth().semantics { contentDescription = placeholder },
        singleLine = true,
        interactionSource = source,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = board.ink),
        cursorBrush = SolidColor(board.ink),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        decorationBox = { inner ->
            Box(
                Modifier.background(board.low, PlateShape).border(2.dp, if (focused) board.ink else board.line, PlateShape)
                    .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = board.sub)
                inner()
            }
        },
    )
}

/** Something needs him before the app can do its job. Yellow, because that is what yellow means. */
@Composable
fun Alert(title: String, detail: String, action: String?, modifier: Modifier = Modifier, onAction: () -> Unit = {}) {
    CompositionLocalProvider(LocalBoard provides YellowBoard) {
        Row(
            modifier.fillMaxWidth().background(YellowBoard.ground, PlateShape).padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RowText(title, detail, Modifier.weight(1f))
            if (action != null) PlateButton(action, Modifier.padding(start = 12.dp), onClick = onAction)
        }
    }
}

/** A panel that comes up from the bottom edge, in the same window so it moves with our own springs. */
@Composable
fun Sheet(visible: Boolean, title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(visible, onClose)
    AnimatedVisibility(visible, enter = fadeIn(moving(tween(160))), exit = fadeOut(moving(tween(160)))) {
        Box(
            Modifier.fillMaxSize().background(Color(0x99000000))
                .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close", onClick = onClose),
        )
    }
    AnimatedVisibility(
        visible,
        enter = slideInVertically(moving(spring(0.9f, 420f))) { it },
        exit = slideOutVertically(moving(tween(200))) { it },
    ) {
        Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 40.dp), contentAlignment = Alignment.BottomCenter) {
            val line = LocalBoard.current.line
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(LocalBoard.current.ground)
                    .drawBehind { drawRect(line, size = Size(size.width, 2.dp.toPx())) }
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(bottom = 16.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(start = Side, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Heading(title, Modifier.weight(1f))
                    IconTap(Glyph.CLOSE, "Close", onClick = onClose)
                }
                content()
            }
        }
    }
}

@Composable
fun Confirm(visible: Boolean, title: String, detail: String, confirm: String, onConfirm: () -> Unit, onClose: () -> Unit) {
    Sheet(visible, title, onClose) {
        Note(detail, Modifier.padding(horizontal = Side, vertical = 8.dp))
        Row(Modifier.padding(horizontal = Side, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PlateButton("Keep", Modifier.weight(1f), ButtonTone.LINE, onClick = onClose)
            PlateButton(confirm, Modifier.weight(1f), ButtonTone.DANGER, onClick = onConfirm)
        }
    }
}

/** Nothing here yet: an empty socket, what will fill it, and the way to make that happen. */
@Composable
fun Empty(title: String, detail: String, modifier: Modifier = Modifier, aura: Aura = Aura.ICE, action: String? = null, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(horizontal = Side, vertical = 32.dp)) {
        SocketMark(72.dp)
        Heading(title, Modifier.padding(top = 20.dp))
        Note(detail, Modifier.padding(top = 4.dp).widthIn(max = 320.dp))
        if (action != null) PlateButton(action, Modifier.padding(top = 20.dp), onClick = onAction)
    }
}
