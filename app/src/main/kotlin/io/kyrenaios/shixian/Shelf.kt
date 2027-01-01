package io.kyrenaios.shixian

/** The 15 categories of the 目錄, top to bottom, then right to left. */
class Category(val name: String, val seal: String)

val CATEGORIES = listOf(
    Category("小敘", "敘"), Category("尺素", "素"), Category("日行", "日"), Category("行役", "行"), Category("扃鐍", "扃"),
    Category("案牘", "案"), Category("泉布", "泉"), Category("絡繹", "絡"), Category("市廛", "市"), Category("照影", "影"),
    Category("雜俎", "俎"), Category("資具", "具"), Category("聲色", "聲"), Category("讀書", "書"), Category("清客", "客"),
)

/** An installed app: [id] is its component, package/activity. */
data class Entry(val id: String, val label: String)

/** Where an app is kept: a category number, or one of these. */
const val ASIDE = -1
const val UNFILED = -2

/**
 * Sorts apps into categories. The user's own filing wins over [catalogue], whose lines give a component prefix and a
 * category number, or "-" for 存目; the longest matching prefix counts.
 */
class Shelf(catalogue: String, filed: Map<String, Int> = emptyMap()) {
    private class Rule(val prefix: String, val place: Int, val rank: Int)

    private val rules = catalogue.lines().mapIndexedNotNull { i, line ->
        val prefix = line.substringBefore('\t')
        val place = line.substringAfter('\t', "").let { if (it == "-") ASIDE else it.toIntOrNull()?.takeIf(CATEGORIES.indices::contains) }
        if (prefix == "" || place == null) null else Rule(prefix, place, i)
    }
    private val filed = java.util.concurrent.ConcurrentHashMap(filed)

    private fun rule(id: String) = rules.filter { id.startsWith(it.prefix) }.maxByOrNull { it.prefix.length }

    fun place(id: String): Int = filed[id] ?: rule(id)?.place ?: UNFILED

    fun file(id: String, place: Int) { filed[id] = place }
    fun unfile() = filed.clear()
    fun filed(): Map<String, Int> = filed

    /** The apps kept in [place]: in the catalogue's order, then the others by name. */
    fun apps(all: List<Entry>, place: Int): List<Entry> = all.filter { place(it.id) == place }
        .sortedWith(compareBy<Entry> { rule(it.id)?.rank ?: Int.MAX_VALUE }.thenBy { it.label.lowercase() }.thenBy { it.id })
}

/** One side of a leaf; [Filing] asks where an app belongs. */
sealed interface Page {
    data object Home : Page
    data object Contents : Page
    data class Volume(val place: Int, val part: Int = 0) : Page
    data class Filing(val id: String) : Page
}

/** Which leaf follows which. [count] gives the number of apps in a place. */
class Order(private val count: (Int) -> Int) {
    fun parts(place: Int) = maxOf(1, (count(place) + PER_LEAF - 1) / PER_LEAF)

    fun next(page: Page): Page? = when (page) {
        Page.Home -> Page.Contents
        Page.Contents -> Page.Volume(0)
        is Page.Volume -> when {
            page.part + 1 < parts(page.place) -> page.copy(part = page.part + 1)
            page.place in 0 until CATEGORIES.lastIndex -> Page.Volume(page.place + 1)
            else -> null
        }
        is Page.Filing -> null
    }

    companion object { const val PER_LEAF = 20 }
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
