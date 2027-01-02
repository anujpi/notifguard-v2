package com.anuj.notifguard

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.anuj.notifguard.core.TextCleaner
import com.anuj.notifguard.ui.GraphOwner
import com.anuj.notifguard.ui.screens.RemindSheet
import com.anuj.notifguard.ui.screens.remindSet
import com.anuj.notifguard.ui.theme.GuardTheme
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch

/** Text shared from another app, kept to be reminded of. Only the sheet that asks when stands over that app. */
class ShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Any app can send anything here. What can't be read is as good as nothing, and nobody else gets to read it either.
        val shared = intent.takeIf { it.action == Intent.ACTION_SEND }?.let { runCatching { it.getCharSequenceExtra(Intent.EXTRA_TEXT) }.getOrNull() }
        intent.replaceExtras(null as Bundle?)
        super.onCreate(savedInstanceState)
        val text = shared?.let { TextCleaner.clip(it, TextCleaner.TEXT) }?.trim()
        val graph = (application as? GraphOwner)?.graph
        if (text.isNullOrEmpty() || graph == null) return finish()
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        var asking by mutableStateOf(true)
        setContent {
            GuardTheme {
                RemindSheet(asking, text, onClose = ::finish) { at ->
                    if (!asking) return@RemindSheet
                    asking = false
                    lifecycleScope.launch(NonCancellable) {
                        graph.repository.awaitReady()
                        val kept = graph.repository.dues.note(text, at)
                        Toast.makeText(applicationContext, if (kept) remindSet(at) else "Nothing can be saved now", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
            }
        }
    }
}
