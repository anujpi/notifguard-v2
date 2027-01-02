package com.anuj.notifguard

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performTextReplacement
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.DefaultGuardEngine
import com.anuj.notifguard.data.Box as MessageBox
import com.anuj.notifguard.data.Chat
import com.anuj.notifguard.data.RoomGuardRepository
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.overlay.BannerPresenter
import com.anuj.notifguard.overlay.PrivateAnimationPreview
import com.anuj.notifguard.service.FakeShade
import com.anuj.notifguard.service.GuardProcessor
import com.anuj.notifguard.service.RawExtractor
import com.anuj.notifguard.ui.Asked
import com.anuj.notifguard.ui.NotifGuardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.PrivateReveal
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.overlay.Answering
import com.anuj.notifguard.overlay.Banner
import com.anuj.notifguard.overlay.BannerQueue
import com.anuj.notifguard.overlay.CapsuleBanner
import com.anuj.notifguard.overlay.OverlayBannerPresenter
import com.anuj.notifguard.overlay.Stage
import com.anuj.notifguard.ui.theme.GuardTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSettings
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

private const val WORDS = "bro are you coming to the library or should I keep the seat"

/** Reply on a banner that has been pulled open. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h430dp-xxhdpi")
class BannerReplyTest {
    @get:Rule val compose = createComposeRule()

    private var can = true
    private var answered = 0
    private var opened = 0
    private var gone = 0
    private var update: (Banner) -> Unit = {}

    private val answering = Answering({ can }, { answered++ })
    private val rahul = Contact(1, "Rahul", aura = Aura.EMBER)
    private fun person(text: String = WORDS, answer: Answering? = answering) = Banner.Person(rahul, "WhatsApp", text, { opened++ }, answer = answer)

    private fun show(banner: Banner, light: Boolean = false) {
        var entry by mutableStateOf(BannerQueue.Entry(1, banner, 1))
        update = { entry = entry.copy(banner = it, count = entry.count + 1) }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            GuardTheme {
                val d = LocalDensity.current.density
                val stage = Stage(411 * d, d, 205.5f * d, 17 * d, 6 * d, 34 * d)
                Box(Modifier.fillMaxSize().background(if (light) Color.White else Color(0xFF0E1114))) {
                    Column { repeat(7) { Text("Some app content row $it", Modifier.fillMaxWidth().height(60.dp), color = Color.Gray) } }
                    CapsuleBanner(entry, stage, { gone++ })
                }
            }
        }
        advance(1_200)
    }

    private fun advance(millis: Long) = compose.mainClock.advanceTimeBy(millis)

    private fun pull(words: String = WORDS) {
        compose.onNodeWithText(words, substring = true).performTouchInput { swipeDown(startY = centerY, endY = centerY + 220f) }
        advance(1_200)
    }

    private fun replies() = compose.onAllNodes(androidx.compose.ui.test.hasText("Reply")).fetchSemanticsNodes().size

    private fun shot(name: String) = compose.onRoot().saveScreenshot(name)

    @Test fun `there is no Reply until it is pulled open`() {
        show(person())
        assertEquals(0, replies())
        pull()
        assertEquals(1, replies())
        shot("banner-reply")
    }

    @Test fun `none when it cannot be answered`() {
        can = false
        show(person())
        pull()
        assertEquals(0, replies())
        shot("banner-open-no-reply")
    }

    @Test fun `none without an Answering, as for a stranger`() {
        show(Banner.Person(Contact(-5, "Vivek"), "WhatsApp", WORDS, {}))
        pull()
        assertEquals(0, replies())
    }

    @Test fun `answerable only after the banner was built still shows it`() {
        can = false
        val banner = person()
        show(banner)
        can = true
        pull()
        assertEquals(1, replies())
    }

    @Test fun `a banner that changes in place is asked again`() {
        show(person())
        pull()
        compose.runOnUiThread {
            update(person("and one more", null))
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        }
        advance(500)
        compose.onNodeWithText("and one more").assertExists()
        assertEquals(0, replies())
    }

    @Test fun `a tap answers once, opens no chat, and the banner goes`() {
        show(person())
        pull()
        compose.onNodeWithText("Reply").performClick()
        advance(1_500)
        assertEquals(1, answered)
        assertEquals(0, opened)
        assertEquals(1, gone)
    }

    @Test fun `if it can no longer be answered, the tap opens the chat`() {
        show(person())
        pull()
        can = false
        compose.onNodeWithText("Reply").performClick()
        advance(1_500)
        assertEquals(0, answered)
        assertEquals(1, opened)
        assertEquals(1, gone)
    }

    @Test fun `it still leaves by itself nine seconds after the pull`() {
        show(person())
        pull()
        advance(7_000)
        assertEquals(0, gone)
        advance(2_000)
        assertEquals(1, gone)
    }

    @Test fun `and later only when the phone asks for longer`() {
        val manager = ApplicationProvider.getApplicationContext<Context>().getSystemService(AccessibilityManager::class.java)
        ReflectionHelpers.setField(manager, "mInteractiveUiTimeout", 30_000)
        show(person())
        pull()
        advance(20_000)
        assertEquals(0, gone)
        advance(12_000)
        assertEquals(1, gone)
    }

    @Test fun `a screen reader is offered Reply without pulling`() {
        show(person())
        val actions = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
            .fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals("Reply", actions.single().label)
        compose.runOnUiThread { actions.single().action() }
        advance(1_500)
        assertEquals(1, answered)
        assertEquals(0, opened)
        assertEquals(1, gone)
    }

    @Test fun `a private banner never has it`() {
        compose.mainClock.autoAdvance = false
        val secret = Banner.Private(Contact(9, "Hidden", tier = Tier.PRIVATE), "the words", 1, PrivateReveal.SHOW_MESSAGE) {}
        compose.setContent {
            GuardTheme {
                com.anuj.notifguard.overlay.PrivateHandle(BannerQueue.Entry(1, secret, 1), Stage(1233f, 3f, 616f, 51f, 18f, 102f), true, {}, {})
            }
        }
        advance(800)
        assertEquals(0, replies())
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).assertDoesNotExist()
    }

    @Test fun `a group`() {
        show(Banner.Group(Contact(3, "College Gang", aura = Aura.GOLD), "College Gang", "Sneha", "WhatsApp", "Lab got shifted to 3 pm, tell everyone", {}, answer = answering), light = true)
        pull("Lab got shifted")
        assertEquals(1, replies())
        shot("banner-reply-group")
    }

    private val long = "bro are you coming to the library or should I keep the seat, and bring the DBMS notes if you still have them, " +
        "also the hall ticket is on the portal now so download it before the site goes down again, and tell Aman the match moved to seven"

    @Test fun `six lines`() {
        show(person(long), light = true)
        pull("bro are you")
        shot("banner-reply-long")
    }

    @Test @Config(sdk = [34], qualifiers = "w411dp-h430dp-xxhdpi", fontScale = 1.5f)
    fun `in large text`() {
        show(person())
        pull()
        assertEquals(1, replies())
        shot("banner-reply-large")
    }

    @Test fun `the window never takes the keyboard's focus`() {
        ShadowSettings.setCanDrawOverlays(true)
        val presenter = OverlayBannerPresenter(ApplicationProvider.getApplicationContext<Context>())
        presenter.show(person())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        val type = Class.forName("android.view.WindowManagerGlobal")
        val global = type.getMethod("getInstance").invoke(null)
        @Suppress("UNCHECKED_CAST")
        val params = type.getDeclaredField("mParams").apply { isAccessible = true }.get(global) as List<WindowManager.LayoutParams>
        val ours = params.filter { it.type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY }
        assertTrue(ours.isNotEmpty())
        assertTrue(ours.all { it.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0 })
        presenter.dismissAll()
    }
}

/** Who a banner can be answered for, as the guard decides it. */
@RunWith(RobolectricTestRunner::class)
class BannerReplyGuardTest {
    private val banners = mutableListOf<Banner>()
    private val asked = mutableListOf<Pair<Long, String>>()
    private val answerable = MutableStateFlow(emptySet<Chat>())
    private var locked = false
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val repository = RoomGuardRepository(ApplicationProvider.getApplicationContext(), FakeCrypto(), io)
    private val shade = FakeShade()

    private val processor by lazy {
        GuardProcessor(
            DefaultGuardEngine(), repository,
            object : BannerPresenter {
                override val canDraw = true
                override fun show(banner: Banner) {
                    banners += banner
                }
                override fun dismissAll() = Unit
            },
            object : PingPlayer {
                override fun ping(contact: Contact) = Unit
                override fun pingDefault() = Unit
            },
            object : ChatOpener {
                override fun open(notificationKey: String, packageName: String, link: String?) = Opened.ACTION
                override val answerable = this@BannerReplyGuardTest.answerable
                override fun heard(key: String, postTime: Long, chat: Chat) = Unit
                override fun reply(chat: Chat, text: String) = false
            },
            { locked }, CoroutineScope(Dispatchers.Unconfined), io,
            answer = { id, key -> asked += id to key },
        )
    }

    private fun post(sbn: android.service.notification.StatusBarNotification): Banner {
        runBlocking { repository.awaitReady() }
        val raw = RawExtractor.extract(sbn)
        shade.shown[raw.key] = raw
        processor.process(raw, shade)
        shadowOf(Looper.getMainLooper()).idle()
        return banners.last()
    }

    private fun save(contact: Contact) = runBlocking {
        repository.awaitReady()
        repository.saveContact(contact)
    }

    @Test fun `a picked person's chat gives their id and the notification's key`() {
        val id = save(RAHUL)
        val sbn = Fake.dm("Rahul", "are you coming")
        val answer = (post(sbn) as Banner.Person).answer!!
        assertTrue("not before the chat is filed", !answer.ready())
        answerable.value = setOf(Chat(id, AppNames.WHATSAPP, null, sbn.key))
        assertTrue(answer.ready())
        locked = true
        assertTrue("not on a locked phone", !answer.ready())
        answer.open()
        assertEquals(listOf(id to sbn.key), asked)
    }

    @Test fun `a picked group too`() {
        val id = save(COLLEGE)
        val sbn = Fake.whatsAppGroup("CSE B 2027", "Sneha", "lab moved")
        val answer = (post(sbn) as Banner.Group).answer!!
        answerable.value = setOf(Chat(id, AppNames.WHATSAPP, "CSE B 2027", sbn.key))
        assertTrue(answer.ready())
    }

    @Test fun `a private person's never`() {
        save(PRIYA)
        assertTrue(post(Fake.dm("Priya", "are you up")) is Banner.Private)
    }
}

/** What the banner's Reply opens, in the app. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
class BannerReplyAppTest {
    @get:Rule val compose = createComposeRule()
    private val graph = Demo.graph()
    private val asked = MutableStateFlow<Asked?>(null)

    private fun launch() = compose.show(width = 411f) {
        NotifGuardApp(graph, FakeVault(), answerOf = asked) { style, aura, symbol, modifier -> PrivateAnimationPreview(style, aura, symbol, modifier) }
    }

    private fun ask(contact: Long, key: String) {
        compose.runOnUiThread { asked.value = Asked(contact, key) }
        compose.waitForIdle()
    }

    private fun sheets() = compose.onAllNodes(androidx.compose.ui.test.hasText("Send")).fetchSemanticsNodes().size

    @Test fun `the sheet opens to the right person, over Home`() {
        graph.answerable.value = setOf(Chat(1, AppNames.WHATSAPP, null, "key-1"))
        launch()
        ask(1, "key-1")
        compose.onNodeWithText("Reply to Rahul").assertIsDisplayed()
        compose.field("Your reply").assertExists()
        assertTrue(graph.replied.isEmpty())
        compose.shot("reply-from-banner")
    }

    @Test fun `nothing opens for a private, deleted or unknown one`() {
        launch()
        listOf(4L to "key-22", 7L to "key-1", 1L to "nothing").forEach { (id, key) ->
            ask(id, key)
            compose.mainClock.advanceTimeBy(3_000)
            compose.waitForIdle()
            assertEquals("$id $key", 0, sheets())
        }
    }

    @Test fun `a message that is stored a moment later still opens it`() {
        launch()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { asked.value = Asked(1, "late") }
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(0, sheets())
        graph.repository.stored.value += StoredMessage(99, MessageBox.INBOX, 1, AppNames.WHATSAPP, null, "Rahul", "now", System.currentTimeMillis(), false, "late")
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(1, sheets())
    }

    @Test fun `over the editor what he was typing stays`() {
        launch()
        compose.tapLabel("Edit Rahul", scroll = true)
        compose.field("Name").performTextReplacement("Rohan")
        ask(1, "key-1")
        compose.onNodeWithText("Reply to Rahul").assertIsDisplayed()
        compose.tapLabel("Close")
        compose.onNodeWithText("Chats that reach you as Rohan").assertExists()
    }
}
