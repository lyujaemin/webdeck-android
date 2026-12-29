package com.webdeck.launcher.ui.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import com.webdeck.launcher.data.BuildStatus
import com.webdeck.launcher.data.UrlUtils
import com.webdeck.launcher.data.WebAppItem
import com.webdeck.launcher.data.WebAppSourceType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onLaunchWebApp: (WebAppItem) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showAddEditSheet by remember { mutableStateOf(false) }
    var editingApp by remember { mutableStateOf<WebAppItem?>(null) }
    var deletingApp by remember { mutableStateOf<WebAppItem?>(null) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }

    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) viewModel.importZip(uri)
    }

    val htmlPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) viewModel.importHtml(uri)
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) viewModel.importFolder(uri)
    }

    val launchZipPicker = {
        zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*"))
    }
    val launchHtmlPicker = {
        htmlPicker.launch(arrayOf("text/html", "application/xhtml+xml", "*/*"))
    }
    val launchFolderPicker = {
        folderPicker.launch(null)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    if (state.isSearchActive) {
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = viewModel::updateSearchQuery,
                            placeholder = { Text("웹앱 이름 또는 스택 검색") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 8.dp),
                            shape = RoundedCornerShape(14.dp)
                        )
                    } else {
                        Column {
                            Text(
                                text = "WebDeck",
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "로컬 웹앱 실행기 · ZIP · 폴더 · HTML · Vite",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.setSearchActive(!state.isSearchActive) }) {
                        Icon(
                            imageVector = if (state.isSearchActive) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = if (state.isSearchActive) "검색 닫기" else "검색"
                        )
                    }
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "더보기")
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("샘플 로컬 웹앱 다시 설치") },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null)
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.installSampleApp()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("모든 localStorage·쿠키 초기화") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    showClearDataDialog = true
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = launchZipPicker,
                icon = { Icon(Icons.Rounded.FolderZip, contentDescription = null) },
                text = { Text("ZIP 가져오기") }
            )
        }
    ) { innerPadding ->
        val apps = state.filteredApps

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 156.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 96.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Primary Import Card
            item(span = { GridItemSpan(maxLineSpan) }) {
                ImportActionsPanel(
                    onPickZip = launchZipPicker,
                    onPickFolder = launchFolderPicker,
                    onPickHtml = launchHtmlPicker,
                    onAddUrl = {
                        editingApp = null
                        showAddEditSheet = true
                    }
                )
            }

            if (apps.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyWebAppsView(
                        isFiltered = state.searchQuery.isNotBlank(),
                        onPickZip = launchZipPicker
                    )
                }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "내 웹앱 (${apps.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                    )
                }

                items(apps, key = { it.id }) { app ->
                    WebAppCard(
                        app = app,
                        onOpen = {
                            viewModel.markAppOpened(app)
                            onLaunchWebApp(app)
                        },
                        onPinShortcut = { viewModel.pinToHomeScreen(app) },
                        onRebuild = { viewModel.rebuildApp(app) },
                        onEdit = {
                            editingApp = app
                            showAddEditSheet = true
                        },
                        onDelete = { deletingApp = app }
                    )
                }
            }
        }
    }

    // Live progress dialog while extracting ZIP / running on-device esbuild-wasm
    val busyMsg = state.busyMessage
    if (busyMsg != null) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("로컬 웹앱 준비 중") },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                    Text(text = busyMsg, style = MaterialTheme.typography.bodyMedium)
                }
            }
        )
    }

    if (showAddEditSheet) {
        AddEditWebAppSheet(
            editingApp = editingApp,
            onDismiss = {
                showAddEditSheet = false
                editingApp = null
            },
            onSave = { existingId, name, rawUrl, color, emoji, desktop, immersive, pullToRefresh, media, geo, pin ->
                viewModel.saveWebApp(
                    existingId = existingId,
                    name = name,
                    rawUrl = rawUrl,
                    iconColorHex = color,
                    iconEmoji = emoji,
                    desktopMode = desktop,
                    fullScreenImmersive = immersive,
                    pullToRefreshEnabled = pullToRefresh,
                    allowMediaCapture = media,
                    allowGeolocation = geo,
                    pinAfterSave = pin
                )
                showAddEditSheet = false
                editingApp = null
            }
        )
    }

    val targetDelete = deletingApp
    if (targetDelete != null) {
        AlertDialog(
            onDismissRequest = { deletingApp = null },
            title = { Text("웹앱 삭제") },
            text = {
                Text(
                    if (targetDelete.isLocal) {
                        "'${targetDelete.name}'과(와) 기기 내부에 복사된 로컬 앱 파일을 모두 삭제할까요?"
                    } else {
                        "'${targetDelete.name}'을(를) 목록에서 삭제할까요?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteWebApp(targetDelete)
                        deletingApp = null
                    }
                ) {
                    Text("삭제")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingApp = null }) {
                    Text("취소")
                }
            }
        )
    }

    if (showClearDataDialog) {
        AlertDialog(
            onDismissRequest = { showClearDataDialog = false },
            title = { Text("웹 데이터 초기화") },
            text = {
                Text("저장된 모든 웹앱의 localStorage(입력 데이터)와 쿠키가 초기화됩니다. 필요한 경우 앱 내 JSON 내보내기로 먼저 백업하세요.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllWebData()
                        showClearDataDialog = false
                    }
                ) {
                    Text("초기화")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDataDialog = false }) {
                    Text("취소")
                }
            }
        )
    }
}

@Composable
private fun ImportActionsPanel(
    onPickZip: () -> Unit,
    onPickFolder: () -> Unit,
    onPickHtml: () -> Unit,
    onAddUrl: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "PC 없이 로컬 웹앱 바로 실행",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Vite/React/TS 프로젝트 ZIP, dist/ 빌드 폴더, 단일 HTML 파일을 불러오면 기기에서 자동 빌드·실행됩니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ImportOptionTile(
                    icon = Icons.Rounded.FolderZip,
                    label = "ZIP 파일",
                    onClick = onPickZip,
                    modifier = Modifier.weight(1f)
                )
                ImportOptionTile(
                    icon = Icons.Rounded.FolderOpen,
                    label = "폴더",
                    onClick = onPickFolder,
                    modifier = Modifier.weight(1f)
                )
                ImportOptionTile(
                    icon = Icons.Rounded.Code,
                    label = "HTML",
                    onClick = onPickHtml,
                    modifier = Modifier.weight(1f)
                )
                ImportOptionTile(
                    icon = Icons.Rounded.Language,
                    label = "URL",
                    onClick = onAddUrl,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ImportOptionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        onClick = onClick,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WebAppCard(
    app: WebAppItem,
    onOpen: () -> Unit,
    onPinShortcut: () -> Unit,
    onRebuild: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    ElevatedCard(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = onOpen,
                onLongClick = { menuExpanded = true }
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                WebAppIconBadge(app = app, sizeDp = 48)

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "옵션",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("홈 화면에 바로가기 추가") },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Rounded.AddToHomeScreen, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onPinShortcut()
                            }
                        )
                        if (app.sourceType == WebAppSourceType.LOCAL_VITE_SOURCE) {
                            DropdownMenuItem(
                                text = { Text("소스 다시 빌드") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Build, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRebuild()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("설정 편집") },
                            leadingIcon = {
                                Icon(Icons.Rounded.Edit, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("삭제") },
                            leadingIcon = {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = app.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            val subtitleText = if (app.isLocal) {
                val stack = app.detectedStack ?: "로컬 웹앱"
                if (app.fileCount > 0) "$stack · ${formatSize(app.totalSizeBytes)}" else stack
            } else {
                UrlUtils.extractHost(app.url).ifBlank { app.url }
            }

            Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (app.buildStatus == BuildStatus.FAILED) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "빌드 실패 · 탭하여 재시도",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (app.fullScreenImmersive) {
                        MiniFlagBadge(
                            icon = Icons.Rounded.Fullscreen,
                            contentDescription = "몰입 모드"
                        )
                    }
                    if (app.desktopMode) {
                        MiniFlagBadge(
                            icon = Icons.Rounded.DesktopWindows,
                            contentDescription = "PC 모드"
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    onClick = onPinShortcut
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.AddToHomeScreen,
                            contentDescription = "홈 화면 추가",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "홈 추가",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WebAppIconBadge(app: WebAppItem, sizeDp: Int) {
    val bgColor = Color(app.iconColorHex)
    val initial = app.iconEmoji?.takeIf { it.isNotBlank() }
        ?: app.name.trim().firstOrNull()?.uppercaseChar()?.toString()
        ?: "W"

    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        if (app.isLocal || !app.iconEmoji.isNullOrBlank() || app.faviconUrl.isNullOrBlank()) {
            Text(
                text = initial,
                color = Color.White,
                fontSize = if (!app.iconEmoji.isNullOrBlank()) 22.sp else 20.sp,
                fontWeight = FontWeight.Bold
            )
        } else {
            SubcomposeAsyncImage(
                model = app.faviconUrl,
                contentDescription = app.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size((sizeDp * 0.68f).dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
                    .padding(4.dp),
                loading = {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = initial,
                            color = bgColor,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                error = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(bgColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = initial,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun MiniFlagBadge(
    icon: ImageVector,
    contentDescription: String
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.size(22.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

@Composable
private fun EmptyWebAppsView(
    isFiltered: Boolean,
    onPickZip: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Web,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = if (isFiltered) "검색 결과가 없습니다" else "등록된 웹앱이 없습니다",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = if (isFiltered) {
                "다른 이름으로 검색해 보세요."
            } else {
                "ZIP 압축파일이나 웹앱 폴더를 선택하면 안드로이드에서 바로 실행할 수 있습니다."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        if (!isFiltered) {
            Spacer(modifier = Modifier.height(18.dp))
            Button(onClick = onPickZip) {
                Icon(Icons.Rounded.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("ZIP 파일 가져오기")
            }
        }
    }
}

private fun formatSize(bytes: Long): String {
    return when {
        bytes < 1024L -> "${bytes}B"
        bytes < 1024L * 1024L -> "${bytes / 1024L}KB"
        else -> String.format("%.1fMB", bytes / (1024.0 * 1024.0))
    }
}
