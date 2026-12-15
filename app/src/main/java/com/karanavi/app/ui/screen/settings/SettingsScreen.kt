package com.karanavi.app.ui.screen.settings

import android.provider.DocumentsContract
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
import com.karanavi.app.cast.CastQualityPreference
import com.karanavi.app.cast.DlnaDevice
import com.karanavi.app.cast.PlayTargetMode
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.repository.NamedBackupFile
import com.karanavi.app.domain.model.ThemeMode
import com.karanavi.app.service.SyncService
import com.karanavi.app.ui.components.BiliAvatarImage
import com.karanavi.app.ui.components.BiliCookieInputSheet
import com.karanavi.app.ui.components.BiliQrLoginSheet
import com.karanavi.app.ui.components.ClearFolderCacheConfirmDialog
import com.karanavi.app.ui.components.FolderManagementDialogHost
import com.karanavi.app.ui.components.PostLoginFolderImportDialog
import com.karanavi.app.ui.components.SubScreenTopBar
import com.karanavi.app.ui.components.TrashBinSheet
import com.karanavi.app.ui.components.formatFolderSyncTime
import com.karanavi.app.ui.util.BiliPlayerLauncher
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
                AboutSection()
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
            onConfirmAddFolder = { info ->
                viewModel.confirmAddFolder(info) { params ->
                    SyncService.startSync(
                        context = context,
                        mediaId = params.mediaId,
                        apiKey = params.aiConfig.apiKey,
                        baseUrl = params.aiConfig.baseUrl,
                        model = params.aiConfig.model
                    )
                }
            },
            onConfirmAddFolders = { infos ->
                viewModel.confirmAddFolders(infos) { ids, aiConfig ->
                    SyncService.startBatchSync(
                        context = context,
                        mediaIds = ids,
                        apiKey = aiConfig.apiKey,
                        baseUrl = aiConfig.baseUrl,
                        model = aiConfig.model
                    )
                }
            },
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
                viewModel.confirmAddFolders(infos) { ids, aiConfig ->
                    SyncService.startBatchSync(
                        context = context,
                        mediaIds = ids,
                        apiKey = aiConfig.apiKey,
                        baseUrl = aiConfig.baseUrl,
                        model = aiConfig.model
                    )
                    Toast.makeText(context, "已开始后台导入并同步 ${ids.size} 个收藏夹", Toast.LENGTH_SHORT).show()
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
private fun ThemeSectionHost(viewModel: SettingsViewModel) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val showSongCovers by viewModel.showSongCovers.collectAsStateWithLifecycle()
    ThemeSection(
        themeMode = themeMode,
        showSongCovers = showSongCovers,
        onThemeSelected = viewModel::setThemeMode,
        onToggleShowSongCovers = viewModel::setShowSongCovers
    )
}

@Composable
private fun BiliCastAndAccountSectionHost(
    viewModel: SettingsViewModel,
    onOpenQrLogin: () -> Unit,
    onOpenCookieInput: () -> Unit
) {
    val context = LocalContext.current
    val playTargetMode by viewModel.playTargetMode.collectAsStateWithLifecycle()
    val castQualityPreference by viewModel.castQualityPreference.collectAsStateWithLifecycle()
    val savedDlnaDevice by viewModel.savedDlnaDevice.collectAsStateWithLifecycle()
    val biliCookie by viewModel.biliCookie.collectAsStateWithLifecycle()
    val biliUserSummary by viewModel.biliUserSummary.collectAsStateWithLifecycle()
    val biliUserMid by viewModel.biliUserMid.collectAsStateWithLifecycle()
    val biliUserName by viewModel.biliUserName.collectAsStateWithLifecycle()
    val biliUserAvatar by viewModel.biliUserAvatar.collectAsStateWithLifecycle()
    val isCookieExpired by viewModel.isCookieExpired.collectAsStateWithLifecycle()
    val accountFeedback by viewModel.accountFeedback.collectAsStateWithLifecycle()

    BiliCastAndAccountSection(
        playTargetMode = playTargetMode,
        castQualityPreference = castQualityPreference,
        savedDlnaDevice = savedDlnaDevice,
        biliCookie = biliCookie,
        biliUserSummary = biliUserSummary,
        biliUserMid = biliUserMid,
        biliUserName = biliUserName,
        biliUserAvatar = biliUserAvatar,
        isCookieExpired = isCookieExpired,
        accountFeedback = accountFeedback,
        onSelectPlayTargetMode = viewModel::setPlayTargetMode,
        onSelectCastQuality = viewModel::setCastQualityPreference,
        onOpenCastPicker = {
            val manager = BiliPlayerLauncher.castManager
            if (manager != null) {
                manager.openDevicePicker()
            } else {
                Toast.makeText(context, "投屏管理器尚未初始化", Toast.LENGTH_SHORT).show()
            }
        },
        onOpenQrLogin = onOpenQrLogin,
        onOpenCookieInput = onOpenCookieInput,
        onLogout = {
            viewModel.logoutBiliAccount()
            Toast.makeText(context, "已退出Bilibili账号登录", Toast.LENGTH_SHORT).show()
        }
    )
}

@Composable
private fun LocalBackupSectionHost(
    viewModel: SettingsViewModel,
    hasFolders: Boolean,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit
) {
    val isExportingBackup by viewModel.isExportingBackup.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val importFeedback by viewModel.importFeedback.collectAsStateWithLifecycle()

    LocalBackupSection(
        hasFolders = hasFolders,
        isExporting = isExportingBackup,
        isImporting = isImporting,
        feedback = importFeedback,
        onExportClick = onExportClick,
        onImportClick = onImportClick
    )
}

@Composable
private fun AiConfigSectionHost(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val aiConfig by viewModel.aiConfig.collectAsStateWithLifecycle()
    val testFeedback by viewModel.testFeedback.collectAsStateWithLifecycle()
    val isTesting by viewModel.isTesting.collectAsStateWithLifecycle()
    val availableModels by viewModel.availableModels.collectAsStateWithLifecycle()
    val isFetchingModels by viewModel.isFetchingModels.collectAsStateWithLifecycle()
    val isRecleaning by viewModel.isRecleaning.collectAsStateWithLifecycle()
    val recleanStatusText by viewModel.recleanStatusText.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val activeFolderId by viewModel.activeFolderId.collectAsStateWithLifecycle()

    val recleanScopeLabel = remember(folders, activeFolderId) {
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

    var draftApiKey by remember(aiConfig.apiKey) { mutableStateOf(aiConfig.apiKey) }
    var draftBaseUrl by remember(aiConfig.baseUrl) { mutableStateOf(aiConfig.baseUrl) }
    var draftModel by remember(aiConfig.model) { mutableStateOf(aiConfig.model) }
    var showModelPickerDialog by remember { mutableStateOf(false) }

    AiConfigSection(
        presets = viewModel.presets,
        apiKey = draftApiKey,
        baseUrl = draftBaseUrl,
        model = draftModel,
        isAiDirty = draftApiKey.trim() != aiConfig.apiKey ||
            draftBaseUrl.trim() != aiConfig.baseUrl ||
            draftModel.trim() != aiConfig.model,
        testFeedback = testFeedback,
        isTesting = isTesting,
        isFetchingModels = isFetchingModels,
        isRecleaning = isRecleaning,
        recleanStatusText = recleanStatusText,
        canReclean = folders.isNotEmpty(),
        recleanScopeLabel = recleanScopeLabel,
        availableModels = availableModels,
        onSelectPreset = { preset ->
            if (preset.name == "自定义") {
                draftApiKey = ""
                draftBaseUrl = ""
                draftModel = ""
                viewModel.saveAiConfig("", "", "")
            } else {
                draftBaseUrl = preset.baseUrl
                draftModel = preset.defaultModel
                viewModel.saveAiConfig(draftApiKey, preset.baseUrl, preset.defaultModel)
            }
        },
        onApiKeyChange = { draftApiKey = it },
        onBaseUrlChange = { draftBaseUrl = it },
        onModelChange = { draftModel = it },
        onSaveConfig = {
            viewModel.saveAiConfig(draftApiKey, draftBaseUrl, draftModel)
            Toast.makeText(context, "已保存AI配置", Toast.LENGTH_SHORT).show()
        },
        onTestConnection = {
            viewModel.testConnection(draftApiKey, draftBaseUrl, draftModel)
        },
        onFetchModels = {
            viewModel.fetchModels(draftApiKey, draftBaseUrl, draftModel) {
                showModelPickerDialog = true
            }
        },
        onRecleanLocalLibrary = {
            viewModel.recleanLocalLibrary(draftApiKey, draftBaseUrl, draftModel)
        },
        onOpenModelPicker = { showModelPickerDialog = true }
    )

    if (showModelPickerDialog) {
        ModelPickerDialog(
            availableModels = availableModels,
            currentModel = draftModel,
            onDismiss = { showModelPickerDialog = false },
            onSelectModel = { modelName ->
                draftModel = modelName
                viewModel.saveAiConfig(draftApiKey, draftBaseUrl, modelName)
                showModelPickerDialog = false
                Toast.makeText(context, "已选择模型: $modelName", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun ConversationalAiSectionHost(
    viewModel: SettingsViewModel,
    onOpenExportClick: () -> Unit,
    onOpenImportClick: () -> Unit
) {
    val isPreparingPrompts by viewModel.isPreparingPrompts.collectAsStateWithLifecycle()
    val isApplyingManualAi by viewModel.isApplyingManualAi.collectAsStateWithLifecycle()
    val manualAiFeedback by viewModel.manualAiFeedback.collectAsStateWithLifecycle()

    ConversationalAiSection(
        isPreparingPrompts = isPreparingPrompts,
        isApplyingManualAi = isApplyingManualAi,
        manualAiFeedback = manualAiFeedback,
        onOpenExportClick = onOpenExportClick,
        onOpenImportClick = onOpenImportClick
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun BiliCastAndAccountSection(
    playTargetMode: PlayTargetMode,
    castQualityPreference: CastQualityPreference,
    savedDlnaDevice: DlnaDevice?,
    biliCookie: String,
    biliUserSummary: String,
    biliUserMid: Long,
    biliUserName: String,
    biliUserAvatar: String,
    isCookieExpired: Boolean,
    accountFeedback: TestFeedback?,
    onSelectPlayTargetMode: (PlayTargetMode) -> Unit,
    onSelectCastQuality: (CastQualityPreference) -> Unit,
    onOpenCastPicker: () -> Unit,
    onOpenQrLogin: () -> Unit,
    onOpenCookieInput: () -> Unit,
    onLogout: () -> Unit
) {
    val isLoggedIn = biliCookie.isNotBlank()
    val displayName = biliUserName.ifBlank {
        biliUserSummary.substringBefore(" (UID").trim().ifBlank { "Cookie已配置" }
    }
    SettingsCard(
        icon = Icons.Rounded.Cast,
        title = "账号管理与投屏播放",
        subtitle = "登录后可便捷同步和管理您的收藏夹"
    ) {
        Text(
            text = "默认点歌方式",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val modes = PlayTargetMode.entries
            modes.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = playTargetMode == mode,
                    onClick = { onSelectPlayTargetMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                    icon = {},
                    label = {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "偏好投屏画质",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val qualities = CastQualityPreference.entries
            qualities.forEachIndexed { index, pref ->
                SegmentedButton(
                    selected = castQualityPreference == pref,
                    onClick = { onSelectCastQuality(pref) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = qualities.size),
                    icon = {},
                    label = {
                        Text(
                            text = pref.label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (savedDlnaDevice != null) {
                            "默认电视：${savedDlnaDevice.friendlyName}"
                        } else {
                            "暂未绑定默认投屏设备"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = savedDlnaDevice?.locationUrl ?: "点歌时将自动扫描局域网DLNA设备",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onOpenCastPicker,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(
                        imageVector = if (savedDlnaDevice != null) {
                            Icons.Rounded.CastConnected
                        } else {
                            Icons.Rounded.Cast
                        },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "设备列表",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp))

        Text(
            text = "Bilibili登录态",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = when {
                isLoggedIn && isCookieExpired -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                isLoggedIn -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                else -> MaterialTheme.colorScheme.surfaceContainer
            },
            border = when {
                isLoggedIn && isCookieExpired -> BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                isLoggedIn -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                else -> null
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isLoggedIn) {
                    BiliAvatarImage(
                        url = biliUserAvatar,
                        contentDescription = displayName,
                        placeholderIconSize = 22.dp,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isLoggedIn && isCookieExpired -> "$displayName（登录态已失效）"
                            isLoggedIn -> displayName
                            else -> "当前为游客模式"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isLoggedIn && isCookieExpired) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isLoggedIn && biliUserMid > 0L) {
                        Text(
                            text = "UID $biliUserMid",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isCookieExpired) {
                                MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = when {
                            isLoggedIn && isCookieExpired ->
                                "Cookie已过期，请重新扫码或更新Cookie"
                            isLoggedIn ->
                                "同步收藏夹与DLNA投屏取流均会自动携带该账号Cookie"
                            else ->
                                "可正常投屏并手动导入收藏夹"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isLoggedIn && isCookieExpired) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onOpenQrLogin,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "扫码登录",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false
                )
            }
            FilledTonalButton(
                onClick = onOpenCookieInput,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(if (isLoggedIn) 1.18f else 1f)
                    .height(40.dp)
            ) {
                Icon(Icons.Rounded.VpnKey, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isLoggedIn) "更新Cookie" else "配置Cookie",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false
                )
            }
            if (isLoggedIn) {
                OutlinedButton(
                    onClick = onLogout,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(0.92f)
                        .height(40.dp)
                ) {
                    Text(
                        text = "退出登录",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        if (accountFeedback != null) {
            Spacer(modifier = Modifier.height(10.dp))
            val bg = when {
                !accountFeedback.isSuccess -> MaterialTheme.colorScheme.errorContainer
                accountFeedback.isWarning -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.primaryContainer
            }
            val fg = when {
                !accountFeedback.isSuccess -> MaterialTheme.colorScheme.onErrorContainer
                accountFeedback.isWarning -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.colorScheme.onPrimaryContainer
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = bg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = accountFeedback.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = fg,
                    modifier = Modifier.padding(10.dp)
                )
            }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeSection(
    themeMode: ThemeMode,
    showSongCovers: Boolean,
    onThemeSelected: (ThemeMode) -> Unit,
    onToggleShowSongCovers: (Boolean) -> Unit
) {
    SettingsCard(
        icon = Icons.Rounded.Tune,
        title = "主题"
    ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val modes = ThemeMode.entries
            modes.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = themeMode == mode,
                    onClick = { onThemeSelected(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                    icon = {},
                    label = {
                        Text(
                            text = mode.title,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                )
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "列表显示视频封面",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "开启后在歌曲卡片左侧显示缩略图，点击封面可收藏歌曲",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = showSongCovers,
                onCheckedChange = onToggleShowSongCovers
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FolderDataManagementSection(
    folders: List<FolderWithStats>,
    activeFolderId: Long,
    onSelectFolder: (Long) -> Unit,
    onAddFolderClick: () -> Unit,
    onOpenFolderTrashClick: (FolderWithStats) -> Unit,
    onClearFolderCacheClick: (FolderWithStats) -> Unit,
    onDeleteFolderClick: (FolderWithStats) -> Unit,
    onClearAllDbClick: () -> Unit
) {
    SettingsCard(
        icon = Icons.Rounded.VideoLibrary,
        title = "收藏夹与数据管理",
        subtitle = "独立管理各个Bilibili收藏夹"
    ) {
        if (folders.isEmpty()) {
            Text(
                text = "当前暂未添加任何收藏夹，请先点击下方“新增收藏夹”或离线导入数据包",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                folders.forEach { folder ->
                    androidx.compose.runtime.key(folder.mediaId) {
                        FolderManagementCard(
                            folder = folder,
                            isActive = activeFolderId == folder.mediaId,
                            onSelectFolder = onSelectFolder,
                            onOpenFolderTrashClick = onOpenFolderTrashClick,
                            onClearFolderCacheClick = onClearFolderCacheClick,
                            onDeleteFolderClick = onDeleteFolderClick
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onClearAllDbClick,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "清空全部数据",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Button(
                onClick = onAddFolderClick,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "新增收藏夹",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FolderManagementCard(
    folder: FolderWithStats,
    isActive: Boolean,
    onSelectFolder: (Long) -> Unit,
    onOpenFolderTrashClick: (FolderWithStats) -> Unit,
    onClearFolderCacheClick: (FolderWithStats) -> Unit,
    onDeleteFolderClick: (FolderWithStats) -> Unit
) {
    val titleText = folder.title.ifBlank { "收藏夹ml${folder.mediaId}" }
    val creatorLabel = folder.creatorName.ifBlank { "未知创建者" }
    val syncTimeLabel = remember(folder.lastSyncTime) { formatFolderSyncTime(folder.lastSyncTime) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = if (isActive) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isActive) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "当前展示",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                text = "创建者: $creatorLabel · ml${folder.mediaId}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${folder.videoCount} 视频 / ${folder.songCount} 曲目 · 上次同步: $syncTimeLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!isActive) {
                    FilledTonalButton(
                        onClick = { onSelectFolder(folder.mediaId) },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text(
                            text = "设为当前",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                OutlinedButton(
                    onClick = { onOpenFolderTrashClick(folder) },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestoreFromTrash,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = if (folder.trashCount > 0) "回收站(${folder.trashCount})" else "回收站",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = { onClearFolderCacheClick(folder) },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text(
                        text = "清空缓存",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                TextButton(
                    onClick = { onDeleteFolderClick(folder) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "删除",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiConfigSection(
    presets: List<AiPreset>,
    apiKey: String,
    baseUrl: String,
    model: String,
    isAiDirty: Boolean,
    testFeedback: TestFeedback?,
    isTesting: Boolean,
    isFetchingModels: Boolean,
    isRecleaning: Boolean,
    recleanStatusText: String,
    canReclean: Boolean,
    recleanScopeLabel: String,
    availableModels: List<String>,
    onSelectPreset: (AiPreset) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onBaseUrlChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onSaveConfig: () -> Unit,
    onTestConnection: () -> Unit,
    onFetchModels: () -> Unit,
    onRecleanLocalLibrary: () -> Unit,
    onOpenModelPicker: () -> Unit
) {
    var apiKeyVisible by remember { mutableStateOf(false) }
    var isExpanded by remember { mutableStateOf(apiKey.isNotBlank()) }

    SettingsCard(
        icon = Icons.Rounded.Psychology,
        title = "AI自动清洗配置",
        subtitle = "配置兼容OpenAI接口的模型后，同步新曲目时会自动进行AI清洗；留空则使用本地规则清洗"
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { isExpanded = !isExpanded }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (apiKey.isBlank()) {
                        "未配置模型·当前使用本地规则"
                    } else {
                        "已配置模型：${model.ifBlank { "默认模型" }}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (isExpanded) "收起 API 配置" else "展开 API 配置",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "服务商预设",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(modifier = Modifier.height(6.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            presets.forEach { preset ->
                val isSelected = (preset.name == "自定义" && presets.none { it.name != "自定义" && it.baseUrl == baseUrl.trim() }) ||
                    (preset.baseUrl.isNotBlank() && baseUrl.trim().startsWith(preset.baseUrl))

                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectPreset(preset) },
                    label = { Text(preset.name, style = MaterialTheme.typography.labelMedium) }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = apiKey,
            onValueChange = onApiKeyChange,
            label = { Text("API Key") },
            placeholder = { Text("例如：sk-xxxxxx") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = if (apiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                    Icon(
                        imageVector = if (apiKeyVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (apiKeyVisible) "隐藏" else "显示"
                    )
                }
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = baseUrl,
            onValueChange = onBaseUrlChange,
            label = { Text("Base URL") },
            placeholder = { Text("https://api.deepseek.com") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = model,
            onValueChange = onModelChange,
            label = { Text("模型名称 (Model)") },
            placeholder = { Text("deepseek-chat") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        AnimatedVisibility(visible = isAiDirty) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Button(onClick = onSaveConfig) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("保存AI配置", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = onTestConnection,
                enabled = !isTesting && apiKey.isNotBlank(),
                modifier = Modifier.weight(1f)
            ) {
                if (isTesting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("测试中", style = MaterialTheme.typography.labelMedium)
                } else {
                    Icon(Icons.Rounded.TravelExplore, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("检测连通性", style = MaterialTheme.typography.labelMedium)
                }
            }

            Button(
                onClick = onFetchModels,
                enabled = !isFetchingModels && apiKey.isNotBlank(),
                modifier = Modifier.weight(1f)
            ) {
                if (isFetchingModels) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("拉取中", style = MaterialTheme.typography.labelMedium)
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("获取模型列表", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedButton(
            onClick = onRecleanLocalLibrary,
            enabled = canReclean && !isRecleaning && !isTesting && !isFetchingModels,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            if (isRecleaning) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = recleanStatusText.ifBlank { "正在重新清洗..." },
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "重新清洗（$recleanScopeLabel）",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        AnimatedVisibility(visible = testFeedback != null) {
            FeedbackBanner(feedback = testFeedback)
        }

        AnimatedVisibility(visible = availableModels.isNotEmpty()) {
            OutlinedButton(
                onClick = onOpenModelPicker,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "选择模型（共 ${availableModels.size} 个）",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
            }
        }
    }
}

@Composable
private fun LocalBackupSection(
    hasFolders: Boolean,
    isExporting: Boolean,
    isImporting: Boolean,
    feedback: TestFeedback?,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit
) {
    SettingsCard(
        icon = Icons.Rounded.UploadFile,
        title = "本地曲库备份与恢复",
        subtitle = "将收藏夹信息导出至本地或者从本地备份导入恢复"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = onExportClick,
                enabled = hasFolders && !isExporting && !isImporting,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                if (isExporting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("打包中...", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                } else {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("导出备份", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
            }

            Button(
                onClick = onImportClick,
                enabled = !isImporting && !isExporting,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("恢复中...", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                } else {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("导入恢复", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
            }
        }
        AnimatedVisibility(visible = feedback != null) {
            FeedbackBanner(feedback = feedback)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackupExportDialog(
    folders: List<FolderWithStats>,
    isExporting: Boolean,
    onExportSingleFile: (selectedMediaIds: List<Long>, includePlaylistsAndHistory: Boolean) -> Unit,
    onExportSplitFiles: (selectedMediaIds: List<Long>, includePlaylistsAndHistory: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedIds by remember {
        mutableStateOf(folders.map { it.mediaId }.toSet())
    }
    var exportMode by remember { mutableIntStateOf(0) } // 0 = 单文件合并, 1 = 按收藏夹分文件
    var includePlaylistsAndHistory by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导出本地曲库备份") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "选择要导出的收藏夹（${selectedIds.size}/${folders.size}）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = {
                            selectedIds = if (selectedIds.size == folders.size) {
                                emptySet()
                            } else {
                                folders.map { it.mediaId }.toSet()
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (selectedIds.size == folders.size) "清空选择" else "全选",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(folders, key = { it.mediaId }, contentType = { "backup_folder" }) { folder ->
                        val checked = folder.mediaId in selectedIds
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (checked) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                width = if (checked) 1.dp else 0.5.dp,
                                color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    selectedIds = if (checked) {
                                        selectedIds - folder.mediaId
                                    } else {
                                        selectedIds + folder.mediaId
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        selectedIds = if (checked) {
                                            selectedIds - folder.mediaId
                                        } else {
                                            selectedIds + folder.mediaId
                                        }
                                    },
                                    modifier = Modifier.size(34.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = folder.title.ifBlank { "收藏夹ml${folder.mediaId}" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${folder.songCount} 首曲目 · ${folder.videoCount} 视频",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "导出方式",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val modes = listOf("合并为单文件", "按收藏夹分文件")
                    modes.forEachIndexed { idx, label ->
                        SegmentedButton(
                            selected = exportMode == idx,
                            onClick = { exportMode = idx },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size),
                            icon = {},
                            label = {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { includePlaylistsAndHistory = !includePlaylistsAndHistory }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = includePlaylistsAndHistory,
                        onCheckedChange = { includePlaylistsAndHistory = it },
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "同时备份自建歌单与播放历史",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val ids = selectedIds.toList()
                    if (exportMode == 0) {
                        onExportSingleFile(ids, includePlaylistsAndHistory)
                    } else {
                        onExportSplitFiles(ids, includePlaylistsAndHistory)
                    }
                },
                enabled = selectedIds.isNotEmpty() && !isExporting
            ) {
                Text(if (exportMode == 0) "选择保存位置" else "选择导出目录")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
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
private fun AboutSection() {
    SettingsCard(
        icon = Icons.Rounded.Info,
        title = "关于 KaraNavi"
    ) {
        Text(
            text = "为Bilibili收藏夹点歌投屏打造的伴侣应用",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "• 智能清洗：导入收藏夹并自动整理歌曲、歌手和分类信息\n• 原唱/伴奏分P直跳：音轨分P一目了然，点选方便快捷\n• TV投屏：支持DLNA投屏和跳转App，适配多种K歌场景",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ModelPickerDialog(
    availableModels: List<String>,
    currentModel: String,
    onDismiss: () -> Unit,
    onSelectModel: (String) -> Unit
) {
    var modelSearchQuery by remember { mutableStateOf("") }
    val filteredModels = remember(availableModels, modelSearchQuery) {
        if (modelSearchQuery.isBlank()) availableModels
        else availableModels.filter { it.contains(modelSearchQuery.trim(), ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择可用模型（${availableModels.size}）") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = modelSearchQuery,
                    onValueChange = { modelSearchQuery = it },
                    placeholder = { Text("搜索模型，如deepseek, qwen") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = if (modelSearchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { modelSearchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "清除")
                            }
                        }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                if (filteredModels.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "未找到匹配模型",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredModels, key = { it }, contentType = { "model_item" }) { modelName ->
                            val isSelected = currentModel.trim() == modelName
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectModel(modelName) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = modelName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "已选",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}
