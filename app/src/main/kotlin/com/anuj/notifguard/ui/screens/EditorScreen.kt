package com.anuj.notifguard.ui.screens

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.anuj.notifguard.ui.components.Avatar
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Chip
import com.anuj.notifguard.ui.components.Confirm
import com.anuj.notifguard.ui.components.Field
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.Hairline
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.IconTap
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PillButton
import com.anuj.notifguard.ui.components.Segmented
import com.anuj.notifguard.ui.components.Sheet
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.ToggleRow
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.sharedOrb
import com.anuj.notifguard.ui.theme.GuardColors
import com.anuj.notifguard.ui.theme.colors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.text.BreakIterator

private val contactSaver = Saver<Contact, String>(
    save = { Json.encodeToString(Contact.serializer(), it) },
    restore = { Json.decodeFromString(Contact.serializer(), it) },
)

private val symbols = listOf("🌙", "⭐", "🔥", "💜", "🤍", "🌸", "🍀", "🎓", "🏏", "🎧", "🐱", "☕")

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

    Box(Modifier.fillMaxSize().background(GuardColors.Ink)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            TopBar(leave) { PillButton("Save", enabled = dirty, onClick = save) }
            if (tried && problem != null) {
                Note(problem, Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 4.dp), color = GuardColors.Danger)
            }
            val scroll = rememberScrollState()
            Column(
                Modifier.weight(1f).drawWithContent {
                    drawContent()
                    // Fade under the top bar once something has scrolled beneath it.
                    val fade = 32.dp.toPx()
                    val alpha = (scroll.value / fade).coerceIn(0f, 1f)
                    drawRect(Brush.verticalGradient(listOf(GuardColors.Ink.copy(alpha = alpha), Color.Transparent), 0f, fade), size = size.copy(height = fade))
                }.verticalScroll(scroll),
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .drawBehind {
                            val radius = size.height / 2
                            val glow = draft.aura.colors.edge
                            drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.22f), glow.copy(alpha = 0f)), center, radius), radius)
                        }
                        .padding(top = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Avatar(draft, 164.dp, Modifier.sharedOrb(draft.id), energy = 0.95f)
                    NameField(draft.name, draft.aura) { change(draft.copy(name = it)) }
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Segmented(
                        listOf(Tier.PICKED to "Picked", Tier.PRIVATE to "Private"),
                        draft.tier,
                        { change(if (it == Tier.PRIVATE) draft.copy(tier = it, kind = ContactKind.PERSON) else draft.copy(tier = it)) },
                        disabled = if (takenPrivate) setOf(Tier.PRIVATE) else emptySet(),
                    )
                    if (!private) Segmented(listOf(ContactKind.PERSON to "Person", ContactKind.GROUP to "Group"), draft.kind, { change(draft.copy(kind = it)) })
                    Note(
                        when {
                            private -> "Their notifications are taken off your screen and kept behind your lock."
                            takenPrivate -> "You already have your one private contact. Open Private on the home screen to change it."
                            draft.kind == ContactKind.GROUP -> "The group pings you, and is announced by its name."
                            else -> "Picked people ping you even when everyone else is quiet."
                        },
                        Modifier.padding(horizontal = 8.dp),
                    )
                }

                Section("Where they show up")
                draft.handles.forEach { handle ->
                    HandleRow(handle) { change(draft.copy(handles = draft.handles - handle)) }
                }
                if (draft.handles.isEmpty()) {
                    Note("No chats linked yet. Once they've sent you something, pick them from recent.", Modifier.padding(horizontal = Side))
                }
                FlowRow(
                    Modifier.padding(horizontal = Side, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PillButton("Link from recent") { panel = Panel.LINK }
                    PillButton("Add by hand", tone = ButtonTone.LINE) { panel = Panel.MANUAL }
                }

                Section("Their light")
                AuraPicker(draft.aura) { change(draft.copy(aura = it)) }
                SymbolPicker(draft.symbol) { change(draft.copy(symbol = it)) }

                Section("When they write")
                if (!private) {
                    Choices("Sound", PingSound.entries, draft.sound, { soundName(it) }) {
                        val next = draft.copy(sound = it)
                        change(next)
                        graph.pings.ping(next)
                    }
                }
                Choices("Vibration", PingVibration.entries, draft.vibration, { vibrationName(it) }) {
                    val next = draft.copy(vibration = it)
                    change(next)
                    graph.pings.ping(if (private) next.copy(sound = PingSound.NONE) else next)
                }
                if (private) {
                    Note("Never a sound, only vibration.", Modifier.padding(horizontal = Side, vertical = 4.dp))
                    ToggleRow("Also hide groups where they spoke last", null, draft.includeGroups) { change(draft.copy(includeGroups = it)) }
                } else if (draft.kind == ContactKind.PERSON) {
                    ToggleRow("Ping me when they write in groups too", null, draft.includeGroups) { change(draft.copy(includeGroups = it)) }
                }

                if (private) {
                    Section("At the top of your screen")
                    Segmented(
                        listOf(PrivateStyle.AFTERGLOW to "Afterglow", PrivateStyle.HEARTBEAT to "Heartbeat", PrivateStyle.STARDUST to "Stardust"),
                        draft.privateStyle,
                        { change(draft.copy(privateStyle = it)) },
                        Modifier.padding(horizontal = 16.dp),
                    )
                    val shape = RoundedCornerShape(28.dp)
                    Box(Modifier.padding(16.dp).fillMaxWidth().aspectRatio(384f / 280f).clip(shape).background(Color.Black).border(1.dp, GuardColors.Hairline, shape)) {
                        preview(draft.privateStyle, draft.aura, draft.symbol, Modifier.fillMaxSize())
                    }
                    PillButton("Play it at the top", Modifier.fillMaxWidth().padding(horizontal = 16.dp), ButtonTone.LINE) {
                        if (graph.banners.canDraw) {
                            val reveal = graph.repository.settings.value.privateReveal
                            graph.banners.show(Banner.Private(draft, "This is how a message will arrive.", 1, reveal) {})
                        } else {
                            runCatching { context.startActivity(graph.access.overlayIntent()) }
                        }
                    }
                }

                if (original.id != 0L) {
                    Section("")
                    ToggleRow(
                        if (private) "Keep them hidden" else "Let them through",
                        if (private) "Switch off and their notifications show like anyone else's." else "Switch off to quiet them for a while.",
                        draft.enabled,
                    ) { change(draft.copy(enabled = it)) }
                    PillButton("Delete", Modifier.padding(horizontal = 16.dp, vertical = 12.dp), ButtonTone.DANGER, glyph = Glyph.TRASH) { panel = Panel.DELETE }
                }
                Spacer(Modifier.navigationBarsPadding().height(32.dp))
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

@Composable
private fun Section(title: String) {
    Hairline(Modifier.padding(horizontal = Side, vertical = 16.dp))
    if (title.isNotEmpty()) Heading(title, Modifier.padding(horizontal = Side).padding(bottom = 10.dp))
}

@Composable
private fun NameField(name: String, aura: Aura, onChange: (String) -> Unit) {
    val style = MaterialTheme.typography.displayMedium.copy(color = aura.colors.core, fontStyle = FontStyle.Italic, textAlign = TextAlign.Center)
    BasicTextField(
        name,
        onChange,
        Modifier.fillMaxWidth().padding(horizontal = 32.dp).semantics { contentDescription = "Name" },
        textStyle = style,
        cursorBrush = SolidColor(GuardColors.Ember),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        maxLines = 2,
        decorationBox = { inner ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                    if (name.isEmpty()) Text("Their name", style = style, color = GuardColors.Muted.copy(alpha = 0.7f))
                    inner()
                }
                Box(Modifier.width(120.dp).height(1.dp).background(GuardColors.Text.copy(alpha = 0.22f)))
                Spacer(Modifier.height(12.dp))
            }
        },
    )
}

private fun appName(packageName: String?) = packageName?.let(AppNames::label) ?: "Any app"

@Composable
private fun HandleRow(handle: Handle, onRemove: () -> Unit) {
    val (main, kind) = when (handle.type) {
        HandleType.NAME -> handle.value to "name"
        HandleType.PHONE -> handle.value to "number"
        HandleType.USERNAME -> "@${handle.value.removePrefix("@")}" to "username"
        HandleType.SHORTCUT_ID -> "Chat link" to "survives a rename"
        HandleType.PERSON_KEY, HandleType.CONTACT_URI -> "Contact link" to "survives a rename"
    }
    Row(Modifier.fillMaxWidth().padding(start = Side, end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(main, style = MaterialTheme.typography.titleMedium, color = GuardColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Note("${appName(handle.packageName)} · $kind")
        }
        IconTap(Glyph.CLOSE, "Remove $main on ${appName(handle.packageName)}", tint = GuardColors.Muted, onClick = onRemove)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuraPicker(selected: Aura, onSelect: (Aura) -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), maxItemsInEachRow = 8, horizontalArrangement = Arrangement.SpaceBetween) {
        Aura.entries.forEach { aura ->
            val on = aura == selected
            Box(
                Modifier.size(44.dp, 48.dp)
                    .selectable(on, role = Role.RadioButton) { onSelect(aura) }
                    .semantics { contentDescription = "${aura.name.lowercase().replaceFirstChar(Char::uppercase)} light" },
                contentAlignment = Alignment.Center,
            ) {
                if (on) Box(Modifier.size(42.dp).border(1.5.dp, GuardColors.Text, CircleShape))
                Box(Modifier.size(32.dp).clip(CircleShape).background(Brush.radialGradient(listOf(aura.colors.core, aura.colors.edge))))
            }
        }
    }
}

@Composable
private fun SymbolPicker(selected: String?, onSelect: (String?) -> Unit) {
    var own by rememberSaveable { mutableStateOf(selected?.takeIf { it !in symbols }.orEmpty()) }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
        (listOf<String?>(null) + symbols).forEach { s ->
            val on = s == selected
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(if (on) GuardColors.Raised2 else Color.Transparent)
                    .border(1.dp, if (on) GuardColors.Text else Color.Transparent, CircleShape)
                    .selectable(on, role = Role.RadioButton) { onSelect(s) }
                    .semantics { contentDescription = if (s == null) "First letter of their name" else s },
                contentAlignment = Alignment.Center,
            ) {
                if (s == null) Text("Aa", style = MaterialTheme.typography.headlineMedium, color = GuardColors.Text)
                else Text(s, style = MaterialTheme.typography.titleLarge)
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
        Modifier.padding(horizontal = 16.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: String, options: List<T>, selected: T, name: (T) -> String, onSelect: (T) -> Unit) {
    Column(Modifier.padding(horizontal = Side, vertical = 4.dp).animateContentSize()) {
        Note(title, color = GuardColors.Text)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { Chip(name(it), it == selected) { onSelect(it) } }
        }
    }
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
    PingVibration.HEARTBEAT -> "Heartbeat"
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
    Sheet(visible, "Add by hand", onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Side)) {
            Note("App", color = GuardColors.Text)
            val common = listOf(AppNames.WHATSAPP, AppNames.INSTAGRAM, AppNames.SAMSUNG_DIALER, AppNames.SAMSUNG_MESSAGES, AppNames.TELEGRAM, null)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                common.forEach { Chip(appName(it), app == it && !more) { app = it; more = false } }
                if (app != null && app !in common && !more) Chip(appName(app), true) { more = true }
                Chip("Other", more) { more = !more }
            }
            if (more) {
                val apps = remember { graph.access.launchableApps() }
                Field(query, { query = it }, "Search apps", Modifier.padding(vertical = 4.dp))
                apps.filter { it.label.contains(query.trim(), ignoreCase = true) }.take(4).forEach {
                    Box(Modifier.fillMaxWidth().pressable { app = it.packageName; more = false }.padding(vertical = 14.dp)) {
                        Text(it.label, style = MaterialTheme.typography.titleMedium, color = GuardColors.Text)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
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
            PillButton("Add", Modifier.fillMaxWidth(), enabled = valid) { onAdd(Handle(app, type, clean)) }
        }
    }
}
