package io.kyrenaios.shixian

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * The collector's seal 顓臾山人, drawn as one composition on a 1000x1000 face. Spacing follows the Yuan seals
 * 席帽山人 and 墨林山人, 臾 a 飛鴻堂 seal, and the frame Ming examples: rectangular, swelling slightly at the
 * middle of each side, with softly rounded corners and a few clean breaks.
 */
object SealArt {
    private class Stroke(val width: Float, val path: String)

    private val strokes = listOf(
        // 山
        Stroke(22f, "M76 72C70 200 66 330 82 405Q94 458 150 464L352 466Q418 460 428 398C438 300 430 180 433 62"),
        Stroke(22f, "M252 18L254 352"),
        Stroke(22f, "M254 350Q205 396 126 458"),
        Stroke(22f, "M254 350Q306 396 382 460"),
        // 人
        Stroke(22f, "M20 488Q74 500 98 544L385 545Q436 549 436 588Q434 626 382 631L236 640Q184 648 184 688Q187 724 240 728L366 731Q424 740 432 800Q440 890 450 982"),
        Stroke(22f, "M98 544Q132 600 120 740Q106 880 66 982"),
        // 顓
        Stroke(19f, "M500 60L502 134Q505 162 540 163L660 163Q695 162 697 134L699 60"),
        Stroke(19f, "M600 18L600 297"),
        Stroke(19f, "M478 235L720 235"),
        Stroke(19f, "M490 482L496 339Q500 298 550 296L650 296Q700 298 704 339L709 482"),
        Stroke(19f, "M551 499L553 402Q557 368 600 366Q644 368 648 402L650 499"),
        Stroke(19f, "M744 67L982 67"),
        Stroke(19f, "M862 67L862 117"),
        Stroke(19f, "M768 117L768 299Q770 332 805 332L905 332Q940 332 941 299L941 117L768 117"),
        Stroke(19f, "M768 189L941 189"),
        Stroke(19f, "M768 260L941 260"),
        Stroke(19f, "M815 332Q812 385 780 404Q752 423 748 501"),
        Stroke(19f, "M895 332Q898 364 936 375Q966 388 960 415Q950 438 905 442Q848 447 850 472Q854 495 982 501"),
        // 臾
        Stroke(19.5f, "M501 548C494 610 508 662 498 712Q498 744 532 744Q616 740 688 706"),
        Stroke(19.5f, "M502 612Q562 616 606 594Q644 572 648 534"),
        Stroke(19.5f, "M552 676Q618 674 682 648"),
        Stroke(19.5f, "M942 538C949 600 932 660 941 732"),
        Stroke(19.5f, "M941 732Q866 738 774 700"),
        Stroke(19.5f, "M941 606Q880 612 844 590Q816 570 813 534"),
        Stroke(19.5f, "M937 674Q870 664 782 638"),
        Stroke(19.5f, "M731 512C726 620 738 716 729 802"),
        Stroke(19.5f, "M492 982Q484 884 512 840Q534 808 600 804L836 800Q930 802 936 834Q934 862 860 867Q730 870 652 882Q606 896 644 914Q720 926 800 926Q912 930 940 982"),
    )
    private const val FRAME = "M76 18L922 18Q976 20 982 78L982 924Q978 978 924 982L74 982Q22 978 18 922L18 74Q22 22 76 18Z"
    private val gaps = listOf(
        300f..318f, 838f..862f, 905f..915f, 1010f..1040f, 1108f..1122f, 1490f..1508f,
        1905f..1930f, 2420f..2452f, 2486f..2498f, 2835f..2852f, 3560f..3578f,
    )

    fun draw(c: Canvas, x: Float, y: Float, size: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        c.save()
        c.translate(x, y)
        c.scale(size / 1000, size / 1000)
        walk(c, paint, FRAME, 20f, 3, frame = true)
        strokes.forEachIndexed { i, s -> walk(c, paint, s.path, s.width, 10 + i, frame = false) }
        c.restore()
    }

    /** Follows a stroke, letting its weight and line wander like a knife cut. */
    private fun walk(c: Canvas, paint: Paint, path: String, width: Float, key: Int, frame: Boolean) {
        val rough = if (frame) .6f else 1f
        val measure = PathMeasure(parse(path), false)
        val length = measure.length
        val at = FloatArray(2)
        var t = 0f
        while (t <= length) {
            if (!frame || gaps.none { t > it.start && t < it.endInclusive }) {
                measure.getPosTan(t, at, null)
                val k = key * 1543 + (t / 5).toInt()
                val end = min(t, length - t)
                val swell = if (frame) .09f * sin(t / 190 + 1) + .06f * sin(t / 67) else 0f
                val r = width / 2 * (1 + .10f * rough * Noise[k] + swell) * (if (end < 26) .86f + .14f * end / 26 else 1f)
                val px = at[0] + 1.2f * rough * Noise[k + 40000]
                val py = at[1] + 1.2f * rough * Noise[k + 80000]
                c.drawCircle(warpX(px, py), warpY(px, py), r, paint)
            }
            t += 3
        }
    }

    private fun mix(u: Float, v: Float, a: Float, b: Float, c: Float, d: Float) = (a * (1 - u) + b * u) * (1 - v) + (c * (1 - u) + d * u) * v
    private fun bow(t: Float) = sin(t * PI.toFloat())
    private fun warpX(x: Float, y: Float): Float {
        val u = x / 1000; val v = y / 1000
        return x + mix(u, v, 5f, -4f, 0f, 3f) + bow(v) * mix(u, v, -11f, 13f, -11f, 13f)
    }
    private fun warpY(x: Float, y: Float): Float {
        val u = x / 1000; val v = y / 1000
        return y + mix(u, v, 0f, 5f, 2f, -3f) + bow(u) * mix(u, v, -12f, -12f, 10f, 10f)
    }

    /** Reads the absolute M, L, Q, C and Z commands used above. */
    private fun parse(d: String): Path = Path().apply {
        for (m in Regex("([MLQCZ])([^MLQCZ]*)").findAll(d)) {
            val n = m.groupValues[2].trim().split(' ').filter { it.isNotEmpty() }.map { it.toFloat() }
            when (m.groupValues[1]) {
                "M" -> moveTo(n[0], n[1])
                "L" -> lineTo(n[0], n[1])
                "Q" -> quadTo(n[0], n[1], n[2], n[3])
                "C" -> for (i in n.indices step 6) cubicTo(n[i], n[i + 1], n[i + 2], n[i + 3], n[i + 4], n[i + 5])
                "Z" -> close()
            }
        }
    }
}
