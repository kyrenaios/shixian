package io.kyrenaios.shixian

import android.graphics.Bitmap
import android.graphics.Canvas
import java.nio.ByteBuffer
import kotlin.math.exp
import kotlin.math.sqrt

/** Tileable multi-octave noise with unit variance; the grain of both wood and stone. */
object Noise {
    const val SIZE = 512
    const val MASK = SIZE * SIZE - 1
    val field: FloatArray by lazy {
        var seed = 7L
        fun next(): Float { seed = (seed * 1664525 + 1013904223) and 0xFFFFFFFFL; return seed / 4294967296f }
        val out = FloatArray(SIZE * SIZE)
        for ((period, weight) in listOf(128 to .5f, 32 to .6f, 8 to .9f, 4 to .8f, 2 to .45f)) {
            val n = SIZE / period
            val grid = FloatArray(n * n) { next() }
            for (y in 0 until SIZE) for (x in 0 until SIZE) {
                val x0 = x / period; val y0 = y / period
                val x1 = (x0 + 1) % n; val y1 = (y0 + 1) % n
                val u = smooth(x % period / period.toFloat()); val v = smooth(y % period / period.toFloat())
                out[y * SIZE + x] += weight * ((grid[y0 * n + x0] * (1 - u) + grid[y0 * n + x1] * u) * (1 - v) +
                    (grid[y1 * n + x0] * (1 - u) + grid[y1 * n + x1] * u) * v - .5f)
            }
        }
        val sd = sqrt(out.sumOf { (it * it).toDouble() } / out.size).toFloat()
        for (i in out.indices) out[i] /= sd
        out
    }

    operator fun get(i: Int) = field[i and MASK]
    private fun smooth(t: Float) = t * t * (3 - 2 * t)
}

/** How a mask takes ink: how far noise bites into edges, how soft they are, how uneven the tone is. */
class Press(val bite: Float, val soft: Float, val tone: Float, val blur: Float) {
    companion object {
        val WOOD = Press(.115f, .30f, .10f, 1.25f)
        val STONE = Press(.19f, .30f, .13f, 1.25f)
        val SEAL = Press(.15f, .40f, .07f, 1.15f)
    }
}

object Ink {
    /** Presses shapes into an alpha-only bitmap, to be tinted by the view that shows it. */
    fun mask(w: Int, h: Int, layers: List<Pair<Press, (Canvas) -> Unit>>): Bitmap {
        val out = ByteArray(w * h)
        for ((press, draw) in layers) press(w, h, press, draw) { i, alpha, _ ->
            val old = out[i].toInt() and 255
            out[i] = maxOf(old, alpha).toByte()
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8).also { bmp ->
            if (bmp.rowBytes == w) bmp.copyPixelsFromBuffer(ByteBuffer.wrap(out))
            else {
                val padded = ByteArray(bmp.rowBytes * h)
                for (y in 0 until h) System.arraycopy(out, y * w, padded, y * bmp.rowBytes, w)
                bmp.copyPixelsFromBuffer(ByteBuffer.wrap(padded))
            }
        }
    }

    /** Presses shapes in a given colour, with the tone varying pixel by pixel. */
    fun coloured(w: Int, h: Int, rgb: Int, press: Press, draw: (Canvas) -> Unit): Bitmap {
        val px = IntArray(w * h)
        val r = rgb shr 16 and 255; val g = rgb shr 8 and 255; val b = rgb and 255
        press(w, h, press, draw) { i, alpha, tone ->
            px[i] = (alpha shl 24) or ((r * tone).toInt().coerceIn(0, 255) shl 16) or
                ((g * tone).toInt().coerceIn(0, 255) shl 8) or (b * tone).toInt().coerceIn(0, 255)
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { setPixels(px, 0, w, 0, 0, w, h) }
    }

    private inline fun press(w: Int, h: Int, p: Press, noinline draw: (Canvas) -> Unit, put: (Int, Int, Float) -> Unit) {
        val src = alphaOf(w, h, draw)
        blur(src, w, h, p.blur)
        val noise = Noise.field
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val m = src[i].toInt() and 255
            if (m == 0) continue
            val n = noise[(y and 511) * 512 + (x and 511)]
            val g = noise[((y shr 3) + 97 and 511) * 512 + ((x shr 3) + 31 and 511)]
            val f = noise[(y * 3 and 511) * 512 + (x shr 1 and 511)]
            val t = ((m / 255f - .5f + p.bite * (n * .7f + g * .3f)) / p.soft + .5f).coerceIn(0f, 1f)
            if (t == 0f) continue
            put(i, (255 * t * (.95f + p.tone * g * .35f).coerceIn(0f, 1f)).toInt(), 1 + p.tone * (g + f) * .5f)
        }
    }

    private fun alphaOf(w: Int, h: Int, draw: (Canvas) -> Unit): ByteArray {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        draw(Canvas(bmp))
        val raw = ByteArray(bmp.rowBytes * h)
        bmp.copyPixelsToBuffer(ByteBuffer.wrap(raw))
        if (bmp.rowBytes == w) return raw.also { bmp.recycle() }
        return ByteArray(w * h).also { for (y in 0 until h) System.arraycopy(raw, y * bmp.rowBytes, it, y * w, w); bmp.recycle() }
    }

    private fun blur(a: ByteArray, w: Int, h: Int, sigma: Float) {
        val k = IntArray(4) { (1024 * exp(-it * it / (2 * sigma * sigma))).toInt() }
        val sum = k[0] + 2 * (k[1] + k[2] + k[3])
        fun pass(lines: Int, length: Int, lineStep: Int, step: Int) {
            val buf = IntArray(length + 6)
            for (l in 0 until lines) {
                val o = l * lineStep
                var any = 0
                for (i in 0 until length) { buf[i + 3] = a[o + i * step].toInt() and 255; any = any or buf[i + 3] }
                if (any == 0) continue
                for (i in 0 until length) a[o + i * step] = ((k[0] * buf[i + 3] + k[1] * (buf[i + 2] + buf[i + 4]) +
                    k[2] * (buf[i + 1] + buf[i + 5]) + k[3] * (buf[i] + buf[i + 6])) / sum).toByte()
            }
        }
        pass(h, w, w, 1)
        pass(w, h, 1, w)
    }
}
