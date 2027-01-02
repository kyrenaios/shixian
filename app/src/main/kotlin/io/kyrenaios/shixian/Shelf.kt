package io.kyrenaios.shixian

/** A category of the 目錄. Apps are filed under its [id], which stays the same when it is renamed or moved. */
data class Category(val id: Int, val name: String, val seal: String)

/** The categories to begin with, top to bottom, then right to left. The catalogue refers to their ids. */
val ORIGINAL = listOf(
    Category(0, "小敘", "敘"), Category(1, "尺素", "素"), Category(2, "日行", "日"), Category(3, "行役", "行"), Category(4, "扃鐍", "扃"),
    Category(5, "案牘", "案"), Category(6, "泉布", "泉"), Category(7, "絡繹", "絡"), Category(8, "市廛", "市"), Category(9, "照影", "影"),
    Category(10, "雜俎", "俎"), Category(11, "資具", "具"), Category(12, "聲色", "聲"), Category(13, "讀書", "書"), Category(14, "清客", "客"),
)

/** An installed app: [id] is its component, package/activity. */
data class Entry(val id: String, val label: String)

/** Where an app is kept: the id of a category, or one of these. */
const val ASIDE = -1
const val UNFILED = -2

/**
 * Sorts apps into categories. The user's own filing wins over [catalogue], whose lines give a component prefix and a
 * category id, or "-" for 存目; the longest matching prefix counts. Apps of a category that is gone are unfiled.
 */
class Shelf(catalogue: String, filed: Map<String, Int> = emptyMap(), val categories: List<Category> = ORIGINAL) {
    private val ids = categories.mapTo(HashSet()) { it.id }
    private class Rule(val prefix: String, val place: Int, val rank: Int)

    private val rules = catalogue.lines().mapIndexedNotNull { i, line ->
        val prefix = line.substringBefore('\t')
        val place = line.substringAfter('\t', "").let { if (it == "-") ASIDE else it.toIntOrNull()?.takeIf { id -> ORIGINAL.any { c -> c.id == id } } }
        if (prefix == "" || place == null) null else Rule(prefix, place, i)
    }
    private val filed = java.util.concurrent.ConcurrentHashMap(filed)

    private fun rule(id: String) = rules.filter { id.startsWith(it.prefix) }.maxByOrNull { it.prefix.length }

    fun place(id: String): Int = (filed[id] ?: rule(id)?.place ?: UNFILED).let { if (it == ASIDE || it in ids) it else UNFILED }

    fun category(place: Int): Category? = categories.find { it.id == place }

    fun file(id: String, place: Int) { filed[id] = place }
    fun unfile() = filed.clear()
    fun filed(): Map<String, Int> = filed

    /** The apps kept in [place]: in the catalogue's order, then the others by name. */
    fun apps(all: List<Entry>, place: Int): List<Entry> = all.filter { place(it.id) == place }
        .sortedWith(compareBy<Entry> { rule(it.id)?.rank ?: Int.MAX_VALUE }.thenBy { it.label.lowercase() }.thenBy { it.id })
}

/** One side of a leaf; [Filing] asks where an app belongs. A later [part] continues the leaf before. */
sealed interface Page {
    data object Home : Page
    data class Contents(val part: Int = 0) : Page
    data class Volume(val place: Int, val part: Int = 0) : Page
    data class Filing(val id: String, val part: Int = 0) : Page
}

/** Which leaf follows which. [places] are the ids of the categories in order; [count] gives the number of apps in one. */
class Order(private val places: List<Int>, private val count: (Int) -> Int) {
    fun parts(place: Int) = leaves(count(place), PER_LEAF)
    /** The leaves of the 目錄, and of the same list when it asks where an app belongs. */
    val contents get() = leaves(places.size, PER_CONTENTS)

    private fun leaves(things: Int, each: Int) = maxOf(1, (things + each - 1) / each)

    fun next(page: Page): Page? = when (page) {
        Page.Home -> Page.Contents()
        is Page.Contents -> if (page.part + 1 < contents) Page.Contents(page.part + 1) else places.firstOrNull()?.let { Page.Volume(it) }
        is Page.Volume -> when {
            page.part + 1 < parts(page.place) -> page.copy(part = page.part + 1)
            page.place in places -> places.getOrNull(places.indexOf(page.place) + 1)?.let { Page.Volume(it) }
            else -> null
        }
        is Page.Filing -> if (page.part + 1 < contents) page.copy(part = page.part + 1) else null
    }

    /** [page], or what is left of it after apps or categories have gone: an earlier part, or the 目錄. */
    fun nearest(page: Page): Page = when (page) {
        Page.Home -> page
        is Page.Contents -> Page.Contents(page.part.coerceAtMost(contents - 1))
        is Page.Volume -> if (page.place == ASIDE || page.place in places) page.copy(part = page.part.coerceAtMost(parts(page.place) - 1)) else Page.Contents()
        is Page.Filing -> page.copy(part = page.part.coerceAtMost(contents - 1))
    }

    companion object {
        const val PER_LEAF = 20
        const val PER_CONTENTS = 15
    }
}

/** 一 to 九十九, with 廿 and 卅 as in the widget. */
fun numeral(n: Int): String {
    val units = "一二三四五六七八九"
    val unit = if (n % 10 == 0) "" else units[n % 10 - 1].toString()
    return when {
        n <= 0 -> "無"
        n < 10 -> unit
        n < 20 -> "十$unit"
        n < 30 -> "廿$unit"
        n < 40 -> "卅$unit"
        n < 100 -> "${units[n / 10 - 1]}十$unit"
        else -> "$n"
    }
}
