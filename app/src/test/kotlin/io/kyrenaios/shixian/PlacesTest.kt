package io.kyrenaios.shixian

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PlacesTest {
    private fun resource(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()
    private val places = Places(resource("atlas.json"))

    @Test fun `names match geo_logic for 6000 places`() {
        val rows = JSONArray(resource("places.json"))
        val wrong = (0 until rows.length()).map { rows.getJSONArray(it) }.mapNotNull { r ->
            val s = (0..5).map { r.getString(it) }
            val got = places.name(RawPlace(s[0], s[1], s[2], s[3], s[4]))
            if (got == s[5]) null else "${s.take(5)} want ${s[5]} got $got"
        }
        assertEquals(6000, rows.length())
        assertEquals(wrong.take(5).joinToString("\n"), 0, wrong.size)
    }

    @Test fun `finds the province of a Chinese city when the geocoder leaves it out`() {
        assertEquals("浙江省", places.province("杭州市"))
        assertNull(places.province("某某市"))
        assertEquals("浙江錢唐府西湖區", places.name(RawPlace("CN", "中國", "浙江省", "杭州市", "西湖區")))
    }

    @Test fun `simplified characters become traditional and nothing else changes`() {
        val table = mapOf("区" to "區", "东" to "東", "里" to "裡", "斗" to "鬥")
        val raw = RawPlace("CN", "中國", "浙江省", "杭州市", "西湖区").traditional { table.getValue(it) }
        assertEquals("浙江錢唐府西湖區", places.name(raw))
        assertEquals("東里斗門 SF", Places.traditional("东里斗門 SF") { table.getValue(it) })
    }

    private fun result(type: String, short: String, long: String) =
        """{"address_components":[{"short_name":"$short","long_name":"$long","types":["$type","political"]}]}"""

    @Test fun `reads a Google response`() {
        val json = """{"status":"OK","results":[
            {"address_components":[{"short_name":"1","long_name":"1","types":["street_number"]}]},
            ${result("sublocality", "曼哈頓", "曼哈頓")},${result("locality", "紐約", "紐約")},
            ${result("administrative_area_level_1", "NY", "紐約州")},${result("country", "US", "美國")}]}"""
        val raw = Places.parseGoogle(json)!!
        assertEquals(RawPlace("US", "美國", "NY", "紐約", "曼哈頓"), raw)
        assertEquals("美國新涵塘曼哈頓", places.name(raw))
    }

    @Test fun `errors never carry the response text`() {
        assertNull(Places.parseGoogle("""{"status":"ZERO_RESULTS","results":[]}"""))
        val e = assertThrows(GeocodeException::class.java) {
            Places.parseGoogle("""{"status":"REQUEST_DENIED","error_message":"key AIzaSECRET is invalid","results":[]}""")
        }
        assertEquals("REQUEST_DENIED", e.message)
    }
}
