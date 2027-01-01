package com.anuj.notifguard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The launcher icon as Samsung and a round launcher cut it, its one-colour version, and the quick settings tile. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IconScreenshotTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun draw(id: Int, canvas: Canvas, size: Int, tint: Int? = null) {
        val d: Drawable = context.getDrawable(id)!!.mutate()
        if (tint != null) d.setTint(tint)
        d.setBounds(0, 0, size, size)
        d.draw(canvas)
    }

    /** Launchers show the middle 72 of the 108 units. */
    private fun Canvas.masked(at: Float, size: Int, corner: Float, content: Canvas.() -> Unit) {
        save()
        translate(at, 24f)
        clipPath(Path().apply { addRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), size * corner, size * corner, Path.Direction.CW) })
        translate(-size * 0.25f, -size * 0.25f)
        content()
        restore()
    }

    @Test
    fun icons() {
        val size = 288
        val full = size * 3 / 2
        val sheet = Bitmap.createBitmap(1660, 336, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(0xFF6E7A80.toInt())
        listOf(0.36f, 0.5f).forEachIndexed { i, corner ->
            canvas.masked(24f + i * 312, size, corner) {
                draw(R.drawable.ic_launcher_background, this, full)
                draw(R.drawable.ic_launcher_foreground, this, full)
            }
        }
        canvas.masked(648f, size, 0.36f) {
            drawColor(0xFFD7E3F7.toInt())
            draw(R.drawable.ic_launcher_monochrome, this, full, 0xFF24406B.toInt())
        }
        canvas.save()
        canvas.translate(980f, 24f)
        draw(R.drawable.ic_tile, canvas, 288, 0xFFFFFFFF.toInt())
        canvas.restore()
        // At the sizes they are really seen.
        canvas.save()
        canvas.translate(1330f, 24f)
        draw(R.drawable.ic_tile, canvas, 72, 0xFFFFFFFF.toInt())
        canvas.translate(0f, 100f)
        canvas.masked(0f, 144, 0.36f) {
            draw(R.drawable.ic_launcher_background, this, 216)
            draw(R.drawable.ic_launcher_foreground, this, 216)
        }
        canvas.restore()
        val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
        File(dir, "icons.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
