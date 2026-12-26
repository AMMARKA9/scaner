package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.DocumentEntity
import com.example.data.PageEntity
import com.example.processing.PdfExporter
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.components.PastelBadge
import com.example.ui.components.ToolActionPill
import com.example.ui.theme.SnapAccent
import com.example.ui.theme.SnapAccentContainer
import com.example.ui.theme.SnapAccentDeep
import com.example.ui.theme.SnapBackground
import com.example.ui.theme.SnapError
import com.example.ui.theme.SnapOutline
import com.example.ui.theme.SnapPrimaryContainer
import com.example.ui.theme.SnapPrimaryDeep
import com.example.ui.theme.SnapSecondary
import com.example.ui.theme.SnapSecondaryContainer
import com.example.ui.theme.SnapSecondaryDeep
import com.example.ui.theme.SnapSurface
import com.example.ui.theme.SnapTextBody
import com.example.ui.theme.SnapTextMuted
import com.example.ui.theme.SnapTextPrimary
import com.example.util.ShareUtils
import java.io.File

@Composable
fun DocumentDetailScreen(
    document: DocumentEntity?,
    pages: List<PageEntity>,
    onVerifyPassword: suspend (DocumentEntity, String) -> Boolean,
    onEditDocument: (DocumentEntity) -> Unit,
    onRunOcrOnPage: (String, PageEntity) -> Unit,
    onToggleFavorite: (DocumentEntity) -> Unit,
    onRenameDocument: (DocumentEntity, String) -> Unit,
    onDeleteDocument: (DocumentEntity) -> Unit,
    onBack: () -> Unit,
    onNotify: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    if (document == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SnapBackground),
            contentAlignment = Alignment.Center
        ) {
            Text("المستند غير موجود", color = SnapTextMuted)
        }
        return
    }

    var unlocked by remember(document.id, document.isPasswordProtected) {
        mutableStateOf(!document.isPasswordProtected)
    }
    var passwordInput by remember { mutableStateOf("") }
    var wrongPassword by remember { mutableStateOf(false) }

    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val saveToDriveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri != null) {
            val ok = ShareUtils.copyFileToSafUri(context, document.filePath, uri)
            onNotify(if (ok) "تم حفظ الملف بنجاح" else "تعذر حفظ الملف")
        }
    }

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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "رجوع",
                        tint = SnapTextPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = document.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = SnapTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${ShareUtils.formatArabicDate(document.updatedAt)} • ${PdfExporter.formatFileSize(document.fileSizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = SnapTextMuted
                    )
                }
                IconButton(onClick = { onToggleFavorite(document) }) {
                    Icon(
                        imageVector = if (document.isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "مفضلة",
                        tint = if (document.isFavorite) Color(0xFFE58C7E) else SnapTextMuted
                    )
                }
                IconButton(onClick = { showRenameDialog = true }) {
                    Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = "إعادة تسمية", tint = SnapTextBody)
                }
            }

            if (!unlocked) {
                // Soft pastel password unlock screen
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(SnapAccentContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = SnapAccentDeep,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = stringResource(R.string.password_prompt_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = SnapTextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    val scope = rememberCoroutineScope()
                    var checkingPassword by remember { mutableStateOf(false) }
                    val submitPassword: () -> Unit = {
                        if (!checkingPassword && passwordInput.isNotEmpty()) {
                            checkingPassword = true
                            wrongPassword = false
                            scope.launch {
                                val ok = onVerifyPassword(document, passwordInput)
                                checkingPassword = false
                                if (ok) unlocked = true else wrongPassword = true
                            }
                        }
                    }

                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it; wrongPassword = false },
                        placeholder = { Text("كلمة المرور") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitPassword() }),
                        isError = wrongPassword,
                        supportingText = if (wrongPassword) {
                            { Text(stringResource(R.string.password_prompt_wrong), color = SnapError) }
                        } else null,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    GradientPrimaryButton(
                        text = if (checkingPassword) "جاري التحقق..." else stringResource(R.string.action_unlock),
                        enabled = !checkingPassword && passwordInput.isNotEmpty(),
                        onClick = submitPassword,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                // Unlocked swipeable page viewer
                val pagerState = rememberPagerState(pageCount = { pages.size.coerceAtLeast(1) })
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    HorizontalPager(
                        state = pagerState,
                        key = { idx -> pages.getOrNull(idx)?.id ?: "fallback_$idx" },
                        modifier = Modifier.fillMaxSize()
                    ) { pageIdx ->
                        val page = pages.getOrNull(pageIdx)
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = SnapSurface,
                            border = BorderStroke(1.dp, SnapOutline),
                            shadowElevation = 3.dp,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 4.dp)
                        ) {
                            AsyncImage(
                                model = File(page?.displayPath ?: document.thumbnailPath),
                                contentDescription = "صفحة ${pageIdx + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(10.dp)
                                    .clip(RoundedCornerShape(16.dp))
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PastelBadge(
                            text = "${pagerState.currentPage + 1} / ${pages.size.coerceAtLeast(1)}",
                            backgroundColor = SnapSurface.copy(alpha = 0.94f),
                            contentColor = SnapTextPrimary
                        )
                        if (document.isPasswordProtected) {
                            PastelBadge(
                                text = "محمي",
                                backgroundColor = SnapAccentContainer,
                                contentColor = SnapAccentDeep,
                                icon = Icons.Outlined.Lock
                            )
                        }
                    }
                }

                // Bottom Action Dock
                Surface(
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = SnapSurface,
                    border = BorderStroke(1.dp, SnapOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ToolActionPill(
                                icon = Icons.Outlined.Share,
                                label = "مشاركة",
                                onClick = { ShareUtils.shareDocument(context, document) },
                                containerColor = SnapPrimaryContainer,
                                contentColor = SnapPrimaryDeep,
                                borderColor = SnapPrimaryDeep.copy(alpha = 0.25f),
                                testTag = "detail_share_button"
                            )
                            ToolActionPill(
                                icon = Icons.Outlined.CloudUpload,
                                label = "حفظ في Drive",
                                onClick = {
                                    val ext = java.io.File(document.filePath).extension
                                    saveToDriveLauncher.launch("${document.title}.$ext")
                                },
                                containerColor = SnapSecondaryContainer,
                                contentColor = SnapSecondaryDeep,
                                borderColor = SnapSecondary,
                                testTag = "detail_drive_button"
                            )
                            ToolActionPill(
                                icon = Icons.Outlined.TextFields,
                                label = "استخراج النص",
                                onClick = {
                                    val p = pages.getOrNull(pagerState.currentPage)
                                    if (p != null) onRunOcrOnPage(document.id, p)
                                },
                                testTag = "detail_ocr_button"
                            )
                            ToolActionPill(
                                icon = Icons.Outlined.Edit,
                                label = "تعديل",
                                onClick = { onEditDocument(document) },
                                testTag = "detail_edit_button"
                            )
                            ToolActionPill(
                                icon = Icons.Outlined.OpenInNew,
                                label = "فتح",
                                onClick = { ShareUtils.openDocumentExternally(context, document) }
                            )
                            ToolActionPill(
                                icon = Icons.Outlined.DeleteOutline,
                                label = "حذف",
                                onClick = { showDeleteDialog = true },
                                contentColor = SnapError,
                                testTag = "detail_delete_button"
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        var newName by remember(document.title) { mutableStateOf(document.title) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = SnapSurface,
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.action_rename), color = SnapTextPrimary) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameDocument(document, newName)
                        showRenameDialog = false
                    }
                ) {
                    Text(stringResource(R.string.action_save), color = SnapPrimaryDeep, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = SnapTextMuted)
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = SnapSurface,
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.delete_confirm_title), color = SnapTextPrimary) },
            text = { Text("«${document.title}»\n${stringResource(R.string.delete_confirm_body)}", color = SnapTextBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDeleteDocument(document)
                    }
                ) {
                    Text(stringResource(R.string.action_delete), color = SnapError, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = SnapTextMuted)
                }
            }
        )
    }
}
