package io.kyrenaios.shixian

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigTest {
    private val full = Config(
        listOf(Category(0, "小敘", "敘"), Category(40, "𠀀𠀁", "𠀂")), // the second is beyond the BMP
        mapOf("com.a/.Main" to 40, "com.b/com.b.Main" to ASIDE),
        PHRASES.associate { it.key to it.text } + ("fog" to "𠀀𠀁𠀂𠀃𠀄𠀅"),
        List(10) { if (it == 0) "" to "" else "經緯" to "com.a/.Main" },
    )

    private fun file(vararg parts: Pair<String, Any>) = JSONObject(mapOf("format" to "shixian", "version" to 1) + parts).toString()
    private fun json(s: String): Any = if (s.startsWith("[")) JSONArray(s) else JSONObject(s)
    private fun refused(text: String, why: String) {
        val said = assertThrows(BadConfig::class.java) { Config.parse(text) }.message
        assertTrue(said, why in said)
    }

    @Test fun roundTrip() {
        assertEquals(full, Config.parse(full.toJson()))
        assertEquals("with a byte order mark", full, Config.parse("\uFEFF" + full.toJson()))
        assertTrue("slashes stay readable", "\"com.a/.Main\": 40" in full.toJson())
        assertTrue("indented", "\n  \"" in full.toJson())
        val odd = Config(shortcuts = List(10) { "\\/" to "a/\"\\/\\\\" })
        assertEquals("escapes survive", odd, Config.parse(odd.toJson()))
    }

    @Test fun refusesOtherFiles() {
        refused("", "not a JSON")
        refused("hello", "not a JSON")
        refused("[1]", "not a JSON")
        refused("{\"a\":".repeat(100_000), "not a JSON")
        refused("{}", "not exported from")
        refused("""{"format": "other", "version": 1}""", "not exported from")
        refused("""{"format": "shixian"}""", "which version")
        refused("""{"format": "shixian", "version": 2}""", "newer")
        refused("""{"format": "shixian", "version": 99999999999}""", "newer")
        refused("""{"format": "shixian", "version": 0}""", "unknown version")
        refused(file(), "nothing to import")
    }

    @Test fun refusesBadCategories() {
        fun bad(s: String, why: String) = refused(file("categories" to json(s)), why)
        bad("{}", "“categories”")
        bad("[]", "at least one")
        bad("[7]", "Category 1")
        bad("""[{"id": -1, "name": "甲", "seal": "甲"}]""", "id")
        bad("""[{"id": "1", "name": "甲", "seal": "甲"}]""", "id")
        bad("""[{"id": 1, "name": "甲", "seal": "甲"}, {"id": 1, "name": "乙", "seal": "乙"}]""", "Two categories")
        for (name in listOf("", "　", "甲乙丙")) bad("""[{"id": 1, "name": "$name", "seal": "甲"}]""", "name of category 1")
        bad("""[{"id": 1, "seal": "甲"}]""", "name of category 1")
        for (seal in listOf("", " ", "甲乙")) bad("""[{"id": 1, "name": "甲", "seal": "$seal"}]""", "seal of category 1")
    }

    @Test fun refusesBadWeather() {
        refused(file("weather" to json("""{"fog": ""}""")), "“fog”")
        refused(file("weather" to json("""{"fog": "一二三四五六七"}""")), "“fog”")
        refused(file("weather" to json("""{"rain": 123456}""")), "“rain”")
        refused(file("weather" to json("[]")), "“weather”")
    }

    @Test fun refusesBadShortcuts() {
        fun ten(last: String) = file("shortcuts" to json("[" + """{"label": "", "app": ""},""".repeat(9) + last + "]"))
        refused(file("shortcuts" to json("[]")), "exactly 10")
        refused(ten("3"), "Shortcut 10")
        refused(ten("""{"label": "甲乙丙", "app": ""}"""), "label of shortcut 10")
        refused(ten("""{"app": ""}"""), "label of shortcut 10")
        for (app in listOf("com.a", "com.a/", "/.Main")) refused(ten("""{"label": "甲", "app": "$app"}"""), "app of shortcut 10")
        refused(ten("""{"label": "甲"}"""), "app of shortcut 10")
    }

    @Test fun skipsWhatItDoesNotKnow() {
        val apps = json("""{"a/.A": 1, "b/.B": 2, "c/.C": "-", "d/.D": "x", "e/.E": -1, "nonsense": 1}""")
        val one = json("""[{"id": 1, "name": "甲", "seal": "甲"}]""")
        assertEquals(mapOf("a/.A" to 1, "c/.C" to ASIDE), Config.parse(file("categories" to one, "apps" to apps)).apps)
        assertEquals("without categories, the present ones count", mapOf("b/.B" to 2, "c/.C" to ASIDE),
            Config.parse(file("apps" to apps), listOf(Category(2, "乙", "乙"))).apps)
        assertEquals(mapOf("fog" to "霧氣霿亂鴻濛"), Config.parse(file("weather" to json("""{"frogs": "蛙", "fog": "霧氣霿亂鴻濛"}"""))).phrases)
    }

    @Test fun absentPartsStayNull() {
        assertEquals(Config(apps = emptyMap()), Config.parse(file("apps" to json("{}"))))
        for (one in listOf(Config(categories = full.categories), Config(phrases = full.phrases), Config(shortcuts = full.shortcuts)))
            assertEquals(one, Config.parse(one.toJson()))
    }

    /** Only these fields are ever written, so no key, position or place name can be. */
    @Test fun nothingPrivate() {
        val o = JSONObject(full.toJson())
        assertEquals(setOf("format", "version", "categories", "apps", "weather", "shortcuts"), o.keySet())
        assertEquals(PHRASES.map { it.key }.toSet(), o.getJSONObject("weather").keySet())
        for (c in o.getJSONArray("categories")) assertEquals(setOf("id", "name", "seal"), (c as JSONObject).keySet())
        for (s in o.getJSONArray("shortcuts")) assertEquals(setOf("label", "app"), (s as JSONObject).keySet())
        val sneaky = Config.parse(file("apiKey" to "AIza", "place" to "錢唐府", "position" to json("""{"lat": 1}"""), "apps" to json("{}"))).toJson()
        for (word in listOf("apiKey", "AIza", "place", "錢唐府", "position", "lat")) assertFalse(word, word in sneaky)
    }

    @Test fun summary() {
        assertEquals("2 categories, 2 apps, 23 weather phrases and 10 shortcuts", full.summary())
        assertEquals("1 app", Config(apps = mapOf("a/.A" to 1)).summary())
    }

    @Test fun refusesSpacesAndHugeIds() {
        fun refused(part: String) = try { Config.parse("""{"format":"shixian","version":1,$part}"""); false } catch (_: BadConfig) { true }
        assert(refused(""""weather":{"rain":"      "}"""))
        assert(refused(""""categories":[{"id":2147483647,"name":"甲","seal":"甲"}]"""))
    }

    @Test fun takesShorterPhrases() {
        fun read(fog: String) = Config.parse("""{"format":"shixian","version":1,"weather":{"fog":"$fog"}}""").phrases!!["fog"]
        assertEquals("霧", read("霧"))
        assertEquals("twelve code units, but six characters", "𠀀𠀁𠀂𠀀𠀁𠀂", read("𠀀𠀁𠀂𠀀𠀁𠀂"))
        refused("""{"format":"shixian","version":1,"weather":{"fog":""}}""", "“fog”")
    }
}
