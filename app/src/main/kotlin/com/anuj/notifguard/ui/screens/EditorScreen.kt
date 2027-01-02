package com.anuj.notifguard.ui.screens

import com.anuj.notifguard.ui.clock
import com.anuj.notifguard.ui.standing
import kotlinx.coroutines.flow.first
import com.anuj.notifguard.data.SeenSender
import com.anuj.notifguard.ui.components.labelled
import com.anuj.notifguard.ui.components.Unlearned
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.platform.LocalFocusManager
import android.Manifest
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.PI
import com.anuj.notifguard.ui.components.rememberGrip
import com.anuj.notifguard.ui.components.pluggable
import com.anuj.notifguard.ui.components.Grip
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.unit.DpOffset
import androidx.compose.foundation.layout.offset
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.anuj.notifguard.ui.components.SymbolMark
import com.anuj.notifguard.ui.components.symbolPath
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.BannerStyle
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.PingSound
import com.anuj.notifguard.service.SoundFiles
import kotlinx.coroutines.NonCancellable
import com.anuj.notifguard.core.PingVibration
import com.anuj.notifguard.core.PrivateReveal
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box as MessageBox
import com.anuj.notifguard.overlay.Banner
import com.anuj.notifguard.overlay.onAPlate
import com.anuj.notifguard.overlay.BannerPreview
import com.anuj.notifguard.overlay.suggestedSymbols
import com.anuj.notifguard.service.waveform
import com.anuj.notifguard.ui.LocalInstalledApps
import com.anuj.notifguard.ui.PrivatePreview
import com.anuj.notifguard.ui.VaultLock
import com.anuj.notifguard.ui.components.BarFade
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Chip
import com.anuj.notifguard.ui.components.Confirm
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.Face
import com.anuj.notifguard.ui.components.Field
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.GlyphIcon
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.IconTap
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.components.RingFollows
import com.anuj.notifguard.ui.components.NameText
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.RowText
import com.anuj.notifguard.ui.components.Segmented
import com.anuj.notifguard.ui.components.Sheet
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TextReach
import androidx.compose.ui.layout.Layout
import com.anuj.notifguard.ui.components.SocketMark
import com.anuj.notifguard.ui.components.TAIL
import com.anuj.notifguard.ui.components.TAIL_WIDTH
import com.anuj.notifguard.ui.components.ToggleRow
import com.anuj.notifguard.ui.components.dissolve
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.components.drawCordShadow
import com.anuj.notifguard.ui.components.drawPlug
import com.anuj.notifguard.ui.components.drawSocket
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.initial
import com.anuj.notifguard.ui.theme.CordColors
import com.anuj.notifguard.ui.theme.GreenBoard
import com.anuj.notifguard.ui.theme.VaultBoard
import com.anuj.notifguard.ui.clearOfSides
import com.anuj.notifguard.ui.flood
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.PlateShape
import com.anuj.notifguard.ui.theme.Rubber
import com.anuj.notifguard.ui.theme.SteelDark
import com.anuj.notifguard.ui.theme.YellowBoard
import com.anuj.notifguard.ui.theme.cord
import com.anuj.notifguard.ui.theme.label
import com.anuj.notifguard.ui.theme.moving
import java.text.BreakIterator
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private val contactSaver = Saver<Contact, String>(
    save = { Json.encodeToString(Contact.serializer(), it) },
    restore = { Json.decodeFromString(Contact.serializer(), it) },
)

/** The first whole emoji or letter of what was typed. */
fun firstGrapheme(text: String): String? {
    if (text.isBlank()) return null
    val trimmed = text.trim()
    val breaks = BreakIterator.getCharacterInstance().apply { setText(trimmed) }
    return trimmed.substring(0, breaks.next())
}

@Composable
fun EditorScreen(graph: AppGraph, vault: VaultLock, id: Long, preview: PrivatePreview, back: () -> Unit, from: String? = null, seen: Long? = null, deleted: () -> Unit) {
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val original = remember(id) {
        contacts.firstOrNull { it.id == id } ?: Contact(name = "", tier = if (from == NEW_PRIVATE) Tier.PRIVATE else Tier.PICKED, aura = nextAura(contacts))
    }
    var draft by rememberSaveable(id, stateSaver = contactSaver) { mutableStateOf(original) }
    // Comes with somebody linked, once.
    var linking by rememberSaveable { mutableStateOf(seen) }
    LaunchedEffect(Unit) {
        val sender = linking?.let { wanted -> graph.repository.seenSenders().first().firstOrNull { it.id == wanted } }
        linking = null
        if (sender != null) draft = draft.linked(listOf(sender))
    }
    // Out here, so that an answer still arrives when the lock has taken the page away.
    val sounds = rememberSoundPicker({ draft }) {
        draft = it
        graph.pings.preview(it)
    }
    val form: @Composable () -> Unit = {
        Form(graph, contacts, original, draft, { draft = it }, preview, back, from.takeUnless { it == NEW_PRIVATE }, deleted, sounds)
    }
    // A private person's page is the vault's dark room, from its first frame and locked or not. Choosing Private
    // floods it from the camera. This board covers the whole screen; only what stands on it keeps off the sides.
    val board = if (draft.tier == Tier.PRIVATE) VaultBoard else GreenBoard
    CompositionLocalProvider(LocalBoard provides board) {
        Box(Modifier.fillMaxSize().flood(board).clearOfSides()) {
            if (original.tier == Tier.PRIVATE && original.id != 0L) Gate(vault, back, form) else form()
        }
    }
}

/** One more ping for what stayed unread, and after how long. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PingsAgain(graph: AppGraph, draft: Contact, change: (Contact) -> Unit) {
    val after = draft.againAfter
    val onTime = rememberAccess(graph).onTime
    val context = LocalContext.current
    ToggleRow("Ping again if I miss it", if (after == null) "Once more, if it is still unread" else "Once, ${if (onTime) "" else "about "}$after minutes later", after != null) {
        change(draft.copy(againAfter = if (it) 10 else null))
    }
    if (after != null) FlowRow(Modifier.padding(horizontal = Side).padding(top = 8.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(5, 10, 30).forEach { m ->
            Chip("$m min", m == after, Modifier.semantics { contentDescription = "After $m minutes" }) { change(draft.copy(againAfter = m)) }
        }
    }
    if (after != null && !onTime) Column(Modifier.padding(start = Side - TextReach, end = Side, bottom = 12.dp)) {
        Note("Can be a few minutes late while the phone sleeps.", Modifier.padding(start = TextReach))
        PlateButton("Make it on time", tone = ButtonTone.TEXT) { runCatching { context.startActivity(graph.access.alarmsIntent()) } }
    }
}

/** Off every night, and between which hours. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Nights(draft: Contact, change: (Contact) -> Unit) {
    val from = draft.nightFrom
    ToggleRow("Off at night", if (from == null) "Silent while you sleep, back by themselves" else "${hour(from)} to ${hour(draft.nightTo)}", from != null) {
        change(draft.copy(nightFrom = if (it) 23 else null))
    }
    if (from != null) Column(Modifier.padding(horizontal = Side).padding(bottom = 12.dp)) {
        for ((label, hours, chosen) in listOf(Triple("From", listOf(21, 22, 23, 0), from), Triple("To", listOf(5, 6, 7, 8), draft.nightTo))) {
            Note(label, Modifier.padding(top = 8.dp, bottom = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                hours.forEach { h ->
                    Chip(hour(h), h == chosen, Modifier.semantics { contentDescription = "$label ${hour(h)}" }) { change(if (label == "From") draft.copy(nightFrom = h) else draft.copy(nightTo = h)) }
                }
            }
        }
    }
}

private fun hour(h: Int) = "${(h + 11) % 12 + 1} ${if (h < 12) "am" else "pm"}"

/** A group makes this a group; one is only offered where that leaves nothing behind. */
internal fun Contact.linked(senders: List<SeenSender>) = copy(
    kind = if (senders.any { it.isGroup }) ContactKind.GROUP else kind,
    handles = (handles + senders.flatMap { it.handles }).distinct(),
    name = name.ifBlank { senders.firstOrNull()?.displayName.orEmpty() },
)

/** The colour fewest people have, the first of them in [Aura]'s order. */
internal fun nextAura(contacts: List<Contact>): Aura = Aura.entries.minBy { aura -> contacts.count { it.aura == aura } }

private enum class Panel { NONE, LINK, MANUAL, DISCARD, DELETE, MOVE }

/** The closed lines. One is open at a time. */
private enum class Line { NONE, SCREEN, WRITE, LOOK }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Form(
    graph: AppGraph,
    contacts: List<Contact>,
    original: Contact,
    draft: Contact,
    change: (Contact) -> Unit,
    preview: PrivatePreview,
    back: () -> Unit,
    from: String?,
    deleted: () -> Unit,
    sounds: SoundPicker,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var panel by remember { mutableStateOf(Panel.NONE) }
    // Asked for from one app: its chats at once, the first time only.
    var asked by rememberSaveable { mutableStateOf(from != null) }
    LaunchedEffect(Unit) {
        if (asked) panel = Panel.LINK
        asked = false
    }
    var open by rememberSaveable { mutableStateOf(Line.NONE) }
    var saving by remember { mutableStateOf(false) }
    // Saved, with only the originals left to read. Kept through a turn of the phone, or Save would offer itself again.
    var originals by rememberSaveable { mutableStateOf(false) }
    val locked by graph.repository.locked.collectAsStateWithLifecycle()
    val private = draft.tier == Tier.PRIVATE
    val dirty = draft != original
    val problem = when {
        draft.name.isBlank() && draft.handles.isEmpty() -> "Link a recent chat, or add a name and a chat"
        draft.name.isBlank() -> "Add a name"
        draft.handles.isEmpty() -> "Link a chat"
        else -> null
    }
    // Nothing to do down there until he changes something, or while something is missing.
    val bar = dirty || problem != null || locked
    // A copied file that no one saved has no more use once the page is left.
    val files = remember { SoundFiles(context) }
    val tidy = { scope.launch(NonCancellable) { files.tidy(graph.repository) } }
    val discard = {
        tidy()
        back()
    }
    val leave = { if (dirty && !saving) panel = Panel.DISCARD else discard() }
    BackHandler(dirty && !saving && panel == Panel.NONE) { panel = Panel.DISCARD }
    val write: () -> Unit = {
        saving = true
        // The first one to be hidden is when the other apps' own popups start to matter.
        val first = private && contacts.none { it.tier == Tier.PRIVATE }
        scope.launch {
            if (graph.repository.saveContact(draft.copy(name = draft.name.trim())) == 0L) {
                saving = false
                return@launch
            }
            tidy()
            if (first) originals = true
            else back()
        }
    }
    val save: () -> Unit = {
        if (!saving) {
            saving = true
            // Out of the vault is into the open, so he is told first.
            val released = original.id != 0L && original.tier == Tier.PRIVATE && !private
            scope.launch {
                if (released && graph.repository.messages(MessageBox.VAULT).first().any { it.contactId == original.id }) {
                    saving = false
                    panel = Panel.MOVE
                } else {
                    write()
                }
            }
        }
    }

    val board = LocalBoard.current
    val scroll = rememberScrollState()
    // No ground of its own: the one behind floods.
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Box(Modifier.weight(1f)) {
                // Without the bar the page itself has to stop above the navigation bar.
                val clear = if (bar) Modifier else Modifier.navigationBarsPadding()
                Column(Modifier.fillMaxSize().then(clear).dissolve(bottom = { scroll.canScrollForward }).verticalScroll(scroll)) {
                    // A new person has nothing to switch off yet, as with the switch at the bottom.
                    val current = standing(listOf(draft)).single()
                    val turn = { on: Boolean -> change(draft.turned(on, System.currentTimeMillis())) }
                    Header(
                        current,
                        onPlug = if (original.id == 0L) null else turn,
                    ) { change(draft.copy(name = it)) }

                    Column(Modifier.padding(horizontal = Side)) {
                        Segmented(
                            listOf(Who.PERSON to "Person", Who.GROUP to "Group", Who.PRIVATE to "Private"),
                            when {
                                private -> Who.PRIVATE
                                draft.kind == ContactKind.GROUP -> Who.GROUP
                                else -> Who.PERSON
                            },
                            {
                                change(
                                    when (it) {
                                        Who.PERSON -> draft.copy(tier = Tier.PICKED, kind = ContactKind.PERSON, privateSound = false)
                                        Who.GROUP -> draft.copy(tier = Tier.PICKED, kind = ContactKind.GROUP, privateSound = false)
                                        // Newly private is silent; only somebody saved as private keeps what he chose.
                                        Who.PRIVATE -> draft.copy(
                                            tier = Tier.PRIVATE,
                                            kind = ContactKind.PERSON,
                                            privateSound = original.tier == Tier.PRIVATE && original.privateSound,
                                        ).switched(true)
                                    },
                                )
                            },
                        )
                        KindNote(
                            listOf(
                                "Their notifications are taken off your screen and kept behind your lock.",
                                "The group can reach you, and is announced by its name.",
                                "They can reach you. Everyone else stays silent.",
                                "They can't reach you while switched off.",
                            ),
                            when {
                                private -> 0
                                !current.enabled -> 3
                                draft.kind == ContactKind.GROUP -> 1
                                else -> 2
                            },
                        )
                    }

                    val who = draft.name.trim().takeIf { it.isNotEmpty() && it.length <= 24 }
                    Section(if (who == null) "Chats that reach you" else "Chats that reach you as $who")
                    draft.handles.forEach { handle ->
                        HandleRow(handle) { change(draft.copy(handles = draft.handles - handle)) }
                    }
                    val link: @Composable (Modifier, ButtonTone) -> Unit = { place, tone ->
                        PlateThenWords(
                            place.padding(top = 12.dp),
                            plate = { PlateButton("Link a recent chat", tone = tone) { panel = Panel.LINK } },
                            words = { PlateButton("Type it in", tone = ButtonTone.TEXT) { panel = Panel.MANUAL } },
                        )
                    }
                    // Someone new hasn't done anything yet, so there is nothing to warn him about.
                    val untouched = original.id == 0L && draft == original
                    if (draft.handles.isEmpty() && !untouched) Unlinked { link(Modifier, ButtonTone.SOLID) }
                    else link(Modifier.padding(horizontal = Side), if (untouched) ButtonTone.SOLID else ButtonTone.FLAT)

                    Spacer(Modifier.height(20.dp))
                    val toggle = { line: Line -> open = if (open == line) Line.NONE else line }
                    Fold("On your screen", open == Line.SCREEN, scroll, { toggle(Line.SCREEN) }, if (private) styleName(draft.privateStyle) else styleName(draft.bannerStyle)) {
                        Column(Modifier.padding(horizontal = Side)) {
                            val frame = Modifier.padding(vertical = 12.dp).border(2.dp, board.line, PlateShape).padding(2.dp)
                            if (private) {
                                PrivateStyle.entries.chunked(3).forEachIndexed { i, row ->
                                    Segmented(
                                        row.map { it to styleName(it) },
                                        draft.privateStyle,
                                        { change(draft.copy(privateStyle = it)) },
                                        Modifier.padding(top = if (i == 0) 0.dp else 8.dp),
                                    )
                                }
                                preview(draft.privateStyle, draft.aura, draft.symbol, frame)
                            } else {
                                Segmented(
                                    BannerStyle.entries.map { it to styleName(it) },
                                    draft.bannerStyle,
                                    { change(draft.copy(bannerStyle = it)) },
                                )
                                // A banner is always green.
                                CompositionLocalProvider(LocalBoard provides GreenBoard) { BannerPreview(sample(draft), frame) }
                                Note("More messages within a few minutes get a short version.", Modifier.padding(bottom = 12.dp))
                            }
                            PlateButton("Play it at the top", Modifier.fillMaxWidth(), ButtonTone.FLAT) {
                                if (graph.banners.canDraw) {
                                    // One that doesn't play together with the words is shown by itself: he asked to see it.
                                    val reveal = graph.repository.settings.value.privateReveal
                                        .let { if (it == PrivateReveal.SHOW_MESSAGE && draft.privateStyle.onAPlate == null) PrivateReveal.TAP_TO_PEEK else it }
                                    graph.banners.show(if (private) Banner.Private(draft, SAMPLE, 1, reveal, sample = true) {} else sample(draft))
                                } else {
                                    runCatching { context.startActivity(graph.access.overlayIntent()) }
                                }
                            }
                        }
                    }
                    Fold("When they write", open == Line.WRITE, scroll, { toggle(Line.WRITE) }, whenTheyWrite(draft)) {
                        Label("Sound")
                        // Private people are named only behind the lock.
                        val behindLock = private && original.tier == Tier.PRIVATE && original.id != 0L
                        SoundChoices(draft, soundClash(draft, contacts, behindLock), sounds, graph.pings.quiet) {
                            val next = draft.chose(it)
                            change(next)
                            graph.pings.preview(next)
                        }
                        Spacer(Modifier.height(20.dp))
                        Label("Vibration")
                        Vibrations(draft.vibration, draft.aura.cord) {
                            val next = draft.copy(vibration = it)
                            change(next)
                            graph.pings.preview(next)
                        }
                    }
                    Fold("Cord and symbol", open == Line.LOOK, scroll, { toggle(Line.LOOK) }, trailing = { Look(draft) }) {
                        Label("Cord colour")
                        CordPicker(draft.aura) { change(draft.copy(aura = it)) }
                        Spacer(Modifier.height(20.dp))
                        Label("Symbol")
                        Note(
                            if (private) "Optional. The Draw animation traces its shape."
                            else "Shown in their circle instead of the first letter.",
                            Modifier.padding(horizontal = Side).padding(bottom = 12.dp),
                        )
                        SymbolPicker(draft) { change(draft.copy(symbol = it)) }
                    }

                    Spacer(Modifier.height(20.dp))
                    if (private) {
                        ToggleRow("Also hide groups where they spoke last", null, draft.includeGroups) { change(draft.copy(includeGroups = it)) }
                    } else if (draft.kind == ContactKind.PERSON) {
                        ToggleRow("Ping me when they write in groups too", null, draft.includeGroups) { change(draft.copy(includeGroups = it)) }
                        ToggleRow("Ring if they call twice", "Even on silent, for 2 calls within 10 minutes", draft.ringTwice) { change(draft.copy(ringTwice = it)) }
                    }
                    if (!private) {
                        PingsAgain(graph, draft, change)
                        Nights(draft, change)
                    }
                    if (original.id != 0L) {
                        ToggleRow(
                            if (private) "Keep them hidden" else "Can reach you",
                            if (private) "Switch off and their notifications show like anyone else's" else current.backAt?.let { "Off until ${clock(it)}" } ?: "Switch off to silence them for a while",
                            if (private) draft.enabled else current.enabled,
                            onChange = turn,
                        )
                        PlateButton("Delete", Modifier.padding(horizontal = Side).padding(top = 20.dp), ButtonTone.DANGER, glyph = Glyph.TRASH) { panel = Panel.DELETE }
                    }
                    Spacer(Modifier.height(32.dp))
                }
                BackBar(scroll, leave)
            }
            AnimatedVisibility(bar, enter = expandVertically(moving(tween(200))), exit = shrinkVertically(moving(tween(160)))) {
                Column(
                    Modifier.fillMaxWidth().background(board.low).navigationBarsPadding().padding(horizontal = Side, vertical = 12.dp),
                ) {
                    if (locked) Note("Raku can't read what it saved, so this can't be saved yet.", Modifier.padding(bottom = 10.dp), color = board.ink)
                    else if (problem != null) Note("To save, ${problem.replaceFirstChar(Char::lowercase)}", Modifier.padding(bottom = 10.dp), color = board.ink)
                    PlateButton(
                        "Save",
                        Modifier.fillMaxWidth().semantics {
                            contentDescription = "Save"
                            if (problem != null) stateDescription = problem
                        },
                        enabled = problem == null && dirty && !locked,
                        onClick = save,
                    )
                }
            }
        }

        LinkSheet(graph, panel == Panel.LINK, draft, contacts, { panel = Panel.NONE }, { panel = Panel.MANUAL }, from) { senders ->
            change(draft.linked(senders))
            panel = Panel.NONE
        }
        ManualSheet(graph, panel == Panel.MANUAL, { panel = Panel.NONE }) {
            val named = it.value.takeIf { _ -> it.type == HandleType.NAME }.orEmpty()
            change(draft.copy(handles = (draft.handles + it).distinct(), name = draft.name.ifBlank { named }))
            panel = Panel.NONE
        }
        Confirm(panel == Panel.DISCARD, "Discard changes?", "What you changed here hasn't been saved.", "Discard", {
            panel = Panel.NONE
            discard()
        }) { panel = Panel.NONE }
        Confirm(panel == Panel.MOVE, "Move their messages?", "Their saved messages move to the Inbox", "Move", {
            panel = Panel.NONE
            write()
        }) { panel = Panel.NONE }
        Confirm(
            panel == Panel.DELETE,
            "Delete ${original.name}?",
            if (original.tier == Tier.PRIVATE) "Their saved messages are erased, and they show like anyone else again." else "They will be silenced like everyone else.",
            "Delete",
            {
                panel = Panel.NONE
                saving = true
                scope.launch {
                    graph.repository.deleteContact(original.id)
                    tidy()
                    deleted()
                }
            },
        ) { panel = Panel.NONE }
        OriginalsSheet(graph, originals) {
            originals = false
            saving = true
            back()
        }
    }
}

private enum class Who { PERSON, GROUP, PRIVATE }

/** One of [lines], in the room the longest of them needs, so that nothing below moves when it changes. */
@Composable
private fun KindNote(lines: List<String>, shown: Int) {
    Box(Modifier.padding(top = 8.dp)) {
        lines.forEachIndexed { i, line ->
            if (i != shown) Note(line, Modifier.alpha(0f).clearAndSetSemantics {})
        }
        Note(lines[shown], Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

@Composable
private fun Section(title: String) = Heading(title, Modifier.padding(horizontal = Side).padding(top = 32.dp, bottom = 8.dp))

/**
 * A line that shows what is set and opens in place. Opening one shuts the others, which can move this one off
 * the top, so the page then scrolls to show as much of it as fits, from its title down.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Fold(
    title: String,
    open: Boolean,
    scroll: ScrollState,
    onToggle: () -> Unit,
    detail: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val board = LocalBoard.current
    val density = LocalDensity.current
    val bar = with(density) { (WindowInsets.statusBars.getTop(this) + (BarHeight + BarFade).roundToPx()).toFloat() }
    val requester = remember { BringIntoViewRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(open, asked) {
        if (!open || !asked) return@LaunchedEffect
        withFrameNanos {}
        val height = minOf(size.height.toFloat(), scroll.viewportSize - bar)
        requester.bringIntoView(Rect(0f, -bar, size.width.toFloat(), height))
        asked = false
    }
    Column(Modifier.bringIntoViewRequester(requester).onSizeChanged { size = it }) {
        Row(
            Modifier.fillMaxWidth()
                .pressable {
                    asked = !open
                    onToggle()
                }
                .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
                .heightIn(min = 60.dp)
                .padding(horizontal = Side, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RowText(title, detail, Modifier.weight(1f))
            trailing?.invoke()
            GlyphIcon(Glyph.NEXT, Modifier.padding(start = 8.dp).rotate(if (open) -90f else 90f), board.sub, 20.dp)
        }
        if (open) Column(Modifier.padding(top = 4.dp, bottom = 20.dp), content = content)
    }
}

/** Their colour and symbol, as their plug shows them. */
@Composable
private fun Look(contact: Contact) {
    val spoken = listOfNotNull(contact.aura.label, contact.symbol).joinToString()
    Box(Modifier.padding(vertical = 2.dp).clearAndSetSemantics { contentDescription = spoken }) { Face(contact, 32.dp) }
}

private fun whenTheyWrite(c: Contact): String {
    val buzz = when (c.vibration) {
        PingVibration.TICK -> "one tick"
        PingVibration.DOUBLE -> "double buzz"
        PingVibration.HEARTBEAT -> "two beats"
        PingVibration.LONG -> "long buzz"
        PingVibration.NONE -> "no vibration"
    }
    // A silent private person is the usual kind, so only the buzz is worth saying.
    if (c.tier == Tier.PRIVATE && c.heardSound == PingSound.NONE) return buzz.replaceFirstChar(Char::uppercase)
    return "${soundSaid(c)}, $buzz"
}

private fun styleName(s: PrivateStyle) = when (s) {
    PrivateStyle.AFTERGLOW -> "Plug in"
    PrivateStyle.HEARTBEAT -> "Wind"
    PrivateStyle.STARDUST -> "Draw"
    PrivateStyle.MARBLE -> "Marble"
    PrivateStyle.CAT -> "Cat"
    PrivateStyle.SLOTH -> "Sloth"
}

private fun styleName(s: BannerStyle) = when (s) {
    BannerStyle.MARBLE -> "Marble"
    BannerStyle.CAT -> "Cat"
    BannerStyle.SLOTH -> "Sloth"
}

private const val SAMPLE = "This is how a message will arrive."

/** What their banner will look like, whoever they turn out to be. */
private fun sample(draft: Contact): Banner {
    val group = draft.kind == ContactKind.GROUP
    val name = draft.name.trim().ifEmpty { if (group) "Group" else "Name" }
    val contact = draft.copy(name = name)
    return if (group) Banner.Group(contact, name, "Someone", "WhatsApp", SAMPLE, {}, sample = true)
    else Banner.Person(contact, "WhatsApp", SAMPLE, {}, sample = true)
}

@Composable
private fun Label(text: String) =
    Text(text, Modifier.padding(horizontal = Side).padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium, color = LocalBoard.current.ink)

private val BarHeight = 68.dp

/** Back stays put, and the page dissolves under it. */
@Composable
private fun BackBar(scroll: ScrollState, onBack: () -> Unit) {
    val ground = LocalBoard.current.ground
    RingFollows { scroll.value.toFloat() }
    Row(
        Modifier
            .fillMaxWidth()
            .drawWithCache {
                val fade = BarFade.toPx()
                val cover = Brush.verticalGradient(listOf(ground, ground.copy(alpha = 0f)), size.height, size.height + fade)
                onDrawBehind {
                    val alpha = (scroll.value / 32.dp.toPx()).coerceIn(0f, 1f)
                    if (alpha > 0f) {
                        drawRect(ground, alpha = alpha)
                        drawRect(cover, Offset(0f, size.height), Size(size.width, fade), alpha = alpha)
                    }
                }
            }
            .statusBarsPadding()
            .padding(start = 6.dp, top = 8.dp)
            .heightIn(min = 56.dp)
            .padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { IconTap(Glyph.BACK, "Back", onClick = onBack) }
}

private const val PLUG_UNIT = 1.2f
private val SocketFromRight = 128.dp
private val SocketRadius = 28.dp

/** Where the plug hangs when it is out. Over a long name it hangs higher, clear of the words. */
private val HangsBeside = DpOffset(36.dp, 30.dp)
private val HangsAbove = DpOffset(36.dp, 8.dp)

/**
 * Who this is: the name, and their cord from the camera to a plug beside it. A name too long to sit
 * beside the plug gets the full width underneath it instead. Pulling the plug switches them off.
 *
 * @param onPlug null where there is nothing to switch, and the plug stays put
 */
@Composable
private fun Header(contact: Contact, onPlug: ((Boolean) -> Unit)?, onName: (String) -> Unit) {
    val type = MaterialTheme.typography
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + BarHeight
    val grip = rememberGrip()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val shown = contact.name
        val beside = maxWidth - SocketFromRight - SocketRadius - 12.dp - Side
        val besideStyle = remember(shown, beside, density) {
            val room = with(density) { (beside - NameInset * 2).roundToPx() }
            type.displayMedium.takeIf { measurer.measure(shown, it, softWrap = false, maxLines = 1).size.width <= room }
        }
        val full = maxWidth - Side * 2
        val style = besideStyle ?: remember(shown, full, density) {
            val room = with(density) { (full - NameInset * 2).roundToPx() }
            val lines = measurer.measure(shown, type.displayMedium, constraints = Constraints(maxWidth = room)).lineCount
            if (lines <= 2) type.displayMedium else type.headlineLarge
        }
        val stacked = besideStyle == null
        val socketY = top + if (stacked) 44.dp else 48.dp
        val hangs = if (stacked) HangsAbove else HangsBeside
        Column(Modifier.padding(top = top)) {
            Spacer(Modifier.height(if (stacked) 88.dp else 0.dp))
            Box(
                Modifier
                    .heightIn(min = if (stacked) 0.dp else 96.dp)
                    .padding(start = Side, end = if (stacked) Side else SocketFromRight + SocketRadius + 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) { NameField(contact.name, style, onName) }
            // Always takes its room, so nothing below moves when the plug comes out.
            Note(
                "Switched off",
                Modifier
                    .offset(y = if (stacked) 0.dp else (-12).dp)
                    .padding(start = Side, top = 4.dp)
                    .then(if (contact.enabled) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier.semantics { liveRegion = LiveRegionMode.Polite }),
                color = LocalBoard.current.ink,
            )
        }
        // Over the name, so a plug pulled that way passes in front of it.
        HeaderCord(contact.aura, contact.enabled, socketY, hangs, grip, Modifier.matchParentSize())
        if (onPlug != null) {
            val on = contact.enabled
            // The socket and the plug, wherever it rests, and no more: the rest of the page still types and scrolls.
            val right = if (on) 68.dp else 84.dp
            val below = if (on) 32.dp else maxOf(32.dp, hangs.y + 18.dp)
            val who = contact.name.trim()
            Box(
                Modifier
                    .offset(x = maxWidth - SocketFromRight - 32.dp, y = socketY - 32.dp)
                    .size(32.dp + right, 32.dp + below)
                    .pluggable(grip, HEADER_PLUG, on, loose = hangs, hold = 24.dp, anyWay = true, onPlug = onPlug)
                    .semantics {
                        contentDescription = if (who.isEmpty()) "Plug" else "$who's plug"
                        stateDescription = if (on) "Plugged in" else "Switched off"
                        customActions = listOf(CustomAccessibilityAction(if (on) "Unplug, switch off" else "Plug in, switch on") { onPlug(!on); true })
                    },
            )
        }
    }
}

private const val HEADER_PLUG = 0L

@Composable
private fun HeaderCord(aura: Aura, plugged: Boolean, socketY: Dp, hangs: DpOffset, grip: Grip, modifier: Modifier) {
    val camera = LocalCamera.current
    val rim = LocalBoard.current.line
    val reduced = LocalReducedMotion.current
    val colors = aura.cord
    // A new colour is a new cord, so it gets pushed into the socket.
    val push = remember { Animatable(0f) }
    var last by remember { mutableStateOf(aura) }
    LaunchedEffect(aura) {
        if (aura != last) {
            last = aura
            if (!reduced) {
                push.snapTo(1f)
                push.animateTo(0f, spring(0.5f, 500f))
            }
        }
    }
    // 0 in the socket, 1 hanging. The switch further down swings it; a hand has already put it there.
    val away = remember { Animatable(if (plugged) 0f else 1f) }
    // Asked while composing: the grip may have let go by the time the effect runs.
    val inHand = grip.id != null
    LaunchedEffect(plugged) {
        val to = if (plugged) 0f else 1f
        if (reduced || inHand) away.snapTo(to) else away.animateTo(to, spring(0.5f, 420f))
    }
    Spacer(
        modifier.drawWithCache {
            val dp = 1.dp.toPx()
            val unit = PLUG_UNIT * dp
            val path = Path()
            val stroke = CordStroke(TAIL_WIDTH * unit, StrokeCap.Butt)
            val shadow = CordStroke(TAIL_WIDTH * unit)
            val edge = size.width - 8 * dp - stroke.width / 2
            val cx = camera.x.toPx()
            val cy = camera.y.toPx()
            val y = socketY.toPx()
            val socket = Offset(size.width - SocketFromRight.toPx(), y)
            val loose = Offset(hangs.x.toPx(), hangs.y.toPx())
            val hanging = loose.getDistance()
            // As far as the cord can go without a sharp bend or leaving the header.
            val left = 48 * dp - socket.x
            val rightmost = 38 * dp
            val up = -18 * dp
            val down = maxOf(loose.y, minOf(96 * dp, size.height - y - 30 * dp))
            onDrawBehind {
                val from = if (grip.id != null) grip.at else loose * away.value + Offset(if (plugged) push.value * 26 * dp else 0f, 0f)
                val ox = from.x.coerceIn(left, rightmost)
                val oy = from.y.coerceIn(up, down)
                val out = (Offset(ox, oy).getDistance() / hanging).coerceAtMost(1f)
                // Pulled a long way over, the plug levels out and the slack sags under it.
                val far = (-ox / (120 * dp)).coerceIn(0f, 1f)
                val tilt = out * (1 - far)
                val degrees = LOOSE_DEGREES * tilt
                val a = degrees / 180f * PI.toFloat()
                val seat = Offset(socket.x + ox, y + oy)
                val tx = seat.x + cos(a) * (TAIL - 3) * unit
                val ty = seat.y + sin(a) * (TAIL - 3) * unit
                drawSocket(socket, SocketRadius.toPx(), rim)
                path.rewind()
                path.moveTo(cx, cy)
                // Across to the right edge, down it, and round into the back of the plug.
                val turn = minOf(y - 56 * dp, ty - 48 * dp)
                val drop = turn - cy
                path.cubicTo(cx + 2 * dp, cy + drop * 0.8f, edge, cy + drop * 0.16f, edge, turn)
                // Hanging low, it follows the edge further before it leaves.
                val leave = maxOf(turn, ty - 96 * dp)
                path.lineTo(edge, leave)
                val sags = minOf(ty + 36 * dp, size.height - 8 * dp)
                val first = leave + (ty - leave) * 0.6f
                val reach = (edge - tx) * 0.5f + 14 * dp * tilt
                path.cubicTo(edge, first + (sags - first) * far, tx + cos(a) * reach, ty + sin(a) * reach, tx, ty)
                drawCordShadow(path, shadow)
                drawCord(path, colors, stroke, lift = 0f)
                drawPlug(seat, colors, unit, degrees, seated = Offset(ox, oy).getDistance() < 8 * dp)
            }
        },
    )
}

private const val LOOSE_DEGREES = -38f

private const val NAME_HINT = "Type a name"
private val NameInset = 12.dp

@Composable
private fun NameField(name: String, style: TextStyle, onChange: (String) -> Unit) {
    val board = LocalBoard.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    // A long name is cut to two lines with dots until he goes to type in it.
    val resting = !focused && name.isNotEmpty()
    val focus = LocalFocusManager.current
    Unlearned { BasicTextField(
        name,
        // One line of words that may wrap: Enter is Done, and a pasted line break is a space.
        { typed -> if (typed.filterNot(::breaksLine) != name) onChange(typed.replace(LineBreaks, " ")) else if (typed != name) focus.clearFocus() },
        Modifier.fillMaxWidth().labelled("Name", name),
        textStyle = style.copy(color = board.ink),
        cursorBrush = SolidColor(board.ink),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions { focus.clearFocus() },
        interactionSource = source,
        maxLines = if (resting) 2 else Int.MAX_VALUE,
        decorationBox = { inner ->
            // Empty or being typed in it is a box like any other field, so the hint can't pass for a title.
            // A name at rest is the page's title, with a line under it.
            val line = Modifier.drawBehind { drawRect(board.line, Offset(0f, size.height), Size(size.width, 2.dp.toPx())) }
            val box = Modifier.background(board.low, PlateShape).border(2.dp, if (focused) board.ink else board.line, PlateShape)
                .heightIn(min = 56.dp).padding(horizontal = NameInset, vertical = 8.dp)
            Box(Modifier.fillMaxWidth().then(if (resting) Modifier else box), contentAlignment = Alignment.CenterStart) {
                if (name.isEmpty()) Text(NAME_HINT, style = MaterialTheme.typography.bodyLarge, color = board.sub)
                Box(Modifier.alpha(if (resting) 0f else 1f)) { inner() }
                if (resting) NameText(name, line.clearAndSetSemantics {}, style)
            }
        },
    ) }
}

private val LineBreaks = Regex("[\\r\\n]+")

private fun breaksLine(c: Char) = c == '\n' || c == '\r'

private fun appName(packageName: String?) = packageName?.let(AppNames::label) ?: "Any app"

@Composable
private fun HandleRow(handle: Handle, onRemove: () -> Unit) {
    val app = appName(handle.packageName)
    val where = handle.packageName?.let { " in $app" }.orEmpty()
    val (main, detail) = when (handle.type) {
        HandleType.NAME -> handle.value to if (where.isEmpty()) "Name in any app" else "Name$where"
        HandleType.PHONE -> handle.value to "Number$where"
        HandleType.USERNAME -> "@${handle.value.removePrefix("@")}" to "Username$where"
        HandleType.SHORTCUT_ID -> "Chat link" to "Chat$where, keeps working if they rename it"
        HandleType.PERSON_KEY, HandleType.CONTACT_URI -> "Contact link" to "Contact$where, keeps working if they rename it"
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = Side, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(main, detail, Modifier.weight(1f))
        IconTap(Glyph.CLOSE, "Remove $main on $app", tint = LocalBoard.current.sub, onClick = onRemove)
    }
}

/** With nothing linked the guard cannot tell it is them, which is what yellow is for. */
@Composable
private fun Unlinked(actions: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBoard provides YellowBoard) {
        Column(Modifier.padding(horizontal = Side).fillMaxWidth().background(YellowBoard.ground, PlateShape).padding(16.dp)) {
            Row(
                Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SocketMark(44.dp)
                Text(
                    "The guard can't tell it's them yet",
                    Modifier.padding(start = 16.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = YellowBoard.ink,
                )
            }
            actions()
        }
    }
}

/** Eight cords hung from a rail. The one in use hangs lower. */
@Composable
private fun CordPicker(selected: Aura, onSelect: (Aura) -> Unit) {
    val large = LocalDensity.current.fontScale > 1.3f
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val perRow = if (large || maxWidth < 48.dp * 8) 4 else 8
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Aura.entries.chunked(perRow).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { aura -> HangingCord(aura, aura == selected, Modifier.weight(1f)) { onSelect(aura) } }
                }
            }
        }
    }
}

@Composable
private fun HangingCord(aura: Aura, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = aura.cord
    val drop = animateFloatAsState(if (on) 1f else 0f, moving(spring(0.55f, 500f)), label = "drop")
    Spacer(
        modifier
            .height(112.dp)
            .selectable(on, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = aura.label }
            .drawWithCache {
                val dp = 1.dp.toPx()
                val unit = 0.85f * dp
                val stroke = CordStroke(TAIL_WIDTH * unit, StrokeCap.Butt)
                val path = Path()
                onDrawBehind {
                    val x = size.width / 2
                    val y = (62 + 26 * drop.value) * dp
                    path.rewind()
                    path.moveTo(x, 6 * dp)
                    path.lineTo(x, y - (TAIL - 3) * unit)
                    drawCord(path, colors, stroke, lift = 0f)
                    drawPlug(Offset(x, y), colors, unit, degrees = -90f)
                    drawRect(Rubber, size = Size(size.width + 1, 10 * dp))
                    drawRect(SteelDark, Offset(0f, 10 * dp), Size(size.width + 1, 2 * dp))
                }
            },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SymbolPicker(contact: Contact, onSelect: (String?) -> Unit) {
    val board = LocalBoard.current
    val selected = contact.symbol
    var own by rememberSaveable { mutableStateOf(selected?.takeIf { it !in suggestedSymbols }.orEmpty()) }
    val letter = contact.initial.ifEmpty { "Aa" }
    val choices = listOf<String?>(null) + suggestedSymbols
    Column(Modifier.fillMaxWidth().padding(horizontal = Side).selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Even columns from edge to edge.
        choices.chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { s ->
                    val on = s == selected
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(if (on) Color.Transparent else board.low)
                            .selectable(on, role = Role.RadioButton) { onSelect(s) }
                            .semantics { contentDescription = s ?: "First letter of their name" },
                        contentAlignment = Alignment.Center,
                    ) {
                        // The chosen one is shown as it will be seen: on their plug.
                        if (on) Face(contact.aura.cord, s ?: letter, 48.dp)
                        else symbolPath(s)?.let { SymbolMark(it, 27.dp, board.ink) } ?: Text(s ?: letter, style = MaterialTheme.typography.titleLarge, color = board.ink)
                    }
                }
                repeat(6 - row.size) { Spacer(Modifier.size(48.dp)) }
            }
        }
    }
    Field(
        own,
        { typed ->
            own = firstGrapheme(typed.removePrefix(own).ifEmpty { typed }).orEmpty()
            onSelect(own.ifEmpty { null })
        },
        "Or type your own emoji",
        Modifier.padding(horizontal = Side).padding(top = 12.dp),
    )
}

/** When the motor runs, from and to in milliseconds, and how hard. */
private fun pulses(v: PingVibration): List<Triple<Int, Int, Float>> {
    val (timings, amplitudes) = v.waveform ?: return emptyList()
    var at = 0
    return timings.indices.mapNotNull { i ->
        val from = at
        at += timings[i].toInt()
        if (amplitudes[i] == 0) null else Triple(from, at, amplitudes[i] / 255f)
    }
}

/**
 * Each pattern drawn with a bump wherever it buzzes, all on one clock so they compare. The chosen one is
 * their cord, with a tick; the others are thin lines.
 */
@Composable
private fun Vibrations(selected: PingVibration, cord: CordColors, onSelect: (PingVibration) -> Unit) {
    val board = LocalBoard.current
    val chosen = MaterialTheme.typography.titleMedium
    val plain = MaterialTheme.typography.bodyLarge
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // Every trace starts at one x, set by the widest name.
    val label = remember(measurer, density, chosen) {
        with(density) { PingVibration.entries.maxOf { measurer.measure(vibrationName(it), chosen, softWrap = false, maxLines = 1).size.width }.toDp() }
    }
    Column(Modifier.fillMaxWidth().selectableGroup()) {
        PingVibration.entries.forEach { v ->
            val on = v == selected
            Row(
                Modifier.fillMaxWidth()
                    .selectable(on, role = Role.RadioButton) { onSelect(v) }
                    .heightIn(min = 52.dp)
                    .padding(horizontal = Side, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(vibrationName(v), Modifier.width(label + 2.dp), style = if (on) chosen else plain, color = board.ink, maxLines = 1, softWrap = false)
                Pattern(v, cord.takeIf { on }, Modifier.weight(1f).padding(horizontal = 16.dp).height(28.dp))
                Box(Modifier.size(24.dp)) { if (on) GlyphIcon(Glyph.CHECK, size = 24.dp) }
            }
        }
    }
}

/** @param cord null draws a thin plain line */
@Composable
private fun Pattern(v: PingVibration, cord: CordColors?, modifier: Modifier) {
    val line = LocalBoard.current.line
    Spacer(
        modifier.drawWithCache {
            val dp = 1.dp.toPx()
            val stroke = CordStroke(6 * dp)
            val thin = Stroke(2 * dp, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val base = size.height - 5 * dp
            val rise = size.height - 10 * dp
            val scale = (size.width - 8 * dp) / 900f
            val path = Path()
            path.moveTo(3 * dp, base)
            var x = 3 * dp
            var y = base
            pulses(v).forEach { (from, to, strength) ->
                val start = maxOf(x, 3 * dp + from * scale)
                val end = maxOf(start + 10 * dp, 3 * dp + to * scale)
                val high = base - rise * strength
                val bend = minOf(5 * dp, (end - start) / 2)
                path.lineTo(start, y)
                path.cubicTo(start + bend, y, start, high, start + bend, high)
                path.lineTo(end - bend, high)
                path.cubicTo(end, high, end - bend, base, end, base)
                x = end
                y = base
            }
            path.lineTo(size.width - 3 * dp, base)
            onDrawBehind { if (cord != null) drawCord(path, cord, stroke, lift = 0f) else drawPath(path, line, style = thin) }
        },
    )
}

private fun vibrationName(v: PingVibration) = when (v) {
    PingVibration.TICK -> "Tick"
    PingVibration.DOUBLE -> "Double"
    PingVibration.HEARTBEAT -> "Two beats"
    PingVibration.LONG -> "Long"
    PingVibration.NONE -> "None"
}

@OptIn(ExperimentalLayoutApi::class)
private const val SHOWN_APPS = 4

@Composable
private fun ManualSheet(graph: AppGraph, visible: Boolean, onClose: () -> Unit, onAdd: (Handle) -> Unit) {
    var app by remember(visible) { mutableStateOf<String?>(AppNames.WHATSAPP) }
    var type by remember(visible) { mutableStateOf(HandleType.NAME) }
    var value by remember(visible) { mutableStateOf("") }
    var more by remember(visible) { mutableStateOf(false) }
    var query by remember(visible) { mutableStateOf("") }
    val askContacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    Sheet(visible, "Type it in", onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Side)) {
            Text("App", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium, color = LocalBoard.current.ink)
            val common = listOf(AppNames.WHATSAPP, AppNames.INSTAGRAM, AppNames.SAMSUNG_DIALER, AppNames.SAMSUNG_MESSAGES, AppNames.TELEGRAM, null)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                common.forEach { Chip(appName(it), app == it && !more) { app = it; more = false } }
                if (app != null && app !in common && !more) Chip(appName(app), true) { more = true }
                Chip("Other", more) { more = !more }
            }
            if (more) {
                val apps = LocalInstalledApps.current
                Field(query, { query = it }, "Search apps", Modifier.padding(vertical = 4.dp))
                val found = apps.filter { it.label.contains(query.trim(), ignoreCase = true) }
                found.take(SHOWN_APPS).forEach {
                    Box(Modifier.fillMaxWidth().pressable { app = it.packageName; more = false }.padding(vertical = 14.dp)) {
                        Text(it.label, style = MaterialTheme.typography.titleMedium, color = LocalBoard.current.ink)
                    }
                }
                val more = found.size - SHOWN_APPS
                if (more > 0) Note("$more more. Search by name to find yours.", Modifier.padding(vertical = 8.dp))
            }
            Spacer(Modifier.height(20.dp))
            Segmented(listOf(HandleType.NAME to "Name", HandleType.PHONE to "Number", HandleType.USERNAME to "Username"), type, { type = it; if (it == HandleType.PHONE) value = value.filterNot(Char::isLetter).trim() })
            Field(
                value,
                { value = it },
                when (type) {
                    HandleType.PHONE -> "Phone number"
                    HandleType.USERNAME -> "Username"
                    else -> "Name exactly as the app shows it"
                },
                Modifier.padding(vertical = 12.dp),
                keyboard = if (type == HandleType.PHONE) KeyboardType.Phone else KeyboardType.Text,
            )
            if (type == HandleType.PHONE) {
                if (value.isNotBlank() && value.count(Char::isDigit) < 7) {
                    Note("A number needs at least 7 digits.")
                    Spacer(Modifier.height(8.dp))
                }
                Note("WhatsApp hides numbers, so save this one in your contacts. Raku looks it up there.", Modifier.padding(bottom = 12.dp))
            }
            val clean = value.trim().let { if (type == HandleType.USERNAME) it.removePrefix("@") else it }
            val valid = clean.isNotEmpty() && (type != HandleType.PHONE || clean.count(Char::isDigit) >= 7)
            Box(Modifier.fillMaxWidth().heightIn(min = 51.dp)) {
                if (valid) PlateButton("Add", Modifier.fillMaxWidth()) {
                    if (type == HandleType.PHONE && !graph.access.status().contacts) askContacts.launch(Manifest.permission.READ_CONTACTS)
                    onAdd(Handle(app, type, clean))
                }
            }
        }
    }
}

/**
 * A plate and the underlined words after it. When the words don't fit beside it they go below, pulled out by
 * [TextReach] so that they start on the same edge as the plate.
 */
@Composable
private fun PlateThenWords(modifier: Modifier, plate: @Composable () -> Unit, words: @Composable () -> Unit) {
    Layout({ Box { plate() }; Box { words() } }, modifier.fillMaxWidth()) { (a, b), constraints ->
        val loose = constraints.copy(minWidth = 0)
        val first = a.measure(loose)
        val second = b.measure(loose)
        val gap = 12.dp.roundToPx()
        if (first.width + gap + second.width <= constraints.maxWidth) {
            val height = maxOf(first.height, second.height)
            layout(constraints.maxWidth, height) {
                first.placeRelative(0, (height - first.height) / 2)
                second.placeRelative(first.width + gap, (height - second.height) / 2)
            }
        } else {
            val below = first.height + 8.dp.roundToPx()
            layout(constraints.maxWidth, below + second.height) {
                first.placeRelative(0, 0)
                second.placeRelative(-TextReach.roundToPx(), below)
            }
        }
    }
}
