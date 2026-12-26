package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.DocumentEntity
import com.example.data.FolderEntity
import com.example.model.ScanMode
import com.example.processing.PdfExporter
import com.example.ui.HomeUiState
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.components.GradientScanFab
import com.example.ui.components.PastelBadge
import com.example.ui.theme.SnapAccent
import com.example.ui.theme.SnapAccentContainer
import com.example.ui.theme.SnapAccentDeep
import com.example.ui.theme.SnapBackground
import com.example.ui.theme.SnapError
import com.example.ui.theme.SnapGradientBrush
import com.example.ui.theme.SnapOutline
import com.example.ui.theme.SnapOutlineSoft
import com.example.ui.theme.SnapPrimary
import com.example.ui.theme.SnapPrimaryContainer
import com.example.ui.theme.SnapPrimaryDeep
import com.example.ui.theme.SnapSecondary
import com.example.ui.theme.SnapSecondaryContainer
import com.example.ui.theme.SnapSecondaryDeep
import com.example.ui.theme.SnapSoftHeaderBrush
import com.example.ui.theme.SnapSurface
import com.example.ui.theme.SnapSurfaceSubtle
import com.example.ui.theme.SnapTextBody
import com.example.ui.theme.SnapTextMuted
import com.example.ui.theme.SnapTextPrimary
import com.example.util.ShareUtils
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    onStartScan: (ScanMode) -> Unit,
    onImportGallery: (List<android.net.Uri>) -> Unit,
    onOpenDocument: (DocumentEntity) -> Unit,
    onToggleFavorite: (DocumentEntity) -> Unit,
    onRenameDocument: (DocumentEntity, String) -> Unit,
    onMoveToFolder: (DocumentEntity, String?) -> Unit,
    onDeleteDocument: (DocumentEntity) -> Unit,
    onSelectFilter: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    isDarkMode: Boolean,
    onToggleDarkMode: () -> Unit,
    onNotify: (String) -> Unit,
    appLockEnabled: Boolean,
    onAppLockChange: (Boolean) -> Unit,
    onRenameFolder: (String, String) -> Unit
) {
    val context = LocalContext.current
    var searchExpanded by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var moveTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showManageFoldersSheet by remember { mutableStateOf(false) }
    var folderToRename by remember { mutableStateOf<com.example.data.FolderEntity?>(null) }
    var pendingSaveDriveDoc by remember { mutableStateOf<DocumentEntity?>(null) }

    // Zero-permission Android Photo Picker
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 12)
    ) { uris ->
        if (uris.isNotEmpty()) onImportGallery(uris)
    }

    // Save to Google Drive / Files via SAF
    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destUri ->
        val doc = pendingSaveDriveDoc
        pendingSaveDriveDoc = null
        if (destUri != null && doc != null) {
            val ok = ShareUtils.copyFileToSafUri(context, doc.filePath, destUri)
            onNotify(if (ok) "تم حفظ الملف بنجاح" else "تعذر حفظ الملف")
        }
    }

    Scaffold(
        containerColor = SnapBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        floatingActionButton = {
            GradientScanFab(
                text = stringResource(R.string.action_scan),
                icon = Icons.Rounded.DocumentScanner,
                onClick = { onStartScan(ScanMode.DOCUMENT) },
                modifier = Modifier.navigationBarsPadding(),
                testTag = "home_scan_fab"
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(SnapSoftHeaderBrush)
                .padding(innerPadding)
        ) {
            val isWide = maxWidth >= 680.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 960.dp)
                    .align(Alignment.TopCenter)
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(SnapGradientBrush),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DocumentScanner,
                                contentDescription = "SnapDoc",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                color = SnapTextPrimary
                            )
                            Text(
                                text = stringResource(R.string.tagline),
                                style = MaterialTheme.typography.bodySmall,
                                color = SnapTextMuted
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = onToggleDarkMode,
                            modifier = Modifier.testTag("home_theme_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (isDarkMode) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                contentDescription = stringResource(
                                    if (isDarkMode) R.string.theme_toggle_light else R.string.theme_toggle_dark
                                ),
                                tint = SnapPrimaryDeep
                            )
                        }
                        IconButton(
                            onClick = {
                                searchExpanded = !searchExpanded
                                if (!searchExpanded) onSearchChange("")
                            },
                            modifier = Modifier.testTag("home_search_button")
                        ) {
                            Icon(
                                imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Outlined.Search,
                                contentDescription = "بحث",
                                tint = SnapTextBody
                            )
                        }
                        IconButton(
                            onClick = { showManageFoldersSheet = true },
                            modifier = Modifier.testTag("home_folders_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOpen,
                                contentDescription = "إدارة المجلدات",
                                tint = SnapTextBody
                            )
                        }
                    }
                }

                // Expandable search bar
                AnimatedVisibility(
                    visible = searchExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = {
                            Text(stringResource(R.string.search_hint), color = SnapTextMuted)
                        },
                        leadingIcon = {
                            Icon(Icons.Outlined.Search, contentDescription = null, tint = SnapPrimaryDeep)
                        },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "مسح البحث", tint = SnapTextMuted)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = SnapSurface,
                            unfocusedContainerColor = SnapSurface,
                            focusedBorderColor = SnapPrimary,
                            unfocusedBorderColor = SnapOutline,
                            focusedTextColor = SnapTextPrimary,
                            unfocusedTextColor = SnapTextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 12.dp)
                            .testTag("home_search_input")
                    )
                }

                // Quick Actions Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    QuickActionCard(
                        title = "بطاقة هوية",
                        subtitle = "وجهان في صفحة",
                        icon = Icons.Outlined.Badge,
                        containerColor = SnapSecondaryContainer,
                        iconBg = SnapSecondary,
                        accentColor = SnapSecondaryDeep,
                        onClick = { onStartScan(ScanMode.ID_CARD) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_id_card_button")
                    )
                    QuickActionCard(
                        title = "استيراد صورة",
                        subtitle = "من المعرض",
                        icon = Icons.Outlined.PhotoLibrary,
                        containerColor = SnapAccentContainer,
                        iconBg = SnapAccent,
                        accentColor = SnapAccentDeep,
                        onClick = {
                            galleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_gallery_button")
                    )
                }

                // Folder Filter Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SnapFolderChip(
                        label = stringResource(R.string.folder_all),
                        selected = state.selectedFolderFilter == HomeUiState.FILTER_ALL,
                        onClick = { onSelectFilter(HomeUiState.FILTER_ALL) }
                    )
                    SnapFolderChip(
                        label = stringResource(R.string.folder_favorites),
                        selected = state.selectedFolderFilter == HomeUiState.FILTER_FAVORITES,
                        icon = Icons.Rounded.Favorite,
                        onClick = { onSelectFilter(HomeUiState.FILTER_FAVORITES) }
                    )
                    state.folders.forEach { folder ->
                        SnapFolderChip(
                            label = folder.name,
                            selected = state.selectedFolderFilter == folder.id,
                            onClick = { onSelectFilter(folder.id) }
                        )
                    }
                    Surface(
                        onClick = { showNewFolderDialog = true },
                        shape = CircleShape,
                        color = SnapSurfaceSubtle,
                        border = BorderStroke(1.dp, SnapOutline),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("add_folder_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "مجلد جديد", tint = SnapPrimaryDeep, modifier = Modifier.size(18.dp))
                            Text(
                                text = "مجلد",
                                style = MaterialTheme.typography.labelMedium,
                                color = SnapTextPrimary
                            )
                        }
                    }
                }

                // Section header with stats & offline pill
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (state.documents.isEmpty()) "مستنداتي" else "مستنداتي (${state.documents.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = SnapTextPrimary
                    )
                    PastelBadge(
                        text = if (state.allDocumentsCount > 0) {
                            PdfExporter.formatFileSize(state.totalStorageBytes)
                        } else {
                            "بدون إنترنت"
                        },
                        backgroundColor = SnapPrimaryContainer,
                        contentColor = SnapPrimaryDeep,
                        icon = Icons.Outlined.WifiOff
                    )
                }

                // Documents list or empty state
                if (state.documents.isEmpty()) {
                    EmptyDocumentsView(
                        isFiltered = state.selectedFolderFilter != HomeUiState.FILTER_ALL || state.searchQuery.isNotBlank(),
                        onResetFilter = {
                            onSelectFilter(HomeUiState.FILTER_ALL)
                            onSearchChange("")
                        }
                    )
                } else if (isWide) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 108.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(state.documents, key = { it.id }) { doc ->
                            val folderName = state.folders.find { it.id == doc.folderId }?.name
                            DocumentCard(
                                doc = doc,
                                folderName = folderName,
                                onOpen = { onOpenDocument(doc) },
                                onToggleFavorite = { onToggleFavorite(doc) },
                                onRename = { renameTarget = doc },
                                onShare = { ShareUtils.shareDocument(context, doc) },
                                onSaveToDrive = {
                                    pendingSaveDriveDoc = doc
                                    val ext = java.io.File(doc.filePath).extension
                                    createDocumentLauncher.launch("${doc.title}.$ext")
                                },
                                onMove = { moveTarget = doc },
                                onDelete = { deleteTarget = doc }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 108.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(state.documents, key = { it.id }) { doc ->
                            val folderName = state.folders.find { it.id == doc.folderId }?.name
                            DocumentCard(
                                doc = doc,
                                folderName = folderName,
                                onOpen = { onOpenDocument(doc) },
                                onToggleFavorite = { onToggleFavorite(doc) },
                                onRename = { renameTarget = doc },
                                onShare = { ShareUtils.shareDocument(context, doc) },
                                onSaveToDrive = {
                                    pendingSaveDriveDoc = doc
                                    val ext = java.io.File(doc.filePath).extension
                                    createDocumentLauncher.launch("${doc.title}.$ext")
                                },
                                onMove = { moveTarget = doc },
                                onDelete = { deleteTarget = doc }
                            )
                        }
                    }
                }
            }
        }
    }

    // Rename Dialog
    renameTarget?.let { doc ->
        var text by remember(doc.id) { mutableStateOf(doc.title) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = SnapSurface,
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.action_rename), color = SnapTextPrimary) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    label = { Text(stringResource(R.string.save_file_name)) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameDocument(doc, text)
                        renameTarget = null
                    }
                ) {
                    Text(stringResource(R.string.action_save), color = SnapPrimaryDeep, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text(stringResource(R.string.action_cancel), color = SnapTextMuted)
                }
            }
        )
    }

    // Delete Confirm Dialog
    deleteTarget?.let { doc ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = SnapSurface,
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.delete_confirm_title), color = SnapTextPrimary) },
            text = {
                Text(
                    "«${doc.title}»\n${stringResource(R.string.delete_confirm_body)}",
                    color = SnapTextBody
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteDocument(doc)
                        deleteTarget = null
                    }
                ) {
                    Text(stringResource(R.string.action_delete), color = SnapError, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.action_cancel), color = SnapTextMuted)
                }
            }
        )
    }

    // Move to Folder Sheet
    moveTarget?.let { doc ->
        ModalBottomSheet(
            onDismissRequest = { moveTarget = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SnapSurface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "نقل «${doc.title}» إلى مجلد",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = SnapTextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                FolderPickerRow(
                    name = "بدون مجلد",
                    selected = doc.folderId == null,
                    onClick = {
                        onMoveToFolder(doc, null)
                        moveTarget = null
                    }
                )
                state.folders.forEach { folder ->
                    FolderPickerRow(
                        name = folder.name,
                        selected = doc.folderId == folder.id,
                        onClick = {
                            onMoveToFolder(doc, folder.id)
                            moveTarget = null
                        }
                    )
                }
            }
        }
    }

    // Create Folder Dialog
    if (showNewFolderDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            containerColor = SnapSurface,
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.action_new_folder), color = SnapTextPrimary) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("مثال: فواتير المنزل") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        onCreateFolder(name)
                        showNewFolderDialog = false
                    }
                ) {
                    Text(stringResource(R.string.action_save), color = SnapPrimaryDeep, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = SnapTextMuted)
                }
            }
        )
    }

    folderToRename?.let { folder ->
        var name by remember(folder.id) { mutableStateOf(folder.name) }
        AlertDialog(
            onDismissRequest = { folderToRename = null },
            containerColor = SnapSurface,
            title = { Text("إعادة تسمية المجلد", color = SnapTextPrimary) },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        onRenameFolder(folder.id, name)
                        folderToRename = null
                    }
                ) { Text("حفظ", color = SnapPrimaryDeep) }
            },
            dismissButton = {
                TextButton(onClick = { folderToRename = null }) { Text("إلغاء", color = SnapTextMuted) }
            }
        )
    }

    // Manage Folders Bottom Sheet
    if (showManageFoldersSheet) {
        ModalBottomSheet(
            onDismissRequest = { showManageFoldersSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SnapSurface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "المجلدات والتخزين",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = SnapTextPrimary
                    )
                    PastelBadge(
                        text = PdfExporter.formatFileSize(state.totalStorageBytes),
                        backgroundColor = SnapSecondaryContainer,
                        contentColor = SnapSecondaryDeep
                    )
                }
                Text(
                    text = "جميع مستنداتك محفوظة محليًا على جهازك وتعمل بدون إنترنت.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SnapTextMuted
                )
                state.folders.forEach { folder ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = SnapBackground,
                        border = BorderStroke(1.dp, SnapOutline)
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
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = SnapPrimaryDeep)
                                Text(folder.name, style = MaterialTheme.typography.bodyMedium, color = SnapTextPrimary)
                            }
                            Row {
                                IconButton(onClick = {
                                    showManageFoldersSheet = false
                                    folderToRename = folder
                                }) {
                                    Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = "إعادة تسمية المجلد", tint = SnapTextBody)
                                }
                                if (!folder.isDefault) {
                                    IconButton(onClick = { onDeleteFolder(folder.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "حذف المجلد", tint = SnapError)
                                    }
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("قفل التطبيق بالبصمة أو رمز الشاشة", style = MaterialTheme.typography.bodyMedium, color = SnapTextPrimary)
                    androidx.compose.material3.Switch(checked = appLockEnabled, onCheckedChange = onAppLockChange)
                }
                Spacer(modifier = Modifier.height(6.dp))
                GradientPrimaryButton(
                    text = stringResource(R.string.action_new_folder),
                    icon = Icons.Outlined.CreateNewFolder,
                    onClick = {
                        showManageFoldersSheet = false
                        showNewFolderDialog = true
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun QuickActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    containerColor: Color,
    iconBg: Color,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        border = BorderStroke(1.dp, iconBg.copy(alpha = 0.55f)),
        shadowElevation = 1.dp,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accentColor,
                    modifier = Modifier.size(23.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = SnapTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = accentColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SnapFolderChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector? = null
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
            )
        },
        leadingIcon = if (icon != null) {
            {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (selected) SnapAccentDeep else SnapTextMuted
                )
            }
        } else null,
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = SnapSurface,
            labelColor = SnapTextBody,
            selectedContainerColor = SnapPrimaryContainer,
            selectedLabelColor = SnapPrimaryDeep
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = SnapOutline,
            selectedBorderColor = SnapPrimary
        ),
        modifier = Modifier.height(48.dp)
    )
}

@Composable
private fun DocumentCard(
    doc: DocumentEntity,
    folderName: String?,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onSaveToDrive: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(24.dp),
        color = SnapSurface,
        border = BorderStroke(1.dp, SnapOutlineSoft),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("doc_card_${doc.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Thumbnail preview
            Box(
                modifier = Modifier
                    .width(68.dp)
                    .aspectRatio(0.75f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(SnapSurfaceSubtle),
                contentAlignment = Alignment.Center
            ) {
                val thumbFile = File(doc.thumbnailPath)
                if (thumbFile.exists()) {
                    val context = LocalContext.current
                    AsyncImage(
                        model = remember(thumbFile.absolutePath, doc.updatedAt) {
                            coil.request.ImageRequest.Builder(context)
                                .data(thumbFile)
                                .size(240, 320)
                                .crossfade(160)
                                .build()
                        },
                        contentDescription = doc.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Description,
                        contentDescription = null,
                        tint = SnapPrimaryDeep,
                        modifier = Modifier.size(28.dp)
                    )
                }
                if (doc.isPasswordProtected) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.White.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(SnapAccent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = "محمي بكلمة مرور",
                                tint = SnapAccentDeep,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Meta details
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = doc.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = SnapTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = ShareUtils.formatArabicDate(doc.updatedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = SnapTextMuted
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PastelBadge(
                        text = doc.format.uppercase(),
                        backgroundColor = if (doc.format.equals("PDF", true)) SnapPrimaryContainer else SnapSecondaryContainer,
                        contentColor = if (doc.format.equals("PDF", true)) SnapPrimaryDeep else SnapSecondaryDeep
                    )
                    PastelBadge(
                        text = if (doc.pageCount == 1) "صفحة" else "${doc.pageCount} صفحات",
                        backgroundColor = SnapSurfaceSubtle,
                        contentColor = SnapTextBody
                    )
                    Text(
                        text = PdfExporter.formatFileSize(doc.fileSizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = SnapTextMuted
                    )
                }
                if (!folderName.isNullOrBlank()) {
                    Text(
                        text = "📁 $folderName",
                        style = MaterialTheme.typography.labelSmall,
                        color = SnapPrimaryDeep
                    )
                }
            }

            // Favorite & overflow menu
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (doc.isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "مفضلة",
                        tint = if (doc.isFavorite) Color(0xFFE58C7E) else SnapTextMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "خيارات المستند",
                            tint = SnapTextBody
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = SnapSurface
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_share)) },
                            leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null, tint = SnapPrimaryDeep) },
                            onClick = { menuExpanded = false; onShare() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_save_drive)) },
                            leadingIcon = { Icon(Icons.Outlined.CloudUpload, contentDescription = null, tint = SnapSecondaryDeep) },
                            onClick = { menuExpanded = false; onSaveToDrive() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_rename)) },
                            leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null, tint = SnapTextBody) },
                            onClick = { menuExpanded = false; onRename() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_move_folder)) },
                            leadingIcon = { Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = SnapTextBody) },
                            onClick = { menuExpanded = false; onMove() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_delete), color = SnapError) },
                            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = SnapError) },
                            onClick = { menuExpanded = false; onDelete() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDocumentsView(
    isFiltered: Boolean,
    onResetFilter: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp)
            .padding(bottom = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_docs),
            contentDescription = "لا توجد مستندات",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(24.dp))
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = if (isFiltered) "لا توجد نتائج مطابقة" else stringResource(R.string.empty_title),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = SnapTextPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (isFiltered) {
                "جرّب تغيير البحث أو اختيار «الكل» لعرض جميع مستنداتك."
            } else {
                stringResource(R.string.empty_subtitle)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = SnapTextMuted,
            textAlign = TextAlign.Center
        )
        if (isFiltered) {
            Spacer(modifier = Modifier.height(16.dp))
            GradientPrimaryButton(
                text = "عرض كل المستندات",
                onClick = onResetFilter,
                height = 48.dp
            )
        }
    }
}

@Composable
private fun FolderPickerRow(
    name: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (selected) SnapPrimaryContainer else SnapBackground,
        border = BorderStroke(1.dp, if (selected) SnapPrimary else SnapOutline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.FolderOpen,
                contentDescription = null,
                tint = if (selected) SnapPrimaryDeep else SnapTextMuted
            )
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                ),
                color = SnapTextPrimary
            )
        }
    }
}
