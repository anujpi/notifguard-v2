package com.anuj.notifguard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.BannerStyle
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.overlay.Act
import com.anuj.notifguard.overlay.Banner
import com.anuj.notifguard.overlay.BannerPlate
import com.anuj.notifguard.overlay.BannerQueue
import com.anuj.notifguard.overlay.Stage
import com.anuj.notifguard.ui.theme.GuardTheme
import com.anuj.notifguard.ui.theme.cord
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Every arrival of a picked person's or group's banner, as a sheet of moments in reading order. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h215dp-xhdpi")
class BannerFilmstripTest {
    @get:Rule val compose = createComposeRule()

    @Test fun marble() = strip("marble", BannerStyle.MARBLE, group = false, full = true)
    @Test fun marbleGroup() = strip("marble-group", BannerStyle.MARBLE, group = true, full = true)
    @Test fun marbleShort() = strip("marble-short", BannerStyle.MARBLE, group = false, full = false)
    @Test fun cat() = strip("cat", BannerStyle.CAT, group = false, full = true)
    @Test fun catGroup() = strip("cat-group", BannerStyle.CAT, group = true, full = true)
    @Test fun catShort() = strip("cat-short", BannerStyle.CAT, group = false, full = false)
    @Test fun sloth() = strip("sloth", BannerStyle.SLOTH, group = false, full = true)
    @Test fun slothGroup() = strip("sloth-group", BannerStyle.SLOTH, group = true, full = true)
    @Test fun slothShort() = strip("sloth-short", BannerStyle.SLOTH, group = false, full = false)

    /** The clock's place at the top left, and 4 dp round it: nothing of a banner may come there, in any frame. */
    private fun assertClockClear(shot: Bitmap, where: String) {
        val px = 2
        val bare = shot.getPixel(0, 0)
        for (y in (8 - 4) * px until (23 + 4) * px) for (x in (16 - 4) * px until (52 + 4) * px) {
            assertEquals("$where: $x, $y", bare, shot.getPixel(x, y))
        }
    }

    private fun strip(name: String, style: BannerStyle, group: Boolean, full: Boolean) {
        val banner = if (group) Banner.Group(Contact(2, "Goa", aura = Aura.GOLD, bannerStyle = style), "Goa trip", "Kabir", "WhatsApp", "who is booking the train? seats are going fast", {})
        else Banner.Person(Contact(1, "Rahul", aura = Aura.ROSE, bannerStyle = style), "WhatsApp", "bro are you coming to the library or should I keep the seat", {})
        val act = Act(banner, full, reduced = false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            GuardTheme {
                val d = LocalDensity.current.density
                val stage = Stage(384 * d, d, 192 * d, 17 * d, 6 * d, 34 * d)
                LaunchedEffect(Unit) { act.enter() }
                Box(Modifier.fillMaxSize().background(if (group) Color.White else Color(0xFF0E1114))) {
                    BannerPlate(BannerQueue.Entry(1, banner, 1), stage, act, Modifier)
                }
            }
        }
        val frames = if (full) (1..24).map { it * 80L } else (1..8).map { it * 64L }
        val across = 4
        val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        var sheet: Bitmap? = null
        var at = 0L
        var i = 0
        // Every frame of a 60 Hz screen is looked at; some of them go on the sheet.
        for (ms in 0..frames.last() step 16) {
            compose.mainClock.advanceTimeBy(ms - at)
            at = ms
            val shot = view.run { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) } }
            assertClockClear(shot, "$name at $ms ms")
            if (ms !in frames) continue
            val all = sheet ?: Bitmap.createBitmap(shot.width * across, shot.height * ((frames.size + across - 1) / across), Bitmap.Config.ARGB_8888).also { sheet = it }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 24f; color = if (group) 0xFF222222.toInt() else 0xFFEEEEEE.toInt() }
            Canvas(all).apply {
                save()
                translate((i % across) * shot.width.toFloat(), (i / across) * shot.height.toFloat())
                clipRect(0, 0, shot.width, shot.height)
                drawBitmap(shot, 0f, 0f, null)
                drawText("9:41", 48f, 43f, paint)
                drawText("$ms", 20f, shot.height - 16f, paint)
                restore()
            }
            i++
        }
        val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
        File(dir, "arrive-$name.png").outputStream().use { sheet!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
