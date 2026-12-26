package com.example.data

import android.content.Context
import com.example.model.EditablePage
import com.example.model.EnhanceStrength
import com.example.model.ExportFormat
import com.example.model.PdfQuality
import com.example.model.QuadCorners
import com.example.model.ScanFilter
import com.example.processing.DocumentProcessor
import com.example.processing.PdfExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class DocumentRepository(
    private val documentDao: DocumentDao,
    private val folderDao: FolderDao,
    private val context: Context
) {
    val documents: Flow<List<DocumentEntity>> = documentDao.getAllDocuments()
    val folders: Flow<List<FolderEntity>> = folderDao.getAllFolders()

    val pagesDir: File get() = File(context.filesDir, "pages").apply { mkdirs() }
    val exportsDir: File get() = File(context.filesDir, "exports").apply { mkdirs() }

    suspend fun ensureDefaultFolders() = withContext(Dispatchers.IO) {
        val defaults = listOf(
            FolderEntity(id = "folder_invoices", name = "فواتير", createdAt = 1L, isDefault = true),
            FolderEntity(id = "folder_contracts", name = "عقود", createdAt = 2L, isDefault = true),
            FolderEntity(id = "folder_ids", name = "هويات", createdAt = 3L, isDefault = true),
            FolderEntity(id = "folder_study", name = "دراسة", createdAt = 4L, isDefault = true)
        )
        folderDao.insertFolders(defaults)
    }

    fun observeDocument(id: String): Flow<DocumentEntity?> = documentDao.observeDocumentById(id)

    fun observePages(docId: String): Flow<List<PageEntity>> = documentDao.observePagesForDocument(docId)

    suspend fun getPages(docId: String): List<PageEntity> = documentDao.getPagesForDocument(docId)

    suspend fun createFolder(name: String): FolderEntity {
        val folder = FolderEntity(
            id = "folder_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            createdAt = System.currentTimeMillis(),
            isDefault = false
        )
        folderDao.insertFolder(folder)
        return folder
    }

    suspend fun renameFolder(id: String, newName: String) {
        folderDao.renameFolder(id, newName.trim())
    }

    suspend fun deleteFolder(id: String) {
        documentDao.clearFolderReference(id)
        folderDao.deleteFolder(id)
    }

    fun generateDefaultTitle(prefix: String = "مستند"): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US)
        return "${prefix}_${formatter.format(Date())}"
    }

    suspend fun saveDocumentFromPages(
        existingDocId: String?,
        title: String,
        pages: List<EditablePage>,
        format: ExportFormat,
        quality: PdfQuality,
        folderId: String?,
        password: String?,
        embedSearchableText: Boolean = true
    ): Result<DocumentEntity> = withContext(Dispatchers.IO) {
        runCatching {
            require(pages.isNotEmpty()) { "أضف صفحة واحدة على الأقل قبل الحفظ" }
            val docId = existingDocId ?: UUID.randomUUID().toString()
            val safeTitle = title.trim().ifEmpty { generateDefaultTitle() }
            val sanitizedName = safeTitle
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .take(60)
                .ifEmpty { "snapdoc_${System.currentTimeMillis()}" }

            // Copy working page files into persistent document directory
            val docPageDir = File(pagesDir, docId).apply { mkdirs() }
            val persistedPages = pages.mapIndexed { index, page ->
                val targetOrig = File(docPageDir, "orig_${page.id}.jpg")
                val targetDisp = File(docPageDir, "disp_${page.id}.jpg")

                val targetCrop = File(docPageDir, "crop_${page.id}.jpg")
                val srcCrop = File(page.croppedPath)
                if (srcCrop.exists() && srcCrop.absolutePath != targetCrop.absolutePath) {
                    srcCrop.copyTo(targetCrop, overwrite = true)
                }

                val srcOrig = File(page.originalPath)
                if (srcOrig.exists() && srcOrig.absolutePath != targetOrig.absolutePath) {
                    srcOrig.copyTo(targetOrig, overwrite = true)
                }
                val srcDisp = File(page.displayPath)
                if (srcDisp.exists() && srcDisp.absolutePath != targetDisp.absolutePath) {
                    srcDisp.copyTo(targetDisp, overwrite = true)
                }

                PageEntity(
                    id = page.id,
                    documentId = docId,
                    pageOrder = index,
                    originalPath = if (targetOrig.exists()) targetOrig.absolutePath else page.originalPath,
                    displayPath = if (targetDisp.exists()) targetDisp.absolutePath else page.displayPath,
                    filterName = page.filter.name,
                    rotationDegrees = page.rotationDegrees,
                    ocrText = page.ocrText,
                    croppedPath = if (targetCrop.exists()) targetCrop.absolutePath else "",
                    strengthName = page.enhanceStrength.name,
                    corners = page.corners.encode(),
                    cropRotation = page.cropRotation,
                    hasSignature = page.hasSignature
                )
            }

            // Export file (PDF or JPG)
            // Several JPG pages are bundled into one ZIP so no page is dropped
            val zipImages = format == ExportFormat.JPG && persistedPages.size > 1
            val ext = if (zipImages) "zip" else format.extension
            val exportFile = File(exportsDir, "${sanitizedName}_${docId.take(6)}.$ext")
            val exportResult = when (format) {
                ExportFormat.PDF -> PdfExporter.exportPagesToPdf(
                    pagePaths = persistedPages.map { it.displayPath },
                    outputFile = exportFile,
                    quality = quality,
                    password = password?.takeIf { it.isNotBlank() },
                    context = context,
                    pageOcrTexts = persistedPages.map { it.ocrText },
                    embedSearchableText = embedSearchableText
                )
                ExportFormat.JPG -> if (zipImages) PdfExporter.exportPagesAsZip(
                    pagePaths = persistedPages.map { it.displayPath },
                    outputFile = exportFile,
                    quality = quality
                ) else PdfExporter.exportPageAsJpg(
                    pagePath = persistedPages.first().displayPath,
                    outputFile = exportFile,
                    quality = quality
                )
            }
            val savedFile = exportResult.getOrThrow()

            // Remove old exported file if updating an existing document with a different filename
            val existing = existingDocId?.let { documentDao.getDocumentById(it) }
            if (existing != null && existing.filePath != savedFile.absolutePath) {
                File(existing.filePath).delete()
            }

            val combinedOcr = persistedPages.mapNotNull { it.ocrText.trim().takeIf { t -> t.isNotEmpty() } }
                .joinToString("\n\n---\n\n")

            // Generate lightweight dedicated thumbnail for smooth HomeScreen scrolling
            val thumbFile = File(docPageDir, "thumb_${docId.take(8)}.jpg")
            val thumbOk = DocumentProcessor.generateThumbnail(persistedPages.first().displayPath, thumbFile, 280)
            val finalThumbPath = if (thumbOk && thumbFile.exists()) thumbFile.absolutePath else persistedPages.first().displayPath

            val docEntity = DocumentEntity(
                id = docId,
                title = safeTitle,
                filePath = savedFile.absolutePath,
                thumbnailPath = finalThumbPath,
                format = format.name,
                pageCount = persistedPages.size,
                fileSizeBytes = savedFile.length(),
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                isFavorite = existing?.isFavorite ?: false,
                folderId = folderId,
                isPasswordProtected = format == ExportFormat.PDF && !password.isNullOrBlank(),
                ocrTextCombined = combinedOcr
            )

            documentDao.insertDocument(docEntity)
            documentDao.deletePagesForDocument(docId)
            documentDao.insertPages(persistedPages)

            // Clean up orphaned page files in docPageDir (keep thumbnail!)
            val keptNames = persistedPages.flatMap {
                listOf(File(it.originalPath).name, File(it.displayPath).name, File(it.croppedPath).name)
            }.toMutableSet().apply { add(thumbFile.name) }
            docPageDir.listFiles()?.forEach { file ->
                if (file.name !in keptNames) file.delete()
            }

            // Free temporary session working files after saving
            clearWorkingCache()

            docEntity
        }
    }

    suspend fun renameDocument(doc: DocumentEntity, newTitle: String) = withContext(Dispatchers.IO) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return@withContext
        val oldFile = File(doc.filePath)
        val ext = oldFile.extension.ifEmpty { doc.format.lowercase(Locale.US) }
        val sanitized = trimmed.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(60)
        val newFile = File(exportsDir, "${sanitized}_${doc.id.take(6)}.$ext")
        val finalPath = if (oldFile.exists() && oldFile.absolutePath != newFile.absolutePath) {
            if (oldFile.renameTo(newFile)) newFile.absolutePath else oldFile.absolutePath
        } else {
            oldFile.absolutePath
        }
        documentDao.updateDocument(
            doc.copy(
                title = trimmed,
                filePath = finalPath,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun toggleFavorite(docId: String, current: Boolean) {
        documentDao.setFavorite(docId, !current)
    }

    suspend fun moveToFolder(docId: String, folderId: String?) {
        documentDao.moveToFolder(docId, folderId)
    }

    suspend fun updateDocumentOcr(docId: String, pageId: String?, ocrText: String) {
        if (pageId == null) return
        documentDao.updatePageOcr(pageId, ocrText)
        // The search index covers every page, not only the one just recognised
        val combined = documentDao.getPagesForDocument(docId)
            .mapNotNull { it.ocrText.trim().takeIf { t -> t.isNotEmpty() } }
            .joinToString("\n\n---\n\n")
        documentDao.updateDocumentOcr(docId, combined)
    }

    suspend fun deleteDocument(doc: DocumentEntity) = withContext(Dispatchers.IO) {
        File(doc.filePath).delete()
        File(pagesDir, doc.id).deleteRecursively()
        documentDao.deleteDocument(doc.id)
    }

    fun newWorkingFile(prefix: String = "scan"): File {
        val workDir = File(context.filesDir, "working").apply { mkdirs() }
        return File(workDir, "${prefix}_${UUID.randomUUID().toString().take(8)}.jpg")
    }

    fun clearWorkingCache() {
        runCatching {
            val workDir = File(context.filesDir, "working")
            if (workDir.exists()) workDir.deleteRecursively()
        }
    }

    fun calculateStorageUsedBytes(docs: List<DocumentEntity>): Long {
        return docs.sumOf { it.fileSizeBytes }
    }

    suspend fun createEditableCopy(pageEntity: PageEntity): EditablePage = withContext(Dispatchers.IO) {
        val filter = runCatching { ScanFilter.valueOf(pageEntity.filterName) }.getOrDefault(ScanFilter.AUTO_ENHANCE)
        fun copyOf(path: String, prefix: String): String? {
            val source = File(path)
            if (path.isEmpty() || !source.exists()) return null
            val target = newWorkingFile(prefix)
            return runCatching { source.copyTo(target, overwrite = true).absolutePath }.getOrNull()
        }
        val display = copyOf(pageEntity.displayPath, "disp") ?: pageEntity.displayPath
        val original = copyOf(pageEntity.originalPath, "orig") ?: pageEntity.originalPath
        val cropped = copyOf(pageEntity.croppedPath, "crop")

        // Documents saved by the old version have no clean crop: edit the finished image
        // as-is so the filter and rotation are not applied a second time.
        val legacy = cropped == null

        EditablePage(
            id = pageEntity.id,
            originalPath = original,
            croppedPath = cropped ?: display,
            displayPath = display,
            filter = if (legacy) ScanFilter.ORIGINAL else filter,
            enhanceStrength = runCatching { EnhanceStrength.valueOf(pageEntity.strengthName) }
                .getOrDefault(EnhanceStrength.MEDIUM),
            rotationDegrees = if (legacy) 0 else pageEntity.rotationDegrees,
            corners = QuadCorners.decode(pageEntity.corners) ?: QuadCorners.FullFrame,
            cropRotation = pageEntity.cropRotation,
            ocrText = pageEntity.ocrText,
            hasSignature = pageEntity.hasSignature
        )
    }

    suspend fun renderPageDisplay(
        sourcePath: String,
        destPath: String,
        filter: ScanFilter,
        rotationDegrees: Int,
        strength: EnhanceStrength = EnhanceStrength.MEDIUM
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val base = DocumentProcessor.loadBitmapWithExif(sourcePath, DocumentProcessor.MAX_WORKING_DIMENSION) ?: return@runCatching false
            val rotated = if (rotationDegrees % 360 != 0) {
                DocumentProcessor.rotateBitmap(base, rotationDegrees).also { if (it != base) base.recycle() }
            } else base
            val filtered = DocumentProcessor.applyFilter(rotated, filter, strength)
            if (filtered != rotated) rotated.recycle()
            DocumentProcessor.saveBitmapJpeg(filtered, File(destPath), 92)
            filtered.recycle()
            true
        }.getOrDefault(false)
    }
}
