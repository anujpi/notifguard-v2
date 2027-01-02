# How NotifGuard works

Written for someone who knows Java and Spring Boot and is new to Android and Kotlin.
PLAN.md says what was decided and why. This file explains the code that came out of it.

## 1. The app in one minute

There is no server. The whole "backend" runs inside the phone, in the same process as the screens.
Android calls our service each time any app posts a notification. We decide what to do with it,
then act:

```
WhatsApp posts a notification
  -> GuardListenerService   Android calls us                       (like a @RabbitListener method)
  -> RawExtractor           Android's object -> our plain RawNotification      (like a DTO mapper)
  -> GuardProcessor         runs the steps in order                (like an @Service)
  -> DefaultGuardEngine     decides, touches nothing               (pure domain logic)
  -> Decision               "cancel it, vibrate, show a banner, store in vault"
  -> cancelNotification / Alerter / OverlayBannerPresenter / RoomGuardRepository
```

The rule behind the structure: **one class decides, others do**. The engine never touches Android,
so every rule can be tested on a laptop in milliseconds.

## 2. Where things are

| Folder | What | Spring Boot equivalent |
|---|---|---|
| `core/` | Plain Kotlin, no Android at all. Models, parsing, matching, decisions | domain module |
| `app/.../service/` | What Android calls, plus sound and vibration | listeners, integration layer |
| `app/.../data/` | Room database, encryption, repository | entities, repositories |
| `app/.../overlay/` | Banners and her animation, drawn over other apps | no equivalent |
| `app/.../ui/` | The app's own screens | the frontend |
| `RealAppGraph.kt` | Creates and connects every object | `@Configuration` class |

`core` is its own Gradle module on purpose. Its build has no Android dependency, so if someone puts
an Android import in the engine, it doesn't compile.

## 3. Spring Boot to Android

| You know | Here |
|---|---|
| `main()` + `SpringApplication.run` | None. Android starts the process when the app is opened **or** when a notification arrives, and creates `GuardApp` first |
| `application.yml` | `AndroidManifest.xml` lists the parts and permissions; `build.gradle.kts` holds versions |
| `ApplicationContext` | Android's `Context` is a different thing: a handle to the system. The closest to Spring's is our `AppGraph` |
| `@Autowired`, `@Bean` | Constructor calls, written by hand in `RealAppGraph` |
| `@RestController` | None. A button calls a function |
| Hibernate / Spring Data JPA | Room |
| `@Transactional` | `db.withTransaction { }` |
| `@Async`, thread pools | Coroutines |
| Polling or WebSocket to refresh a page | `Flow`: the query pushes a new list each time the table changes |
| `@SpringBootTest` | Robolectric: Android's classes running on the JVM |
| H2 in tests | A real SQLite file through Robolectric |

### Kotlin you will meet

- `val` is `final`, `var` is not. `String?` may be null, `String` can't be.
- `data class Contact(...)` is a Java `record`, plus `copy(name = "x")` to get a changed copy.
- `a?.b ?: c` means "a.b, or c when something was null".
- `suspend fun` can pause without blocking its thread. You write it like blocking code.
- `sealed interface Banner` is Java's `sealed`: Person, Group and Private are the only kinds.
- `by lazy { }` builds the value the first time someone reads it.
- `runCatching { }` is a try/catch that returns a result.

## 4. Wiring: dependency injection without Spring

Spring scans for classes and joins them for you. Here it is a normal constructor, in
`RealAppGraph.kt`, shortened:

```kotlin
class RealAppGraph(context: Context, crypto: Crypto = KeystoreCrypto(context)) : AppGraph {
    override val repository = RoomGuardRepository(app, crypto, io)
    override val banners = OverlayBannerPresenter(app)
    override val pings = Alerter(app)
    val processor = GuardProcessor(DefaultGuardEngine(), repository, banners, pings, chats, ::isLocked, ...)
}
```

`GuardApp` holds the one instance, so everything in it is a singleton, like default Spring beans.

Why the service and the screens don't get theirs through a constructor: Android creates
`GuardListenerService` and `MainActivity` itself, so we can't pass arguments. They ask for the graph:
`(application as GuardApp).graph`.

Tests swap parts by passing something else. `FakeAppGraph` gives the screens an in-memory
repository. That is `@MockBean`, minus the framework. Hilt is Android's Spring-like DI; with about
ten objects, it would have added more code than it removed.

## 5. Database: Room compared with JPA

Room is closer to Spring Data with only `@Query` native SQL than to Hibernate. All of it is in
`data/GuardDatabase.kt`.

```kotlin
@Entity(tableName = "messages", indices = [Index("hash", unique = true), Index("box", "time")])
class MessageRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val hash: String, val box: String, ...)

@Dao
interface GuardDao {
    @Query("SELECT * FROM messages WHERE box = :box ORDER BY time DESC, id DESC")
    fun messages(box: String): Flow<List<MessageRow>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessages(rows: List<MessageRow>)
}
```

| JPA | Room |
|---|---|
| `findByBoxOrderByTimeDesc` written for you | No derived queries. You write the SQL |
| Bad query fails at startup or at runtime | Bad SQL, or a wrong column name, **fails the build** |
| Implementation is a runtime proxy | KSP generates a real class during the build |
| Persistence context, dirty checking | None. Changing an object changes nothing until you call an update |
| `@OneToMany`, lazy loading | None. Join or query yourself |
| `save()` | `@Upsert` |
| `ddl-auto`, Flyway | `version = 3`. When a table changes, raise it and write a `Migration` |

Queries worth reading, because JPA would have hidden them:

- `trimMessages` deletes everything except the newest N rows, so the inbox can't grow forever.
- `markRead` uses `(:contactId IS NULL OR contactId = :contactId)` for an optional filter.
- `insertMessages` ignores a row whose `hash` exists. That is how the same message is stored once.

**Five tables**: `contacts`, `messages`, `seen` (people who wrote lately, for tap-to-link), `habits` (how often he opens or answers a
chat he hasn't picked) and `debug`. `messages.box` is INBOX, QUIET, VAULT, or NOTE for shared text to be reminded of. `due` and `remind` say when. Settings are one JSON string in
`SharedPreferences`, a small key-value file.

**Encryption.** Names, texts and handles are turned into JSON, encrypted with AES-256-GCM, and saved
in the `data` column. App name, time, box and read state stay readable, because SQL has to sort and
filter on them. That is why there is no `WHERE name = ...`: the app decrypts and compares in Kotlin.
The AES key is random and itself encrypted by a key inside Android's Keystore, which never hands
that key out. `hash` is an HMAC, so duplicates are found without storing what they say.

**Damage.** `Damage` keeps a small marker outside the database: a hash of the key and a few yes or no. If the key, the database or the settings are
not what it says, the repository is `damaged`; with nobody left to read it is `locked` too, and the guard mutes nobody.

`RoomGuardRepository` sits on top, and the rest of the app only knows the `GuardRepository`
interface.

## 6. What Android starts and stops

In Spring, your app lives until you stop it. Android may kill the process at any time and start it
again when needed. Four parts matter:

- **`GuardApp`**: created first, each time the process starts.
- **`GuardListenerService`**: extends `NotificationListenerService`. Once you allow *Notification
  access*, Android connects to it and keeps it running, even with the app closed.
  - `onListenerConnected`: asks Android to mute all notification sounds, then goes over what is
    already in the shade, without pinging.
  - `onNotificationPosted`: a notification arrived.
  - `onNotificationRemoved`: one went away.
  - `onListenerDisconnected`: asks to be connected again.
- **`MainActivity`**: the window with our screens. The guard works without it.
- **`GuardTileService`**: the on/off tile in quick settings.
- **`ModeTileService`**: starts the last mode or ends the one that is on.
- **`DueAlarm`**: wakes `Reminders` for the next due date or "Remind me".
- **`Watchdog`**: looks whether Android still has the listener bound, and gets it back or says that it has stopped.

Samsung puts apps to sleep to save battery, so setup asks for unrestricted battery and the
"Never sleeping apps" list.

**Threads.** Android has one main thread that draws and receives callbacks. Block it and the phone
stutters. `GuardProcessor` decides on the main thread, in arrival order, because that takes little
time and hiding her must not wait. Everything that writes to disk goes into a queue (`Channel`)
and one background worker runs it, like a single-thread `ExecutorService`.

## 7. One notification, start to finish

Rahul, a picked person, writes in WhatsApp.

1. **`GuardListenerService.onNotificationPosted`** gets Android's object. The work is wrapped in
   `runCatching`: a crash here would disconnect the service and let everything through.
2. **`RawExtractor`** copies what matters into a `RawNotification`: title, text, the list of
   messages, sender, chat id, group flag. Nothing after this step knows Android.
3. **`GuardProcessor.process`** checks that contacts are loaded. If not, it waits in line, because
   without contacts nobody would count as private.
4. **`DefaultNotificationParser`** works out what it is: one-to-one chat, group, "5 messages from
   3 chats" summary, missed call, ringing call, or something else.
5. **`DefaultIdentityMatcher`** compares it with your contacts. A chat id counts more than a phone
   number, and that more than a name. Names must match whole, so "Ana" never matches "Anand".
6. **`MessageDeduper`** drops messages already handled. WhatsApp sends the old ones along with each
   new one, so without this you'd get pinged for them again.
7. **`DefaultGuardEngine.decide`** returns a `Decision`: keep in the shade, ping as picked, show a
   banner, store in the inbox.
8. **`GuardProcessor`** carries it out: `Alerter` plays Rahul's sound, unless the phone is on silent
   or Do Not Disturb. `OverlayBannerPresenter` shows the banner. The message was queued for Room before that; `Keeping` tries a failed write again.
9. **The inbox**, if open, updates itself. It watches the query's `Flow`; nobody tells it to reload.

If it was **the private person**, step 7 says cancel, vibrate (with a sound, if he chose one for them), animate, store in the vault, and the
shade is cleared before anything else happens. If the phone is locked, there is the vibration and a note
on the lock screen that says "Private message" and not from whom (`LockNote`), and the animation plays after unlock. If it was **a stranger**, the message goes to the quiet box
and nothing makes a sound.

## 8. How each goal was reached

| Goal | How | Where |
|---|---|---|
| Only my people ping | Ask Android to mute all notification sounds (`HINT_HOST_DISABLE_NOTIFICATION_EFFECTS`), then play our own for picked people. That mute takes the whole notification kind, whoever plays it, so ours are a ring sound (`pingAudio`) and a request-to-talk vibration. If our service dies, Android brings the normal sounds back | `GuardListenerService.silence`, `Alerter` |
| One person, many apps | A `Contact` has many `Handle`s: app + type + value. You link them by tapping a recent sender | `Model.kt`, `DefaultIdentityMatcher`, `LinkSheet` |
| Groups by their real name | Our own banner shows group, sender and text. Android doesn't let us edit WhatsApp's row in the shade | `Banner.Group`, `CapsuleBanner` |
| Hide one person | Cancel at once, keep the text in the encrypted vault, open it with fingerprint or PIN. Screens and overlays with her on them can't be screenshotted (`FLAG_SECURE`) | `DefaultGuardEngine`, `VaultLock`, `PrivateMentions` |
| Not leak her by accident | Summaries naming her go too, the debug log masks her, old messages move to the vault when you mark her private | `Redactor`, `hideHistory` |
| Her animation | A see-through window above other apps. Each frame is drawn by hand on a canvas from one number, how far through it is | `PlugIn`, `Wind`, `Draw` |
| Touches still reach the app below | The animation runs in a window that takes no touches. Only the small piece of cord it leaves by the camera can be tapped | `OverlayBannerPresenter` |

## 9. The screens

They are written in Jetpack Compose. There is no HTML or XML: a screen is a function that takes
state and describes what to show. When the state changes, Compose calls it again and updates what
differs. If you've seen React, it's that idea.

```kotlin
val stored by remember(graph) { graph.repository.messages(Box.INBOX) }.collectAsStateWithLifecycle(null)
```

This line, from `InboxScreen.kt`, connects the database to the screen. `ui/theme` has colours and fonts, `ui/components`
the shared pieces such as cords, plugs and switches, `ui/screens` one file per screen, and `NotifGuardApp.kt` the
routes between them.

## 10. Tests

```
./gradlew :core:test                    # the rules, seconds
./gradlew :app:testDebugUnitTest        # Android parts on the JVM, about a minute
./gradlew :app:assembleRelease          # app/build/outputs/apk/release/app-release.apk
```

- `ContactPhones` turns the contact link WhatsApp sends into phone numbers; its chat id, `...@lid`, holds none.
  `ContactLinkTest` and `ContactPhonesTest` replay that shape.
- `core` tests feed in notifications shaped like WhatsApp, Instagram and phone ones and check the
  decision.
- `app` tests build real Android notifications and check what happened: cancelled? pinged? stored where?
- `EndToEndTest` uses the real wiring. Only the encryption key is fake, because the Keystore
  exists only on a phone.
- Screenshot tests write every screen to `app/build/screenshots/`.

**Turning a bug on your phone into a test.** With Settings > Debug log on, each notification is kept with what was
done about it. Open the log and tap **Share for testing** (all entries, or one from its page): every name, number, id
and word is swapped for a made-up one of the same shape, the same one wherever it appears, private people included.
Put the file in `core/src/test/resources/samples/` and it replays as it is; change `expect` where the app got it wrong.
Entries recorded before this button existed have no such copy, and what was masked in them can't be brought back.

A sample is a notification plus `cases`: who is picked or private, and the expected reason, shade, sound, banner, box
and person. **Copy JSON** and **Share all** give the log as it reads on screen, where only private people are masked,
so read those before committing them.

`SelfTest` is the proof he can run on the phone: pure logic, with `ProofBench` for the phone and a fake one in tests. `Flight` writes down faults,
the kind of error and our own lines only, never what a message said.

## 11. If you want to change something

| Change | Start at |
|---|---|
| A rule about who pings or hides | `DefaultGuardEngine.decide`, then a test in `core` |
| An app whose notifications are read wrong | `DefaultNotificationParser`, with an exported sample |
| A new field on a contact | `Contact` in `Model.kt`, with a default value. It lives in the encrypted JSON, so no migration |
| Anything over the internet | `Updates.kt`, the only file that uses it. It asks GitHub and nobody else |
| A new column or table | `GuardDatabase.kt`: raise `version`, add a `Migration` |
| How anything looks or is worded | Read DESIGN.md first |
| Colours, fonts | `ui/theme/Theme.kt` |
| Her animations | `overlay/PlugIn.kt`, `Wind.kt`, `Draw.kt` |
| How everyone else arrives (Marble, Cat, Sloth) | timing in `overlay/Act.kt`, the animals in `overlay/Creatures.kt`; for private people `overlay/Lone.kt` |
