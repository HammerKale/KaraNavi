package com.karanavi.app.ui.screen.settings

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.repository.NamedBackupFile
import com.karanavi.app.domain.model.CastQualityPreference
import com.karanavi.app.domain.model.CustomCatalogTemplate
import com.karanavi.app.domain.model.DlnaDevice
import com.karanavi.app.domain.model.PlayTargetMode
import com.karanavi.app.domain.model.ThemeMode
import com.karanavi.app.ui.components.BiliAvatarImage
import com.karanavi.app.ui.components.BiliCookieInputSheet
import com.karanavi.app.ui.components.BiliQrLoginSheet
import com.karanavi.app.ui.components.ClearFolderCacheConfirmDialog
import com.karanavi.app.ui.components.FolderManagementDialogHost
import com.karanavi.app.ui.components.PostLoginFolderImportDialog
import com.karanavi.app.ui.components.SubScreenTopBar
import com.karanavi.app.ui.components.TrashBinSheet
import com.karanavi.app.ui.components.formatFolderSyncTime
import com.karanavi.app.ui.util.LocalDlnaCastManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val activeFolderId by viewModel.activeFolderId.collectAsStateWithLifecycle()
    val trashFolderTarget by viewModel.trashFolderTarget.collectAsStateWithLifecycle()

    // 进入设置页时静默校验一次 Cookie 有效性并刷新头像昵称
    LaunchedEffect(Unit) {
        viewModel.verifyCurrentLoginSilently()
    }

    // 离开设置页时自动清除所有卡片内临时通知，下次进入保持干净状态
    DisposableEffect(viewModel) {
        onDispose {
            viewModel.clearTransientFeedback()
        }
    }

    val coroutineScope = rememberCoroutineScope()
    var pendingMergedBackupFile by remember { mutableStateOf<NamedBackupFile?>(null) }
    var pendingSplitBackupFiles by remember { mutableStateOf<List<NamedBackupFile>>(emptyList()) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        viewModel.importBackupStreams(fileCount = uris.size) { index ->
            val uri = uris[index]
            context.contentResolver.openInputStream(uri)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                ?: error("无法打开所选文件")
        }
    }

    val exportSingleFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val file = pendingMergedBackupFile
        pendingMergedBackupFile = null
        if (uri == null || file == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val writeResult = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)
                        ?.bufferedWriter(Charsets.UTF_8)
                        ?.use { it.write(file.jsonContent) }
                        ?: error("无法写入目标文件")
                }
            }
            writeResult.onSuccess {
                viewModel.setBackupFeedback(
                    TestFeedback(
                        isSuccess = true,
                        message = "已导出备份文件（${file.folderCount} 个收藏夹 / ${file.songCount} 首曲目）"
                    )
                )
            }.onFailure { err ->
                viewModel.setBackupFeedback(
                    TestFeedback(
                        isSuccess = false,
                        message = "导出失败：${err.message ?: "无法写入文件"}"
                    )
                )
            }
        }
    }

    val exportDirectoryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        val files = pendingSplitBackupFiles
        pendingSplitBackupFiles = emptyList()
        if (treeUri == null || files.isEmpty()) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val writeResult = withContext(Dispatchers.IO) {
                runCatching {
                    val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(
                        treeUri,
                        DocumentsContract.getTreeDocumentId(treeUri)
                    )
                    var writtenCount = 0
                    var totalSongs = 0
                    for (file in files) {
                        val docUri = DocumentsContract.createDocument(
                            context.contentResolver,
                            parentDocUri,
                            "application/json",
                            file.fileName
                        ) ?: error("无法在所选目录创建 ${file.fileName}")
                        context.contentResolver.openOutputStream(docUri)
                            ?.bufferedWriter(Charsets.UTF_8)
                            ?.use { it.write(file.jsonContent) }
                            ?: error("无法写入 ${file.fileName}")
                        writtenCount++
                        totalSongs += file.songCount
                    }
                    writtenCount to totalSongs
                }
            }
            writeResult.onSuccess { (fileCount, songCount) ->
                viewModel.setBackupFeedback(
                    TestFeedback(
                        isSuccess = true,
                        message = "已按收藏夹分文件导出 $fileCount 个JSON文件（共 $songCount 首曲目）"
                    )
                )
            }.onFailure { err ->
                viewModel.setBackupFeedback(
                    TestFeedback(
                        isSuccess = false,
                        message = "分文件导出失败：${err.message ?: "目录不可写"}"
                    )
                )
            }
        }
    }

    val importCatalogCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        viewModel.importCustomCatalogCsvStreams(fileCount = uris.size) { index ->
            val uri = uris[index]
            var displayName = "自定义曲库.csv"
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val colIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (colIdx >= 0) {
                        cursor.getString(colIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    }
                }
            }
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("无法读取所选 CSV 文件")
            displayName to bytes
        }
    }

    val exportCatalogTemplateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val writeResult = withContext(Dispatchers.IO) {
                runCatching {
                    val template = viewModel.getCustomCatalogTemplateCsv()
                    context.contentResolver.openOutputStream(uri)
                        ?.bufferedWriter(Charsets.UTF_8)
                        ?.use { it.write(template) }
                        ?: error("无法写入模板文件")
                }
            }
            writeResult.onSuccess {
                viewModel.setCatalogFeedback(
                    TestFeedback(isSuccess = true, message = "已导出示例 CSV 模板，按该格式填好曲目后即可导入")
                )
            }.onFailure { err ->
                viewModel.setCatalogFeedback(
                    TestFeedback(isSuccess = false, message = "模板导出失败：${err.message ?: "无法写入文件"}")
                )
            }
        }
    }

    var showClearDbDialog by remember { mutableStateOf(false) }
    var showAddFolderDialog by remember { mutableStateOf(false) }
    var deletingFolder by remember { mutableStateOf<FolderWithStats?>(null) }
    var clearingCacheFolder by remember { mutableStateOf<FolderWithStats?>(null) }
    var showPromptExportDialog by remember { mutableStateOf(false) }
    var showManualAiImportDialog by remember { mutableStateOf(false) }
    var includeCatalogInPrompt by remember { mutableStateOf(false) }
    var promptBatchSize by remember { mutableStateOf(200) }
    var showQrLoginSheet by remember { mutableStateOf(false) }
    var showCookieInputSheet by remember { mutableStateOf(false) }
    var showPostLoginImportDialog by remember { mutableStateOf(false) }
    var showBackupExportDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            SubScreenTopBar(
                title = "设置",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "theme", contentType = "theme") {
                ThemeSectionHost(viewModel = viewModel)
            }

            item(key = "bili_cast_account", contentType = "bili_cast_account") {
                BiliCastAndAccountSectionHost(
                    viewModel = viewModel,
                    onOpenQrLogin = {
                        showQrLoginSheet = true
                        viewModel.startQrLogin { summary ->
                            showQrLoginSheet = false
                            Toast.makeText(context, "登录成功：$summary", Toast.LENGTH_SHORT).show()
                            showPostLoginImportDialog = true
                        }
                    },
                    onOpenCookieInput = {
                        viewModel.clearCookieVerifyError()
                        showCookieInputSheet = true
                    }
                )
            }

            item(key = "folder_management", contentType = "folder_management") {
                FolderDataManagementSection(
                    folders = folders,
                    activeFolderId = activeFolderId,
                    onSelectFolder = { mediaId ->
                        viewModel.selectFolder(mediaId)
                        Toast.makeText(context, "已切换当前展示收藏夹", Toast.LENGTH_SHORT).show()
                    },
                    onAddFolderClick = { showAddFolderDialog = true },
                    onOpenFolderTrashClick = viewModel::openFolderTrash,
                    onClearFolderCacheClick = { clearingCacheFolder = it },
                    onDeleteFolderClick = { deletingFolder = it },
                    onClearAllDbClick = { showClearDbDialog = true }
                )
            }

            item(key = "local_backup", contentType = "local_backup") {
                LocalBackupSectionHost(
                    viewModel = viewModel,
                    hasFolders = folders.isNotEmpty(),
                    onExportClick = { showBackupExportDialog = true },
                    onImportClick = {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    }
                )
            }

            item(key = "custom_catalog", contentType = "custom_catalog") {
                CustomCatalogSectionHost(
                    viewModel = viewModel,
                    onImportCsvClick = {
                        importCatalogCsvLauncher.launch(
                            arrayOf("text/csv", "text/comma-separated-values", "application/csv", "text/plain", "*/*")
                        )
                    },
                    onExportTemplateClick = {
                        exportCatalogTemplateLauncher.launch(CustomCatalogTemplate.DEFAULT_TEMPLATE_FILENAME)
                    }
                )
            }

            item(key = "ai_config", contentType = "ai_config") {
                AiConfigSectionHost(viewModel = viewModel)
            }

            item(key = "conversational_ai", contentType = "conversational_ai") {
                ConversationalAiSectionHost(
                    viewModel = viewModel,
                    onOpenExportClick = {
                        viewModel.loadManualLlmPrompts(
                            includeCatalogDirectHits = includeCatalogInPrompt,
                            batchSize = promptBatchSize
                        )
                        showPromptExportDialog = true
                    },
                    onOpenImportClick = {
                        showManualAiImportDialog = true
                    }
                )
            }

            item(key = "about", contentType = "about") {
                AboutSectionHost(viewModel = viewModel)
            }
        }
    }

    if (showClearDbDialog) {
        AlertDialog(
            onDismissRequest = { showClearDbDialog = false },
            title = { Text("确认清理全部本地数据？") },
            text = { Text("清理后所有收藏夹列表、曲库信息、分类将被全部清除，您需要重新添加并同步收藏夹") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearDatabase {
                            showClearDbDialog = false
                            Toast.makeText(context, "已清空全部本地数据", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("确认清空")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showClearDbDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    clearingCacheFolder?.let { folder ->
        ClearFolderCacheConfirmDialog(
            folder = folder,
            onConfirm = {
                viewModel.clearFolderCache(folder.mediaId) {
                    clearingCacheFolder = null
                    Toast.makeText(context, "已清空「${folder.title}」缓存", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { clearingCacheFolder = null }
        )
    }

    trashFolderTarget?.let { folder ->
        val trashSongsForTarget by viewModel.trashSongsForTarget.collectAsStateWithLifecycle()
        val folderTitle = folder.title.ifBlank { "收藏夹ml${folder.mediaId}" }
        TrashBinSheet(
            folderTitle = folderTitle,
            trashSongs = trashSongsForTarget,
            onDismiss = viewModel::closeFolderTrash,
            onRestoreSong = { song ->
                viewModel.restoreTrashSong(song.id) {
                    Toast.makeText(context, "已恢复「${song.cleanSongName}」", Toast.LENGTH_SHORT).show()
                }
            },
            onRestoreAll = {
                viewModel.restoreAllTrashSongs(folder.mediaId) {
                    Toast.makeText(context, "已恢复「$folderTitle」回收站全部曲目", Toast.LENGTH_SHORT).show()
                }
            },
            onAllowResyncSong = { song ->
                viewModel.allowResyncTrashSong(song.id) {
                    Toast.makeText(context, "已解除屏蔽，下次同步可重新拉取「${song.cleanSongName}」", Toast.LENGTH_SHORT).show()
                }
            },
            onAllowResyncAll = {
                viewModel.allowResyncAllTrashSongs(folder.mediaId) {
                    Toast.makeText(context, "已清空「$folderTitle」回收站，下次同步可重新拉取", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (showAddFolderDialog || deletingFolder != null) {
        val folderPreviewState by viewModel.folderPreviewState.collectAsStateWithLifecycle()
        val isBiliLoggedIn by viewModel.isBiliLoggedIn.collectAsStateWithLifecycle()
        val accountFoldersState by viewModel.accountFoldersState.collectAsStateWithLifecycle()
        FolderManagementDialogHost(
            showAddDialog = showAddFolderDialog,
            deletingFolder = deletingFolder,
            folders = folders,
            previewState = folderPreviewState,
            isBiliLoggedIn = isBiliLoggedIn,
            accountFoldersState = accountFoldersState,
            onLoadAccountFolders = viewModel::loadAccountFolders,
            onFetchPreview = viewModel::fetchFolderPreview,
            onResetPreview = viewModel::resetFolderPreview,
            onConfirmAddFolder = viewModel::confirmAddFolderAndSync,
            onConfirmAddFolders = { infos -> viewModel.confirmAddFoldersAndSync(infos) },
            onDeleteFolder = { folder, deletePlaylistsAndHistory ->
                viewModel.deleteFolder(folder.mediaId, deletePlaylistsAndHistory)
                val suffix = if (deletePlaylistsAndHistory) "并已清理关联歌单与历史" else "（已保留歌单与历史）"
                Toast.makeText(context, "已删除收藏夹「${folder.title}」$suffix", Toast.LENGTH_SHORT).show()
            },
            onDismissAdd = { showAddFolderDialog = false },
            onDismissDelete = { deletingFolder = null }
        )
    }

    if (showBackupExportDialog) {
        val isExportingBackup by viewModel.isExportingBackup.collectAsStateWithLifecycle()
        BackupExportDialog(
            folders = folders,
            isExporting = isExportingBackup,
            onExportSingleFile = { selectedIds, includeExtras ->
                showBackupExportDialog = false
                coroutineScope.launch {
                    viewModel.buildMergedBackupFile(selectedIds, includeExtras).fold(
                        onSuccess = { file ->
                            pendingMergedBackupFile = file
                            exportSingleFileLauncher.launch(file.fileName)
                        },
                        onFailure = { err ->
                            viewModel.setBackupFeedback(
                                TestFeedback(
                                    isSuccess = false,
                                    message = "准备备份失败：${err.message ?: "未知错误"}"
                                )
                            )
                        }
                    )
                }
            },
            onExportSplitFiles = { selectedIds, includeExtras ->
                showBackupExportDialog = false
                coroutineScope.launch {
                    viewModel.buildSplitBackupFiles(selectedIds, includeExtras).fold(
                        onSuccess = { files ->
                            pendingSplitBackupFiles = files
                            exportDirectoryLauncher.launch(null)
                        },
                        onFailure = { err ->
                            viewModel.setBackupFeedback(
                                TestFeedback(
                                    isSuccess = false,
                                    message = "准备分文件备份失败：${err.message ?: "未知错误"}"
                                )
                            )
                        }
                    )
                }
            },
            onDismiss = { showBackupExportDialog = false }
        )
    }

    if (showPostLoginImportDialog) {
        val accountFoldersState by viewModel.accountFoldersState.collectAsStateWithLifecycle()
        val existingIds = remember(folders) { folders.map { it.mediaId }.toSet() }
        PostLoginFolderImportDialog(
            accountFoldersState = accountFoldersState,
            existingFolderIds = existingIds,
            onLoadAccountFolders = viewModel::loadAccountFolders,
            onConfirmImport = { infos ->
                showPostLoginImportDialog = false
                viewModel.confirmAddFoldersAndSync(infos) { count ->
                    Toast.makeText(context, "已开始后台导入并同步 $count 个收藏夹", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showPostLoginImportDialog = false }
        )
    }

    if (showPromptExportDialog) {
        val promptSummary by viewModel.promptSummary.collectAsStateWithLifecycle()
        val isPreparingPrompts by viewModel.isPreparingPrompts.collectAsStateWithLifecycle()
        PromptExportDialog(
            summary = promptSummary,
            isLoading = isPreparingPrompts,
            includeCatalogDirectHits = includeCatalogInPrompt,
            batchSize = promptBatchSize,
            onToggleIncludeCatalog = { checked ->
                includeCatalogInPrompt = checked
                viewModel.loadManualLlmPrompts(
                    includeCatalogDirectHits = checked,
                    batchSize = promptBatchSize
                )
            },
            onBatchSizeChange = { newSize ->
                promptBatchSize = newSize
                viewModel.loadManualLlmPrompts(
                    includeCatalogDirectHits = includeCatalogInPrompt,
                    batchSize = newSize
                )
            },
            onDismiss = { showPromptExportDialog = false }
        )
    }

    if (showManualAiImportDialog) {
        val isApplyingManualAi by viewModel.isApplyingManualAi.collectAsStateWithLifecycle()
        val manualAiFeedback by viewModel.manualAiFeedback.collectAsStateWithLifecycle()
        ManualAiResultImportDialog(
            isApplying = isApplyingManualAi,
            feedback = manualAiFeedback,
            onApplyText = { text, onApplied ->
                viewModel.applyManualAiText(text, onApplied)
            },
            onDismiss = { showManualAiImportDialog = false }
        )
    }

    if (showQrLoginSheet) {
        val qrLoginState by viewModel.qrLoginState.collectAsStateWithLifecycle()
        BiliQrLoginSheet(
            state = qrLoginState,
            onRefreshQr = {
                viewModel.startQrLogin { summary ->
                    showQrLoginSheet = false
                    Toast.makeText(context, "登录成功：$summary", Toast.LENGTH_SHORT).show()
                    showPostLoginImportDialog = true
                }
            },
            onDismiss = {
                showQrLoginSheet = false
                viewModel.cancelQrLogin()
            }
        )
    }

    if (showCookieInputSheet) {
        val biliCookie by viewModel.biliCookie.collectAsStateWithLifecycle()
        val isVerifyingCookie by viewModel.isVerifyingCookie.collectAsStateWithLifecycle()
        val cookieVerifyError by viewModel.cookieVerifyError.collectAsStateWithLifecycle()
        BiliCookieInputSheet(
            currentCookie = biliCookie,
            isVerifying = isVerifyingCookie,
            errorMessage = cookieVerifyError,
            onSaveAndVerify = { cookie ->
                viewModel.verifyAndSaveCookie(cookie) { summary ->
                    showCookieInputSheet = false
                    Toast.makeText(context, "Cookie验证通过：$summary", Toast.LENGTH_SHORT).show()
                    showPostLoginImportDialog = true
                }
            },
            onDismiss = {
                showCookieInputSheet = false
                viewModel.clearCookieVerifyError()
            }
        )
    }
}


@Composable
internal fun SettingsCard(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium
                )
            }
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}


@Composable
internal fun FeedbackBanner(feedback: TestFeedback?) {
    feedback ?: return
    val containerColor = when {
        feedback.isSuccess -> MaterialTheme.colorScheme.primaryContainer
        feedback.isWarning -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = when {
        feedback.isSuccess -> MaterialTheme.colorScheme.onPrimaryContainer
        feedback.isWarning -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        shape = RoundedCornerShape(12.dp),
        color = containerColor
    ) {
        Text(
            text = feedback.message,
            style = MaterialTheme.typography.bodySmall,
            color = contentColor,
            modifier = Modifier.padding(10.dp)
        )
    }
}

@Composable
private fun AboutSectionHost(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()
    val updateFeedback by viewModel.updateFeedback.collectAsStateWithLifecycle()
    val availableRelease by viewModel.availableUpdateRelease.collectAsStateWithLifecycle()

    val currentVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "1.1.0" }
    }

    fun openExternalUrl(url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "无法打开浏览器，请手动访问 $url", Toast.LENGTH_LONG).show()
        }
    }

    SettingsCard(
        icon = Icons.Rounded.Info,
        title = "关于 KaraNavi"
    ) {
        Text(
            text = "By HammerKale · v${currentVersion.removePrefix("v")}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { openExternalUrl(PROJECT_HOMEPAGE_URL) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "项目主页",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false
                )
            }

            FilledTonalButton(
                onClick = { viewModel.checkForUpdates(currentVersion) },
                enabled = !isCheckingUpdate,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                if (isCheckingUpdate) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "检查中...",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "检查更新",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        FeedbackBanner(feedback = updateFeedback)
    }

    availableRelease?.let { release ->
        AlertDialog(
            onDismissRequest = viewModel::dismissUpdateDialog,
            title = { Text("发现新版本 ${release.tagName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "当前版本：v${currentVersion.removePrefix("v")}  →  最新版本：${release.tagName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (release.releaseNotes.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = release.releaseNotes.take(600),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val targetUrl = release.apkDownloadUrl ?: release.htmlUrl
                        viewModel.dismissUpdateDialog()
                        openExternalUrl(targetUrl)
                    }
                ) {
                    Text(if (release.apkDownloadUrl != null) "下载 APK" else "前往下载")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = viewModel::dismissUpdateDialog) {
                    Text("稍后再说")
                }
            }
        )
    }
}

private const val PROJECT_HOMEPAGE_URL = "https://github.com/HammerKale/KaraNavi"

