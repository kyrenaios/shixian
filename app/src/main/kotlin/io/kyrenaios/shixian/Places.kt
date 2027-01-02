package io.kyrenaios.shixian

import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.Charset

/** The five fields the historical names are looked up by. */
data class RawPlace(val code: String, val country: String, val region: String, val locality: String, val city: String) {
    /** Geocoders asked for traditional names still give some simplified ones, mostly in China: 西湖区. */
    fun traditional(convert: (String) -> String): RawPlace {
        fun f(s: String) = Places.traditional(s, convert)
        return RawPlace(code, f(country), f(region), f(locality), f(city))
    }
}

/** Historical place names. A port of geo_logic.py; the tables live in assets/atlas.json. */
class Places(atlasJson: String) {
    private val root = JSONObject(atlasJson)
    private val atlas = root.getJSONObject("atlas")
    private val china = root.getJSONObject("cn")

    private data class Named(val country: String, val region: String, val city: String)

    fun name(p: RawPlace): String {
        val city = if (noLatin(p.city)) p.city else p.locality
        val n = when (p.code) {
            "CN" -> china(p.region, p.locality, city)
            "US" -> america(p.region, p.locality, city)
            "JP" -> japan(p.region, city)
            else -> elsewhere(p.copy(city = city))
        }
        return (n.country + n.region + n.city).replace("-", "").replace("淀", "澱").replace("台", "臺")
    }

    private fun america(region: String, locality: String, city0: String): Named {
        val us = atlas.getJSONObject("US")
        val cities = us.getJSONObject("cities")
        var city = city0
        var name = us.getJSONObject("regions").str(region) ?: region
        val boroughs = us.getJSONArray("nyc_boroughs")
        if ((0 until boroughs.length()).any { boroughs.getString(it) == city }) name = "新涵塘"
        if (locality != "紐約") city = locality else cities.str(city)?.let { city = it }
        city = cities.str(locality) ?: cities.str(city) ?: city
        us.getJSONObject("special_regions").optJSONObject(region)?.let {
            name = it.str("region") ?: name
            city = it.str("city") ?: city
        }
        if (!noLatin(city)) city = ""
        val country = when ((name + city).length) {
            0 -> "彌利堅合衆國"
            in 1..4 -> "彌利堅國"
            5 -> "彌利堅"
            else -> "美國"
        }
        return Named(country, name, city)
    }

    private fun japan(region: String, city0: String): Named {
        var country = "日本"
        var city = if (city0 == region) "" else city0
        var name = region.removeSuffix("縣")
        city = city.removeSuffix("市")
        when (val v = atlas.getJSONObject("JP").getJSONObject("renames").opt(name)) {
            is JSONObject -> {
                country = v.str("country") ?: country
                name = v.str("region") ?: ""
            }
            is String -> name = v
        }
        if (name == "奈良" && city == "奈良") city = "平城京"
        return Named(country, name, city)
    }

    /** The Chinese province a city of the tables lies in. The phone's geocoder sometimes leaves the province out. */
    fun province(city: String): String? = china.keys().asSequence().firstOrNull { china.getJSONObject(it).optJSONObject("cities")?.has(city) == true }

    private fun china(region: String, locality: String, city0: String): Named {
        var country = "中華"
        var name = ""
        var city = city0
        china.optJSONObject(region)?.let { data ->
            country = data.str("country") ?: country
            name = locality
            when (val v = data.optJSONObject("cities")?.opt(locality)) {
                is JSONObject -> {
                    country = v.str("country") ?: country
                    name = v.str("region") ?: locality
                    when (val d = v.optJSONObject("districts")?.opt(city)) {
                        is JSONObject -> {
                            name = d.str("region_name") ?: locality
                            city = d.str("city") ?: city
                        }
                        is String -> name = d
                    }
                }
                is String -> name = v
            }
            data.str("region")?.let { name = it }
        }
        if (name == "") name = locality
        if (name.endsWith("市")) name = name.dropLast(1) + "府"
        return Named(country, name, city)
    }

    private fun elsewhere(p: RawPlace): Named {
        var country = p.country
        var name = p.region
        var city = p.city
        val data = atlas.optJSONObject(p.code) ?: return Named(country, name, city)
        country = data.str("country") ?: country
        data.optJSONObject("region_map")?.str(p.region)?.let { country = it }
        data.optJSONObject("regions")?.let { regions ->
            when (val v = regions.opt(p.region)) {
                is JSONObject -> {
                    name = v.str("region") ?: name
                    country = v.str("country") ?: country
                }
                is String -> name = v
                JSONObject.NULL -> name = "" // England: the country name alone
            }
        }
        data.optJSONObject("cities")?.let { cities ->
            when (val v = cities.opt(if (cities.has(p.locality)) p.locality else city)) {
                is JSONObject -> {
                    name = v.str("region") ?: name
                    city = v.str("city") ?: city
                    country = v.str("country") ?: country
                }
                is String -> name = v
            }
        }
        if (city == "" && p.locality != "" && noLatin(p.locality) && (country + name + p.locality).length <= 9) city = p.locality
        return Named(country, name, city)
    }

    private fun JSONObject.str(key: String): String? = opt(key) as? String

    companion object {
        fun noLatin(s: String) = s.none { it in 'A'..'Z' || it in 'a'..'z' }

        /**
         * Converts only characters that Big5 lacks, one by one. The others may be traditional already, and a converter
         * would spoil some of them: 里 and 斗 are right in names, but it makes them 裡 and 鬥.
         */
        fun traditional(s: String, convert: (String) -> String): String {
            val big5 = Charset.forName("Big5").newEncoder()
            return s.characters().joinToString("") { if (Character.isIdeographic(it.codePointAt(0)) && !big5.canEncode(it)) convert(it) else it }
        }

        /** Reads a Geocoding API response the way geo_logic.parse_google_response did. Null when it has no results. */
        fun parseGoogle(json: String): RawPlace? {
            val body = JSONObject(json)
            when (val status = body.optString("status")) {
                "OK" -> Unit
                "ZERO_RESULTS" -> return null
                // error_message can echo request details, so only the status is ever surfaced
                else -> throw GeocodeException(status)
            }
            var code = ""; var country = ""; var region = ""; var locality = ""; var city = ""
            for (r in body.getJSONArray("results").objects()) {
                val c = r.getJSONArray("address_components").optJSONObject(0) ?: continue
                val types = c.getJSONArray("types").strings()
                if ("political" !in types) continue
                when {
                    "country" in types -> { code = c.getString("short_name"); country = c.getString("long_name") }
                    "administrative_area_level_1" in types -> region = c.getString("short_name")
                    "locality" in types -> {
                        locality = c.getString("short_name")
                        if (region == "") region = locality
                    }
                    "sublocality" in types -> city = c.getString("long_name")
                }
            }
            return RawPlace(code, country, region, locality, city)
        }

        private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
        private fun JSONArray.strings() = (0 until length()).map { getString(it) }
    }
}

class GeocodeException(val status: String) : Exception(status)
