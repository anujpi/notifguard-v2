package com.anuj.notifguard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.PrivateReveal
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.overlay.Banner
import com.anuj.notifguard.overlay.BannerQueue
import com.anuj.notifguard.overlay.CapsuleBanner
import com.anuj.notifguard.overlay.PrivateAnimationPreview
import com.anuj.notifguard.overlay.PrivateHandle
import com.anuj.notifguard.overlay.Stage
import com.anuj.notifguard.overlay.drawPrivate
import com.anuj.notifguard.overlay.heldAlpha
import com.anuj.notifguard.overlay.lit
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.ui.theme.GreenBoard
import com.anuj.notifguard.ui.theme.GuardTheme
import com.anuj.notifguard.ui.theme.cord
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h430dp-xxhdpi")
class BannerScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val person = Banner.Person(Contact(1, "Aarav", aura = Aura.OCEAN, symbol = "🎸"), "WhatsApp", "bro are you coming tonight? we saved you a seat near the front, don't be late again", {})
    private val group = Banner.Group(Contact(2, "College", aura = Aura.GOLD, symbol = "🎓"), "CSE Third Year 2027", "Priya", "WhatsApp", "Lab moved to 2 PM tomorrow", {})
    private val secret = Banner.Private(Contact(3, "SecretName", tier = Tier.PRIVATE, aura = Aura.ROSE, symbol = "🌙"), "miss you. call me when you're free?", 2, PrivateReveal.TAP_TO_PEEK, {})

    @Composable
    private fun Screen(light: Boolean, content: @Composable (Stage) -> Unit) {
        GuardTheme {
            val density = LocalDensity.current.density
            val stage = Stage(384 * density, density, 192 * density, 17 * density, 6 * density, 34 * density)
            Box(Modifier.fillMaxSize().background(if (light) Color.White else Color(0xFF0E1114))) {
                Column { repeat(6) { Text("Some app content row $it", Modifier.fillMaxWidth().height(60.dp), color = Color.Gray) } }
                content(stage)
            }
        }
    }

    private fun banner(name: String, banner: Banner, light: Boolean, count: Int = 1, frames: List<Long> = listOf(1500)) {
        compose.mainClock.autoAdvance = false
        compose.setContent { Screen(light) { CapsuleBanner(BannerQueue.Entry(1, banner, count), it, {}) } }
        var at = 0L
        frames.forEach {
            compose.mainClock.advanceTimeBy(it - at)
            at = it
            compose.onRoot().saveScreenshot(if (frames.size == 1) name else "$name-$it")
        }
    }

    @Test fun personDark() = banner("banner-person", person, false, frames = listOf(64, 96, 128, 224, 352, 1500, 5064, 5250))
    @Test fun personLight() = banner("banner-person-light", person, true, count = 3)
    @Test fun hindi() = banner("banner-hindi", Banner.Person(Contact(5, "अनुष्का शर्मा", aura = Aura.JADE), "WhatsApp", "कल की क्लास के नोट्स भेज दूँगी, चिंता मत करो। शुक्रिया!", {}), false)

    @Test fun groupDark() = banner("banner-group", group, false)
    @Test fun groupLight() = banner("banner-group-light", group, true)

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h430dp-xxhdpi", fontScale = 1.5f)
    fun longNamesInLargeText() {
        val long = Banner.Group(Contact(4, "Batch", aura = Aura.LIME), "CSE Third Year 2027 (Section B, official, no spam)", "Venkatanarasimha", "Microsoft Teams", "The lab has moved to 2 PM tomorrow, bring the record book and your ID card", {})
        banner("banner-group-large-text", long, true, count = 12)
    }

    private fun private(name: String, light: Boolean) {
        compose.mainClock.autoAdvance = false
        compose.setContent { Screen(light) { PrivateHandle(BannerQueue.Entry(1, secret, 2), it, true, {}, {}) } }
        compose.mainClock.advanceTimeBy(600)
        compose.onRoot().saveScreenshot("$name-resting")
        compose.onNodeWithContentDescription("Private message").performClick()
        compose.mainClock.advanceTimeBy(150)
        compose.onRoot().saveScreenshot("$name-opening")
        compose.mainClock.advanceTimeBy(1200)
        compose.onRoot().saveScreenshot("$name-peek")
    }

    @Test fun privateDark() = private("banner-private", false)
    @Test fun privateLight() = private("banner-private-light", true)

    /** The animation's last frame, held as the system holds it, beside the first and last of what rests. */
    @Test
    fun handover() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Screen(false) { stage ->
                val held = LocalContext.current.heldAlpha()
                Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = held; translationX = -110.dp.toPx() }) {
                    drawPrivate(PrivateStyle.AFTERGLOW, 1f, stage, Aura.ROSE.cord.lit(held))
                }
                Box(Modifier.offset(x = 110.dp)) { PrivateHandle(BannerQueue.Entry(1, secret, 1), stage, true, {}, {}) }
            }
        }
        compose.mainClock.advanceTimeBy(32)
        compose.onRoot().saveScreenshot("banner-handover-first")
        compose.mainClock.advanceTimeBy(600)
        compose.onRoot().saveScreenshot("banner-handover-risen")
    }

    @Test
    fun preview() = preview("preview")

    @Test
    @Config(sdk = [34], qualifiers = "w340dp-h430dp-xxhdpi", fontScale = 1.5f)
    fun previewNarrow() = preview("preview-narrow")

    private fun preview(name: String) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            GuardTheme {
                Column(Modifier.fillMaxSize().background(GreenBoard.ground).padding(24.dp)) {
                    PrivateAnimationPreview(PrivateStyle.AFTERGLOW, Aura.ROSE, "🌙")
                }
            }
        }
        // The throw is worked out off the main thread, in real time.
        Thread.sleep(1_500)
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().saveScreenshot("$name-running")
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().saveScreenshot("$name-resting")
    }
}
