package com.example.ui.screens

import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.aspectRatio
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.FolderEntity
import com.example.model.ExportFormat
import com.example.model.PdfQuality
import com.example.processing.PdfExporter
import com.example.ui.OcrModalState
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.components.PastelBadge
import com.example.ui.theme.SnapAccent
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
import com.example.util.ShareUtils

/**
 * Save / Export Bottom Sheet supporting:
 * - Auto-named filename with date
 * - Format (PDF or JPG)
 * - PDF Compression / Quality selection with estimated size
 * - Optional 128-bit PDF password protection
 * - Folder categorization
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveDocumentSheet(
    suggestedTitle: String,
    pageCount: Int,
    folders: List<FolderEntity>,
    initialFolderId: String?,
    initialQuality: PdfQuality = PdfQuality.MEDIUM,
    initialSearchablePdf: Boolean = true,
    onDismiss: () -> Unit,
    onConfirmSave: (
        title: String,
        format: ExportFormat,
        quality: PdfQuality,
        folderId: String?,
        password: String?,
        embedSearchableText: Boolean
    ) -> Unit,
    wasProtected: Boolean,
    wasJpg: Boolean
) {
    var title by remember(suggestedTitle) { mutableStateOf(suggestedTitle) }
    var format by remember { mutableStateOf(if (wasJpg) ExportFormat.JPG else ExportFormat.PDF) }
    var quality by remember(initialQuality) { mutableStateOf(initialQuality) }
    var selectedFolderId by remember(initialFolderId) { mutableStateOf(initialFolderId) }
    var embedSearchableText by remember(initialSearchablePdf) { mutableStateOf(initialSearchablePdf) }
    var enablePassword by remember { mutableStateOf(wasProtected) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    val estBytes = remember(pageCount, quality, format) {
        if (format == ExportFormat.PDF) PdfExporter.estimatePdfSizeBytes(pageCount, quality)
        else PdfExporter.estimatePdfSizeBytes(pageCount, quality)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SnapSurface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.save_sheet_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = SnapTextPrimary
                )
                PastelBadge(
                    text = "≈ ${PdfExporter.formatFileSize(estBytes)}",
                    backgroundColor = SnapSecondaryContainer,
                    contentColor = SnapSecondaryDeep
                )
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.save_file_name)) },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SnapPrimary,
                    unfocusedBorderColor = SnapOutline,
                    focusedContainerColor = SnapBackground,
                    unfocusedContainerColor = SnapBackground
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_title_input")
            )

            // Format selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.save_format_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = SnapTextPrimary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FormatCard(
                        label = stringResource(R.string.save_format_pdf),
                        icon = Icons.Outlined.PictureAsPdf,
                        selected = format == ExportFormat.PDF,
                        onClick = { format = ExportFormat.PDF },
                        modifier = Modifier.weight(1f)
                    )
                    FormatCard(
                        label = stringResource(R.string.save_format_jpg),
                        icon = Icons.Rounded.Image,
                        selected = format == ExportFormat.JPG,
                        onClick = {
                            format = ExportFormat.JPG
                            enablePassword = false
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (format == ExportFormat.JPG && pageCount > 1) {
                Text(
                    text = "ستُحفظ الصفحات كلها كصور داخل ملف مضغوط (ZIP).",
                    style = MaterialTheme.typography.bodySmall,
                    color = SnapTextMuted
                )
            }
            if (wasProtected && enablePassword && password.isEmpty()) {
                Text(
                    text = "هذا المستند محمي: أدخل كلمة المرور من جديد، أو أوقف الحماية.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SnapAccentDeep
                )
            }

            // Quality / Compression selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.save_quality_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = SnapTextPrimary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PdfQuality.entries.forEach { q ->
                        val selected = quality == q
                        Surface(
                            onClick = { quality = q },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) SnapPrimaryContainer else SnapBackground,
                            border = BorderStroke(1.dp, if (selected) SnapPrimary else SnapOutline),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = q.arabicLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) SnapPrimaryDeep else SnapTextBody
                                )
                            }
                        }
                    }
                }
            }

            // Folder selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "المجلد",
                    style = MaterialTheme.typography.labelLarge,
                    color = SnapTextPrimary
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedFolderId == null,
                        onClick = { selectedFolderId = null },
                        label = { Text("بدون") },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SnapPrimaryContainer,
                            selectedLabelColor = SnapPrimaryDeep
                        ),
                        modifier = Modifier.height(48.dp)
                    )
                    folders.forEach { folder ->
                        FilterChip(
                            selected = selectedFolderId == folder.id,
                            onClick = { selectedFolderId = folder.id },
                            label = { Text(folder.name) },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SnapPrimaryContainer,
                                selectedLabelColor = SnapPrimaryDeep
                            ),
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }
            }

            // PDF Searchable OCR Text Layer
            if (format == ExportFormat.PDF) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (embedSearchableText) SnapSecondaryContainer else SnapBackground,
                    border = BorderStroke(1.dp, if (embedSearchableText) SnapSecondary else SnapOutline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.TextFields,
                                contentDescription = null,
                                tint = if (embedSearchableText) SnapSecondaryDeep else SnapTextMuted
                            )
                            Text(
                                text = stringResource(R.string.save_searchable_pdf),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = SnapTextPrimary
                            )
                        }
                        Switch(
                            checked = embedSearchableText,
                            onCheckedChange = { embedSearchableText = it },
                            colors = SwitchDefaults.colors(
                                checkedTrackColor = SnapSecondary,
                                checkedThumbColor = SnapSecondaryDeep
                            ),
                            modifier = Modifier.testTag("save_searchable_pdf_switch")
                        )
                    }
                }
            }

            // PDF Password Protection
            if (format == ExportFormat.PDF) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (enablePassword) SnapAccentContainer else SnapBackground,
                    border = BorderStroke(1.dp, if (enablePassword) SnapAccent else SnapOutline)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = if (enablePassword) SnapAccentDeep else SnapTextMuted
                                )
                                Text(
                                    text = stringResource(R.string.save_password_toggle),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = SnapTextPrimary
                                )
                            }
                            Switch(
                                checked = enablePassword,
                                onCheckedChange = { enablePassword = it },
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = SnapAccent,
                                    checkedThumbColor = SnapAccentDeep
                                )
                            )
                        }
                        if (enablePassword) {
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                placeholder = { Text(stringResource(R.string.save_password_hint)) },
                                singleLine = true,
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                trailingIcon = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                            contentDescription = "إظهار كلمة المرور",
                                            tint = SnapAccentDeep
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = SnapSurface,
                                    unfocusedContainerColor = SnapSurface,
                                    focusedBorderColor = SnapAccentDeep,
                                    unfocusedBorderColor = SnapAccent
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("save_password_input")
                            )
                        }
                    }
                }
            }

            val passwordValid = !enablePassword || password.length >= 4
            GradientPrimaryButton(
                text = if (format == ExportFormat.PDF) "حفظ ملف PDF" else "حفظ الصورة",
                icon = Icons.Rounded.Check,
                enabled = passwordValid,
                onClick = {
                    onConfirmSave(
                        title.trim(),
                        format,
                        quality,
                        selectedFolderId,
                        if (enablePassword && format == ExportFormat.PDF) password else null,
                        embedSearchableText && format == ExportFormat.PDF
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                testTag = "confirm_save_button"
            )
        }
    }
}

@Composable
private fun FormatCard(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) SnapPrimaryContainer else SnapBackground,
        border = BorderStroke(1.5.dp, if (selected) SnapPrimary else SnapOutline),
        modifier = modifier.height(54.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = if (selected) SnapPrimaryDeep else SnapTextMuted, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) SnapPrimaryDeep else SnapTextBody
            )
        }
    }
}

/**
 * Offline Arabic + English OCR result modal sheet with editable text and copy button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrResultSheet(
    state: OcrModalState,
    onTextChange: (String) -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.visible) return
    val context = LocalContext.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SnapSurface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.ocr_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = SnapTextPrimary
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = SnapTextMuted)
                }
            }

            when {
                state.isLoading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(color = SnapPrimaryDeep, trackColor = SnapPrimaryContainer)
                        Text(
                            text = stringResource(R.string.ocr_processing),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SnapTextBody,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                state.error != null -> {
                    Text(
                        text = state.error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SnapError,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                }
                state.text.isBlank() -> {
                    Text(
                        text = stringResource(R.string.ocr_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SnapTextMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp)
                    )
                }
                else -> {
                    OutlinedTextField(
                        value = state.text,
                        onValueChange = onTextChange,
                        shape = RoundedCornerShape(20.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = SnapBackground,
                            unfocusedContainerColor = SnapBackground,
                            focusedBorderColor = SnapPrimary,
                            unfocusedBorderColor = SnapOutline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 320.dp)
                            .testTag("ocr_result_text")
                    )
                    GradientPrimaryButton(
                        text = stringResource(R.string.action_copy),
                        icon = Icons.Outlined.ContentCopy,
                        onClick = { ShareUtils.copyTextToClipboard(context, state.text) },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "ocr_copy_button"
                    )
                }
            }
        }
    }
}

/**
 * Handwritten signature pad dialog that lets users draw their signature with finger,
 * choose ink color, pick position (bottom-right, bottom-left, center) & size, and composite
 * it cleanly onto the document page.
 */
@Composable
fun SignaturePadDialog(
    pagePath: String,
    onDismiss: () -> Unit,
    onApplySignature: (bitmap: Bitmap, normCenterX: Float, normCenterY: Float, widthFraction: Float) -> Unit
) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    val inkOptions = listOf(Color(0xFF283747), Color(0xFF1F5D99), Color(0xFF2D6B51))
    var selectedInkIndex by remember { mutableIntStateOf(0) }
    var position by remember { mutableStateOf(Offset(0.3f, 0.82f)) } // centre, as page fractions
    var sizeFraction by remember { mutableFloatStateOf(0.32f) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = SnapSurface,
            border = BorderStroke(1.dp, SnapOutline),
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Draw, contentDescription = null, tint = SnapPrimaryDeep)
                        Text(
                            text = stringResource(R.string.signature_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = SnapTextPrimary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = SnapTextMuted)
                    }
                }

                // Drawing Canvas
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset -> currentStroke = listOf(offset) },
                                onDrag = { change, _ ->
                                    change.consume()
                                    currentStroke = currentStroke + change.position
                                },
                                onDragEnd = {
                                    if (currentStroke.size > 1) strokes.add(currentStroke)
                                    currentStroke = emptyList()
                                },
                                onDragCancel = { currentStroke = emptyList() }
                            )
                        }
                        .testTag("signature_canvas")
                ) {
                    if (strokes.isEmpty() && currentStroke.isEmpty()) {
                        Text(
                            text = stringResource(R.string.signature_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SnapTextMuted,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val color = inkOptions[selectedInkIndex]
                        val strokeStyle = Stroke(width = 7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        (strokes + listOf(currentStroke)).forEach { pts ->
                            if (pts.size < 2) return@forEach
                            val p = Path().apply {
                                moveTo(pts.first().x, pts.first().y)
                                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                            }
                            drawPath(p, color = color, style = strokeStyle)
                        }
                    }
                }

                // Ink color + clear
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("اللون:", style = MaterialTheme.typography.labelMedium, color = SnapTextBody)
                        inkOptions.forEachIndexed { idx, color ->
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (selectedInkIndex == idx) SnapPrimaryContainer else Color.Transparent)
                                    .clickable { selectedInkIndex = idx }
                                    .padding(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(color)
                                )
                            }
                        }
                    }
                    TextButton(
                        onClick = { strokes.clear(); currentStroke = emptyList() },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = SnapError, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text(stringResource(R.string.action_clear), color = SnapError)
                    }
                }

                // Drag the signature to its place on the page
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("اسحب الإطار إلى مكان التوقيع:", style = MaterialTheme.typography.labelMedium, color = SnapTextBody)
                    SignaturePlacement(
                        pagePath = pagePath,
                        position = position,
                        widthFraction = sizeFraction,
                        aspect = signatureAspect(strokes),
                        color = inkOptions[selectedInkIndex],
                        onMove = { position = it }
                    )
                }

                // Size slider
                Column {
                    Text("حجم التوقيع", style = MaterialTheme.typography.labelMedium, color = SnapTextBody)
                    Slider(
                        value = sizeFraction,
                        onValueChange = { sizeFraction = it },
                        valueRange = 0.15f..0.6f,
                        colors = SliderDefaults.colors(
                            thumbColor = SnapPrimaryDeep,
                            activeTrackColor = SnapPrimary
                        )
                    )
                }

                GradientPrimaryButton(
                    text = "إدراج التوقيع",
                    icon = Icons.Rounded.Check,
                    enabled = strokes.isNotEmpty(),
                    onClick = {
                        val bmp = renderStrokesToBitmap(strokes.toList(), inkOptions[selectedInkIndex].toArgb())
                        onApplySignature(bmp, position.x, position.y, sizeFraction)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "apply_signature_button"
                )
            }
        }
    }
}

private const val INK_PADDING = 10f

private fun strokeBounds(strokes: List<List<Offset>>): androidx.compose.ui.geometry.Rect {
    val points = strokes.flatten()
    if (points.isEmpty()) return androidx.compose.ui.geometry.Rect(0f, 0f, 300f, 150f)
    return androidx.compose.ui.geometry.Rect(
        points.minOf { it.x } - INK_PADDING, points.minOf { it.y } - INK_PADDING,
        points.maxOf { it.x } + INK_PADDING, points.maxOf { it.y } + INK_PADDING
    )
}

private fun signatureAspect(strokes: List<List<Offset>>): Float {
    val b = strokeBounds(strokes)
    return b.height / b.width.coerceAtLeast(1f)
}

@Composable
private fun SignaturePlacement(
    pagePath: String,
    position: Offset,
    widthFraction: Float,
    aspect: Float,
    color: Color,
    onMove: (Offset) -> Unit
) {
    val page by androidx.compose.runtime.produceState<Bitmap?>(null, pagePath) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.example.processing.DocumentProcessor.loadBitmapWithExif(pagePath, 700)
        }
    }
    val bitmap = page ?: return
    val latestPosition by androidx.compose.runtime.rememberUpdatedState(position)
    val border = SnapPrimaryDeep
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val ratio = bitmap.width.toFloat() / bitmap.height

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(
            modifier = Modifier
                .heightIn(max = 260.dp)
                .aspectRatio(ratio, matchHeightConstraintsFirst = true)
                .pointerInput(pagePath) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        onMove(
                            Offset(
                                (latestPosition.x + drag.x / size.width).coerceIn(0f, 1f),
                                (latestPosition.y + drag.y / size.height).coerceIn(0f, 1f)
                            )
                        )
                    }
                }
        ) {
            drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
            val w = size.width * widthFraction
            val h = w * aspect
            val topLeft = Offset(position.x * size.width - w / 2, position.y * size.height - h / 2)
            drawRect(color.copy(alpha = 0.22f), topLeft, androidx.compose.ui.geometry.Size(w, h))
            drawRect(border, topLeft, androidx.compose.ui.geometry.Size(w, h), style = Stroke(width = 3f))
        }
    }
}

/** Renders only the drawn area, so the chosen size and place match the ink itself. */
private fun renderStrokesToBitmap(strokes: List<List<Offset>>, color: Int): Bitmap {
    val bounds = strokeBounds(strokes)
    val bmp = Bitmap.createBitmap(
        bounds.width.toInt().coerceAtLeast(20),
        bounds.height.toInt().coerceAtLeast(20),
        Bitmap.Config.ARGB_8888
    )
    val canvas = AndroidCanvas(bmp)
    canvas.translate(-bounds.left, -bounds.top)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = 9f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    strokes.forEach { pts ->
        if (pts.size < 2) return@forEach
        val path = AndroidPath().apply {
            moveTo(pts.first().x, pts.first().y)
            for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
        }
        canvas.drawPath(path, paint)
    }
    return bmp
}
