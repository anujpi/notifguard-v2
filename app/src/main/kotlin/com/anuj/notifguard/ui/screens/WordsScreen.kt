package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.ui.components.Empty
import com.anuj.notifguard.ui.components.ListEditor
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.dissolve
import kotlinx.coroutines.launch

private const val MOST_WORDS = 20

/** The words that get a message through, even from somebody he did not pick. */
@Composable
fun WordsScreen(graph: AppGraph, back: () -> Unit) {
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    fun update(change: (List<String>) -> List<String>) {
        scope.launch { graph.repository.updateSettings { it.copy(words = change(it.words)) } }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(back)
        val scroll = rememberScrollState()
        Column(Modifier.weight(1f).navigationBarsPadding().dissolve(bottom = { scroll.canScrollForward }).verticalScroll(scroll).padding(bottom = 24.dp)) {
            // So that "through" never stands alone.
            ScreenTitle("Words that get\u00A0through")
            Note(
                "A chat or mail with one of these pings you, even from someone you didn't pick. People you switched off stay off.",
                Modifier.padding(horizontal = Side, vertical = 8.dp),
            )
            ListEditor(
                settings.words, "Add a word", MOST_WORDS,
                onAdd = { word -> update { it + word } },
                onRemove = { word -> update { it - word } },
                removal = { "Remove $it" },
            )
            if (settings.words.isEmpty()) Empty("No words yet", "Try exam, deadline or your name.")
        }
    }
}
