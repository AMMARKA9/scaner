package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.example.R
import com.example.data.FolderEntity
import com.example.model.EditablePage
import com.example.model.EnhanceStrength
import com.example.model.ExportFormat
import com.example.model.PdfQuality
import com.example.model.ScanFilter
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.components.PastelBadge
import com.example.ui.components.ToolActionPill
import com.example.ui.theme.SnapAccentContainer
import com.example.ui.theme.SnapAccentDeep
import com.example.ui.theme.SnapBackground
import com.example.ui.theme.SnapError
import com.example.ui.theme.SnapOutline
import com.example.ui.theme.SnapPrimary
import com.example.ui.theme.SnapPrimaryContainer
import com.example.ui.theme.SnapPrimaryDeep
import com.example.ui.theme.SnapSecondary
import com.example.ui.theme.SnapSecondaryContainer
import com.example.ui.theme.SnapSecondaryDeep
import com.example.ui.theme.SnapSurface
import com.example.ui.theme.SnapSurfaceSubtle
import com.example.ui.theme.SnapTextBody
import com.example.ui.theme.SnapTextMuted
import com.example.ui.theme.SnapTextPrimary
import java.io.File
import kotlin.math.roundToInt

@Composable
fun EditorScreen(
    pages: List<EditablePage>,
    activeIndex: Int,
    suggestedTitle: String,
    folders: List<FolderEntity>,
    initialFolderId: String?,
    initialPdfQuality: PdfQuality = PdfQuality.MEDIUM,
    initialSearchablePdf: Boolean = true,
    onSelectPage: (Int) -> Unit,
    onApplyFilter: (ScanFilter) -> Unit,
    onStrengthChange: (EnhanceStrength) -> Unit,
    onRotatePage: () -> Unit,
    onCropPage: (EditablePage) -> Unit,
    onDeletePage: () -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onAddPageFromCamera: () -> Unit,
    onImportMoreFromGallery: (List<android.net.Uri>) -> Unit,
    onRunOcr: () -> Unit,
    onBatchOcr: () -> Unit = {},
    onApplySignature: (Bitmap, Float, Float, Float) -> Unit,
    wasProtected: Boolean,
    wasJpg: Boolean,
    onSaveDocument: (String, ExportFormat, PdfQuality, String?, String?, Boolean) -> Unit,
    onBack: () -> Unit
) {

    var showSaveSheet by remember { mutableStateOf(false) }
    var showSignatureDialog by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showOriginalCompare by remember { mutableStateOf(false) }
    BackHandler { showDiscardDialog = true }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) onImportMoreFromGallery(uris)
    }

    val activePage = pages.getOrNull(activeIndex) ?: pages.firstOrNull()

    Scaffold(
        containerColor = SnapBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = { showDiscardDialog = true },
                    modifier = Modifier.testTag("editor_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "رجوع",
                        tint = SnapTextPrimary
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "تحرير المستند",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = SnapTextPrimary
                    )
                    PastelBadge(
                        text = "صفحة ${activeIndex + 1} من ${pages.size}",
                        backgroundColor = SnapPrimaryContainer,
                        contentColor = SnapPrimaryDeep
                    )
                }

                GradientPrimaryButton(
                    text = "حفظ",
                    icon = Icons.Rounded.Save,
                    onClick = { showSaveSheet = true },
                    height = 48.dp,
                    testTag = "editor_save_button"
                )
            }

            // Active page preview stage
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                if (activePage != null) {
                    val canCompare = activePage.filter != ScanFilter.ORIGINAL &&
                        activePage.croppedPath != activePage.displayPath &&
                        activePage.rotationDegrees == 0
                    val previewPath = if (showOriginalCompare && canCompare) activePage.croppedPath else activePage.displayPath

                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = SnapSurface,
                        border = BorderStroke(1.dp, SnapOutline),
                        shadowElevation = 3.dp,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = File(previewPath),
                                contentDescription = "معاينة الصفحة ${activeIndex + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(16.dp))
                            )

                            // Status pill (Enhanced / Original)
                            if (showOriginalCompare && canCompare) {
                                Surface(
                                    shape = CircleShape,
                                    color = SnapAccentContainer.copy(alpha = 0.96f),
                                    border = BorderStroke(1.dp, SnapAccentDeep.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 8.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.editor_showing_original),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = SnapAccentDeep,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                            } else if (activePage.filter == ScanFilter.AUTO_ENHANCE) {
                                Surface(
                                    shape = CircleShape,
                                    color = SnapSecondaryContainer.copy(alpha = 0.94f),
                                    border = BorderStroke(1.dp, SnapSecondary),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(top = 8.dp, start = 8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.AutoFixHigh,
                                            contentDescription = null,
                                            tint = SnapSecondaryDeep,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.editor_enhanced_badge),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = SnapSecondaryDeep
                                        )
                                    }
                                }
                            }

                            // Press-and-hold Before/After Compare Button
                            if (canCompare) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (showOriginalCompare) SnapPrimaryContainer else SnapSurface.copy(alpha = 0.92f),
                                    border = BorderStroke(1.dp, if (showOriginalCompare) SnapPrimary else SnapOutline),
                                    shadowElevation = 2.dp,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 4.dp, end = 4.dp)
                                        .height(48.dp)
                                        .pointerInput(activePage.id) {
                                            detectTapGestures(
                                                onPress = {
                                                    showOriginalCompare = true
                                                    tryAwaitRelease()
                                                    showOriginalCompare = false
                                                }
                                            )
                                        }
                                        .testTag("editor_compare_original_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Visibility,
                                            contentDescription = stringResource(R.string.editor_compare_original),
                                            tint = SnapPrimaryDeep,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.editor_compare_original),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = SnapPrimaryDeep
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Quick reorder arrows overlay when multi-page
                    if (pages.size > 1) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (activeIndex > 0) {
                                Surface(
                                    onClick = { onMovePage(activeIndex, activeIndex - 1) },
                                    shape = CircleShape,
                                    color = SnapSurface.copy(alpha = 0.94f),
                                    border = BorderStroke(1.dp, SnapOutline),
                                    shadowElevation = 2.dp
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.ChevronRight, contentDescription = "تحريك للأمام", tint = SnapPrimaryDeep, modifier = Modifier.size(18.dp))
                                        Text("تقديم", style = MaterialTheme.typography.labelSmall, color = SnapTextPrimary)
                                    }
                                }
                            }
                            if (activeIndex < pages.lastIndex) {
                                Surface(
                                    onClick = { onMovePage(activeIndex, activeIndex + 1) },
                                    shape = CircleShape,
                                    color = SnapSurface.copy(alpha = 0.94f),
                                    border = BorderStroke(1.dp, SnapOutline),
                                    shadowElevation = 2.dp
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("تأخير", style = MaterialTheme.typography.labelSmall, color = SnapTextPrimary)
                                        Icon(Icons.Rounded.ChevronLeft, contentDescription = "تحريك للخلف", tint = SnapPrimaryDeep, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom editor panel
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = SnapSurface,
                border = BorderStroke(1.dp, SnapOutline),
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(top = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Draggable Multi-Page Thumbnail Strip
                    DraggablePageStrip(
                        pages = pages,
                        activeIndex = activeIndex,
                        onSelectPage = onSelectPage,
                        onMovePage = onMovePage,
                        onAddCamera = onAddPageFromCamera,
                        onAddGallery = {
                            galleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )

                    // Filters selector row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ScanFilter.entries.forEach { filter ->
                            val selected = activePage?.filter == filter
                            Surface(
                                onClick = { onApplyFilter(filter) },
                                shape = CircleShape,
                                color = if (selected) SnapPrimaryContainer else SnapBackground,
                                border = BorderStroke(1.dp, if (selected) SnapPrimary else SnapOutline),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("filter_chip_${filter.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (filter == ScanFilter.AUTO_ENHANCE) {
                                        Icon(
                                            Icons.Outlined.AutoFixHigh,
                                            contentDescription = null,
                                            tint = if (selected) SnapPrimaryDeep else SnapTextMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Text(
                                        text = filter.arabicLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) SnapPrimaryDeep else SnapTextBody
                                    )
                                }
                            }
                        }
                    }

                    // Enhancement strength selector for AUTO_ENHANCE & CRISP_WHITE
                    if (activePage != null && (activePage.filter == ScanFilter.AUTO_ENHANCE || activePage.filter == ScanFilter.CRISP_WHITE)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.enhance_strength_label),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = SnapTextMuted
                            )
                            Surface(
                                shape = CircleShape,
                                color = SnapBackground,
                                border = BorderStroke(1.dp, SnapOutline),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    EnhanceStrength.entries.forEach { level ->
                                        val isLvl = activePage.enhanceStrength == level
                                        Surface(
                                            onClick = { onStrengthChange(level) },
                                            shape = CircleShape,
                                            color = if (isLvl) SnapSecondaryContainer else Color.Transparent,
                                            border = if (isLvl) BorderStroke(1.dp, SnapSecondary) else null,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("strength_${level.name.lowercase()}")
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = level.arabicLabel,
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = if (isLvl) FontWeight.Bold else FontWeight.Medium
                                                    ),
                                                    color = if (isLvl) SnapSecondaryDeep else SnapTextBody
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Page Tools Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ToolActionPill(
                            icon = Icons.Outlined.TextFields,
                            label = "استخراج نص",
                            onClick = onRunOcr,
                            containerColor = SnapSecondaryContainer,
                            contentColor = SnapSecondaryDeep,
                            borderColor = SnapSecondary,
                            testTag = "editor_ocr_button"
                        )
                        if (pages.size > 1) {
                            ToolActionPill(
                                icon = Icons.Outlined.TextFields,
                                label = stringResource(R.string.editor_batch_ocr),
                                onClick = onBatchOcr,
                                containerColor = SnapPrimaryContainer,
                                contentColor = SnapPrimaryDeep,
                                borderColor = SnapPrimary,
                                testTag = "editor_batch_ocr_button"
                            )
                        }
                        ToolActionPill(
                            icon = Icons.Outlined.Draw,
                            label = "توقيع",
                            onClick = { showSignatureDialog = true },
                            containerColor = SnapAccentContainer,
                            contentColor = SnapAccentDeep,
                            borderColor = SnapAccentDeep.copy(alpha = 0.25f),
                            testTag = "editor_sign_button"
                        )
                        ToolActionPill(
                            icon = Icons.AutoMirrored.Rounded.RotateRight,
                            label = "تدوير",
                            onClick = onRotatePage,
                            testTag = "editor_rotate_button"
                        )
                        ToolActionPill(
                            icon = Icons.Outlined.Crop,
                            label = "قص",
                            onClick = { activePage?.let(onCropPage) },
                            testTag = "editor_crop_button"
                        )
                        ToolActionPill(
                            icon = Icons.Outlined.DeleteOutline,
                            label = "حذف",
                            onClick = onDeletePage,
                            contentColor = SnapError,
                            testTag = "editor_delete_page_button"
                        )
                    }
                }
            }
        }
    }

    if (showSaveSheet) {
        SaveDocumentSheet(
            suggestedTitle = suggestedTitle,
            pageCount = pages.size,
            folders = folders,
            initialFolderId = initialFolderId,
            initialQuality = initialPdfQuality,
            initialSearchablePdf = initialSearchablePdf,
            wasProtected = wasProtected,
            wasJpg = wasJpg,
            onDismiss = { showSaveSheet = false },
            onConfirmSave = { title, format, quality, folderId, password, searchablePdf ->
                showSaveSheet = false
                onSaveDocument(title, format, quality, folderId, password, searchablePdf)
            }
        )
    }

    if (showSignatureDialog) {
        SignaturePadDialog(
            pagePath = activePage?.displayPath.orEmpty(),
            onDismiss = { showSignatureDialog = false },
            onApplySignature = { bmp, cx, cy, widthFrac ->
                showSignatureDialog = false
                onApplySignature(bmp, cx, cy, widthFrac)
            }
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            containerColor = SnapSurface,
            shape = RoundedCornerShape(24.dp),
            title = { Text("مغادرة التحرير؟", color = SnapTextPrimary) },
            text = { Text("الصفحات غير المحفوظة ستُلغى. هل تريد العودة إلى الشاشة الرئيسية؟", color = SnapTextBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardDialog = false
                        onBack()
                    }
                ) {
                    Text("مغادرة", color = SnapError, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text("البقاء", color = SnapPrimaryDeep, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun DraggablePageStrip(
    pages: List<EditablePage>,
    activeIndex: Int,
    onSelectPage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onAddCamera: () -> Unit,
    onAddGallery: () -> Unit
) {
    val density = LocalDensity.current
    val slotWidthPx = with(density) { 64.dp.toPx() }
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(80.dp)
    ) {
        itemsIndexed(pages, key = { _, p -> p.id }) { index, page ->
            val isDragging = draggingIndex == index
            val isSelected = index == activeIndex

            Box(
                modifier = Modifier
                    .zIndex(if (isDragging) 10f else 0f)
                    .offset {
                        IntOffset(if (isDragging) dragOffsetX.roundToInt() else 0, 0)
                    }
                    .width(54.dp)
                    .height(72.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SnapSurfaceSubtle)
                    .clickable { onSelectPage(index) }
                    .pointerInput(pages.size, index) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                draggingIndex = index
                                dragOffsetX = 0f
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                // Account for RTL horizontal axis
                                dragOffsetX += dragAmount.x
                                val threshold = slotWidthPx * 0.7f
                                if (dragOffsetX < -threshold && draggingIndex < pages.lastIndex) {
                                    onMovePage(draggingIndex, draggingIndex + 1)
                                    draggingIndex += 1
                                    dragOffsetX = 0f
                                } else if (dragOffsetX > threshold && draggingIndex > 0) {
                                    onMovePage(draggingIndex, draggingIndex - 1)
                                    draggingIndex -= 1
                                    dragOffsetX = 0f
                                }
                            },
                            onDragEnd = { draggingIndex = -1; dragOffsetX = 0f },
                            onDragCancel = { draggingIndex = -1; dragOffsetX = 0f }
                        )
                    }
            ) {
                AsyncImage(
                    model = File(page.displayPath),
                    contentDescription = "صفحة ${index + 1}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Transparent,
                    border = BorderStroke(
                        width = if (isSelected) 2.5.dp else 1.dp,
                        color = if (isSelected) SnapPrimaryDeep else SnapOutline
                    ),
                    modifier = Modifier.fillMaxSize()
                ) {}
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 4.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) SnapPrimaryDeep else SnapSurface.copy(alpha = 0.88f))
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (isSelected) Color.White else SnapTextPrimary
                    )
                }
            }
        }

        // Add Page via Camera
        item {
            Surface(
                onClick = onAddCamera,
                shape = RoundedCornerShape(14.dp),
                color = SnapPrimaryContainer,
                border = BorderStroke(1.dp, SnapPrimary),
                modifier = Modifier
                    .width(54.dp)
                    .height(72.dp)
                    .testTag("editor_add_camera_page")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.AddAPhoto, contentDescription = "إضافة صفحة بالكاميرا", tint = SnapPrimaryDeep, modifier = Modifier.size(22.dp))
                }
            }
        }

        // Add Page via Gallery
        item {
            Surface(
                onClick = onAddGallery,
                shape = RoundedCornerShape(14.dp),
                color = SnapSecondaryContainer,
                border = BorderStroke(1.dp, SnapSecondary),
                modifier = Modifier
                    .width(54.dp)
                    .height(72.dp)
                    .testTag("editor_add_gallery_page")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = "إضافة صفحة من المعرض", tint = SnapSecondaryDeep, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}
