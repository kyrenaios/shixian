package io.kyrenaios.shixian

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class Fix(val lat: Double, val lng: Double, val time: Long, val speed: Float = 0f)

/** What has been looked up so far. Plain data so the rules below can be tested with simulated trips. */
data class LookupState(
    val last: Fix? = null,
    val day: Long = 0,
    val dayCount: Int = 0,
    val month: Int = 0,
    val monthCount: Int = 0,
)

/** Decides when a new position is worth a geocoding request, and who answers it. */
object LookupPolicy {
    const val MIN_GAP = 2 * 60_000L
    const val CACHE_FOR = 15 * 60_000L
    const val CACHE_RADIUS = 200.0
    const val DAY_CAP = 300
    const val MONTH_CAP = 5_000
    const val NEAR = 300.0
    const val FAR = 2_000.0

    sealed interface Decision {
        /** Still in the same place; keep the name on display. */
        data object Keep : Decision
        /** Moved, but too soon after the last request: try again at [at]. */
        data class Wait(val at: Long) : Decision
        data object AskGoogle : Decision
        /** Over budget: use the phone's built-in geocoder. */
        data object AskPhone : Decision
    }

    /** Distance from the last lookup at which the widget should wake: about two minutes of travel. */
    fun radius(speed: Float) = (speed * 120.0).coerceIn(NEAR, FAR)

    fun decide(state: LookupState, fix: Fix, day: Long, month: Int, forced: Boolean = false): Decision {
        val last = state.last
        if (last != null && !forced) {
            // The fence reports crossings with some slack, so accept slightly less than its radius.
            if (metres(last, fix) < NEAR * 0.8) return Decision.Keep
            val next = last.time + MIN_GAP
            if (fix.time in last.time until next) return Decision.Wait(next)
        }
        val today = if (state.day == day) state.dayCount else 0
        val thisMonth = if (state.month == month) state.monthCount else 0
        return if (today >= DAY_CAP || thisMonth >= MONTH_CAP) Decision.AskPhone else Decision.AskGoogle
    }

    fun counted(state: LookupState, day: Long, month: Int) = state.copy(
        day = day, dayCount = 1 + if (state.day == day) state.dayCount else 0,
        month = month, monthCount = 1 + if (state.month == month) state.monthCount else 0,
    )

    fun metres(a: Fix, b: Fix): Double {
        val p1 = Math.toRadians(a.lat); val p2 = Math.toRadians(b.lat)
        val h = sin((p2 - p1) / 2).pow(2) + cos(p1) * cos(p2) * sin(Math.toRadians(b.lng - a.lng) / 2).pow(2)
        return 2 * 6_371_000 * asin(sqrt(h))
    }
}

/** Names found in the last quarter of an hour, so crossing a border twice costs one request. */
class RecentPlaces(private val entries: MutableList<Entry> = mutableListOf()) {
    data class Entry(val fix: Fix, val name: String)

    fun find(fix: Fix): String? = entries
        .filter { fix.time - it.fix.time in 0 until LookupPolicy.CACHE_FOR && LookupPolicy.metres(it.fix, fix) <= LookupPolicy.CACHE_RADIUS }
        .minByOrNull { LookupPolicy.metres(it.fix, fix) }?.name

    fun add(fix: Fix, name: String) {
        entries.removeAll { fix.time - it.fix.time >= LookupPolicy.CACHE_FOR }
        entries += Entry(fix, name)
    }

    fun all(): List<Entry> = entries
}
