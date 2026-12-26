package com.example.processing

import android.content.Context
import android.graphics.Bitmap
import com.example.model.ScanFilter
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * 100% offline Arabic + English OCR engine powered by Tesseract4Android.
 * Reuses a lazily initialized TessBaseAPI instance behind a Mutex so
 * consecutive OCR scans skip reloading traineddata models from disk.
 */
class OcrEngine(private val context: Context) {

    private val mutex = Mutex()
    private val tessDir: File get() = File(context.filesDir, "tessdata")
    private var tessInstance: TessBaseAPI? = null
    private var isInitialized = false

    suspend fun extractText(
        imagePath: String,
        alreadyEnhanced: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val tess = getOrCreateTess()
                val raw = DocumentProcessor.loadBitmapWithExif(imagePath, maxDimension = 2500)
                    ?: throw IllegalStateException("تعذر قراءة الصورة")

                // Skip redundant shadow-removal enhancement when the page already uses an enhanced filter
                val targetBitmap = if (alreadyEnhanced) {
                    raw
                } else {
                    DocumentProcessor.applyFilter(raw, ScanFilter.AUTO_ENHANCE).also {
                        if (it != raw) raw.recycle()
                    }
                }

                try {
                    tess.setImage(targetBitmap)
                    tess.utF8Text?.trim().orEmpty()
                } finally {
                    tess.clear()
                    targetBitmap.recycle()
                }
            }.onFailure {
                // Reset engine state cleanly if native layer reported an error
                releaseUnsafe()
            }
        }
    }

    suspend fun extractTextFromBitmap(bitmap: Bitmap): Result<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val tess = getOrCreateTess()
                try {
                    tess.setImage(bitmap)
                    tess.utF8Text?.trim().orEmpty()
                } finally {
                    tess.clear()
                }
            }.onFailure {
                releaseUnsafe()
            }
        }
    }

    fun release() {
        runCatching {
            tessInstance?.recycle()
        }
        tessInstance = null
        isInitialized = false
    }

    private fun releaseUnsafe() {
        runCatching { tessInstance?.recycle() }
        tessInstance = null
        isInitialized = false
    }

    private fun getOrCreateTess(): TessBaseAPI {
        val existing = tessInstance
        if (existing != null && isInitialized) {
            return existing
        }
        ensureTrainedDataCopied()
        val tess = TessBaseAPI()
        val ok = tess.init(context.filesDir.absolutePath, "ara+eng")
        if (!ok) {
            tess.recycle()
            throw IllegalStateException("تعذر تهيئة محرك التعرف على النص")
        }
        tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
        tessInstance = tess
        isInitialized = true
        return tess
    }

    private fun ensureTrainedDataCopied() {
        if (!tessDir.exists()) tessDir.mkdirs()
        listOf("ara.traineddata", "eng.traineddata").forEach { fileName ->
            val outFile = File(tessDir, fileName)
            if (!outFile.exists() || outFile.length() == 0L) {
                context.assets.open("tessdata/$fileName").use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
    }
}
