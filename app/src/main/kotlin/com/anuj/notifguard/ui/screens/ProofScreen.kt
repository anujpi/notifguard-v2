package com.anuj.notifguard.ui.screens

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.service.AndroidProofBench
import com.anuj.notifguard.service.Check
import com.anuj.notifguard.service.Fix
import com.anuj.notifguard.service.ProofBench
import com.anuj.notifguard.service.ProofLine
import com.anuj.notifguard.service.ProofRecord
import com.anuj.notifguard.service.Question
import com.anuj.notifguard.service.Report
import com.anuj.notifguard.service.SelfTest
import com.anuj.notifguard.service.Verdict
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.GlyphIcon
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.RowText
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.dissolve
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The way in from Settings, which says how the last proof went. One line, as low as a target may be, so that
 * Settings stays two screens.
 */
@Composable
fun ProofRow(onClick: () -> Unit) {
    val line = ProofRecord(LocalContext.current).line()
    Row(
        Modifier.fillMaxWidth().pressable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = Side, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(line ?: "Prove it on this phone", null, Modifier.weight(1f))
        // As on a LinkRow: the arrow itself ends on the edge.
        GlyphIcon(Glyph.NEXT, Modifier.padding(start = 6.dp).offset(x = 5.6.dp), LocalBoard.current.sub, 20.dp)
    }
}

/** Real checks on this phone, run when he presses the button and never by themselves. */
@Composable
fun ProofScreen(graph: AppGraph, back: () -> Unit, bench: ProofBench? = null) {
    val context = LocalContext.current
    val phone = remember(bench) { bench ?: AndroidProofBench(context, graph) }
    val test = remember(phone) { SelfTest(phone) }
    val record = remember { ProofRecord(context) }
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf(Report()) }

    fun show(next: Report) {
        report = next
        if (!next.busy && next.checks.isNotEmpty()) record.save(next.summary)
    }
    fun go(work: suspend () -> Unit) {
        report = report.copy(ask = null, busy = true)
        scope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("NotifGuard", "The proof did not finish", e)
                report = report.copy(ask = null, busy = false)
            }
        }
    }
    // Leaving the page ends the run, and with it any lifted mute.
    DisposableEffect(phone) {
        onDispose {
            phone.restore()
            phone.clear()
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(back)
        val scroll = rememberScrollState()
        Column(Modifier.weight(1f).navigationBarsPadding().dissolve(bottom = { scroll.canScrollForward }).verticalScroll(scroll).padding(bottom = 24.dp)) {
            ScreenTitle("Prove it")
            Note("Real tries, a few seconds long. You will hear a sound or two.", Modifier.padding(horizontal = Side, vertical = 8.dp))
            PlateButton(
                if (report.busy) "Checking" else "Prove it on this phone",
                Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 8.dp),
                enabled = !report.busy,
            ) { go { test.run(::show) } }
            report.ask?.let { ask ->
                Asking(ask, phone) { yes ->
                    val asked = report
                    go { test.answer(asked, yes, ::show) }
                }
            }
            report.checks.forEach { Result(it) { fix -> context.open(graph, fix) } }
        }
    }
}

@Composable
private fun Asking(ask: Question, bench: ProofBench, answer: (Boolean) -> Unit) {
    val words = remember(ask) {
        when (ask) {
            Question.CONTROL -> "Did you hear it?"
            Question.MUTED -> "A second test was just sent. Did you hear that one?"
            Question.PING -> {
                val phone = bench.state()
                val felt = if (phone.ringer == AudioManager.RINGER_MODE_VIBRATE) "feel" else "hear"
                if (phone.bannersOn) "Did you see and $felt it?" else "Did you $felt it?"
            }
        }
    }
    Column(Modifier.padding(horizontal = Side, vertical = 12.dp)) {
        Text(words, style = MaterialTheme.typography.titleLarge, color = LocalBoard.current.ink)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PlateButton("Yes", tone = ButtonTone.FLAT) { answer(true) }
            PlateButton("No", tone = ButtonTone.FLAT) { answer(false) }
        }
    }
}

@Composable
private fun Result(check: Check, open: (Fix) -> Unit) {
    val word = when (check.verdict) {
        Verdict.PASS -> "Pass"
        Verdict.FAIL -> "Fail"
        Verdict.UNKNOWN -> "Couldn't tell"
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 10.dp)) {
        RowText("${check.what.title}: $word", check.detail, strong = check.verdict != Verdict.PASS)
        check.fix?.let { fix ->
            Spacer(Modifier.height(8.dp))
            PlateButton("Open settings", tone = ButtonTone.FLAT) { open(fix) }
        }
    }
}

private fun Context.open(graph: AppGraph, fix: Fix) {
    val access = graph.access
    val intent = when (fix) {
        Fix.ACCESS -> access.notificationAccessIntent()
        Fix.OVERLAY -> access.overlayIntent()
        Fix.NOTIFICATIONS -> access.notificationSettingsIntent(packageName)
        Fix.BATTERY -> access.batteryIntent()
        Fix.CONTACTS -> access.appInfoIntent()
        Fix.SOUND -> Intent(Settings.ACTION_SOUND_SETTINGS)
        // Not in the SDK's list, but every phone has it.
        Fix.DND -> Intent("android.settings.ZEN_MODE_SETTINGS")
        Fix.CHANNEL -> Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, ProofLine.CHANNEL)
    }
    runCatching { startActivity(intent) }
}
