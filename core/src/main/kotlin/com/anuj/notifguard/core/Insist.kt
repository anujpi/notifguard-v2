package com.anuj.notifguard.core

/**
 * Two calls from one person close together, for those he asked to hear even on silent. One call is posted many times:
 * again and again while it rings, then as a missed call, and by a second app too. All of that counts once.
 */
class Insist {
    private class Calls {
        val counted = ArrayList<Long>()
        /** Notifications ringing now, and when each was last posted. */
        val ringing = HashMap<String, Long>()
        var rangOut: Long? = null
        var missed: Long? = null
        /** What each missed-call notification last said. */
        val said = HashMap<String, String>()
        var insisted: Long? = null
    }

    private val people = HashMap<Long, Calls>()

    /**
     * [call] is a ringing or missed call from [who], posted at [at]. Says whether this is the second one and worth
     * ringing for.
     */
    fun heard(who: Long, call: ParsedNotification, at: Long): Boolean {
        val calls = people.getOrPut(who, ::Calls)
        calls.ringing.values.removeAll { at - it > LIVE }
        val key = call.raw.key
        if (call.kind == ConversationKind.MISSED_CALL) {
            val label = call.messages.lastOrNull()?.text.orEmpty()
            if (calls.said.put(key, label) == label || calls.ringing.isNotEmpty()) return false
            if (calls.rangOut?.let { at - it < AFTER_RINGING } == true) return false
            if (calls.missed?.let { at - it < SAME_MISSED } == true) return false
            calls.missed = at
        } else {
            val same = calls.ringing.isNotEmpty()
            calls.ringing[key] = at
            // Apps take a ringing notification down and put it up again as the screen changes.
            if (same || calls.rangOut?.let { at - it < BLINK } == true) return false
        }
        calls.counted.removeAll { at - it > WINDOW }
        calls.counted += at
        if (calls.counted.size < 2 || calls.insisted?.let { at - it < COOL } == true) return false
        calls.insisted = at
        calls.counted.clear()
        return true
    }

    /** They are talking, so there is nothing left to insist on. */
    fun answered(who: Long) {
        people[who]?.run {
            counted.clear()
            ringing.clear()
            rangOut = null
        }
    }

    fun gone(key: String, at: Long) {
        people.values.forEach {
            if (it.ringing.remove(key) != null) it.rangOut = at
            it.said.remove(key)
        }
    }

    companion object {
        /** A call notification that is not ringing: answered, or one he is making. */
        fun talking(raw: RawNotification): Boolean =
            // CallStyle says which: 2 is ongoing. A running timer means the same.
            raw.extras["android.callType"] == "2" || raw.extras["android.showChronometer"] == "true" ||
                listOfNotNull(raw.title, raw.text).any(underWay::containsMatchIn)

        private val underWay = Regex("^(?:ongoing|dialling|dialing|calling|call in progress)\\b", RegexOption.IGNORE_CASE)
        private const val WINDOW = 10 * 60_000L
        private const val COOL = 15 * 60_000L
        /** No call rings this long without being posted again or taken down. */
        private const val LIVE = 2 * 60_000L
        private const val BLINK = 3_000L
        /** A missed call this soon after the ringing stopped is that call. */
        private const val AFTER_RINGING = 60_000L
        private const val SAME_MISSED = 30_000L
    }
}
