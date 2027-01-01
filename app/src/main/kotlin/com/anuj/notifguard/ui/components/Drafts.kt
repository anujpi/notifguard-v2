package com.anuj.notifguard.ui.components

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import com.anuj.notifguard.data.Chat
import com.anuj.notifguard.data.StoredMessage

/**
 * What the reply sheet answers, and the words begun in it for each chat. They outlast the sheet and a turn of the
 * phone, and are only ever in memory: no file and no saved state.
 */
class SheetDrafts : ViewModel() {
    var answering by mutableStateOf<StoredMessage?>(null)
    private val words = mutableMapOf<Chat, MutableState<TextFieldValue>>()

    fun of(chat: Chat) = words.getOrPut(chat) { mutableStateOf(TextFieldValue()) }
}
