package com.anuj.notifguard

import org.robolectric.util.ReflectionHelpers
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsActions
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.core.BannerStyle
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.core.PrivateReveal
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.overlay.Banner
import com.anuj.notifguard.overlay.BannerQueue
import com.anuj.notifguard.overlay.CapsuleBanner
import com.anuj.notifguard.overlay.OverlayBannerPresenter
import com.anuj.notifguard.overlay.PrivateHandle
import com.anuj.notifguard.overlay.Repeats
import com.anuj.notifguard.overlay.Stage
import com.anuj.notifguard.ui.theme.GuardTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.After
import org.junit.Before
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

private fun person(id: Long, text: String = "hi", onOpen: () -> Unit = {}) =
    Banner.Person(Contact(id, "P$id"), "WhatsApp", text, onOpen)

private fun secret(reveal: PrivateReveal, onOpen: () -> Unit = {}, count: Int = 1) =
    Banner.Private(Contact(99, "Hidden Name", tier = Tier.PRIVATE), "the secret text", count, reveal, onOpen = onOpen)

class BannerQueueTest {
    private val queue = BannerQueue()

    @Test
    fun aMessageDuringTheExitGetsItsOwnBanner() {
        queue.offer(person(1, "a"))
        val id = queue.current!!.id
        queue.leaving(id)
        queue.offer(person(1, "b"))
        assertEquals("a", (queue.current!!.banner as Banner.Person).text)
        val next = queue.advance()!!
        assertEquals("b", (next.banner as Banner.Person).text)
        queue.offer(person(1, "c"))
        assertEquals(next.id, queue.current!!.id)
    }

    @Test
    fun sameContactUpdatesInPlaceAndCounts() {
        queue.offer(person(1, "a"))
        val id = queue.current!!.id
        queue.offer(person(1, "b"))
        assertEquals(id, queue.current!!.id)
        assertEquals(2, queue.current!!.count)
        assertEquals("b", (queue.current!!.banner as Banner.Person).text)
        assertEquals(0, queue.waitingCount)
    }

    @Test
    fun wordsThatComeLateReplaceOnlyTheirOwnPlaceholder() {
        listOf(person(1, "?"), person(2, "?"), person(3, "words")).forEach(queue::offer)
        val id = queue.current!!.id
        queue.reword(1, "?", "a")
        queue.reword(2, "?", "b")
        queue.reword(3, "?", "c")
        assertEquals(listOf("a", "b", "words"), (listOf(queue.current!!) + queue.pending).map { (it.banner as Banner.Person).text })
        assertEquals("the same banner", id, queue.current!!.id)
    }

    @Test
    fun othersWaitInOrderAndMergeWhileWaiting() {
        listOf(1L, 2L, 3L, 2L).forEach { queue.offer(person(it)) }
        assertEquals(2, queue.waitingCount)
        assertEquals(2L, queue.advance()!!.banner.contact.id)
        assertEquals(2, queue.current!!.count)
        assertEquals(3L, queue.advance()!!.banner.contact.id)
        assertNull(queue.advance())
    }

    @Test
    fun overflowReplacesTheNewestButNeverThePrivateOne() {
        (1L..5L).forEach { queue.offer(person(it)) }
        queue.offer(secret(PrivateReveal.TAP_TO_PEEK))
        assertEquals(5, queue.waitingCount)
        queue.offer(person(7))
        queue.offer(person(8))
        assertEquals(5, queue.waitingCount)
        assertEquals(listOf(99L, 2L, 3L, 4L, 8L), queue.pending.map { it.banner.contact.id })
    }

    @Test
    fun severalPrivatePeopleAllGetTheirTurn() {
        (1L..8L).forEach { queue.offer(secret(PrivateReveal.TAP_TO_PEEK).copy(contact = Contact(it, "S$it", tier = Tier.PRIVATE))) }
        queue.offer(person(20))
        assertEquals((2L..8L).toList(), queue.pending.map { it.banner.contact.id })
    }

    @Test
    fun aPrivateOneTakesOverAndTheOtherComesBack() {
        queue.offer(person(1))
        queue.offer(person(2))
        assertTrue(!queue.yieldToPrivate())
        queue.offer(secret(PrivateReveal.TAP_TO_PEEK))
        assertTrue(queue.yieldToPrivate())
        assertEquals(99L, queue.current!!.banner.contact.id)
        assertEquals(listOf(1L, 2L), queue.pending.map { it.banner.contact.id })
    }

    @Test
    fun privateCountsAccumulate() {
        queue.offer(secret(PrivateReveal.TAP_TO_PEEK, count = 3))
        queue.offer(secret(PrivateReveal.TAP_TO_PEEK))
        assertEquals(4, (queue.current!!.banner as Banner.Private).count)
    }
}

class RepeatsTest {
    @Test
    fun onlyTheFirstMessageAfterAQuietWhileIsFirst() {
        val repeats = Repeats()
        val minute = 60_000L
        assertTrue(repeats.isFirst(1, 0))
        assertTrue(!repeats.isFirst(1, 2 * minute))
        // Counted from the last message, not from the first.
        assertTrue(!repeats.isFirst(1, 4 * minute))
        assertTrue(repeats.isFirst(2, 4 * minute))
        repeats.saw(1, 6 * minute)
        assertTrue(!repeats.isFirst(1, 8 * minute))
        assertTrue(repeats.isFirst(1, 12 * minute))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BannerBehaviourTest {
    @get:Rule val compose = createComposeRule()
    private val stage = Stage(1080f, 3f, 540f, 51f, 18f, 102f)
    private var opened = 0
    private var gone = 0
    private var unfolded = 0

    private fun private(reveal: PrivateReveal) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            GuardTheme {
                PrivateHandle(BannerQueue.Entry(1, secret(reveal, { opened++ }), 1), stage, true, { unfolded++ }, { gone++ })
            }
        }
        compose.mainClock.advanceTimeBy(500)
    }

    private fun tap() {
        compose.onNodeWithContentDescription("Private message").performClick()
        compose.mainClock.advanceTimeBy(800)
    }

    private fun showsText() = compose.onAllNodes(hasText("the secret text", substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun peekThenOpen() {
        private(PrivateReveal.TAP_TO_PEEK)
        assertTrue(!showsText())
        tap()
        assertTrue(showsText())
        assertEquals(1, unfolded)
        assertEquals(0, opened)
        tap()
        assertEquals(1, opened)
        assertEquals(1, gone)
    }

    @Test
    fun animationOnlyOpensOnFirstTap() {
        private(PrivateReveal.ANIMATION_ONLY)
        tap()
        assertEquals(1, opened)
        assertTrue(!showsText())
    }

    @Test
    fun showMessageUnfoldsByItselfAndClosesLater() {
        private(PrivateReveal.SHOW_MESSAGE)
        // Nothing to wait for: by the second frame.
        compose.mainClock.advanceTimeBy(32)
        assertTrue(showsText())
        compose.mainClock.advanceTimeBy(7_000)
        assertEquals(1, gone)
        assertEquals(0, opened)
    }

    @Test
    fun peekClosesAfterSixSeconds() {
        private(PrivateReveal.TAP_TO_PEEK)
        tap()
        compose.mainClock.advanceTimeBy(4_000)
        assertEquals(0, gone)
        compose.mainClock.advanceTimeBy(3_000)
        assertEquals(1, gone)
    }

    @Test
    fun privateBannerNeverNamesAnyone() {
        private(PrivateReveal.TAP_TO_PEEK)
        tap()
        compose.onNodeWithText("Hidden Name", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    private fun phone() = ApplicationProvider.getApplicationContext<Context>().getSystemService(AccessibilityManager::class.java)

    private fun asksFor(millis: Int) = ReflectionHelpers.setField(phone(), "mInteractiveUiTimeout", millis)

    @Test
    fun privateWaitsAsLongAsThePhoneAsksFor() {
        asksFor(30_000)
        private(PrivateReveal.TAP_TO_PEEK)
        compose.mainClock.advanceTimeBy(20_000)
        assertEquals(0, gone)
        compose.mainClock.advanceTimeBy(12_000)
        assertEquals(1, gone)
    }

    @Test
    fun privateMessageStaysAsLongAsThePhoneAsksFor() {
        asksFor(30_000)
        private(PrivateReveal.SHOW_MESSAGE)
        compose.mainClock.advanceTimeBy(20_000)
        assertEquals(0, gone)
        compose.mainClock.advanceTimeBy(12_000)
        assertEquals(1, gone)
    }

    @Test
    fun hurriedPrivateStaysAsLongAsThePhoneAsksFor() {
        asksFor(30_000)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            GuardTheme {
                PrivateHandle(BannerQueue.Entry(1, secret(PrivateReveal.TAP_TO_PEEK), 1), stage, true, {}, { gone++ }, hurried = true)
            }
        }
        compose.mainClock.advanceTimeBy(20_000)
        assertEquals(0, gone)
        compose.mainClock.advanceTimeBy(12_000)
        assertEquals(1, gone)
    }

    private fun dismiss() {
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        compose.mainClock.advanceTimeBy(1_500)
        assertEquals(1, gone)
        assertEquals(0, opened)
    }

    @Test
    fun privateSpotCanBeDismissedByAScreenReader() {
        private(PrivateReveal.TAP_TO_PEEK)
        dismiss()
    }

    @Test
    fun privateMessageCanBeDismissedByAScreenReader() {
        private(PrivateReveal.SHOW_MESSAGE)
        dismiss()
    }

    private fun readingByTouch(on: Boolean = true) {
        shadowOf(phone()).setEnabled(true)
        shadowOf(phone()).setTouchExplorationEnabled(on)
    }

    private fun said() = shadowOf(phone()).sentAccessibilityEvents
        .filter { it.eventType == AccessibilityEvent.TYPE_ANNOUNCEMENT }
        .map { it.text.joinToString() }

    private fun banner(banner: Banner) {
        var entry by mutableStateOf(BannerQueue.Entry(1, banner, 1))
        update = { entry = entry.copy(banner = it, count = entry.count + 1) }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            GuardTheme {
                if (banner is Banner.Private) PrivateHandle(entry, stage, true, {}, {}) else CapsuleBanner(entry, stage, {})
            }
        }
        compose.mainClock.advanceTimeBy(500)
    }

    private var update: (Banner) -> Unit = {}

    @Test
    fun aBannerIsSaidOnceAsItArrives() {
        readingByTouch()
        banner(person(1, "hello there"))
        assertEquals(listOf("P1, hello there"), said())
        compose.runOnUiThread { update(person(1, "and again")) }
        compose.mainClock.advanceTimeBy(500)
        assertEquals(1, said().size)
    }

    @Test
    fun aGroupIsSaidWithWhoWrote() {
        readingByTouch()
        banner(Banner.Group(Contact(3, "Gang"), "College Gang", "Sneha", "WhatsApp", "lab moved", {}))
        assertEquals(listOf("College Gang, Sneha: lab moved"), said())
    }

    @Test
    fun aPrivateBannerSaysOnlyThatThereIsOne() {
        readingByTouch()
        banner(secret(PrivateReveal.SHOW_MESSAGE))
        assertEquals(listOf("Private message"), said())
    }

    @Test
    fun nothingIsSaidWithoutTouchExploration() {
        readingByTouch(false)
        banner(person(1, "hello there"))
        assertEquals(emptyList<String>(), said())
    }

    private fun capsule() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            GuardTheme { CapsuleBanner(BannerQueue.Entry(1, person(1, "hello there") { opened++ }, 1), stage, { gone++ }) }
        }
        compose.mainClock.advanceTimeBy(1_200)
    }

    @Test
    fun capsuleTapOpens() {
        capsule()
        compose.onNodeWithText("hello there").performClick()
        compose.mainClock.advanceTimeBy(800)
        assertEquals(1, opened)
        assertEquals(1, gone)
    }

    @Test
    fun capsuleSwipeUpDismissesWithoutOpening() {
        capsule()
        compose.onNodeWithText("hello there").performTouchInput { swipeUp(startY = centerY, endY = centerY - 200f) }
        compose.mainClock.advanceTimeBy(1_500)
        assertEquals(0, opened)
        assertEquals(1, gone)
    }

    @Test
    fun capsuleCanBeDismissedByAScreenReader() {
        capsule()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        compose.mainClock.advanceTimeBy(1_500)
        assertEquals(0, opened)
        assertEquals(1, gone)
    }

    @Test
    fun capsuleStaysAsLongAsThePhoneAsksFor() {
        val manager = ApplicationProvider.getApplicationContext<Context>().getSystemService(AccessibilityManager::class.java)
        ReflectionHelpers.setField(manager, "mInteractiveUiTimeout", 30_000)
        capsule()
        compose.mainClock.advanceTimeBy(20_000)
        assertEquals(0, gone)
        compose.mainClock.advanceTimeBy(12_000)
        assertEquals(1, gone)
    }

    @Test
    fun capsuleLeavesByItselfButWaitsWhileHeld() {
        capsule()
        compose.onRoot().performTouchInput { down(center.copy(y = 180f)) }
        compose.mainClock.advanceTimeBy(9_000)
        assertEquals(0, gone)
        compose.onRoot().performTouchInput { cancel() }
        compose.mainClock.advanceTimeBy(7_000)
        assertEquals(1, gone)
    }
}

private fun tall(params: WindowManager.LayoutParams) = params.width == WindowManager.LayoutParams.MATCH_PARENT && params.height > 0

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OverlayWindowTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val presenter = OverlayBannerPresenter(context)

    private fun views(): List<Pair<View, WindowManager.LayoutParams>> {
        val type = Class.forName("android.view.WindowManagerGlobal")
        val global = type.getMethod("getInstance").invoke(null)
        fun field(name: String) = type.getDeclaredField(name).apply { isAccessible = true }.get(global) as List<*>
        @Suppress("UNCHECKED_CAST")
        return (field("mViews") as List<View>).zip(field("mParams") as List<WindowManager.LayoutParams>)
            .filter { it.second.type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    // Frames only when asked for, or idling would play the banner's whole life in one go.
    @Before
    fun holdFrames() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    @After
    fun tearDown() {
        presenter.dismissAll()
        idle()
    }

    @Test
    fun nothingIsShownWithoutPermission() {
        ShadowSettings.setCanDrawOverlays(false)
        presenter.show(person(1))
        idle()
        assertEquals(0, views().size)
    }

    @Test
    fun oneWindowForAPersonRemovedOnDismiss() {
        ShadowSettings.setCanDrawOverlays(true)
        presenter.show(person(1))
        presenter.show(person(1, "again"))
        presenter.show(person(2))
        idle()
        assertEquals(1, views().size)
        assertEquals(0, views()[0].second.flags and WindowManager.LayoutParams.FLAG_SECURE)
        presenter.dismissAll()
        idle()
        assertEquals(0, views().size)
    }

    private fun styled(id: Long, style: BannerStyle, sample: Boolean = false) =
        Banner.Person(Contact(id, "P$id", bannerStyle = style), "WhatsApp", "hi", {}, sample)

    /** How tall the only window is once laid out: a sloth that hangs in full needs the plate hung lower. */
    private fun height(): Int {
        frames(48)
        return views().single().first.height.also { assertTrue("not laid out", it > 0) }
    }

    /** It is on the banner's own cord, so it asks for no window of its own over the app in use. */
    @Test
    fun theSlothHangsInTheBannersOneWindow() {
        ShadowSettings.setCanDrawOverlays(true)
        presenter.show(styled(1, BannerStyle.SLOTH))
        idle()
        assertEquals(1, views().size)
        assertEquals(0, views().single().second.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        val hanging = height()
        frames(3_500)
        // And the words do not move when it has gone.
        assertEquals(hanging, height())
    }

    @Test
    fun aChatThatIsGoingGetsTheShortVersion() {
        ShadowSettings.setCanDrawOverlays(true)
        presenter.show(styled(1, BannerStyle.SLOTH))
        idle()
        val full = height()
        presenter.dismissAll()
        presenter.show(styled(1, BannerStyle.SLOTH))
        idle()
        assertTrue("the short one hangs no lower than usual", height() < full)
    }

    @Test
    fun aSampleAlwaysPlaysInFullAndReplacesTheOneBefore() {
        ShadowSettings.setCanDrawOverlays(true)
        val heights = List(2) {
            presenter.show(styled(1, BannerStyle.MARBLE, sample = true))
            idle()
            val marble = height()
            presenter.show(styled(1, BannerStyle.SLOTH, sample = true))
            idle()
            marble to height()
        }
        assertTrue("the sloth has no room", heights[0].second > heights[0].first)
        assertEquals("the second time was not in full", heights[0], heights[1])
    }

    @Test
    fun everyPrivateAnimationIsSecureEndsAndLeaves() {
        ShadowSettings.setCanDrawOverlays(true)
        for (style in PrivateStyle.entries) {
            val contact = Contact(50L + style.ordinal, "Hidden Name", tier = Tier.PRIVATE, privateStyle = style)
            presenter.show(Banner.Private(contact, "the secret text", 1, PrivateReveal.TAP_TO_PEEK) {})
            idle()
            assertEquals("$style", 2, views().size)
            assertTrue("$style", views().all { it.second.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 })
            assertTrue("$style", goesWithin(13_000))
        }
    }

    @Test
    fun everyAnimationEndsAndLeaves() {
        ShadowSettings.setCanDrawOverlays(true)
        for (style in BannerStyle.entries) {
            presenter.show(styled(style.ordinal + 1L, style))
            frames(1_000)
            assertTrue("$style", views().isNotEmpty())
            assertTrue("$style", goesWithin(10_000))
        }
    }

    /** Status bar 24 dp and no cut-out here: camera at 12 dp, 9 dp socket, 10 dp gap, then plate and swing. */
    @Test
    fun theBannerWindowHugsItsPlate() {
        ShadowSettings.setCanDrawOverlays(true)
        presenter.show(person(1))
        repeat(40) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
        val view = views().single().first
        val density = context.resources.displayMetrics.density
        val height = view.measuredHeight / density
        println("WINDOW person=$height width=${view.measuredWidth / density}")
        val plate = 78f
        val swing = (view.measuredWidth / density - 20) / 2 * 0.0262f
        assertTrue("$height", height >= 31 + plate + swing && height <= 31 + plate + swing + 5)
    }

    @Test
    fun screenOffRemovesEverything() {
        ShadowSettings.setCanDrawOverlays(true)
        presenter.show(person(1))
        idle()
        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        // A frame has to pass to lift the window's sync barrier.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        assertEquals(0, views().size)
    }

    @Test
    fun privateUsesPlainSecureWindows() {
        ShadowSettings.setCanDrawOverlays(true)
        Thread { presenter.show(secret(PrivateReveal.TAP_TO_PEEK)) }.apply { start(); join() }
        idle()
        val views = views()
        assertEquals(2, views.size)
        assertTrue(views.all { it.second.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 })
        val light = views.single { it.second.playsAnimation }.second
        // On a phone an animation in a see-through window that lets touches past was at times not seen at all.
        val spot = views.single { !it.second.playsAnimation }.second
        assertEquals("the same plain window as the one that shows", spot.flags to spot.alpha, light.flags to light.alpha)
        presenter.dismissAll()
        idle()
        assertEquals(0, views().size)
    }

    private fun handle() = views().single { !it.second.playsAnimation }.first

    /** The private animation has a fixed height across the whole screen; what is left to tap is small, or as tall as its plate. */
    private val WindowManager.LayoutParams.playsAnimation get() = tall(this)

    private var downAt = 0L

    private fun touch(action: Int, x: Float, y: Float = 20f) {
        if (action == MotionEvent.ACTION_DOWN) downAt = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, x, y, 0)
        handle().dispatchTouchEvent(event)
        event.recycle()
    }

    private fun swipe() {
        val x = handle().width / 2f
        touch(MotionEvent.ACTION_DOWN, x)
        frames(16)
        touch(MotionEvent.ACTION_MOVE, x + 60)
        frames(16)
        touch(MotionEvent.ACTION_MOVE, x + 120)
        touch(MotionEvent.ACTION_UP, x + 120)
    }

    private val canvas = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)

    /** In step with the clock on the wall: the banner's timers run on it, its animations on frames. */
    private fun frames(millis: Long) {
        val end = System.nanoTime() + millis * 1_000_000
        while (System.nanoTime() < end) {
            Thread.sleep(15)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            // No window is ever drawn here by itself, and one that isn't is put up again.
            views().map { it.first }.filter { it.visibility == View.VISIBLE && it.width > 0 }.forEach { it.draw(android.graphics.Canvas(canvas)) }
        }
    }

    private fun goesWithin(millis: Long): Boolean {
        val end = System.nanoTime() + millis * 1_000_000
        while (views().isNotEmpty() && System.nanoTime() < end) frames(50)
        return views().isEmpty()
    }

    /** What "Play it at the top" shows. */
    private fun play(reveal: PrivateReveal) {
        ShadowSettings.setCanDrawOverlays(true)
        presenter.show(secret(reveal))
    }

    private fun light() = views().filter { it.second.playsAnimation }

    @Test
    fun hersPlaysWithThePhonesAnimationsOff() {
        android.provider.Settings.Global.putFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        play(PrivateReveal.TAP_TO_PEEK)
        frames(700)
        assertEquals("still playing", 1, light().size)
        frames(3_000)
        assertEquals("handed over", 0, light().size)
        assertEquals(1, views().size)
        assertTrue(goesWithin(9_000))
    }

    private fun picture() = handle().let { view ->
        android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888).also { view.draw(android.graphics.Canvas(it)) }
    }

    /** Power saving and "Reduce animations" set the phone's animation speed to 0, and every banner came as the plain one. */
    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun everyAnimationPlaysWithThePhonesAnimationsOff() {
        android.provider.Settings.Global.putFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        ShadowSettings.setCanDrawOverlays(true)
        val people = BannerStyle.entries.map { Banner.Person(Contact(it.ordinal + 1L, "P", bannerStyle = it), "WhatsApp", "hi", {}) }
        val private = listOf(PrivateStyle.MARBLE, PrivateStyle.CAT, PrivateStyle.SLOTH).map {
            Banner.Private(Contact(it.ordinal + 50L, "P", tier = Tier.PRIVATE, privateStyle = it), "hi", 1, PrivateReveal.SHOW_MESSAGE, onOpen = {})
        }
        val still = (people + private).filter { banner ->
            presenter.show(banner)
            frames(400)
            val early = picture()
            frames(400)
            picture().sameAs(early).also { presenter.dismissAll(); idle() }
        }
        assertEquals("came without moving", emptyList<String>(), still.map { "${it.contact.tier} ${it.contact.bannerStyle} ${it.contact.privateStyle}" })
    }

    /** A phone that refuses the animation's window, but not the one that stays. */
    private class Refusing(base: Context, private val blank: Boolean = false) : android.content.ContextWrapper(base) {
        var refused = 0
        private val real = base.getSystemService(WindowManager::class.java)
        private val windows = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(WindowManager::class.java)) { _, method, args ->
            val params = args?.getOrNull(1) as? WindowManager.LayoutParams
            if (method.name == "addView" && tall(params!!)) {
                refused++
                // Taken, but never drawn: only the first time.
                if (blank) (args[0] as View).visibility = if (refused == 1) View.GONE else View.VISIBLE
                else throw WindowManager.BadTokenException("refused")
            }
            method.invoke(real, *args.orEmpty())
        } as WindowManager

        override fun getApplicationContext(): Context = this
        override fun getSystemService(name: String): Any? = if (name == WINDOW_SERVICE) windows else super.getSystemService(name)
    }

    @Test
    fun hersStillShowsWhenTheAnimationsWindowIsRefused() {
        ShadowSettings.setCanDrawOverlays(true)
        val phone = Refusing(context)
        val presenter = OverlayBannerPresenter(phone)
        presenter.show(secret(PrivateReveal.TAP_TO_PEEK))
        frames(500)
        assertEquals(1, phone.refused)
        assertEquals("Animation: the phone refused its window, BadTokenException", said(presenter))
        assertEquals("what stays by the camera", 1, views().size)
        assertTrue(goesWithin(9_000))
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @OptIn(ExperimentalCoroutinesApi::class)
    fun hersIsPutUpAgainWhenItWasNeverDrawn() {
        ShadowSettings.setCanDrawOverlays(true)
        val phone = Refusing(context, blank = true)
        val presenter = OverlayBannerPresenter(phone)
        presenter.show(secret(PrivateReveal.TAP_TO_PEEK))
        val outcome = presenter.takeAnimation()!!
        frames(1_000)
        assertEquals("put up once more, and only once", 2, phone.refused)
        frames(3_000)
        assertTrue(outcome.getCompleted(), Regex("Animation: not drawn at first and put up again, \\d{2,} pictures in \\d{4} ms").matches(outcome.getCompleted()))
        assertEquals("what stays by the camera", 1, views().size)
        assertTrue(goesWithin(9_000))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun said(presenter: OverlayBannerPresenter) = presenter.takeAnimation()!!.let { if (it.isCompleted) it.getCompleted() else null }

    /** When only the spot by the camera is seen, the debug log has to tell what became of the animation. */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun anAnimationSaysHowItWent() {
        play(PrivateReveal.TAP_TO_PEEK)
        val first = presenter.takeAnimation()!!
        val frame = presenter.takeFirstFrame()
        assertNotNull(frame)
        assertNull("asked once", presenter.takeAnimation())
        frames(300)
        assertFalse(first.isCompleted)
        frames(3_500)
        assertTrue(first.getCompleted(), Regex("Animation: \\d{2,} pictures in \\d{4} ms").matches(first.getCompleted()))

        // Another message plays it again, and that one is taken down in the middle.
        presenter.show(secret(PrivateReveal.TAP_TO_PEEK))
        val second = presenter.takeAnimation()!!
        frames(300)
        presenter.dismissAll()
        frames(50)
        assertTrue(second.getCompleted(), Regex("Animation: cut short after \\d+ pictures, the banner was taken down").matches(second.getCompleted()))

        presenter.show(person(1))
        assertNull("nobody else's", presenter.takeAnimation())
        presenter.dismissAll()
        idle()
    }

    @Test
    fun hersIsNotSkippedByAStall() {
        play(PrivateReveal.TAP_TO_PEEK)
        frames(200)
        // The main thread is held up for longer than the animation lasts.
        SystemClock.sleep(2_500)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        frames(100)
        assertEquals(1, light().size)
    }

    @Test
    fun anotherOfHersPlaysAgain() {
        play(PrivateReveal.TAP_TO_PEEK)
        frames(4_000)
        assertEquals("at rest", 0, light().size)
        presenter.show(secret(PrivateReveal.TAP_TO_PEEK))
        frames(200)
        assertEquals("playing again", 1, light().size)
        assertEquals(2, views().size)
        assertTrue(goesWithin(12_000))
    }

    @Test
    fun hersDoesNotWaitForSomeoneElses() {
        ShadowSettings.setCanDrawOverlays(true)
        presenter.show(person(1))
        frames(500)
        presenter.show(secret(PrivateReveal.TAP_TO_PEEK))
        frames(50)
        assertEquals(2, views().size)
        assertTrue(views().all { it.second.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 })
        // And the other gets its turn sooner than if nobody waited.
        frames(6_000)
        assertEquals(0, views().single().second.flags and WindowManager.LayoutParams.FLAG_SECURE)
    }

    /** Anyone, in any order, at any moment of whatever is up: hers always plays at once, and nothing is left behind. */
    @Test
    fun hersPlaysWhateverIsUp() {
        ShadowSettings.setCanDrawOverlays(true)
        val random = java.util.Random(7)
        repeat(14) { i ->
            val hers = random.nextInt(3) > 0
            if (hers) {
                presenter.show(secret(PrivateReveal.TAP_TO_PEEK).copy(contact = Contact(90L + random.nextInt(2), "S", tier = Tier.PRIVATE, privateStyle = PrivateStyle.entries[i % PrivateStyle.entries.size])))
            } else {
                presenter.show(person(random.nextInt(3).toLong()))
            }
            frames(40)
            assertTrue("nothing up at $i", views().isNotEmpty())
            if (hers) assertTrue("not hers at $i", views().all { it.second.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 })
            frames(random.nextInt(2_600).toLong())
        }
        assertTrue(goesWithin(45_000))
    }

    @Test
    fun hersLeavesByItself() {
        play(PrivateReveal.TAP_TO_PEEK)
        frames(1_000)
        assertTrue(views().isNotEmpty())
        assertTrue(goesWithin(10_000))
    }

    @Test
    fun hersStillGoesWhenTouchedOnItsWayOut() {
        play(PrivateReveal.TAP_TO_PEEK)
        frames(4_000)
        swipe()
        frames(30)
        val x = handle().width / 2f
        touch(MotionEvent.ACTION_DOWN, x)
        frames(16)
        touch(MotionEvent.ACTION_MOVE, x + 60)
        assertTrue(goesWithin(2_500))
    }

    @Test
    fun hersGoesAfterAFingerWasOnItAsItOpened() {
        var opened = 0
        ShadowSettings.setCanDrawOverlays(true)
        presenter.show(secret(PrivateReveal.SHOW_MESSAGE, { opened++ }))
        frames(300)
        touch(MotionEvent.ACTION_DOWN, handle().width / 2f)
        frames(5_000)
        touch(MotionEvent.ACTION_UP, handle().width / 2f)
        assertTrue(goesWithin(9_000))
        assertEquals("opened by itself", 0, opened)
    }

    @Test
    fun aPersonsBannerStillGoesWhenTouchedOnItsWayOut() {
        ShadowSettings.setCanDrawOverlays(true)
        presenter.show(person(1))
        frames(1_000)
        val view = handle()
        fun at(action: Int, across: Float) = touch(action, view.width * across, view.height * 0.55f)
        at(MotionEvent.ACTION_DOWN, 0.2f)
        frames(16)
        at(MotionEvent.ACTION_MOVE, 0.5f)
        frames(16)
        at(MotionEvent.ACTION_MOVE, 0.9f)
        at(MotionEvent.ACTION_UP, 0.9f)
        frames(30)
        at(MotionEvent.ACTION_DOWN, 0.8f)
        frames(16)
        at(MotionEvent.ACTION_MOVE, 0.9f)
        assertTrue(goesWithin(2_500))
    }

    @Test
    fun theRehearsalSaysNothing() {
        ShadowSettings.setCanDrawOverlays(true)
        val manager = context.getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setEnabled(true)
        shadowOf(manager).setTouchExplorationEnabled(true)
        presenter.warm(listOf(Contact(5, "P5", tier = Tier.PRIVATE), Contact(6, "P6")))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_600))
        frames(300)
        assertEquals(0, shadowOf(manager).sentAccessibilityEvents.count { it.eventType == AccessibilityEvent.TYPE_ANNOUNCEMENT })
        presenter.show(person(1))
        frames(300)
        assertEquals(listOf("P1, hi"), shadowOf(manager).sentAccessibilityEvents.filter { it.eventType == AccessibilityEvent.TYPE_ANNOUNCEMENT }.map { it.text.joinToString() })
    }

    @Test
    fun theRehearsalIsNeverSeenOrTouchedAndGivesWay() {
        ShadowSettings.setCanDrawOverlays(true)
        presenter.warm(emptyList())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_600))
        val params = views().single().second
        assertEquals(0f, params.alpha)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        presenter.show(person(1))
        idle()
        assertEquals(1f, views().single().second.alpha)
        presenter.dismissAll()
        // Once is enough.
        presenter.warm(emptyList())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_600))
        assertEquals(0, views().size)
        // Somebody new with another animation is not covered by that.
        presenter.warm(listOf(Contact(5, "P5", bannerStyle = BannerStyle.CAT)))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_600))
        assertEquals(0f, views().single().second.alpha)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(800))
        assertEquals(0, views().size)
    }

    private val back = mutableListOf<Banner.Private>()

    private fun screenOff() {
        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
    }

    private fun hers(id: Long, reveal: PrivateReveal = PrivateReveal.TAP_TO_PEEK, count: Int = 1) =
        secret(reveal, count = count).copy(contact = Contact(id, "S$id", tier = Tier.PRIVATE))

    private fun handingBack() {
        ShadowSettings.setCanDrawOverlays(true)
        presenter.handBack { back += it }
    }

    @Test
    fun theScreenGoingOffHandsBackWhatWasNeverOpened() {
        handingBack()
        presenter.show(hers(99, count = 2))
        presenter.show(hers(99))
        presenter.show(hers(98, PrivateReveal.SHOW_MESSAGE))
        presenter.show(person(1))
        frames(200)
        screenOff()
        assertEquals(listOf(99L to 3, 98L to 1), back.map { it.contact.id to it.count })
        assertEquals(0, views().size)
        screenOff()
        assertEquals("once", 2, back.size)
    }

    @Test
    fun oneThatWasOpenedOrHadFinishedIsNotHandedBack() {
        handingBack()
        presenter.show(hers(99))
        frames(500)
        touch(MotionEvent.ACTION_DOWN, handle().width / 2f)
        frames(16)
        touch(MotionEvent.ACTION_UP, handle().width / 2f)
        frames(500)
        screenOff()
        assertTrue("peeked at", back.isEmpty())

        presenter.show(hers(99, PrivateReveal.SHOW_MESSAGE))
        frames(200)
        screenOff()
        assertTrue("the words were up", back.isEmpty())

        presenter.show(hers(99))
        assertTrue(goesWithin(12_000))
        screenOff()
        assertTrue("finished", back.isEmpty())
    }

    @Test
    fun aSampleIsNotHandedBack() {
        handingBack()
        presenter.show(hers(99).copy(sample = true))
        frames(200)
        screenOff()
        assertTrue(back.isEmpty())
    }
}
