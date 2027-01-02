package io.kyrenaios.shixian

import android.app.Activity
import android.app.AlertDialog
import android.content.res.Configuration
import android.os.Bundle
import android.text.InputFilter
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** A screen of the settings: a list of titles and rows, written anew by [show] whenever something changed. */
abstract class ListActivity : Activity() {
    protected val store get() = app.store
    private lateinit var page: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setContentView(ScrollView(this).apply {
            addView(page)
            clipToPadding = false
            setOnApplyWindowInsetsListener { v, insets ->
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
                v.setPadding(b.left + dp(20), b.top + dp(12), b.right + dp(20), b.bottom + dp(24))
                insets
            }
        })
        actionBar?.hide()
        if (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES) {
            val dark = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(dark, dark)
        }
    }

    override fun onResume() { super.onResume(); redraw() }

    /** Writes the rows, from the top. */
    protected abstract fun show()

    protected fun redraw() { page.removeAllViews(); show() }

    /** A field for at most [most] characters, however many code units they take. */
    protected fun field(text: String, most: Int, hint: String) = EditText(this).apply {
        setText(text); this.hint = hint
        filters = arrayOf(InputFilter { src, a, b, dst, c, d ->
            val rest = dst.substring(0, c) + src.substring(a, b) + dst.substring(d)
            if (rest.codePointCount(0, rest.length) <= most || (b - a) <= (d - c)) null else ""
        })
    }

    /** Says so if [text] cannot be written in seal script. */
    protected fun warn(text: String) {
        val missing = app.art.missing(text)
        if (missing.isNotEmpty()) toast("The seal font has no ${missing.joinToString("")}; an ordinary font is used instead")
    }

    protected fun dp(n: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, n.toFloat(), resources.displayMetrics).toInt()
    protected fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    protected fun padded(v: View) = LinearLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(v, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) }
    protected fun dialog(title: String, v: View, done: () -> Unit) = AlertDialog.Builder(this).setTitle(title).setView(padded(v))
        .setPositiveButton("Save") { _, _ -> done() }.setNegativeButton("Cancel", null).show()

    protected fun text(s: String, size: Float, color: Int = R.color.ink, to: ViewGroup = page) =
        TextView(this).apply { text = s; textSize = size; setTextColor(getColor(color)) }.also { to.addView(it) }
    protected fun title(s: String, size: Float = 14f) = text(s, size).apply {
        setPadding(0, dp(20), 0, dp(4)); isAccessibilityHeading = true
        setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    /** [action] rows do something at once, so they are printed in cinnabar like the buttons. */
    protected fun row(name: String, detail: String?, action: Boolean = false, tap: (() -> Unit)?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56); setPadding(0, dp(8), 0, dp(8))
        }
        text(name, 17f, if (action) R.color.button else R.color.ink, box)
        if (detail != null) text(detail, 14f, R.color.faded, box)
        if (tap != null) {
            box.setOnClickListener { tap() }
            val v = TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackground, v, true)
            box.setBackgroundResource(v.resourceId)
        }
        page.addView(box)
    }
}
