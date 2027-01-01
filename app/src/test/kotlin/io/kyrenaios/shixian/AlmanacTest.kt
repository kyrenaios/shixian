package io.kyrenaios.shixian

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AlmanacTest {
    private fun resource(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test fun `lunar dates match the Hong Kong Observatory 2024-2050`() {
        val lines = resource("lunar.tsv").trim().lines()
        assertEquals(9862, lines.size)
        for (line in lines) {
            val (date, want) = line.split("\t")
            val (y, m, d) = date.split("-").map(String::toInt)
            assertEquals(date, want, Almanac.lunar(LocalDate.of(y, m, d)).text)
        }
    }

    @Test fun `every column fits twelve cells`() {
        var d = LocalDate.of(1901, 1, 1)
        while (d.year < 2100) { assertEquals(7, Almanac.lunar(d).text.length); d = d.plusDays(1) }
        for (h in 0..23) assertEquals(5, (Almanac.hourName(h) + Almanac.hourMark(h)).length)
        for (t in -60..60) assertEquals("$t", 6, Almanac.temperature(t).length)
        for (n in 0..14) assertTrue(Almanac.place("山".repeat(n)).length <= 12)
    }

    @Test fun `text matches the old widget`() {
        assertEquals("日中午正刻", Almanac.hourName(12) + Almanac.hourMark(12))
        assertEquals("夜半子初刻", Almanac.hourName(23) + Almanac.hourMark(23))
        assertEquals("夜半子正刻", Almanac.hourName(0) + Almanac.hourMark(0))
        assertEquals("雞鳴丑初刻", Almanac.hourName(1) + Almanac.hourMark(1))
        assertEquals("气溫零上五度", Almanac.temperature(5))
        assertEquals("零下十有五度", Almanac.temperature(-15))
        assertEquals("气溫零下十度", Almanac.temperature(-10))
        assertEquals("零下二十度整", Almanac.temperature(-20))
        assertEquals("气溫三十度整", Almanac.temperature(30))
        assertEquals("此地乃美國新涵塘曼哈頓也", Almanac.place("美國新涵塘曼哈頓"))
        assertEquals("此地乃娑婆世界之某處也", Almanac.place(null))
    }
}
