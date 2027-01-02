# Status

Built and ready to try on the phone. Every part of PLAN.md is in the code. What a laptop can check
has been checked; the list under "Check on the phone" is what's left.

New to the code? Read NOTES.md. Why things are the way they are: PLAN.md.
How it looks and why: DESIGN.md.

Version 1.5.0 is the redesigned app, plus three fixes from the first phone test: matching by phone number
through the phone's contacts, Instagram chats when several accounts are signed in, and banners that
stayed on screen when touched on their way out. It also allows several private people, shows banners sooner, and
lets a picked person's or group's banner arrive in one of three ways. Four design rounds were reviewed (65.5,
76, 81.5, then 84 out of 100 and 9.5 out of 10 for speed, against 40 for the first look). Testing on the phone comes first.

1.1.9: a private animation plays again for each new message, is not lost when the phone stalls or has animations off, and
does not wait behind another banner. WhatsApp's "7 messages from 4 chats" line, all it may post when several chats are
unread, counts as a message from whoever wrote last. Exported samples say what was done and how long each step took.

1.1.10: unread private messages leave a first letter and a count in the shade, which opens the vault and goes once they are
read (Settings, "Keep a count in the shade"). The editor's empty name is a box to type in, and the words above Save say what's missing.

1.1.11: if the phone refuses the animation's window, its last picture still shows by the camera.

1.1.12: on a phone a private message at times showed only the spot by the camera, with no animation. The cause is not proven. The
animation's window was the only see-through one that let touches past, so it is now the same plain kind as every other banner's.
The debug log's entry for a private message ends with how its animation went: how many pictures, whether the phone says it was
seen (Android 15 and up), or why it was cut short or refused. Also: repeated WhatsApp summary lines no longer lose a private message,
"Share for testing" exports samples with made-up names, and the fourth design round.

1.1.13: the rest of a code review. WhatsApp's "N messages" line no longer hides a quick second message, and when its count goes down with a
private person still the newest, the vault says there may be another. A banner that came without words gets them once they arrive.

1.1.14: while the phone is locked, the lock screen says "Private message" and how many, without a name, letter, words or app. It goes
when the phone is unlocked, and the animation plays then (Settings, "Show on the lock screen").

1.1.15, design round 5: the Cat's arms come from behind the plate like the rest of it, Draw's steel end no longer hangs off corners
or lies across its own line, Settings shows its choice on a phone on its side, allowed apps are plugged in, and the empty Quiet box is
drawn.

1.1.16, design round 6: no cord end lies on the plate under the Cat, allowed apps' sockets line up with the margin, and the lock screen
row reads better.

1.5.0. Three new permissions, all asked for first: starting after a restart, the internet, and offering an update to install.
- **Starts after a restart** of the phone by itself, once it has been unlocked.
- **Catch up**: when a mode ends, Home says how many messages waited. One line a chat, questions and urgent ones first. The Quiet box offers the same when
  5 or more are new. Nobody private is counted, named or quoted.
- **Who to pick**: a chat he opens or answers often (4 times on 3 days within 14, an answer counting double) is suggested on Home and heads Add someone. "Not now" hides it
  for 30 days, twice for good. Kept encrypted on the phone for 30 days, never of anybody private, and cleared with the debug log.
- **Updates and feedback** (Settings, This app): looks for a new version on GitHub, when asked and once a day when the app is opened, which can be
  switched off. The download is checked for this app's name, a higher version and the same signing key before Android is asked to install it. Nothing else uses the internet.
  Feedback opens the browser; the form's address is `FORM` in `FeedbackScreen.kt`, and its button shows once that is filled in.

1.4.0, a round on everything at once: bugs, never losing a message, speed, new features and setup. No new permission.

Nothing lost, nobody in the open:
- **Two watched people in one group**: each message now goes to whoever wrote it. Before, a second private person, or a picked one with "groups
  too", was silent and filed under the first.
- **A message is on its way to being saved before anything is shown.** A failed write is tried again, then said, and nothing but private
  messages leaves the shade until saving works.
- **Damaged data no longer looks like a fresh app.** Home says so and offers "Bring back from a file" or "Start over". Whoever can still be
  read stays hidden or picked. Damaged files are set aside, not deleted.
- Somebody switched off and then made Private is hidden. Before, they stayed in the open.
- A stranger's "3 messages from 2 chats" line is kept in the Quiet box when it is taken from the shade.
- Codes and urgent ones that got through stay in the shade after a restart. Channels, broadcasts and "VM-HDFCBK" senders don't count as somebody who keeps trying.
- Settings says how often Android stopped the app, and a lost permission is said once, if somebody or something needs it.
- Other apps' alarm-like notifications sound again. The guard's mute took their sound too.

1.4.1: pings are heard and felt. The guard's mute takes every sound and vibration of the notification kind, this app's own too, so they are now a ring
sound and a request to talk, which it leaves alone. They are as loud as the ringtone. The debug log says what came of each sound, or why there was none, and the
editor says why a sound can't be heard right now.

New in 1.4.0:
- **Due**: exam dates and deadlines found in messages, in a strip on top of the Inbox, with a reminder the evening before and 2 hours ahead. "Cancelled" or "postponed"
  later in that chat marks it Changed. Never from anybody private.
- **Remind me**: hold a message in the Inbox, Quiet box or search, or share text to NotifGuard from any app.
- **Modes**: Lecture, Exam and Sleep, by a tap, a tile or a weekly timetable, always with an end. Private people are hidden exactly as before.
- **A sound for each person**, private ones too if he chooses one. Silent until then.
- **Ring if they call twice**, even on silent, per picked person. Off at first. **At the door** and **Money out**, off at first.
- **Prove it on this phone**: real tries of the mute, the ping and the banner, from the setup page.

Fewer taps:
- **Add someone** is two taps, from recent chats or the phone's contacts. Setup ends with somebody picked.
- **In the Quiet box**, "Let them reach you" works on the spot, and "Is this Rahul?" joins a new number to a person he has.
- The Quiet box says what is new; its tile does too. A picked person never heard from says so.

Faster: opening Home reads about 30 messages instead of 3,000, a full shade is gone over in pieces, and the phone's sound is prepared off the main thread.

1.3.2: on the phone, 2 private banners in 13 were not on screen within 2 seconds, and nothing told why. A private animation that
Android has not drawn after about 0.7 seconds is now put up once more, and the debug log says so. The log also gives each private
person a number, as all of them are called "Private" there.

1.3.1: Marble, Cat and Sloth, and a private message shown with its words, came as a plain plate when the phone's animations were off
(power saving or "Reduce animations" can do that). Banners now keep their own pace. A private one plays whole every time. The debug log
says the phone's animation speed when it isn't the usual one.

1.3.0, design round 13 (91.85), on top of 1.2.0. No new permission.
- **Home** shows the other half too: a dark cord down the left into the front of the Quiet box, with how many are in it.
- **Inbox** starts with what is new, then goes by day. A long run from one chat folds into "5 earlier".
- **Reply on a banner**: pull a friend's or group's banner open and tap Reply. Never on a private one, never while locked.
- **The vault and a private person's page** are a darker green than the rest.
- **Settings** is two screens. Words, codes, reminders and "someone keeps trying" are together under What else gets through.
- **Save and bring back** is a steel case, and can be reached from Welcome. A file can no longer put somebody private in the open.
- What somebody sent before they were made private is now shown in the vault. Before, it was moved there and never seen again.
- A notification takes 0.4 ms to turn into a banner again; 1.2.0 had made it 1.6.

1.2.0, reliability, and what was still lost. No new permission.
- **A stopped guard is noticed.** When Samsung or an update cuts the listener off, NotifGuard binds it again (on opening the app, on
  the tile, after an update, and about every two hours). If that fails it says so in the shade, and the tile says "Stopped".
- **The key can't be read.** Then nothing is hidden, muted or thrown away, Home says so, and the shade is gone over once the key is back.
  A key that Android has wiped for good still looks like an empty app.
- **Save and bring back** (Settings, This app): who he picked and the settings, in a file locked with a password. Never messages.
- **Missed calls** on a phone in Hindi are read, and in any other language either line may name the caller.
- **A picked group where somebody private wrote** ("groups too" on) pings for the others again, and only hers go to the vault.
- **Codes that Android 15 holds back** from NotifGuard are left in the shade, where the real one is.
- **Someone keeps trying** and **One-time codes** (Settings, both off at first) ping for people he didn't pick.
- A private banner the screen went off on comes back at unlock. The reply sheet keeps its words when the phone turns or it is closed.
- TalkBack says a banner as it comes; the private one waits as long as the phone asks and can be dismissed. Signal is called Signal.
- A message is decrypted once, and not again for every new one.

1.1.24: "Ping again" is on time while the phone sleeps, once Alarms & reminders is allowed (or battery use is unrestricted, which
counts as well). Without it the ping still comes, some minutes late; the editor says so and leads to the setting.

1.1.23, four additions. **Words that get through**: a chat or mail with one of his words pings from anybody, but never for whoever he
switched off or somebody private. **Ping again**: once more after 5, 10 or 30 minutes if a picked person's message is still unread.
**Search** over the Inbox and the Quiet box, never the vault. **Quick replies**: his own short answers over the reply field. No new
permission. Known limits: WhatsApp's line for all chats carries no text, so no word is found there; ping again can be some minutes
late while the phone sleeps.

1.1.22, design round 12: whoever is off for a while (an hour, the night) is silent even in an app that may make sound, and what they
write waits in the Inbox. In the vault, what was typed stays when they write again or when it could not be sent, and the field never
turns to another chat by itself. Somebody private is never named in the Quiet box.

1.1.21, design round 11: in the vault a line over the reply field says whom and which app it goes to, and only a tap changes that. A kept
reply is dropped as soon as its app has turned it to another chat. Picked people can be off every night between two hours, and
plugging somebody in by hand counts for that night.

1.1.20, design round 10: a message can be answered from Home, the Inbox and the vault, through the reply its own app puts on its
notification; a light runs up the cord as it goes. It needs no permission, and is only offered while NotifGuard still holds that reply,
so not after the phone restarts. Whether the app then delivered it, Android does not say. Somebody unplugged, or the whole guard, can come back
after an hour or at 7 in the morning. Whoever waits in the Quiet box can be let through from there.

1.1.19, design rounds 8 and 9: the Quiet box page is drawn as the box, an app to a card, and an app can be sent to the shade from there.
The big plug on a person's page pulls out too. In App by app the apps that go with everyone else have a thin dark cord and those moved
one in their own colour; put back, an app follows the rest again. A light runs down the cord of whoever writes while Home is open.

1.1.18: every app has a wire of its own, in Settings, App by app: to its sound, the shade or the Quiet box. Whoever is picked still comes
through from an app in the Quiet box, and can be added from that app's row. SMS and email stay in the shade when everyone else is moved
to the Quiet box, unless they are moved themselves.

1.1.17: the cords can be pulled by hand. On Home, pulling somebody's plug out switches them off and pushing it in switches them on. In
Settings the plug for everyone else is pulled from one socket to the other, and allowed apps are pulled out at the edge. Sideways or
after a long press on Home, so that scrolling still works there; the same is offered as an action to screen readers.

## What works

- Pick people and groups. Only they ping, each with their own sound, vibration and colour.
- One person linked across apps by name, number, username or chat id. Link by tapping recent senders.
- Banners: person, or group with its real name plus who wrote. Each arrives as Marble (the default), Cat or Sloth,
  chosen under "On your screen", with a short version when more messages follow within 3 minutes.
- Private people, as many as you like: removed from the shade, no sound unless you choose one, secret vibration, each with their own
  animation at the top (Plug in, Wind, Draw, Marble, Cat or Sloth), messages in a vault behind fingerprint or PIN. With more than
  one, the vault opens on a list. Home only ever says "Private", never who or how many.
- Everyone else: silent, left in the shade or moved to the Quiet box.
- Setup guide, inbox, settings, a wire for each app, quick settings tile, debug log with export.

## How it was tested

- 1150 automated tests, all passing. `PhoneSamplesTest` replays what the phone's debug log showed, with made-up names,
  then 1,500 random events in any order. They cover realistic WhatsApp, Instagram, Telegram and phone
  notifications from arrival to result: hidden, silenced, labelled, stored.
- `EndToEndTest` runs the app's real wiring, with only the encryption key replaced.
- Every screen, banner and animation was rendered on the JVM and looked at.
- The release APK builds and is signed.
- Not tested: anything on a real phone. No emulator was used.

## Install

1. Copy the APK to the phone and open it. If Samsung refuses: Settings > Security and privacy >
   **Auto Blocker** off, then allow installs from the app you opened it with.
2. Open NotifGuard and follow the setup steps. If Android refuses notification access, open App
   info > ⋮ > **Allow restricted settings**, then try again. The menu entry only appears after the
   first refusal.
3. If anyone is linked by phone number, allow **Contacts** in the setup steps, and keep that number saved
   in the phone's contacts.
4. In WhatsApp's and Instagram's notification settings, turn off **Pop-up**. Otherwise her message
   can flash by before the app removes it, and picked people show two cards.
5. Turn on Settings > **Debug log** in NotifGuard for the first day.

## Check on the phone

In order of importance. If one fails, export that entry from the debug log; it becomes a test.

1. **Strangers are silent.** Have someone not picked write on WhatsApp: no sound, no vibration.
   This relies on One UI honouring Android's mute request.
2. **A picked person pings** once, with a banner. Tapping it opens the chat.
3. **The private person**, phone unlocked: nothing in the shade, vibration, animation. Tap the cord
   to read. Then the same locked: only a vibration, and the animation after unlock.
4. **Vault** opens with fingerprint, locks when you leave, and is blank in recent apps and screenshots.
5. **Someone linked by number** on WhatsApp pings. In the debug log their entry shows `phones` with the last
   two digits; if `phones` is empty the lookup failed.
6. **A group** shows its real name and who wrote.
7. **Instagram**: DM from a picked and from the private person. Its notification shape is the one
   we could check least.
8. **Calls** from anyone still ring. A missed call from the private person disappears.
9. Animation starts at the **camera hole**, looks smooth, and the app under it takes touches again once it has ended.
10. **Marble, Cat and Sloth**: "Play it at the top" for each. Smooth, clear of the clock, and while the sloth hangs
    there, the app under it still takes touches.
11. **Next morning** it still works: strangers silent, home screen shows no warning.
12. Restart the phone, then repeat 1 to 3.
13. **Speed.** With the debug log on, open the entry of a message that pinged. It says how long the chat app took to
    post it, how long Android took to hand it over, how long NotifGuard took, and when the banner was on screen.
14. **Private on Instagram.** With the debug log on, a private entry ends with what became of its notification: "is gone",
    "is gone, after 2 tries" or "would not go". An entry that should be private and isn't shows a shape NotifGuard doesn't know yet.

15. **The guard comes back.** Force stop NotifGuard, open it: within ten seconds Home is green and strangers are silent, without allowing
    access again. The tile says "Stopped" only while it isn't working.
16. **Save and bring back**: save to a file, uninstall, install, bring it back.
17. **Prove it on this phone** (Settings, Run setup again). Every line should pass. "Couldn't tell" means Samsung doesn't say when it sounded; answer by ear.
18. **A sound for a private person**: choose one, lock the phone, have them write. That sound and the vibration, and no name anywhere.
19. **Ring if they call twice**: on for one person, phone on silent, they call twice. The second call rings for up to 20 seconds. Then call them twice yourself: nothing rings.
20. **Due**: have someone write "maths test on friday 10 am". It is on top of the Inbox, and the reminder comes at 7 pm the evening before.
21. **A clock alarm or reminder** from another app still sounds with the guard on.
22. **Modes**: start Lecture for 45 minutes from the tile. Only whoever is ticked pings, and a private person is hidden as ever.
23. **One-time codes** on, then an OTP by SMS. On Android 15 and later its words are held back from NotifGuard; it should ping all the same.
24. **Pings are heard** (1.4.1): guard on, ringer on, somebody picked writes. Their sound and vibration, as loud as the ringtone. The entry in the debug log has a line that starts with "Sound:".

25. **Restart** the phone, unlock it, don't open NotifGuard: within a minute strangers are silent.
26. **Catch up**: start a mode for a few minutes, have two people write, wait for its end, open Home.
27. **Who to pick**: open one person's messages from the shade on three days. Home then asks. Answering from the shade should count too; that depends on the chat app.
28. **Updates**: after publishing a release, "Check for a new version" finds it, and installing it keeps people and messages.

## Releasing

- On GitHub, a release (not a draft or pre-release) with a tag such as `v1.6.0` and the APK attached. Raise `versionCode` and `versionName` first.
- The same signing key each time, or the app turns the file down. A key of his own has to come before others install it: changing it later means uninstalling.
- The forms in `.github/ISSUE_TEMPLATE` show once they are on `main`.

## Known limits

- Updating was tried against made-up answers only: there was no release yet.
- After modes that overlap and end at different times, the catch-up covers the last one's hours.
- A banner can't come before the chat app posts its notification. If "Sent to posted" is the long part, that is the
  network or the chat app being held back to save battery: set WhatsApp and Instagram to Unrestricted battery.
- The first banner after the app starts is rehearsed out of sight, and Android compiles the app's own code while the
  phone charges overnight, so a new install gets a little faster after the first night.
- With several Instagram accounts signed in, a group whose name looks like a username ("goa_plan") is read as a
  one-to-one chat if Instagram doesn't mark it as a group and only one person has written.
- WhatsApp hides phone numbers. A number matches only if it is saved in the phone's contacts and Contacts
  is allowed. Otherwise link them by name or from a recent chat.
- Android can't draw over the lock screen or hide a ringing call.
- A group's row in the shade stays as WhatsApp wrote it. Our banner carries the proper name.
- With the guard off she is still hidden, but the phone's own sound may play first.
- Missed calls are recognised by English wording.
- Dates in messages are found next to a word such as "test" or "deadline", in English and some Hindi in Latin letters. It would rather miss one than make one up.
- After a restart of the phone the app starts by itself once the phone has been unlocked for the first time. Until then Android hands it nothing.
- "At the door" and "Money out" go by wording and app names that were not checked against real notifications.
- Turning the phone while the fingerprint prompt is open cancels it. Tap Unlock again.
- The person editor can't be screenshotted, for anyone, because her name may be typed there.
- Android 15 and later may ask for "Allow restricted settings" for drawing over apps too.

## Defaults chosen

- Contacts are read only when someone is linked by a number, and only the contact that wrote. The looked-up
  number is used for matching, never stored, and only its last two digits reach the debug log.
- Private: no sound until one is chosen for them, only vibration. Text shows after a tap on the animation.
- If she writes in a picked group, the banner says "Someone" wrote it. She is hidden there too only
  if "groups too" is on for her.
- A picked person writing in some other group doesn't ping, unless "groups too" is on.
- Deleting a private contact erases their messages from the vault and nobody else's. Making someone private clears the debug log.
- A "missed calls" notification that includes her is removed whole.
- The same text from the same person within 3 seconds counts as one. Edited messages ping.
- Silent mode and Do Not Disturb win over everything.

## Git

- All work is on one feature branch. The GitHub repository starts empty, so `main` has to be created
  from the first commit before a PR can be opened:
  `git push origin e3c73ba:refs/heads/main`, then push the feature branch, then open the PR.
- If the repository is public, the commit email is visible to everyone.

## When design work resumes

- Open from the last review: Settings looks like any app's, and could show where everyone else's messages go; the
  drawings of the cat, the sloth, the lock and the plugs don't look like one hand; motion has never been judged from a
  recording of a phone.

## Notes for whoever resumes

- Needs Android SDK 36 (`local.properties` with `sdk.dir`) and JDK 17 or 21. Commands are in NOTES.md.
- The release APK is signed with the debug key of the machine that built it. A build from another
  machine won't install over it: uninstall first, which also deletes the contacts and the vault.
- Every commit is authored and committed by Anuj Pandita only, on this branch, never on main.
