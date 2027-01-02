package io.kyrenaios.shixian

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShelfTest {
    private val rules = "com.a/\t3\ncom.a/.Tool\t11\ncom.sim/\t-\ncom.b/\t3\n"
    private fun entry(id: String, label: String = id) = Entry(id, label)

    @Test fun longestPrefixWins() {
        val shelf = Shelf(rules)
        assertEquals(3, shelf.place("com.a/.Main"))
        assertEquals(11, shelf.place("com.a/.Tool"))
        assertEquals(ASIDE, shelf.place("com.sim/.Main"))
        assertEquals(UNFILED, shelf.place("com.new/.Main"))
        assertEquals("a prefix is not a package name", UNFILED, shelf.place("com.ab/.Main"))
    }

    @Test fun iconPackOnlyAdds() {
        val shelf = Shelf(rules + "\n" + "com.sim/\t5\ncom.extra/\t6\ncom.bad/\t99\ncom.bad\n")
        assertEquals(ASIDE, shelf.place("com.sim/.Main"))
        assertEquals(6, shelf.place("com.extra/.Main"))
        assertEquals(UNFILED, shelf.place("com.bad/.Main"))
    }

    @Test fun ownFilingWins() {
        val shelf = Shelf(rules, mapOf("com.a/.Main" to 7))
        assertEquals(7, shelf.place("com.a/.Main"))
        shelf.file("com.new/.Main", ASIDE)
        assertEquals(ASIDE, shelf.place("com.new/.Main"))
        assertEquals(mapOf("com.a/.Main" to 7, "com.new/.Main" to ASIDE), shelf.filed())
    }

    @Test fun goneCategoriesLoseTheirApps() {
        val shelf = Shelf(rules, mapOf("own/.Main" to 40, "lost/.Main" to 41), ORIGINAL.filter { it.id != 3 } + Category(40, "夢溪", "夢"))
        assertEquals(UNFILED, shelf.place("com.a/.Main"))
        assertEquals(11, shelf.place("com.a/.Tool"))
        assertEquals(40, shelf.place("own/.Main"))
        assertEquals(UNFILED, shelf.place("lost/.Main"))
        assertEquals(ASIDE, shelf.place("com.sim/.Main"))
        assertEquals("夢溪", shelf.category(40)?.name)
        assertNull(shelf.category(3))
    }

    @Test fun catalogueOrderThenNames() {
        val shelf = Shelf(rules, mapOf("z" to 3, "y" to 3))
        val all = listOf(entry("y", "beta"), entry("z", "Alpha"), entry("com.b/.Main"), entry("com.a/.Main"))
        assertEquals(listOf("com.a/.Main", "com.b/.Main", "z", "y"), shelf.apps(all, 3).map { it.id })
    }

    @Test fun leavesFollowEachOther() {
        val order = Order(ORIGINAL.map { it.id }) { if (it == 0) 21 else if (it == 1) 20 else 0 }
        assertEquals(Page.Contents(), order.next(Page.Home))
        assertEquals("fifteen fill one leaf", Page.Volume(0), order.next(Page.Contents()))
        assertEquals(Page.Volume(0, 1), order.next(Page.Volume(0)))
        assertEquals(Page.Volume(1), order.next(Page.Volume(0, 1)))
        assertEquals(Page.Volume(2), order.next(Page.Volume(1)))
        assertNull(order.next(Page.Volume(14)))
        assertNull(order.next(Page.Volume(ASIDE)))
        assertNull(order.next(Page.Filing("a")))
    }

    @Test fun contentsRunOn() {
        val order = Order(List(31) { 100 - it }) { 0 }
        assertEquals(3, order.contents)
        assertEquals(Page.Contents(1), order.next(Page.Contents()))
        assertEquals(Page.Volume(100), order.next(Page.Contents(2)))
        assertEquals("in their own order, not by id", Page.Volume(99), order.next(Page.Volume(100)))
        assertNull(order.next(Page.Volume(70)))
        assertEquals(Page.Filing("a", 2), order.next(Page.Filing("a", 1)))
        assertNull(order.next(Page.Filing("a", 2)))
    }

    @Test fun lostPagesFallBack() {
        val order = Order(listOf(4, 2)) { if (it == 4) 5 else 0 }
        assertEquals(Page.Contents(), order.nearest(Page.Contents(3)))
        assertEquals(Page.Volume(4), order.nearest(Page.Volume(4, 2)))
        assertEquals(Page.Contents(), order.nearest(Page.Volume(7)))
        assertEquals(Page.Volume(ASIDE), order.nearest(Page.Volume(ASIDE)))
        assertEquals(Page.Filing("a"), order.nearest(Page.Filing("a", 1)))
    }

    @Test fun numerals() = assertEquals(listOf("無", "一", "十", "十二", "廿", "廿一", "卅", "四十五", "100"),
        listOf(0, 1, 10, 12, 20, 21, 30, 45, 100).map(::numeral))

    @Test fun shippedCatalogueIsSound() {
        val text = javaClass.classLoader!!.getResource("catalogue.txt")!!.readText()
        val shelf = Shelf(text)
        assertEquals(0, shelf.place("com.tencent.mm/.ui.LauncherUI"))
        text.lines().filter { it.isNotBlank() }.forEach {
            val (prefix, place) = it.split('\t')
            assert('/' in prefix) { prefix }
            assert(place == "-" || ORIGINAL.any { c -> c.id == place.toInt() }) { it }
        }
    }
}
