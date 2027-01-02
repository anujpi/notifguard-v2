package com.anuj.notifguard.overlay

/**
 * One banner on screen, the rest waiting. Another message from someone already in line updates
 * their entry instead of queuing; past [capacity] the newest waiting entry is replaced, though never a private one.
 */
class BannerQueue(private val capacity: Int = 5) {
    /** [id] stays the same across updates, so the UI changes in place. */
    data class Entry(val id: Long, val banner: Banner, val count: Int)

    private val waiting = ArrayDeque<Entry>()
    private var nextId = 0L
    private var leaving = false

    var current: Entry? = null
        private set
    val waitingCount: Int get() = waiting.size
    val pending: List<Entry> get() = waiting.toList()

    fun offer(banner: Banner) {
        val shown = current
        // Once it is on its way out, an update would vanish with it; show it as a new one instead.
        if (shown != null && !leaving && shown.banner.sameSource(banner)) {
            current = shown.merge(banner)
            return
        }
        val queued = waiting.indexOfFirst { it.banner.sameSource(banner) }
        when {
            queued >= 0 -> waiting[queued] = waiting[queued].merge(banner)
            shown == null -> current = entry(banner)
            waiting.size < capacity -> line(entry(banner))
            else -> {
                val victim = waiting.indexOfLast { it.banner !is Banner.Private }
                if (victim >= 0) waiting.removeAt(victim)
                if (victim >= 0 || banner is Banner.Private) line(entry(banner))
            }
        }
    }

    /** Private people go before everyone else, in the order they wrote. */
    private fun line(entry: Entry) {
        if (entry.banner is Banner.Private) waiting.add(waiting.count { it.banner is Banner.Private }, entry) else waiting.addLast(entry)
    }

    /** Puts a waiting private banner on screen at once. The one it takes over from is next. */
    fun yieldToPrivate(): Boolean {
        val shown = current ?: return false
        if (leaving || shown.banner is Banner.Private || waiting.firstOrNull()?.banner !is Banner.Private) return false
        current = waiting.removeFirst()
        if (!shown.banner.sample) waiting.add(waiting.count { it.banner is Banner.Private }, shown)
        return true
    }

    /** The banner on screen, as if it had just come: nothing meant for its last showing ends this one. */
    fun again() {
        val shown = current ?: return
        if (!leaving) current = shown.copy(id = ++nextId)
    }

    /** Puts [banner] where the one on screen is. */
    fun replace(banner: Banner) {
        leaving = false
        current = entry(banner)
    }

    /** Puts [text] where a banner of [contactId] only says [instead]. */
    fun reword(contactId: Long, instead: String, text: String) {
        fun Entry.reworded(): Entry {
            val b = banner
            return if (b is Banner.Private && b.contact.id == contactId && b.text == instead) copy(banner = b.copy(text = text))
            else if (b is Banner.Person && b.contact.id == contactId && b.text == instead) copy(banner = b.copy(text = text)) else this
        }
        current = current?.reworded()
        for (i in waiting.indices) waiting[i] = waiting[i].reworded()
    }

    /** The banner on screen has begun to retract. */
    fun leaving(id: Long) {
        if (current?.id == id) leaving = true
    }

    /** Private banners still to be looked at: those in line, and the one on screen unless it is [opened] or on its way out. */
    fun unseen(opened: Boolean): List<Banner.Private> = (listOfNotNull(current?.takeIf { !opened && !leaving }) + waiting)
        .mapNotNull { entry -> (entry.banner as? Banner.Private)?.takeIf { !it.sample }?.copy(count = entry.count) }

    fun advance(): Entry? {
        leaving = false
        current = waiting.removeFirstOrNull()
        return current
    }

    fun clear() {
        waiting.clear()
        leaving = false
        current = null
    }

    private fun entry(banner: Banner) = Entry(++nextId, banner, banner.messages)

    private fun Entry.merge(update: Banner): Entry {
        val total = count + update.messages
        val shown = banner
        // One with no words only adds to the count: the words and the way in that are there stay.
        val next = if (update is Banner.Private && update.text.isEmpty() && shown is Banner.Private) shown else update
        return copy(banner = if (next is Banner.Private) next.copy(count = total) else next, count = total)
    }

    private val Banner.messages get() = if (this is Banner.Private) count.coerceAtLeast(1) else 1

    private fun Banner.sameSource(other: Banner) = sample == other.sample && contact.id == other.contact.id && javaClass == other.javaClass
}
