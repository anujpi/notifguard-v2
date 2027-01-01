package com.anuj.notifguard

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.fragment.app.FragmentActivity
import com.anuj.notifguard.overlay.PrivateAnimationPreview
import com.anuj.notifguard.ui.BiometricVaultLock
import com.anuj.notifguard.ui.GraphOwner
import com.anuj.notifguard.ui.NotifGuardApp
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.components.rememberCamera
import com.anuj.notifguard.ui.theme.GuardTheme

/** FragmentActivity because BiometricPrompt needs one. */
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val graph = (application as? GraphOwner)?.graph ?: return
        val vault = BiometricVaultLock(this)
        setContent {
            GuardTheme {
                CompositionLocalProvider(LocalCamera provides rememberCamera()) {
                    NotifGuardApp(graph, vault) { style, aura, symbol, modifier ->
                        PrivateAnimationPreview(style, aura, symbol, modifier)
                    }
                }
            }
        }
    }
}
