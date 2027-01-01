# Design: Patch

NotifGuard is a small switchboard and the phone's camera hole is its socket. Everyone you pick has a
cord plugged in. Everyone else is unplugged. A cord is never decoration: it always means "connected".

Code: `ui/theme/Theme.kt` (tokens), `ui/components/Cord.kt` (drawing), `Hardware.kt` (sockets, plugs,
switches), `Runs.kt` (cords across a page), `Controls.kt` (everything else), `ui/NotifGuardApp.kt` (frame).
`PartsScreenshotTest` renders every part in every state as `parts-*.png`.

## 1. Rules

1. **Hue is a person.** The eight cord colours belong to people and nothing else.
2. **Yellow means the guard isn't guarding.** The Home board when everyone gets through, and the plate that
   asks him to fix something. Never an accent, never a button on green.
3. **White is the thing to do, or the thing chosen.** One filled button per screen. White cords are for
   anything that isn't a person.
4. **Black is hardware**: sockets, switches, and the plate behind anything that deletes. There is no red for
   danger, because red is somebody's cord. A delete says what it deletes and asks first.
5. **Round is a connection** (socket, plug, face). **Square-cut is a plate** (button, field, banner; 8 dp
   corners). Nothing is pill shaped.
6. **Cords never cross text**, and stay still unless something just changed.
7. **One left edge**: 24 dp (`Side`). Only pages with lanes differ: text starts at 104 dp beside people's
   lanes and 72 dp beside a single one. Controls sit at the right, because that is where cords come in.
8. No glows, gradients, blur, idle loops, or lists that fade in.

## 2. Tokens

| Board | ground | low | line | ink | sub | text on ink |
|---|---|---|---|---|---|---|
| Green: guarding | `#0F5141` | `#0A3D31` | `#86B5A4` | `#F4F7F3` | `#B9D5CA` | `#151817` |
| Yellow: not guarding | `#FFC81F` | `#EFB500` | `#6B5710` | `#151817` | `#4A3D08` | `#F4F7F3` |

Contrast on ground: green ink 8.6, sub 5.9 (7.8 on low), line 4.0. Yellow ink 11.5, sub 6.9 (5.8 on low), line
4.5. **Read colours from `LocalBoard.current`**, never from a fixed board, or the yellow state breaks. Don't
put alpha on text.

There is no light and dark theme. The app is green because it is mostly opened in a dim room, and because
yellow then can't be missed.

Cords: red `#FF6B4E`, pink `#FF8FC0`, orange `#FFA63D`, mint `#56D6A8`, blue `#7CC7FF`, lilac `#C3A2FF`,
white `#F4F4F0`, lime `#C6E84F`. All 3.2:1 or better on green. `Aura.cord` gives the three shades,
`Aura.label` the spoken name. Colour is never the only sign of a person: a name or letter is always there.

Hardware: `Rubber #151817`, `Steel #C9CFCC`, `SteelDark #8F9694`, `Paint #F1F3F0`.

### Type

Anek (Ek Type, OFL), one variable file. Its width axis does the work: headlines and names are narrow so they
can be large, reading text is normal width, and a name that doesn't fit gets narrower before it wraps. Other
scripts fall back to the phone's font.

| Style | Size / line | For |
|---|---|---|
| displayLarge | 60 / 66 narrow bold | The name in the editor and vault, the Welcome headline |
| displayMedium | 46 / 50 narrow bold | Home's sentence, screen titles |
| headlineLarge | 31 / 34 narrow bold | Names on Home |
| headlineMedium | 23 / 27 narrow bold | Section and sheet titles, a step's title |
| titleLarge | 22 / 26 narrow bold | Sender in a list, name on a banner |
| titleMedium | 18.5 / 24 semibold | Row titles |
| bodyLarge | 18.5 / 25 | A message being read: Home, Inbox, banner. The vault sets it at 21 / 28 |
| bodyMedium | 16.5 / 22 medium | Notes, details (`Note`) |
| bodySmall | 15.5 / 20 medium, tabular | Times and app names (`Time`) |
| labelLarge | 17 / 22 bold | Buttons, segments, tabs |
| labelMedium | 16 / 20 semibold | Chips |

Names go through `NameText`. Times sit at the right edge through `Time`, so their digits line up. No italics, no
capitals, no coloured words, no style smaller than bodySmall.

Spacing steps: 4, 8, 12, 20, 32. 32 before a section title, 8 after it. `Hairline` only between things of
different kinds, never between rows.

## 3. Parts

| Part | What it is | States |
|---|---|---|
| `GuardLever` | The guard switch, 96x54, with its own words | on, off |
| `SmallLever`, `ToggleRow` | On/off for a setting | off loses its white cap |
| `PlugChoice` | Pick one of several: one white plug that moves between sockets | chosen is bold with a full socket and its cord; the rest step back: `sub`, small socket |
| `SocketCheck` | Checkbox | empty socket, white plug with a tick |
| `Segmented` | Two or three options side by side, white key inside the frame on the chosen one | disabled option shows a lock |
| `Chip` | Filters, and small sets that wrap | selected is a white plate; `dot` adds a person's colour |
| `PlateButton` | SOLID, LINE, DANGER | pressed goes down 3 dp; disabled is an outline with readable text |
| `Field` | Hole in the board with a 2 dp edge | focused edge is ink; placeholder is `sub` |
| `LinkRow` | Goes somewhere | optional value at the right |
| `Alert` | Yellow plate: what is wrong, and one button | |
| `Empty` | Empty socket, what will fill it, the button that gets there | left aligned like everything else |
| `Sheet`, `Confirm` | Panel from the bottom edge | |
| `Face(contact, size)` | A plug end on, with symbol or initial | groups have two more plugs behind. A phone number shows its last two digits. 28 dp is the smallest with a letter |
| `PlugAndCord` | Socket with a cord coming in from the right edge | `IN`; `OUT`: pulled, resting beside it; `NONE`: small empty socket, for the quiet part of a long list. `group` has three thin cords |
| `SocketMark` | Socket alone; `covered` adds the steel shutter, `open` slides it up | |
| `cordFan` | Home: cords from the camera off the right edge | `crowded` 0..1 lets everyone else's out |
| `Lanes`, `lanePage`, `LaneRow` | Cords down the left of a page, messages as stops | `only` dims the rest |

Targets are at least 48 dp. `pressable` is for rows, `PlateButton` has its own press.

### Drawing

`drawCord`, `drawPlug`, `drawSocket`, `drawShutter`, `drawFace`, `drawGroupFace`, `drawLever` are `DrawScope`
functions in flat colour. Build a `Path` and a `CordStroke` once, inside `drawWithCache` or `remember`; per
frame `rewind()` and refill the path. Never make a Path, Stroke, Brush, List or lambda in a draw block, and
read animated values there, not in composition.

`drawPlug(at, colors, unit, degrees, seated)`: `at` is the socket's centre, one unit is usually 1 dp, tip
points left at 0°, up at 90°, right at 180°. The cord starts `TAIL` units behind and is `TAIL_WIDTH` units
thick. For cords over other apps pass `halo = Color.White`, and draw a plug once with it, then the cord, then the plug without; it is a thin clear edge, and there is no
other backing: nothing may tint or dim the app behind.

## 4. Frame

- `LocalCamera` is where the hole is. `CameraSocket` draws the ring over every screen. If the phone has no
  centred hole, cords come from the middle of the top edge.
- Tab pages end at the bar, so nothing scrolls under it. Leave `TabBarSpace` under the last row. Other
  pages handle the navigation inset themselves (`navigationBarsPadding`).
- A page that scrolls puts `coverStatusBar { scrolled }` outside the scroll.
- Going into a page pulls it in from the right, going back lets it out. Tabs slide in the order of the bar.
- The bar: Home, Inbox, Settings, in words, and a white plug pushed into the bar above the current one. It stays inside the bar.

## 5. Screens

**Home.** One column: the sentence, the lever, people with their latest message, Private, Add someone, the
Quiet box line.

```
 9:04         (o)====____              cordFan from 74 dp to the lever's bottom
 3 chats can    \\\       ====          sentence: at most 190 dp wide, beside the fan
 reach you        \\___
 [   ##] Guard on     ====
 Rahul            8:59 pm   o=#===     name row: 48 dp or more, opens the editor
 bro are you coming to...              message: 48 dp or more, opens the chat
 College Gang     8:44 pm   o=#===
 Private                    (shutter)  opens the vault
 Add someone                ( + )
 5 messages in the Quiet box        >
```
- First name row no lower than 330 dp on a 384 dp wide phone. People are ordered by latest message, then by when they were added.
- Unread: message in ink and semibold, time strong. Read: message in `sub`. No dots.
- Someone switched off: plug pulled out (`OUT`), and "Switched off" where the message goes.
- No message yet: "No messages yet". Then the whole row opens the editor.
- Text scale above 1.15, or a screen under 360 dp: the fan gets its own band, 40 to 110 dp from the top, and
  the sentence starts under it at full width. Same with cords for six people.
- Sentence: "3 chats can reach you", "1 chat can reach you", "Nobody can reach you", "Everyone can reach you".
- Guard off: yellow, `crowded` goes to 1. His own people stay plugged in; the rest join them.
- Not guarding though the switch is on (`!access.guards`): yellow, "Everyone can reach you". In place of the
  lever: "The guard can't work" (access was never given) or "The guard stopped" (Android cut it off), the
  reason, and Fix. Nothing on the screen may claim the guard is on.
- Banners blocked only: green, with an `Alert` above the people.
- No people: one spare white cord from the camera, and its plug hanging loose beside a big empty socket, next to
  "Pick who can reach you" and a filled "Add someone". Private and the Quiet box line stay.

**Inbox.** `lanePage`; title, Quiet box link and filters start at 104 dp, filters scroll off the right edge.
Each message is a `LaneRow` with the sender's `Face` at 32 dp. Name and time, message in bodyLarge, then the
app 6 dp lower in `Time`. Groups: group name, then "Sneha: text". Filtering dims the other lanes (`only`).
Day headings in headlineMedium at the text edge. Long messages: up to 4 lines. Empty: no lanes, `Empty`.

**Editor.** In the order that matters:
1. Name, displayLarge (drops to displayMedium, then wraps to 2 lines), with their cord coming from the camera
   to a large plug at the right of the name.
2. Person / Group / Private in one `Segmented`, with one line on what it means.
3. "Chats that reach you as Rahul": the links, "Link a recent chat" filled, "Type it in" outlined. With none
   linked this is an `Alert`-strength gap: an empty socket and "Link a chat, so the guard knows it's them".
4. Sound (not for private) and vibration. Each vibration choice shows its pattern as a short cord with
   bumps where it buzzes. Choosing one plays it.
5. Cord: eight short cords hanging from a rail, the chosen one pulled lower. Symbol: letter first, then
   symbols wrapping onto more rows, never a clipped row, and a field for any other emoji.
6. Groups switch, on/off switch, Delete.
Private people get "On your screen" (the three animations, the preview, "Play it at the top") after 3. Save
stays at the bottom edge, filled when there is something to save. Errors appear beside it as an `Alert`.

**Vault.** Locked: a white cord from the camera goes out past the edge and back to a plug under a big closed
cover. Title "Private", one line, Unlock. White, because the page may not say whose it is. Unlocking slides the
cover up. Open: one lane in their colour from the camera down the page, name at the top, messages beside
it as plain text with their time, newest at the bottom, day headings between. No bubbles. A few messages
start under the name; more than a screenful opens at the newest.

**Setup.** One white cord from the camera down through a socket per step. Steps done are short and the cord
runs through them; it ends plugged into the first step still open, and the later sockets are empty. Notification access
is one step that explains Android's first refusal in the order he will meet it.
Welcome: the yellow board with everyone's cords in, "Everyone can reach you", a working lever that turns it
green with three cords, and "Set it up".

**Quiet box.** Each chat has an empty socket at the left: not connected. Text starts at 72 dp.

**Settings.** `PlugChoice` for each pick-one, `ToggleRow` for each on/off. Section titles in headlineMedium.
**Allowed apps**: an allowed app is bold with a white cord in from the edge; the rest are `sub` with a small socket. The
line on top counts them.
**Debug log**: each entry starts with a mark for what happened to it: plugged, empty, or shutter; the reason is
plain text. The detail page keeps its monospace, since it shows code.

## 6. Banners

A green plate (`GreenBoard.ground`, 2 dp `line` edge, 10 dp corners) hung from the camera by the sender's
cord, which goes into a socket on the plate's left.

- Person: one cord, `Face` with their mark. Name, then the message.
- Group: three thin cords in the group's colour that meet at a group `Face`. The group's real name in
  titleLarge, up to 2 lines; then sender in bold and the message. It must be told from a person without reading.
- App name and count at the right of the name. Text is there on the first frame the plate is.
- In: the cord drops (120 ms), the plate falls after it and swings once around the camera, 3° at
  most. Out by itself: reeled up past the top edge. Swipe up, sideways, pull down and hold work as now.
- Gestures, timings and windows keep the limits in `OverlayBannerPresenter`'s comment.

## 7. The private animations

Same cord, in their colour, with a white edge, and nothing else on screen. Nobody watching may learn who it is
or what kind of person: no hearts, no words, no "private", no "just for you". Without a symbol the cord
ties a plain loop. He may choose any symbol himself.

| Stored as | Called | What happens | Ends as |
|---|---|---|---|
| AFTERGLOW | Plug in | A cord swings in from the right edge, misses the camera by a little, finds it, clicks in and kicks; the slack runs up. 2.0 s, slow then sudden | A plug in the camera, pointing up, with a short tail |
| HEARTBEAT | Pluck | A cord is pulled tight across the top, plucked twice; the wave runs out to both edges and dies. 1.5 s, sharp | The cord hung over the camera, one end longer than the other |
| STARDUST | Draw | A cord comes out of the camera and draws his symbol's outline, or the loop, in one line; then it is pulled small. 2.2 s, steady | The small drawing hanging from the camera |

Three different endings, all inside the small handle window. Every frame has to look finished when
paused, over white and over black. Opened, the message sits on the same plate as the banners, with a
count if there is more than one, and no name. Reduced motion: only the ending.

## 8. Icon

The camera socket with one cord leaving it over the bottom edge: green ground, black socket, orange
cord. The tile and the one-colour version are the same mark as outline and cord, readable at 24 dp.

## 9. Motion

Cords have weight: they swing, go tight, go slack. Plugs push in with a small overshoot. Plates press down.
Switches click. 90 to 450 ms in the app. Everything answers a touch or a new message. Use `moving(spec)`, which
jumps when animations are turned off.

## 10. Words

Say what it does. Sentence case, no full stop after a title or button, no mood. No " · ": use a second line,
a comma, or put it elsewhere.

| One word for | Say | Not |
|---|---|---|
| The people he picked | the name, or "chats that can reach you" | your people, picked people, let through |
| Everyone else | everyone else | others, strangers |
| Where their messages are | Quiet box | quiet inbox, tucked away, kept quiet |
| The switch | Guard on, Guard off | quiet mode |
| The hidden one | Private | only you, secret |
| Making a link | Link a recent chat, Type it in | Link from recent, Add by hand |
| Apps that still ring | Allowed apps (on the row and as the page title) | may still ping, still allowed |
| Everyone else, choice 1 | Leave in the shade | Keep silently |
| Everyone else, choice 2 | Move to the Quiet box | Tuck away |
| Opening a private message | Animation only, Tap to read, Show the message | Tap to peek |

Spoken labels stay as they are (tests and habits rely on them): "Guard", "Edit <name>", "Open private
messages", "Add someone", "Inbox tab", "Back", "Name", "Close", "Private message".

His name for the private person, and anything from their messages, appears in the vault and the editor only.
