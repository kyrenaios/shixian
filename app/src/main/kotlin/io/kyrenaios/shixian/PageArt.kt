package io.kyrenaios.shixian

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** Everything the page says. [labels] are the ten shortcuts, top to bottom, right column first. */
data class PageText(
    val date: String,
    val hourName: String,
    val hourMark: String,
    val weather: String,
    val place: String,
    val labels: List<String>,
)

/** The widget's rectangle on the screen. */
data class Placement(val screenWidth: Int, val left: Int, val top: Int, val width: Int, val height: Int)

/** Five columns of twelve cells, in widget pixels. Column 0 is the rightmost. */
class Grid(val k: Float, val x0: Float, val y0: Float, val cw: Float, val ch: Float) {
    /** Seal characters are tall and narrow, so the row height sets their size. */
    val glyph = min(ch * .98f, cw * 1.05f)
    fun cell(col: Int, row: Int, rows: Int) = RectF(x0 + cw * (4 - col), y0 + ch * row, x0 + cw * (5 - col), y0 + ch * (row + rows))

    companion object {
        /** Distance from the widget's top and bottom to the printed frame. */
        fun frameInset(p: Placement) = 8f * p.screenWidth / 1008
        /** Where the page fold ends and the widget's printing starts, in screen pixels. */
        fun foldEdge(p: Placement) = max(46f * p.screenWidth / 1008, p.left + 1f)
        fun frameRight(p: Placement) = min(944f * p.screenWidth / 1008, p.left + p.width - 2f)

        fun book(p: Placement): Grid {
            val k = p.screenWidth / 1008f
            val x = foldEdge(p) - p.left
            val y = frameInset(p) + 22 * k
            return Grid(k, x, y, (frameRight(p) - p.left - 16 * k - x) / 5, (p.height - 2 * y) / 12)
        }

        fun stone(p: Placement): Grid {
            val k = p.screenWidth / 1008f
            val x = max(54 * k, p.left + 3f) - p.left
            val right = min(954 * k, p.left + p.width - 3f) - p.left
            return Grid(k, x, 50 * k, (right - x) / 5, (p.height - 62 * k) / 12)
        }
    }
}

class PageArt(private val context: Context) {
    private val sealHas by lazy { Coverage(context, "chongxi_seal") }
    private val seal: Typeface by lazy { Typeface.createFromAsset(context.assets, "chongxi_seal.otf") }
    private val glyphPaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = seal; textAlign = Paint.Align.CENTER } }

    private class Glyph(val ch: String, val col: Int, val row: Float)

    private fun column(text: String, col: Int, row: Int) = text.codePoints().toArray()
        .mapIndexed { i, cp -> Glyph(String(Character.toChars(cp)), col, (row + i).toFloat()) }.filter { it.row < 12 }

    private fun label(i: Int, text: String) = column(text, 3 + i / 5, 2 + i % 5 * 2).take(2)
        .let { g -> if (g.size == 1) listOf(Glyph(g[0].ch, g[0].col, g[0].row + .5f)) else g }

    private fun plain(t: PageText) = column(t.date, 0, 0) + column(t.hourMark, 0, 9) + column(t.weather, 1, 0) +
        column(t.place, 2, 0) + t.labels.flatMapIndexed { i, s -> if (i % 5 % 2 == 1) label(i, s) else emptyList() }

    private fun accentLabels(t: PageText) = t.labels.withIndex().filter { (i, s) -> i % 5 % 2 == 0 && s.isNotBlank() }

    private fun accented(t: PageText) = column(t.hourName, 0, 7) + accentLabels(t).flatMap { (i, s) -> label(i, s) }

    private fun Canvas.glyphs(g: Grid, list: List<Glyph>, stroke: Float, tallest: Float, mode: PorterDuff.Mode? = null) {
        val bounds = Rect()
        val paint = Paint(glyphPaint).apply {
            style = Paint.Style.FILL_AND_STROKE
            strokeWidth = stroke * g.k
            strokeJoin = Paint.Join.ROUND
            xfermode = mode?.let { PorterDuffXfermode(it) }
        }
        for (it in list) {
            val ch = drawable(it.ch)
            paint.typeface = if (ch in sealHas) seal else Typeface.SERIF
            paint.textSize = g.glyph
            paint.getTextBounds(ch, 0, ch.length, bounds)
            // Keep the few oversized characters clear of their neighbours and the column rules.
            val fit = min(1f, min(g.ch * tallest / bounds.height(), g.cw * .84f / bounds.width()))
            if (fit < 1) {
                paint.textSize = g.glyph * fit
                paint.getTextBounds(ch, 0, ch.length, bounds)
            }
            drawText(ch, g.x0 + g.cw * (4.5f - it.col), g.y0 + g.ch * (it.row + .5f) - bounds.exactCenterY(), paint)
            paint.typeface = seal
        }
    }

    private fun drawable(ch: String) = if (ch in sealHas) ch else VARIANTS[ch] ?: ch

    fun missing(text: String): List<String> = text.codePoints().toArray().map { String(Character.toChars(it)) }
        .filter { !it.isBlank() && it !in sealHas && it !in VARIANTS }

    // ---- Book page -------------------------------------------------------------------------------------------

    fun bookInk(p: Placement, t: PageText): Bitmap {
        val g = Grid.book(p)
        return Ink.mask(p.width, p.height, listOf(Press.WOOD to { c ->
            c.glyphs(g, plain(t), .4f, .92f)
            c.frame(p, g)
        }))
    }

    fun bookRed(p: Placement, t: PageText): Bitmap {
        val g = Grid.book(p)
        return Ink.mask(p.width, p.height, listOf(
            Press.WOOD to { c -> c.glyphs(g, accented(t), .4f, .92f) },
            Press.SEAL to { c ->
                val s = min(224 * g.k, min(2 * g.cw * .63f, 2 * g.ch * .76f))
                // The column rule passes through the gap between the seal's own two columns.
                SealArt.draw(c, g.x0 + g.cw - .462f * s, g.y0 + (2 * g.ch - s) / 2, s)
            },
        ))
    }

    private fun Canvas.frame(p: Placement, g: Grid) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val k = g.k
        val t = Grid.frameInset(p); val b = p.height - t
        val l = g.x0 - 2 * k; val r = Grid.frameRight(p) - p.left
        drawRect(l, t, r, t + 9 * k, paint)
        drawRect(l, b - 9 * k, r, b, paint)
        drawRect(r - 9 * k, t, r, b, paint)
        drawRect(l, t + 14 * k, r - 14 * k, t + 15.9f * k, paint)
        drawRect(l, b - 15.9f * k, r - 14 * k, b - 14 * k, paint)
        drawRect(r - 16 * k, t + 14 * k, r - 14.1f * k, b - 14 * k, paint)
        for (i in 0..4) (g.x0 + g.cw * i).let { drawRect(it - .9f * k, t + 14 * k, it + .9f * k, b - 14 * k, paint) }
    }

    /**
     * Half of the centre fold, printed by the wallpaper at the screen's left edge: trunk, paired fishtails, and the
     * title 時憲書 and leaf number cut through by the fold. Its rules meet the widget's frame.
     */
    fun fold(p: Placement, day: String): Bitmap {
        val k = p.screenWidth / 1008f
        val w = Grid.foldEdge(p).toInt() + 1
        val h = (p.height - 2 * Grid.frameInset(p)).toInt()
        return Ink.mask(w, h, listOf(Press.WOOD to { c ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val e = Grid.foldEdge(p); val b = h.toFloat()
            c.drawRect(0f, 0f, e, 9 * k, paint)
            c.drawRect(0f, b - 9 * k, e, b, paint)
            c.drawRect(0f, 14 * k, e, 15.9f * k, paint)
            c.drawRect(0f, b - 15.9f * k, e, b - 14 * k, paint)
            fun fishtail(y: Float, s: Float) {
                c.drawPath(Path().apply {
                    moveTo(0f, y); lineTo(e, y); lineTo(e, y + s * 66 * k)
                    quadTo(e * .57f, y + s * 62 * k, e * .44f, y + s * 46 * k)
                    quadTo(e * .13f, y + s * 46 * k, 0f, y + s * 30 * k)
                }, paint)
                val line = y - s * 9 * k
                c.drawRect(0f, line - k, e, line + k, paint)
            }
            val arm = b * .165f
            c.drawRect(0f, 0f, 8 * k, arm, paint); fishtail(arm, 1f)
            c.drawRect(0f, b - arm, 8 * k, b, paint); fishtail(b - arm, -1f)
            val text = Paint(glyphPaint)
            fun word(s: String, size: Float, top: Float, step: Float) {
                text.textSize = size * k
                s.forEachIndexed { i, ch -> c.drawText(ch.toString(), 0f, top + i * step * k, text) }
            }
            word("時憲書", 76f, b * .267f, 104f)
            word(day, 56f, b * .72f, 78f)
        }))
    }

    // ---- Stone rubbing ---------------------------------------------------------------------------------------

    fun stone(p: Placement, t: PageText): Bitmap {
        val g = Grid.stone(p)
        val out = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val sx = g.cw / 180; val sy = g.ch / 150 // the damage layer was drawn for cells of 180x150
        val damage = asset(R.drawable.damage)
        val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(damage, null, RectF(g.x0 - 54 * sx, g.y0 - 80 * sy, g.x0 + 954 * sx, g.y0 + 1880 * sy), smooth)
        damage.recycle()

        fun lay(b: Bitmap) { c.drawBitmap(b, 0f, 0f, null); b.recycle() }
        lay(Ink.coloured(p.width, p.height, 0xC0B8A6, Press.STONE) { it.glyphs(g, plain(t), .3f, .92f) })

        val panels = Ink.coloured(p.width, p.height, 0x928A7A, Press.STONE) { m ->
            m.panel(g, 0, 7)
            for ((i, _) in accentLabels(t)) m.panel(g, 3 + i / 5, 2 + i % 5 * 2)
            m.glyphs(g, accented(t), .3f, .87f, PorterDuff.Mode.CLEAR)
        }
        val bare = asset(R.drawable.bare)
        Canvas(panels).drawBitmap(bare, null, Rect(0, 0, p.width, p.height), Paint(Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        })
        bare.recycle()
        lay(panels)

        val s = 208 * min(sx, sy)
        val mark = Ink.coloured(s.toInt() + 8, s.toInt() + 8, 0x822A1E, Press.SEAL) { SealArt.draw(it, 4f, 4f, s) }
        c.drawBitmap(mark, g.x0 + 154 * sx - s / 2 - 4, g.y0 + 98 * sy - s / 2 - 4, null)
        mark.recycle()
        return out
    }

    /** A pale patch of the rubbing by itself, for a seal to stand on. Its rough edge lies within the given size. */
    fun patch(w: Int, h: Int, k: Float): Bitmap {
        val out = Ink.coloured(w, h, 0x928A7A, Press.STONE) { it.panel(k, 3 * k, 3 * k, w - 6 * k, h - 6 * k, 4021) }
        val bare = asset(R.drawable.bare)
        Canvas(out).drawBitmap(bare, Rect(0, 0, w, h), Rect(0, 0, w, h), Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) })
        bare.recycle()
        return out
    }

    /** Relief carving: a hand-cut patch of ground, chipped along its edges, two cells high. */
    private fun Canvas.panel(g: Grid, col: Int, row: Int) = panel(g.k, g.x0 + g.cw * (4 - col) + 10 * g.k, g.y0 + g.ch * row + 3 * g.k,
        g.cw - 20 * g.k, g.ch * 2 - 6 * g.k, col * 1131 + row * 2037)

    private fun Canvas.panel(k: Float, x: Float, y: Float, w: Float, h: Float, seed: Int) {
        var n = seed
        fun wander(): Float { n++; return (Noise[n] * 1.5f + max(0f, Noise[n + 90000] - .7f) * 4.5f) * k }
        fun corner(a: Float, len: Float) = 7 * k * exp(-min(a, len - a) / (9 * k))
        val step = 3 * k
        val path = Path()
        fun add(px: Float, py: Float) = if (path.isEmpty) path.moveTo(px, py) else path.lineTo(px, py)
        var t = 0f
        while (t < w) { add(x + t, y + corner(t, w) + wander()); t += step }
        t = 0f
        while (t < h) { add(x + w - corner(t, h) - wander(), y + t); t += step }
        t = w
        while (t > 0) { add(x + t, y + h - corner(t, w) - wander()); t -= step }
        t = h
        while (t > 0) { add(x + corner(t, h) + wander(), y + t); t -= step }
        drawPath(path.apply { close() }, Paint(Paint.ANTI_ALIAS_FLAG))
    }

    fun asset(id: Int): Bitmap = BitmapFactory.decodeResource(context.resources, id, BitmapFactory.Options().apply { inScaled = false })

    companion object {
        /** Characters the seal font lacks, and the close forms used instead. */
        val VARIANTS = mapOf(
            "衆" to "眾", "坂" to "阪", "霙" to "霰", "侘" to "佗", "毘" to "毗", "憍" to "驕",
            "崴" to "嵬", "峇" to "巴", "礄" to "橋", "晡" to "哺",
        )
    }
}
