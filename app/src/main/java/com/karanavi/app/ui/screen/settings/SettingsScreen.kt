package com.karanavi.app.ui.screen.settings

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.domain.model.CustomCatalogTemplate
import com.karanavi.app.domain.model.UserErrorFormatter
import com.karanavi.app.ui.components.BiliCookieInputSheet
import com.karanavi.app.ui.components.BiliQrLoginSheet
import com.karanavi.app.ui.components.ClearFolderCacheConfirmDialog
import com.karanavi.app.ui.components.FolderManagementDialogHost
import com.karanavi.app.ui.components.PostLoginFolderImportDialog
import com.karanavi.app.ui.components.SubScreenTopBar
import com.karanavi.app.ui.components.TrashBinSheet
import com.karanavi.app.ui.util.AppTransitions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class SettingsPage(val title: String) {
    HOME("设置"),
    APPEARANCE_PLAYBACK("外观与点歌播放"),
    ACCOUNT_FOLDERS("账号与收藏夹管理"),
    AI_CATALOG("曲库清洗与 AI 配置"),
    BACKUP("本地备份与恢复")
}

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var currentPage by rememberSaveable { mutableStateOf(SettingsPage.HOME) }

    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val activeFolderId by viewModel.activeFolderId.collectAsStateWithLifecycle()
    val isClearingDb by viewModel.isClearingDb.collectAsStateWithLifecycle()
    val trashFolderTarget by viewModel.trashFolderTarget.collectAsStateWithLifecycle()

    BackHandler(enabled = currentPage != SettingsPage.HOME) {
        currentPage = SettingsPage.HOME
    }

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
        if (uri == null) {
            viewModel.clearPendingMergedBackup()
            return@rememberLauncherForActivityResult
        }
        viewModel.commitPendingMergedBackupWrite { file ->
            context.contentResolver.openOutputStream(uri)
                ?.bufferedWriter(Charsets.UTF_8)
                ?.use { it.write(file.jsonContent) }
                ?: error("无法写入目标文件")
        }
    }

    val exportDirectoryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri == null) {
            viewModel.clearPendingSplitBackups()
            return@rememberLauncherForActivityResult
        }
        viewModel.commitPendingSplitBackupsWrite { files ->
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
                    TestFeedback(
                        isSuccess = false,
                        message = "模板导出失败：${UserErrorFormatter.format(err, "无法写入文件")}"
                    )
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
    var promptBatchSize by remember { mutableIntStateOf(200) }
    var showQrLoginSheet by remember { mutableStateOf(false) }
    var showCookieInputSheet by remember { mutableStateOf(false) }
    var showPostLoginImportDialog by remember { mutableStateOf(false) }
    var showBackupExportDialog by remember { mutableStateOf(false) }

    val activeScopeLabel = remember(folders, activeFolderId) {
        when {
            folders.isEmpty() -> "暂无本地曲库"
            activeFolderId > 0L -> {
                val activeTitle = folders.firstOrNull { it.mediaId == activeFolderId }
                    ?.title?.ifBlank { "ml$activeFolderId" }
                if (activeTitle != null) "当前收藏夹「$activeTitle」" else "当前收藏夹"
            }
            else -> "全部 ${folders.size} 个收藏夹"
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            SubScreenTopBar(
                title = currentPage.title,
                onBack = {
                    if (currentPage != SettingsPage.HOME) {
                        currentPage = SettingsPage.HOME
                    } else {
                        onBack()
                    }
                }
            )
        }
    ) { innerPadding ->
        AnimatedContent(
            targetState = currentPage,
            transitionSpec = {
                AppTransitions.drillDown(forward = targetState != SettingsPage.HOME)
            },
            label = "settings_subpage_transition",
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) { page ->
            when (page) {
                SettingsPage.HOME -> {
                    SettingsOverviewHome(
                        viewModel = viewModel,
                        onOpenPage = { currentPage = it }
                    )
                }

                SettingsPage.APPEARANCE_PLAYBACK -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item(key = "appearance", contentType = "appearance") {
                            AppearanceSettingsHost(viewModel = viewModel)
                        }
                        item(key = "playback_cast", contentType = "playback_cast") {
                            PlaybackCastSettingsHost(viewModel = viewModel)
                        }
                    }
                }

                SettingsPage.ACCOUNT_FOLDERS -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(key = "bili_account", contentType = "bili_account") {
                            BiliAccountSectionHost(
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
                                },
                                onOpenImportFolders = {
                                    showPostLoginImportDialog = true
                                }
                            )
                        }
                        item(key = "folder_header", contentType = "folder_header") {
                            FolderManagementHeaderCard(
                                folderCount = folders.size,
                                activeFolderId = activeFolderId,
                                onAddFolderClick = { showAddFolderDialog = true }
                            )
                        }
                        items(folders, key = { "folder_${it.mediaId}" }, contentType = { "folder_card" }) { folder ->
                            FolderManagementCard(
                                folder = folder,
                                isActive = activeFolderId == folder.mediaId,
                                onSelectFolder = { mediaId ->
                                    viewModel.selectFolder(mediaId)
                                    Toast.makeText(context, "已切换当前展示收藏夹", Toast.LENGTH_SHORT).show()
                                },
                                onOpenFolderTrashClick = viewModel::openFolderTrash,
                                onClearFolderCacheClick = { clearingCacheFolder = it },
                                onDeleteFolderClick = { deletingFolder = it }
                            )
                        }
                        item(key = "danger_clear_all", contentType = "danger_clear_all") {
                            DangerClearAllDataCard(
                                hasFolders = folders.isNotEmpty(),
                                isClearing = isClearingDb,
                                onClearAllDbClick = { showClearDbDialog = true }
                            )
                        }
                    }
                }

                SettingsPage.AI_CATALOG -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item(key = "library_reclean", contentType = "library_reclean") {
                            LibraryRecleanCardHost(viewModel = viewModel)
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
                                hasFolders = folders.isNotEmpty(),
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
                    }
                }

                SettingsPage.BACKUP -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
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
                    }
                }
            }
        }
    }

    if (showClearDbDialog) {
        AlertDialog(
            onDismissRequest = { if (!isClearingDb) showClearDbDialog = false },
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
                    enabled = !isClearingDb,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(if (isClearingDb) "清空中..." else "确认清空")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showClearDbDialog = false },
                    enabled = !isClearingDb
                ) {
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
                viewModel.prepareMergedBackupForExport(selectedIds, includeExtras) { suggestedName ->
                    exportSingleFileLauncher.launch(suggestedName)
                }
            },
            onExportSplitFiles = { selectedIds, includeExtras ->
                showBackupExportDialog = false
                viewModel.prepareSplitBackupsForExport(selectedIds, includeExtras) {
                    exportDirectoryLauncher.launch(null)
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
            scopeLabel = activeScopeLabel,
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
private fun SettingsOverviewHome(
    viewModel: SettingsViewModel,
    onOpenPage: (SettingsPage) -> Unit
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val defaultVocalTrack by viewModel.defaultVocalTrack.collectAsStateWithLifecycle()
    val playTargetMode by viewModel.playTargetMode.collectAsStateWithLifecycle()
    val biliCookie by viewModel.biliCookie.collectAsStateWithLifecycle()
    val biliUserName by viewModel.biliUserName.collectAsStateWithLifecycle()
    val biliUserSummary by viewModel.biliUserSummary.collectAsStateWithLifecycle()
    val isCookieExpired by viewModel.isCookieExpired.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val aiConfig by viewModel.aiConfig.collectAsStateWithLifecycle()
    val customCatalogs by viewModel.customCatalogs.collectAsStateWithLifecycle()
    val isRecleaning by viewModel.isRecleaning.collectAsStateWithLifecycle()

    val isLoggedIn = biliCookie.isNotBlank()
    val accountLabel = when {
        isLoggedIn && isCookieExpired -> "登录态已失效"
        isLoggedIn -> biliUserName.ifBlank {
            biliUserSummary.substringBefore(" (UID").trim().ifBlank { "已登录" }
        }
        else -> "游客模式"
    }
    val aiReady = aiConfig.apiKey.isNotBlank() && aiConfig.baseUrl.isNotBlank() && aiConfig.model.isNotBlank()
    val aiSummary = buildString {
        if (isRecleaning) {
            append("正在清洗曲库中...")
        } else if (aiReady) {
            append("AI：${aiConfig.model}")
        } else {
            append("本地曲库与规则")
        }
        if (customCatalogs.isNotEmpty()) {
            append(" · ${customCatalogs.size} 个自定义曲库")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "nav_appearance_playback", contentType = "settings_nav") {
            SettingsGroupNavCard(
                icon = Icons.Rounded.Tune,
                title = SettingsPage.APPEARANCE_PLAYBACK.title,
                subtitle = "${themeMode.title} · ${defaultVocalTrack.label} · ${playTargetMode.label}",
                onClick = { onOpenPage(SettingsPage.APPEARANCE_PLAYBACK) }
            )
        }
        item(key = "nav_account_folders", contentType = "settings_nav") {
            SettingsGroupNavCard(
                icon = Icons.Rounded.AccountCircle,
                title = SettingsPage.ACCOUNT_FOLDERS.title,
                subtitle = "$accountLabel · ${folders.size} 个收藏夹",
                badgeText = if (isLoggedIn && isCookieExpired) "需重登" else null,
                isBadgeError = isLoggedIn && isCookieExpired,
                onClick = { onOpenPage(SettingsPage.ACCOUNT_FOLDERS) }
            )
        }
        item(key = "nav_ai_catalog", contentType = "settings_nav") {
            SettingsGroupNavCard(
                icon = Icons.Rounded.AutoAwesome,
                title = SettingsPage.AI_CATALOG.title,
                subtitle = aiSummary,
                badgeText = if (isRecleaning) "清洗中" else null,
                isBadgeError = false,
                onClick = { onOpenPage(SettingsPage.AI_CATALOG) }
            )
        }
        item(key = "nav_backup", contentType = "settings_nav") {
            SettingsGroupNavCard(
                icon = Icons.Rounded.UploadFile,
                title = SettingsPage.BACKUP.title,
                subtitle = if (folders.isNotEmpty()) {
                    "已本地缓存 ${folders.size} 个收藏夹 · 支持 JSON 导出与恢复"
                } else {
                    "从本地 JSON 备份文件一键恢复曲库与歌单"
                },
                onClick = { onOpenPage(SettingsPage.BACKUP) }
            )
        }
        item(key = "about", contentType = "about") {
            Spacer(modifier = Modifier.height(2.dp))
            AboutSectionHost(viewModel = viewModel)
        }
    }
}

@Composable
private fun SettingsGroupNavCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badgeText: String? = null,
    isBadgeError: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!badgeText.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isBadgeError) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            }
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isBadgeError) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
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
    val isWarningTone = feedback.isWarning
    val isErrorTone = !feedback.isSuccess && !feedback.isWarning

    val containerColor = when {
        isErrorTone -> MaterialTheme.colorScheme.errorContainer
        isWarningTone -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = when {
        isErrorTone -> MaterialTheme.colorScheme.onErrorContainer
        isWarningTone -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    val icon = when {
        isErrorTone -> Icons.Rounded.ErrorOutline
        isWarningTone -> Icons.Rounded.WarningAmber
        else -> Icons.Rounded.CheckCircleOutline
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(12.dp),
        color = containerColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(16.dp)
            )
            Text(
                text = feedback.message,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor,
                modifier = Modifier.weight(1f)
            )
        }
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
        }.getOrNull().orEmpty().ifBlank { "未知" }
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
                enabled = !isCheckingUpdate && currentVersion != "未知",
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                                text = release.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    if (release.htmlUrl.isNotBlank()) {
                        TextButton(
                            onClick = { openExternalUrl(release.htmlUrl) },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("查看完整更新日志", style = MaterialTheme.typography.labelMedium)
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

