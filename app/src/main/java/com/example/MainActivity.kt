package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AppRoute
import com.example.ui.SnapDocViewModel
import com.example.ui.LockScreen
import com.example.ui.isDeviceSecure
import com.example.ui.components.BusyOverlay
import com.example.ui.screens.CropScreen
import com.example.ui.screens.DocumentDetailScreen
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.OcrResultSheet
import com.example.ui.screens.ScannerScreen
import com.example.ui.theme.SnapBackground
import com.example.ui.theme.SnapDarkPalette
import com.example.ui.theme.SnapDocTheme
import com.example.ui.theme.SnapLightPalette
import com.example.ui.theme.SnapTextPrimary
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val lockViewModel: SnapDocViewModel by viewModels()

    override fun onStart() {
        super.onStart()
        lockViewModel.onAppStarted()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) lockViewModel.onAppStopped()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: SnapDocViewModel = viewModel()
            val prefs by vm.userPreferences.collectAsStateWithLifecycle()
            val dark = prefs.isDarkMode ?: isSystemInDarkTheme()
            val palette = if (dark) SnapDarkPalette else SnapLightPalette

            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) {
                        SystemBarStyle.dark(palette.background.toArgb())
                    } else {
                        SystemBarStyle.light(palette.background.toArgb(), palette.background.toArgb())
                    },
                    navigationBarStyle = if (dark) {
                        SystemBarStyle.dark(palette.surface.toArgb())
                    } else {
                        SystemBarStyle.light(palette.surface.toArgb(), palette.surface.toArgb())
                    }
                )
                onDispose {}
            }

            val unlocked by vm.appUnlocked.collectAsStateWithLifecycle()
            SnapDocTheme(darkTheme = dark) {
                when {
                    // Show nothing until the lock setting has been read
                    !prefs.loaded -> Unit
                    prefs.appLockEnabled && !unlocked -> LockScreen(onUnlocked = { vm.unlockApp() })
                    else -> SnapDocRoot(vm = vm, isDark = dark)
                }
            }
        }
    }
}

@Composable
private fun SnapDocRoot(vm: SnapDocViewModel, isDark: Boolean) {
    val wasProtected by vm.editingWasProtected.collectAsStateWithLifecycle()
    val wasJpg by vm.editingWasJpg.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val routeStack by vm.routeStack.collectAsStateWithLifecycle()
    val currentRoute = routeStack.lastOrNull() ?: AppRoute.Home

    val homeState by vm.homeState.collectAsStateWithLifecycle()
    val prefs by vm.userPreferences.collectAsStateWithLifecycle()
    val scanMode by vm.scanMode.collectAsStateWithLifecycle()
    val idFrontPath by vm.idFrontTempPath.collectAsStateWithLifecycle()
    val draftPages by vm.draftPages.collectAsStateWithLifecycle()
    val activePageIndex by vm.activePageIndex.collectAsStateWithLifecycle()
    val suggestedTitle by vm.editingSuggestedTitle.collectAsStateWithLifecycle()
    val editingFolderId by vm.editingFolderId.collectAsStateWithLifecycle()
    val cropState by vm.cropState.collectAsStateWithLifecycle()
    val ocrModal by vm.ocrModal.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()
    val busyMessage by vm.busyMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        vm.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = currentRoute,
            transitionSpec = {
                (fadeIn(tween(220)) + slideInHorizontally(tween(240)) { it / 14 }) togetherWith
                    (fadeOut(tween(180)) + slideOutHorizontally(tween(220)) { -it / 14 })
            },
            label = "snapdoc_route_transition"
        ) { route ->
            when (route) {
                is AppRoute.Home -> {
                    HomeScreen(
                        state = homeState,
                        isDarkMode = isDark,
                        onToggleDarkMode = { vm.toggleDarkMode(isDark) },
                        appLockEnabled = prefs.appLockEnabled,
                        onAppLockChange = { enabled ->
                            if (enabled && !isDeviceSecure(context)) {
                                scope.launch { snackbarHostState.showSnackbar("فعّل قفل الشاشة في هاتفك أولاً") }
                            } else vm.setAppLockEnabled(enabled)
                        },
                        onRenameFolder = { id, name -> vm.renameFolder(id, name) },
                        onStartScan = { mode -> vm.startNewScan(mode) },
                        onImportGallery = { uris -> vm.onGalleryImagesImported(uris, startNewDraft = true) },
                        onOpenDocument = { doc -> vm.openDocumentDetail(doc.id) },
                        onToggleFavorite = { doc -> vm.toggleFavorite(doc) },
                        onRenameDocument = { doc, name -> vm.renameDocument(doc, name) },
                        onMoveToFolder = { doc, folderId -> vm.moveDocumentToFolder(doc, folderId) },
                        onDeleteDocument = { doc -> vm.deleteDocument(doc) },
                        onSelectFilter = { filter -> vm.setFolderFilter(filter) },
                        onSearchChange = { query -> vm.setSearchQuery(query) },
                        onCreateFolder = { name -> vm.createFolder(name) },
                        onDeleteFolder = { id -> vm.deleteFolder(id) },
                        onNotify = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )
                }

                is AppRoute.Scanner -> {
                    ScannerScreen(
                        scanMode = scanMode,
                        hasIdFrontCaptured = idFrontPath != null,
                        capturedCount = draftPages.size,
                        initialConfirmCrop = prefs.confirmCropDefault,
                        initialAutoCapture = prefs.autoCaptureEnabled,
                        onConfirmCropChanged = { vm.setConfirmCropDefault(it) },
                        onAutoCaptureChanged = { vm.setAutoCaptureDefault(it) },
                        onModeChange = { mode -> vm.setScanMode(mode) },
                        onCreateCaptureFile = { vm.createNewWorkingFile("cam") },
                        onPhotoCaptured = { path, liveCorners, autoProcess, confirmCrop ->
                            vm.onPhotoCaptured(path, liveCorners, autoProcess, confirmCrop)
                        },
                        onGalleryPicked = { uris -> vm.onGalleryImagesImported(uris, startNewDraft = draftPages.isEmpty()) },
                        onContinueToEditor = { vm.navigateBack() },
                        onBack = { vm.navigateBack() },
                        onError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )
                }

                is AppRoute.Crop -> {
                    CropScreen(
                        cropState = cropState,
                        onCornersChange = { corners -> vm.updateCropCorners(corners) },
                        onAutoDetect = { vm.autoDetectCropCorners() },
                        onFullFrame = { vm.resetCropToFullFrame() },
                        onRotate = { vm.rotateCropSource() },
                        onApply = { vm.applyCropAndContinue() },
                        onBack = { vm.navigateBack() }
                    )
                }

                is AppRoute.Editor -> {
                    EditorScreen(
                        pages = draftPages,
                        activeIndex = activePageIndex,
                        suggestedTitle = suggestedTitle,
                        folders = homeState.folders,
                        initialFolderId = editingFolderId,
                        initialPdfQuality = prefs.defaultPdfQuality,
                        initialSearchablePdf = prefs.searchablePdfEnabled,
                        onSelectPage = { idx -> vm.setActivePageIndex(idx) },
                        onApplyFilter = { filter -> vm.applyFilterToActivePage(filter) },
                        onStrengthChange = { level -> vm.applyEnhanceStrengthToActivePage(level) },
                        onRotatePage = { vm.rotateActivePage() },
                        onCropPage = { page -> vm.openCropForExistingPage(page) },
                        onDeletePage = { vm.deleteActivePage() },
                        onMovePage = { from, to -> vm.movePage(from, to) },
                        onAddPageFromCamera = { vm.openScannerToAddPage() },
                        onImportMoreFromGallery = { uris -> vm.onGalleryImagesImported(uris, startNewDraft = false) },
                        onRunOcr = { vm.runOcrOnActivePage() },
                        onBatchOcr = { vm.runBatchOcrOnDraft() },
                        onApplySignature = { bmp, cx, cy, wf -> vm.applySignatureToActivePage(bmp, cx, cy, wf) },
                        wasProtected = wasProtected,
                        wasJpg = wasJpg,
                        onSaveDocument = { title, fmt, qual, fid, pwd, searchable ->
                            vm.saveDraftDocument(title, fmt, qual, fid, pwd, searchable)
                        },
                        onBack = { vm.navigateBackFromEditor() }
                    )
                }

                is AppRoute.Detail -> {
                    val doc by vm.observeDocument(route.documentId).collectAsStateWithLifecycle(initialValue = null)
                    val pages by vm.observePages(route.documentId).collectAsStateWithLifecycle(initialValue = emptyList())
                    DocumentDetailScreen(
                        document = doc,
                        pages = pages,
                        onVerifyPassword = { d, pwd -> vm.verifyPasswordForDocument(d, pwd) },
                        onEditDocument = { d -> vm.openExistingDocumentInEditor(d) },
                        onRunOcrOnPage = { docId, page -> vm.runOcrOnSavedPage(docId, page) },
                        onToggleFavorite = { d -> vm.toggleFavorite(d) },
                        onRenameDocument = { d, name -> vm.renameDocument(d, name) },
                        onDeleteDocument = { d -> vm.deleteDocument(d) },
                        onBack = { vm.resetToHome() },
                        onNotify = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )
                }
            }
        }

        // Global OCR Modal Sheet
        OcrResultSheet(
            state = ocrModal,
            onTextChange = { vm.updateOcrModalText(it) },
            onDismiss = { vm.dismissOcrModal() }
        )

        // Global Soft Busy Overlay
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            BusyOverlay(visible = isBusy, message = busyMessage)
        }

        // Soft pastel SnackbarHost
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp, vertical = 20.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                shape = RoundedCornerShape(20.dp),
                containerColor = SnapTextPrimary,
                contentColor = SnapBackground
            )
        }
    }
}
