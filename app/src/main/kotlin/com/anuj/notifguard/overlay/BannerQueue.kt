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
            waiting.size < capacity -> waiting.addLast(entry(banner))
            else -> {
                val victim = waiting.indexOfLast { it.banner !is Banner.Private }
                if (victim >= 0) waiting[victim] = entry(banner) else if (banner is Banner.Private) waiting.addLast(entry(banner))
            }
        }
    }

    /** Puts [banner] where the one on screen is. */
    fun replace(banner: Banner) {
        leaving = false
        current = entry(banner)
    }

    /** The banner on screen has begun to retract. */
    fun leaving(id: Long) {
        if (current?.id == id) leaving = true
    }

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
        return copy(banner = if (update is Banner.Private) update.copy(count = total) else update, count = total)
    }

    private val Banner.messages get() = if (this is Banner.Private) count.coerceAtLeast(1) else 1

    private fun Banner.sameSource(other: Banner) = sample == other.sample && contact.id == other.contact.id && javaClass == other.javaClass
}
