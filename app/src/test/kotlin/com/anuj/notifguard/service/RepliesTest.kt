package com.anuj.notifguard.service

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.data.Chat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class RepliesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val rahul = Chat(1, "com.whatsapp", null, "k")
    private val aman = Chat(2, "com.whatsapp", null, "k")
    private val got = mutableListOf<String>()

    private fun action(name: String, typed: Boolean = true, semantic: Int = Notification.Action.SEMANTIC_ACTION_REPLY): Notification.Action {
        val intent = PendingIntent.getBroadcast(context, name.hashCode(), Intent("reply.$name").setPackage(context.packageName), PendingIntent.FLAG_MUTABLE)
        @Suppress("DEPRECATION")
        return Notification.Action.Builder(0, name, intent).setSemanticAction(semantic)
            .apply { if (typed) addRemoteInput(RemoteInput.Builder("words").build()) }.build()
    }

    @Suppress("DEPRECATION")
    private fun listen(name: String) = context.registerReceiver(
        object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent) {
                got += "$name: ${RemoteInput.getResultsFromIntent(intent)?.getCharSequence("words")}"
            }
        },
        IntentFilter("reply.$name"), Context.RECEIVER_EXPORTED,
    )

    @Suppress("DEPRECATION")
    private fun notification(vararg actions: Notification.Action) =
        Notification.Builder(context, "c").apply { actions.forEach { addAction(it) } }.build()

    @Test fun `only an action that takes words is a reply`() {
        val reply = action("rahul")
        assertSame(reply.title, replyAction(notification(action("read", typed = false, semantic = Notification.Action.SEMANTIC_ACTION_MARK_AS_READ), reply))?.title)
        assertNull(replyAction(notification(action("read", typed = false))))
        assertNull(replyAction(notification()))
        // Which of two unnamed ones it is can't be told.
        assertNull(replyAction(notification(action("a", semantic = 0), action("b", semantic = 0))))
    }

    @Test fun `the words reach the chat they were written in`() {
        listen("rahul")
        listen("aman")
        val replies = Replies()
        replies.offer("k", 1, action("rahul"))
        replies.heard("k", 1, rahul)
        // The app uses the same notification for somebody else.
        replies.offer("k", 2, action("aman"))
        replies.heard("k", 2, aman)
        assertEquals(setOf(rahul, aman), replies.answerable.value)
        assertTrue(replies.send(context, rahul, "on my way"))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("rahul: on my way"), got)
    }

    @Test fun `an answer the app has since turned to somebody else is not used`() {
        val replies = Replies()
        replies.offer("a", 1, action("shared"))
        replies.heard("a", 1, rahul)
        // The very same action on a stranger's notification: whoever sends it now reaches the stranger.
        replies.offer("b", 2, action("shared"))
        assertEquals(emptySet<Chat>(), replies.answerable.value)
        assertFalse(replies.send(context, rahul, "private words"))
    }

    @Test fun `one action on two notifications belongs to the last posted, in whatever order they are seen`() {
        for (order in listOf(listOf(1L, 2L), listOf(2L, 1L))) {
            val replies = Replies()
            order.forEach { replies.offer("n$it", it, action("shared")) }
            order.forEach { replies.heard("n$it", it, if (it == 1L) rahul else aman) }
            assertEquals(setOf(aman), replies.answerable.value)
        }
    }

    @Test fun `two numbers of one person are two chats`() {
        listen("old")
        listen("new")
        val replies = Replies()
        replies.offer("a", 1, action("old"))
        replies.heard("a", 1, rahul.copy(key = "a"))
        replies.offer("b", 2, action("new"))
        replies.heard("b", 2, rahul.copy(key = "b"))
        replies.send(context, rahul.copy(key = "a"), "hi")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("old: hi"), got)
    }

    @Test fun `a notification replaced before it was judged lends nobody its answer`() {
        val replies = Replies()
        replies.offer("k", 2, action("aman"))
        replies.heard("k", 1, rahul)
        assertEquals(emptySet<Chat>(), replies.answerable.value)
        assertFalse(replies.send(context, rahul, "hello"))
    }

    @Test fun `once the app has taken it back there is nothing to answer with`() {
        val replies = Replies()
        val gone = action("rahul")
        replies.offer("k", 1, gone)
        replies.heard("k", 1, rahul)
        gone.actionIntent.cancel()
        assertFalse(replies.send(context, rahul, "hello"))
        assertEquals(emptySet<Chat>(), replies.answerable.value)
    }
}
