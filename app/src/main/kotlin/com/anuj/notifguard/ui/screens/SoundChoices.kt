package com.anuj.notifguard.ui.screens

import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.PingSound
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.service.SoundFiles
import com.anuj.notifguard.service.pingAudio
import com.anuj.notifguard.service.soundTone
import com.anuj.notifguard.ui.components.Chip
import com.anuj.notifguard.ui.components.Detail
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.components.Side
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val NO_PICKER = "This phone has no app for picking sounds."
private const val UNPLAYABLE = "That sound can't be played. Try another one."
private const val TOO_BIG = "That file is too big. Pick one under 5 MB."

/** The two places a sound of his own can come from. [problem] says why the last one didn't take. */
internal class SoundPicker(val fromPhone: (current: Contact) -> Unit, val fromFile: () -> Unit, val problem: String?)

/** [chosen] gets [draft] with the new sound, once it is known to play. */
@Composable
internal fun rememberSoundPicker(draft: () -> Contact, chosen: (Contact) -> Unit): SoundPicker {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }

    val phone = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        @Suppress("DEPRECATION")
        val uri = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI) ?: return@rememberLauncherForActivityResult
        scope.launch {
            val title = withContext(Dispatchers.IO) {
                if (playable(context, uri)) runCatching { RingtoneManager.getRingtone(context, uri)?.getTitle(context) }.getOrNull().orEmpty()
                else null
            }
            problem = if (title == null) UNPLAYABLE else null
            if (title != null) chosen(draft().chose(PingSound.PHONE, uri.toString(), title.ifBlank { null }))
        }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val files = SoundFiles(context)
            var said: String? = UNPLAYABLE
            var kept: String? = null
            var title: String? = null
            withContext(Dispatchers.IO) {
                runCatching {
                    title = displayName(context, uri)
                    val name = context.contentResolver.openInputStream(uri)?.use { files.keep(it) }
                    if (name == null) said = TOO_BIG
                    else if (playable(context, files.uri(name))) kept = name
                    else files.delete(name)
                }
            }
            problem = if (kept == null) said else null
            kept?.let { chosen(draft().chose(PingSound.FILE, it, title)) }
        }
    }

    return SoundPicker(
        fromPhone = { current ->
            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                .putExtra(
                    RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                    current.soundRef?.takeIf { current.sound == PingSound.PHONE }?.let(Uri::parse),
                )
            problem = if (runCatching { phone.launch(intent) }.isSuccess) null else NO_PICKER
        },
        fromFile = { problem = if (runCatching { file.launch(arrayOf("audio/*")) }.isSuccess) null else NO_PICKER },
        problem = problem,
    )
}

private fun playable(context: Context, uri: Uri): Boolean {
    return soundTone(context, uri, pingAudio)?.also { it.stop() } != null
}

private fun displayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
}.getOrNull()?.substringBeforeLast('.')?.ifBlank { null }

/**
 * Who else is heard with the same sound, in one line, or null. Private people are counted only where [namePrivate],
 * which is their own page behind the lock: anywhere else the line would give them away.
 */
internal fun soundClash(draft: Contact, contacts: List<Contact>, namePrivate: Boolean): String? {
    val sound = draft.heardSound
    // Whoever has the phone's own wasn't given a sound to be known by.
    if (sound == PingSound.NONE || sound == PingSound.DEFAULT) return null
    val names = contacts.filter {
        it.id != draft.id && (namePrivate || it.tier != Tier.PRIVATE) && it.heardSound == sound && when (sound) {
            PingSound.PHONE -> it.soundRef == draft.soundRef
            // Each of them has a copy of their own, so the file's name is what tells.
            PingSound.FILE -> it.soundTitle == draft.soundTitle
            else -> true
        }
    }.map { it.name }
    return when (names.size) {
        0 -> null
        1 -> "${names[0]} has this one too"
        2 -> "${names[0]} and ${names[1]} have this one too"
        else -> "${names[0]} and ${names.size - 1} more have this one too"
    }
}

/** What they will be heard with, as the closed line says it. */
internal fun soundSaid(c: Contact): String = when (c.heardSound) {
    PingSound.DEFAULT -> "Phone's sound"
    PingSound.SOFT -> "Soft sound"
    PingSound.PHONE, PingSound.FILE -> c.soundTitle ?: soundName(c.heardSound)
    else -> soundName(c.heardSound)
}

private fun soundName(s: PingSound) = when (s) {
    PingSound.DEFAULT -> "Phone"
    PingSound.SOFT -> "Soft"
    PingSound.BELL -> "Bell"
    PingSound.DROP -> "Drop"
    PingSound.KNOCK -> "Knock"
    PingSound.CHIME -> "Chime"
    PingSound.MARIMBA -> "Marimba"
    PingSound.RISE -> "Rise"
    PingSound.FALL -> "Fall"
    PingSound.PLUCK -> "Pluck"
    PingSound.BLIP -> "Blip"
    PingSound.PHONE -> "From your phone"
    PingSound.FILE -> "A sound file"
    PingSound.NONE -> "Silent"
}

/** The built-in sounds as chips that wrap, and under them the two ways to bring one, each on a line of its own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SoundChoices(draft: Contact, clash: String?, picker: SoundPicker, quiet: String?, onSelect: (PingSound) -> Unit) {
    val selected = draft.heardSound
    val own = listOf(PingSound.PHONE, PingSound.FILE)
    Column(Modifier.fillMaxWidth().padding(horizontal = Side)) {
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (PingSound.entries - own.toSet()).forEach { Chip(soundName(it), it == selected) { onSelect(it) } }
            }
            own.forEach { source ->
                Chip(soundName(source), source == selected, Modifier.fillMaxWidth()) {
                    if (source == PingSound.PHONE) picker.fromPhone(draft) else picker.fromFile()
                }
                if (source == selected) draft.soundTitle?.let { Detail(it) }
            }
        }
        val live = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
        picker.problem?.let { Note(it, live, color = LocalBoard.current.ink) }
        // He taps one and hears nothing: it says why.
        quiet?.takeIf { selected != PingSound.NONE }?.let { Note("You won't hear it now: $it.", live, color = LocalBoard.current.ink) }
        clash?.let { Note(it, live, color = LocalBoard.current.ink) }
        if (draft.tier == Tier.PRIVATE) {
            Note(if (selected == PingSound.NONE) "Only vibration, unless you pick a sound." else "Others near you hear it too.", live)
        }
    }
}
