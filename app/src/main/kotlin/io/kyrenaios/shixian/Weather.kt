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

val PHRASES = listOf(
    Phrase("gale", "Gusts of 75 km/h or more", "狂風怒號震野"),
    Phrase("windy", "Wind of 39 km/h or more", "長風萬里蕭瑟"),
    Phrase("clear", "Clear", "杲乎而無雲焉"),
    Phrase("fair", "Mainly clear", "天朗氣清惠風"),
    Phrase("partly", "Partly cloudy", "雲隙時漏曦光"),
    Phrase("mostly", "Mostly cloudy", "漏曦倏忽明滅"),
    Phrase("overcast", "Overcast", "濃雲凝於蒼穹"),
    Phrase("fog", "Fog", "霧氣霿亂鴻濛"),
    Phrase("drizzle", "Drizzle", "霂霏霏兮浥塵"),
    Phrase("freezing_drizzle", "Freezing drizzle", "凍雨凝凌結冰"),
    Phrase("rain_light", "Light rain", "疏雨斷續飄灑"),
    Phrase("rain", "Rain", "滂雨注若懸河"),
    Phrase("rain_heavy", "Heavy rain", "霆雷震兮霪虐"),
    Phrase("freezing_rain", "Freezing rain", "寒雨連空凍結"),
    Phrase("snow_light", "Light snow", "飛霰點點輕揚"),
    Phrase("snow", "Snow", "瓊芳漫天飛舞"),
    Phrase("snow_heavy", "Heavy snow", "大雪紛飛盈尺"),
    Phrase("snow_grains", "Snow grains", "玉塵隨風輕舞"),
    Phrase("snow_showers", "Snow showers", "驟雪急灑寒空"),
    Phrase("thunder", "Thunderstorm", "電光石閃驚魂"),
    Phrase("thunder_hail", "Thunderstorm with hail", "雨雹交加雜沓"),
    Phrase("thunder_hail_heavy", "Thunderstorm with heavy hail", "雷霆震崩蒼穹"),
    Phrase("unknown", "Unknown weather", "氣數茫昧難知"),
)
