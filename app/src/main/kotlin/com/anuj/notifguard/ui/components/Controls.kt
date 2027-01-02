package com.anuj.notifguard.ui.components

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.ExperimentalComposeUiApi
import android.view.inputmethod.EditorInfo
import com.anuj.notifguard.ui.theme.Board
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.composed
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
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.Aura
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

/** Separates things of different kinds. Between rows of the same kind, leave space instead. */
@Composable
fun Hairline(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.5.dp).background(LocalBoard.current.low))

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier.semantics { heading() },
    style = MaterialTheme.typography.titleLarge,
    color = LocalBoard.current.ink,
)

@Composable
fun Note(text: String, modifier: Modifier = Modifier, color: Color = LocalBoard.current.sub, align: TextAlign? = null) =
    Text(text, modifier, style = MaterialTheme.typography.bodyLarge, color = color, textAlign = align)

/** A clock time or day. Figures are tabular, so a column of them lines up on the right. */
@Composable
fun Time(text: String, modifier: Modifier = Modifier, strong: Boolean = false) = Text(
    text,
    modifier,
    style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (strong) FontWeight.Bold else FontWeight.Medium),
    color = if (strong) LocalBoard.current.ink else LocalBoard.current.sub,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

/**
 * A name. One that doesn't fit gets narrower, then wraps between words, then loses whole words from the end. If even its first
 * word is too wide it goes down to titleLarge, and only then is a word cut. Read out whole however much of it shows.
 */
@Composable
fun NameText(name: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.headlineLarge, maxLines: Int = 2, color: Color = LocalBoard.current.ink) {
    val measurer = rememberTextMeasurer()
    val small = MaterialTheme.typography.titleLarge
    BoxWithConstraints(modifier) {
        val room = constraints.maxWidth
        val shown = remember(name, style, maxLines, room, measurer) { fitName(name, style, small, maxLines, room, measurer) }
        Text(
            shown.text,
            if (shown.text == name) Modifier else Modifier.clearAndSetSemantics { text = AnnotatedString(name) },
            style = shown.style,
            color = color,
            maxLines = shown.lines,
            softWrap = shown.lines > 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Whether every word of [name] fits on a line [room] wide with [time] at its end. If not, the time goes under the message. */
@Composable
fun fitsBeside(name: String, time: String, style: TextStyle, room: Int): Boolean {
    val measurer = rememberTextMeasurer()
    val timeStyle = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold)
    val gap = with(LocalDensity.current) { 12.dp.roundToPx() }
    return remember(name, time, room, measurer, style, timeStyle, gap) {
        fun width(text: String, style: TextStyle) = measurer.measure(text, style, softWrap = false, maxLines = 1).size.width
        val beside = room - width(time, timeStyle) - gap
        name.split(' ').all { width(it, style.copy(fontFamily = AnekTight)) <= beside }
    }
}

private class ShownName(val text: String, val style: TextStyle, val lines: Int)

private fun fitName(name: String, style: TextStyle, small: TextStyle, maxLines: Int, room: Int, measurer: TextMeasurer): ShownName {
    fun TextStyle.tight() = copy(fontFamily = AnekTight, letterSpacing = TextUnit.Unspecified, lineBreak = LineBreak.Simple)
    fun fits(text: String, s: TextStyle) = measurer.measure(text, s, softWrap = false, maxLines = 1).size.width <= room
    if (room == Constraints.Infinity || fits(name, style)) return ShownName(name, style, 1)
    val words = name.split(' ')
    // A word wider than the line would be broken anywhere.
    for (s in listOf(style.tight(), small.tight()).distinctBy { it.fontSize }) {
        if (fits(name, s)) return ShownName(name, s, 1)
        if (!fits(words.first() + if (words.size > 1) "…" else "", s)) continue
        for (n in words.size downTo 1) {
            val text = if (n == words.size) name else words.take(n).joinToString(" ").trimEnd { !it.isLetterOrDigit() && it !in ")]}" } + "…"
            if (!words.take(n).all { fits(it, s) }) continue
            if (!measurer.measure(text, s, maxLines = maxLines, constraints = Constraints(maxWidth = room)).hasVisualOverflow) {
                return ShownName(if (n == words.size) name else closed(text.dropLast(1)) + "…", s, maxLines)
            }
        }
    }
    return ShownName(name, small.tight(), 1)
}

/** [cut] without a bracket the cutting left open, or the stray mark before it: "CSE (Section B" is "CSE". */
internal fun closed(cut: String): String {
    fun String.tidy() = trimEnd { !it.isLetterOrDigit() && it !in ")]}" }
    var text = cut
    while (true) {
        val open = mutableListOf<Int>()
        text.forEachIndexed { i, c -> if (c in "([{") open += i else if (c in ")]}") open.removeLastOrNull() }
        val from = open.firstOrNull() ?: return text.tidy()
        // A name that is nothing but the bracket keeps its words, without the bracket.
        text = if (from == 0) text.drop(1) else text.take(from).tidy()
    }
}

@Composable
fun IconTap(glyph: Glyph, label: String, modifier: Modifier = Modifier, tint: Color = LocalBoard.current.ink, onClick: () -> Unit) {
    Box(
        modifier.size(48.dp).clip(PlateShape).pressable(onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { GlyphIcon(glyph, tint = tint, size = 24.dp) }
}

/** Back on the left, an optional [ButtonTone.TEXT] action on the right. Sits below the camera. */
@Composable
fun TopBar(onBack: (() -> Unit)?, action: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 6.dp, end = Side - TextReach, top = 8.dp).heightIn(min = 56.dp),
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

/**
 * SOLID: the one thing to do here, raised. FLAT: another thing to do. TEXT: a way out or a small correction, just words on a line.
 * DANGER: deletes something; always says what. Disabled: an empty outline. An outline with nothing wrong is a [Field].
 */
enum class ButtonTone { SOLID, FLAT, TEXT, DANGER }

/** A [ButtonTone.TEXT] button reaches this far past its words, so beside an edge move it out by as much. */
val TextReach = 10.dp

/** A flat plate under the finger: darker than it was, so its words stay readable. */
internal fun sunk(board: Board) = lerp(board.low, Color.Black, if (board.isLight) 0.12f else 0.35f)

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
    val flat = tone == ButtonTone.FLAT || tone == ButtonTone.TEXT || !enabled
    val down by animateDpAsState(if (pressed && !flat) 3.dp else 0.dp, moving(tween(60)), label = "press")
    val fill = when {
        !enabled -> Color.Transparent
        tone == ButtonTone.TEXT -> if (pressed) board.low else Color.Transparent
        tone == ButtonTone.FLAT -> if (pressed) sunk(board) else board.low
        // On yellow the thing to do is black already.
        tone == ButtonTone.DANGER -> if (board.isLight) Paint else Rubber
        else -> board.ink
    }
    val ink = when {
        !enabled -> board.sub
        tone == ButtonTone.DANGER -> if (board.isLight) Rubber else Paint
        tone == ButtonTone.FLAT || tone == ButtonTone.TEXT -> board.ink
        else -> board.onInk
    }
    // The side of the plate, seen under it.
    val side = when {
        fill == Rubber || fill == YellowBoard.ink -> Color.Black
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
                .then(if (!enabled) Modifier.border(1.dp, board.line, PlateShape) else Modifier)
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = if (tone == ButtonTone.TEXT) TextReach else 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (glyph != null) {
                GlyphIcon(glyph, tint = ink, size = 20.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text,
                if (tone == ButtonTone.TEXT && enabled) Modifier.drawBehind { drawRect(board.line, Offset(0f, size.height), Size(size.width, 2.dp.toPx())) } else Modifier,
                style = MaterialTheme.typography.titleMedium,
                color = ink,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** One of several filters or small choices on a row that scrolls or wraps. */
@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, dot: Aura? = null, role: Role = Role.RadioButton, onClick: () -> Unit) {
    val board = LocalBoard.current
    Row(
        modifier
            .heightIn(min = 48.dp)
            .background(if (selected) board.ink else board.low, PlateShape)
            .selectable(selected, remember { MutableInteractionSource() }, null, role = role, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) Face(dot.cord, null, 14.dp, Modifier.padding(end = 0.dp))
        if (dot != null) Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, color = if (selected) board.onInk else board.ink, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

/** Two or three exclusive options sharing one track. The chosen one is a white plate. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val board = LocalBoard.current
    val chosen = options.indexOfFirst { it.first == selected }
    val index = chosen.coerceAtLeast(0)
    val at by animateFloatAsState(index.toFloat(), moving(spring(0.85f, 700f)), label = "segment")
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Min).background(board.low, PlateShape).selectableGroup()
            .drawBehind {
                val w = size.width / options.size
                val gap = 4.dp.toPx()
                // None of these when the choice is in another row of them.
                if (chosen >= 0) drawRoundRect(board.ink, Offset(w * at + gap, gap), Size(w - gap * 2, size.height - gap * 2), CornerRadius(5.dp.toPx()))
            },
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .selectable(on, remember { MutableInteractionSource() }, null, role = Role.RadioButton) { onSelect(value) }
                    .heightIn(min = 50.dp)
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (on) board.onInk else board.ink,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The second line of a row, a size under the first. */
@Composable
fun Detail(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = LocalBoard.current.sub)

@Composable
fun RowText(title: String, detail: String?, modifier: Modifier = Modifier, strong: Boolean = true, color: Color = LocalBoard.current.ink) {
    Column(modifier) {
        Text(title, style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (detail != null) Detail(detail)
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
        // The arrow stops this far inside its box; the arrow is what has to end on the edge.
        GlyphIcon(Glyph.NEXT, Modifier.padding(start = 6.dp).offset(x = 5.6.dp), LocalBoard.current.sub, 20.dp)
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
    lines: Int = 1,
    /** A password: dots, and a keyboard that neither corrects nor suggests. */
    secret: Boolean = false,
    /** The keyboard's own key sends it. */
    onSend: (() -> Unit)? = null,
) {
    val board = LocalBoard.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Unlearned { BasicTextField(
        value,
        onChange,
        modifier.fillMaxWidth().labelled(placeholder, value).then(if (secret) Modifier.semantics { password() } else Modifier),
        singleLine = lines == 1,
        maxLines = lines,
        interactionSource = source,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = board.ink),
        cursorBrush = SolidColor(board.ink),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = if (secret) KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false) else fieldKeyboard(keyboard, onSend),
        keyboardActions = KeyboardActions(onSend = { onSend?.invoke() }),
        decorationBox = { inner -> FieldPlate(value, placeholder, focused, inner) },
    ) }
}

/** The same, for words that are put in for him, with the cursor where it should be. */
@Composable
fun Field(
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    lines: Int = 1,
    onSend: (() -> Unit)? = null,
) {
    val board = LocalBoard.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Unlearned { BasicTextField(
        value,
        onChange,
        modifier.fillMaxWidth().labelled(placeholder, value.text),
        singleLine = lines == 1,
        maxLines = lines,
        interactionSource = source,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = board.ink),
        cursorBrush = SolidColor(board.ink),
        keyboardOptions = fieldKeyboard(KeyboardType.Text, onSend),
        keyboardActions = KeyboardActions(onSend = { onSend?.invoke() }),
        decorationBox = { inner -> FieldPlate(value.text, placeholder, focused, inner) },
    ) }
}

private fun fieldKeyboard(keyboard: KeyboardType, onSend: (() -> Unit)?) = KeyboardOptions(
    capitalization = if (onSend != null) KeyboardCapitalization.Sentences else KeyboardCapitalization.Unspecified,
    keyboardType = keyboard,
    imeAction = if (onSend != null) ImeAction.Send else ImeAction.Unspecified,
)

@Composable
private fun FieldPlate(value: String, placeholder: String, focused: Boolean, inner: @Composable () -> Unit) {
    val board = LocalBoard.current
    Box(
        Modifier.background(board.low, PlateShape).border(2.dp, if (focused) board.ink else board.line, PlateShape)
            .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = board.sub)
        inner()
    }
}

/**
 * Names a text field for a screen reader. A content description is read instead of what is typed, so once there is
 * something typed the name moves to the state, which is read along with it.
 */
fun Modifier.labelled(label: String, value: String) = semantics { if (value.isEmpty()) contentDescription = label else stateDescription = label }

/** Text fields in [content] ask the keyboard not to learn what is typed in them: names are nobody else's business. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Unlearned(content: @Composable () -> Unit) = InterceptPlatformTextInput(
    { request, next ->
        next.startInputMethod(
            PlatformTextInputMethodRequest { info ->
                request.createInputConnection(info).also { info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }
            },
        )
    },
    content,
)

/** Something needs him before the app can do its job. Yellow, because that is what yellow means. */
@Composable
fun Alert(title: String, detail: String, action: String?, modifier: Modifier = Modifier, onAction: () -> Unit = {}) {
    // On a yellow board the plate needs an edge to be one.
    val edge = if (LocalBoard.current.isLight) Modifier.border(2.dp, YellowBoard.ink, PlateShape) else Modifier
    CompositionLocalProvider(LocalBoard provides YellowBoard) {
        Row(
            modifier.fillMaxWidth().background(YellowBoard.ground, PlateShape).then(edge).padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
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
            Modifier.fillMaxSize()
                // Past the sides too, which a page keeps clear of the camera and the bar when it lies on its side.
                .drawBehind { drawRect(Color(0x99000000), Offset(-size.width, 0f), Size(size.width * 3, size.height)) }
                .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close", onClick = onClose)
                .semantics { contentDescription = "Dismiss" },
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
                    // Taps on the panel stop here, without making the whole of it one dead button to a screen reader.
                    .pointerInput(Unit) { detectTapGestures {} }
                    .semantics { paneTitle = title }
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
            PlateButton("Keep", Modifier.weight(1f), ButtonTone.FLAT, onClick = onClose)
            PlateButton(confirm, Modifier.weight(1f), ButtonTone.DANGER, onClick = onConfirm)
        }
    }
}

/** Nothing here yet: what will fill it, and the way to make that happen. */
@Composable
fun Empty(title: String, detail: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(horizontal = Side, vertical = 32.dp)) {
        Heading(title)
        Note(detail, Modifier.padding(top = 4.dp).widthIn(max = 320.dp))
        if (action != null) PlateButton(action, Modifier.padding(top = 20.dp), onClick = onAction)
    }
}

/** How far content takes to disappear into a fixed bar, so a line of text is never sliced. */
val BarFade = 16.dp

/**
 * Fades a scrolling thing out at an edge that has more beyond it. It fades the content itself, not with a colour
 * over it, so a cord running behind is left whole.
 */
fun Modifier.dissolve(top: () -> Boolean = { false }, bottom: () -> Boolean = { false }): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val fade = BarFade.toPx()
        val from = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, fade)
        val to = Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - fade, size.height)
        onDrawWithContent {
            drawContent()
            if (top()) drawRect(from, size = Size(size.width, fade), blendMode = BlendMode.DstIn)
            if (bottom()) drawRect(to, Offset(0f, size.height - fade), Size(size.width, fade), blendMode = BlendMode.DstIn)
        }
    }

/** The same for a page that ends above a fixed bar on its own board; cheaper, because nothing needs a layer. */
fun Modifier.fadeIntoBoard(): Modifier = composed {
    val ground = LocalBoard.current.ground
    drawWithCache {
        val top = size.height - BarFade.toPx()
        val fade = Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground), top, size.height)
        onDrawWithContent {
            drawContent()
            drawRect(fade, Offset(0f, top), Size(size.width, BarFade.toPx()))
        }
    }
}
