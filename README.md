<div align="center">

<img src="docs/images/icon.png" width="96" alt="">

# Raku

**Only the people you pick can make your phone ring. Everyone else waits, and nothing is lost.**

[![Tests](https://github.com/anujpi/raku-android/actions/workflows/tests.yml/badge.svg?branch=main)](https://github.com/anujpi/raku-android/actions/workflows/tests.yml)
[![Release](https://img.shields.io/github/v/release/anujpi/raku-android?label=release&color=0F5240)](https://github.com/anujpi/raku-android/releases/latest)
![Android 10+](https://img.shields.io/badge/Android-10%2B-0F5240)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF)

[Download](https://github.com/anujpi/raku-android/releases/latest) · [What's new](CHANGELOG.md) · [Report a bug](https://github.com/anujpi/raku-android/issues/new/choose)

<img src="docs/images/banner.png" width="460" alt="A banner from Rahul on WhatsApp, with a cord plugged into the camera hole">

</div>

Do Not Disturb works by app. People don't: the group with 200 unread messages and the friend waiting for you outside are both WhatsApp.
Raku works by person. Plug in the few who matter, across all their apps, and the rest goes quiet. It used to be called NotifGuard.

> **Early days.** It is built around a Samsung phone and tested most on WhatsApp and Instagram. Other phones and apps should work; if yours doesn't,
> [say so](https://github.com/anujpi/raku-android/issues/new/choose).

<table>
<tr>
<td><img src="docs/images/home.png" alt="Home: three chats plugged in"></td>
<td><img src="docs/images/inbox.png" alt="Inbox: what the picked people wrote"></td>
<td><img src="docs/images/quiet-box.png" alt="Quiet box: what was held back, by app"></td>
</tr>
<tr>
<td align="center">Who can reach you</td>
<td align="center">What they wrote</td>
<td align="center">What was held back</td>
</tr>
<tr>
<td><img src="docs/images/catch-up.png" alt="Catch-up: one line a chat after a lecture"></td>
<td><img src="docs/images/modes.png" alt="Modes: lecture, exam and sleep"></td>
<td><img src="docs/images/settings.png" alt="Settings: where everyone else goes"></td>
</tr>
<tr>
<td align="center">Catching up afterwards</td>
<td align="center">Lecture, exam, sleep</td>
<td align="center">Where the rest goes</td>
</tr>
</table>

## What it does

**The people you pick**
- One person across WhatsApp, Instagram, Telegram, SMS and calls, by name, number, username or a recent chat. Groups too.
- Each with their own sound, vibration, colour and banner. Reply from the banner, Home or the Inbox.
- Ping again if you miss it, and ring out loud if they call twice, even on silent.

**Everyone else**
- Silent: left in the shade, or moved to the Quiet box. You can choose app by app.
- What can't wait can still get through, if you switch it on: your own words, one-time codes, someone who keeps trying, a delivery at the door.

**Private people**
- Gone from the shade, and kept in a vault behind your fingerprint or PIN. On screen there is a small animation at the camera, with no name;
  the words come with a tap. Unread ones leave a first letter and a count in the shade, and the lock screen says only "Private message". Both can be switched off.

<img src="docs/images/private.png" width="720" alt="The private animation: a cord that plugs into the camera hole">

**Staying on top of it**
- Lecture, Exam and Sleep modes, by a tap, a tile or a timetable. Afterwards one sheet says who wrote, questions and urgent ones first.
- Exam dates and deadlines in messages are found, and you are reminded of them.
- Search, quick replies, and a backup file locked with a password.

## Your messages stay on your phone

There is no server, no account, no ads and no analytics.

- **Bank messages and codes are never kept.** Notifications of the bank and UPI apps it knows aren't read at all, and from Android 12 on Raku asks Android not to send them. For a text from
  a business, such as `VM-HDFCBK`, it looks at the sender and nothing else, and the same goes for mail from a bank. A code that comes another way is recognised and never saved, unless someone you picked wrote it.
- Names and messages are stored **encrypted**, with a key held by Android's keystore.
- The internet is used for **one thing**: asking GitHub whether there is a new version, and downloading it if you say so. GitHub sees your internet address, as any site
  does, and nothing about your people, messages or phone is sent. It looks once a day when you open the app, and you can switch that off. All of it is in
  [`Updates.kt`](app/src/main/kotlin/com/anuj/notifguard/service/Updates.kt).
- An update is offered for install only if it is signed with the same key as the app you have.
- The debug log is off until you switch it on, goes after 7 days, and never leaves the phone unless you share it.

[SECURITY.md](SECURITY.md) says exactly what is read and kept, what this can't protect you from, and how to report a problem.

## Permissions

| Permission | Why | |
|---|---|---|
| Notification access | To read who a notification is from and silence it | Needed |
| Display over other apps | Banners and the private animation | For banners |
| Notifications | Raku's own: unread private messages, reminders, warnings | Recommended |
| Unrestricted battery | So that Android doesn't stop it | Recommended |
| Contacts | Matching people by number. Only the contact who wrote is looked up | Optional |
| Alarms and reminders | "Ping again" on time while the phone sleeps | Optional |
| Fingerprint or PIN | Opening the vault | For private people |
| Install apps | Updates from inside the app | Optional |
| Vibrate, start after a restart, internet | As they say. Internet is for updates only, see above | Given at install |

## Install

1. On the phone, download `raku-v….apk` from the [latest release](https://github.com/anujpi/raku-android/releases/latest) and open it. Android asks you to allow installs from your browser.
   On a Samsung that refuses, turn off **Auto Blocker** under Security and privacy.
2. Follow the setup. If Android won't give notification access, open App info, ⋮, **Allow restricted settings**, and try again. The entry appears after the first refusal.
3. Turn off **Pop-up** in WhatsApp's and Instagram's notification settings, or you see two banners.

**Blocked by Play Protect?** In India and some other countries it stops apps with notification access that were downloaded in a browser, whatever they do with it. Two ways around it:

- **From a computer**, which leaves Play Protect on: switch on USB debugging under Developer options, connect the phone and run `adb install raku-v….apk` with Android's
  [platform tools](https://developer.android.com/tools/releases/platform-tools). Switch USB debugging off afterwards.
- **On the phone**: Play Store, your picture, Play Protect, ⚙, turn off **Scan apps with Play Protect**, install Raku, and **turn it back on right away**. It protects you from everything else.
  Check the file's SHA-256 first.

Needs Android 10 or later. After that, Raku says when there is a new version.

Want to be sure of the file? Each release lists its SHA-256 and that of the signing certificate.

## Something wrong?

[Open an issue](https://github.com/anujpi/raku-android/issues/new/choose). In the app, **Settings, Updates and feedback** has the line about your phone to paste in.

If a notification was handled wrongly, a test file helps the most: turn on **Settings, Debug log, Record notifications**, let it happen again, open that entry and
tap **Share for testing**. It swaps names, numbers and words for made-up ones. Look through it first, because issues are public. Never attach "Share all" or "Copy JSON":
messages are readable in those.

## Build it yourself

JDK 17 or later and Android SDK 36.

```sh
./gradlew :core:test :app:testDebugUnitTest   # over 1,000 tests, no phone needed
./gradlew :app:assembleRelease                # app/build/outputs/apk/release/app-release.apk
```

Your build is signed with your own debug key, so it doesn't install over a release. `:core` decides what happens to a notification, in plain Kotlin; `:app` is Android and the screens.

| | |
|---|---|
| [How it works](docs/NOTES.md) | A walk through the code |
| [Plan](docs/PLAN.md) | What was decided, and why |
| [Design](docs/DESIGN.md) | How it looks, and the rules behind it |
| [Status](docs/STATUS.md) | What to check on a phone, and known limits |
| [Releasing](docs/RELEASING.md) | How a version goes out |

## What's next

- More phones and chat apps, going by the test files people send.
- Missed calls read in more languages.

Ideas are welcome: [tell me yours](https://github.com/anujpi/raku-android/issues/new/choose).
