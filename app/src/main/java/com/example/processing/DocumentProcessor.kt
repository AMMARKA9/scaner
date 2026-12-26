package com.example.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import com.example.model.EnhanceStrength
import com.example.model.NormalizedPoint
import com.example.model.QuadCorners
import com.example.model.ScanFilter
import java.io.File
import java.io.FileOutputStream
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin offline document image processor:
 * - EXIF-aware bitmap loading
 * - Auto paper boundary corner detection
 * - 4-point perspective warp (Matrix.setPolyToPoly)
 * - Shadow removal (local illumination normalization) & document filters
 * - Two-sided ID card merger onto single A4 page
 * - Handwritten signature compositing
 */
object DocumentProcessor {

    const val MAX_WORKING_DIMENSION = 2800

    fun saveUriToFile(context: Context, uri: Uri, destFile: File): Boolean {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val rawBytes = input.readBytes()
                val temp = File(context.cacheDir, "tmp_import_${System.currentTimeMillis()}.jpg")
                temp.writeBytes(rawBytes)
                val bitmap = loadBitmapWithExif(temp.absolutePath, MAX_WORKING_DIMENSION)
                temp.delete()
                if (bitmap != null) {
                    saveBitmapJpeg(bitmap, destFile, 92)
                    bitmap.recycle()
                    true
                } else {
                    false
                }
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    fun normalizeCapturedFile(path: String): Boolean {
        return try {
            val file = File(path)
            if (!file.exists()) return false

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val rotation = readExifRotation(path)
            val largest = max(bounds.outWidth, bounds.outHeight)
            // Skip needless re-decode/re-encode when orientation & size are already optimal
            if (rotation == 0 && largest in 1..MAX_WORKING_DIMENSION) {
                return true
            }

            val bitmap = loadBitmapWithExif(path, MAX_WORKING_DIMENSION) ?: return false
            saveBitmapJpeg(bitmap, file, 92)
            bitmap.recycle()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun generateThumbnail(sourcePath: String, destFile: File, maxDimension: Int = 280): Boolean {
        return try {
            val thumb = loadBitmapWithExif(sourcePath, maxDimension, preferRgb565 = true) ?: return false
            saveBitmapJpeg(thumb, destFile, 78)
            thumb.recycle()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun readExifRotation(path: String): Int {
        return try {
            val exif = ExifInterface(path)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (_: Exception) {
            0
        }
    }

    fun loadBitmapWithExif(
        path: String,
        maxDimension: Int = MAX_WORKING_DIMENSION,
        preferRgb565: Boolean = false
    ): Bitmap? {
        val file = File(path)
        if (!file.exists()) return null

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        var inSampleSize = 1
        val largest = max(boundsOpts.outWidth, boundsOpts.outHeight)
        while (largest / inSampleSize > maxDimension * 1.4f) {
            inSampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = if (preferRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        }
        var bitmap = BitmapFactory.decodeFile(path, decodeOpts) ?: return null

        val rotation = readExifRotation(path)
        if (rotation != 0) {
            val rotated = rotateBitmap(bitmap, rotation)
            if (rotated != bitmap) bitmap.recycle()
            bitmap = rotated
        }

        if (max(bitmap.width, bitmap.height) > maxDimension) {
            val scale = maxDimension.toFloat() / max(bitmap.width, bitmap.height)
            val scaled = Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                (bitmap.height * scale).roundToInt().coerceAtLeast(1),
                true
            )
            if (scaled != bitmap) bitmap.recycle()
            bitmap = scaled
        }

        return bitmap
    }

    fun saveBitmapJpeg(bitmap: Bitmap, dest: File, quality: Int = 90) {
        dest.parentFile?.mkdirs()
        FileOutputStream(dest).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(20, 100), out)
        }
    }

    fun rotateBitmap(source: Bitmap, degrees: Int): Bitmap {
        val norm = ((degrees % 360) + 360) % 360
        if (norm == 0) return source
        val matrix = Matrix().apply { postRotate(norm.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    /**
     * Multi-stage offline document boundary & tilted quadrilateral detector
     * powered by EdgeDetector (color-aware segmentation + morphological close +
     * central connected component + trimmed least-squares 4-edge fitting).
     */
    fun detectDocumentCorners(source: Bitmap): QuadCorners {
        return EdgeDetector.detectFromBitmap(source).corners
    }

    fun detectDocumentWithResult(source: Bitmap): DetectionResult {
        return EdgeDetector.detectFromBitmap(source)
    }

    /**
     * Genuine 4-point perspective warp correcting tilted/skewed paper into a clean rectangle.
     */
    fun applyPerspectiveCrop(source: Bitmap, corners: QuadCorners): Bitmap {
        val w = source.width.toFloat()
        val h = source.height.toFloat()

        val tlX = corners.topLeft.x * w
        val tlY = corners.topLeft.y * h
        val trX = corners.topRight.x * w
        val trY = corners.topRight.y * h
        val brX = corners.bottomRight.x * w
        val brY = corners.bottomRight.y * h
        val blX = corners.bottomLeft.x * w
        val blY = corners.bottomLeft.y * h

        val widthTop = hypot(trX - tlX, trY - tlY)
        val widthBottom = hypot(brX - blX, brY - blY)
        val heightLeft = hypot(blX - tlX, blY - tlY)
        val heightRight = hypot(brX - trX, brY - trY)

        val dstW = max(widthTop, widthBottom).roundToInt().coerceIn(200, MAX_WORKING_DIMENSION)
        val dstH = max(heightLeft, heightRight).roundToInt().coerceIn(200, MAX_WORKING_DIMENSION)

        val srcPoly = floatArrayOf(tlX, tlY, trX, trY, brX, brY, blX, blY)
        val dstPoly = floatArrayOf(0f, 0f, dstW.toFloat(), 0f, dstW.toFloat(), dstH.toFloat(), 0f, dstH.toFloat())

        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(srcPoly, 0, dstPoly, 0, 4)
        if (!ok) {
            return source.copy(Bitmap.Config.ARGB_8888, true)
        }

        val result = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return result
    }

    /**
     * Applies SnapDoc visual scan filters:
     * - AUTO_ENHANCE: natural balanced paper tone + soft shadow reduction + crisp text sharpening
     * - CRISP_WHITE: pure-white bleached receipt/invoice mode
     */
    fun applyFilter(
        source: Bitmap,
        filter: ScanFilter,
        strength: EnhanceStrength = EnhanceStrength.MEDIUM
    ): Bitmap {
        return when (filter) {
            ScanFilter.ORIGINAL -> source.copy(Bitmap.Config.ARGB_8888, true)
            ScanFilter.GRAYSCALE -> process(source, ImageFilters::grayscale)
            ScanFilter.AUTO_ENHANCE -> process(source) { p, w, h -> ImageFilters.naturalEnhance(p, w, h, strength) }
            ScanFilter.CRISP_WHITE -> process(source) { p, w, h -> ImageFilters.crispWhite(p, w, h, strength) }
            ScanFilter.BLACK_AND_WHITE -> process(source, ImageFilters::blackAndWhite)
        }
    }

    private inline fun process(source: Bitmap, filter: (IntArray, Int, Int) -> Unit): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        filter(pixels, w, h)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Combines front & back ID card captures cleanly onto a single A4 portrait white page.
     */
    fun mergeIdCardFrontAndBack(front: Bitmap, back: Bitmap): Bitmap {
        val pageW = 1240
        val pageH = 1754
        val result = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(Color.WHITE)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E1DDD5")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5B6B7A")
            textSize = 36f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#3E4E5C")
            textSize = 44f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8EC5E8")
            strokeWidth = 5f
        }

        canvas.drawText("بطاقة الهوية - الوجهان في صفحة واحدة", pageW / 2f, 120f, titlePaint)
        canvas.drawLine(pageW * 0.34f, 148f, pageW * 0.66f, 148f, subPaint)

        val cardMaxW = pageW - 220f
        val cardMaxH = 560f

        drawFittedCard(canvas, front, 260f, cardMaxW, cardMaxH, "الوجه الأمامي", labelPaint, borderPaint)
        drawFittedCard(canvas, back, 990f, cardMaxW, cardMaxH, "الوجه الخلفي", labelPaint, borderPaint)

        return result
    }

    private fun drawFittedCard(
        canvas: Canvas,
        bitmap: Bitmap,
        topY: Float,
        maxW: Float,
        maxH: Float,
        label: String,
        labelPaint: Paint,
        borderPaint: Paint
    ) {
        canvas.drawText(label, canvas.width / 2f, topY - 24f, labelPaint)
        val scale = min(maxW / bitmap.width.toFloat(), maxH / bitmap.height.toFloat())
        val drawW = bitmap.width * scale
        val drawH = bitmap.height * scale
        val left = (canvas.width - drawW) / 2f
        val rect = RectF(left, topY, left + drawW, topY + drawH)
        canvas.drawBitmap(bitmap, null, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        canvas.drawRoundRect(rect, 18f, 18f, borderPaint)
    }

    /**
     * Composites a transparent signature bitmap onto the scanned document page.
     */
    fun compositeSignature(
        page: Bitmap,
        signature: Bitmap,
        normCenterX: Float,
        normCenterY: Float,
        widthFraction: Float
    ): Bitmap {
        val result = page.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
        val sigW = result.width * widthFraction.coerceIn(0.1f, 0.7f)
        val aspect = signature.height.toFloat() / signature.width.coerceAtLeast(1)
        val sigH = sigW * aspect

        val cx = result.width * normCenterX.coerceIn(0f, 1f)
        val cy = result.height * normCenterY.coerceIn(0f, 1f)
        val dst = RectF(cx - sigW / 2f, cy - sigH / 2f, cx + sigW / 2f, cy + sigH / 2f)
        canvas.drawBitmap(signature, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return result
    }
}
