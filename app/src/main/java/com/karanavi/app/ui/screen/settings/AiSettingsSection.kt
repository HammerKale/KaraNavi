package com.karanavi.app.ui.screen.settings

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
internal fun LibraryRecleanCardHost(viewModel: SettingsViewModel) {
    val aiConfig by viewModel.aiConfig.collectAsStateWithLifecycle()
    val isRecleaning by viewModel.isRecleaning.collectAsStateWithLifecycle()
    val recleanStatusText by viewModel.recleanStatusText.collectAsStateWithLifecycle()
    val progressCurrent by viewModel.recleanProgressCurrent.collectAsStateWithLifecycle()
    val progressTotal by viewModel.recleanProgressTotal.collectAsStateWithLifecycle()
    val recleanFeedback by viewModel.recleanFeedback.collectAsStateWithLifecycle()
    val isTesting by viewModel.isTesting.collectAsStateWithLifecycle()
    val isFetchingModels by viewModel.isFetchingModels.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val activeFolderId by viewModel.activeFolderId.collectAsStateWithLifecycle()

    var showConfirmDialog by remember { mutableStateOf(false) }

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
    val aiReady = aiConfig.apiKey.isNotBlank() && aiConfig.baseUrl.isNotBlank() && aiConfig.model.isNotBlank()
    val modeSummary = if (aiReady) {
        "本地识别曲库 + AI 模型（${aiConfig.model}）"
    } else {
        "本地识别曲库 + 内置规则清洗"
    }

    SettingsCard(
        icon = Icons.Rounded.AutoFixHigh,
        title = "重新清洗本地曲库",
        subtitle = "在导入自定义曲库或调整 AI 配置后，可一键重新识别歌名、歌手、语种与企划分类（自动保留手动编辑条目）"
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "清洗范围：$recleanScopeLabel",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "当前引擎：$modeSummary",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (isRecleaning) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = recleanStatusText.ifBlank { "正在重新清洗..." },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (progressTotal > 0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "$progressCurrent / $progressTotal",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (progressTotal > 0) {
                    LinearProgressIndicator(
                        progress = { (progressCurrent.toFloat() / progressTotal.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(
                        onClick = viewModel::cancelReclean,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("取消清洗", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        } else {
            Button(
                onClick = { showConfirmDialog = true },
                enabled = folders.isNotEmpty() && !isTesting && !isFetchingModels,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "重新清洗本地曲库",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        AnimatedVisibility(visible = recleanFeedback != null) {
            FeedbackBanner(feedback = recleanFeedback)
        }
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = { Text("确认重新清洗本地曲库？") },
            text = {
                Text(
                    "将对 $recleanScopeLabel 执行重新清洗（$modeSummary）。您手动编辑过的曲目会自动跳过，不会被覆盖。"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDialog = false
                        viewModel.recleanLocalLibrary(aiConfig.apiKey, aiConfig.baseUrl, aiConfig.model)
                    }
                ) {
                    Text("开始清洗")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showConfirmDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
internal fun AiConfigSectionHost(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val aiConfig by viewModel.aiConfig.collectAsStateWithLifecycle()
    val testFeedback by viewModel.testFeedback.collectAsStateWithLifecycle()
    val isTesting by viewModel.isTesting.collectAsStateWithLifecycle()
    val availableModels by viewModel.availableModels.collectAsStateWithLifecycle()
    val isFetchingModels by viewModel.isFetchingModels.collectAsStateWithLifecycle()

    var draftApiKey by remember(aiConfig.apiKey) { mutableStateOf(aiConfig.apiKey) }
    var draftBaseUrl by remember(aiConfig.baseUrl) { mutableStateOf(aiConfig.baseUrl) }
    var draftModel by remember(aiConfig.model) { mutableStateOf(aiConfig.model) }
    var isCustomModeSelected by remember(aiConfig.baseUrl) {
        val trimmed = aiConfig.baseUrl.trim()
        mutableStateOf(
            trimmed.isNotBlank() && viewModel.presets.none {
                it.name != "自定义" && it.baseUrl.equals(trimmed, ignoreCase = true)
            }
        )
    }
    var showModelPickerDialog by remember { mutableStateOf(false) }

    val isUrlInvalid = draftBaseUrl.isNotBlank() && !AiMaintenanceController.isValidHttpUrl(draftBaseUrl)
    val isAiDirty = draftApiKey.trim() != aiConfig.apiKey ||
        draftBaseUrl.trim() != aiConfig.baseUrl ||
        draftModel.trim() != aiConfig.model

    AiConfigSection(
        presets = viewModel.presets,
        apiKey = draftApiKey,
        baseUrl = draftBaseUrl,
        model = draftModel,
        isCustomModeSelected = isCustomModeSelected,
        isUrlInvalid = isUrlInvalid,
        isAiDirty = isAiDirty,
        testFeedback = testFeedback,
        isTesting = isTesting,
        isFetchingModels = isFetchingModels,
        availableModels = availableModels,
        onSelectPreset = { preset ->
            if (preset.name == "自定义") {
                isCustomModeSelected = true
                if (viewModel.presets.any { it.name != "自定义" && it.baseUrl.equals(draftBaseUrl.trim(), ignoreCase = true) }) {
                    draftBaseUrl = ""
                    draftModel = ""
                }
            } else {
                isCustomModeSelected = false
                draftBaseUrl = preset.baseUrl
                draftModel = preset.defaultModel
                viewModel.saveAiConfig(draftApiKey, preset.baseUrl, preset.defaultModel)
            }
        },
        onApiKeyChange = { draftApiKey = it },
        onBaseUrlChange = { newUrl ->
            draftBaseUrl = newUrl
            val trimmed = newUrl.trim()
            isCustomModeSelected = viewModel.presets.none {
                it.name != "自定义" && it.baseUrl.equals(trimmed, ignoreCase = true)
            }
        },
        onModelChange = { draftModel = it },
        onSaveConfig = {
            if (isUrlInvalid) {
                Toast.makeText(context, "Base URL 需以 http:// 或 https:// 开头", Toast.LENGTH_SHORT).show()
                return@AiConfigSection
            }
            viewModel.saveAiConfig(draftApiKey, draftBaseUrl, draftModel)
            Toast.makeText(context, "已保存 AI 配置", Toast.LENGTH_SHORT).show()
        },
        onTestConnection = {
            viewModel.testConnection(draftApiKey, draftBaseUrl, draftModel)
        },
        onFetchModels = {
            viewModel.fetchModels(draftApiKey, draftBaseUrl, draftModel) {
                showModelPickerDialog = true
            }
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
    hasFolders: Boolean,
    onOpenExportClick: () -> Unit,
    onOpenImportClick: () -> Unit
) {
    val isPreparingPrompts by viewModel.isPreparingPrompts.collectAsStateWithLifecycle()
    val isApplyingManualAi by viewModel.isApplyingManualAi.collectAsStateWithLifecycle()
    val manualAiFeedback by viewModel.manualAiFeedback.collectAsStateWithLifecycle()

    ConversationalAiSection(
        hasFolders = hasFolders,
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
    isCustomModeSelected: Boolean,
    isUrlInvalid: Boolean,
    isAiDirty: Boolean,
    testFeedback: TestFeedback?,
    isTesting: Boolean,
    isFetchingModels: Boolean,
    availableModels: List<String>,
    onSelectPreset: (AiPreset) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onBaseUrlChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onSaveConfig: () -> Unit,
    onTestConnection: () -> Unit,
    onFetchModels: () -> Unit,
    onOpenModelPicker: () -> Unit
) {
    var apiKeyVisible by remember { mutableStateOf(false) }
    var isExpanded by remember { mutableStateOf(apiKey.isNotBlank()) }
    val trimmedUrl = baseUrl.trim()

    SettingsCard(
        icon = Icons.Rounded.Psychology,
        title = "AI 自动清洗配置",
        subtitle = "配置兼容 OpenAI 接口的模型后，同步或重新清洗时会自动调用 AI 精洗；留空则仅使用本地曲库与规则"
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
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (apiKey.isBlank()) {
                        "未配置模型 · 当前使用本地规则"
                    } else {
                        "已配置模型：${model.ifBlank { "未填写模型名" }}"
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
                        val isSelected = if (preset.name == "自定义") {
                            isCustomModeSelected
                        } else {
                            !isCustomModeSelected && preset.baseUrl.equals(trimmedUrl, ignoreCase = true)
                        }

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
                    isError = isUrlInvalid,
                    supportingText = if (isUrlInvalid) {
                        { Text("请输入以 http:// 或 https:// 开头的接口地址") }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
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
                        Button(
                            onClick = onSaveConfig,
                            enabled = !isUrlInvalid
                        ) {
                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("保存 AI 配置", style = MaterialTheme.typography.labelMedium)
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
                        enabled = !isTesting && apiKey.isNotBlank() && !isUrlInvalid && baseUrl.isNotBlank() && model.isNotBlank(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("测试中", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        } else {
                            Icon(Icons.Rounded.TravelExplore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("检测连通性", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        }
                    }

                    Button(
                        onClick = onFetchModels,
                        enabled = !isFetchingModels && apiKey.isNotBlank() && !isUrlInvalid && baseUrl.isNotBlank(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                    ) {
                        if (isFetchingModels) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("拉取中", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("获取模型列表", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        }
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
                            .padding(top = 10.dp)
                            .height(40.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.FormatListBulleted,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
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
        modifier = Modifier.imePadding(),
        title = { Text("选择可用模型（${availableModels.size}）") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = modelSearchQuery,
                    onValueChange = { modelSearchQuery = it },
                    placeholder = { Text("搜索模型，如 deepseek, qwen") },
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
                                    .selectable(
                                        selected = isSelected,
                                        role = Role.RadioButton,
                                        onClick = { onSelectModel(modelName) }
                                    ),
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
                                        .heightIn(min = 44.dp)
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
