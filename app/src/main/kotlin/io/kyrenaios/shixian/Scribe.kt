package io.kyrenaios.shixian

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import kotlin.math.max
import kotlin.math.min

/** Something printed: alpha masks for the black and the red block, inked when drawn. */
class Print(val ink: Bitmap, val red: Bitmap)

/** The two printing blocks of one sheet, before they are pressed. Sizes are in pixels. */
class Sheet(private val scribe: Scribe) {
    val ink = mutableListOf<(Canvas) -> Unit>()
    val red = mutableListOf<(Canvas) -> Unit>()

    fun bar(left: Float, top: Float, right: Float, bottom: Float) { ink += { it.drawRect(left, top, right, bottom, scribe.solid) } }

    /** A seal character, centred on its own outline. */
    fun seal(ch: String, x: Float, y: Float, size: Float, widest: Float) { ink += { scribe.seal(it, ch, x, y, size, widest) } }

    /** Text running down from [top], each character in a square of [step]. */
    fun column(text: String, x: Float, top: Float, size: Float, step: Float, inRed: Boolean = false) {
        (if (inRed) red else ink) += { c -> text.characters().forEachIndexed { i, ch -> scribe.upright(c, ch, x, top + step * (i + .5f), size) } }
    }

    /** A line across, set narrower if it would be wider than [widest]. */
    fun line(text: String, x: Float, y: Float, size: Float, widest: Float) { ink += { scribe.line(it, text, x, y, size, widest) } }

    fun icon(entry: Entry, drawable: Drawable?, x: Float, y: Float, size: Float) {
        if (drawable == null) { ink += { scribe.framed(it, entry.label, x, y, size) }; return }
        val (black, cinnabar) = scribe.split(drawable, size.toInt())
        ink += { it.drawBitmap(black, x - size / 2, y - size / 2, null) }
        red += { it.drawBitmap(cinnabar, x - size / 2, y - size / 2, null) }
    }

    /** An app's name below its icon: Chinese runs down, in two columns if long; anything else runs across. */
    fun label(text: String, x: Float, top: Float, k: Float, widest: Float) {
        val chars = short(text)
        if (isChinese(text)) {
            val rows = if (chars.size <= 3) chars.size else (chars.size + 1) / 2
            val step = min(LABEL_STEP, LABEL_ROOM / rows) * k
            val size = step * 52 / 61
            if (chars.size <= 3) return column(text, x, top, size, step)
            column(chars.take(rows).joinToString(""), x + step * .5f, top, size, step)
            column(chars.drop(rows).joinToString(""), x - step * .5f, top, size, step)
        } else lines(text).forEachIndexed { i, s -> line(s, x, top + (26 + 48 * i) * k, 46 * k, widest) }
    }

    companion object {
        private const val LABEL_STEP = 61f
        private const val LABEL_ROOM = 184f

        /** Six characters fit under an icon at a readable size. */
        private fun short(text: String) = text.characters().let { if (isChinese(text) && it.size > 6) it.take(5) + "⋮" else it }

        fun isChinese(text: String) = text.isNotEmpty() && text.codePoints().allMatch { Character.isIdeographic(it) }

        /** At most two lines, broken where they come out most even. */
        fun lines(text: String): List<String> {
            val words = text.split(' ').filter { it.isNotEmpty() }
            if (words.size < 2) return listOf(text)
            return (1 until words.size).map { listOf(words.take(it).joinToString(" "), words.drop(it).joinToString(" ")) }
                .minBy { max(it[0].length, it[1].length) }
        }

        /** Height of [label] in units of k. */
        fun labelHeight(text: String): Float {
            val n = short(text).size
            return if (!isChinese(text)) 48f * lines(text).size else if (n <= 3) LABEL_STEP * n else {
                val rows = (n + 1) / 2
                min(LABEL_STEP * rows, LABEL_ROOM)
            }
        }
    }
}

fun String.characters(): List<String> = codePoints().toArray().map { String(Character.toChars(it)) }

/** What a font in the assets holds. Paint.hasGlyph also counts the system's fonts, so it cannot tell. */
class Coverage(context: Context, font: String) {
    private val bits = context.assets.open("$font.has").use { it.readBytes() }
    operator fun contains(ch: String): Boolean {
        val code = ch.codePointAt(0)
        return ch.length == 1 && bits[code shr 3].toInt() shr (code and 7) and 1 == 1
    }
}

/** Draws characters. Use from one thread at a time. */
class Scribe(private val context: Context) {
    private fun paint(file: String) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.createFromAsset(context.assets, file)
        textAlign = Paint.Align.CENTER
    }

    private val seal by lazy { paint("chongxi_seal.otf").apply { style = Paint.Style.FILL_AND_STROKE; strokeJoin = Paint.Join.ROUND } }
    private val kangxi by lazy { paint("kangxi.otf") }
    private val ming by lazy { paint("ming.otf") }
    private val other by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.SERIF; textAlign = Paint.Align.CENTER } }
    private val sealHas by lazy { Coverage(context, "chongxi_seal") }
    private val kangxiHas by lazy { Coverage(context, "kangxi") }
    private val mingHas by lazy { Coverage(context, "ming") }
    val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = Rect()

    /** The dictionary's characters fill less of their square than other fonts' do. */
    private fun face(ch: String, size: Float): Paint = when {
        ch in kangxiHas -> kangxi.apply { textSize = size * 1.18f }
        ch in mingHas -> ming.apply { textSize = size }
        else -> other.apply { textSize = size }
    }

    fun seal(c: Canvas, ch: String, x: Float, y: Float, size: Float, widest: Float) {
        val shown = if (ch in sealHas) ch else PageArt.VARIANTS[ch] ?: ch
        if (shown !in sealHas) return upright(c, ch, x, y, size * .8f)
        seal.textSize = size
        seal.strokeWidth = size / 430
        seal.getTextBounds(shown, 0, shown.length, bounds)
        val fit = min(1f, min(widest / bounds.width(), size / bounds.height()))
        if (fit < 1) {
            seal.textSize = size * fit
            seal.getTextBounds(shown, 0, shown.length, bounds)
        }
        c.drawText(shown, x, y - bounds.exactCenterY(), seal)
    }

    fun upright(c: Canvas, ch: String, x: Float, y: Float, size: Float) {
        val p = face(ch, size)
        c.drawText(ch, x, y + p.textSize * .38f, p) // the middle of the em square
    }

    /** Too long a line is first set narrower, then smaller, and only then cut. */
    fun line(c: Canvas, text: String, x: Float, y: Float, wanted: Float, widest: Float) {
        val natural = text.characters().sumOf { face(it, wanted).measureText(it).toDouble() }.toFloat()
        val size = wanted * (widest / (natural * NARROWEST)).coerceIn(.78f, 1f)
        var chars = text.characters()
        fun width() = chars.sumOf { face(it, size).measureText(it).toDouble() }.toFloat()
        var total = width()
        if (total * NARROWEST > widest) {
            while (chars.size > 1 && total * NARROWEST > widest) { chars = chars.dropLast(if (chars.last() == "…") 2 else 1) + "…"; total = width() }
        }
        c.save()
        c.scale(min(1f, widest / total), 1f, x, y)
        var at = x - total / 2
        for (ch in chars) {
            val p = face(ch, size)
            val w = p.measureText(ch)
            c.drawText(ch, at + w / 2, y + size * .34f, p)
            at += w
        }
        c.restore()
    }

    /** For an app without a drawing: the first character of its name in a frame. */
    fun framed(c: Canvas, name: String, x: Float, y: Float, size: Float) {
        val r = size * .43f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = size * .047f }
        c.drawRoundRect(x - r, y - r, x + r, y + r, size * .05f, size * .05f, p)
        val ch = name.characters().firstOrNull { it[0].isLetterOrDigit() || it.length > 1 }?.uppercase() ?: return
        upright(c, ch, x, y, size * .54f)
    }

    /** Separates a drawing into its black and its red strokes. */
    fun split(d: Drawable, size: Int): Pair<Bitmap, Bitmap> {
        val whole = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, size, size)
        d.draw(Canvas(whole))
        val px = IntArray(size * size)
        whole.getPixels(px, 0, size, 0, 0, size, size)
        whole.recycle()
        fun part(red: Boolean) = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            setPixels(IntArray(px.size) { i ->
                val v = px[i]
                if (((v shr 16 and 255) - (v and 255) > 70) == red) v and 0xFF000000.toInt() else 0
            }, 0, size, 0, 0, size, size)
        }
        return part(false) to part(true)
    }

    fun press(w: Int, h: Int, press: Press, compose: (Sheet) -> Unit): Print {
        val sheet = Sheet(this).apply(compose)
        return Print(
            Ink.mask(w, h, listOf(press to { c -> sheet.ink.forEach { it(c) } })),
            Ink.mask(w, h, listOf(press to { c -> sheet.red.forEach { it(c) } })),
        )
    }

    private companion object { const val NARROWEST = .62f }
}
