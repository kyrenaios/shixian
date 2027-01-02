package io.kyrenaios.shixian

import android.app.AlertDialog
import android.widget.LinearLayout

/** The categories of the 目錄: their names, seal characters and order. */
class CategoriesActivity : ListActivity() {
    override fun show() {
        val all = app.shelf.categories
        title("目錄", 26f)
        text("Tap a category to rename, move or remove it. The 目錄 has ${Order.PER_CONTENTS} to a page.", 14f, R.color.faded)
        title("Categories")
        all.forEachIndexed { i, c ->
            val n = app.shelf.apps(app.apps.all, c.id).size
            row("${i + 1}  ${c.name}", "Seal ${c.seal}, " + if (n == 1) "1 app" else "$n apps") { choose(c) }
        }
        row("Add a category", null, action = true) { edit(null) }
        if (all != ORIGINAL) row("Restore the original fifteen", "Apps in your own categories go back to where they were at first, or become 未編", action = true) {
            AlertDialog.Builder(this).setMessage("Replace your categories with the original fifteen?")
                .setPositiveButton("Restore") { _, _ -> change(ORIGINAL) }.setNegativeButton("Cancel", null).show()
        }
    }

    private fun change(to: List<Category>) { app.setCategories(to); redraw() }

    private fun choose(c: Category) {
        val all = app.shelf.categories
        val at = all.indexOf(c)
        if (at < 0) return redraw() // changed meanwhile
        fun moved(to: Int) = all.toMutableList().apply { add(to, removeAt(at)) }
        val can = listOfNotNull(
            "Rename" to { edit(c) },
            ("Move up" to { change(moved(at - 1)) }).takeIf { at > 0 },
            ("Move down" to { change(moved(at + 1)) }).takeIf { at < all.lastIndex },
            ("Move to…" to { move(c) }).takeIf { all.size > 2 },
            ("Remove" to { remove(c) }).takeIf { all.size > 1 },
        )
        AlertDialog.Builder(this).setTitle(c.name).setItems(can.map { it.first }.toTypedArray()) { _, i -> can[i].second() }.show()
    }

    private fun move(c: Category) {
        val rest = app.shelf.categories - c
        val places = listOf("First") + rest.map { "After ${it.name}" }
        AlertDialog.Builder(this).setTitle("Move ${c.name}")
            .setItems(places.toTypedArray()) { _, i -> change(rest.take(i) + c + rest.drop(i)) }.show()
    }

    private fun remove(c: Category) {
        val n = app.shelf.apps(app.apps.all, c.id).size
        val what = when (n) { 0 -> ""; 1 -> " Its app goes back to where it was at first, or becomes 未編."; else -> " Its $n apps go back to where they were at first, or become 未編." }
        AlertDialog.Builder(this).setMessage("Remove ${c.name}?$what")
            .setPositiveButton("Remove") { _, _ -> change(app.shelf.categories - c) }.setNegativeButton("Cancel", null).show()
    }

    /** Null adds a category at the end. */
    private fun edit(c: Category?) {
        val name = field(c?.name.orEmpty(), 2, "Name, one or two characters")
        val seal = field(c?.seal.orEmpty(), 1, "Seal character, or empty for the name's last")
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(name); addView(seal) }
        dialog(if (c == null) "New category" else c.name, box) {
            val called = name.text.toString().trim()
            if (called.isEmpty()) return@dialog toast("A category needs a name")
            val sign = seal.text.toString().trim().ifEmpty { called.characters().last() }
            val all = app.shelf.categories
            change(if (c == null) all + Category(newId(all), called, sign) else all.map { if (it.id == c.id) Category(c.id, called, sign) else it })
            warn(called + sign)
        }
    }

    /** Never one of the original ids, which the catalogue uses. */
    private fun newId(all: List<Category>) = maxOf(ORIGINAL.size, all.maxOf { it.id } + 1)
}
