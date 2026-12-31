package com.anuj.notifguard

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import java.io.File

/** Writes app/build/screenshots/<name>.png so the UI can be reviewed without a device. */
fun SemanticsNodeInteraction.saveScreenshot(name: String) {
    val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    File(dir, "$name.png").outputStream().use {
        captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
    }
}
