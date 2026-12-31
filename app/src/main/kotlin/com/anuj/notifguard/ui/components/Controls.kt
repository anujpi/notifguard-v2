package com.anuj.notifguard.ui.components

import androidx.compose.ui.text.style.TextAlign
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.ui.initial
import com.anuj.notifguard.ui.theme.GuardColors
import com.anuj.notifguard.ui.theme.Serif
import com.anuj.notifguard.ui.theme.colors

val Side = 24.dp

/** Someone's light, with their symbol or initial inside. */
@Composable
fun Avatar(contact: Contact, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, energy: Float = 0.6f) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Orb(contact.aura, size, symbol = contact.symbol, energy = energy)
        if (contact.symbol == null) {
            Text(
                contact.initial,
                style = TextStyle(fontFamily = Serif, fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { (size * 0.42f).toSp() }),
                color = GuardColors.Ink,
            )
        }
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(GuardColors.Hairline))

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier.semantics { heading() },
    style = MaterialTheme.typography.headlineMedium,
    color = GuardColors.Text,
)

@Composable
fun Note(text: String, modifier: Modifier = Modifier, color: Color = GuardColors.Muted, align: TextAlign? = null) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = color, textAlign = align)

@Composable
fun IconTap(glyph: Glyph, label: String, modifier: Modifier = Modifier, tint: Color = GuardColors.Text, onClick: () -> Unit) {
    Box(
        modifier.size(48.dp).pressable(onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { GlyphIcon(glyph, tint = tint) }
}

/** Back button on the left, optional action on the right. */
@Composable
fun TopBar(onBack: (() -> Unit)?, action: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp).heightIn(min = 60.dp),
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
    color = GuardColors.Text,
)

enum class ButtonTone { SOLID, LINE, DANGER }

@Composable
fun PillButton(
    text: String,
    modifier: Modifier = Modifier,
    tone: ButtonTone = ButtonTone.SOLID,
    enabled: Boolean = true,
    glyph: Glyph? = null,
    onClick: () -> Unit,
) {
    val fill = if (tone == ButtonTone.SOLID) (if (enabled) GuardColors.Text else GuardColors.Raised2) else Color.Transparent
    val ink = when {
        !enabled -> GuardColors.Muted
        tone == ButtonTone.SOLID -> GuardColors.Ink
        tone == ButtonTone.DANGER -> GuardColors.Danger
        else -> GuardColors.Text
    }
    Row(
        modifier
            .pressable(enabled = enabled, onClick = onClick)
            .clip(CircleShape)
            .background(fill)
            .then(if (tone == ButtonTone.LINE) Modifier.border(1.dp, Color(0x33FFFFFF), CircleShape) else Modifier)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) {
            GlyphIcon(glyph, tint = ink, size = 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = ink)
    }
}

/** A selectable pill, for filters and small choices. */
@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, dot: Aura? = null, role: Role = Role.RadioButton, onClick: () -> Unit) {
    val fill by animateColorAsState(if (selected) GuardColors.Text else Color.Transparent, label = "chip")
    Box(
        modifier.defaultMinSize(minHeight = 48.dp).selectable(selected, remember { MutableInteractionSource() }, null, role = role, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(fill)
                .border(BorderStroke(1.dp, if (selected) Color.Transparent else Color(0x26FFFFFF)), CircleShape)
                .heightIn(min = 38.dp)
                .padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dot != null) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(dot.colors.edge))
                Spacer(Modifier.width(7.dp))
            }
            Text(text, style = MaterialTheme.typography.labelMedium, color = if (selected) GuardColors.Ink else GuardColors.Text, maxLines = 1)
        }
    }
}

/** Two or three exclusive options sharing one track. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, disabled: Set<T> = emptySet()) {
    Row(modifier.fillMaxWidth().clip(CircleShape).background(Color(0x0DFFFFFF)).padding(4.dp)) {
        options.forEach { (value, label) ->
            val on = value == selected
            val fill by animateColorAsState(if (on) GuardColors.Raised2 else Color.Transparent, spring(), label = "segment")
            Box(
                Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(fill)
                    .border(1.dp, if (on) Color(0x26FFFFFF) else Color.Transparent, CircleShape)
                    .selectable(on, enabled = value !in disabled, role = Role.RadioButton) { onSelect(value) }
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                val color = when {
                    on -> GuardColors.Text
                    value in disabled -> Color(0xFF5E5558)
                    else -> GuardColors.Muted
                }
                Text(label, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SwitchMark(on: Boolean) {
    val x by animateDpAsState(if (on) 22.dp else 3.dp, spring(dampingRatio = 0.6f, stiffness = 600f), label = "thumb")
    val track by animateColorAsState(if (on) GuardColors.Ember else GuardColors.Raised2, label = "track")
    Box(Modifier.size(48.dp, 29.dp).clip(CircleShape).background(track).border(1.dp, GuardColors.Hairline, CircleShape)) {
        Box(Modifier.offset(x = x).align(Alignment.CenterStart).size(23.dp).clip(CircleShape).background(if (on) GuardColors.Text else GuardColors.Muted))
    }
}

@Composable
fun ToggleRow(title: String, detail: String?, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 60.dp)
            .padding(horizontal = Side, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = GuardColors.Text)
            if (detail != null) Note(detail, Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(16.dp))
        SwitchMark(checked)
    }
}

@Composable
fun LinkRow(title: String, detail: String?, modifier: Modifier = Modifier, value: String? = null, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().pressable(onClick = onClick).heightIn(min = 60.dp).padding(horizontal = Side, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = GuardColors.Text)
            if (detail != null) Note(detail, Modifier.padding(top = 2.dp))
        }
        if (value != null) Note(value, Modifier.padding(start = 12.dp))
        GlyphIcon(Glyph.NEXT, Modifier.padding(start = 6.dp), GuardColors.Muted, 18.dp)
    }
}

/** A radio choice: a small light marks the chosen one. */
@Composable
fun RadioRow(title: String, detail: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect).padding(horizontal = Side, vertical = 12.dp),
    ) {
        Box(Modifier.padding(top = 1.dp).size(20.dp).clip(CircleShape).border(1.5.dp, if (selected) GuardColors.Ember else GuardColors.Muted, CircleShape), Alignment.Center) {
            if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(GuardColors.Ember))
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = GuardColors.Text)
            Note(detail, Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
) {
    BasicTextField(
        value,
        onChange,
        modifier.fillMaxWidth().semantics { contentDescription = placeholder },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = GuardColors.Text),
        cursorBrush = SolidColor(GuardColors.Ember),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        decorationBox = { inner ->
            Box(
                Modifier.clip(RoundedCornerShape(16.dp)).background(GuardColors.Raised2).heightIn(min = 52.dp).padding(horizontal = 18.dp, vertical = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = GuardColors.Muted)
                inner()
            }
        },
    )
}

/** A bottom sheet drawn in the same window, so it moves with our own springs. */
@Composable
fun Sheet(visible: Boolean, title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(visible, onClose)
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.fillMaxSize().background(Color(0xB3000000))
                .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close", onClick = onClose),
        )
    }
    AnimatedVisibility(
        visible,
        enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = 380f)) { it },
        exit = slideOutVertically { it },
    ) {
        Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 40.dp), contentAlignment = Alignment.BottomCenter) {
            val shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(GuardColors.Raised)
                    .border(1.dp, GuardColors.Hairline, shape)
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(bottom = 16.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(start = Side, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Heading(title, Modifier.weight(1f))
                    IconTap(Glyph.CLOSE, "Close", tint = GuardColors.Muted, onClick = onClose)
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
            PillButton("Keep", Modifier.weight(1f), ButtonTone.LINE, onClick = onClose)
            PillButton(confirm, Modifier.weight(1f), ButtonTone.DANGER, onClick = onConfirm)
        }
    }
}

/** An empty screen that says what will show up here. */
@Composable
fun Empty(title: String, detail: String, modifier: Modifier = Modifier, aura: Aura = Aura.EMBER) {
    Column(modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Orb(aura, 96.dp, energy = 0.45f)
        Text(
            title,
            Modifier.padding(top = 16.dp),
            style = MaterialTheme.typography.headlineMedium,
            color = GuardColors.Text,
            textAlign = TextAlign.Center,
        )
        Text(
            detail,
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = GuardColors.Muted,
            textAlign = TextAlign.Center,
        )
    }
}
