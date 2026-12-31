# NotifGuard plan

Pick 2-3 people. Only they ping you. Everyone else goes quiet, groups are announced by
their real name, and one private person is visible to nobody but you.

Target: Anuj's Samsung phone (One UI, Android 12+; minSdk 29). Kotlin, Compose, Room. No
server, no internet permission: "backend" means the on-device engine, database and service.

## 1. What Android allows, and what we do about it

| Need | Mechanism | Limit to know about |
|---|---|---|
| Read notifications | `NotificationListenerService` (NLS) | User grants it. A sideloaded app on Android 13+ first needs App info > ⋮ > *Allow restricted settings*. |
| Silence everyone else | NLS `requestListenerHints(HINT_HOST_DISABLE_NOTIFICATION_EFFECTS)`: Android stops all notification sound/vibration, calls untouched. NotifGuard plays its own ping for picked people and allowed apps. | If the listener dies, Android drops the hint and normal sound returns, so it fails safe. |
| Hide the private person | `cancelNotification(key)` at once, message goes to an encrypted vault | Android tells the listener and draws the popup in parallel, so a popup may flash. Setup makes the user turn off *Pop-up* and lock-screen content for her chat/app, which closes the gap. Ringing calls can't be hidden. |
| Her animation at the top | `TYPE_APPLICATION_OVERLAY` window | Overlays can't draw over the lock screen. Locked: secret vibration only; the animation plays right after unlock. |
| Label groups properly | Own banner with group name, sender and message | The app's own row in the shade can't be edited. We leave it there so reading in WhatsApp still clears it. |

## 2. Behaviour

**Identity table.** A *contact* is a PERSON or a GROUP, with a tier (PICKED or PRIVATE) and any
number of *handles*. A handle = app + type (NAME, PHONE, USERNAME, SHORTCUT_ID, PERSON_KEY,
CONTACT_URI) + value. Handles are easiest to add from "seen senders", which the app records as
notifications arrive, so linking is a tap instead of typing.

Matching, strongest first: shortcut id / person key / contact URI, phone, username, name.
Names are compared whole (never by substring) after cleaning: Unicode NFKC, invisible marks,
case, spaces, the `~` WhatsApp puts on unsaved senders, and `(3 messages)` counters. Phones
compare the last 10 digits. PERSON handles never match a group's title, and GROUP handles never
match a person. If two contacts tie, PRIVATE wins, because leaking is worse than over-hiding.

**Decision per notification**

| Input | Shade | Alert | Banner | Stored |
|---|---|---|---|---|
| Picked person, direct | keep | their ping | person banner | inbox |
| Picked group | keep | its ping | group name + sender | inbox |
| Picked person inside another group | keep | only if "ping me in groups too" | group name + sender | inbox |
| Private person, direct or missed call | **cancel** | secret vibration, no sound | her animation | vault (encrypted) |
| Private person last to speak in a group | keep, treated as a normal group message; hidden only if "groups too" is on for her | | | |
| Bundle summary that names her | cancel, unless other chats are still in the bundle (cancelling a summary cancels its children) | none | none | none |
| Incoming/ongoing call, ongoing/foreground service | keep | never touched | none | none |
| Allowed app, or alarm/reminder/event category | keep | default ping | none | none |
| Everyone else | keep silently, or tuck away (setting) | none | none | quiet inbox |

Guard off: nobody is silenced, but the private person is still hidden.
Reposts and history: WhatsApp re-sends old messages with every update; a message only alerts once
(keyed on conversation + time + text). `onlyAlertOnce` updates with nothing new stay quiet. On
listener reconnect, existing notifications are swept (private hidden, stored) without alerting.
DND, silent and vibrate modes are respected.

**Private person.** Her name appears nowhere outside the vault: the People screen shows a neutral
"Private" orb until unlocked with fingerprint/PIN. The vault and its editor are `FLAG_SECURE`.
Overlay reveal setting: *animation only*, *tap to peek* (default) or *show message*. The debug log
masks her text and name while keeping its shape.

## 3. Architecture

```
:core  pure Kotlin, no Android          <- all decisions live here, JVM tested
  RawNotification -> NotificationParser -> IdentityMatcher -> GuardEngine -> Decision
:app
  service/  GuardListenerService, RawExtractor, Alerter, ActionStore, tile
  data/     Room db, Crypto (Keystore AES-GCM), GuardRepository, SettingsStore
  overlay/  OverlayController (window), banners, private animation
  ui/       theme, components, screens (setup, home, person editor, inbox, vault, settings, debug)
```

`RawNotification` is a serializable copy of everything we read from a notification. The debug screen
exports exactly this JSON, so a real sample dropped into `core/src/test/resources/samples/`
becomes a test with no conversion.

Contracts, fixed first so the parts can be built in parallel: `core/.../Model.kt`,
`core/.../Engine.kt` and `app/.../data/GuardRepository.kt`.

## 4. UI design and animation (own workstream)

**Direction: "Afterglow".** The app is the dark room after the noise stops; the people you picked
are the only light in it. Nothing glows unless a person is behind it.

- Colour: ink `#0C0A0B`, raised `#161214`, raised 2 `#211B1E`, hairline white 8%, text
  champagne `#F5ECE4`, muted `#A3979A`. Each contact owns an *aura*, a pair of colours (Ember,
  Rose, Gold, Jade, Ocean, Orchid, Ice, Lime). Accent = Ember `#FF6A3D`. Dark only.
- Type: Instrument Serif (large, italic for names and state) against Instrument Sans (everything
  functional). Big size jumps; no all-caps labels.
- Signature: **the orb**, a soft light in the contact's aura, slowly turning, brighter when
  they've written. It is the avatar, the guard switch and the source of her animation.
- Motion: springs, never linear. Press scales to 0.97 with a haptic tick. Lists arrive staggered
  (30 ms). Orb expands into the person editor. System "remove animations" is honoured.
- Banner: a dark glass capsule drops from the camera cut-out, squashes, settles. Swipe up to
  dismiss, tap to open the chat.
- **Her animation** (top of screen, 3 styles, live preview in her editor):
  1. *Afterglow* (default): light seeps out of the camera hole along the top edge, two ribbons run
     out and fold back, meet in a heart, condense to an orb that breathes. Tap unfolds the message.
  2. *Heartbeat*: a pulse line crosses the top edge, spikes twice, collapses into the orb.
  3. *Stardust*: particles fall from the edge and gather into her chosen symbol.
  Never shows a name by itself.

## 5. Work split

One master plans, fixes contracts, integrates and reviews. Builders work in separate packages.

| # | Workstream | Owner | Depends on |
|---|---|---|---|
| 0 | Plan, contracts, Gradle scaffold | master | |
| 1 | `:core` engine + JVM tests | builder A | 0 |
| 2 | `data/` + `service/` + Robolectric tests | builder B | 0 |
| 3 | UI design system and screens + screenshot tests | builder C | 0 |
| 4 | Overlay, banners, private animation | builder D | 0 |
| 5 | Small files (icon, strings, sample JSON) | file helper | 0 |
| 6 | Integration, end-to-end Robolectric tests, review of screenshots, release APK | master | 1-5 |

## 6. Testing

- JVM: parser, matcher, dedupe, engine table above, summary leaks, JSON round trip, sample replay.
- Robolectric: real `Notification.Builder` / `MessagingStyle` / `InboxStyle` / missed-call shapes
  for WhatsApp, Instagram and Samsung phone, pushed through extractor -> engine -> service actions
  (cancelled? pinged? banner? stored where?).
- Screenshots of each screen rendered on the JVM and looked at. No emulator.
- On the phone, by Anuj: the checklist in STATUS.md.
- Rendering rule: Canvas gradients, paths and additive blending only. No AGSL or RenderEffect blur,
  because they need API 31-33+ and can't be screenshot-tested in software.
