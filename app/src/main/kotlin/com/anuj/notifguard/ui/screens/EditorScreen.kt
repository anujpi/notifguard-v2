package com.anuj.notifguard.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.PingSound
import com.anuj.notifguard.core.PingVibration
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box as MessageBox
import com.anuj.notifguard.overlay.Banner
import com.anuj.notifguard.ui.PrivatePreview
import com.anuj.notifguard.ui.VaultLock
import com.anuj.notifguard.ui.components.Alert
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Chip
import com.anuj.notifguard.ui.components.Confirm
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.Face
import com.anuj.notifguard.ui.components.Field
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.IconTap
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.Segmented
import com.anuj.notifguard.ui.components.Sheet
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.SocketMark
import com.anuj.notifguard.ui.components.TAIL
import com.anuj.notifguard.ui.components.TAIL_WIDTH
import com.anuj.notifguard.ui.components.ToggleRow
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.components.drawPlug
import com.anuj.notifguard.ui.components.drawSocket
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.initial
import com.anuj.notifguard.ui.theme.CordColors
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.PlateShape
import com.anuj.notifguard.ui.theme.Rubber
import com.anuj.notifguard.ui.theme.SteelDark
import com.anuj.notifguard.ui.theme.WhiteCord
import com.anuj.notifguard.ui.theme.YellowBoard
import com.anuj.notifguard.ui.theme.cord
import com.anuj.notifguard.ui.theme.label
import com.anuj.notifguard.ui.theme.moving
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.text.BreakIterator

private val contactSaver = Saver<Contact, String>(
    save = { Json.encodeToString(Contact.serializer(), it) },
    restore = { Json.decodeFromString(Contact.serializer(), it) },
)

private val symbols = listOf("🌙", "⭐", "🔥", "⚽", "🎮", "🌸", "🍀", "🎓", "🏏", "🎧", "🐱", "☕")

/** The first whole emoji or letter of what was typed. */
fun firstGrapheme(text: String): String? {
    if (text.isBlank()) return null
    val trimmed = text.trim()
    val breaks = BreakIterator.getCharacterInstance().apply { setText(trimmed) }
    return trimmed.substring(0, breaks.next())
}

@Composable
fun EditorScreen(graph: AppGraph, vault: VaultLock, id: Long, preview: PrivatePreview, back: () -> Unit, deleted: () -> Unit) {
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val original = remember(id) { contacts.firstOrNull { it.id == id } ?: Contact(name = "", aura = nextAura(contacts)) }
    var draft by rememberSaveable(id, stateSaver = contactSaver) { mutableStateOf(original) }
    val form: @Composable () -> Unit = {
        Form(graph, contacts, original, draft, { draft = it }, preview, back, deleted)
    }
    if (original.tier == Tier.PRIVATE && original.id != 0L) Gate(vault, back, form) else form()
}

private fun nextAura(contacts: List<Contact>): Aura =
    Aura.entries.firstOrNull { aura -> contacts.none { it.aura == aura } } ?: Aura.EMBER

private enum class Panel { NONE, LINK, MANUAL, DISCARD, DELETE }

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
    deleted: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var panel by remember { mutableStateOf(Panel.NONE) }
    var tried by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val private = draft.tier == Tier.PRIVATE
    val takenPrivate = contacts.any { it.tier == Tier.PRIVATE && it.id != original.id }
    val dirty = draft != original
    val problem = when {
        draft.name.isBlank() -> "Give them a name."
        draft.handles.isEmpty() -> "Link a chat below, so NotifGuard knows it's them."
        private && takenPrivate -> "You already have a private contact."
        else -> null
    }
    val leave = { if (dirty && !saving) panel = Panel.DISCARD else back() }
    BackHandler(dirty && !saving && panel == Panel.NONE) { panel = Panel.DISCARD }
    val save: () -> Unit = {
        if (problem != null) tried = true
        else if (!saving) {
            saving = true
            scope.launch {
                graph.repository.saveContact(draft.copy(name = draft.name.trim()))
                back()
            }
        }
    }

    val board = LocalBoard.current
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize().background(board.ground)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Box(Modifier.weight(1f)) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    Header(draft) { change(draft.copy(name = it)) }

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
                                        Who.PERSON -> draft.copy(tier = Tier.PICKED, kind = ContactKind.PERSON)
                                        Who.GROUP -> draft.copy(tier = Tier.PICKED, kind = ContactKind.GROUP)
                                        Who.PRIVATE -> draft.copy(tier = Tier.PRIVATE, kind = ContactKind.PERSON)
                                    },
                                )
                            },
                            disabled = if (takenPrivate) setOf(Who.PRIVATE) else emptySet(),
                        )
                        Note(
                            when {
                                private -> "Their notifications are taken off your screen and kept behind your lock."
                                takenPrivate -> "Your one private contact is already set. Open Private on Home to change it."
                                draft.kind == ContactKind.GROUP -> "The group can reach you, and is announced by its name."
                                else -> "They can reach you. Everyone else stays silent."
                            },
                            Modifier.padding(top = 8.dp),
                        )
                    }

                    val who = draft.name.trim().takeIf { it.isNotEmpty() && it.length <= 24 }
                    Section(if (who == null) "Chats that reach you" else "Chats that reach you as $who")
                    draft.handles.forEach { handle ->
                        HandleRow(handle) { change(draft.copy(handles = draft.handles - handle)) }
                    }
                    if (draft.handles.isEmpty()) Unlinked()
                    FlowRow(
                        Modifier.padding(horizontal = Side).padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // One filled button on the page: this one, until there is something to save.
                        val first = draft.handles.isEmpty() || !dirty
                        PlateButton("Link a recent chat", tone = if (first) ButtonTone.SOLID else ButtonTone.LINE) { panel = Panel.LINK }
                        PlateButton("Type it in", tone = ButtonTone.LINE) { panel = Panel.MANUAL }
                    }

                    if (private) {
                        Section("On your screen")
                        Column(Modifier.padding(horizontal = Side)) {
                            Segmented(
                                listOf(PrivateStyle.AFTERGLOW to "Plug in", PrivateStyle.HEARTBEAT to "Pluck", PrivateStyle.STARDUST to "Draw"),
                                draft.privateStyle,
                                { change(draft.copy(privateStyle = it)) },
                            )
                            Box(
                                Modifier.padding(vertical = 12.dp).fillMaxWidth().aspectRatio(384f / 280f)
                                    .clip(PlateShape).background(Color.Black).border(2.dp, board.line, PlateShape),
                            ) {
                                preview(draft.privateStyle, draft.aura, draft.symbol, Modifier.fillMaxSize())
                            }
                            PlateButton("Play it at the top", Modifier.fillMaxWidth(), ButtonTone.LINE) {
                                if (graph.banners.canDraw) {
                                    val reveal = graph.repository.settings.value.privateReveal
                                    graph.banners.show(Banner.Private(draft, "This is how a message will arrive.", 1, reveal) {})
                                } else {
                                    runCatching { context.startActivity(graph.access.overlayIntent()) }
                                }
                            }
                        }
                    }

                    Section("When they write")
                    if (!private) {
                        Label("Sound")
                        FlowRow(
                            Modifier.padding(horizontal = Side).selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PingSound.entries.forEach {
                                Chip(soundName(it), it == draft.sound) {
                                    val next = draft.copy(sound = it)
                                    change(next)
                                    graph.pings.ping(next)
                                }
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                    Label("Vibration")
                    Vibrations(draft.vibration) {
                        val next = draft.copy(vibration = it)
                        change(next)
                        graph.pings.ping(if (private) next.copy(sound = PingSound.NONE) else next)
                    }
                    if (private) Note("Never a sound, only vibration.", Modifier.padding(horizontal = Side).padding(top = 8.dp))

                    Section("Cord colour")
                    CordPicker(draft.aura) { change(draft.copy(aura = it)) }

                    Section("Symbol")
                    Note(
                        if (private) "Optional. Without one, your animation ties a plain loop."
                        else "Shown on their plug in place of the first letter.",
                        Modifier.padding(horizontal = Side).padding(bottom = 12.dp),
                    )
                    SymbolPicker(draft) { change(draft.copy(symbol = it)) }

                    Spacer(Modifier.height(32.dp))
                    if (private) {
                        ToggleRow("Also hide groups where they spoke last", null, draft.includeGroups) { change(draft.copy(includeGroups = it)) }
                    } else if (draft.kind == ContactKind.PERSON) {
                        ToggleRow("Ping me when they write in groups too", null, draft.includeGroups) { change(draft.copy(includeGroups = it)) }
                    }
                    if (original.id != 0L) {
                        ToggleRow(
                            if (private) "Keep them hidden" else "Can reach you",
                            if (private) "Switch off and their notifications show like anyone else's." else "Switch off to silence them for a while.",
                            draft.enabled,
                        ) { change(draft.copy(enabled = it)) }
                        PlateButton("Delete", Modifier.padding(horizontal = Side).padding(top = 20.dp), ButtonTone.DANGER, glyph = Glyph.TRASH) { panel = Panel.DELETE }
                    }
                    Spacer(Modifier.height(32.dp))
                }
                BackBar(scroll, leave)
            }
            Column(
                Modifier.fillMaxWidth().background(board.low).navigationBarsPadding().padding(horizontal = Side, vertical = 12.dp),
            ) {
                if (tried && problem != null) {
                    Alert("Not saved yet", problem, null, Modifier.padding(bottom = 12.dp))
                }
                PlateButton(
                    "Save",
                    Modifier.fillMaxWidth(),
                    tone = if (problem == null) ButtonTone.SOLID else ButtonTone.LINE,
                    enabled = dirty,
                    onClick = save,
                )
            }
        }

        LinkSheet(graph, panel == Panel.LINK, draft, contacts, { panel = Panel.NONE }) { senders ->
            val handles = (draft.handles + senders.flatMap { it.handles }).distinct()
            change(draft.copy(handles = handles, name = draft.name.ifBlank { senders.firstOrNull()?.displayName.orEmpty() }))
            panel = Panel.NONE
        }
        ManualSheet(graph, panel == Panel.MANUAL, { panel = Panel.NONE }) {
            change(draft.copy(handles = (draft.handles + it).distinct()))
            panel = Panel.NONE
        }
        Confirm(panel == Panel.DISCARD, "Discard changes?", "What you changed here hasn't been saved.", "Discard", {
            panel = Panel.NONE
            back()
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
                    if (original.tier == Tier.PRIVATE) graph.repository.clear(MessageBox.VAULT)
                    graph.repository.deleteContact(original.id)
                    deleted()
                }
            },
        ) { panel = Panel.NONE }
    }
}

private enum class Who { PERSON, GROUP, PRIVATE }

@Composable
private fun Section(title: String) = Heading(title, Modifier.padding(horizontal = Side).padding(top = 32.dp, bottom = 8.dp))

@Composable
private fun Label(text: String) =
    Text(text, Modifier.padding(horizontal = Side).padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium, color = LocalBoard.current.ink)

/** Back stays put while the page moves under it. */
@Composable
private fun BackBar(scroll: ScrollState, onBack: () -> Unit) {
    val ground = LocalBoard.current.ground
    val edge = LocalBoard.current.low
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val alpha = (scroll.value / 32.dp.toPx()).coerceIn(0f, 1f)
                if (alpha > 0f) {
                    drawRect(ground, alpha = alpha)
                    drawRect(edge, Offset(0f, size.height - 2.dp.toPx()), Size(size.width, 2.dp.toPx()), alpha = alpha)
                }
            }
            .statusBarsPadding()
            .padding(start = 12.dp, top = 8.dp)
            .heightIn(min = 56.dp)
            .padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { IconTap(Glyph.BACK, "Back", onClick = onBack) }
}

private const val PLUG_UNIT = 1.4f
private val SocketFromRight = 120.dp
private val SocketRadius = 30.dp

/**
 * Who this is: the name, and their cord from the camera to a plug beside it. A name too long to sit
 * beside the plug gets the full width underneath it instead.
 */
@Composable
private fun Header(contact: Contact, onName: (String) -> Unit) {
    val type = MaterialTheme.typography
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 64.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val shown = contact.name.ifEmpty { "Their name" }
        val beside = maxWidth - SocketFromRight - SocketRadius - 12.dp - Side
        val besideStyle = remember(shown, beside, density) {
            val room = with(density) { beside.roundToPx() }
            listOf(type.displayLarge, type.displayMedium)
                .drop(if (contact.name.isEmpty()) 1 else 0)
                .firstOrNull { measurer.measure(shown, it, softWrap = false, maxLines = 1).size.width <= room }
        }
        val full = maxWidth - Side * 2
        val style = besideStyle ?: remember(shown, full, density) {
            val room = with(density) { full.roundToPx() }
            val lines = measurer.measure(shown, type.displayMedium, constraints = Constraints(maxWidth = room)).lineCount
            if (lines <= 2) type.displayMedium else type.headlineLarge
        }
        val stacked = besideStyle == null
        val socketY = top + if (stacked) 44.dp else 56.dp
        HeaderCord(contact.aura, socketY, Modifier.matchParentSize())
        Column(Modifier.padding(top = top, bottom = 20.dp)) {
            Spacer(Modifier.height(if (stacked) 92.dp else 0.dp))
            Box(
                Modifier
                    .heightIn(min = if (stacked) 0.dp else 112.dp)
                    .padding(start = Side, end = if (stacked) Side else SocketFromRight + SocketRadius + 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) { NameField(contact.name, style, onName) }
        }
    }
}

@Composable
private fun HeaderCord(aura: Aura, socketY: Dp, modifier: Modifier) {
    val camera = LocalCamera.current
    val rim = LocalBoard.current.line
    val reduced = LocalReducedMotion.current
    val colors = aura.cord
    // A new colour is a new cord, so it gets pushed into the socket.
    val out = remember { Animatable(0f) }
    var last by remember { mutableStateOf(aura) }
    LaunchedEffect(aura) {
        if (aura != last) {
            last = aura
            if (!reduced) {
                out.snapTo(1f)
                out.animateTo(0f, spring(0.5f, 500f))
            }
        }
    }
    Spacer(
        modifier.drawWithCache {
            val dp = 1.dp.toPx()
            val unit = PLUG_UNIT * dp
            val path = Path()
            val stroke = CordStroke(TAIL_WIDTH * unit)
            val cx = camera.x.toPx()
            val cy = camera.y.toPx()
            val y = socketY.toPx()
            val socket = Offset(size.width - SocketFromRight.toPx(), y)
            onDrawBehind {
                val pull = out.value * 26 * dp
                val x = socket.x + pull
                drawSocket(socket, SocketRadius.toPx(), rim)
                path.rewind()
                path.moveTo(cx, cy)
                // Out past the right edge, and back in level with the plug.
                path.cubicTo(cx + 4 * dp, cy + (y - cy) * 0.82f, size.width + 190 * dp, y - 12 * dp, x + (TAIL - 3) * unit, y)
                drawCord(path, colors, stroke)
                drawPlug(Offset(x, y), colors, unit, seated = out.value < 0.3f)
            }
        },
    )
}

@Composable
private fun NameField(name: String, style: TextStyle, onChange: (String) -> Unit) {
    val board = LocalBoard.current
    BasicTextField(
        name,
        onChange,
        Modifier.fillMaxWidth().semantics { contentDescription = "Name" },
        textStyle = style.copy(color = board.ink),
        cursorBrush = SolidColor(board.ink),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        decorationBox = { inner ->
            Column {
                Box(
                    Modifier.fillMaxWidth().drawBehind {
                        if (name.isEmpty()) drawRect(board.line, Offset(0f, size.height), Size(size.width, 2.dp.toPx()))
                    },
                ) {
                    if (name.isEmpty()) Text("Their name", style = style, color = board.sub)
                    inner()
                }
                Note(if (name.isEmpty()) "Type it here" else "Tap the name to change it", Modifier.padding(top = 6.dp))
            }
        },
    )
}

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
        Column(Modifier.weight(1f)) {
            Text(main, style = MaterialTheme.typography.titleMedium, color = LocalBoard.current.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Note(detail)
        }
        IconTap(Glyph.CLOSE, "Remove $main on $app", tint = LocalBoard.current.sub, onClick = onRemove)
    }
}

/** With nothing linked the guard cannot tell it is them, which is what yellow is for. */
@Composable
private fun Unlinked() {
    CompositionLocalProvider(LocalBoard provides YellowBoard) {
        Row(
            Modifier.padding(horizontal = Side).fillMaxWidth().background(YellowBoard.ground, PlateShape).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SocketMark(44.dp)
            Text(
                "Link a chat, so the guard knows it's them",
                Modifier.padding(start = 16.dp),
                style = MaterialTheme.typography.titleMedium,
                color = YellowBoard.ink,
            )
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
    var own by rememberSaveable { mutableStateOf(selected?.takeIf { it !in symbols }.orEmpty()) }
    val letter = contact.initial.ifEmpty { "Aa" }
    FlowRow(
        Modifier.padding(horizontal = Side).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        (listOf<String?>(null) + symbols).forEach { s ->
            val on = s == selected
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(if (on) Color.Transparent else board.low)
                    .selectable(on, role = Role.RadioButton) { onSelect(s) }
                    .semantics { contentDescription = s ?: "First letter of their name" },
                contentAlignment = Alignment.Center,
            ) {
                // The chosen one is shown as it will be seen: on their plug.
                if (on) Face(contact.aura.cord, s ?: letter, 48.dp, emoji = s != null)
                else Text(s ?: letter, style = MaterialTheme.typography.titleLarge, color = board.ink)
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

/** When the motor runs and how hard, in milliseconds: the same patterns the phone plays. */
private fun pulses(v: PingVibration): List<Triple<Int, Int, Float>> = when (v) {
    PingVibration.TICK -> listOf(Triple(0, 28, 0.7f))
    PingVibration.DOUBLE -> listOf(Triple(0, 40, 0.8f), Triple(130, 170, 1f))
    PingVibration.HEARTBEAT -> listOf(Triple(0, 45, 0.55f), Triple(155, 225, 1f), Triple(645, 690, 0.45f), Triple(800, 870, 0.85f))
    PingVibration.LONG -> listOf(Triple(0, 90, 0.45f), Triple(90, 350, 0.85f))
    PingVibration.NONE -> emptyList()
}

private val DarkCord = CordColors(Rubber)

/** Each pattern drawn as a cord with a bump wherever it buzzes, all on one clock so they compare. */
@Composable
private fun Vibrations(selected: PingVibration, onSelect: (PingVibration) -> Unit) {
    val board = LocalBoard.current
    Column(
        Modifier.padding(horizontal = Side).fillMaxWidth().background(board.low, PlateShape).border(2.dp, board.line, PlateShape).selectableGroup(),
    ) {
        PingVibration.entries.forEach { v ->
            val on = v == selected
            Row(
                Modifier.fillMaxWidth()
                    .background(if (on) board.ink else Color.Transparent, PlateShape)
                    .selectable(on, role = Role.RadioButton) { onSelect(v) }
                    .heightIn(min = 50.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    vibrationName(v),
                    Modifier.widthIn(min = 92.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) board.onInk else board.ink,
                )
                Pattern(v, if (on) DarkCord else WhiteCord, Modifier.weight(1f).padding(start = 12.dp).height(28.dp))
            }
        }
    }
}

@Composable
private fun Pattern(v: PingVibration, colors: CordColors, modifier: Modifier) {
    Spacer(
        modifier.drawWithCache {
            val dp = 1.dp.toPx()
            val stroke = CordStroke(5 * dp)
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
            onDrawBehind { drawCord(path, colors, stroke, lift = 0f) }
        },
    )
}

private fun soundName(s: PingSound) = when (s) {
    PingSound.DEFAULT -> "Phone's own"
    PingSound.SOFT -> "Soft"
    PingSound.BELL -> "Bell"
    PingSound.NONE -> "Silent"
}

private fun vibrationName(v: PingVibration) = when (v) {
    PingVibration.TICK -> "Tick"
    PingVibration.DOUBLE -> "Double"
    PingVibration.HEARTBEAT -> "Two beats"
    PingVibration.LONG -> "Long"
    PingVibration.NONE -> "None"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManualSheet(graph: AppGraph, visible: Boolean, onClose: () -> Unit, onAdd: (Handle) -> Unit) {
    var app by remember(visible) { mutableStateOf<String?>(AppNames.WHATSAPP) }
    var type by remember(visible) { mutableStateOf(HandleType.NAME) }
    var value by remember(visible) { mutableStateOf("") }
    var more by remember(visible) { mutableStateOf(false) }
    var query by remember(visible) { mutableStateOf("") }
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
                val apps = remember { graph.access.launchableApps() }
                Field(query, { query = it }, "Search apps", Modifier.padding(vertical = 4.dp))
                apps.filter { it.label.contains(query.trim(), ignoreCase = true) }.take(4).forEach {
                    Box(Modifier.fillMaxWidth().pressable { app = it.packageName; more = false }.padding(vertical = 14.dp)) {
                        Text(it.label, style = MaterialTheme.typography.titleMedium, color = LocalBoard.current.ink)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Segmented(listOf(HandleType.NAME to "Name", HandleType.PHONE to "Number", HandleType.USERNAME to "Username"), type, { type = it })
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
            val clean = value.trim().let { if (type == HandleType.USERNAME) it.removePrefix("@") else it }
            val valid = clean.isNotEmpty() && (type != HandleType.PHONE || clean.count(Char::isDigit) >= 7)
            PlateButton("Add", Modifier.fillMaxWidth(), enabled = valid) { onAdd(Handle(app, type, clean)) }
        }
    }
}
