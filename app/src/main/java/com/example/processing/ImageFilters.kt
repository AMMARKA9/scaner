package com.example.processing

import com.example.model.EnhanceStrength
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin document filters working in place on ARGB pixel arrays.
 * Rows are split across all CPU cores.
 */
object ImageFilters {

    private val cores = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
    private val pool = Executors.newFixedThreadPool(cores) { task ->
        Thread(task, "snapdoc-filter").apply { isDaemon = true }
    }

    private inline fun parallelRows(height: Int, crossinline block: (Int, Int) -> Unit) {
        val chunk = max(1, (height + cores - 1) / cores)
        val tasks = (0 until height step chunk).map { start ->
            Callable { block(start, min(height, start + chunk)) }
        }
        pool.invokeAll(tasks).forEach { it.get() }
    }

    private fun red(c: Int) = (c shr 16) and 0xFF
    private fun green(c: Int) = (c shr 8) and 0xFF
    private fun blue(c: Int) = c and 0xFF
    private fun luma(c: Int) = (red(c) * 77 + green(c) * 150 + blue(c) * 29) shr 8
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun clamp(v: Float) = if (v <= 0f) 0 else if (v >= 255f) 255 else (v + 0.5f).toInt()

    /** Smooth estimate of the paper colour (R, G, B) on a coarse grid. */
    private class Background(val gw: Int, val gh: Int, val channels: Array<FloatArray>)

    private fun estimateBackground(px: IntArray, w: Int, h: Int): Background {
        val cell = max(12, max(w, h) / 90)
        val gw = max(1, (w + cell - 1) / cell)
        val gh = max(1, (h + cell - 1) / cell)
        val raw = Array(3) { FloatArray(gw * gh) }
        parallelRows(gh) { from, to ->
            val hist = Array(3) { IntArray(256) }
            for (gy in from until to) for (gx in 0 until gw) {
                hist.forEach { it.fill(0) }
                var count = 0
                var y = gy * cell
                while (y < min(h, (gy + 1) * cell)) {
                    var x = gx * cell
                    while (x < min(w, (gx + 1) * cell)) {
                        val c = px[y * w + x]
                        hist[0][red(c)]++; hist[1][green(c)]++; hist[2][blue(c)]++
                        count++
                        x += 2
                    }
                    y += 2
                }
                // 85th percentile: bright enough to skip ink, robust against glare dots
                for (ch in 0 until 3) {
                    var need = max(1, (count * 0.15f).toInt())
                    var v = 255
                    while (v > 0) {
                        need -= hist[ch][v]
                        if (need <= 0) break
                        v--
                    }
                    raw[ch][gy * gw + gx] = v.toFloat()
                }
            }
        }
        fillNonPaperCells(raw, gw, gh)
        // Closing (grow then shrink) covers headings and stamps without shifting shadow gradients
        val smooth = Array(3) { ch -> box(erode(dilate(raw[ch], gw, gh, 2), gw, gh, 2), gw, gh, 1) }
        return Background(gw, gh, smooth)
    }

    /**
     * A cell far darker than the typical paper is a photo or solid block, not a shadow.
     * Its value is replaced from the surrounding paper so the block keeps its real tone.
     */
    private fun fillNonPaperCells(raw: Array<FloatArray>, w: Int, h: Int) {
        val lum = FloatArray(w * h) { raw[0][it] * 0.3f + raw[1][it] * 0.59f + raw[2][it] * 0.11f }
        val sorted = lum.copyOf().also { it.sort() }
        val limit = sorted[(sorted.size * 0.75f).toInt().coerceAtMost(sorted.size - 1)] * 0.42f
        val valid = BooleanArray(w * h) { lum[it] >= limit }
        var pending = valid.count { !it }
        while (pending > 0 && pending < w * h) {
            val before = valid.copyOf()
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                if (before[i]) continue
                var n = 0
                val acc = FloatArray(3)
                for (ny in max(0, y - 1)..min(h - 1, y + 1)) for (nx in max(0, x - 1)..min(w - 1, x + 1)) {
                    val j = ny * w + nx
                    if (before[j]) { n++; for (c in 0 until 3) acc[c] += raw[c][j] }
                }
                if (n > 0) {
                    for (c in 0 until 3) raw[c][i] = acc[c] / n
                    valid[i] = true
                    pending--
                }
            }
        }
    }

    private fun dilate(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val tmp = FloatArray(w * h)
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var m = 0f
            for (n in max(0, x - r)..min(w - 1, x + r)) m = max(m, src[y * w + n])
            tmp[y * w + x] = m
        }
        for (y in 0 until h) for (x in 0 until w) {
            var m = 0f
            for (n in max(0, y - r)..min(h - 1, y + r)) m = max(m, tmp[n * w + x])
            out[y * w + x] = m
        }
        return out
    }

    private fun erode(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val negated = FloatArray(src.size) { 255f - src[it] }
        val grown = dilate(negated, w, h, r)
        return FloatArray(src.size) { 255f - grown[it] }
    }

    private fun box(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val tmp = FloatArray(w * h)
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f
            var n = 0
            for (i in max(0, x - r)..min(w - 1, x + r)) { s += src[y * w + i]; n++ }
            tmp[y * w + x] = s / n
        }
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f
            var n = 0
            for (i in max(0, y - r)..min(h - 1, y + r)) { s += tmp[i * w + x]; n++ }
            out[y * w + x] = s / n
        }
        return out
    }

    /** Divides every pixel by the local paper colour, removing shadows and colour casts. */
    private fun flatten(px: IntArray, w: Int, h: Int, target: Float, blend: Float) {
        val bg = estimateBackground(px, w, h)
        val gw = bg.gw
        val gh = bg.gh
        parallelRows(h) { from, to ->
            val gain = FloatArray(3)
            for (y in from until to) {
                val fy = ((y + 0.5f) * gh / h - 0.5f).coerceIn(0f, gh - 1f)
                val y0 = fy.toInt()
                val y1 = min(gh - 1, y0 + 1)
                val ty = fy - y0
                for (x in 0 until w) {
                    val fx = ((x + 0.5f) * gw / w - 0.5f).coerceIn(0f, gw - 1f)
                    val x0 = fx.toInt()
                    val x1 = min(gw - 1, x0 + 1)
                    val tx = fx - x0
                    for (ch in 0 until 3) {
                        val f = bg.channels[ch]
                        val top = f[y0 * gw + x0] * (1f - tx) + f[y0 * gw + x1] * tx
                        val bottom = f[y1 * gw + x0] * (1f - tx) + f[y1 * gw + x1] * tx
                        val paper = max(48f, top * (1f - ty) + bottom * ty)
                        gain[ch] = 1f - blend + blend * target / paper
                    }
                    val i = y * w + x
                    val c = px[i]
                    px[i] = argb(clamp(red(c) * gain[0]), clamp(green(c) * gain[1]), clamp(blue(c) * gain[2]))
                }
            }
        }
    }

    /** Darkest ink level actually present on the page, so faded prints get a stronger stretch. */
    private fun inkLevel(px: IntArray): Int {
        val hist = IntArray(256)
        val step = max(1, px.size / 200_000)
        var total = 0
        var i = 0
        while (i < px.size) {
            hist[luma(px[i])]++
            total++
            i += step
        }
        var acc = 0
        for (v in 0..255) {
            acc += hist[v]
            if (acc >= total * 0.01f) return v
        }
        return 0
    }

    private fun levels(px: IntArray, w: Int, h: Int, black: Float, white: Float, gamma: Float, saturation: Float) {
        val lut = FloatArray(256) { v ->
            val t = ((v - black) / (white - black)).coerceIn(0f, 1f)
            // S-curve blended by gamma: darkens ink, keeps paper clean
            val s = t * t * (3f - 2f * t)
            (t + (s - t) * gamma) * 255f
        }
        parallelRows(h) { from, to ->
            for (i in from * w until to * w) {
                val c = px[i]
                val l = max(1, luma(c))
                val out = lut[l]
                val k = out / l
                val r = out + (red(c) * k - out) * saturation
                val g = out + (green(c) * k - out) * saturation
                val b = out + (blue(c) * k - out) * saturation
                px[i] = argb(clamp(r), clamp(g), clamp(b))
            }
        }
    }

    /** Edge-gated unsharp mask: sharpens letters and leaves flat paper untouched. */
    private fun sharpen(px: IntArray, w: Int, h: Int, amount: Float, threshold: Float) {
        if (w < 3 || h < 3) return
        val lum = ByteArray(w * h)
        parallelRows(h) { from, to ->
            for (i in from * w until to * w) lum[i] = luma(px[i]).toByte()
        }
        fun at(i: Int) = lum[i].toInt() and 0xFF
        parallelRows(h) { from, to ->
            for (y in max(1, from) until min(h - 1, to)) for (x in 1 until w - 1) {
                val i = y * w + x
                val blur = (at(i - w - 1) + 2 * at(i - w) + at(i - w + 1) +
                    2 * at(i - 1) + 4 * at(i) + 2 * at(i + 1) +
                    at(i + w - 1) + 2 * at(i + w) + at(i + w + 1)) / 16f
                val detail = at(i) - blur
                if (abs(detail) <= threshold) continue
                val boost = (detail * amount).coerceIn(-48f, 48f)
                val c = px[i]
                px[i] = argb(clamp(red(c) + boost), clamp(green(c) + boost), clamp(blue(c) + boost))
            }
        }
    }

    fun naturalEnhance(px: IntArray, w: Int, h: Int, strength: EnhanceStrength) {
        val s = strength.ordinal // 0 light, 1 medium, 2 strong
        flatten(px, w, h, target = 240f, blend = floatArrayOf(0.7f, 0.9f, 1f)[s])
        val black = min(inkLevel(px) * floatArrayOf(0.5f, 0.75f, 0.95f)[s], 110f)
        levels(px, w, h, black, floatArrayOf(252f, 246f, 238f)[s], floatArrayOf(0.25f, 0.45f, 0.65f)[s], 1.1f)
        sharpen(px, w, h, floatArrayOf(0.5f, 0.8f, 1.1f)[s], 3f)
    }

    fun crispWhite(px: IntArray, w: Int, h: Int, strength: EnhanceStrength) {
        val s = strength.ordinal
        flatten(px, w, h, target = 250f, blend = 1f)
        val black = min(inkLevel(px) * floatArrayOf(0.7f, 0.9f, 1f)[s] + 10f, 130f)
        levels(px, w, h, black, floatArrayOf(232f, 222f, 208f)[s], floatArrayOf(0.4f, 0.6f, 0.8f)[s], 1.2f)
        sharpen(px, w, h, floatArrayOf(0.7f, 1.0f, 1.3f)[s], 4f)
    }

    fun grayscale(px: IntArray, w: Int, h: Int) {
        flatten(px, w, h, target = 244f, blend = 0.85f)
        val black = min(inkLevel(px) * 0.7f, 100f)
        levels(px, w, h, black, 246f, 0.4f, 0f)
        sharpen(px, w, h, 0.7f, 3f)
    }

    /** Sauvola adaptive threshold (keeps thin strokes and Arabic dots). */
    fun blackAndWhite(px: IntArray, w: Int, h: Int) {
        flatten(px, w, h, target = 240f, blend = 1f)
        sharpen(px, w, h, 0.6f, 3f)
        val stride = w + 1
        val sum = LongArray(stride * (h + 1))
        val sq = LongArray(stride * (h + 1))
        for (y in 0 until h) {
            var rowSum = 0L
            var rowSq = 0L
            for (x in 0 until w) {
                val v = luma(px[y * w + x]).toLong()
                rowSum += v
                rowSq += v * v
                val i = (y + 1) * stride + x + 1
                sum[i] = sum[i - stride] + rowSum
                sq[i] = sq[i - stride] + rowSq
            }
        }
        val r = max(8, max(w, h) / 90)
        parallelRows(h) { from, to ->
            for (y in from until to) {
                val y0 = max(0, y - r)
                val y1 = min(h, y + r + 1)
                for (x in 0 until w) {
                    val x0 = max(0, x - r)
                    val x1 = min(w, x + r + 1)
                    val n = ((x1 - x0) * (y1 - y0)).toFloat()
                    val a = y0 * stride
                    val b = y1 * stride
                    val mean = (sum[b + x1] - sum[b + x0] - sum[a + x1] + sum[a + x0]) / n
                    val meanSq = (sq[b + x1] - sq[b + x0] - sq[a + x1] + sq[a + x0]) / n
                    val dev = sqrt(max(0f, meanSq - mean * mean))
                    val threshold = mean * (1f + 0.2f * (dev / 128f - 1f))
                    val i = y * w + x
                    val v = luma(px[i])
                    // Solid dark areas have no contrast; keep them black
                    val out = if (v < 100) 0 else clamp((v - threshold) * 12f + 128f)
                    px[i] = argb(out, out, out)
                }
            }
        }
    }
}
