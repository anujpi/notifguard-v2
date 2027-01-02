# Changelog

What changed for whoever uses the app. Every release is on the [releases page](https://github.com/anujpi/notifguard-v2/releases); versions before 1.5.1 were not published.
Older and smaller steps are in [docs/STATUS.md](docs/STATUS.md).

## 1.5.1 (2027-01-02)

**NotifGuard is now called Raku.**

The first public release, signed with its own key. Otherwise the same as 1.5.0, but Home opens with a little less work.

Coming from an earlier build: this one can't install over it. Use Settings, Save and bring back, then uninstall, install this one and bring it back. People and settings return; messages don't.

## 1.5.0 (2027-01-02)

- **Starts by itself** after the phone restarts, once it is unlocked.
- **Catch up**: when a mode ends, one line for each chat that waited, questions and urgent ones first. The Quiet box offers it too.
- **Who to pick**: a chat you open often is suggested. Private people never are.
- **Updates and feedback**: new versions from GitHub, checked for the right key before they are installed, and a way to report what doesn't work.
- New permissions: start after a restart, internet (updates only), install apps.

## 1.4.1 (2027-01-02)

- Fixed: pings could not be heard or felt while the guard was on.
- The debug log says what came of each sound, and why there was none.

## 1.4.0 (2027-01-02)

- **Due**: exam dates and deadlines found in messages, with reminders.
- **Modes**: Lecture, Exam and Sleep, by a tap, a tile or a timetable.
- **A sound for each person**, and **Ring if they call twice**, even on silent.
- **Remind me** about a message, and **Prove it on this phone** to see that everything works.
- Adding someone takes two taps.
- Fixed: two watched people in one group, lost messages when saving failed, damaged data that looked like a fresh app, and other apps' alarms losing their sound.

## 1.3.2 (2027-01-02)

- Fixed: a private animation that Android never drew is put up once more.

## 1.3.1 (2027-01-02)

- Fixed: banners came as a plain plate when the phone's animations were off.

## 1.3.0 (2027-01-02)

- Reply on a banner. The Inbox starts with what is new, then goes by day.
- Fixed: what somebody wrote before they were made private is now in the vault.

## 1.2.0 (2027-01-01)

- Raku notices when Android has stopped it, and starts again or says so.
- **Save and bring back**: people and settings in a file locked with a password.
- **Someone keeps trying** and **One-time codes** can get through.

## 1.1 (2027-01-01)

Twenty-four small versions, among them: the vault for several private people, replies from inside the app, the Quiet box, a wire for each app, words that get through, ping again, search,
quick replies and pulling the plugs by hand.

## 1.0 (2026-12-31)

- Pick people and groups; only they ping. Banners, one private person, and a debug log.
