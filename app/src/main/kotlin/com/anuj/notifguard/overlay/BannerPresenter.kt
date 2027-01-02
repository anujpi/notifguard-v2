package com.anuj.notifguard.overlay

import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.PrivateReveal
import com.anuj.notifguard.ui.theme.CordColors
import com.anuj.notifguard.ui.theme.WhiteCord
import com.anuj.notifguard.ui.theme.cord
import kotlinx.coroutines.Deferred

/**
 * Answering from the banner. [ready] is asked when it is pulled open and again on the tap, never as it is built: the
 * chat is filed only after the banner has been asked for. [open] leads to where he types, in the app.
 */
class Answering(val ready: () -> Boolean, val open: () -> Unit)

/** What to show at the top of the screen. [onOpen] opens the original chat. */
sealed interface Banner {
    val contact: Contact
    val onOpen: () -> Unit

    /** The cord it hangs on. Somebody he didn't pick, who has an id below zero, has no colour: white, as the Inbox draws them. */
    val cord: CordColors get() = if (contact.id < 0) WhiteCord else contact.aura.cord

    /** Asked for from the editor: plays its whole animation every time, over the sample before it. */
    val sample: Boolean get() = false

    data class Person(
        override val contact: Contact,
        val appLabel: String,
        val text: String,
        override val onOpen: () -> Unit,
        override val sample: Boolean = false,
        val answer: Answering? = null,
    ) : Banner

    /** [groupName] is the group's real name; [senderName] wrote [text]. */
    data class Group(
        override val contact: Contact,
        val groupName: String,
        val senderName: String,
        val appLabel: String,
        val text: String,
        override val onOpen: () -> Unit,
        override val sample: Boolean = false,
        val answer: Answering? = null,
    ) : Banner

    /** [count] messages waiting; more than one after an unlock. */
    data class Private(
        override val contact: Contact,
        val text: String,
        val count: Int,
        val reveal: PrivateReveal,
        override val sample: Boolean = false,
        override val onOpen: () -> Unit,
    ) : Banner
}

interface BannerPresenter {
    val canDraw: Boolean

    /** Safe from any thread. Queues behind the current banner; the same contact's banner is updated in place. */
    fun show(banner: Banner)
    fun dismissAll()

    /** The words of [contactId]'s message have come, where the banner could only say [instead]. It changes in place, if it is still up. */
    fun reword(contactId: Long, instead: String, text: String) {}

    /** [back] gets each private banner that the screen went off on before he had opened it. */
    fun handBack(back: (Banner.Private) -> Unit) {}

    /** Does the slow first-time work of drawing banners for [contacts] before a message needs it. */
    fun warm(contacts: List<Contact>) {}

    /** Milliseconds from [show] until the phone had the picture, or null if the last [show] opened nothing. Asked once per [show]. */
    fun takeFirstFrame(): Deferred<Long>? = null

    /** How the private animation of the last [show] went, in words for the debug log; null if it opened none. Asked once per [show]. */
    fun takeAnimation(): Deferred<String>? = null

    /** For the debug log: the phone's animation speed, when it is not the usual one. */
    fun motion(): String = ""
}
