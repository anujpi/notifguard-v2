package com.anuj.notifguard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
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

@RunWith(RobolectricTestRunner::class)
class ThemeScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun auras() {
        compose.setContent {
            GuardTheme {
                Column(Modifier.fillMaxSize().background(GuardColors.Ink).padding(24.dp)) {
                    Text("Quiet, except for them.", style = MaterialTheme.typography.displayMedium, color = GuardColors.Text)
                    Aura.entries.chunked(3).forEach { row ->
                        Row { row.forEach { Orb(it, 110.dp, symbol = "🌙", energy = 1f) } }
                    }
                }
            }
        }
        compose.onRoot().saveScreenshot("theme-auras")
    }
}
