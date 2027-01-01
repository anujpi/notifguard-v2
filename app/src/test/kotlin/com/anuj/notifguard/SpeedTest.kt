package com.anuj.notifguard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Picture
import android.os.Looper
import android.view.View
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.core.BannerStyle
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.PrivateReveal
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.overlay.Banner
import com.anuj.notifguard.overlay.OverlayBannerPresenter
import com.anuj.notifguard.service.Rig
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowSettings
import java.time.Duration

/**
 * How long a message takes to be readable, and what a frame costs. Frames are counted, so those checks are exact; the
 * milliseconds are this machine's and are only printed, to compare one version with the next.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h800dp-xhdpi")
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class SpeedTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val presenter = OverlayBannerPresenter(context)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun frame() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME))

    @Suppress("UNCHECKED_CAST")
    private fun views(): List<View> {
        val type = Class.forName("android.view.WindowManagerGlobal")
        val global = type.getMethod("getInstance").invoke(null)
        return (type.getDeclaredField("mViews").apply { isAccessible = true }.get(global) as List<View>).toList()
    }

    @Before
    fun holdFrames() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME))
        ShadowSettings.setCanDrawOverlays(true)
    }

    @After
    fun tearDown() {
        presenter.dismissAll()
        idle()
    }

    private fun person(style: BannerStyle, id: Long = 1L + style.ordinal) =
        Banner.Person(Contact(id, "Rahul", bannerStyle = style), "WhatsApp", "are you coming to the library", {})

    /** The plate's colour anywhere near the middle of its text. */
    private fun plateShows(view: View): Boolean {
        if (view.width == 0 || view.height == 0) return false
        val shot = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(shot))
        return shot.getPixel(view.width * 2 / 3, view.height * 4 / 5) ushr 24 == 255
    }

    @Test
    fun a_firstBannerColdThenWarm() {
        val times = (1..6).map { i ->
            val from = System.nanoTime()
            presenter.show(person(BannerStyle.MARBLE, 100L + i))
            idle()
            frame()
            val took = (System.nanoTime() - from) / 1_000_000.0
            presenter.dismissAll()
            idle()
            took
        }
        println("SPEED banner on screen, first then later ms: " + times.joinToString { "%.0f".format(it) })
    }

    /** The same, after what the app does by itself once it knows its contacts. */
    @Test
    fun a_firstPrivateOneAfterARehearsal() {
        presenter.warm(listOf(Contact(1, "A", bannerStyle = BannerStyle.CAT), Contact(2, "B", tier = Tier.PRIVATE, privateStyle = PrivateStyle.CAT)))
        repeat(160) { frame() }
        assertTrue("the rehearsal is over", views().isEmpty())
        val from = System.nanoTime()
        presenter.show(Banner.Private(Contact(2, "B", tier = Tier.PRIVATE, privateStyle = PrivateStyle.CAT), "hi", 1, PrivateReveal.TAP_TO_PEEK) {})
        idle()
        frame()
        println("SPEED private after a rehearsal ms: %.0f".format((System.nanoTime() - from) / 1_000_000.0))
    }

    @Test
    fun b_theMessageIsThereWithinTheFirstFrames() {
        for (style in BannerStyle.entries) {
            presenter.show(person(style))
            idle()
            var at = 0
            while (!plateShows(views().last()) && at < 30) {
                frame()
                at++
            }
            println("SPEED message readable, $style: frame $at, ${at * FRAME} ms")
            assertTrue("$style took $at frames", at <= 1)
            presenter.dismissAll()
            idle()
        }
    }

    /** "Show the message" means at once, whichever animation they have, and never where a screenshot can take it. */
    @Test
    fun b_privateWordsAreThereWithinTheFirstFrames() {
        for (style in PrivateStyle.entries) {
            val contact = Contact(70L + style.ordinal, "x", tier = Tier.PRIVATE, privateStyle = style)
            presenter.show(Banner.Private(contact, "hi", 1, PrivateReveal.SHOW_MESSAGE) {})
            idle()
            var at = 0
            while (!plateShows(views().last()) && at < 30) {
                frame()
                at++
            }
            println("SPEED private words readable, $style: frame $at, ${at * FRAME} ms")
            assertTrue("$style took $at frames", at <= 1)
            views().forEach { assertTrue((it.layoutParams as WindowManager.LayoutParams).flags and WindowManager.LayoutParams.FLAG_SECURE != 0) }
            presenter.dismissAll()
            idle()
        }
    }

    @Test
    fun c_whatAFrameCosts() {
        fun measure(name: String, banner: Banner) {
            presenter.show(banner)
            idle()
            val costs = ArrayList<Double>()
            repeat(120) {
                frame()
                val from = System.nanoTime()
                for (view in views()) if (view.width > 0 && view.height > 0) {
                    val picture = Picture()
                    view.draw(picture.beginRecording(view.width, view.height))
                    picture.endRecording()
                }
                costs += (System.nanoTime() - from) / 1_000_000.0
            }
            costs.sort()
            println("SPEED frame cost $name ms: median %.2f, worst tenth %.2f, worst %.2f".format(costs[60], costs[108], costs[119]))
            presenter.dismissAll()
            idle()
        }
        repeat(2) {
            BannerStyle.entries.forEach { measure("$it", person(it, 10L * (it.ordinal + 1) + System.nanoTime() % 1_000_000 * 100)) }
            PrivateStyle.entries.forEach {
                measure("private $it", Banner.Private(Contact(50L + it.ordinal, "x", tier = Tier.PRIVATE, privateStyle = it), "hi", 1, PrivateReveal.TAP_TO_PEEK) {})
            }
        }
    }

    @Test
    fun d_decidingWhatToDo() {
        val rig = Rig(PRIYA, RAHUL, COLLEGE)
        val times = (1..400).map {
            val posted = Fake.dm("Rahul", "message $it", time = 1_000L + it * 2_000)
            val from = System.nanoTime()
            rig.post(posted)
            (System.nanoTime() - from) / 1_000_000.0
        }.drop(100).sorted()
        println("SPEED notification to banner asked for ms: median %.2f, worst hundredth %.2f".format(times[150], times[297]))
    }

    private companion object {
        const val FRAME = 16L
    }
}
