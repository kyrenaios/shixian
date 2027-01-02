package io.kyrenaios.shixian

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.StateListDrawable
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * The pages gone through, the open one last, after apps or categories have changed: each becomes its [nearest]. Where
 * that leads to a page passed before, the way in between is dropped, so going back never shows a page twice.
 */
fun mended(way: List<Page>, nearest: (Page) -> Page): List<Page> = way.map(nearest).fold(emptyList()) { passed, page ->
    if (page in passed) passed.take(passed.indexOf(page) + 1) else passed + page
}

/**
 * The book. The next leaf of a right-to-left book lies to the left, so swiping right turns forward and swiping left
 * goes back. What can be touched are transparent child views, so screen readers see them too.
 */
class BookView(context: Context, private val act: (Act, Rect?) -> Unit) : ViewGroup(context) {
    private var leaves: Leaves? = null
    var page: Page = Page.Home
        private set
    private var trail = listOf<Page>()
    private var slip: Slip? = null
    private var slipOut = 1f

    /** The two leaves of a turn: [under] stays, the edge of [over] is at [edge], from 0 to 1 of the width. */
    private class Turn(val under: Page, val over: Page, val to: Page, val forward: Boolean) { var edge = if (forward) 0f else 1f }
    private var turn: Turn? = null
    private var animator: ValueAnimator? = null

    private val ahead = Executors.newSingleThreadExecutor()
    private val shade = Paint()
    private val shadeWidth = 90 * resources.displayMetrics.widthPixels / 1008f

    init {
        setWillNotDraw(false)
        shade.shader = LinearGradient(0f, 0f, shadeWidth, 0f, 0x44000000, 0, Shader.TileMode.CLAMP)
    }

    /** New screen size or theme. */
    fun show(fresh: Leaves) { stop(); leaves = fresh; slip = null; mend(); settled() }

    /** The words, the apps or their places have changed. */
    fun refresh() {
        if (turn != null) { animator?.end(); stop() }
        slip = null
        mend()
        settled()
    }

    /** Leaves no page open, or to go back to, that is no longer there. */
    private fun mend() {
        val p = page
        if (p is Page.Filing && context.app.apps.entry(p.id) == null) { page = Page.Contents(); trail = listOf(Page.Home) }
        val way = leaves?.mend(trail + page) ?: return
        page = way.last()
        trail = way.dropLast(1)
    }

    // ---- Going places
    fun go(to: Page) { if (turn == null && to != page) { slip = null; begin(to, true)?.let { finish(it, true) } } }

    fun back(): Boolean {
        if (turn != null) return true
        if (slip != null) { closeSlip(); return true }
        val to = trail.lastOrNull() ?: return false
        begin(to, false)?.let { finish(it, true) }
        return true
    }

    /** To 時憲書, as the Home button asks. */
    fun home(animated: Boolean) {
        animator?.end(); stop()
        slip = null
        if (page == Page.Home) return settled()
        trail = listOf(Page.Home)
        if (animated) back() else { page = Page.Home; trail = emptyList(); settled() }
    }

    fun jump(to: Page) { stop(); slip = null; arrive(to, true); settled() }

    private fun arrive(to: Page, forward: Boolean) {
        trail = when {
            to == Page.Home -> emptyList()
            to == Page.Contents() -> listOf(Page.Home)
            forward -> trail + page
            else -> trail.dropLast(1)
        }
        page = to
    }

    private fun begin(to: Page, forward: Boolean): Turn? {
        val l = leaves ?: return null
        if (to != Page.Home) l.leaf(to)
        removeAllViews()
        return Turn(if (forward) page else to, if (forward) to else page, to, forward).also { turn = it; invalidate() }
    }

    private fun finish(t: Turn, done: Boolean) {
        val goal = if (done == t.forward) 1f else 0f
        animator = ValueAnimator.ofFloat(t.edge, goal).apply {
            duration = (TURN * abs(goal - t.edge)).toLong()
            interpolator = DecelerateInterpolator(1.3f)
            addUpdateListener { t.edge = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: Animator) {
                    if (turn !== t) return
                    turn = null
                    animator = null
                    if (done) arrive(t.to, t.forward)
                    settled()
                }
            })
            start()
        }
    }

    private fun stop() { turn = null; animator?.cancel(); animator = null }

    /** Lays out what can be touched now, and prepares the leaves that may come next. */
    private fun settled() {
        removeAllViews()
        val l = leaves ?: return
        val s = slip
        if (s == null) l.hot(page).forEach(::add) else {
            add(Hot(RectF(0f, 0f, width.toFloat(), height.toFloat()), resources.getString(android.R.string.cancel), null)) { closeSlip() }
            s.hot.forEach(::add)
        }
        requestLayout()
        invalidate()
        val soon = listOfNotNull(l.next(page), trail.lastOrNull()).filter { it != Page.Home }
        ahead.execute { if (leaves === l) soon.forEach { l.leaf(it) } }
    }

    private fun add(hot: Hot) = add(hot, null)
    private fun add(hot: Hot, tapped: (() -> Unit)?) {
        addView(View(context).apply {
            tag = hot.rect
            contentDescription = hot.label
            fun where() = Rect().also(hot.rect::roundOut)
            if (tapped != null || hot.tap != null) setOnClickListener { if (tapped != null) tapped() else run(hot.tap!!, where()) }
            if (hot.hold != null) setOnLongClickListener { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); run(hot.hold, where()); true }
            val leaf = (hot.tap as? Act.Go)?.page
            if (leaf != null && leaf != Page.Home) setOnTouchListener { _, e ->
                if (e.actionMasked == MotionEvent.ACTION_DOWN) leaves?.let { l -> ahead.execute { l.leaf(leaf) } } // a head start on the tap
                false
            }
            if (tapped == null && hot.tap != null) background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(if (leaves?.night == true) 0x1AFFFFFF else 0x14000000))
                addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
                setExitFadeDuration(150)
            }
        })
    }

    private fun run(a: Act, from: Rect) {
        val l = leaves ?: return
        when (a) {
            is Act.Go -> go(a.page)
            is Act.Ask -> lay(l.menu(a.id, RectF(from)))
            Act.PullSlip -> lay(l.unfiledSlip())
            is Act.Open, is Act.Details, is Act.Remove -> { act(a, from); if (slip?.slides == false) { slip = null; settled() } }
            else -> act(a, from)
        }
    }

    // ---- Slips
    private fun lay(s: Slip) {
        slip = s
        slipOut = if (s.slides) 0f else 1f
        settled()
        if (s.slides) slide(1f) {}
    }

    private fun closeSlip() {
        val s = slip ?: return
        if (s.slides) slide(0f) { if (slip === s) { slip = null; settled() } } else { slip = null; settled() }
    }

    private fun slide(to: Float, then: () -> Unit) = ValueAnimator.ofFloat(slipOut, to).apply {
        duration = TURN
        interpolator = DecelerateInterpolator(1.5f)
        addUpdateListener { slipOut = it.animatedValue as Float; invalidate() }
        addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(a: Animator) = then() })
    }.start()

    // ---- Drawing
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) getChildAt(i).let { v ->
            val rect = v.tag as RectF
            v.measure(MeasureSpec.makeMeasureSpec(rect.width().toInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(rect.height().toInt(), MeasureSpec.EXACTLY))
            v.layout(rect.left.toInt(), rect.top.toInt(), rect.left.toInt() + rect.width().toInt(), rect.top.toInt() + rect.height().toInt())
        }
    }

    override fun onDraw(c: Canvas) {
        val l = leaves ?: return
        val t = turn
        if (t == null) {
            l.draw(c, page)
            slip?.let { l.draw(c, it, slipOut) }
            return
        }
        val x = t.edge * width
        c.save(); c.clipRect(x, 0f, width.toFloat(), height.toFloat()); l.draw(c, t.under); c.restore()
        c.save(); c.clipRect(0f, 0f, x, height.toFloat()); l.draw(c, t.over); c.restore()
        if (t.edge > 0f && t.edge < 1f) {
            c.save()
            c.translate(x, 0f)
            c.drawRect(0f, l.printed.start, shadeWidth, l.printed.endInclusive, shade)
            c.restore()
        }
    }

    // ---- Swiping
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val fling = 400 * resources.displayMetrics.density
    private var downX = 0f
    private var downY = 0f
    private var speed: VelocityTracker? = null

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; speed?.recycle(); speed = VelocityTracker.obtain().apply { addMovement(e) }; return animator != null }
            // A quick flick may bring only one movement, so the one that starts the turn also moves it.
            MotionEvent.ACTION_MOVE -> { speed?.addMovement(e); if (pulled(e)) { drag(e); return true } }
        }
        return false
    }

    private fun pulled(e: MotionEvent): Boolean {
        val dx = e.x - downX
        return abs(dx) > slop && abs(dx) > abs(e.y - downY) * 1.2f
    }

    private fun drag(e: MotionEvent) {
        if (animator != null || downX.isNaN()) return
        if (turn == null) {
            if (!pulled(e)) return
            val forward = e.x > downX
            if (slip != null) { if (!forward) closeSlip(); downX = Float.NaN; return }
            val to = (if (forward) leaves?.next(page) else trail.lastOrNull()) ?: return
            downX += if (forward) slop else -slop // so the page does not jump to the finger
            begin(to, forward)
        }
        turn?.let { t ->
            t.edge = ((e.x - downX) / width).let { if (t.forward) it else 1 + it }.coerceIn(0f, 1f)
            invalidate()
        }
    }

    @Suppress("ClickableViewAccessibility") // taps belong to the child views
    override fun onTouchEvent(e: MotionEvent): Boolean {
        speed?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> drag(e)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (e.actionMasked == MotionEvent.ACTION_UP) drag(e)
                val t = turn
                if (t != null && animator == null) {
                    speed?.computeCurrentVelocity(1000)
                    val v = (speed?.xVelocity ?: 0f) * if (t.forward) 1 else -1
                    val part = if (t.forward) t.edge else 1 - t.edge
                    finish(t, e.actionMasked == MotionEvent.ACTION_UP && (v > fling || part > .35f && v > -fling))
                }
                speed?.recycle(); speed = null
            }
        }
        return true
    }

    private companion object { const val TURN = 220L }
}
