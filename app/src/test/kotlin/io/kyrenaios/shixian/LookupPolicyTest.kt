package io.kyrenaios.shixian

import io.kyrenaios.shixian.LookupPolicy.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LookupPolicyTest {
    /** Plays a trip through the same loop the tracker runs: leave the fence, decide, move the fence. */
    private class Trip(var state: LookupState = LookupState()) {
        var google = 0; var phone = 0; var waits = 0
        val cache = RecentPlaces()
        var fence: Pair<Fix, Double>? = null
        var retryAt = Long.MAX_VALUE
        var worstLag = 0.0

        fun at(east: Double, seconds: Long, speed: Float, day: Long = 1, month: Int = 1) {
            val fix = Fix(48.85, 2.35 + east / 73_200, seconds * 1000, speed)
            val f = fence
            val left = f == null || LookupPolicy.metres(f.first, fix) > f.second
            if (!left && fix.time < retryAt) return
            when (val d = LookupPolicy.decide(state, fix, day, month)) {
                Decision.Keep -> Unit
                is Decision.Wait -> { waits++; retryAt = d.at; return }
                else -> {
                    state.last?.let { worstLag = maxOf(worstLag, LookupPolicy.metres(it, fix)) }
                    if (cache.find(fix) == null) {
                        if (d == Decision.AskGoogle) { google++; state = LookupPolicy.counted(state, day, month) } else phone++
                        cache.add(fix, "x")
                    }
                    state = state.copy(last = fix)
                }
            }
            retryAt = Long.MAX_VALUE
            fence = fix to LookupPolicy.radius(speed)
        }
    }

    @Test fun `staying put costs one lookup`() {
        val t = Trip()
        for (s in 0L..86_400 step 60) t.at(if (s / 60 % 2 == 0L) 0.0 else 60.0, s, 0f) // GPS jitter
        assertEquals(1, t.google)
    }

    @Test fun `an hour's walk is followed closely`() {
        val t = Trip()
        for (s in 0L..3600 step 10) t.at(s * 1.4, s, 1.4f)
        assertTrue("${t.google}", t.google in 12..18)
        assertTrue("${t.worstLag}", t.worstLag < 350)
    }

    @Test fun `city hopping day stays far below the cap`() {
        val t = Trip(); var s = 0L; var x = 0.0
        repeat(8) { // eight 4 km rides at 30 km/h, an hour's stop after each
            repeat(48) { s += 10; x += 83.0; t.at(x, s, 8.3f) }
            repeat(60) { s += 60; t.at(x, s, 0f) }
        }
        assertTrue("${t.google}", t.google in 8..60)
    }

    @Test fun `motorway driving never asks more than every two minutes`() {
        val t = Trip()
        for (s in 0L..4 * 3600 step 5) t.at(s * 33.0, s, 33f)
        assertTrue("${t.google}", t.google <= 121)
    }

    @Test fun `pacing across a border reuses recent names`() {
        val t = Trip(); var s = 0L
        repeat(3) { for (x in (0..400 step 10) + (400 downTo 0 step 10)) { s += 4; t.at(x.toDouble(), s, 2.5f) } }
        assertTrue("${t.google}", t.google <= 3)
    }

    @Test fun `caps hold and roll over`() {
        val t = Trip(); var s = 0L
        repeat(400) { s += 600; t.at(s * 1.0, s, 1f) }
        assertEquals(LookupPolicy.DAY_CAP, t.google)
        assertEquals(100, t.phone)
        s += 600; t.at(s * 1.0, s, 1f, day = 2)
        assertEquals(LookupPolicy.DAY_CAP + 1, t.google)
        val full = LookupState(day = 9, dayCount = 0, month = 1, monthCount = LookupPolicy.MONTH_CAP)
        assertEquals(Decision.AskPhone, LookupPolicy.decide(full, Fix(0.0, 0.0, 0), 9, 1, forced = true))
        assertEquals(Decision.AskGoogle, LookupPolicy.decide(full, Fix(0.0, 0.0, 0), 10, 2))
    }
}
