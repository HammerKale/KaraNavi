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
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.repository.NamedBackupFile
import com.karanavi.app.domain.model.CastQualityPreference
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
internal fun AiConfigSectionHost(viewModel: SettingsViewModel) {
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
internal fun ConversationalAiSectionHost(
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
