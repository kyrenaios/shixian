package io.kyrenaios.shixian

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs

/** Turns date, hour, temperature and place into the widget's fixed-length columns. */
object Almanac {
    /** What the first page says now. */
    fun page(store: Store, now: LocalDateTime = LocalDateTime.now()): PageText {
        val ms = System.currentTimeMillis()
        val weather = store.weather?.takeIf { ms - (store.weatherAt?.time ?: 0) < 4 * 3_600_000L }
        val lost = store.unresolvedSince.let { it != 0L && ms - it > 4 * 3_600_000L }
        return PageText(
            date = lunar(now.toLocalDate()).text,
            hourName = hourName(now.hour),
            hourMark = hourMark(now.hour),
            weather = weather?.let { temperature(it.temperature) + store.phrase(it.condition) } ?: "未知",
            place = place(store.place.takeUnless { lost }),
            labels = store.shortcuts().map { it.label },
        )
    }

    private const val NUM = "一二三四五六七八九十"
    private const val STEMS = "甲乙丙丁戊己庚辛壬癸"
    private const val BRANCHES = "子丑寅卯辰巳午未申酉戌亥"
    private const val MONTHS = "正二三四五六七八九十冬臘"
    private val HOURS = listOf("夜半", "雞鳴", "平旦", "日出", "食時", "隅中", "日中", "日昃", "哺時", "日入", "黃昏", "人定")

    /**
     * Lunar years 1900-2100: bits 4-15 month lengths, bits 0-3 leap month, bit 16 leap month length.
     * From dromara/carbon (MIT), with 2033 corrected to leap month 11. Do not swap this for
     * android.icu's ChineseCalendar: it starts the years 2027 and 2030 a day off.
     */
    private val YEARS = intArrayOf(
        0x04bd8, 0x04ae0, 0x0a570, 0x054d5, 0x0d260, 0x0d950, 0x16554, 0x056a0, 0x09ad0, 0x055d2, // 1900
        0x04ae0, 0x0a5b6, 0x0a4d0, 0x0d250, 0x1d255, 0x0b540, 0x0d6a0, 0x0ada2, 0x095b0, 0x14977, // 1910
        0x04970, 0x0a4b0, 0x0b4b5, 0x06a50, 0x06d40, 0x1ab54, 0x02b60, 0x09570, 0x052f2, 0x04970, // 1920
        0x06566, 0x0d4a0, 0x0ea50, 0x16a95, 0x05ad0, 0x02b60, 0x186e3, 0x092e0, 0x1c8d7, 0x0c950, // 1930
        0x0d4a0, 0x1d8a6, 0x0b550, 0x056a0, 0x1a5b4, 0x025d0, 0x092d0, 0x0d2b2, 0x0a950, 0x0b557, // 1940
        0x06ca0, 0x0b550, 0x15355, 0x04da0, 0x0a5d0, 0x14573, 0x052d0, 0x0a9a8, 0x0e950, 0x06aa0, // 1950
        0x0aea6, 0x0ab50, 0x04b60, 0x0aae4, 0x0a570, 0x05260, 0x0f263, 0x0d950, 0x05b57, 0x056a0, // 1960
        0x096d0, 0x04dd5, 0x04ad0, 0x0a4d0, 0x0d4d4, 0x0d250, 0x0d558, 0x0b540, 0x0b5a0, 0x195a6, // 1970
        0x095b0, 0x049b0, 0x0a974, 0x0a4b0, 0x0b27a, 0x06a50, 0x06d40, 0x0af46, 0x0ab60, 0x09570, // 1980
        0x04af5, 0x04970, 0x064b0, 0x074a3, 0x0ea50, 0x06b58, 0x05ac0, 0x0ab60, 0x096d5, 0x092e0, // 1990
        0x0c960, 0x0d954, 0x0d4a0, 0x0da50, 0x07552, 0x056a0, 0x0abb7, 0x025d0, 0x092d0, 0x0cab5, // 2000
        0x0a950, 0x0b4a0, 0x0baa4, 0x0ad50, 0x055d9, 0x04ba0, 0x0a5b0, 0x15176, 0x052b0, 0x0a930, // 2010
        0x07954, 0x06aa0, 0x0ad50, 0x05b52, 0x04b60, 0x0a6e6, 0x0a4e0, 0x0d260, 0x0ea65, 0x0d530, // 2020
        0x05aa0, 0x076a3, 0x096d0, 0x04afb, 0x04ad0, 0x0a4d0, 0x1d0b6, 0x0d250, 0x0d520, 0x0dd45, // 2030
        0x0b5a0, 0x056d0, 0x055b2, 0x049b0, 0x0a577, 0x0a4b0, 0x0aa50, 0x1b255, 0x06d20, 0x0ada0, // 2040
        0x14b63, 0x09370, 0x049f8, 0x04970, 0x064b0, 0x168a6, 0x0ea50, 0x06b20, 0x1a6c4, 0x0aae0, // 2050
        0x0a2e0, 0x0d2e3, 0x0c960, 0x0d557, 0x0d4a0, 0x0da50, 0x05d55, 0x056a0, 0x0a6d0, 0x055d4, // 2060
        0x052d0, 0x0a9b8, 0x0a950, 0x0b4a0, 0x0b6a6, 0x0ad50, 0x055a0, 0x0aba4, 0x0a5b0, 0x052b0, // 2070
        0x0b273, 0x06930, 0x07337, 0x06aa0, 0x0ad50, 0x14b55, 0x04b60, 0x0a570, 0x054e4, 0x0d160, // 2080
        0x0e968, 0x0d520, 0x0daa0, 0x16aa6, 0x056d0, 0x04ae0, 0x0a9d4, 0x0a2d0, 0x0d150, 0x0f252, // 2090
        0x0d520, // 2100
    )

    data class Lunar(val text: String, val day: String)

    private fun monthDays(y: Int, m: Int) = if (YEARS[y - 1900] and (0x10000 shr m) != 0) 30 else 29
    private fun leapMonth(y: Int) = YEARS[y - 1900] and 15
    private fun leapDays(y: Int) = if (leapMonth(y) == 0) 0 else if (YEARS[y - 1900] and 0x10000 != 0) 30 else 29

    fun lunar(date: LocalDate): Lunar {
        var left = (date.toEpochDay() - LocalDate.of(1900, 1, 31).toEpochDay()).toInt()
        require(left >= 0) { "before 1900" }
        var y = 1900
        while (true) {
            val days = leapDays(y) + (1..12).sumOf { monthDays(y, it) }
            if (left < days) break
            left -= days
            y++
        }
        var m = 1
        var leap = false
        while (true) {
            val days = if (leap) leapDays(y) else monthDays(y, m)
            if (left < days) break
            left -= days
            if (!leap && m == leapMonth(y)) leap = true else { leap = false; m++ }
        }
        val d = left + 1
        val day = when {
            d <= 10 -> "初" + NUM[d - 1]
            d < 20 -> "十" + NUM[d - 11]
            d == 20 -> "二十"
            d < 30 -> "廿" + NUM[d - 21]
            else -> "三十"
        }
        // 閏 takes the place of 年 so the column is always twelve characters.
        return Lunar("${STEMS[(y - 4) % 10]}${BRANCHES[(y - 4) % 12]}${if (leap) "閏" else "年"}${MONTHS[m - 1]}月$day", day)
    }

    private fun watch(hour: Int) = (hour + 1) / 2 % 12
    fun hourName(hour: Int) = HOURS[watch(hour)]
    fun hourMark(hour: Int) = "${BRANCHES[watch(hour)]}${if (hour % 2 == 1) "初" else "正"}刻"

    fun temperature(t: Int): String {
        val a = abs(t)
        val tens = a / 10
        val unit = a % 10
        val head = when {
            t < -10 -> "零下"
            t < 0 -> "气溫零下"
            t == 0 -> "气溫攝氏"
            t <= 10 -> "气溫零上"
            else -> "气溫"
        }
        val mid = when {
            a == 10 || tens == 0 -> ""
            tens == 1 -> "十有"
            tens == 2 -> if (unit == 0) "二十" else "廿有"
            tens == 3 -> if (unit == 0) "三十" else "卅有"
            else -> "${NUM[tens - 1]}十"
        }
        val tail = when {
            a == 0 -> "零度"
            a == 10 -> "十度"
            unit == 0 -> "度整"
            else -> "${NUM[unit - 1]}度"
        }
        return head + mid + tail
    }

    fun place(name: String?): String {
        if (name.isNullOrEmpty()) return "此地乃娑婆世界之某處也"
        return "此地乃" + name.take(9) + if (name.length > 8) "" else "也"
    }
}
