package com.example.processing

import android.content.Context
import android.graphics.Bitmap
import com.example.R
import com.example.model.PdfQuality
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.min

/**
 * Generates multi-page compressed PDF documents offline using RGB_565 decoding,
 * optionally embeds an invisible searchable OCR text layer (Arabic & English),
 * and optionally encrypts with 128-bit password protection via PDFBox-Android.
 */
object PdfExporter {

    private const val A4_WIDTH_PT = 595
    private const val A4_HEIGHT_PT = 842

    suspend fun exportPagesToPdf(
        pagePaths: List<String>,
        outputFile: File,
        quality: PdfQuality,
        password: String? = null,
        context: Context? = null,
        pageOcrTexts: List<String> = emptyList(),
        embedSearchableText: Boolean = false
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(pagePaths.isNotEmpty()) { "لا توجد صفحات للتصدير" }
            outputFile.parentFile?.mkdirs()

            val doc = PDDocument()
            try {
                pagePaths.forEach { path ->
                    val bitmap = DocumentProcessor.loadBitmapWithExif(path, quality.maxDimension)
                        ?: throw IllegalStateException("تعذر قراءة إحدى الصفحات")
                    val jpeg = ByteArrayOutputStream(256 * 1024)
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality.jpegQuality, jpeg)
                    val landscape = bitmap.width > bitmap.height
                    bitmap.recycle()

                    val pageW = (if (landscape) A4_HEIGHT_PT else A4_WIDTH_PT).toFloat()
                    val pageH = (if (landscape) A4_WIDTH_PT else A4_HEIGHT_PT).toFloat()
                    val page = PDPage(PDRectangle(pageW, pageH))
                    doc.addPage(page)

                    // The JPEG bytes are stored as they are: no second encoding pass
                    val image = JPEGFactory.createFromStream(doc, ByteArrayInputStream(jpeg.toByteArray()))
                    val margin = 12f
                    val scale = min((pageW - margin * 2) / image.width, (pageH - margin * 2) / image.height)
                    val drawW = image.width * scale
                    val drawH = image.height * scale
                    PDPageContentStream(doc, page).use { content ->
                        content.drawImage(image, (pageW - drawW) / 2f, (pageH - drawH) / 2f, drawW, drawH)
                    }
                }

                if (embedSearchableText && pageOcrTexts.any { it.isNotBlank() }) {
                    embedOcrTextLayer(doc, context, pageOcrTexts)
                }
                if (!password.isNullOrBlank()) {
                    val access = AccessPermission().apply {
                        setCanPrint(true)
                        setCanModify(false)
                        setCanExtractContent(true)
                    }
                    val policy = StandardProtectionPolicy(password, password, access).apply {
                        encryptionKeyLength = 128
                    }
                    doc.protect(policy)
                }
                doc.save(outputFile)
            } finally {
                doc.close()
            }

            outputFile
        }
    }

    /**
     * Appends an invisible selectable/searchable OCR text layer to each page.
     * Uses bundled IBM Plex Sans Arabic TTF so Arabic & English words are indexed cleanly.
     */
    private fun embedOcrTextLayer(
        doc: PDDocument,
        context: Context?,
        pageOcrTexts: List<String>
    ) {
        val font: PDFont = runCatching {
            if (context != null) {
                context.resources.openRawResource(R.font.ibm_plex_sans_arabic).use { stream ->
                    PDType0Font.load(doc, stream, false)
                }
            } else {
                PDType1Font.HELVETICA
            }
        }.getOrElse { PDType1Font.HELVETICA }

        val maxPages = min(doc.numberOfPages, pageOcrTexts.size)
        for (i in 0 until maxPages) {
            val rawText = pageOcrTexts[i].trim()
            if (rawText.isEmpty()) continue

            val pdPage = doc.getPage(i)
            val pageHeight = pdPage.mediaBox?.height ?: A4_HEIGHT_PT.toFloat()
            val lines = rawText
                .replace("\r\n", "\n")
                .replace('\t', ' ')
                .split('\n')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue

            // Spread the lines over the page and shrink long ones so none runs off the edge
            val pageWidth = pdPage.mediaBox?.width ?: A4_WIDTH_PT.toFloat()
            val step = min(16f, (pageHeight - 48f) / lines.size)
            val baseSize = min(11f, step * 0.85f)
            runCatching {
                PDPageContentStream(
                    doc,
                    pdPage,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                ).use { cs ->
                    var y = pageHeight - 30f
                    for (line in lines) {
                        val safeLine = filterEncodable(BidiText.toVisualOrder(line), font)
                        if (safeLine.isNotEmpty()) {
                            runCatching {
                                val units = font.getStringWidth(safeLine) / 1000f
                                val size = if (units > 0f) min(baseSize, (pageWidth - 48f) / units) else baseSize
                                cs.beginText()
                                cs.setFont(font, size)
                                cs.setRenderingMode(RenderingMode.NEITHER) // invisible searchable layer
                                cs.newLineAtOffset(24f, y)
                                cs.showText(safeLine)
                                cs.endText()
                            }
                        }
                        y -= step
                    }
                }
            }
        }
    }

    private fun filterEncodable(text: String, font: PDFont): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            if (ch.isISOControl()) continue
            val ok = runCatching {
                font.encode(ch.toString())
                true
            }.getOrDefault(false)
            if (ok) sb.append(ch) else if (ch == ' ') sb.append(' ')
        }
        return sb.toString().trim()
    }

    suspend fun exportPageAsJpg(
        pagePath: String,
        outputFile: File,
        quality: PdfQuality
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            outputFile.parentFile?.mkdirs()
            val bitmap = DocumentProcessor.loadBitmapWithExif(
                path = pagePath,
                maxDimension = quality.maxDimension,
                preferRgb565 = true
            ) ?: throw IllegalStateException("تعذر تحميل الصورة")
            DocumentProcessor.saveBitmapJpeg(bitmap, outputFile, quality.jpegQuality)
            bitmap.recycle()
            outputFile
        }
    }

    suspend fun exportPagesAsZip(
        pagePaths: List<String>,
        outputFile: File,
        quality: PdfQuality
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            outputFile.parentFile?.mkdirs()
            ZipOutputStream(FileOutputStream(outputFile)).use { zip ->
                pagePaths.forEachIndexed { index, path ->
                    val bitmap = DocumentProcessor.loadBitmapWithExif(path, quality.maxDimension)
                        ?: throw IllegalStateException("تعذر قراءة إحدى الصفحات")
                    zip.putNextEntry(ZipEntry("page_${index + 1}.jpg"))
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality.jpegQuality, zip)
                    zip.closeEntry()
                    bitmap.recycle()
                }
            }
            outputFile
        }
    }

    fun estimatePdfSizeBytes(pageCount: Int, quality: PdfQuality): Long {
        val avgPerPageKb = when (quality) {
            PdfQuality.HIGH -> 900L
            PdfQuality.MEDIUM -> 350L
            PdfQuality.COMPACT -> 140L
        }
        return pageCount.coerceAtLeast(1) * avgPerPageKb * 1024L
    }

    suspend fun verifyPdfPassword(file: File, password: String): Boolean = withContext(Dispatchers.IO) {
        try {
            if (!file.exists()) return@withContext false
            val doc = PDDocument.load(file, password)
            doc.close()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes ب"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(java.util.Locale.US, "%.0f ك.ب", kb)
        val mb = kb / 1024.0
        return String.format(java.util.Locale.US, "%.1f م.ب", mb)
    }
}
