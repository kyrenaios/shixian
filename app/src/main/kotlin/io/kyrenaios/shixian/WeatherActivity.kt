package io.kyrenaios.shixian

import android.app.AlertDialog

/** What the first page says of each kind of weather. */
class WeatherActivity : ListActivity() {
    override fun show() {
        title("天氣", 26f)
        text("Tap a phrase to write your own, of up to $LONGEST_PHRASE characters.", 14f, R.color.faded)
        title("Phrases")
        val own = store.phrases
        PHRASES.forEach { p -> row(store.phrase(p.key), p.kind + if (p.key in own) " · yours" else "") { edit(p) } }
        if (own.isNotEmpty()) row("Restore the original phrases", null, action = true) {
            AlertDialog.Builder(this).setMessage("Replace all your phrases with the original ones?")
                .setPositiveButton("Restore") { _, _ -> change(emptyMap()) }.setNegativeButton("Cancel", null).show()
        }
    }

    private fun change(to: Map<String, String>) { store.phrases = to; app.wordsChanged(); redraw() }

    private fun edit(p: Phrase, text: String = store.phrase(p.key)) {
        val field = field(text, 60, p.text) // room for what a keyboard writes before it is turned into characters
        val b = AlertDialog.Builder(this).setTitle(p.kind).setView(padded(field))
            .setPositiveButton("Save") { _, _ ->
                val s = field.text.toString().trim()
                val n = s.characters().size
                when {
                    s == p.text || n == 0 -> change(store.phrases - p.key)
                    n > LONGEST_PHRASE -> { toast("A phrase has room for $LONGEST_PHRASE characters"); edit(p, s) }
                    s.any(Char::isWhitespace) -> { toast("A phrase has no spaces"); edit(p, s) }
                    else -> { change(store.phrases + (p.key to s)); warn(s) }
                }
            }.setNegativeButton("Cancel", null)
        if (p.key in store.phrases) b.setNeutralButton("Original") { _, _ -> change(store.phrases - p.key) }
        b.show()
    }
}
