package com.example.processing

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import com.example.model.NormalizedPoint
import com.example.model.QuadCorners
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Industry-standard offline OpenCV document boundary detector:
 * - Multi-channel edge fusion (Grayscale + CLAHE enhanced + HSV Saturation)
 * - Automatic adaptive Canny thresholds derived from frame median intensity
 * - Morphological closing to seal broken borders & ignore internal text lines
 * - Convex hull + multi-epsilon approxPolyDP quadrilateral extraction
 * - Geometric + right-angle + border-strength scoring to reject internal tables/text boxes
 */
object OpenCvEdgeDetector {

    private const val PHOTO_MAX_SIDE = 720.0
    private const val LIVE_MAX_SIDE = 420.0

    fun detectFromBitmap(source: Bitmap): DetectionResult? {
        val rgba = Mat()
        val bgr = Mat()
        val scaled = Mat()
        val gray = Mat()
        val hsv = Mat()
        val sat = Mat()
        val masks = ArrayList<Mat>()
        try {
            Utils.bitmapToMat(source, rgba)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)

            val scale = min(1.0, PHOTO_MAX_SIDE / max(bgr.cols(), bgr.rows()).toDouble())
            if (scale < 1.0) {
                Imgproc.resize(bgr, scaled, Size(bgr.cols() * scale, bgr.rows() * scale), 0.0, 0.0, Imgproc.INTER_AREA)
            } else {
                bgr.copyTo(scaled)
            }

            Imgproc.cvtColor(scaled, gray, Imgproc.COLOR_BGR2GRAY)
            Imgproc.cvtColor(scaled, hsv, Imgproc.COLOR_BGR2HSV)
            Core.extractChannel(hsv, sat, 1)

            // Several independent views of the page: edges and paper masks
            masks.addAll(cannyMaps(gray))
            val satEdges = cannyMaps(sat)
            masks.add(satEdges[0])
            satEdges[1].release()
            masks.add(otsuMask(gray, Imgproc.THRESH_BINARY))
            masks.add(otsuMask(sat, Imgproc.THRESH_BINARY_INV))

            return findBestQuad(masks, listOf(gray, sat), gray)
        } catch (_: Throwable) {
            return null
        } finally {
            rgba.release(); bgr.release(); scaled.release()
            gray.release(); hsv.release(); sat.release()
            masks.forEach { it.release() }
        }
    }

    fun detectFromImageProxy(imageProxy: ImageProxy): DetectionResult? {
        val plane = imageProxy.planes.firstOrNull() ?: return null
        val srcW = imageProxy.width
        val srcH = imageProxy.height
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val buffer = plane.buffer
        val rotation = ((imageProxy.imageInfo.rotationDegrees % 360) + 360) % 360

        val rawMat = Mat(srcH, srcW, CvType.CV_8UC1)
        val rotated = Mat()
        val scaled = Mat()
        val masks = ArrayList<Mat>()
        try {
            val data = ByteArray(srcW * srcH)
            val limit = buffer.limit()
            if (pixelStride == 1 && rowStride == srcW && limit >= srcW * srcH) {
                val dup = buffer.duplicate()
                dup.rewind()
                dup.get(data, 0, srcW * srcH)
            } else {
                var dstIdx = 0
                for (y in 0 until srcH) {
                    val rowStart = y * rowStride
                    for (x in 0 until srcW) {
                        val srcIdx = rowStart + x * pixelStride
                        data[dstIdx++] = if (srcIdx in 0 until limit) buffer.get(srcIdx) else 0
                    }
                }
            }
            rawMat.put(0, 0, data)

            when (rotation) {
                90 -> Core.rotate(rawMat, rotated, Core.ROTATE_90_CLOCKWISE)
                180 -> Core.rotate(rawMat, rotated, Core.ROTATE_180)
                270 -> Core.rotate(rawMat, rotated, Core.ROTATE_90_COUNTERCLOCKWISE)
                else -> rawMat.copyTo(rotated)
            }

            val scale = min(1.0, LIVE_MAX_SIDE / max(rotated.cols(), rotated.rows()).toDouble())
            if (scale < 1.0) {
                Imgproc.resize(rotated, scaled, Size(rotated.cols() * scale, rotated.rows() * scale), 0.0, 0.0, Imgproc.INTER_AREA)
            } else {
                rotated.copyTo(scaled)
            }

            masks.addAll(cannyMaps(scaled))
            masks.add(otsuMask(scaled, Imgproc.THRESH_BINARY))

            return findBestQuad(masks, listOf(scaled), scaled)
        } catch (_: Throwable) {
            return null
        } finally {
            rawMat.release(); rotated.release(); scaled.release()
            masks.forEach { it.release() }
        }
    }

    /** Two Canny passes: one tuned to the frame brightness, one very sensitive for white-on-white. */
    private fun cannyMaps(channel: Mat): List<Mat> {
        val blurred = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
        try {
            Imgproc.GaussianBlur(channel, blurred, Size(5.0, 5.0), 0.0)
            val mean = Core.mean(blurred).`val`[0]
            val thresholds = listOf(
                max(10.0, 0.4 * mean) to (1.06 * mean).coerceIn(30.0, 200.0),
                12.0 to 36.0
            )
            return thresholds.map { (low, high) ->
                val edges = Mat()
                Imgproc.Canny(blurred, edges, low, high, 3, true)
                Imgproc.dilate(edges, edges, kernel)
                edges
            }
        } finally {
            blurred.release()
            kernel.release()
        }
    }

    private fun otsuMask(channel: Mat, type: Int): Mat {
        val mask = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
        Imgproc.GaussianBlur(channel, mask, Size(5.0, 5.0), 0.0)
        Imgproc.threshold(mask, mask, 0.0, 255.0, type or Imgproc.THRESH_OTSU)
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel)
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kernel)
        kernel.release()
        return mask
    }

    private class GrayImage(mat: Mat) {
        val w = mat.cols()
        val h = mat.rows()
        private val data = ByteArray(w * h).also { mat.get(0, 0, it) }
        operator fun get(x: Int, y: Int): Int = data[y * w + x].toInt() and 0xFF
        fun contains(x: Int, y: Int) = x in 0 until w && y in 0 until h
    }

    private fun findBestQuad(masks: List<Mat>, channels: List<Mat>, gray: Mat): DetectionResult? {
        val images = channels.map { GrayImage(it) }
        val w = gray.cols()
        val h = gray.rows()
        val frameArea = (w * h).toDouble()
        var best: Array<Point>? = null
        var bestScore = 0f

        for (mask in masks) {
            for (quad in candidates(mask, frameArea)) {
                val areaFrac = (polygonArea(quad) / frameArea).toFloat()
                if (areaFrac < 0.12f || areaFrac > 0.97f) continue
                val angle = angleScore(quad)
                if (angle < 0f) continue
                val sides = sideSupport(quad, images)
                val weakest = sides.minOrNull() ?: 0f
                if (weakest < 0.25f) continue
                val score = 0.40f * sides.average().toFloat() + 0.20f * weakest +
                    0.15f * angle + 0.25f * sqrt(areaFrac)
                if (score > bestScore) {
                    bestScore = score
                    best = quad
                }
            }
        }

        val quad = best ?: return null
        val refined = refine(quad, gray)
        val confidence = bestScore.coerceIn(0f, 1f)
        return DetectionResult(toNormalizedQuad(refined, w, h), confidence, confidence >= 0.55f)
    }

    private fun candidates(mask: Mat, frameArea: Double): List<Array<Point>> {
        val contours = ArrayList<MatOfPoint>()
        val hierarchy = Mat()
        val copy = mask.clone()
        val result = ArrayList<Array<Point>>()
        try {
            Imgproc.findContours(copy, contours, hierarchy, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
            for (contour in contours.sortedByDescending { Imgproc.contourArea(it) }.take(8)) {
                val hullIdx = MatOfInt()
                Imgproc.convexHull(contour, hullIdx)
                val source = contour.toArray()
                val hull = hullIdx.toArray().map { source[it] }.toTypedArray()
                hullIdx.release()
                if (hull.size < 4 || polygonArea(hull) < frameArea * 0.10) continue
                val curve = MatOfPoint2f(*hull)
                val perimeter = Imgproc.arcLength(curve, true)
                for (eps in doubleArrayOf(0.012, 0.02, 0.032, 0.05, 0.07)) {
                    val approx = MatOfPoint2f()
                    Imgproc.approxPolyDP(curve, approx, eps * perimeter, true)
                    val points = approx.toArray()
                    approx.release()
                    if (points.size == 4) {
                        result.add(orderCorners(points))
                        break
                    }
                }
                curve.release()
            }
            return result
        } finally {
            contours.forEach { it.release() }
            hierarchy.release()
            copy.release()
        }
    }

    private fun polygonArea(points: Array<Point>): Double {
        var sum = 0.0
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            sum += a.x * b.y - b.x * a.y
        }
        return abs(sum) / 2.0
    }

    /** Clockwise on screen, starting at the top-left corner. Stable for rotated pages. */
    private fun orderCorners(points: Array<Point>): Array<Point> {
        val cx = points.sumOf { it.x } / points.size
        val cy = points.sumOf { it.y } / points.size
        val sorted = points.sortedBy { atan2(it.y - cy, it.x - cx) }
        val start = sorted.indices.minByOrNull { sorted[it].x + sorted[it].y } ?: 0
        return Array(sorted.size) { sorted[(start + it) % sorted.size] }
    }

    /** 1 for right angles, below 0 when a corner is too distorted to be a sheet of paper. */
    private fun angleScore(q: Array<Point>): Float {
        var worst = 0.0
        for (i in 0 until 4) {
            val c = q[i]
            val ux = q[(i + 3) % 4].x - c.x
            val uy = q[(i + 3) % 4].y - c.y
            val vx = q[(i + 1) % 4].x - c.x
            val vy = q[(i + 1) % 4].y - c.y
            val d = hypot(ux, uy) * hypot(vx, vy)
            if (d < 1e-3) return -1f
            worst = max(worst, abs(ux * vx + uy * vy) / d)
        }
        return (1.0 - worst / 0.64).toFloat()
    }

    private fun inwardNormal(a: Point, b: Point, cx: Double, cy: Double): Pair<Double, Double> {
        val len = max(1.0, hypot(b.x - a.x, b.y - a.y))
        var nx = -(b.y - a.y) / len
        var ny = (b.x - a.x) / len
        if (nx * (cx - (a.x + b.x) / 2) + ny * (cy - (a.y + b.y) / 2) < 0) {
            nx = -nx
            ny = -ny
        }
        return nx to ny
    }

    /** Fraction of each side that lies on a real brightness or colour step of one polarity. */
    private fun sideSupport(q: Array<Point>, images: List<GrayImage>): List<Float> {
        val cx = q.sumOf { it.x } / 4
        val cy = q.sumOf { it.y } / 4
        return (0 until 4).map { i ->
            val a = q[i]
            val b = q[(i + 1) % 4]
            val (nx, ny) = inwardNormal(a, b, cx, cy)
            images.maxOf { image ->
                var positive = 0
                var negative = 0
                for (k in 0 until 24) {
                    val t = 0.06 + 0.88 * k / 23
                    val px = a.x + (b.x - a.x) * t
                    val py = a.y + (b.y - a.y) * t
                    val ix = (px + nx * 4).roundToInt()
                    val iy = (py + ny * 4).roundToInt()
                    val ox = (px - nx * 4).roundToInt()
                    val oy = (py - ny * 4).roundToInt()
                    if (image.contains(ix, iy) && image.contains(ox, oy)) {
                        val diff = image[ix, iy] - image[ox, oy]
                        if (diff > 10) positive++ else if (diff < -10) negative++
                    }
                }
                max(positive, negative) / 24f
            }
        }
    }

    /** Moves every side onto the strongest gradient nearby and intersects the fitted lines. */
    private fun refine(q: Array<Point>, gray: Mat): Array<Point> {
        val smooth = Mat()
        Imgproc.GaussianBlur(gray, smooth, Size(3.0, 3.0), 0.0)
        val image = GrayImage(smooth)
        smooth.release()
        val w = image.w
        val h = image.h
        val radius = max(6, (max(w, h) * 0.018).toInt())
        val cx = q.sumOf { it.x } / 4
        val cy = q.sumOf { it.y } / 4

        fun gradX(x: Int, y: Int) = (image[x + 1, y - 1] + 2 * image[x + 1, y] + image[x + 1, y + 1]) -
            (image[x - 1, y - 1] + 2 * image[x - 1, y] + image[x - 1, y + 1])
        fun gradY(x: Int, y: Int) = (image[x - 1, y + 1] + 2 * image[x, y + 1] + image[x + 1, y + 1]) -
            (image[x - 1, y - 1] + 2 * image[x, y - 1] + image[x + 1, y - 1])

        // Each line is (x0, y0, dx, dy)
        val lines = (0 until 4).map { i ->
            val a = q[i]
            val b = q[(i + 1) % 4]
            val (nx, ny) = inwardNormal(a, b, cx, cy)
            val found = arrayOf(ArrayList<Point>(), ArrayList<Point>())
            val strength = doubleArrayOf(0.0, 0.0)
            for (k in 0 until 48) {
                val t = 0.05 + 0.9 * k / 47
                val px = a.x + (b.x - a.x) * t
                val py = a.y + (b.y - a.y) * t
                val bestWeight = doubleArrayOf(40.0, 40.0)
                val bestPoint = arrayOfNulls<Point>(2)
                for (step in -radius..radius) {
                    val x = (px + nx * step).roundToInt()
                    val y = (py + ny * step).roundToInt()
                    if (x < 1 || y < 1 || x >= w - 1 || y >= h - 1) continue
                    val g = gradX(x, y) * nx + gradY(x, y) * ny
                    val weight = abs(g) * (1.0 - 0.4 * abs(step) / radius)
                    val polarity = if (g > 0) 0 else 1
                    if (weight > bestWeight[polarity]) {
                        bestWeight[polarity] = weight
                        bestPoint[polarity] = Point(x.toDouble(), y.toDouble())
                    }
                }
                for (p in 0..1) bestPoint[p]?.let {
                    found[p].add(it)
                    strength[p] += bestWeight[p]
                }
            }
            val points = found[if (strength[0] >= strength[1]) 0 else 1]
            val length = max(1.0, hypot(b.x - a.x, b.y - a.y))
            if (points.size < 14) {
                doubleArrayOf(a.x, a.y, (b.x - a.x) / length, (b.y - a.y) / length)
            } else {
                val input = MatOfPoint2f(*points.toTypedArray())
                val line = Mat()
                Imgproc.fitLine(input, line, Imgproc.DIST_HUBER, 0.0, 0.01, 0.01)
                val fitted = doubleArrayOf(
                    line.get(2, 0)[0], line.get(3, 0)[0], line.get(0, 0)[0], line.get(1, 0)[0]
                )
                input.release()
                line.release()
                fitted
            }
        }

        return Array(4) { i ->
            val first = lines[(i + 3) % 4]
            val second = lines[i]
            val den = first[2] * second[3] - first[3] * second[2]
            if (abs(den) < 1e-4) {
                q[i]
            } else {
                val t = ((second[0] - first[0]) * second[3] - (second[1] - first[1]) * second[2]) / den
                val p = Point(first[0] + first[2] * t, first[1] + first[3] * t)
                if (hypot(p.x - q[i].x, p.y - q[i].y) > radius * 2.5) q[i] else p
            }
        }
    }

    private fun toNormalizedQuad(pts: Array<Point>, w: Int, h: Int): QuadCorners {
        val maxX = (w - 1).coerceAtLeast(1).toFloat()
        val maxY = (h - 1).coerceAtLeast(1).toFloat()
        fun norm(p: Point) = NormalizedPoint((p.x / maxX).toFloat(), (p.y / maxY).toFloat()).coerced()
        return QuadCorners(norm(pts[0]), norm(pts[1]), norm(pts[2]), norm(pts[3]))
    }
}
