# Security

Raku has one of the most powerful accesses Android gives: it sees your notifications. This page says what it does with that, and what it can't promise.

## Report a problem

Please don't open a public issue for something others could misuse. Use [Report a vulnerability](https://github.com/anujpi/raku-android/security/advisories/new), which only the
maintainer sees. Say what you did, what happened, and the version (Settings, Updates and feedback). This is a one-person project: fixes come as a new release, and only the latest version gets them.

## What Raku reads, keeps and never keeps

| | Read | Kept |
|---|---|---|
| Bank and UPI apps it knows | **Never**, not even the title. On Android 12 and later it also asks Android, once, not to send them at all. "Bank apps" under "What else gets through" says if one still gets in | Nothing |
| Texts from a business or short number, such as `VM-HDFCBK`, `HDFC Bank` or `56161`, in an SMS app Raku knows, Truecaller or the phone's own SMS app | The sender only | Nothing |
| Mail from a bank or payment service, such as `HDFC Bank` or `alerts@hdfcbank.net` | The sender only | Nothing |
| A one-time code that comes another way, such as WhatsApp or the subject of a mail | In memory, to recognise it | Nothing, unless someone you picked or made private wrote it, or it is in a group you picked |
| A bank message in a chat app, when the sender is called like a bank or it is written as only a bank writes | In memory, to recognise it | Nothing, with the same exceptions |
| People you picked | Yes | Inbox, encrypted |
| Private people | Yes | Vault, encrypted, behind your fingerprint or PIN |
| Everyone else | Yes | Quiet box, encrypted, the last 1,000 messages |
| The debug log, if you switch it on | Yes | Encrypted, for 7 days. Codes and bank messages are blanked |

If you pick a bank, or a business number, yourself, it is treated like anybody you picked. So is a person whose name looks like a bank's, once you add them.

Backup files hold people and settings, never messages. Codes and bank messages that versions before 1.5.2 kept are deleted when 1.5.2 first starts.

### What that does not mean

- **Recognising a code is guesswork.** Raku looks for a word for it with a number close by, in English, Hindi and Marathi. A code on its own, in a picture, or worded in some new way is a message like any
  other, and can be in the Quiet box. So can a friend's message about money.
- Android hands a whole notification to an app with notification access. For a text or mail from a bank, "the sender only" means that Raku's code looks at nothing else, and a test fails if it does.
  It is not a wall built by Android. Only blocking the app in Android's own settings is: **Notification access, Raku**, and switch off the app. Do that for your SMS or
  mail app if you want Raku to see nothing in it; people who write there then can't ring either, and your words aren't looked for.
- When your SMS or mail app puts several messages into one notification, Raku looks through its lines in memory, to find private people in it. Bank lines in it are never kept.
- Android 15 hides the codes it recognises from apps like Raku. Raku never asks for the permission that lifts this. Android doesn't recognise every code.
- Bank apps, and banks that send mail, are known by a list. One that isn't on it is caught by its words, if they look like a bank's. Block it in Android's settings to be sure, and
  [tell us its name](https://github.com/anujpi/raku-android/issues/new/choose).
- Promotional texts, whose sender ends in `-P`, are treated like any other.

## Who somebody is

- Raku knows people by what a notification shows. Where an app gives each chat an id, and you linked the chat, a different id with the same name is marked as "a chat you didn't link". Where there is no id,
  or you added someone by name only, **anyone with that name looks the same**. Link the chat, and check in the app itself before you send money or a code.
- An app that came with the phone or from a store that did is taken for what its name says. Any other, such as one installed from a file, can only show people whose chat in it you linked.
- For private people it is the other way round: when in doubt, Raku hides. So somebody who uses their name can have a message of their own hidden.
- Instagram shows names only, and they change. Raku remembers up to five accounts that came with the name you linked, and hides them all.

## The internet

One thing only: asking GitHub whether there is a new version, and downloading it if you say so. Two tests hold it to that: one goes through every class of Raku's, the other
through the finished APK with all its libraries before it is published, and both stop if anything else can open a connection. Links you tap open in your browser or WhatsApp.

An update is installed only if it has the same package name, is signed with the same key and is newer.

## Encryption, and its limits

Messages, names and people are encrypted with AES-256-GCM, and the key is held by Android's keystore. Nothing goes into Android's cloud backup.

- **The vault's lock is a door, not a second key.** Raku has to put messages into the vault while the phone is locked, so it can use the key without your fingerprint. On a rooted
  phone, or one somebody has broken into, the vault can be read.
- When a message came, in which app and in which box, is not encrypted in the database.
- A backup file is as strong as its password. Use a long one.
- Whoever holds your unlocked phone can see the Inbox, the Quiet box and the debug log.

## Permissions it will not ask for

Reading SMS, the microphone, the camera, accessibility, and Android's permission for sensitive notifications.
