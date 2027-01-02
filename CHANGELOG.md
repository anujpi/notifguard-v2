# Changelog

What changed for whoever uses the app. Every release is on the [releases page](https://github.com/anujpi/raku-android/releases); versions before 1.5.1 were not published.
Older and smaller steps are in [docs/STATUS.md](docs/STATUS.md).

## 1.5.2 (2027-01-02)

A security review of the whole app, and everything it found that could be fixed.

### Security

- **Raku no longer reads your bank.** Bank and UPI apps aren't read at all, and from Android 12 on Raku asks Android not to send them. Texts from a business, such as `VM-HDFCBK`, are known by their sender and nothing else is looked at, and so is mail from a bank.
- **Codes and bank messages are never kept**, wherever they come from, unless someone you picked wrote them. What older versions kept in the Quiet box is **deleted** when this one first starts, and so is the debug log.
- **Codes are recognised in far more shapes**: with spaces or dashes, with letters, in Hindi and Marathi, in a title, or sent one message after the words for them. The lists of recent senders and of who to pick hold none either, and old ones are cleaned out.
- **Banks are recognised in far more places**: on WhatsApp, in Truecaller, in the phone's own SMS app whichever it is, and however the sender is spelled.
- Another app can no longer freeze or crash Raku, fill its boxes so that new messages are lost, or pose as someone you picked. An app that borrows the name of one Raku knows, and didn't come from a store, isn't taken for it.
- **A stranger with the name of someone you picked** is marked "a chat you didn't link", with no reply box, and can't ring on silent.
- In a group, nobody can keep other people's messages out of the Inbox, or hide the group by taking a private person's name.
- A backup file from somebody else can't make Raku connect anywhere, switch on the debug log, have a bank's messages kept, or fill Raku with words and times.
- Messages of a private person can't be left behind, out of sight, when you change or delete them.
- The tiles ask you to unlock the phone first.
- Backup files are harder to guess, and too simple passwords are refused. Old files still open.
- The debug log goes after 7 days, and when you switch it off. Your words and quick answers are encrypted too.
- Two tests make sure that the update check is all that can reach the internet. [SECURITY.md](SECURITY.md) says what is read, what is kept and what Raku can't protect you from.

### Features

- **Erase messages** for one private person, in the vault.
- "Bank apps" under "What else gets through" says whether one can still reach Raku, and opens Android's page to block it.

### Fixes

- A private person whose name looks like a bank's, such as "Neha Kotak", is hidden in mail and SMS like any other.
- Two people who write the same in the same second are both heard.
- Someone made private by number alone no longer shows by name in older group messages.
- The app follows the project's new address on GitHub.
- The README says what to do when Play Protect blocks the install.

**What changes for you**

- "Money out" and "One-time codes" can't see what a bank's text says any more, so with either on, every text from a business pings, except adverts.
- Bringing back a backup leaves out banks and business senders, and says how many. Pick them again if you want them.
- When someone you picked gets a new account, link the new chat to answer there from Raku.
- A notification with more words than Raku reads stays in the shade, even with "Tuck away" on.
- A bank app that Android blocks shows its notifications without a sound. Due dates and search no longer include bank messages.
- Mail from a bank stays in the shade without a ping, also when it has one of your words in it.
- Someone you picked by name alone is only recognised in chat, phone, SMS and mail apps Raku knows. For any other app, link their chat once.
- Someone who stops being private has their vault moved to the Inbox, which holds the newest 2,000 messages. Raku asks first.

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
