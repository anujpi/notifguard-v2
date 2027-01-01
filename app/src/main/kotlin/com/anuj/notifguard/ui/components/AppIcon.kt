package com.anuj.notifguard.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** Other apps' icons, each loaded once. */
class AppIcons(private val load: (String, Int) -> Bitmap?) {
    private val loaded = ConcurrentHashMap<String, ImageBitmap>()
    private val missing = ConcurrentHashMap.newKeySet<String>()

    fun ready(app: String): ImageBitmap? = loaded[app]
    fun isMissing(app: String) = app in missing
    fun load(app: String): ImageBitmap? = loaded[app] ?: load(app, SIDE)?.asImageBitmap()?.also { loaded[app] = it } ?: null.also { missing += app }

    /** Every one of [apps] not yet known, one after another. Off the main thread only; stops with its coroutine. */
    suspend fun warm(apps: List<String>) = apps.distinct().forEach {
        currentCoroutineContext().ensureActive()
        if (!isMissing(it)) load(it)?.prepareToDraw()
    }

    private companion object { const val SIDE = 144 }
}

val LocalAppIcons = staticCompositionLocalOf { AppIcons { _, _ -> null } }

/** An app as its own icon, all cut to one shape. An app that is gone shows its first letter. Says nothing aloud: its name stands beside it. */
@Composable
fun AppIcon(app: String, name: String, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val icons = LocalAppIcons.current
    val image by produceState(icons.ready(app), app, icons) { if (value == null) value = withContext(Dispatchers.IO) { icons.load(app) } }
    val shape = RoundedCornerShape(size * 0.25f)
    Box(modifier.size(size).clip(shape).background(LocalBoard.current.low).clearAndSetSemantics {}, Alignment.Center) {
        val icon = image
        if (icon != null) Image(icon, null, Modifier.size(size))
        else if (icons.isMissing(app)) Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = LocalBoard.current.ink)
    }
}
