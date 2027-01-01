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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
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
    private val colours = ConcurrentHashMap<String, Color>()
    private val missing = ConcurrentHashMap.newKeySet<String>()

    fun ready(app: String): ImageBitmap? = loaded[app]
    fun isMissing(app: String) = app in missing
    fun load(app: String): ImageBitmap? = loaded[app] ?: load(app, SIDE)?.asImageBitmap()?.also { loaded[app] = it } ?: null.also { missing += app }

    /** The colour an app is known by, or null for one with none, such as a black and white icon. Off the main thread only. */
    fun colour(app: String): Color? = (colours[app] ?: load(app)?.let { mainColour(it.asAndroidBitmap()) }?.also { colours[app] = it })?.takeIf { it != Color.Unspecified }

    fun knownColour(app: String): Color? = colours[app]?.takeIf { it != Color.Unspecified }

    /** Every one of [apps] not yet known, one after another. Off the main thread only; stops with its coroutine. */
    suspend fun warm(apps: List<String>) = apps.distinct().forEach {
        currentCoroutineContext().ensureActive()
        if (!isMissing(it)) load(it)?.prepareToDraw()
    }

    private companion object { const val SIDE = 144 }
}

/** The strongest of a few hue bands over the icon, light enough to be seen on the board. */
internal fun mainColour(icon: Bitmap): Color {
    val small = Bitmap.createScaledBitmap(if (icon.config == Bitmap.Config.HARDWARE) icon.copy(Bitmap.Config.ARGB_8888, false) else icon, 24, 24, true)
    val weight = FloatArray(12)
    val sum = Array(12) { FloatArray(3) }
    val hsv = FloatArray(3)
    for (y in 0 until 24) for (x in 0 until 24) {
        val p = small.getPixel(x, y)
        if (android.graphics.Color.alpha(p) < 200) continue
        android.graphics.Color.colorToHSV(p, hsv)
        if (hsv[1] < 0.3f || hsv[2] < 0.3f) continue
        // Half a band on, so that reds, on both sides of 0, count together.
        val band = ((hsv[0] + 15f) / 30f).toInt() % 12
        val w = hsv[1] * hsv[2]
        weight[band] += w
        sum[band][0] += android.graphics.Color.red(p) * w
        sum[band][1] += android.graphics.Color.green(p) * w
        sum[band][2] += android.graphics.Color.blue(p) * w
    }
    val best = weight.indices.maxBy { weight[it] }
    val w = weight[best]
    if (w < 12f) return Color.Unspecified
    var c = Color(sum[best][0] / w / 255f, sum[best][1] / w / 255f, sum[best][2] / w / 255f)
    while (c.luminance() < 0.3f) c = lerp(c, Color.White, 0.12f)
    return c
}

val LocalAppIcons = staticCompositionLocalOf { AppIcons { _, _ -> null } }

/** See [AppIcons.colour]; null until it is known. */
@Composable
fun appColour(app: String): Color? {
    val icons = LocalAppIcons.current
    val colour by produceState(icons.knownColour(app), app, icons) { if (value == null) value = withContext(Dispatchers.IO) { icons.colour(app) } }
    return colour
}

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
