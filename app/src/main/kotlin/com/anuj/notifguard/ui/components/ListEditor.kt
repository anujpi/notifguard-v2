package com.anuj.notifguard.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.TextCleaner
import com.anuj.notifguard.ui.theme.LocalBoard

/**
 * A short list he types himself: a field that adds, then a row for each with a way to take it out. What is handed to
 * [onAdd] is trimmed, [length] long and not in [items] already, however it is written. At [max] the field gives way.
 */
@Composable
fun ListEditor(
    items: List<String>,
    hint: String,
    max: Int,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    removal: (String) -> String,
    modifier: Modifier = Modifier,
    length: IntRange = 2..40,
) {
    var typed by rememberSaveable { mutableStateOf("") }
    fun add() {
        val item = typed.trim()
        val key = TextCleaner.key(item)
        // Too short stays in the field, to be finished.
        if (item.length !in length || key.isEmpty()) return
        if (items.none { TextCleaner.key(it) == key }) onAdd(item)
        typed = ""
    }
    Column(modifier.fillMaxWidth()) {
        if (items.size < max) Row(Modifier.padding(horizontal = Side, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            // Never half an emoji at the limit.
            Field(typed, { typed = it.take(length.last).dropLastWhile(Char::isHighSurrogate) }, hint, Modifier.weight(1f), onSend = ::add)
            PlateButton("Add", Modifier.padding(start = 12.dp), enabled = typed.isNotBlank(), onClick = ::add)
        } else Note("That's $max, the most there can be.", Modifier.padding(horizontal = Side, vertical = 8.dp))
        items.forEach { item ->
            // The cross stops 12 dp inside its box; the cross is what has to end on the edge.
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = Side, end = Side - 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(item, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium, color = LocalBoard.current.ink)
                IconTap(Glyph.CLOSE, removal(item), Modifier.padding(start = 12.dp)) { onRemove(item) }
            }
        }
    }
}
