package com.anuj.notifguard.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.service.REPO
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.GlyphIcon
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.RowText
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.theme.LocalBoard

/** The form's address. While it is empty the page has no button for it. */
private const val FORM = ""
private const val ISSUES = "https://github.com/$REPO/issues/new/choose"

/** One line high, so that Settings stays two screens. */
@Composable
internal fun ShortRow(title: String, value: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = Side),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, null, Modifier.weight(1f))
        if (value != null) Text(value, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium, color = LocalBoard.current.ink)
        GlyphIcon(Glyph.NEXT, Modifier.padding(start = 6.dp).offset(x = 5.6.dp), LocalBoard.current.sub, 20.dp)
    }
}

/** What to say about the phone. Only ever shown and copied, never sent. */
internal fun aboutPhone(context: Context): String {
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "unknown"
    return "Raku $version, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER.replaceFirstChar(Char::uppercase)} ${Build.MODEL}"
}

/** New versions, and ways to say something about the app, those in the browser. */
@Composable
fun FeedbackScreen(graph: AppGraph, back: () -> Unit, form: String = FORM) {
    val context = LocalContext.current
    val about = remember { aboutPhone(context) }
    var copied by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun open(address: String) {
        failed = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))) }.isFailure
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(back)
        Column(Modifier.weight(1f).navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            ScreenTitle("Updates and feedback")
            UpdateSection(graph.updates)
            Heading("Feedback", Modifier.padding(start = Side, end = Side, top = 32.dp, bottom = 4.dp))
            Column(Modifier.padding(horizontal = Side, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Note("Opens in your browser. Nothing is filled in for you.")
                if (form.isNotEmpty()) PlateButton("Send feedback", Modifier.fillMaxWidth()) { open(form) }
                PlateButton("Report on GitHub", Modifier.fillMaxWidth(), if (form.isEmpty()) ButtonTone.SOLID else ButtonTone.FLAT) { open(ISSUES) }
                Note("GitHub needs an account, and everyone can read what you post there.")
                if (failed) Note("There is no browser to open it in.", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = LocalBoard.current.ink)
            }
            Column(Modifier.padding(start = Side, end = Side, top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Note("If something doesn't work, add this line:")
                Note(about, color = LocalBoard.current.ink)
                PlateButton(if (copied) "Copied" else "Copy", tone = ButtonTone.FLAT) {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Raku", about))
                    copied = true
                }
            }
        }
    }
}
