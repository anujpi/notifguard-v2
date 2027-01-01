package com.anuj.notifguard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.SemanticsNodeInteraction
import java.io.File

/**
 * Writes app/build/screenshots/<name>.png so the UI can be reviewed without a device.
 * Draws in software: captureToImage() waits for a frame that never comes under Robolectric.
 */
fun SemanticsNodeInteraction.saveScreenshot(name: String): Bitmap =
    (fetchSemanticsNode().root as ViewRootForTest).view.saveScreenshot(name)

fun View.saveScreenshot(name: String, after: View.(Bitmap) -> Unit = {}): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    draw(Canvas(bitmap))
    after(bitmap)
    val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return bitmap
}
