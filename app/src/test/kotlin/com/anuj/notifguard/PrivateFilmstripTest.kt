package com.anuj.notifguard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.overlay.Stage
import com.anuj.notifguard.overlay.drawPrivate
import com.anuj.notifguard.overlay.handDrawn
import com.anuj.notifguard.overlay.sampleSymbol
import com.anuj.notifguard.overlay.suggestedSymbols
import androidx.compose.ui.graphics.toArgb
import com.anuj.notifguard.ui.theme.Steel
import com.anuj.notifguard.ui.theme.cord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import androidx.compose.ui.graphics.Canvas as ComposeCanvas

/** Composites the animation over a mock phone exactly as the window system would: 0.8 alpha, status bar on top. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrivateFilmstripTest {
    private val scale = 1.5f
    private val width = (384 * scale).toInt()
    private val height = (330 * scale).toInt()
    private val frames = floatArrayOf(0.08f, 0.2f, 0.36f, 0.5f, 0.62f, 0.73f, 0.84f, 1f)

    @Test fun plugIn() = strips("plug-in", PrivateStyle.AFTERGLOW, Aura.ROSE, null)
    @Test fun plugInOcean() = strips("plug-in-ocean", PrivateStyle.AFTERGLOW, Aura.OCEAN, null)
    @Test fun wind() = strips("wind", PrivateStyle.HEARTBEAT, Aura.EMBER, null)

    /** The second style every few frames of a 120 Hz screen, close up. */
    @Test fun windClose() {
        for (light in listOf(false, true)) {
            val px = 3f
            val w = (240 * px).toInt()
            val h = (112 * px).toInt()
            val count = 48
            val columns = 6
            val sheet = Bitmap.createBitmap((w + 6) * columns, (h + 6) * (count / columns), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheet)
            canvas.drawColor(0xFF808080.toInt())
            val stage = Stage.preview(w.toFloat(), across = 240f)
            for (i in 0 until count) {
                canvas.save()
                canvas.translate((i % columns) * (w + 6f), (i / columns) * (h + 6f))
                canvas.clipRect(0, 0, w, h)
                canvas.drawColor(if (light) 0xFFFFFFFF.toInt() else 0xFF0E1114.toInt())
                val layer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                CanvasDrawScope().draw(Density(px), LayoutDirection.Ltr, ComposeCanvas(layer.asImageBitmap()), Size(w.toFloat(), h.toFloat())) {
                    drawPrivate(PrivateStyle.HEARTBEAT, (i + 1f) / count, stage, Aura.EMBER.cord)
                }
                canvas.drawBitmap(layer, 0f, 0f, null)
                canvas.restore()
            }
            save("wind-close-${if (light) "light" else "dark"}", sheet)
        }
    }

    /** What stays, at the size a phone shows it: a plain hole, a big one and none. */
    @Test fun windRest() {
        val px = 3f
        val w = (96 * px).toInt()
        val h = (96 * px).toInt()
        val sheet = Bitmap.createBitmap(w * 3, h * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        for (light in 0..1) for (kind in 0..2) {
            val stage = Stage(w.toFloat(), px, w / 2f, 17 * px, (if (kind == 1) 11f else 6f) * px, 34 * px, camera = kind != 2)
            canvas.save()
            canvas.translate(kind * w.toFloat(), light * h.toFloat())
            canvas.clipRect(0, 0, w, h)
            canvas.drawColor(if (light == 1) 0xFFFFFFFF.toInt() else 0xFF000000.toInt())
            val layer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            CanvasDrawScope().draw(Density(px), LayoutDirection.Ltr, ComposeCanvas(layer.asImageBitmap()), Size(w.toFloat(), h.toFloat())) {
                drawPrivate(PrivateStyle.HEARTBEAT, 1f, stage, Aura.EMBER.cord)
            }
            canvas.drawBitmap(layer, 0f, 0f, null)
            canvas.restore()
        }
        save("wind-rest", sheet)
    }
    @Test fun drawLoop() = strips("draw-loop", PrivateStyle.STARDUST, Aura.ORCHID, null)
    @Test fun drawMoon() = strips("draw-moon", PrivateStyle.STARDUST, Aura.GOLD, "\uD83C\uDF19")
    @Test fun drawFlower() = strips("draw-flower", PrivateStyle.STARDUST, Aura.ROSE, "\uD83C\uDF38")

    @Test fun drawStar() = strips("draw-star", PrivateStyle.STARDUST, Aura.LIME, "\u2B50")

    @Test fun marble() = strips("lone-marble", PrivateStyle.MARBLE, Aura.ROSE, null)
    @Test fun cat() = strips("lone-cat", PrivateStyle.CAT, Aura.GOLD, null)
    @Test fun sloth() = strips("lone-sloth", PrivateStyle.SLOTH, Aura.OCEAN, null)

    /** The window that stays behind is 96 dp wide and [Stage.restHeight] tall; anything outside would be cut off. */
    @Test fun whatRestsFitsTheWindowThatStays() {
        val px = 2f
        val w = (384 * px).toInt()
        val h = (250 * px).toInt()
        for (style in PrivateStyle.entries) {
            val stage = Stage.preview(w.toFloat())
            stage.prepare(style)
            val shot = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            CanvasDrawScope().draw(Density(px), LayoutDirection.Ltr, ComposeCanvas(shot.asImageBitmap()), Size(w.toFloat(), h.toFloat())) {
                drawPrivate(style, 1f, stage, Aura.ROSE.cord)
            }
            for (y in 0 until h) for (x in 0 until w) if (android.graphics.Color.alpha(shot.getPixel(x, y)) > 8) {
                assertTrue("$style at $x, $y", kotlin.math.abs(x - w / 2) <= 48 * px && y <= stage.restHeight)
            }
        }
    }

    /** The bare end of Plug in's tail is steel, over black and over white. */
    @Test fun plugInRestsInSteel() {
        val px = 3f
        val w = (96 * px).toInt()
        val h = (104 * px).toInt()
        val stage = Stage(w.toFloat(), px, w / 2f, 17 * px, 6 * px, 34 * px)
        stage.prepare(PrivateStyle.AFTERGLOW)
        for (light in listOf(false, true)) {
            val layer = frame(PrivateStyle.AFTERGLOW, 1f, stage, w, h, px)
            val drawn = (0 until h).filter { y -> (0 until w).any { android.graphics.Color.alpha(layer.getPixel(it, y)) > 8 } }
            val steel = (drawn.last() - (10 * px).toInt()..drawn.last()).sumOf { y -> (0 until w).count { layer.getPixel(it, y) == Steel.toArgb() } }
            assertTrue("no steel at the end: $steel", steel > 10)
            val sheet = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(sheet).apply {
                drawColor(if (light) 0xFFFFFFFF.toInt() else 0xFF0E1114.toInt())
                drawBitmap(layer, 0f, 0f, null)
            }
            save("plug-rest-${if (light) "light" else "dark"}", sheet)
        }
    }

    /** The last ten of twenty moments, on dark and on light. */
    @Test fun plugInEnd() {
        val px = 1.5f
        val w = (384 * px).toInt()
        val h = (150 * px).toInt()
        val stage = Stage.preview(w.toFloat())
        stage.prepare(PrivateStyle.AFTERGLOW)
        val sheet = Bitmap.createBitmap((w + 6) * 2, (h + 6) * 10, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(0xFF808080.toInt())
        for (light in 0..1) for (i in 0..9) {
            canvas.save()
            canvas.translate(light * (w + 6f), i * (h + 6f))
            canvas.clipRect(0, 0, w, h)
            canvas.drawColor(if (light == 1) 0xFFFFFFFF.toInt() else 0xFF0E1114.toInt())
            canvas.drawBitmap(frame(PrivateStyle.AFTERGLOW, (11 + i) / 20f, stage, w, h, px), 0f, 0f, null)
            canvas.restore()
        }
        save("plug-end", sheet)
    }

    private fun frame(style: PrivateStyle, progress: Float, stage: Stage, w: Int, h: Int, px: Float): Bitmap {
        val layer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        CanvasDrawScope().draw(Density(px), LayoutDirection.Ltr, ComposeCanvas(layer.asImageBitmap()), Size(w.toFloat(), h.toFloat())) {
            drawPrivate(style, progress, stage, Aura.ROSE.cord)
        }
        return layer
    }

    /** Every offered symbol and three typed ones, as they stay by the camera: at phone size and large. */
    @Test fun drawRest() {
        val typed = listOf("🍎", "⚡", "🎸")
        val symbols = suggestedSymbols + typed
        for ((name, px, progress) in listOf(Triple("draw-rest", 3f, 1f), Triple("draw-large", 3f, 0.7f))) {
            val w = if (progress == 1f) 100 else 220
            val h = if (progress == 1f) 100 else 215
            val cell = (w * px).toInt()
            val tall = (h * px).toInt()
            val sheet = Bitmap.createBitmap(cell * 7, tall * 4, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheet)
            symbols.forEachIndexed { i, symbol ->
                for (light in listOf(false, true)) {
                    canvas.save()
                    canvas.translate((i % 7) * cell.toFloat(), (i / 7 + if (light) 2 else 0) * tall.toFloat())
                    canvas.clipRect(0, 0, cell, tall)
                    canvas.drawColor(if (light) 0xFFFFFFFF.toInt() else 0xFF0E1114.toInt())
                    val stage = Stage.preview(cell.toFloat(), sampleSymbol(symbol), w.toFloat())
                    val layer = Bitmap.createBitmap(cell, tall, Bitmap.Config.ARGB_8888)
                    CanvasDrawScope().draw(Density(px), LayoutDirection.Ltr, ComposeCanvas(layer.asImageBitmap()), Size(cell.toFloat(), tall.toFloat())) {
                        drawPrivate(PrivateStyle.STARDUST, progress, stage, Aura.ROSE.cord)
                    }
                    canvas.drawBitmap(layer, 0f, 0f, null)
                    canvas.restore()
                }
            }
            save(name, sheet)
        }
    }

    @Test fun everySuggestedSymbolHasADrawing() {
        assertEquals(10, suggestedSymbols.size)
        suggestedSymbols.forEach { assertNotNull(it, handDrawn(it)) }
        // The keyboard may add the mark that asks for a coloured emoji.
        assertNotNull(handDrawn("\u26BD\uFE0F"))
    }

    @Test fun anEmojiWithoutAClearOutlineGetsTheLoop() {
        for (clear in listOf("⚡", "🎸", "🔑", "🏆")) assertNotNull(clear, sampleSymbol(clear))
        for (lump in listOf("🐘", "🚀", "🌵", "🍎", "✈️")) assertNull(lump, sampleSymbol(lump))
        assertNull(sampleSymbol(" "))
    }

    private fun save(name: String, sheet: Bitmap) {
        val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun strips(name: String, style: PrivateStyle, aura: Aura, symbol: String?) {
        for (light in listOf(false, true)) {
            val sheet = Bitmap.createBitmap(width * 4 + 18, height * 2 + 6, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheet)
            canvas.drawColor(0xFF808080.toInt())
            val stage = Stage.preview(width.toFloat(), sampleSymbol(symbol))
            frames.forEachIndexed { i, progress ->
                canvas.save()
                canvas.translate((i % 4) * (width + 6f), (i / 4) * (height + 6f))
                canvas.clipRect(0, 0, width, height)
                phone(canvas, light)
                val layer = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                CanvasDrawScope().draw(Density(scale), LayoutDirection.Ltr, ComposeCanvas(layer.asImageBitmap()), Size(width.toFloat(), height.toFloat())) {
                    stage.prepare(style)
                    drawPrivate(style, progress, stage, aura.cord)
                }
                statusBar(canvas, light, stage)
                canvas.drawBitmap(layer, 0f, 0f, Paint())
                canvas.restore()
            }
            save("$name-${if (light) "light" else "dark"}", sheet)
        }
    }

    private fun phone(c: Canvas, light: Boolean) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(if (light) 0xFFFFFFFF.toInt() else 0xFF0E1114.toInt())
        for (i in 0..5) {
            val top = (62 + i * 58) * scale
            paint.color = if (light) 0xFFD8DCE0.toInt() else 0xFF262C32.toInt()
            c.drawCircle(34 * scale, top + 22 * scale, 20 * scale, paint)
            c.drawRoundRect(RectF(66 * scale, top + 10 * scale, (200 + i * 23 % 90) * scale, top + 19 * scale), 8f, 8f, paint)
            c.drawRoundRect(RectF(66 * scale, top + 27 * scale, (260 + i * 37 % 100) * scale, top + 34 * scale), 8f, 8f, paint)
        }
    }

    private fun statusBar(c: Canvas, light: Boolean, stage: Stage) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (light) 0xFF222222.toInt() else 0xFFEEEEEE.toInt(); textSize = 13 * scale }
        c.drawText("9:41", 22 * scale, 22 * scale, paint)
        c.drawRoundRect(RectF(332 * scale, 12 * scale, 358 * scale, 23 * scale), 6f, 6f, paint)
        paint.color = 0xFF000000.toInt()
        c.drawCircle(stage.holeX, stage.holeY, stage.holeRadius, paint)
    }
}
