package com.anuj.notifguard

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.fragment.app.FragmentActivity
import com.anuj.notifguard.overlay.PrivateAnimationPreview
import com.anuj.notifguard.service.PrivateNotes
import com.anuj.notifguard.ui.Asked
import com.anuj.notifguard.ui.BiometricVaultLock
import com.anuj.notifguard.ui.GraphOwner
import com.anuj.notifguard.ui.NotifGuardApp
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.components.rememberCamera
import com.anuj.notifguard.ui.theme.GuardTheme
import kotlinx.coroutines.flow.MutableStateFlow

/** FragmentActivity because BiometricPrompt needs one. */
class MainActivity : FragmentActivity() {
    /** Whose private messages to open, asked for from the shade. */
    private val vaultOf = MutableStateFlow<Long?>(null)
    /** What he asked to answer, from a banner. */
    private val answerOf = MutableStateFlow<Asked?>(null)

    override fun onNewIntent(intent: Intent) {
        val safe = known(intent)
        super.onNewIntent(safe)
        asked(safe)
    }

    override fun onResume() {
        super.onResume()
        PrivateNotes.allowedAgain.value++
        (application as? GuardApp)?.watchdog?.check()
    }

    private fun asked(intent: Intent) {
        intent.getLongExtra(VAULT_OF, 0).takeIf { it != 0L }?.let { vaultOf.value = it }
        val contact = intent.getLongExtra(ANSWER_OF, 0)
        val key = intent.getStringExtra(ANSWER_KEY)
        if (contact > 0 && key != null) answerOf.value = Asked(contact, key)
    }

    companion object {
        const val VAULT_OF = "vault_of"
        const val ANSWER_OF = "answer_of"
        const val ANSWER_KEY = "answer_key"

        /**
         * [intent] with nothing in it but what this app puts there. Any app can open this one, and with something in it
         * that can't be read, the first look at it would take the app down, and the guard with it.
         */
        internal fun known(intent: Intent?): Intent {
            val safe = (if (intent == null) Intent() else Intent(intent)).replaceExtras(null as Bundle?)
            runCatching {
                val vault = intent?.getLongExtra(VAULT_OF, 0) ?: 0
                val answer = intent?.getLongExtra(ANSWER_OF, 0) ?: 0
                val key = intent?.getStringExtra(ANSWER_KEY)
                if (vault != 0L) safe.putExtra(VAULT_OF, vault)
                if (answer != 0L) safe.putExtra(ANSWER_OF, answer).putExtra(ANSWER_KEY, key)
            }
            return safe
        }

        /**
         * Opens the app from a notification or tile. [from] only keeps the intents apart: Android takes two that differ
         * in their extras alone for one, and each would overwrite the other's. Nothing reads it.
         */
        fun opening(context: Context, from: String): Intent =
            Intent(context, MainActivity::class.java).setData(Uri.parse("raku://$from"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Before Android or anything else reads it.
        intent = known(intent)
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val graph = (application as? GraphOwner)?.graph ?: return
        val vault = BiometricVaultLock(this)
        if (savedInstanceState == null) asked(intent)
        setContent {
            GuardTheme {
                CompositionLocalProvider(LocalCamera provides rememberCamera()) {
                    NotifGuardApp(graph, vault, vaultOf, answerOf) { style, aura, symbol, modifier ->
                        PrivateAnimationPreview(style, aura, symbol, modifier)
                    }
                }
            }
        }
    }
}
