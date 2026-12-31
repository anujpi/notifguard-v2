package com.anuj.notifguard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.ui.components.Orb
import com.anuj.notifguard.ui.theme.GuardColors
import com.anuj.notifguard.ui.theme.GuardTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h832dp-xxhdpi")
class OrbScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun sizesAndEnergies() {
        compose.setContent {
            GuardTheme {
                Column(
                    Modifier.fillMaxSize().background(GuardColors.Ink).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Orb(Aura.ROSE, 260.dp, energy = 1f)
                    Row { listOf(0f, 0.5f, 1f).forEach { Orb(Aura.EMBER, 110.dp, symbol = "🌙", energy = it) } }
                    Row { listOf(Aura.OCEAN, Aura.JADE, Aura.GOLD).forEach { Orb(it, 110.dp, energy = 0.7f) } }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Aura.entries.forEach { Orb(it, 28.dp, energy = 0.7f) }
                    }
                    Row(Modifier.background(Color.White).padding(12.dp)) {
                        listOf(Aura.ROSE, Aura.ORCHID, Aura.ICE).forEach { Orb(it, 90.dp, symbol = "⭐") }
                    }
                }
            }
        }
        compose.onRoot().saveScreenshot("orbs")
    }
}
