# Design: Patch

NotifGuard is a small switchboard and the phone's camera hole is its socket. Everyone you pick has a
cord plugged in. Everyone else is unplugged. A cord is never decoration: it always means "connected".

Code: `ui/theme/Theme.kt` (tokens), `ui/components/Cord.kt` (drawing), `Hardware.kt` (sockets, plugs,
switches), `Runs.kt` (cords across a page), `Controls.kt` (everything else), `ui/NotifGuardApp.kt` (frame).
`PartsScreenshotTest` renders every part in every state as `parts-*.png`.

## 1. Rules

1. **Hue is a person.** The eight cord colours belong to people and nothing else. Everyone he didn't pick is one
   dark rubber (`StrangerCord`). None of the eight is white or grey.
2. **Yellow means the guard isn't guarding.** The Home board when everyone gets through, and the plate that
   asks him to fix something. Never an accent, never a button on green.
3. **Three strengths of action.** The raised white plate is the thing to do, one per screen. A flat dark plate is another thing to do.
   Underlined words are a way out or a small correction (Edit, Clear all, Type it in, Skip for now). An outline is a field to type in, and
   never a button. What is chosen gets a tick, a bold title or the person's colour; only `Segmented` and `Chip` fill the chosen part.
4. **Black is hardware**: sockets, switches, and the plate behind anything that deletes. There is no red for
   danger, because red is somebody's cord. A delete says what it deletes and asks first.
5. **Round is a connection** (socket, plug, face). **Square-cut is a plate** (button, field, banner; 8 dp
   corners). Nothing is pill shaped.
6. **A cord has two ends you can see or follow**: the camera and a socket, a plug, or the bottom of the page. It is one
   path, never a second drawing that stands for the first. Cords never cross text, and stay still unless
   something just changed.
7. **No cord, no socket, where nothing connects.** The cord is for Home, the Inbox, a person, the vault, setup and banners. The ring round the
   camera is drawn only on a page where a cord leaves it, and goes as the cord scrolls away. A choice is an open ring that fills with a tick, not a socket.
   The one exception is Settings' switchboard, because there the choice is where a cord goes.
   **Loud where somebody is connected right now, quiet everywhere else.** The full cord, thick with light and shadow, is for Home, a banner, the
   private animations, Welcome, the switchboard and the top of a person's page. A cord that only passes through (Inbox lanes, the vault, setup's steps) is one
   flat thin line, `drawPassing`, 3.5 to 4 dp.
8. **Both edges are 24 dp** (`Side`). Everything that isn't a cord ends there. Beside lanes text starts at
   76 dp, or 72 dp beside a single one. On Home it ends at `Patch.Room`, clear of the bundle.
9. No glows, blur, idle loops, or lists that fade in. The one gradient is the 16 dp in which a page
   disappears into a fixed bar.

## 2. Tokens

| Board | ground | low | line | ink | sub | text on ink |
|---|---|---|---|---|---|---|
| Green: guarding | `#0F5141` | `#0A3D31` | `#86B5A4` | `#F4F7F3` | `#B9D5CA` | `#151817` |
| Yellow: not guarding | `#FFC81F` | `#EFB500` | `#6B5710` | `#151817` | `#4A3D08` | `#F4F7F3` |
| Vault: what is private | `#0B2B25` | `#061D18` | `#6E9F8F` | `#F4F7F3` | `#A8C9BD` | `#151817` |

Contrast on ground: green ink 8.6, sub 5.9 (7.8 on low), line 4.0. Yellow ink 11.5, sub 6.9 (5.8 on low), line
4.5. Vault ink 14, sub 8.5 (9.8 on low), line 5, every cord 5.4 or more. The vault's board is the same green much darker, 1.64 beside it:
enough to see at a glance that it is another room. It is for what is private and for nothing else. **Read colours from `LocalBoard.current`**, never from a fixed board, or the yellow state breaks. Don't
put alpha on text.

There is no light and dark theme. The app is green because it is mostly opened in a dim room, and because
yellow then can't be missed.

Cords: red `#FF6B4E`, pink `#FF8FC0`, orange `#FFA63D`, mint `#56D6A8`, blue `#7CC7FF`, lilac `#C3A2FF`,
purple `#E865F5`, lime `#C6E84F`. All 3.2:1 or better on green. On yellow they are weak, so
there every cord has a dark edge (`halo = Rubber`). `Aura.cord` gives the three shades,
`Aura.label` the spoken name. Colour is never the only sign of a person: a name or letter is always there.

Hardware: `Rubber #151817`, `Steel #C9CFCC`, `SteelDark #8F9694`, `Paint #F1F3F0`.

### Type

Anek (Ek Type, OFL): one variable file with Latin and Devanagari, which share their weights and widths, so a Hindi
name sits beside an English one without a second font. It is Anek Devanagari cut to weights 400 to 700 and widths
75 to 100, with Anek Latin's line metrics. The width axis does the work: headlines and names are narrow so they
can be large, reading text is normal width. Other scripts fall back to the phone's font.

Four sizes, and one small one for what comes second. These six styles are all there are; don't set a size anywhere else.

| Style | Size / line | For |
|---|---|---|
| displayMedium | 46 / 50 narrow bold | The one headline of a page: Home's sentence, titles, the name in the editor and vault |
| headlineLarge | 31 / 36 narrow bold | Names on Home |
| titleLarge | 22 / 28 narrow bold | Section and sheet titles, a step's title, sender in a list, name on a banner |
| titleMedium | 18 / 24 semibold | Row titles, buttons, chips, tabs, an unread message |
| bodyLarge | 18 / 24 | Messages, and notes under a title or a control (`Note`) |
| bodySmall | 15 / 20 medium, tabular | The second line of a row (`Detail`), times and app names (`Time`) |

The vault sets messages in 22 / 30 regular, because it is the one page only for reading.

A row is a semibold title and, if it needs one, a `Detail` of a few words under it: a step down in size, weight and colour.
No full stop, and nothing the title already says.

Names go through `NameText`: narrower first, then two lines broken between words, then whole words dropped from the end with dots after
a letter or figure. If the first word alone is too wide it goes down to titleLarge, and only past that is a word cut. A bracket the cut would leave open goes with it. It is read aloud whole.
Times sit at the right edge through `Time`, on the name's first line however long the name is; above text scale 1.15 they go under the message, in `sub`.
No italics, no capitals, no coloured words.

Spacing steps: 4, 8, 12, 20, 28, 32. In a list of people or messages it is always 4 from a name to what it says and 28 to the next name. Those gaps are
fixed: a row reaches 48 dp to the touch by stretching its touch area into them, never by padding. 32 before a section title, 8 after it. `Hairline` only between things of
different kinds, never between rows.

## 3. Parts

| Part | What it is | States |
|---|---|---|
| `GuardLever` | The guard switch, 96x54, with its own words | on, off |
| `SmallLever`, `ToggleRow` | On/off for a setting | off loses its white cap |
| `PickOne` | Pick one of several | chosen is bold with a tick at the right edge, the rest are regular with an open ring |
| `RowText` | Title and `Detail` of any row, so every list has the same two steps | `strong` false when it is a choice not taken |
| `SocketCheck` | Checkbox | open ring in `line`, or filled with a tick |
| `Segmented` | Two or three options side by side, white key inside the frame on the chosen one | disabled option shows a lock |
| `Chip` | Filters, and small sets that wrap | flat dark, selected is a white plate; `dot` adds a person's colour |
| `PlateButton` | SOLID, FLAT, TEXT, DANGER | SOLID goes down 3 dp when pressed. Disabled is a 1 dp outline with the words for what is missing; don't show one where something else on the page already says it. TEXT reaches `TextReach` past its words, and `TopBar` allows for it. On yellow DANGER is the light plate, since SOLID is black there |
| `Field` | Hole in the board with a 2 dp edge | focused edge is ink; placeholder is `sub`. `secret` shows dots and gets a password keyboard |
| `LinkRow` | Goes somewhere; the arrow itself ends on the 24 dp edge, not its box | optional value at the right |
| `dissolve`, `fadeIntoBoard` | The one 16 dp fade (`BarFade`). `fadeIntoBoard` above a fixed bar on a plain board; `dissolve` where cords or a sheet are behind | |
| `Alert` | Yellow plate: what is wrong, and one button | has an ink edge on a yellow board |
| `Empty` | What will fill this page, and the button that gets there | words only |
| `Sheet`, `Confirm` | Panel from the bottom edge | |
| `Face(contact, size)` | A plug end on, with symbol or initial | The app's own symbols are drawn in `Rubber`; an emoji he typed stays an emoji. A group is two equal plugs with a gap. A phone number shows its last two digits. 28 dp is the smallest with a mark |
| `symbolPath`, `SymbolMark`, `drawSymbol` | The app's symbols as flat marks, from the same lines the cord draws | reads down to 17 dp |
| `AppIcon(package, name, size)` | Another app's real icon, loaded once, off the main thread, all of them ahead of the pages that list them | its first letter if the app is gone |
| `LocalInstalledApps` | Every app that can be opened, already loaded. Never call `launchableApps()` in composition | |
| `SocketMark` | Socket alone; `covered` adds the lock, `open` slides it up | |
| `drawShutter` | The one lock: a steel cover with a raised rim and a lower shadow line, over a socket, with a keyhole. Home's small lock, the vault's door (140 dp) and the no-screen-lock page are all this | shut, sliding up |
| `Switchboard` | Everyone else on Settings, see below | side by side, stacked |
| `rememberPatch`, `patch`, `patchSocket` | Home's cords in one layer: one path per person, camera to socket | `plugged` false leaves the plug hanging beside its socket; `group` is a three-strand ribbon; `crowded` 0..1 lets `Strangers` out |
| `rememberLanes`, `singleLane`, `lanePage`, `LaneRow` | Cords down the left of a page, each one thin path from the camera to the bottom; faces sit on them as stops | three at most |

Targets are at least 48 dp. `pressable` is for rows, `PlateButton` has its own press.

### Drawing

`drawCord`, `drawPassing` (flat), `drawRibbon` (a group), `drawCordShadow`, `drawPlug`, `drawSocket`, `drawShutter`, `drawFace`, `drawGroupFace`, `drawLever` are `DrawScope`
functions in flat colour. Build a `Path` and a `CordStroke` once, inside `drawWithCache` or `remember`; per
frame `rewind()` and refill the path. Cords that lie together get every shadow first, then every cord with `lift = 0`. Never make a Path, Stroke, Brush, List or lambda in a draw block, and
read animated values there, not in composition.

`drawPlug(at, colors, unit, degrees, seated)`: `at` is the socket's centre, one unit is usually 1 dp, tip
points left at 0°, up at 90°, right at 180°. The cord starts `TAIL` units behind and is `TAIL_WIDTH` units
thick. Run it 3 units into the tail and draw the plug last: its collar covers the join. For cords over other apps pass `halo = Color.White`, and draw a plug once with it, then the cord, then the plug without; it is a thin clear edge, and there is no
other backing: nothing may tint or dim the app behind.

## 4. Frame

- `LocalCamera` is where the hole is. `CameraSocket` draws the ring over every screen. If the phone has no
  centred hole, cords come from the middle of the top edge.
- Tab pages end at the bar, so nothing scrolls under it. Leave `TabBarSpace` under the last row. Other
  pages handle the navigation inset themselves (`navigationBarsPadding`).
- On its side, pages and the tab bar keep clear of the cut-out and the buttons at left and right; the board and a sheet's scrim run under them.
- A page that scrolls puts `coverStatusBar { pixels }` outside the scroll. Pages dissolve into it and into the tab bar
  over 16 dp; a page with its own fixed bar does the same.
- Going into a page pulls it in from the right, going back lets it out. Tabs slide in the order of the bar.
- The bar: Home, Inbox, Settings, in words, with a 3 dp line over the current one.

## 5. Screens

**Home.** Two halves: the camera sends the people he picked to the right, and everybody else down the left into a steel
box. One column scrolls (the sentence, the lever, people with their latest message, then Private and Add someone, which
are a size down because they aren't people), and under it the Quiet box stands on the tab bar.

```
 9:04         (o)_________            one cord per person leaves the camera,
   __________/    \\\_______ \\        over the words, into a bundle at the right.
  /                       \|||        One dark cord goes down the left margin
 | 3 chats can             |||
 | reach you               |||        sentence: two lines, same place in every state
 | [   ##] Guard on        |||
 | Rahul      8:59 pm   o=#==-'|       name row: opens the editor. Each cord turns off at its row
 | bro are you coming to the  |        message: full width up to the bundle, opens the chat
 | library or should I keep   |
 | Private           (shutter)         opens the vault
 | Add someone           +
_|___________________________
|  Quiet box             [ 5 ]  |      steel, 52 dp, stands on the bar
```
- The bundle is at most 24 dp wide and 8 dp from the edge. The first person's cord takes the lowest road and the inside of
  the bundle, so cords never cross. They scroll with the page and dissolve under the status bar with it.
- Nothing above the people ever moves: one top padding in every state and two lines kept for the sentence, so the lever is always under the same
  thumb. A test holds it.
- First name by 280 dp on a 384 dp wide phone. People are ordered by latest message, then by when they were added.
- Unread: regular in ink, up to two lines, time strong. Read: `sub`, one line. Only name and time are bold, no dots. 4 from
  name to message and 24 to the next name, so five people are whole on a 411 by 891 dp phone.
- Someone switched off: plug hanging beside the socket, and "Switched off" where the message goes.
- Private and Add someone end on the 24 dp edge, because no cord runs beside them.
- The Quiet box front (`QuietFront`) is 8 dp from both sides: a steel body with a `Paint` lip, its name, and the number on a
  `Rubber` plate ("999+" above 999; no plate when empty or still loading). The number is only what is new since he last looked; no plate when nothing is. It never says what was left out of the number. The
  plate jumps once when the number grows while Home is open; nothing else on it moves. On yellow it has an edge in `line`.
  Its cord is 5 dp, the strangers' dark rubber edged in `line`, its centre 14 dp from the left; the bend moves with the
  scroll and the straight run always reaches the box. The page fades into the board above the box, but not over the cord.
- A phone on its side (under 560 dp high): the front is the last thing in the scroll, and there is no left cord.
- Never heard from: "Not heard from yet". When a chat in the Quiet box may be them: `Is "Rahul S" in the Quiet box Rahul?` with Yes and No under the row, never about anybody private.
- No message yet: "No messages yet". Then the whole row opens the editor.
- Sentence: "3 chats can reach you", "1 chat can reach you", "Nobody can reach you", "Everyone can reach you".
- Guard off: yellow, and four dark strangers come out behind his own cords, off the right edge between 37 and 76 dp, above the
  sentence. Nothing goes into the box then: the left cord draws back into the camera. The box stays, with its number.
- Not guarding though the switch is on (`!access.guards`): the same, and in place of the lever "The guard can't work"
  (access was never given) or "The guard stopped" (Android cut it off), the reason, and Fix. Nothing on the screen may claim
  the guard is on. While the listener may still be binding (`connecting`) Home says nothing, and turns green by itself
  when it comes. Once the watchdog has given up it stays yellow until the listener connects.
- Banners blocked only: green, with an `Alert` above the people.
- No people: one spare white cord from the camera, its plug hanging beside an empty socket, next to
  "Pick who can reach you" and "Add someone". The Quiet box stays.

**Inbox.** For reading, so the first message starts by 230 dp. The title is headlineLarge at 56 dp with "Quiet box 5" at its right as words, filters under it, no rule.
Text starts at 76 dp beside `lanePage`. Filters are there only with two people or more, fade at both ends, and filtering leaves only that person's lane. The title stands
in the same place with nobody picked and with nothing to read.
What is unread now, or was when he came, is first, under "New"; under it the days with everything else, "Today" too. Nothing is there twice, and a day left empty has no
heading. Opening reads everything, and what was new stays under New until he leaves.
Messages come in blocks: in New one to a chat, the chat last heard from on top; under a day, neighbours from the same chat. Inside a block the oldest is first. The first
row is a `LaneRow` with the sender's `Face` on their own lane, 32 dp, the name and its time; the other lanes stop short of the face. Whoever wrote last has the lane nearest the
words. Up to three people have a lane each; from four, two do and everyone else shares one grey lane, where the face still has its own colour. 4 from the name to the words,
12 between messages, 28 to the next block. A later message has a time only when 10 minutes have passed since the last one shown, at the right of its first line (under the
words above text scale 1.15). Of more than 6, the last 5 show, with "12 earlier" between the name and them, which opens the rest in place. Words are regular, up to 4
lines, ink when new and `sub` when not; only the name and a new time are strong. The app is named once, after the block, and only when it isn't the one that person usually
writes from. A message after the first is read out with the name.

**Due.** On top of the Inbox, above New, only when something is to come: three lines at most, then "2 more". Each has the day in words, the message's words and a cross. "Changed"
in place of the day when a later message cancelled or moved it. Holding a message down, here, in the Quiet box or in search, offers "Remind me".

**Damaged.** In Home's place, on yellow: what is the matter, "Bring back from a file", "Start over". It may not claim more than is so: with somebody left to read it says
"Something is missing", with nobody "Everyone can reach you".

**Add someone.** A sheet, the same from Home, from the spare plug and at the end of setup. Recent chats by app first, one tap each, with "Sneha can reach you" and Undo under them; then From your
contacts, Type it in and Someone private. The editor is for changing a person afterwards.

**Search.** One search over the Inbox and the Quiet box, never the vault, opened from the glyph beside the Inbox's title (where the three
don't fit on a line, "Quiet box" goes under the title). `TopBar(back)`, "Search", a `Field` with the keyboard up; no cords, since nothing connects here. Every
word typed has to start a word of the message, who sent it, the group, the person or the app. Newest first under day headings. Each find has a 32 dp `Face` level
with its title, the person's colour and symbol, or a white one with their letter for anybody else; beside it title and
time, up to three lines in `sub` with the found words semibold in ink, then the app, and "Quiet box" if it is there. A late find
brings its part of the message into view. Searching marks nothing read.

**Editor.** What the guard needs is open; the rest is two closed lines.
1. Name, with their cord coming from the camera to a plug at the right of it, and a sign that it can be typed in.
2. Person / Group / Private in one `Segmented`, with one line on what it means.
3. "Chats that reach you as Rahul": the links, "Link a recent chat", "Type it in". A person with nothing linked is offered groups too, and
   ticking one makes it a group; with a chat linked, or for a private person, only people are listed. With none linked this section says
   "Link a chat, so the guard knows it's them", once. It is the only place that says it.
4. A closed line "When they write", with the current choices as its value ("Phone's own, Double"). Opens in place to
   sound and vibration. Built-in sounds are chips that wrap; "From your phone" and "A sound file" are a line each. One line says who has the same sound, never naming
   anybody private except on a private person's own page. For a private person Silent is chosen until he picks another, and then it says others near him hear it too. Each vibration shows its pattern as a short cord with bumps where it buzzes; choosing
   one plays it.
5. A closed line "Cord and symbol", with their `Face` as its value. Opens to the eight cords and the symbols.
6. Groups switch; for picked ones "Ping again if I miss it" (on: chips 5, 10 and 30 min under it, and while exact alarms are not allowed a line saying it can be late, with "Make it on time") above "Off at night"; on/off switch, Delete.
A closed line "On your screen" comes right after 3: how they arrive, a preview that replays on a tap, "Play it at the top". Picked people and
groups choose between Marble, Cat and Sloth; private people between Plug in, Wind and Draw as well, in two rows of three. Opening one line
closes the others. The bar at the bottom is there only when it can save.
What is missing is said once, where it is missing.

**Vault.** Another room: the vault and a private person's page stand on the vault's board, from their first frame and locked or not. Choosing
Private in the editor floods the page with it from the camera, and choosing Person floods it back. Home's Private row looks the same whoever is private.
A banner stays green. Locked: a white cord from the camera in one wide curve into a plug at the side of the big closed lock. The lock is about 140 dp and exact, and the cord is thin: the word and the button carry the page. Title "Private", one line, Unlock. White, because the page may not say whose it is. Unlocking slides the cover up. Open: one lane in their colour from the
camera down the page, coming round below Back, name under that with the face on the lane, messages beside it as plain text with their time, newest at the
bottom, day headings between. No bubbles. A few messages start under the name; more than a screenful opens at the newest.

**Setup.** One white cord from the camera down through a socket per step, one path however far it is scrolled. Steps done are short
and the cord runs through them; it ends plugged into the first step still open, and the later sockets are empty. Notification access
is one step that explains Android's first refusal in the order he will meet it. The line at the end names what is still open and
what won't work without it. The last step is "Pick who can reach you": Done is there once somebody is picked, or after one "Skip for now". Run again from Settings, its foot also
has "Hide the originals" and "Prove it on this phone".

**Prove it.** One plate that starts it, then a line per check with Pass, Fail or Couldn't tell, never by colour alone, and a plate to the page that fixes it. What only he can know it asks: "Did you hear it?"

**Welcome.** The idea in one picture, and it fills everything the words leave: three cords from the camera, each straight down into
its own 44 dp socket, drawn half as big again as on Home. Under it the sentence, one line, the lever, "Set it up", and in underlined words
"Bring back from a file". It opens yellow, with ten dark
cords pouring out to both edges between the three, "Everyone can reach you". Switched on it turns green, the ten go back in, the three
haven't moved, and it says "Only people you pick can reach you". The three have no names, so they can't be taken for real ones.

**Save and bring back.** From Settings, a first choice, "Save them" or "Bring them back", then one page each, "Save" and "Bring back"; Welcome
leads straight to the second. Back goes to the choice, or out where the page began. Each ends in "Done". Over the controls is a flat steel
case, made as the Quiet box is, with two latches and a hinged lid: open with four plugs lying in it, or shut. A good save shuts it in 420 ms,
latches last, with one tick of the phone; bringing back opens it; a failure moves nothing. The plugs are always the same four colours,
whoever is saved, and it has no number and nothing for a screen reader, so it tells nothing. It isn't there while he types or with the phone
on its side. What is typed or chosen lasts through a turn of the phone and is only in memory. Nobody private here or in the file comes out
of it picked: whoever shares a link or a name with them becomes one with them, and the page never says so.

**Quiet box.** The other side of Home: everyone who isn't connected. The page is the box. "Quiet box", the count under it, then a
steel box with a card of paper per app standing in it, each over the foot of the one behind, and the box's front after the last. It
answers who, how many and what last, in one look: the app's real icon, its name in headlineLarge, how many as a large figure at the
right, and the newest line under it. A tap lifts a card out, wider than the box's inside, and opens it in place to its chats. At its
foot, underlined words move that app to the shade from then on; what is held stays. Cards with something new come first, their figure is the new
count with "new" under it, and the head says "3 new, 214 held". Under each chat in an open card: "Let them reach you", "It's someone I picked", and "Is this Rahul?" when a name is alike. All save at once, with Undo. Emptying the box is one tap, and can be undone
for a few seconds.

**Words that get through.** Reached from "What else gets through", whose row on Settings says what is on ("4 words, repeats, codes, reminders", or "Nothing").
That page is everything that still sounds from people he didn't pick: the way to the words with their count, Someone keeps trying, One-time codes, Alarms and
reminders. The words page has the title, what it does in two lines, a `ListEditor`: a field and an
Add plate, which waits for something typed, then a row per word with a cross at the edge. No words yet says which to try. At 20 the field gives way to a line saying so.

**Quick replies.** While a reply field is empty, a row of flat `Chip`s above it scrolls sideways: his own answers, the same whoever it is
for, faded at a side that has more. A tap only fills the field, with the cursor at the end; Send sends. The row folds away once there are words, and the field and Send stay
where they were. The vault on a phone lying on its side has no room for the row. Its page is reached from Settings under Banners and is laid out like the words page: at most 8, 80 characters each.

**Settings.** Led by one picture that is also the control. Under "Everyone else" a dark disc with two more behind it (everyone not picked,
no faces of their own) has one `StrangerCord`, edged in `line` so it holds on green. Under it two flat plates, each with a socket and a small
drawing: a phone's shade with two quiet rows, and a steel box of messages. The cord is plugged into the chosen one; a tap on a plate
lifts the plug out and into its socket in 250 ms (at once with reduced motion). Title, one line and a tick say the same without the
picture; each whole plate is one radio button. Above text scale 1.15, or under 300 dp of width, the plates stack and the cord runs
down a lane at their left into the side of the socket. It never crosses words.
The rest is plain, in this order: Everyone else (the switchboard, App by app, What else gets through), Banners (Show banners, No double banners, Quick replies),
Private messages, This app; two screens in all at 411 x 891. `PickOne` for each pick-one, `ToggleRow` for each on/off, `LinkRow` to go somewhere, titles in titleLarge. All
controls end at 24 dp.
**App by app**: a cord from each app's icon to one of three sockets: Sound, Shade or Quiet box. An app that goes with everyone else has the thin dark cord that row has at the top; one he moved has its own, in its icon's colour. Put back where it would go anyway it follows the rest again. Chats, SMS and email come first, then the ones he moved; the rest are one row until it is opened. A chat app opens to who can reach him there and to adding someone from its recent chats. SMS and email start in the shade whatever everyone else does.

**Modes.** Reached from underlined words beside the Settings title. Lecture, Exam and Sleep in one `Segmented`; for the chosen one: lengths as chips that start it at once, who of the picked people gets through as ticks,
then the weekly times. Nobody private is listed or hinted at. While one is on, Home says "Lecture until 11:30 am" with End, and the sentence counts only who gets through.

**Catching up.** One line in the words of Home, where the mode's own line was, with "Catch up" and "Dismiss". The sheet has a chat to a row, six at most, then "and 3 more chats".

**Who to pick.** One sentence under the people on Home with "Plug in" and "Not now", one chat at a time. In Add someone, "You open these most" comes first, three at most.

**Updates and feedback.** One page under This app. What there is to know in one line, one button for what comes next, the daily look, and what the internet is used for. A new version is a row at the
end of Home, never a dialog. This row and Debug log on Settings are one line each, to keep it at two screens.

**Pulling plugs**: every plug that means something comes out: a person's on Home and on their page (off and on), everyone else's in Settings, an app's in App by app. A tap or a screen reader action does the same. One line on Home and in Settings says so until the first pull. When somebody writes while Home is open, a light runs down their cord; the message doesn't wait for it.
**Debug log**: time, app, what happened to it in plain words. No marks. The detail page keeps its monospace, since it shows code.

## 6. Banners

A green plate (`GreenBoard.ground`, 2 dp `line` edge, 10 dp corners) hung from the camera by the sender's
cord, which goes into a socket on the plate's left.

- Person: one cord, `Face` with their mark. Name, then the message.
- Somebody not picked, heard for one of his words: the same plate on the white cord, as the Inbox draws them, with their first letter. The dark rubber was lost on the plate.
- Group: three thin cords in the group's colour that meet at a group `Face`. The group's real name in
  titleLarge, up to 2 lines; then sender in bold and the message. It must be told from a person without reading.
- App name and count at the right of the name. Text is there on the first frame the plate is.
- In: the plate is there on the first frame, already hung on its cord; it falls the last 5 dp and swings once around the camera, 0.3°
  at most. Out by itself: reeled up past the top edge. Swipe up, sideways, pull down and hold work as now.
- It stays 5 s (9 s pulled open, 2.5 s with others waiting), longer if the phone's accessibility timeout asks for it. TalkBack is
  offered "Open chat" and "Dismiss", and "Reply" where it can be answered.
- Pulled open, a picked person's or group's banner has a flat "Reply" plate 8 dp under the words, on their left edge, if their app's answer
  is held and the phone is unlocked. It opens the reply sheet in the app, over whatever page is there, and the banner leaves. There is no
  keyboard in the overlay, and the banner's time does not stop. A private banner never has it.
- The cord runs onto the plate in one piece: the plate's edge never draws over it, and its own clear edge stops where the
  plate's rim begins.
- The window is the plate and the cord above it: 10 dp between camera and plate, and below it only what the swing needs.
  2 to 4 dp between name and message.
- How it arrives is chosen per person or group. Name and message are there from the plate's first frame in all three; only the face takes its time.

| Called | What happens | A group | Again within 3 minutes |
|---|---|---|---|
| Marble (everyone, until changed) | The face rolls out of the camera along the plate's edge pulling its cord, drops into the socket by 0.6 s and rattles to rest. The plate leans 1° at most | Two faces, one after the other | Only the drop |
| Cat | A cat in their colour looks over the plate. Its tail is the cord, joined to the camera and to the cat from the first frame. It bats the cord and the cord answers; then the face goes into its socket on the cord and the cat stays, pleased | A face for each push | It is done already and just comes up |
| Sloth | The sloth hangs by its claws from the cord itself, between camera and plate. The cord sags where it holds on; it waves once, slowly, goes back along the cord into the camera by 1.7 s, and the cord springs back. The plate hangs 30 dp lower to give it room, and stays there, so the words never move | Three of them, one to a cord | Only the claws on the cord, for about 400 ms |

- Nothing may pass over the clock: everything keeps 4 dp clear of it while a banner arrives and rests. Whoever is drawn outside the
  plate has a white edge, so they hold on any app.
- Every banner is one window; nothing of it hangs over the app outside that.
- Banners and the private animations play even with the phone's animations off (`OwnPace`); the app's own screens don't.
- Gestures, timings and windows keep the limits in `OverlayBannerPresenter`'s comment.

## 7. The private animations

Same cord, in their colour, with a white edge, and nothing else on screen. Nobody watching may learn who it is
or what kind of person: no hearts, no words, no "private", no "just for you". Without a symbol the cord
ties a plain loop. The last three are the same characters as on the banners, but with no plate, letter or symbol. He may choose any symbol himself.

| Stored as | Called | What happens | Ends as |
|---|---|---|---|
| AFTERGLOW | Plug in | A cord swings in from the right edge, misses the camera by a little, finds it, clicks in and kicks; the slack runs up. 2.0 s, slow then sudden | A plug in the camera, pointing up, with a short tail that ends in steel |
| HEARTBEAT | Wind | A cord flies in from the right edge, catches the camera and is thrown round it, one turn on each of two beats, with a snap and a small give. 1.6 s, fast then sudden | Two tight turns round the camera with a short end hanging |
| STARDUST | Draw | A cord comes out of the camera and draws his symbol's outline, or the loop, in one line; then it is pulled small. 2.2 s, steady | The small drawing hanging from the camera |
| MARBLE | Marble | A marble drops out of the camera on its cord, is caught, and swings out. 1.6 s | The marble hanging still |
| CAT | Cat | A cat comes down sitting in a loop of cord, looks left and right, blinks and settles. 1.9 s | The cat in its loop, pleased |
| SLOTH | Sloth | A sloth comes down on a loop of cord, waves once, slowly, and is drawn up. 2.0 s | The sloth asleep under the camera |

The symbols the app offers are drawn by hand as one line each; `Symbols.kt` holds both the list
and the drawings, so one can't be offered without the other. An emoji he types himself is traced from its picture, off the main thread,
and only kept if the outline bends in enough to be recognised (a bolt, a guitar, a key). Most animals and round things are
lumps in outline, and get the loop.
A cord bends and never folds: no kink at a plug's boot, where a turn begins or where a tail leaves it, on any frame. The steel tip
points along the last cord width of line. Nothing in a drawing bends tighter than the cord is wide, and no two lines of it run closer than a cord apart, or they close up when it is small. It plays at full strength in a plain
window like every other banner's. A see-through one that let touches past was at times not seen at all on a phone, so for the second or
two it plays the app underneath does without touches there.

Different endings, all inside the small handle window. Every frame has to look finished when
paused, over white and over black. Opened, the message sits on the same plate as the banners, with a
count if there is more than one, and no name. With the phone's animations off it plays all the same.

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
| The people he picked | the name, or "chats that can reach you" | your people, picked people, let through. Before there are any, on Welcome: "people you pick" |
| Everyone else | everyone else | others, strangers |
| Where their messages are | Quiet box | quiet inbox, tucked away, kept quiet |
| The switch | Guard on, Guard off | quiet mode |
| The hidden one | Private | only you, secret |
| The thing that drops down | a banner at the top of the screen | plate |
| A cord's end | symbol, letter | plug, loop |
| Making a link | Link a recent chat, Type it in | Link from recent, Add by hand |
| Apps that still ring | App by app (on the row and as the page title) | may still ping, still allowed |
| Everyone else, choice 1 | Leave in the shade | Keep silently |
| Everyone else, choice 2 | Move to the Quiet box | Tuck away |
| Opening a private message | Animation only, Tap to read, Show the message (the plate is there on the first frame; Marble, Cat and Sloth play on it, the others only swing in, and Settings says so. The editor's "Play it at the top" plays the chosen animation anyway) | Tap to peek |

A field's label is spoken beside what is typed, never in place of it, and name fields ask the keyboard not to learn.

Spoken labels stay as they are (tests and habits rely on them): "Guard", "Edit <name>", "Open private
messages", "Add someone", "Inbox tab", "Back", "Name", "Close", "Private message".

His name for the private person, and anything from their messages, appears in the vault and the editor only.

## Answering, and being off for a while

- **Reply** is an underlined word beside a new message on Home, under the last word of a chat in the Inbox, and a field at the foot of the
  vault. It is there only while the app's own reply is held. Above the vault's field stands whom it goes to; it never changes by itself.
- What he sends reads "You: ..." in the quiet ink, and a light runs up the cord, from the plug to the camera.
- **Off for a while** belongs to the plug: pulled out, it offers an hour or until 7 am. Off at night the plug hangs loose by itself.
