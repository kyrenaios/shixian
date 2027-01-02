package io.kyrenaios.shixian

import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

/** [condition] is the key of one of the [PHRASES]. */
data class Weather(val temperature: Int, val condition: String)

object OpenMeteo {
    /** Coordinates are rounded to 0.1 degree (about 10 km); that is all the service needs to know. */
    fun url(lat: Double, lng: Double) = String.format(
        Locale.ROOT,
        "https://api.open-meteo.com/v1/forecast?latitude=%.1f&longitude=%.1f" +
            "&current=temperature_2m,weather_code,cloud_cover,wind_speed_10m,wind_gusts_10m",
        lat, lng,
    )

    fun parse(json: String): Weather {
        val c = JSONObject(json).getJSONObject("current")
        return Weather(
            c.getDouble("temperature_2m").roundToInt(),
            condition(
                c.getInt("weather_code"),
                c.optDouble("cloud_cover", 50.0),
                c.optDouble("wind_speed_10m", 0.0),
                c.optDouble("wind_gusts_10m", 0.0),
            ),
        )
    }

    /** WMO weather code, cloud in per cent and wind in km/h to one of the [PHRASES]. */
    fun condition(code: Int, cloud: Double, wind: Double, gusts: Double): String = when (code) {
        in 0..3 -> when {
            gusts >= 75 -> "gale"
            wind >= 39 -> "windy"
            cloud < 10 -> "clear"
            cloud < 30 -> "fair"
            cloud < 60 -> "partly"
            cloud < 88 -> "mostly"
            else -> "overcast"
        }
        45, 48 -> "fog"
        51, 53, 55 -> "drizzle"
        56, 57 -> "freezing_drizzle"
        61, 80 -> "rain_light"
        63, 81 -> "rain"
        65, 82 -> "rain_heavy"
        66, 67 -> "freezing_rain"
        71 -> "snow_light"
        73 -> "snow"
        75, 86 -> "snow_heavy"
        77 -> "snow_grains"
        85 -> "snow_showers"
        95 -> "thunder"
        96 -> "thunder_hail"
        99 -> "thunder_hail_heavy"
        else -> "unknown"
    }
}

/** What the page says of a kind of weather, and what that kind is called in the settings. */
class Phrase(val key: String, val kind: String, val text: String)

/** Every phrase has this many characters: the column has no room for more, and fewer would leave it ragged. */
const val PHRASE_LENGTH = 6

/** Lines from the classics, or close to them: 莊子, 楚辭, 詩經, 雪賦 and others. None says anything untrue by night or out of season. */
val PHRASES = listOf(
    Phrase("gale", "Gusts of 75 km/h or more", "厲風萬竅怒號"),
    Phrase("windy", "Wind of 39 km/h or more", "有風颯然而至"),
    Phrase("clear", "Clear", "天朗氣清無翳"),
    Phrase("fair", "Mainly clear", "雲無心以出岫"),
    Phrase("partly", "Partly cloudy", "天外雲卷雲舒"),
    Phrase("mostly", "Mostly cloudy", "停雲靄靄蔽空"),
    Phrase("overcast", "Overcast", "雲霏霏而承宇"),
    Phrase("fog", "Fog", "氛霧冥冥四塞"),
    Phrase("drizzle", "Drizzle", "細雨潤物無聲"),
    Phrase("freezing_drizzle", "Freezing drizzle", "細雨凝為薄冰"),
    Phrase("rain_light", "Light rain", "疏雨點滴成聲"),
    Phrase("rain", "Rain", "雲興沛然下雨"),
    Phrase("rain_heavy", "Heavy rain", "雨滂沱兮如注"),
    Phrase("freezing_rain", "Freezing rain", "寒雨著木成冰"),
    Phrase("snow_light", "Light snow", "雪霏微兮飄零"),
    Phrase("snow", "Snow", "同雲雨雪雰雰"),
    Phrase("snow_heavy", "Heavy snow", "密雪紛其無垠"),
    Phrase("snow_grains", "Snow grains", "霰淅瀝而先集"),
    Phrase("snow_showers", "Snow showers", "微雪驟灑旋止"),
    Phrase("thunder", "Thunderstorm", "雷填填兮電激"),
    Phrase("thunder_hail", "Thunderstorm with hail", "雷電作微雹零"),
    Phrase("thunder_hail_heavy", "Thunderstorm with heavy hail", "雷霆震大雨雹"),
    Phrase("unknown", "Unknown weather", "陰晴無徵闕如"),
)
