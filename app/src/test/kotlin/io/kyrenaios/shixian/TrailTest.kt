package io.kyrenaios.shixian

import org.junit.Assert.assertEquals
import org.junit.Test

class TrailTest {
    private val order = Order(List(16) { it }) { if (it == 1) 25 else 3 }
    private fun mend(vararg way: Page) = mended(way.toList(), order::nearest)

    @Test fun nothingGone() {
        val way = listOf(Page.Home, Page.Contents(), Page.Contents(1), Page.Volume(1), Page.Volume(1, 1), Page.Filing("a"), Page.Filing("a", 1))
        assertEquals(way, mended(way, order::nearest))
        assertEquals(listOf(Page.Home), mend(Page.Home))
    }

    @Test fun shrunkenContents() {
        assertEquals(listOf(Page.Home, Page.Contents(), Page.Contents(1)), mend(Page.Home, Page.Contents(), Page.Contents(1), Page.Contents(2)))
        assertEquals(listOf(Page.Home, Page.Contents(), Page.Contents(1), Page.Volume(3)),
            mend(Page.Home, Page.Contents(), Page.Contents(1), Page.Contents(2), Page.Volume(3)))
        assertEquals(listOf(Page.Home, Page.Contents(), Page.Filing("a"), Page.Filing("a", 1)),
            mend(Page.Home, Page.Contents(), Page.Filing("a"), Page.Filing("a", 1), Page.Filing("a", 2)))
    }

    @Test fun goneCategoryOpensTheContents() =
        assertEquals(listOf(Page.Home, Page.Contents()), mend(Page.Home, Page.Contents(), Page.Contents(1), Page.Volume(40)))

    @Test fun goneCategoryOnTheWay() =
        assertEquals(listOf(Page.Home, Page.Contents(), Page.Volume(3)), mend(Page.Home, Page.Contents(), Page.Volume(40), Page.Volume(3)))

    @Test fun shrunkenVolume() = assertEquals(listOf(Page.Home, Page.Contents(), Page.Volume(2), Page.Volume(3)),
        mend(Page.Home, Page.Contents(), Page.Volume(2), Page.Volume(2, 1), Page.Volume(3)))
}
