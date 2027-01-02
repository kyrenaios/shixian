package io.kyrenaios.shixian

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.util.Log
import android.util.LruCache
import java.time.LocalDate
import kotlin.math.max

/** What a tap or a hold does. */
sealed interface Act {
    data class Go(val page: Page) : Act
    data class Open(val id: String) : Act
    data class Ask(val id: String) : Act
    data class File(val id: String, val place: Int) : Act
    data class Details(val id: String) : Act
    data class Remove(val id: String) : Act
    data class Shortcut(val slot: Int) : Act
    data object Clock : Act
    data object Weather : Act
    data object Locate : Act
    data object PullSlip : Act
    data object Settings : Act
}

/** A place to touch, in screen pixels. */
class Hot(val rect: RectF, val label: String, val tap: Act?, val hold: Act? = null)

class Leaf(val print: Print, val hot: List<Hot>)

/** A paper slip lying on the page. */
class Slip(val rect: RectF, val print: Print, val hot: List<Hot>, val slides: Boolean)

/** Draws the pages for one screen size and theme. */
class Leaves(private val app: App, private val width: Int, private val height: Int, private val barTop: Int, barBottom: Int, val night: Boolean) {
    private val k = width / 1008f
    private val margin = 8 * app.resources.displayMetrics.density
    private val place = Placement(width, 0, (barTop + margin).toInt(), width, (height - barTop - barBottom - 2 * margin).toInt())
    private val grid = if (night) Grid.stone(place) else Grid.book(place)
    private val press = if (night) Press.STONE else Press.WOOD
    private val rowHeight = grid.ch * 12 / 5
    private val scribe = Scribe(app)
    private val leaves = LruCache<Page, Leaf>(6)
    private val order get() = app.shelf.let { shelf ->
        val counts by lazy { app.apps.all.groupingBy { shelf.place(it.id) }.eachCount() }
        Order(shelf.categories.map { it.id }) { counts[it] ?: 0 }
    }

    private fun tint(color: Int) = Paint().apply { colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN) }
    private val ink = tint(if (night) 0xFFD6CEBC.toInt() else 0xFF221D1A.toInt())
    private val red = tint(if (night) 0xFFD2503C.toInt() else 0xFFB3301F.toInt())
    private val slipInk = tint(0xFF221C17.toInt())
    private val slipRed = tint(0xFFA32A1A.toInt())

    // ---- The paper or stone below everything
    private var groundDay: LocalDate? = null
    private var ground: Bitmap? = null

    @Synchronized private fun ground(): Bitmap {
        val today = LocalDate.now()
        ground?.let { if (groundDay == today) return it }
        val page = app.art.asset(if (night) R.drawable.stone else R.drawable.paper)
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val tall = max(height.toFloat(), page.height * width.toFloat() / page.width)
        c.drawBitmap(page, null, RectF(0f, (height - tall) / 2, width.toFloat(), (height + tall) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        page.recycle()
        if (!night) c.drawBitmap(app.art.fold(place, Almanac.lunar(today).day), 0f, place.top + Grid.frameInset(place), tint(0xFF221D1A.toInt()))
        ground = out
        groundDay = today
        return out
    }

    // ---- 時憲書
    private class HomeArt(val text: PageText, val ink: Bitmap?, val red: Bitmap?, val stone: Bitmap?)

    @Volatile private var home: HomeArt? = null

    /** Redraws the first page if its words have changed. Call in the background. */
    fun setHome(text: PageText): Boolean {
        ground()
        if (home?.text == text) return false
        home = if (night) HomeArt(text, null, null, app.art.stone(place, text))
        else HomeArt(text, app.art.bookInk(place, text), app.art.bookRed(place, text), null)
        return true
    }

    private fun homeHot(): List<Hot> {
        val t = home?.text ?: return emptyList()
        fun cell(col: Int, row: Int, rows: Int) = grid.cell(col, row, rows).apply { offset(place.left.toFloat(), place.top.toFloat()) }
        val seal = cell(4, 0, 2).apply { union(cell(3, 0, 2)) }
        return listOf(
            Hot(cell(0, 0, 12), t.date + t.hourName + t.hourMark, Act.Clock), Hot(cell(1, 0, 12), t.weather, Act.Weather),
            Hot(cell(2, 0, 12), t.place, Act.Locate), Hot(seal, "顓臾山人", null, Act.Settings),
        ) + app.store.shortcuts().mapIndexedNotNull { i, s ->
            if (s.label.isBlank() && s.target == null) null else Hot(cell(3 + i / 5, 2 + i % 5 * 2, 2), s.label, Act.Shortcut(i))
        }
    }

    // ---- Leaves
    /** Goes up when the leaves are forgotten, so that one begun before then is not kept. */
    private var edition = 0

    fun forget() = synchronized(leaves) { edition++; leaves.evictAll() }
    fun next(page: Page) = order.next(page)
    /** [way] without what is gone; see [mended]. */
    fun mend(way: List<Page>) = mended(way, order::nearest)
    fun hot(page: Page): List<Hot> = if (page == Page.Home) homeHot() else leaf(page).hot

    /** Also used to prepare pages ahead of time, in the background. */
    fun leaf(page: Page): Leaf = leaves[page] ?: synchronized(this) {
        leaves[page] ?: run {
            val started = System.nanoTime()
            val begun = synchronized(leaves) { edition }
            compose(page).also { synchronized(leaves) { if (edition == begun) leaves.put(page, it) }; Log.i(TAG, "$page in ${(System.nanoTime() - started) / 1_000_000} ms") }
        }
    }

    private fun colX(col: Int) = grid.x0 + grid.cw * (4.5f - col)
    private fun rowTop(row: Int) = grid.y0 + rowHeight * row
    private fun cellOnScreen(col: Int, row: Int) = RectF(colX(col) - grid.cw / 2, rowTop(row), colX(col) + grid.cw / 2, rowTop(row + 1))
        .apply { offset(place.left.toFloat(), place.top.toFloat()) }

    private fun compose(page: Page): Leaf {
        val hot = mutableListOf<Hot>()
        // Taken once: either may be replaced while the leaf is being set.
        val shelf = app.shelf
        val all = app.apps.all
        val last = Order(shelf.categories.map { it.id }) { 0 }.contents - 1
        val print = scribe.press(place.width, place.height, press) { sheet ->
            frame(sheet)
            when (page) {
                Page.Home -> error("drawn by PageArt")
                is Page.Contents -> {
                    val end = title(sheet, "目錄", 24 * k)
                    val more = if (page.part > 0) "續" else ""
                    sheet.column(more, colX(0), end + 30 * k, 58 * k, 64 * k)
                    hot += Hot(cellOnScreen(0, 0), "目錄$more", null, Act.Go(Page.Volume(ASIDE)))
                    categories(sheet, hot, shelf, all, page.part) { Act.Go(Page.Volume(it)) }
                    val step = 64 * k
                    if (page.part >= last) sheet.column("目錄終", colX(4), grid.y0 + grid.ch * 12 - 24 * k - 3 * step, 58 * k, step)
                }
                is Page.Volume -> volume(sheet, hot, shelf, all, page)
                is Page.Filing -> {
                    all.find { it.id == page.id }?.let { cell(sheet, it, colX(0), rowTop(0), rowHeight) }
                    sheet.column("歸入何卷", colX(0), rowTop(1) + 24 * k, 78 * k, 86 * k)
                    categories(sheet, hot, shelf, all, page.part) { Act.File(page.id, it) }
                    if (page.part < last) {
                        sheet.column("續下葉", colX(4), grid.y0 + 24 * k, 58 * k, 64 * k)
                        hot += Hot(cellOnScreen(4, 0), "續下葉", Act.Go(page.copy(part = page.part + 1)))
                    }
                    sheet.seal("存", colX(4), rowTop(4) + rowHeight / 2 - 68 * k, 124 * k, grid.cw * .8f)
                    sheet.seal("目", colX(4), rowTop(4) + rowHeight / 2 + 68 * k, 124 * k, grid.cw * .8f)
                    hot += Hot(cellOnScreen(4, 4), "存目", Act.File(page.id, ASIDE))
                }
            }
        }
        if (page !is Page.Filing) hot += Hot(sealRect(), "顓臾山人", null, Act.Settings)
        val unfiled = if (page is Page.Contents) shelf.apps(all, UNFILED).size else 0
        if (unfiled > 0) hot += Hot(tabRect(), "未編${numeral(unfiled)}種", Act.PullSlip)
        return Leaf(print, hot)
    }

    private fun frame(sheet: Sheet) {
        val bottom = grid.y0 + grid.ch * 12
        if (night) {
            for (i in 0..5) (grid.x0 + grid.cw * i).let { sheet.bar(it - .5f * k, grid.y0, it + .5f * k, bottom) }
            return
        }
        val t = Grid.frameInset(place); val b = place.height - t
        val l = grid.x0 - 2 * k; val r = Grid.frameRight(place) - place.left
        sheet.bar(l, t, r, t + 9 * k); sheet.bar(l, b - 9 * k, r, b); sheet.bar(r - 9 * k, t, r, b)
        sheet.bar(l, t + 14 * k, r - 14 * k, t + 15.9f * k); sheet.bar(l, b - 15.9f * k, r - 14 * k, b - 14 * k)
        sheet.bar(r - 16 * k, t + 14 * k, r - 14.1f * k, b - 14 * k)
        for (i in 0..4) (grid.x0 + grid.cw * i).let { sheet.bar(it - .9f * k, t + 14 * k, it + .9f * k, b - 14 * k) }
    }

    /** Two seal characters at the head of the rightmost column. Returns where they end. */
    private fun title(sheet: Sheet, text: String, gap: Float): Float {
        val step = 179 * k
        text.characters().forEachIndexed { i, ch -> sheet.seal(ch, colX(0), grid.y0 + gap + step * (i + .5f), 172 * k, grid.cw * .9f) }
        return grid.y0 + gap + step * text.characters().size
    }

    /** The categories of one leaf. */
    private fun categories(
        sheet: Sheet, hot: MutableList<Hot>, shelf: Shelf, all: List<Entry>, part: Int, act: (Int) -> Act,
    ) = shelf.categories.drop(part * Order.PER_CONTENTS).take(Order.PER_CONTENTS).forEachIndexed { i, category ->
        val col = 1 + i / 5; val row = i % 5
        val count = shelf.apps(all, category.id).size
        val amount = if (count == 0) "空" else numeral(count) + "種"
        val top = rowTop(row) + (rowHeight - 310 * k) / 2
        sheet.seal(category.seal, colX(col), top + 86 * k, 172 * k, grid.cw * .9f)
        sheet.column(category.name, colX(col) + 32 * k, top + 182 * k, 58 * k, 64 * k)
        val step = 128 * k / max(2, amount.length)
        sheet.column(amount, colX(col) - 32 * k, top + 182 * k, step * 58 / 64, step, inRed = true)
        hot += Hot(cellOnScreen(col, row), "${category.name}，$amount", act(category.id))
    }

    private fun volume(sheet: Sheet, hot: MutableList<Hot>, shelf: Shelf, installed: List<Entry>, page: Page.Volume) {
        val all = shelf.apps(installed, page.place)
        val end = title(sheet, if (page.place == ASIDE) "存目" else shelf.category(page.place)?.name.orEmpty(), 24 * k)
        val note = (if (page.place == ASIDE) numeral(all.size) + "種" else "卷" + numeral(shelf.categories.indexOfFirst { it.id == page.place } + 1)) + if (page.part > 0) "續" else ""
        sheet.column(note, colX(0), end + 30 * k, 58 * k, 64 * k)
        all.drop(page.part * Order.PER_LEAF).take(Order.PER_LEAF).forEachIndexed { i, entry ->
            val col = 1 + i / 5; val row = i % 5
            cell(sheet, entry, colX(col), rowTop(row), rowHeight)
            hot += Hot(cellOnScreen(col, row), entry.label, Act.Open(entry.id), Act.Ask(entry.id))
        }
    }

    /** An app: its icon, and its name below. */
    private fun cell(sheet: Sheet, entry: Entry, x: Float, top: Float, height: Float) {
        val tall = (ICON + 10 + Sheet.labelHeight(entry.label)) * k
        val start = top + max(0f, (height - tall) / 2)
        sheet.icon(entry, app.apps.icon(entry.id), x, start + ICON / 2 * k, ICON * k)
        sheet.label(entry.label, x, start + (ICON + 10) * k, k, 158 * k)
    }

    // ---- Seal and slips
    /** The characters are holes in the red, so that the paper or stone below shows through them. */
    private val strip by lazy {
        val r = sealRect()
        val w = r.width().toInt(); val h = r.height().toInt()
        val face = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        // The drawing is white where the seal prints and black where it is cut: its brightness becomes the amount of red.
        Canvas(face).apply { drawColor(Color.BLACK) }.let { c -> app.getDrawable(R.drawable.seal_strip)!!.apply { setBounds(0, 0, w, h) }.draw(c) }
        val red = app.getColor(if (night) R.color.seal_night else R.color.seal_day)
        val print = Paint().apply {
            colorFilter = ColorMatrixColorFilter(floatArrayOf(
                0f, 0f, 0f, 0f, Color.red(red).toFloat(), 0f, 0f, 0f, 0f, Color.green(red).toFloat(), 0f, 0f, 0f, 0f, Color.blue(red).toFloat(), 1f, 0f, 0f, 0f, 0f))
        }
        if (!night) Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(face, 0f, 0f, print) }
        // By night the seal stands where the stone has flaked, as the square one does on the first page; see tools/flake.py
        else Bitmap.createBitmap((200 * k).toInt(), (480 * k).toInt(), Bitmap.Config.ARGB_8888).also {
            val flake = app.art.asset(R.drawable.flake)
            val c = Canvas(it)
            c.drawBitmap(flake, null, RectF(0f, 0f, 200 * k, 480 * k), Paint(Paint.FILTER_BITMAP_FLAG))
            c.drawBitmap(face, inFlake.x, inFlake.y, print)
            flake.recycle()
        }
    }

    /** Where the seal lies in its bitmap. */
    private val inFlake = if (night) PointF(66 * k, 62 * k) else PointF()

    private fun sealRect(): RectF {
        val x = place.left + colX(0); val bottom = place.top + grid.y0 + grid.ch * 12 - 32 * k
        return RectF(x - 31 * k, bottom - 352 * k, x + 31 * k, bottom)
    }

    private fun unfiled() = app.shelf.apps(app.apps.all, UNFILED)
    private fun tabRect(): RectF {
        val x = place.left + colX(4) - 4 * k
        return RectF(x - 56 * k, barTop.toFloat(), x + 56 * k, barTop + 440 * k)
    }

    private val tab by lazy { HashMap<String, Print>() }
    private fun drawTab(c: Canvas) {
        val n = unfiled().size
        if (n == 0) return
        val r = tabRect()
        val print = synchronized(this) {
            tab.getOrPut(numeral(n)) {
                scribe.press(r.width().toInt(), r.height().toInt(), Press.WOOD) { sheet ->
                    val x = r.width() / 2
                    val amount = numeral(n)
                    val step = 66 * k * minOf(1f, 5f / (3 + amount.length))
                    sheet.column("未編", x, 92 * k, 58 * k, step)
                    sheet.column(amount, x, 92 * k + 2 * step, 58 * k, step, inRed = true)
                    sheet.column("種", x, 92 * k + (2 + amount.length) * step, 58 * k, step)
                }
            }
        }
        c.save()
        c.clipRect(0f, barTop.toFloat(), width.toFloat(), height.toFloat())
        c.rotate(.7f, r.centerX(), r.top)
        drawSlip(c, RectF(r.left, r.top - 8 * k, r.right, r.bottom))
        drawPrint(c, print, r.left, r.top, slipInk, slipRed)
        c.restore()
    }

    fun unfiledSlip(): Slip {
        val apps = unfiled()
        val r = RectF(70 * k, barTop.toFloat(), 792 * k, barTop + 1500 * k)
        val hot = mutableListOf<Hot>()
        val print = synchronized(this) {
            scribe.press(r.width().toInt(), r.height().toInt(), Press.WOOD) { sheet ->
                sheet.seal("未", 630 * k, 200 * k, 172 * k, 160 * k)
                sheet.seal("編", 630 * k, 379 * k, 172 * k, 160 * k)
                sheet.column(numeral(apps.size) + "種", 630 * k, 500 * k, 58 * k, 64 * k, inRed = true)
                apps.take(8).forEachIndexed { i, entry ->
                    val x = (466 - 180 * (i / 4)) * k; val y = (110 + 335 * (i % 4)) * k
                    cell(sheet, entry, x, y, 335 * k)
                    hot += Hot(RectF(r.left + x - 90 * k, r.top + y, r.left + x + 90 * k, r.top + y + 335 * k), entry.label, Act.Open(entry.id), Act.Go(Page.Filing(entry.id)))
                }
                sheet.column("輕觸開啟", 142 * k, 1060 * k, 54 * k, 62 * k)
                sheet.column("久按歸卷", 68 * k, 1060 * k, 54 * k, 62 * k)
                if (apps.size > 8) sheet.column("餘" + numeral(apps.size - 8) + "種", 105 * k, 700 * k, 54 * k, 62 * k, inRed = true)
            }
        }
        return Slip(r, print, hot, slides = true)
    }

    fun menu(id: String, beside: RectF): Slip {
        val items = listOfNotNull("移卷" to Act.Go(Page.Filing(id)), "詳情" to Act.Details(id), ("刪除" to Act.Remove(id)).takeIf { app.apps.removable(id) })
        val w = (92 * items.size + 24) * k; val h = 208 * k
        val left = if (beside.left - w - 8 * k >= 16 * k) beside.left - w - 8 * k else beside.right + 8 * k
        val r = RectF(left, beside.top + 20 * k, left + w, beside.top + 20 * k + h)
        val hot = mutableListOf<Hot>()
        val print = synchronized(this) {
            scribe.press(w.toInt(), h.toInt(), Press.WOOD) { sheet ->
                items.forEachIndexed { i, (text, act) ->
                    val x = w - (12 + 46 + 92 * i) * k
                    sheet.column(text, x, 28 * k, 62 * k, 76 * k)
                    hot += Hot(RectF(r.left + x - 46 * k, r.top, r.left + x + 46 * k, r.bottom), text, act)
                }
            }
        }
        return Slip(r, print, hot, slides = false)
    }

    // ---- Onto the screen
    fun draw(c: Canvas, page: Page) {
        c.drawBitmap(ground(), 0f, 0f, null)
        val x = place.left.toFloat(); val y = place.top.toFloat()
        if (page == Page.Home) {
            home?.let { h ->
                h.stone?.let { c.drawBitmap(it, x, y, null) }
                h.ink?.let { c.drawBitmap(it, x, y, ink) }
                h.red?.let { c.drawBitmap(it, x, y, red) }
            }
            return
        }
        drawPrint(c, leaf(page).print, x, y, ink, red)
        if (page !is Page.Filing) sealRect().let { c.drawBitmap(strip, it.left - inFlake.x, it.top - inFlake.y, null) }
        if (page is Page.Contents) drawTab(c)
    }

    /** Where a turning leaf casts its shadow. */
    val printed get() = place.top.toFloat()..(place.top + place.height).toFloat()

    private fun drawPrint(c: Canvas, p: Print, x: Float, y: Float, ink: Paint, red: Paint) {
        c.drawBitmap(p.ink, x, y, ink)
        c.drawBitmap(p.red, x, y, red)
    }

    private val slipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { setShadowLayer(12 * k, 3 * k, 5 * k, 0x66000000) }
    private val sheen = Paint()

    private fun drawSlip(c: Canvas, r: RectF) {
        slipPaint.color = if (night) 0xFFCDB377.toInt() else 0xFFE2C377.toInt()
        c.drawRect(r, slipPaint)
        sheen.shader = LinearGradient(r.left, 0f, r.right, 0f, intArrayOf(0, 0x33FFFFFF, 0, 0x11000000), floatArrayOf(0f, .3f, .7f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(r, sheen)
    }

    /** [out] from 0 (pushed up out of sight) to 1. */
    fun draw(c: Canvas, slip: Slip, out: Float) {
        c.save()
        if (slip.slides) {
            c.clipRect(0f, barTop.toFloat(), width.toFloat(), height.toFloat())
            c.translate(0f, -(1 - out) * slip.rect.height())
        }
        drawSlip(c, slip.rect)
        drawPrint(c, slip.print, slip.rect.left, slip.rect.top, slipInk, slipRed)
        c.restore()
    }

    private companion object { const val ICON = 142f }
}
