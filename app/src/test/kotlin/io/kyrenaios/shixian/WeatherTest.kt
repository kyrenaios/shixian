package io.kyrenaios.shixian

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherTest {
    @Test fun `every weather has a phrase of six characters`() {
        for (code in 0..99) for (cloud in listOf(0.0, 20.0, 50.0, 80.0, 100.0)) for (wind in listOf(0.0, 50.0, 90.0))
            assertTrue(PHRASES.any { it.key == OpenMeteo.condition(code, cloud, wind, wind) })
        assertEquals(PHRASES.size, PHRASES.map { it.key }.toSet().size)
        for (p in PHRASES) assertEquals(p.key, LONGEST_PHRASE, p.text.codePointCount(0, p.text.length))
    }

    @Test fun `parses a response`() {
        val w = OpenMeteo.parse("""{"current":{"temperature_2m":4.6,"weather_code":3,"cloud_cover":75,"wind_speed_10m":9.1,"wind_gusts_10m":20}}""")
        assertEquals(Weather(5, "mostly"), w)
    }

    @Test fun `only coarse coordinates are sent`() {
        val url = OpenMeteo.url(48.858370, 2.294481)
        assertTrue(url, url.contains("latitude=48.9&longitude=2.3&"))
    }
}
