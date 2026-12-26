package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.SnapDocApp
import com.example.data.DocumentEntity
import com.example.data.Draft
import com.example.data.DraftStore
import com.example.data.FolderEntity
import com.example.data.PageEntity
import com.example.data.UserPreferences
import com.example.model.EditablePage
import com.example.model.EnhanceStrength
import com.example.model.ExportFormat
import com.example.model.NormalizedPoint
import com.example.model.PdfQuality
import com.example.model.QuadCorners
import com.example.model.ScanFilter
import com.example.model.ScanMode
import com.example.processing.DocumentProcessor
import com.example.processing.OcrEngine
import com.example.processing.PdfExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

sealed class AppRoute {
    data object Home : AppRoute()
    data object Scanner : AppRoute()
    data object Crop : AppRoute()
    data object Editor : AppRoute()
    data class Detail(val documentId: String) : AppRoute()
}

data class CropState(
    val pageId: String? = null, // null = brand new page being cropped
    val sourcePath: String = "",
    val corners: QuadCorners = QuadCorners.DefaultInset,
    val rotationDegrees: Int = 0,
    val isFromIdCard: Boolean = false,
    val isAutoDetected: Boolean = false
)

data class OcrModalState(
    val visible: Boolean = false,
    val isLoading: Boolean = false,
    val text: String = "",
    val error: String? = null,
    val targetPageId: String? = null,
    val targetDocId: String? = null
)

data class HomeUiState(
    val documents: List<DocumentEntity> = emptyList(),
    val allDocumentsCount: Int = 0,
    val folders: List<FolderEntity> = emptyList(),
    val selectedFolderFilter: String = FILTER_ALL, // FILTER_ALL, FILTER_FAVORITES, or folderId
    val searchQuery: String = "",
    val totalStorageBytes: Long = 0L
) {
    companion object {
        const val FILTER_ALL = "__ALL__"
        const val FILTER_FAVORITES = "__FAV__"
    }
}

class SnapDocViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SnapDocApp
    private val repository = app.repository
    private val preferences = app.preferences
    private val ocrEngine = OcrEngine(application)

    val userPreferences: StateFlow<UserPreferences> = preferences.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UserPreferences()
    )

    private val _routeStack = MutableStateFlow<List<AppRoute>>(listOf(AppRoute.Home))
    val routeStack: StateFlow<List<AppRoute>> = _routeStack.asStateFlow()

    val currentRoute: AppRoute
        get() = _routeStack.value.lastOrNull() ?: AppRoute.Home

    private val _selectedFolderFilter = MutableStateFlow(HomeUiState.FILTER_ALL)
    private val _searchQuery = MutableStateFlow("")

    val homeState: StateFlow<HomeUiState> = combine(
        repository.documents,
        repository.folders,
        _selectedFolderFilter,
        _searchQuery
    ) { docs, folders, filter, query ->
        val trimmed = query.trim().lowercase()
        val filtered = docs.filter { doc ->
            val folderOk = when (filter) {
                HomeUiState.FILTER_ALL -> true
                HomeUiState.FILTER_FAVORITES -> doc.isFavorite
                else -> doc.folderId == filter
            }
            val searchOk = if (trimmed.isEmpty()) true else {
                doc.title.lowercase().contains(trimmed) ||
                    doc.ocrTextCombined.lowercase().contains(trimmed)
            }
            folderOk && searchOk
        }
        HomeUiState(
            documents = filtered,
            allDocumentsCount = docs.size,
            folders = folders,
            selectedFolderFilter = filter,
            searchQuery = query,
            totalStorageBytes = repository.calculateStorageUsedBytes(docs)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HomeUiState()
    )

    // Scanner & Multi-page Editing State
    private val _scanMode = MutableStateFlow(ScanMode.DOCUMENT)
    val scanMode: StateFlow<ScanMode> = _scanMode.asStateFlow()

    private val _idFrontTempPath = MutableStateFlow<String?>(null)
    val idFrontTempPath: StateFlow<String?> = _idFrontTempPath.asStateFlow()

    private val _editingDocId = MutableStateFlow<String?>(null)
    val editingDocId: StateFlow<String?> = _editingDocId.asStateFlow()

    private val _editingSuggestedTitle = MutableStateFlow(repository.generateDefaultTitle())
    val editingSuggestedTitle: StateFlow<String> = _editingSuggestedTitle.asStateFlow()

    private val _editingFolderId = MutableStateFlow<String?>(null)
    val editingFolderId: StateFlow<String?> = _editingFolderId.asStateFlow()

    private val _draftPages = MutableStateFlow<List<EditablePage>>(emptyList())
    val draftPages: StateFlow<List<EditablePage>> = _draftPages.asStateFlow()

    private val _activePageIndex = MutableStateFlow(0)
    val activePageIndex: StateFlow<Int> = _activePageIndex.asStateFlow()

    private val _cropState = MutableStateFlow(CropState())
    val cropState: StateFlow<CropState> = _cropState.asStateFlow()

    private val _ocrModal = MutableStateFlow(OcrModalState())
    val ocrModal: StateFlow<OcrModalState> = _ocrModal.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _busyMessage = MutableStateFlow("")
    val busyMessage: StateFlow<String> = _busyMessage.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val draftStore = DraftStore(application)

    /** Properties of the saved document being edited, so re-saving keeps them. */
    private val _editingWasProtected = MutableStateFlow(false)
    val editingWasProtected: StateFlow<Boolean> = _editingWasProtected.asStateFlow()
    private val _editingWasJpg = MutableStateFlow(false)
    val editingWasJpg: StateFlow<Boolean> = _editingWasJpg.asStateFlow()

    private val _appUnlocked = MutableStateFlow(false)
    val appUnlocked: StateFlow<Boolean> = _appUnlocked.asStateFlow()
    private var stoppedAt = 0L

    init {
        viewModelScope.launch {
            repository.ensureDefaultFolders()
        }
        restoreDraft()
        viewModelScope.launch {
            _draftPages.collectLatest { pages ->
                if (pages.isEmpty()) {
                    draftStore.clear()
                } else {
                    val draft = Draft(
                        pages, _editingSuggestedTitle.value, _editingFolderId.value, _editingDocId.value,
                        _editingWasProtected.value, _editingWasJpg.value
                    )
                    withContext(Dispatchers.IO) { runCatching { draftStore.save(draft) } }
                }
            }
        }
    }

    private fun restoreDraft() {
        val draft = draftStore.load() ?: return
        _editingSuggestedTitle.value = draft.title
        _editingFolderId.value = draft.folderId
        _editingDocId.value = draft.editingDocId
        _editingWasProtected.value = draft.wasProtected
        _editingWasJpg.value = draft.wasJpg
        _draftPages.value = draft.pages
        _routeStack.value = listOf(AppRoute.Home, AppRoute.Editor)
        viewModelScope.launch {
            delay(700) // wait for the snackbar host to start listening
            _messages.emit("استُعيدت الصفحات غير المحفوظة")
        }
    }

    // --- App lock ---
    fun unlockApp() {
        _appUnlocked.value = true
    }

    fun onAppStopped() {
        stoppedAt = SystemClock.elapsedRealtime()
    }

    /** Short trips to the gallery or share sheet do not lock the app again. */
    fun onAppStarted() {
        if (stoppedAt != 0L && SystemClock.elapsedRealtime() - stoppedAt > 60_000L) {
            _appUnlocked.value = false
        }
        stoppedAt = 0L
    }

    fun setAppLockEnabled(enabled: Boolean) {
        _appUnlocked.value = true
        viewModelScope.launch { preferences.setAppLockEnabled(enabled) }
    }

    // --- User Preferences ---
    fun toggleDarkMode(currentlyDark: Boolean) {
        val next = !currentlyDark
        viewModelScope.launch {
            preferences.setDarkMode(next)
        }
    }

    fun setConfirmCropDefault(confirm: Boolean) {
        viewModelScope.launch {
            preferences.setConfirmCropDefault(confirm)
        }
    }

    fun setAutoCaptureDefault(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAutoCaptureEnabled(enabled)
        }
    }

    // --- Navigation ---
    private fun pushRoute(route: AppRoute) {
        _routeStack.update { it + route }
    }

    fun navigateBack() {
        _routeStack.update { stack ->
            if (stack.size > 1) stack.dropLast(1) else stack
        }
    }

    fun resetToHome() {
        _routeStack.value = listOf(AppRoute.Home)
        _idFrontTempPath.value = null
    }

    // --- Home Filters & Folders ---
    fun setFolderFilter(filter: String) {
        _selectedFolderFilter.value = filter
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun createFolder(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.createFolder(name)
            _messages.emit("تم إنشاء مجلد «${name.trim()}»")
        }
    }

    fun renameFolder(id: String, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.renameFolder(id, name)
            _messages.emit("تم تعديل اسم المجلد")
        }
    }

    fun deleteFolder(id: String) {
        viewModelScope.launch {
            if (_selectedFolderFilter.value == id) {
                _selectedFolderFilter.value = HomeUiState.FILTER_ALL
            }
            repository.deleteFolder(id)
            _messages.emit("تم حذف المجلد")
        }
    }

    // --- Document CRUD ---
    fun toggleFavorite(doc: DocumentEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(doc.id, doc.isFavorite)
        }
    }

    fun renameDocument(doc: DocumentEntity, newName: String) {
        viewModelScope.launch {
            repository.renameDocument(doc, newName)
            _messages.emit("تمت إعادة تسمية المستند")
        }
    }

    fun moveDocumentToFolder(doc: DocumentEntity, folderId: String?) {
        viewModelScope.launch {
            repository.moveToFolder(doc.id, folderId)
            _messages.emit("تم نقل المستند")
        }
    }

    fun deleteDocument(doc: DocumentEntity) {
        viewModelScope.launch {
            repository.deleteDocument(doc)
            if (currentRoute is AppRoute.Detail) {
                resetToHome()
            }
            _messages.emit("تم حذف المستند")
        }
    }

    fun observeDocument(docId: String) = repository.observeDocument(docId)
    fun observePages(docId: String) = repository.observePages(docId)

    fun openDocumentDetail(docId: String) {
        pushRoute(AppRoute.Detail(docId))
    }

    // --- Starting Scans ---
    fun startNewScan(mode: ScanMode = ScanMode.DOCUMENT) {
        _editingDocId.value = null
        _editingWasProtected.value = false
        _editingWasJpg.value = false
        _draftPages.value = emptyList()
        _activePageIndex.value = 0
        _scanMode.value = mode
        _idFrontTempPath.value = null
        _editingSuggestedTitle.value = repository.generateDefaultTitle(
            if (mode == ScanMode.ID_CARD) "هوية" else "مستند"
        )
        _editingFolderId.value = if (mode == ScanMode.ID_CARD) {
            "folder_ids"
        } else {
            _selectedFolderFilter.value.takeIf {
                it != HomeUiState.FILTER_ALL && it != HomeUiState.FILTER_FAVORITES
            }
        }
        pushRoute(AppRoute.Scanner)
    }

    fun openScannerToAddPage() {
        _scanMode.value = ScanMode.DOCUMENT
        _idFrontTempPath.value = null
        pushRoute(AppRoute.Scanner)
    }

    fun setScanMode(mode: ScanMode) {
        _scanMode.value = mode
        _idFrontTempPath.value = null
    }

    fun createNewWorkingFile(prefix: String = "scan"): File = repository.newWorkingFile(prefix)

    fun onPhotoCaptured(
        filePath: String,
        liveCorners: QuadCorners? = null,
        autoProcess: Boolean = true,
        confirmCrop: Boolean = true
    ) {
        viewModelScope.launch {
            setBusy(true, if (autoProcess && !confirmCrop) "جاري تحديد الحواف وتوضيح النص..." else "جاري تجهيز الصورة...")
            withContext(Dispatchers.IO) {
                DocumentProcessor.normalizeCapturedFile(filePath)
            }
            handleNewSourceImage(
                path = filePath,
                liveCorners = liveCorners,
                autoProcess = autoProcess && !confirmCrop
            )
            setBusy(false)
        }
    }

    fun onGalleryImagesImported(uris: List<Uri>, startNewDraft: Boolean) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            setBusy(true, "جاري استيراد الصور...")
            if (startNewDraft) {
                _editingDocId.value = null
                _editingWasProtected.value = false
                _editingWasJpg.value = false
                _draftPages.value = emptyList()
                _activePageIndex.value = 0
                _editingSuggestedTitle.value = repository.generateDefaultTitle("مستند")
                _editingFolderId.value = _selectedFolderFilter.value.takeIf {
                    it != HomeUiState.FILTER_ALL && it != HomeUiState.FILTER_FAVORITES
                }
            }

            if (uris.size == 1 && _scanMode.value != ScanMode.ID_CARD) {
                val dest = repository.newWorkingFile("gallery")
                val ok = withContext(Dispatchers.IO) {
                    DocumentProcessor.saveUriToFile(getApplication(), uris.first(), dest)
                }
                if (ok) {
                    handleNewSourceImage(dest.absolutePath, liveCorners = null, autoProcess = false)
                    setBusy(false)
                } else {
                    setBusy(false)
                    _messages.emit("تعذر استيراد الصورة المختارة")
                }
            } else if (_scanMode.value == ScanMode.ID_CARD && uris.size == 1) {
                val dest = repository.newWorkingFile("id")
                val ok = withContext(Dispatchers.IO) {
                    DocumentProcessor.saveUriToFile(getApplication(), uris.first(), dest)
                }
                setBusy(false)
                if (ok) handleNewSourceImage(dest.absolutePath)
            } else {
                // Multi-image batch import: auto-detect edges, perspective-crop, and auto-enhance
                val imported = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri ->
                        val orig = repository.newWorkingFile("orig")
                        if (!DocumentProcessor.saveUriToFile(getApplication(), uri, orig)) return@mapNotNull null
                        val bmp = DocumentProcessor.loadBitmapWithExif(orig.absolutePath, DocumentProcessor.MAX_WORKING_DIMENSION) ?: return@mapNotNull null

                        val detection = DocumentProcessor.detectDocumentWithResult(bmp)
                        val usedCorners = if (detection.isDetected && detection.confidence >= 0.42f) {
                            detection.corners
                        } else {
                            QuadCorners.FullFrame
                        }
                        val cropped = if (usedCorners != QuadCorners.FullFrame) {
                            DocumentProcessor.applyPerspectiveCrop(bmp, usedCorners).also {
                                if (it != bmp) bmp.recycle()
                            }
                        } else bmp

                        val cropFile = if (usedCorners != QuadCorners.FullFrame) {
                            repository.newWorkingFile("crop").also {
                                DocumentProcessor.saveBitmapJpeg(cropped, it, 92)
                            }
                        } else orig

                        val prefFilter = userPreferences.value.defaultFilter
                        val prefStrength = userPreferences.value.defaultEnhanceStrength
                        val disp = repository.newWorkingFile("disp")
                        val enhanced = DocumentProcessor.applyFilter(cropped, prefFilter, prefStrength)
                        if (enhanced != cropped) cropped.recycle()
                        DocumentProcessor.saveBitmapJpeg(enhanced, disp, 92)
                        enhanced.recycle()

                        EditablePage(
                            id = UUID.randomUUID().toString().take(8),
                            originalPath = orig.absolutePath,
                            croppedPath = cropFile.absolutePath,
                            displayPath = disp.absolutePath,
                            filter = prefFilter,
                            enhanceStrength = prefStrength,
                            corners = usedCorners
                        )
                    }
                }
                setBusy(false)
                if (imported.isNotEmpty()) {
                    _draftPages.update { it + imported }
                    _activePageIndex.value = (_draftPages.value.size - imported.size).coerceAtLeast(0)
                    _routeStack.value = listOf(AppRoute.Home, AppRoute.Editor)
                    _messages.emit("تم استيراد ${imported.size} صفحات وتحسينها تلقائيًا")
                } else {
                    _messages.emit("تعذر استيراد الصور")
                }
            }
        }
    }

    private suspend fun handleNewSourceImage(
        path: String,
        liveCorners: QuadCorners? = null,
        autoProcess: Boolean = false
    ) {
        if (_scanMode.value == ScanMode.ID_CARD) {
            val frontPath = _idFrontTempPath.value
            if (frontPath == null) {
                _idFrontTempPath.value = path
                _messages.emit("تم التقاط الوجه الأمامي! الآن التقط الوجه الخلفي")
            } else {
                setBusy(true, "جاري دمج وجهي البطاقة في صفحة واحدة...")
                val mergedPage = withContext(Dispatchers.IO) {
                    val frontBmp = DocumentProcessor.loadBitmapWithExif(frontPath, 1400)
                    val backBmp = DocumentProcessor.loadBitmapWithExif(path, 1400)
                    if (frontBmp == null || backBmp == null) {
                        frontBmp?.recycle(); backBmp?.recycle()
                        return@withContext null
                    }
                    val merged = DocumentProcessor.mergeIdCardFrontAndBack(frontBmp, backBmp)
                    frontBmp.recycle(); backBmp.recycle()

                    val origFile = repository.newWorkingFile("id_merged_orig")
                    val dispFile = repository.newWorkingFile("id_merged_disp")
                    DocumentProcessor.saveBitmapJpeg(merged, origFile, 92)
                    val enhanced = DocumentProcessor.applyFilter(merged, ScanFilter.ORIGINAL)
                    DocumentProcessor.saveBitmapJpeg(enhanced, dispFile, 92)
                    merged.recycle(); enhanced.recycle()

                    EditablePage(
                        id = UUID.randomUUID().toString().take(8),
                        originalPath = origFile.absolutePath,
                        croppedPath = origFile.absolutePath,
                        displayPath = dispFile.absolutePath,
                        filter = ScanFilter.ORIGINAL
                    )
                }
                _idFrontTempPath.value = null
                setBusy(false)
                if (mergedPage != null) {
                    _draftPages.update { it + mergedPage }
                    _activePageIndex.value = _draftPages.value.lastIndex
                    _routeStack.value = listOf(AppRoute.Home, AppRoute.Editor)
                    _messages.emit("تم دمج وجهي البطاقة في صفحة واحدة")
                } else {
                    _messages.emit("تعذر دمج صورتي البطاقة")
                }
            }
            return
        }

        // Standard document flow: high-precision photo edge detection (falling back to live locked corners)
        val detection = withContext(Dispatchers.IO) {
            val bmp = DocumentProcessor.loadBitmapWithExif(path, 1100)
            if (bmp != null) {
                val res = DocumentProcessor.detectDocumentWithResult(bmp)
                bmp.recycle()
                res
            } else null
        }

        val (selectedCorners, autoDetected) = when {
            detection != null && detection.isDetected && detection.confidence >= 0.42f ->
                detection.corners to true
            liveCorners != null ->
                liveCorners to true
            detection != null ->
                detection.corners to false
            else ->
                QuadCorners.DefaultInset to false
        }

        if (autoProcess && autoDetected) {
            setBusy(true, "جاري قص المستند وتوضيح النص تلقائيًا...")
            val processedPage = withContext(Dispatchers.IO) {
                val base = DocumentProcessor.loadBitmapWithExif(path, DocumentProcessor.MAX_WORKING_DIMENSION) ?: return@withContext null
                val cropped = DocumentProcessor.applyPerspectiveCrop(base, selectedCorners)
                if (cropped != base) base.recycle()

                val croppedFile = repository.newWorkingFile("crop")
                DocumentProcessor.saveBitmapJpeg(cropped, croppedFile, 92)

                val prefFilter = userPreferences.value.defaultFilter
                val prefStrength = userPreferences.value.defaultEnhanceStrength
                val enhanced = DocumentProcessor.applyFilter(cropped, prefFilter, prefStrength)
                cropped.recycle()
                val dispFile = repository.newWorkingFile("disp")
                DocumentProcessor.saveBitmapJpeg(enhanced, dispFile, 92)
                enhanced.recycle()

                EditablePage(
                    id = UUID.randomUUID().toString().take(8),
                    originalPath = path,
                    croppedPath = croppedFile.absolutePath,
                    displayPath = dispFile.absolutePath,
                    filter = prefFilter,
                    enhanceStrength = prefStrength,
                    rotationDegrees = 0,
                    corners = selectedCorners
                )
            }
            if (processedPage != null) {
                _draftPages.update { it + processedPage }
                _activePageIndex.value = _draftPages.value.lastIndex
                _routeStack.value = listOf(AppRoute.Home, AppRoute.Editor)
                _messages.emit("تم تحديد الحواف وتوضيح النص تلقائيًا")
                return
            }
        }

        _cropState.value = CropState(
            pageId = null,
            sourcePath = path,
            corners = selectedCorners,
            rotationDegrees = 0,
            isAutoDetected = autoDetected
        )
        pushRoute(AppRoute.Crop)
    }

    // --- Crop Screen Actions ---
    fun openCropForExistingPage(page: EditablePage) {
        viewModelScope.launch {
            // A signed page is cropped from the signed image so the signature is kept
            val cropSource = if (page.hasSignature) page.croppedPath else page.originalPath
            val rotation = if (page.hasSignature) 0 else page.cropRotation
            val detected = withContext(Dispatchers.IO) {
                if (!page.hasSignature && page.corners != QuadCorners.FullFrame) page.corners
                else {
                    val bmp = DocumentProcessor.loadBitmapWithExif(cropSource, 1100)
                    if (bmp != null) {
                        val upright = DocumentProcessor.rotateBitmap(bmp, rotation)
                        val result = DocumentProcessor.detectDocumentWithResult(upright)
                        if (upright != bmp) upright.recycle()
                        bmp.recycle()
                        if (result.isDetected) result.corners else QuadCorners.FullFrame
                    } else QuadCorners.DefaultInset
                }
            }
            _cropState.value = CropState(
                pageId = page.id,
                sourcePath = cropSource,
                corners = detected,
                rotationDegrees = rotation
            )
            pushRoute(AppRoute.Crop)
        }
    }

    fun updateCropCorners(corners: QuadCorners) {
        _cropState.update { it.copy(corners = corners) }
    }

    fun autoDetectCropCorners() {
        val state = _cropState.value
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val bmp = DocumentProcessor.loadBitmapWithExif(state.sourcePath, 1100) ?: return@withContext null
                val rotated = if (state.rotationDegrees % 360 != 0) {
                    DocumentProcessor.rotateBitmap(bmp, state.rotationDegrees).also { if (it != bmp) bmp.recycle() }
                } else bmp
                val res = DocumentProcessor.detectDocumentWithResult(rotated)
                rotated.recycle()
                res
            }
            if (result != null) {
                _cropState.update { it.copy(corners = result.corners, isAutoDetected = result.isDetected) }
                if (result.isDetected) {
                    _messages.emit("تم تحديد حواف الورقة تلقائيًا")
                } else {
                    _messages.emit("لم تتضح الحواف تلقائيًا، اضبط الدوائر يدويًا")
                }
            }
        }
    }

    fun resetCropToFullFrame() {
        _cropState.update { it.copy(corners = QuadCorners.FullFrame, isAutoDetected = false) }
    }

    fun rotateCropSource() {
        _cropState.update {
            // The selection turns together with the picture
            fun turn(p: NormalizedPoint) = NormalizedPoint(1f - p.y, p.x)
            val c = it.corners
            it.copy(
                rotationDegrees = (it.rotationDegrees + 90) % 360,
                corners = QuadCorners(turn(c.bottomLeft), turn(c.topLeft), turn(c.topRight), turn(c.bottomRight))
            )
        }
    }

    fun applyCropAndContinue() {
        val state = _cropState.value
        viewModelScope.launch {
            setBusy(true, "جاري قص المستند وتصحيح المنظور...")
            val existingPage = state.pageId?.let { id -> _draftPages.value.find { it.id == id } }
            val targetFilter = existingPage?.filter ?: userPreferences.value.defaultFilter
            val targetStrength = existingPage?.enhanceStrength ?: userPreferences.value.defaultEnhanceStrength

            val newPage = withContext(Dispatchers.IO) {
                val base = DocumentProcessor.loadBitmapWithExif(state.sourcePath, DocumentProcessor.MAX_WORKING_DIMENSION) ?: return@withContext null
                val rotated = if (state.rotationDegrees % 360 != 0) {
                    DocumentProcessor.rotateBitmap(base, state.rotationDegrees).also { if (it != base) base.recycle() }
                } else base

                val cropped = DocumentProcessor.applyPerspectiveCrop(rotated, state.corners)
                if (cropped != rotated) rotated.recycle()

                val croppedFile = repository.newWorkingFile("crop")
                DocumentProcessor.saveBitmapJpeg(cropped, croppedFile, 92)

                val pageRotation = existingPage?.rotationDegrees ?: 0
                val turned = DocumentProcessor.rotateBitmap(cropped, pageRotation)
                if (turned != cropped) cropped.recycle()
                val enhanced = DocumentProcessor.applyFilter(turned, targetFilter, targetStrength)
                turned.recycle()
                val dispFile = repository.newWorkingFile("disp")
                DocumentProcessor.saveBitmapJpeg(enhanced, dispFile, 92)
                enhanced.recycle()

                EditablePage(
                    id = existingPage?.id ?: UUID.randomUUID().toString().take(8),
                    // Keep the untouched photo when the crop source was the signed image
                    originalPath = if (existingPage?.hasSignature == true) existingPage.originalPath else state.sourcePath,
                    croppedPath = croppedFile.absolutePath,
                    displayPath = dispFile.absolutePath,
                    filter = targetFilter,
                    enhanceStrength = targetStrength,
                    rotationDegrees = pageRotation,
                    corners = state.corners,
                    cropRotation = state.rotationDegrees,
                    ocrText = existingPage?.ocrText.orEmpty(),
                    hasSignature = existingPage?.hasSignature == true
                )
            }
            setBusy(false)
            if (newPage == null) {
                _messages.emit("حدث خطأ أثناء معالجة الصورة")
                return@launch
            }

            if (existingPage != null) {
                _draftPages.update { list -> list.map { if (it.id == newPage.id) newPage else it } }
                navigateBack()
            } else {
                _draftPages.update { it + newPage }
                _activePageIndex.value = _draftPages.value.lastIndex
                _routeStack.value = listOf(AppRoute.Home, AppRoute.Editor)
            }
        }
    }

    // --- Editor Operations ---
    fun setActivePageIndex(index: Int) {
        val count = _draftPages.value.size
        if (count > 0) _activePageIndex.value = index.coerceIn(0, count - 1)
    }

    fun applyFilterToActivePage(filter: ScanFilter) {
        val page = _draftPages.value.getOrNull(_activePageIndex.value) ?: return
        if (page.filter == filter) return
        viewModelScope.launch {
            setBusy(true, "جاري تطبيق فلتر «${filter.arabicLabel}»...")
            val newDisp = repository.newWorkingFile("flt")
            val ok = repository.renderPageDisplay(
                sourcePath = page.croppedPath,
                destPath = newDisp.absolutePath,
                filter = filter,
                rotationDegrees = page.rotationDegrees,
                strength = page.enhanceStrength
            )
            setBusy(false)
            if (ok) {
                preferences.setDefaultFilter(filter)
                _draftPages.update { list ->
                    list.map {
                        if (it.id == page.id) it.copy(displayPath = newDisp.absolutePath, filter = filter)
                        else it
                    }
                }
            }
        }
    }

    fun applyEnhanceStrengthToActivePage(strength: EnhanceStrength) {
        val page = _draftPages.value.getOrNull(_activePageIndex.value) ?: return
        if (page.enhanceStrength == strength) return
        viewModelScope.launch {
            setBusy(true, "جاري ضبط وضوح النص (${strength.arabicLabel})...")
            val newDisp = repository.newWorkingFile("str")
            val ok = repository.renderPageDisplay(
                sourcePath = page.croppedPath,
                destPath = newDisp.absolutePath,
                filter = page.filter,
                rotationDegrees = page.rotationDegrees,
                strength = strength
            )
            setBusy(false)
            if (ok) {
                preferences.setDefaultEnhanceStrength(strength)
                _draftPages.update { list ->
                    list.map {
                        if (it.id == page.id) it.copy(displayPath = newDisp.absolutePath, enhanceStrength = strength)
                        else it
                    }
                }
            }
        }
    }

    fun rotateActivePage() {
        val page = _draftPages.value.getOrNull(_activePageIndex.value) ?: return
        val newRot = (page.rotationDegrees + 90) % 360
        viewModelScope.launch {
            setBusy(true, "جاري تدوير الصفحة...")
            val newDisp = repository.newWorkingFile("rot")
            val ok = repository.renderPageDisplay(
                sourcePath = page.croppedPath,
                destPath = newDisp.absolutePath,
                filter = page.filter,
                rotationDegrees = newRot,
                strength = page.enhanceStrength
            )
            setBusy(false)
            if (ok) {
                _draftPages.update { list ->
                    list.map {
                        if (it.id == page.id) it.copy(displayPath = newDisp.absolutePath, rotationDegrees = newRot)
                        else it
                    }
                }
            }
        }
    }

    fun movePage(fromIndex: Int, toIndex: Int) {
        val current = _draftPages.value.toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val moved = current.removeAt(fromIndex)
        current.add(toIndex, moved)
        _draftPages.value = current
        _activePageIndex.value = toIndex
    }

    fun deleteActivePage() {
        val list = _draftPages.value
        val idx = _activePageIndex.value
        if (idx !in list.indices) return
        val updated = list.toMutableList().also { it.removeAt(idx) }
        _draftPages.value = updated
        if (updated.isEmpty()) {
            resetToHome()
        } else {
            _activePageIndex.value = idx.coerceAtMost(updated.lastIndex)
        }
    }

    fun applySignatureToActivePage(
        signatureBitmap: Bitmap,
        normCenterX: Float,
        normCenterY: Float,
        widthFraction: Float
    ) {
        val page = _draftPages.value.getOrNull(_activePageIndex.value) ?: return
        viewModelScope.launch {
            setBusy(true, "جاري إضافة التوقيع...")
            val signedFile = repository.newWorkingFile("signed")
            val ok = withContext(Dispatchers.IO) {
                val base = DocumentProcessor.loadBitmapWithExif(page.displayPath, DocumentProcessor.MAX_WORKING_DIMENSION) ?: return@withContext false
                val composited = DocumentProcessor.compositeSignature(base, signatureBitmap, normCenterX, normCenterY, widthFraction)
                base.recycle()
                DocumentProcessor.saveBitmapJpeg(composited, signedFile, 92)
                composited.recycle()
                true
            }
            setBusy(false)
            if (ok) {
                _draftPages.update { list ->
                    list.map {
                        if (it.id == page.id) {
                            it.copy(
                                croppedPath = signedFile.absolutePath,
                                displayPath = signedFile.absolutePath,
                                filter = ScanFilter.ORIGINAL,
                                rotationDegrees = 0,
                                hasSignature = true
                            )
                        } else it
                    }
                }
                _messages.emit("تم إضافة التوقيع إلى الصفحة")
            }
        }
    }

    fun openExistingDocumentInEditor(doc: DocumentEntity) {
        viewModelScope.launch {
            setBusy(true, "جاري فتح الصفحات للتعديل...")
            val pageEntities = repository.getPages(doc.id)
            val editable = pageEntities.map { repository.createEditableCopy(it) }
            setBusy(false)
            if (editable.isEmpty()) {
                _messages.emit("لا توجد صفحات محفوظة لهذا المستند")
                return@launch
            }
            _editingDocId.value = doc.id
            _editingWasProtected.value = doc.isPasswordProtected
            _editingWasJpg.value = doc.format == ExportFormat.JPG.name
            _editingSuggestedTitle.value = doc.title
            _editingFolderId.value = doc.folderId
            _draftPages.value = editable
            _activePageIndex.value = 0
            pushRoute(AppRoute.Editor)
        }
    }

    // --- OCR ---
    fun runOcrOnActivePage() {
        val page = _draftPages.value.getOrNull(_activePageIndex.value) ?: return
        val enhanced = page.filter == ScanFilter.AUTO_ENHANCE ||
            page.filter == ScanFilter.CRISP_WHITE ||
            page.filter == ScanFilter.BLACK_AND_WHITE
        runOcr(
            imagePath = page.displayPath,
            targetPageId = page.id,
            targetDocId = null,
            alreadyEnhanced = enhanced
        )
    }

    fun runBatchOcrOnDraft() {
        val pages = _draftPages.value
        if (pages.isEmpty()) return
        viewModelScope.launch {
            val collectedSections = mutableListOf<String>()
            var updatedPages = pages
            var failedCount = 0

            pages.forEachIndexed { index, page ->
                setBusy(true, "جاري استخراج النص من صفحة ${index + 1} من ${pages.size}...")
                val enhanced = page.filter == ScanFilter.AUTO_ENHANCE ||
                    page.filter == ScanFilter.CRISP_WHITE ||
                    page.filter == ScanFilter.BLACK_AND_WHITE
                val result = ocrEngine.extractText(page.displayPath, alreadyEnhanced = enhanced)
                result.onSuccess { text ->
                    val cleaned = text.trim()
                    if (cleaned.isNotEmpty()) {
                        updatedPages = updatedPages.map {
                            if (it.id == page.id) it.copy(ocrText = cleaned) else it
                        }
                        collectedSections += "--- صفحة ${index + 1} ---\n$cleaned"
                    }
                }.onFailure {
                    failedCount++
                }
            }

            _draftPages.value = updatedPages
            setBusy(false)

            val combined = collectedSections.joinToString("\n\n")
            if (combined.isBlank() && failedCount == pages.size) {
                _ocrModal.value = OcrModalState(
                    visible = true,
                    isLoading = false,
                    error = "تعذر استخراج النص من الصفحات"
                )
            } else {
                _ocrModal.value = OcrModalState(
                    visible = true,
                    isLoading = false,
                    text = combined,
                    error = null
                )
            }
        }
    }

    fun runOcrOnSavedPage(docId: String, page: PageEntity) {
        val enhanced = page.filterName == ScanFilter.AUTO_ENHANCE.name ||
            page.filterName == ScanFilter.CRISP_WHITE.name ||
            page.filterName == ScanFilter.BLACK_AND_WHITE.name
        runOcr(
            imagePath = page.displayPath,
            targetPageId = page.id,
            targetDocId = docId,
            alreadyEnhanced = enhanced
        )
    }

    private fun runOcr(
        imagePath: String,
        targetPageId: String?,
        targetDocId: String?,
        alreadyEnhanced: Boolean
    ) {
        _ocrModal.value = OcrModalState(
            visible = true,
            isLoading = true,
            targetPageId = targetPageId,
            targetDocId = targetDocId
        )
        viewModelScope.launch {
            val result = ocrEngine.extractText(imagePath, alreadyEnhanced = alreadyEnhanced)
            result.onSuccess { text ->
                _ocrModal.update { it.copy(isLoading = false, text = text, error = null) }
                if (targetDocId != null && text.isNotBlank()) {
                    repository.updateDocumentOcr(targetDocId, targetPageId, text)
                } else if (targetPageId != null && text.isNotBlank()) {
                    _draftPages.update { list ->
                        list.map { if (it.id == targetPageId) it.copy(ocrText = text) else it }
                    }
                }
            }.onFailure { err ->
                _ocrModal.update {
                    it.copy(isLoading = false, error = err.message ?: "تعذر استخراج النص")
                }
            }
        }
    }

    fun updateOcrModalText(newText: String) {
        _ocrModal.update { it.copy(text = newText) }
    }

    fun dismissOcrModal() {
        val state = _ocrModal.value
        val text = state.text.trim()
        if (text.isNotEmpty()) {
            if (state.targetDocId != null) {
                viewModelScope.launch {
                    repository.updateDocumentOcr(state.targetDocId, state.targetPageId, text)
                }
            } else if (state.targetPageId != null) {
                _draftPages.update { list ->
                    list.map { if (it.id == state.targetPageId) it.copy(ocrText = text) else it }
                }
            }
        }
        _ocrModal.value = OcrModalState(visible = false)
    }

    // --- Saving & Exporting ---
    fun saveDraftDocument(
        title: String,
        format: ExportFormat,
        quality: PdfQuality,
        folderId: String?,
        password: String?,
        embedSearchableText: Boolean = true
    ) {
        if (_draftPages.value.isEmpty()) return
        viewModelScope.launch {
            preferences.setDefaultPdfQuality(quality)
            if (format == ExportFormat.PDF) {
                preferences.setSearchablePdfEnabled(embedSearchableText)
            }
            // A searchable PDF needs text for every page: recognise the missing ones now
            var failedOcr = 0
            val pages = if (format == ExportFormat.PDF && embedSearchableText) {
                _draftPages.value.mapIndexed { index, page ->
                    if (page.ocrText.isNotBlank()) page else {
                        setBusy(true, "جاري قراءة نص الصفحة ${index + 1} من ${_draftPages.value.size}...")
                        val text = ocrEngine.extractText(page.displayPath, alreadyEnhanced = page.filter != ScanFilter.ORIGINAL)
                            .onFailure { failedOcr++ }
                            .getOrDefault("")
                        page.copy(ocrText = text.trim())
                    }
                }
            } else _draftPages.value
            val label = if (!password.isNullOrBlank()) "جاري إنشاء وحماية ملف PDF..." else "جاري حفظ المستند..."
            setBusy(true, label)
            val result = repository.saveDocumentFromPages(
                existingDocId = _editingDocId.value,
                title = title,
                pages = pages,
                format = format,
                quality = quality,
                folderId = folderId,
                password = password,
                embedSearchableText = embedSearchableText
            )
            setBusy(false)
            result.onSuccess { savedDoc ->
                if (failedOcr > 0) _messages.emit("حُفظ الملف، وتعذرت قراءة نص $failedOcr من الصفحات")
                _draftPages.value = emptyList()
                _editingDocId.value = null
                _routeStack.value = listOf(AppRoute.Home, AppRoute.Detail(savedDoc.id))
                _messages.emit("تم حفظ «${savedDoc.title}» (${PdfExporter.formatFileSize(savedDoc.fileSizeBytes)})")
            }.onFailure { err ->
                _messages.emit(err.message ?: "حدث خطأ أثناء حفظ الملف")
            }
        }
    }

    fun navigateBackFromEditor() {
        if (_editingDocId.value != null && _routeStack.value.size > 1) {
            _draftPages.value = emptyList()
            _editingDocId.value = null
            navigateBack()
        } else {
            _draftPages.value = emptyList()
            resetToHome()
        }
    }

    suspend fun verifyPasswordForDocument(doc: DocumentEntity, password: String): Boolean {
        return PdfExporter.verifyPdfPassword(File(doc.filePath), password)
    }

    override fun onCleared() {
        super.onCleared()
        ocrEngine.release()
    }

    private fun setBusy(busy: Boolean, message: String = "") {
        _isBusy.value = busy
        _busyMessage.value = message
    }
}
