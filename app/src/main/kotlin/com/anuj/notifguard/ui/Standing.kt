package com.anuj.notifguard.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import com.anuj.notifguard.core.Contact
import kotlinx.coroutines.delay

/** [saved] as they stand at this hour. Only to look at: what he changes is the saved one. */
@Composable
fun standing(saved: List<Contact>): List<Contact> {
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(20_000); value = System.currentTimeMillis() } }
    val standing = remember(saved, now) { saved.map { it.standing(maxOf(now, System.currentTimeMillis())) } }
    // The same list for as long as nothing changes, so that the clock alone redraws nothing.
    return remember(standing) { standing }
}
