package com.anuj.notifguard

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.anuj.notifguard.core.DefaultGuardEngine
import com.anuj.notifguard.data.Crypto
import com.anuj.notifguard.data.KeystoreCrypto
import com.anuj.notifguard.data.RoomGuardRepository
import com.anuj.notifguard.overlay.BannerPresenter
import com.anuj.notifguard.overlay.OverlayBannerPresenter
import com.anuj.notifguard.service.ActionStore
import com.anuj.notifguard.service.Alerter
import com.anuj.notifguard.service.AndroidLockNote
import com.anuj.notifguard.service.AndroidSaveNote
import com.anuj.notifguard.service.AndroidSystemAccess
import com.anuj.notifguard.service.ContactPhones
import com.anuj.notifguard.service.Flight
import com.anuj.notifguard.service.GitHubUpdates
import com.anuj.notifguard.service.GuardProcessor
import com.anuj.notifguard.service.KeptUrgentKeys
import com.anuj.notifguard.service.PingAgain
import com.anuj.notifguard.service.Reminders
import com.anuj.notifguard.service.SoundFiles
import com.anuj.notifguard.service.Updates
import com.anuj.notifguard.ui.screens.dropExports
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class RealAppGraph(
    context: Context,
    crypto: Crypto = KeystoreCrypto(context),
    override val updates: Updates = GitHubUpdates(context),
) : AppGraph {
    private val app = context.applicationContext
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    override val repository = RoomGuardRepository(app, crypto, io)
    override val access = AndroidSystemAccess(app)
    override val banners: BannerPresenter = OverlayBannerPresenter(app)
    val actions = ActionStore(app)
    override val chats: ChatOpener = actions
    override val pings: PingPlayer = Alerter(app)

    val reminders = Reminders(app, repository, ping = { pings.pingDefault() })

    init {
        // What was once written to be shared. Done here and now, before anything can be shared again.
        dropExports(app)
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { runCatching { reminders.follow() } }
        // Copies nobody has any more, from an editor that was never closed.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runCatching { SoundFiles(app).tidy(repository, SoundFiles.DAY) } }
    }

    private val contactPhones = ContactPhones(app)
    private val flight = Flight.of(app)

    val processor = GuardProcessor(
        DefaultGuardEngine(urgentKeys = KeptUrgentKeys(app, crypto)), repository, banners, pings, chats, ::isLocked,
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), io, phonesOf = contactPhones,
        phonesKnown = contactPhones::known, reading = Dispatchers.Default, lockNote = AndroidLockNote(app),
        againAlarm = { PingAgain.setFor(app, it) }, saveNote = AndroidSaveNote(app), trace = { flight.record(it) },
        answer = { contactId, key ->
            // The banner is still on screen, which is what lets the app come forward from here.
            runCatching {
                app.startActivity(
                    Intent(app, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(MainActivity.ANSWER_OF, contactId)
                        .putExtra(MainActivity.ANSWER_KEY, key),
                )
            }
        },
    )

    fun isLocked(): Boolean {
        val keyguard = app.getSystemService(KeyguardManager::class.java)
        return keyguard.isDeviceLocked || keyguard.isKeyguardLocked ||
            !app.getSystemService(PowerManager::class.java).isInteractive
    }
}
