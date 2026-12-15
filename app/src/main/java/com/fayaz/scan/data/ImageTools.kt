package com.fayaz.scan.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min

enum class Filter(val label: String) {
    ORIGINAL("Original"),
    MAGIC("Magic color"),
    LIGHTEN("Lighten"),
    GRAY("Grayscale"),
    BW("B & W"),
}

/** A point in image coordinates, from 0 to 1 on each axis. */
data class P(val x: Float, val y: Float)

data class Stroke(val points: List<P>, val color: Int, val width: Float, val highlighter: Boolean)

/** [size] is the text height as a share of the image width. */
data class TextMark(val text: String, val x: Float, val y: Float, val size: Float, val color: Int)

/** A signature centred on ([x], [y]); [width] is a share of the image width. */
data class SignMark(val path: String, val x: Float, val y: Float, val width: Float)

object ImageTools {

    // ---------- filters ----------

    fun applyFilter(src: Bitmap, filter: Filter): Bitmap {
        if (filter == Filter.BW) return blackAndWhite(src)
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        matrixFor(filter)?.let { paint.colorFilter = ColorMatrixColorFilter(it) }
        Canvas(out).drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun matrixFor(filter: Filter): ColorMatrix? = when (filter) {
        Filter.ORIGINAL, Filter.BW -> null
        Filter.MAGIC -> saturated(1.35f).apply { postConcat(contrast(1.35f, 22f)) }
        Filter.LIGHTEN -> contrast(1.12f, 42f)
        Filter.GRAY -> saturated(0f).apply { postConcat(contrast(1.25f, 12f)) }
    }

    private fun saturated(s: Float) = ColorMatrix().apply { setSaturation(s) }

    private fun contrast(c: Float, brighten: Float): ColorMatrix {
        val t = 128f * (1f - c) + brighten
        return ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f,
            )
        )
    }

    /** Sharp black text on a clean white page, even with uneven lighting. */
    private fun blackAndWhite(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        // A heavily blurred copy approximates the local paper brightness.
        val small = Bitmap.createScaledBitmap(src, max(1, w / 28), max(1, h / 28), true)
        val bg = Bitmap.createScaledBitmap(small, w, h, true)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val row = IntArray(w)
        val bgRow = IntArray(w)
        for (y in 0 until h) {
            src.getPixels(row, 0, w, 0, y, w, 1)
            bg.getPixels(bgRow, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val g = gray(row[x])
                val b = gray(bgRow[x])
                row[x] = if (g < b * 0.86f - 4) Color.BLACK else Color.WHITE
            }
            out.setPixels(row, 0, w, 0, y, w, 1)
        }
        if (small !== src) small.recycle()
        if (bg !== src) bg.recycle()
        return out
    }

    private fun gray(c: Int): Int = (Color.red(c) * 77 + Color.green(c) * 150 + Color.blue(c) * 29) shr 8

    // ---------- page layouts ----------

    /** Places one or two card images on a white A4 page (front on top, back below). */
    fun combineCards(cards: List<Bitmap>): Bitmap {
        val pw = 1654
        val ph = 2339
        val page = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        page.eraseColor(Color.WHITE)
        val canvas = Canvas(page)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val slotH = ph / 2f
        cards.forEachIndexed { i, card ->
            val maxW = pw * 0.62f
            val maxH = slotH * 0.78f
            val s = min(maxW / card.width, maxH / card.height)
            val w = card.width * s
            val h = card.height * s
            val cx = pw / 2f
            val cy = if (cards.size == 1) ph / 2f else slotH * i + slotH / 2f
            canvas.drawBitmap(card, null, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), paint)
        }
        return page
    }

    /** Splits a wide open-book photo into its left and right pages. */
    fun splitBook(bmp: Bitmap): List<Bitmap> {
        if (bmp.width <= bmp.height) return listOf(bmp)
        val half = bmp.width / 2
        return listOf(
            Bitmap.createBitmap(bmp, 0, 0, half, bmp.height),
            Bitmap.createBitmap(bmp, half, 0, bmp.width - half, bmp.height),
        )
    }

    /** Draws [text] large, faint and diagonal across the page. */
    fun watermark(src: Bitmap, text: String): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(70, 120, 120, 120)
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val diag = kotlin.math.sqrt((out.width * out.width + out.height * out.height).toDouble()).toFloat()
        paint.textSize = out.width / 8f
        val measured = paint.measureText(text).coerceAtLeast(1f)
        paint.textSize = (paint.textSize * (diag * 0.7f / measured)).coerceAtMost(out.width / 4f)
        canvas.save()
        canvas.rotate(-40f, out.width / 2f, out.height / 2f)
        canvas.drawText(text, out.width / 2f, out.height / 2f + paint.textSize / 3f, paint)
        canvas.restore()
        return out
    }

    // ---------- annotations ----------

    /** Draws pen strokes, text and a signature onto [canvas] whose image is [w] × [h]. */
    fun drawMarks(
        canvas: Canvas,
        w: Float,
        h: Float,
        strokes: List<Stroke>,
        texts: List<TextMark>,
        sign: SignMark?,
        signBitmap: Bitmap?,
    ) {
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        strokes.forEach { s ->
            if (s.points.isEmpty()) return@forEach
            pen.color = s.color
            pen.alpha = if (s.highlighter) 95 else 255
            pen.strokeWidth = s.width * w
            pen.strokeCap = if (s.highlighter) Paint.Cap.SQUARE else Paint.Cap.ROUND
            val path = Path()
            path.moveTo(s.points[0].x * w, s.points[0].y * h)
            if (s.points.size == 1) path.lineTo(s.points[0].x * w + 0.1f, s.points[0].y * h)
            for (i in 1 until s.points.size) path.lineTo(s.points[i].x * w, s.points[i].y * h)
            canvas.drawPath(path, pen)
        }
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
        texts.forEach { t ->
            tp.color = t.color
            tp.textSize = t.size * w
            t.text.lines().forEachIndexed { i, line ->
                canvas.drawText(line, t.x * w, t.y * h + i * tp.textSize * 1.2f, tp)
            }
        }
        if (sign != null && signBitmap != null) {
            val sw = sign.width * w
            val sh = sw * signBitmap.height / signBitmap.width
            val cx = sign.x * w
            val cy = sign.y * h
            canvas.drawBitmap(signBitmap, null, RectF(cx - sw / 2, cy - sh / 2, cx + sw / 2, cy + sh / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        }
    }

    /** The box a text mark covers, in 0..1 image coordinates. */
    fun textBounds(t: TextMark, w: Float, h: Float): RectF {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            textSize = t.size * w
        }
        val lines = t.text.lines()
        val widest = lines.maxOfOrNull { tp.measureText(it) } ?: 0f
        val top = t.y * h - tp.textSize
        val bottom = t.y * h + (lines.size - 1) * tp.textSize * 1.2f + tp.textSize * 0.3f
        return RectF(t.x, top / h, t.x + widest / w, bottom / h)
    }

    /** Crops [src] to the 0..1 rectangle [crop]. */
    fun crop(src: Bitmap, crop: RectF): Bitmap {
        val l = (crop.left * src.width).toInt().coerceIn(0, src.width - 1)
        val t = (crop.top * src.height).toInt().coerceIn(0, src.height - 1)
        val r = (crop.right * src.width).toInt().coerceIn(l + 1, src.width)
        val b = (crop.bottom * src.height).toInt().coerceIn(t + 1, src.height)
        if (l == 0 && t == 0 && r == src.width && b == src.height) return src
        return Bitmap.createBitmap(src, l, t, r - l, b - t)
    }

    /** Trims a transparent signature drawing to its ink, with a small margin. */
    fun trimTransparent(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        val row = IntArray(w)
        for (y in 0 until h) {
            src.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                if (Color.alpha(row[x]) > 0) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < 0) return src
        val pad = 12
        val l = max(0, minX - pad)
        val t = max(0, minY - pad)
        val r = min(w, maxX + pad)
        val b = min(h, maxY + pad)
        return Bitmap.createBitmap(src, l, t, r - l, b - t)
    }
}
