package com.example.processing

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import com.example.SnapDocApp
import com.example.model.NormalizedPoint
import com.example.model.QuadCorners
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class DetectionResult(
    val corners: QuadCorners,
    val confidence: Float, // 0f..1f ( >= 0.45f means paper strongly locked )
    val isDetected: Boolean
)

/**
 * Pure-Kotlin multi-stage document boundary & perspective quadrilateral detector:
 * 1. Color-aware paper likelihood (brightness + low saturation vs desk/border)
 * 2. Fallback Sobel/luminance gradient segmentation for low-contrast white-on-light desks
 * 3. Fast morphological closing to bridge printed text inside the sheet
 * 4. Central largest connected component extraction (ignores desk clutter)
 * 5. Extreme-point seeding + trimmed least-squares 4-edge line fitting & intersections
 *
 * Also supports direct Y-plane processing from CameraX ImageAnalysis for real-time overlay.
 */
object EdgeDetector {

    private const val WORK_MAX_W = 320

    fun detectFromBitmap(source: Bitmap): DetectionResult {
        if (SnapDocApp.isOpenCvInitialized) {
            val cvRes = OpenCvEdgeDetector.detectFromBitmap(source)
            if (cvRes != null && cvRes.isDetected) {
                return cvRes
            }
        }
        val scale = WORK_MAX_W.toFloat() / source.width.coerceAtLeast(1)
        val w = WORK_MAX_W
        val h = (source.height * scale).roundToInt().coerceIn(140, 480)
        val small = Bitmap.createScaledBitmap(source, w, h, true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small != source) small.recycle()

        val lum = FloatArray(w * h)
        val sat = FloatArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            lum[i] = 0.299f * r + 0.587f * g + 0.114f * b
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            sat[i] = if (mx > 0) (mx - mn).toFloat() / mx * 255f else 0f
        }

        val blurredLum = boxBlur3x3(lum, w, h)
        val blurredSat = boxBlur3x3(sat, w, h)

        // Try color-aware paper likelihood first
        val score = FloatArray(w * h)
        for (i in score.indices) {
            // Bright & low-saturation pixels get high paper score
            score[i] = (blurredLum[i] - blurredSat[i] * 0.65f).coerceIn(0f, 255f)
        }
        val colorResult = segmentAndFitQuad(score, w, h)
        if (colorResult.isDetected && colorResult.confidence >= 0.45f) {
            return colorResult
        }

        // Fallback: pure luminance segmentation
        val lumResult = segmentAndFitQuad(blurredLum, w, h)
        if (lumResult.isDetected && lumResult.confidence >= colorResult.confidence) {
            return lumResult
        }

        // Fallback 2: strong Sobel edge box scan
        return detectBySobelScan(blurredLum, w, h)
    }

    /**
     * Ultra-fast live CameraX frame detector reading only the Y (luminance) plane.
     * Correctly maps sensor rotation (0, 90, 180, 270) to upright normalized coordinates.
     */
    fun detectFromImageProxy(imageProxy: ImageProxy): DetectionResult {
        if (SnapDocApp.isOpenCvInitialized) {
            val cvRes = OpenCvEdgeDetector.detectFromImageProxy(imageProxy)
            if (cvRes != null && cvRes.isDetected) {
                return cvRes
            }
        }
        val plane = imageProxy.planes.firstOrNull()
            ?: return DetectionResult(QuadCorners.DefaultInset, 0f, false)

        val srcW = imageProxy.width
        val srcH = imageProxy.height
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val buffer = plane.buffer
        val rotation = ((imageProxy.imageInfo.rotationDegrees % 360) + 360) % 360

        val uprightW = if (rotation == 90 || rotation == 270) srcH else srcW
        val uprightH = if (rotation == 90 || rotation == 270) srcW else srcH

        val targetW = 128
        val targetH = (uprightH * (targetW.toFloat() / uprightW.coerceAtLeast(1))).roundToInt().coerceIn(72, 220)
        val lum = FloatArray(targetW * targetH)
        val limit = buffer.limit()

        for (y in 0 until targetH) {
            val uy = (y.toFloat() / targetH) * (uprightH - 1)
            for (x in 0 until targetW) {
                val ux = (x.toFloat() / targetW) * (uprightW - 1)
                val sx: Int
                val sy: Int
                when (rotation) {
                    90 -> {
                        sx = uy.roundToInt().coerceIn(0, srcW - 1)
                        sy = (srcH - 1 - ux.roundToInt()).coerceIn(0, srcH - 1)
                    }
                    180 -> {
                        sx = (srcW - 1 - ux.roundToInt()).coerceIn(0, srcW - 1)
                        sy = (srcH - 1 - uy.roundToInt()).coerceIn(0, srcH - 1)
                    }
                    270 -> {
                        sx = (srcW - 1 - uy.roundToInt()).coerceIn(0, srcW - 1)
                        sy = ux.roundToInt().coerceIn(0, srcH - 1)
                    }
                    else -> {
                        sx = ux.roundToInt().coerceIn(0, srcW - 1)
                        sy = uy.roundToInt().coerceIn(0, srcH - 1)
                    }
                }
                val idx = sy * rowStride + sx * pixelStride
                lum[y * targetW + x] = if (idx in 0 until limit) (buffer.get(idx).toInt() and 0xFF).toFloat() else 0f
            }
        }

        val blurred = boxBlur3x3(lum, targetW, targetH)
        val seg = segmentAndFitQuad(blurred, targetW, targetH)
        if (seg.isDetected && seg.confidence >= 0.42f) return seg
        return detectBySobelScan(blurred, targetW, targetH)
    }

    private fun segmentAndFitQuad(field: FloatArray, w: Int, h: Int): DetectionResult {
        // Measure center (paper candidate) vs outer border (background candidate)
        val centerSamples = ArrayList<Float>()
        val x1 = (w * 0.32f).toInt(); val x2 = (w * 0.68f).toInt()
        val y1 = (h * 0.32f).toInt(); val y2 = (h * 0.68f).toInt()
        for (y in y1 until y2 step 2) {
            for (x in x1 until x2 step 2) {
                centerSamples.add(field[y * w + x])
            }
        }
        centerSamples.sort()
        // Use 70th percentile so printed text lines don't drag paper brightness down
        val paperRef = if (centerSamples.isNotEmpty()) centerSamples[(centerSamples.size * 0.70f).toInt().coerceAtMost(centerSamples.lastIndex)] else 200f

        val borderSamples = ArrayList<Float>()
        val rimX = max(2, (w * 0.05f).toInt())
        val rimY = max(2, (h * 0.05f).toInt())
        for (y in 0 until h step 2) {
            for (x in 0 until w step 2) {
                if (x < rimX || x >= w - rimX || y < rimY || y >= h - rimY) {
                    borderSamples.add(field[y * w + x])
                }
            }
        }
        borderSamples.sort()
        val bgRef = if (borderSamples.isNotEmpty()) borderSamples[borderSamples.size / 2] else 90f

        val contrastGap = paperRef - bgRef
        if (contrastGap < 18f) {
            return DetectionResult(QuadCorners.DefaultInset, 0.1f, false)
        }

        // Otsu threshold weighted toward separating paper from background cleanly
        val otsu = computeOtsuThreshold(field)
        val midRef = bgRef + contrastGap * 0.48f
        val threshold = (otsu * 0.45f + midRef * 0.55f).coerceIn(bgRef + 10f, paperRef - 10f)

        val mask = BooleanArray(w * h) { i -> field[i] >= threshold }

        // Morphological closing (dilate then erode) to fill dark text/holes inside the paper
        val closed = morphErode(morphDilate(mask, w, h, 2), w, h, 2)

        // Find largest connected component intersecting the center region
        val bestComponent = findCentralComponent(closed, w, h)
            ?: return DetectionResult(QuadCorners.DefaultInset, 0.15f, false)

        val areaFraction = bestComponent.size.toFloat() / (w * h).toFloat()
        if (areaFraction < 0.12f || areaFraction > 0.94f) {
            return DetectionResult(QuadCorners.DefaultInset, 0.15f, false)
        }

        val initialCorners = fitQuadFromComponent(bestComponent, closed, w, h)
            ?: return DetectionResult(QuadCorners.DefaultInset, 0.2f, false)

        // Snap the 4 fitted edges precisely onto the strongest physical background->paper gradient
        val snapped = refineQuadByGradientSnapping(initialCorners, field, w, h) ?: initialCorners
        val corners = insetQuadSlightly(snapped, 0.004f)

        val quadArea = polygonArea(corners)
        if (quadArea < 0.12f || quadArea > 0.96f || !isValidConvexQuad(corners)) {
            return DetectionResult(QuadCorners.DefaultInset, 0.2f, false)
        }

        // Higher confidence when contrast is clear and component closely fills the fitted quad
        val rectangularity = (areaFraction / quadArea.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
        val contrastScore = ((contrastGap - 18f) / 70f).coerceIn(0f, 1f)
        val confidence = (rectangularity * 0.55f + contrastScore * 0.45f).coerceIn(0f, 1f)

        return DetectionResult(corners, confidence, confidence >= 0.40f)
    }

    /**
     * Walks perpendicularly within +/- searchRadius around each initial quad edge and
     * locks onto the strongest directional transition from darker exterior to bright paper.
     */
    private fun refineQuadByGradientSnapping(
        initial: QuadCorners,
        field: FloatArray,
        w: Int,
        h: Int
    ): QuadCorners? {
        val cx = (initial.topLeft.x + initial.topRight.x + initial.bottomRight.x + initial.bottomLeft.x) * 0.25f * (w - 1)
        val cy = (initial.topLeft.y + initial.topRight.y + initial.bottomRight.y + initial.bottomLeft.y) * 0.25f * (h - 1)
        val searchRadius = max(5, (min(w, h) * 0.032f).roundToInt())

        fun snapEdge(a: NormalizedPoint, b: NormalizedPoint, horizontal: Boolean): LinearFunc? {
            val ax = a.x * (w - 1); val ay = a.y * (h - 1)
            val bx = b.x * (w - 1); val by = b.y * (h - 1)
            val dx = bx - ax; val dy = by - ay
            val len = hypot(dx, dy)
            if (len < 16f) return null

            // Unit normal pointing INWARD toward quad centroid
            var nx = -dy / len
            var ny = dx / len
            val mx = (ax + bx) * 0.5f
            val my = (ay + by) * 0.5f
            if (nx * (cx - mx) + ny * (cy - my) < 0f) {
                nx = -nx; ny = -ny
            }

            val edgeSamples = ArrayList<Pair<Float, Float>>(28)
            for (s in 0 until 28) {
                val t = 0.10f + (s / 27f) * 0.80f
                val sx = ax + dx * t
                val sy = ay + dy * t
                var bestGrad = 8f // require meaningful edge contrast
                var bestX = sx
                var bestY = sy
                var found = false

                for (step in -searchRadius..searchRadius) {
                    val px = (sx + nx * step).roundToInt()
                    val py = (sy + ny * step).roundToInt()
                    val inX = (sx + nx * (step + 2)).roundToInt()
                    val inY = (sy + ny * (step + 2)).roundToInt()
                    val outX = (sx + nx * (step - 2)).roundToInt()
                    val outY = (sy + ny * (step - 2)).roundToInt()
                    if (px !in 0 until w || py !in 0 until h) continue
                    if (inX !in 0 until w || inY !in 0 until h) continue
                    if (outX !in 0 until w || outY !in 0 until h) continue

                    // Positive gradient means inside (paper) is brighter than outside (desk/background)
                    val grad = field[inY * w + inX] - field[outY * w + outX]
                    if (grad > bestGrad) {
                        bestGrad = grad
                        bestX = px.toFloat()
                        bestY = py.toFloat()
                        found = true
                    }
                }
                if (found) edgeSamples.add(bestX to bestY)
            }
            if (edgeSamples.size < 10) return null
            return if (horizontal) fitLineYOfX(edgeSamples) else fitLineXOfY(edgeSamples)
        }

        val topLine = snapEdge(initial.topLeft, initial.topRight, horizontal = true) ?: return null
        val bottomLine = snapEdge(initial.bottomLeft, initial.bottomRight, horizontal = true) ?: return null
        val leftLine = snapEdge(initial.topLeft, initial.bottomLeft, horizontal = false) ?: return null
        val rightLine = snapEdge(initial.topRight, initial.bottomRight, horizontal = false) ?: return null

        val tl = intersectHV(topLine, leftLine, w, h) ?: return null
        val tr = intersectHV(topLine, rightLine, w, h) ?: return null
        val br = intersectHV(bottomLine, rightLine, w, h) ?: return null
        val bl = intersectHV(bottomLine, leftLine, w, h) ?: return null

        val candidate = QuadCorners(tl, tr, br, bl)
        val initArea = polygonArea(initial)
        val newArea = polygonArea(candidate)
        if (!isValidConvexQuad(candidate) || newArea < initArea * 0.78f || newArea > initArea * 1.18f) {
            return null
        }
        return candidate
    }

    /** Pulls each corner slightly inward toward the quad centroid to drop dark 1-2px desk border slivers */
    private fun insetQuadSlightly(quad: QuadCorners, fraction: Float): QuadCorners {
        val cx = (quad.topLeft.x + quad.topRight.x + quad.bottomRight.x + quad.bottomLeft.x) * 0.25f
        val cy = (quad.topLeft.y + quad.topRight.y + quad.bottomRight.y + quad.bottomLeft.y) * 0.25f
        fun pull(p: NormalizedPoint) = NormalizedPoint(
            p.x + (cx - p.x) * fraction,
            p.y + (cy - p.y) * fraction
        ).coerced()
        return QuadCorners(
            topLeft = pull(quad.topLeft),
            topRight = pull(quad.topRight),
            bottomRight = pull(quad.bottomRight),
            bottomLeft = pull(quad.bottomLeft)
        )
    }

    private fun detectBySobelScan(lum: FloatArray, w: Int, h: Int): DetectionResult {
        val edgeThreshold = 20f
        val leftPts = mutableListOf<Pair<Float, Float>>()
        val rightPts = mutableListOf<Pair<Float, Float>>()
        val topPts = mutableListOf<Pair<Float, Float>>()
        val bottomPts = mutableListOf<Pair<Float, Float>>()

        for (i in 0 until 10) {
            val y = ((0.16f + i * 0.07f) * h).toInt().coerceIn(3, h - 4)
            var bestL = -1; var bestLScore = edgeThreshold
            for (x in 3 until (w * 0.42f).toInt()) {
                val gx = abs(lum[y * w + x + 1] - lum[y * w + x - 1])
                val rise = lum[y * w + min(w - 1, x + 5)] - lum[y * w + max(0, x - 4)]
                val s = gx + rise * 0.5f
                if (s > bestLScore) { bestLScore = s; bestL = x }
            }
            if (bestL > 0) leftPts.add(bestL.toFloat() to y.toFloat())

            var bestR = -1; var bestRScore = edgeThreshold
            for (x in w - 4 downTo (w * 0.58f).toInt()) {
                val gx = abs(lum[y * w + x + 1] - lum[y * w + x - 1])
                val rise = lum[y * w + max(0, x - 5)] - lum[y * w + min(w - 1, x + 4)]
                val s = gx + rise * 0.5f
                if (s > bestRScore) { bestRScore = s; bestR = x }
            }
            if (bestR > 0) rightPts.add(bestR.toFloat() to y.toFloat())
        }

        for (i in 0 until 10) {
            val x = ((0.16f + i * 0.07f) * w).toInt().coerceIn(3, w - 4)
            var bestT = -1; var bestTScore = edgeThreshold
            for (y in 3 until (h * 0.42f).toInt()) {
                val gy = abs(lum[(y + 1) * w + x] - lum[(y - 1) * w + x])
                val rise = lum[min(h - 1, y + 5) * w + x] - lum[max(0, y - 4) * w + x]
                val s = gy + rise * 0.5f
                if (s > bestTScore) { bestTScore = s; bestT = y }
            }
            if (bestT > 0) topPts.add(x.toFloat() to bestT.toFloat())

            var bestB = -1; var bestBScore = edgeThreshold
            for (y in h - 4 downTo (h * 0.58f).toInt()) {
                val gy = abs(lum[(y + 1) * w + x] - lum[(y - 1) * w + x])
                val rise = lum[max(0, y - 5) * w + x] - lum[min(h - 1, y + 4) * w + x]
                val s = gy + rise * 0.5f
                if (s > bestBScore) { bestBScore = s; bestB = y }
            }
            if (bestB > 0) bottomPts.add(x.toFloat() to bestB.toFloat())
        }

        if (leftPts.size < 4 || rightPts.size < 4 || topPts.size < 4 || bottomPts.size < 4) {
            return DetectionResult(QuadCorners.DefaultInset, 0f, false)
        }

        val leftLine = fitLineXOfY(leftPts)
        val rightLine = fitLineXOfY(rightPts)
        val topLine = fitLineYOfX(topPts)
        val bottomLine = fitLineYOfX(bottomPts)

        val tl = intersectHV(topLine, leftLine, w, h) ?: return DetectionResult(QuadCorners.DefaultInset, 0f, false)
        val tr = intersectHV(topLine, rightLine, w, h) ?: return DetectionResult(QuadCorners.DefaultInset, 0f, false)
        val br = intersectHV(bottomLine, rightLine, w, h) ?: return DetectionResult(QuadCorners.DefaultInset, 0f, false)
        val bl = intersectHV(bottomLine, leftLine, w, h) ?: return DetectionResult(QuadCorners.DefaultInset, 0f, false)

        val quad = QuadCorners(tl, tr, br, bl)
        val area = polygonArea(quad)
        if (area < 0.16f || area > 0.96f || !isValidConvexQuad(quad)) {
            return DetectionResult(QuadCorners.DefaultInset, 0f, false)
        }
        return DetectionResult(quad, 0.44f, true)
    }

    private fun findCentralComponent(mask: BooleanArray, w: Int, h: Int): IntArray? {
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var bestPixels: IntArray? = null
        var bestScore = -1f

        val cx = w / 2f
        val cy = h / 2f
        val scanX1 = (w * 0.25f).toInt(); val scanX2 = (w * 0.75f).toInt()
        val scanY1 = (h * 0.25f).toInt(); val scanY2 = (h * 0.75f).toInt()

        for (sy in scanY1 until scanY2 step 3) {
            for (sx in scanX1 until scanX2 step 3) {
                val seed = sy * w + sx
                if (!mask[seed] || visited[seed]) continue

                var head = 0
                var tail = 0
                queue[tail++] = seed
                visited[seed] = true
                var sumX = 0L
                var sumY = 0L

                while (head < tail) {
                    val idx = queue[head++]
                    val y = idx / w
                    val x = idx - y * w
                    sumX += x
                    sumY += y

                    if (x > 0) {
                        val n = idx - 1
                        if (mask[n] && !visited[n]) { visited[n] = true; queue[tail++] = n }
                    }
                    if (x < w - 1) {
                        val n = idx + 1
                        if (mask[n] && !visited[n]) { visited[n] = true; queue[tail++] = n }
                    }
                    if (y > 0) {
                        val n = idx - w
                        if (mask[n] && !visited[n]) { visited[n] = true; queue[tail++] = n }
                    }
                    if (y < h - 1) {
                        val n = idx + w
                        if (mask[n] && !visited[n]) { visited[n] = true; queue[tail++] = n }
                    }
                }

                if (tail < (w * h * 0.10f).toInt()) continue
                val meanX = sumX.toFloat() / tail
                val meanY = sumY.toFloat() / tail
                val distCenter = hypot((meanX - cx) / w, (meanY - cy) / h)
                val score = tail.toFloat() * (1.25f - distCenter).coerceAtLeast(0.3f)
                if (score > bestScore) {
                    bestScore = score
                    bestPixels = queue.copyOf(tail)
                }
            }
        }
        return bestPixels
    }

    private fun fitQuadFromComponent(component: IntArray, mask: BooleanArray, w: Int, h: Int): QuadCorners? {
        // Initial extreme corner seeds
        var tlX = 0; var tlY = 0; var minSum = Int.MAX_VALUE
        var brX = w - 1; var brY = h - 1; var maxSum = Int.MIN_VALUE
        var trX = w - 1; var trY = 0; var maxDiff = Int.MIN_VALUE
        var blX = 0; var blY = h - 1; var minDiff = Int.MAX_VALUE

        val boundaryX = ArrayList<Float>(component.size / 6)
        val boundaryY = ArrayList<Float>(component.size / 6)

        for (idx in component) {
            val y = idx / w
            val x = idx - y * w
            val onEdge = x == 0 || x == w - 1 || y == 0 || y == h - 1 ||
                !mask[idx - 1] || !mask[idx + 1] || !mask[idx - w] || !mask[idx + w]
            if (!onEdge) continue

            boundaryX.add(x.toFloat())
            boundaryY.add(y.toFloat())

            val s = x + y
            val d = x - y
            if (s < minSum) { minSum = s; tlX = x; tlY = y }
            if (s > maxSum) { maxSum = s; brX = x; brY = y }
            if (d > maxDiff) { maxDiff = d; trX = x; trY = y }
            if (d < minDiff) { minDiff = d; blX = x; blY = y }
        }

        val tlSeed = tlX.toFloat() to tlY.toFloat()
        val trSeed = trX.toFloat() to trY.toFloat()
        val brSeed = brX.toFloat() to brY.toFloat()
        val blSeed = blX.toFloat() to blY.toFloat()

        // Refine corners by fitting straight lines along the middle 70% of each boundary edge
        val topPts = ArrayList<Pair<Float, Float>>()
        val rightPts = ArrayList<Pair<Float, Float>>()
        val bottomPts = ArrayList<Pair<Float, Float>>()
        val leftPts = ArrayList<Pair<Float, Float>>()

        val distTol = max(5f, min(w, h) * 0.045f)
        for (i in boundaryX.indices) {
            val px = boundaryX[i]
            val py = boundaryY[i]
            if (pointToSegmentDist(px, py, tlSeed, trSeed, 0.14f, 0.86f) < distTol) topPts.add(px to py)
            if (pointToSegmentDist(px, py, trSeed, brSeed, 0.14f, 0.86f) < distTol) rightPts.add(px to py)
            if (pointToSegmentDist(px, py, brSeed, blSeed, 0.14f, 0.86f) < distTol) bottomPts.add(px to py)
            if (pointToSegmentDist(px, py, blSeed, tlSeed, 0.14f, 0.86f) < distTol) leftPts.add(px to py)
        }

        if (topPts.size >= 6 && rightPts.size >= 6 && bottomPts.size >= 6 && leftPts.size >= 6) {
            val topLine = fitLineYOfX(topPts)
            val bottomLine = fitLineYOfX(bottomPts)
            val leftLine = fitLineXOfY(leftPts)
            val rightLine = fitLineXOfY(rightPts)

            val rTL = intersectHV(topLine, leftLine, w, h)
            val rTR = intersectHV(topLine, rightLine, w, h)
            val rBR = intersectHV(bottomLine, rightLine, w, h)
            val rBL = intersectHV(bottomLine, leftLine, w, h)

            if (rTL != null && rTR != null && rBR != null && rBL != null) {
                val refined = QuadCorners(rTL, rTR, rBR, rBL)
                if (isValidConvexQuad(refined)) return refined
            }
        }

        return QuadCorners(
            topLeft = NormalizedPoint(tlX / (w - 1f), tlY / (h - 1f)).coerced(),
            topRight = NormalizedPoint(trX / (w - 1f), trY / (h - 1f)).coerced(),
            bottomRight = NormalizedPoint(brX / (w - 1f), brY / (h - 1f)).coerced(),
            bottomLeft = NormalizedPoint(blX / (w - 1f), blY / (h - 1f)).coerced()
        )
    }

    /** Line represented as y = slope * x + intercept */
    private data class LinearFunc(val slope: Float, val intercept: Float)

    private fun fitLineYOfX(pts: List<Pair<Float, Float>>): LinearFunc {
        var line = olsYOfX(pts)
        // One IRLS trimming pass to ignore stray outlier pixels / rounded corners
        val residuals = pts.map { abs(it.second - (line.slope * it.first + line.intercept)) }
        val sortedRes = residuals.sorted()
        val cutoff = sortedRes[(sortedRes.size * 0.72f).toInt().coerceAtMost(sortedRes.lastIndex)].coerceAtLeast(1.5f)
        val inliers = pts.filterIndexed { i, _ -> residuals[i] <= cutoff }
        if (inliers.size >= 4) line = olsYOfX(inliers)
        return line
    }

    private fun fitLineXOfY(pts: List<Pair<Float, Float>>): LinearFunc {
        val swapped = pts.map { it.second to it.first }
        return fitLineYOfX(swapped)
    }

    private fun olsYOfX(pts: List<Pair<Float, Float>>): LinearFunc {
        var sx = 0f; var sy = 0f; var sxx = 0f; var sxy = 0f
        val n = pts.size.toFloat()
        for ((x, y) in pts) {
            sx += x; sy += y; sxx += x * x; sxy += x * y
        }
        val denom = n * sxx - sx * sx
        if (abs(denom) < 1e-4f) return LinearFunc(0f, sy / n)
        val m = (n * sxy - sx * sy) / denom
        val b = (sy - m * sx) / n
        return LinearFunc(m, b)
    }

    /** Intersects y = a*x + b (horizontal edge) with x = c*y + d (vertical edge) */
    private fun intersectHV(hLine: LinearFunc, vLine: LinearFunc, w: Int, h: Int): NormalizedPoint? {
        val denom = 1f - hLine.slope * vLine.slope
        if (abs(denom) < 0.08f) return null
        val x = (vLine.slope * hLine.intercept + vLine.intercept) / denom
        val y = hLine.slope * x + hLine.intercept
        if (!x.isFinite() || !y.isFinite()) return null
        return NormalizedPoint(
            (x / (w - 1f)).coerceIn(0f, 1f),
            (y / (h - 1f)).coerceIn(0f, 1f)
        )
    }

    private fun pointToSegmentDist(
        px: Float,
        py: Float,
        a: Pair<Float, Float>,
        b: Pair<Float, Float>,
        tMin: Float,
        tMax: Float
    ): Float {
        val dx = b.first - a.first
        val dy = b.second - a.second
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1f) return Float.MAX_VALUE
        val t = ((px - a.first) * dx + (py - a.second) * dy) / lenSq
        if (t < tMin || t > tMax) return Float.MAX_VALUE
        val projX = a.first + t * dx
        val projY = a.second + t * dy
        return hypot(px - projX, py - projY)
    }

    private fun computeOtsuThreshold(field: FloatArray): Float {
        val hist = IntArray(256)
        for (v in field) hist[v.roundToInt().coerceIn(0, 255)]++
        val total = field.size
        var sum = 0.0
        for (i in 0..255) sum += i * hist[i]

        var sumB = 0.0
        var wB = 0
        var maxVar = -1.0
        var bestT = 128

        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t * hist[t]
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB.toDouble() * wF.toDouble() * (mB - mF) * (mB - mF)
            if (between > maxVar) {
                maxVar = between
                bestT = t
            }
        }
        return bestT.toFloat()
    }

    private fun boxBlur3x3(src: FloatArray, w: Int, h: Int): FloatArray {
        val tmp = FloatArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val x0 = (x - 1).coerceAtLeast(0)
                val x2 = (x + 1).coerceAtMost(w - 1)
                tmp[row + x] = (src[row + x0] + src[row + x] + src[row + x2]) / 3f
            }
        }
        val out = FloatArray(w * h)
        for (y in 0 until h) {
            val y0 = (y - 1).coerceAtLeast(0) * w
            val y1 = y * w
            val y2 = (y + 1).coerceAtMost(h - 1) * w
            for (x in 0 until w) {
                out[y1 + x] = (tmp[y0 + x] + tmp[y1 + x] + tmp[y2 + x]) / 3f
            }
        }
        return out
    }

    private fun morphDilate(src: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val tmp = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var hit = false
                val xs = (x - r).coerceAtLeast(0); val xe = (x + r).coerceAtMost(w - 1)
                for (nx in xs..xe) if (src[row + nx]) { hit = true; break }
                tmp[row + x] = hit
            }
        }
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            val ys = (y - r).coerceAtLeast(0); val ye = (y + r).coerceAtMost(h - 1)
            for (x in 0 until w) {
                var hit = false
                for (ny in ys..ye) if (tmp[ny * w + x]) { hit = true; break }
                out[y * w + x] = hit
            }
        }
        return out
    }

    private fun morphErode(src: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val tmp = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var ok = true
                val xs = (x - r).coerceAtLeast(0); val xe = (x + r).coerceAtMost(w - 1)
                for (nx in xs..xe) if (!src[row + nx]) { ok = false; break }
                tmp[row + x] = ok
            }
        }
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            val ys = (y - r).coerceAtLeast(0); val ye = (y + r).coerceAtMost(h - 1)
            for (x in 0 until w) {
                var ok = true
                for (ny in ys..ye) if (!tmp[ny * w + x]) { ok = false; break }
                out[y * w + x] = ok
            }
        }
        return out
    }

    private fun polygonArea(q: QuadCorners): Float {
        val pts = q.asList()
        var sum = 0f
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            sum += (a.x * b.y - b.x * a.y)
        }
        return abs(sum) * 0.5f
    }

    private fun isValidConvexQuad(q: QuadCorners): Boolean {
        val pts = q.asList()
        var sign = 0f
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val edgeLen = hypot(b.x - a.x, b.y - a.y)
            if (edgeLen < 0.18f) return false
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (abs(cross) < 0.005f) return false
            if (sign == 0f) sign = cross else if (sign * cross < 0f) return false
        }
        return true
    }

    /** Exponential smoothing for fluid real-time CameraX overlay polygon tracking */
    fun smoothCorners(current: QuadCorners, target: QuadCorners, alpha: Float = 0.28f): QuadCorners {
        fun lerp(a: NormalizedPoint, b: NormalizedPoint) = NormalizedPoint(
            a.x + (b.x - a.x) * alpha,
            a.y + (b.y - a.y) * alpha
        ).coerced()
        return QuadCorners(
            topLeft = lerp(current.topLeft, target.topLeft),
            topRight = lerp(current.topRight, target.topRight),
            bottomRight = lerp(current.bottomRight, target.bottomRight),
            bottomLeft = lerp(current.bottomLeft, target.bottomLeft)
        )
    }
}
