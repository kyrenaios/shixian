package io.kyrenaios.shixian

import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

data class Weather(val temperature: Int, val phrase: String)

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
            phrase(
                c.getInt("weather_code"),
                c.optDouble("cloud_cover", 50.0),
                c.optDouble("wind_speed_10m", 0.0),
                c.optDouble("wind_gusts_10m", 0.0),
            ),
        )
    }

    /** WMO weather code to the six-character phrases of the original widget. */
    fun phrase(code: Int, cloud: Double, wind: Double, gusts: Double): String = when (code) {
        in 0..3 -> when {
            gusts >= 75 -> "狂風怒號震野"
            wind >= 39 -> "長風萬里蕭瑟"
            cloud < 10 -> "杲乎而無雲焉"
            cloud < 30 -> "天朗氣清惠風"
            cloud < 60 -> "雲隙時漏曦光"
            cloud < 88 -> "漏曦倏忽明滅"
            else -> "濃雲凝於蒼穹"
        }
        45, 48 -> "霧氣霿亂鴻濛"
        51, 53, 55 -> "霂霏霏兮浥塵"
        56, 57 -> "凍雨凝凌結冰"
        61, 80 -> "疏雨斷續飄灑"
        63, 81 -> "滂雨注若懸河"
        65, 82 -> "霆雷震兮霪虐"
        66, 67 -> "寒雨連空凍結"
        71 -> "飛霰點點輕揚" // 霙 in the original; the seal font has no such glyph
        73 -> "瓊芳漫天飛舞"
        75, 86 -> "大雪紛飛盈尺"
        77 -> "玉塵隨風輕舞"
        85 -> "驟雪急灑寒空"
        95 -> "電光石閃驚魂"
        96 -> "雨雹交加雜沓"
        99 -> "雷霆震崩蒼穹"
        else -> "氣數茫昧難知"
    }
}
