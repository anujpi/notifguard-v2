package com.anuj.notifguard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.overlay.Banner
import com.anuj.notifguard.overlay.BannerQueue
import com.anuj.notifguard.overlay.CapsuleBanner
import com.anuj.notifguard.overlay.Stage
import com.anuj.notifguard.ui.theme.GuardTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The banner of somebody he didn't pick, who has no colour: it has to be told from the plate. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h430dp-xxhdpi")
class WordsBannerShotTest {
    @get:Rule val compose = createComposeRule()

    private val group = Banner.Group(Contact(-7, "Hostel B Wing", ContactKind.GROUP), "Hostel B Wing", "Vivek", "WhatsApp", "exam got moved to Monday, 9 am", {})
    private val person = Banner.Person(Contact(-8, "Vivek"), "WhatsApp", "is the exam on Monday?", {})

    private fun shot(name: String, banner: Banner, behind: Color) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            GuardTheme {
                val density = LocalDensity.current.density
                val stage = Stage(384 * density, density, 192 * density, 17 * density, 6 * density, 34 * density)
                Box(Modifier.fillMaxSize().background(behind)) { CapsuleBanner(BannerQueue.Entry(1, banner, 1), stage, {}) }
            }
        }
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().saveScreenshot(name)
    }

    @Test fun onDark() = shot("words-banner-group", group, Color(0xFF0E1114))
    @Test fun onLight() = shot("words-banner-person", person, Color.White)

    @Test
    @Config(sdk = [34], qualifiers = "w384dp-h430dp-xxhdpi", fontScale = 1.5f)
    fun large() = shot("words-banner-group-large", group, Color(0xFF0E1114))
}
