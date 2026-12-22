package com.karanavi.app.ui.screen.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karanavi.app.data.repository.ManualLlmPromptSummary
import com.karanavi.app.domain.model.UserErrorFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_DIRECT_SHARE_CHARS = 100_000

@Composable
internal fun ConversationalAiSection(
    hasFolders: Boolean,
    isPreparingPrompts: Boolean,
    isApplyingManualAi: Boolean,
    manualAiFeedback: TestFeedback?,
    onOpenExportClick: () -> Unit,
    onOpenImportClick: () -> Unit
) {
    SettingsCard(
        icon = Icons.AutoMirrored.Rounded.Chat,
        title = "AI 手动清洗",
        subtitle = "无需配置 API Key，将待清洗曲目与规则提示词导出给任意 AI 对话，再把结果粘贴或导入回填即可"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = onOpenExportClick,
                enabled = hasFolders && !isPreparingPrompts,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                if (isPreparingPrompts) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("生成中...", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                } else {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("导出提示词", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
            }

            Button(
                onClick = onOpenImportClick,
                enabled = hasFolders && !isApplyingManualAi,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("回填结果", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
        }

        AnimatedVisibility(visible = manualAiFeedback != null) {
            FeedbackBanner(feedback = manualAiFeedback)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PromptExportDialog(
    scopeLabel: String,
    summary: ManualLlmPromptSummary?,
    isLoading: Boolean,
    includeCatalogDirectHits: Boolean,
    batchSize: Int,
    onToggleIncludeCatalog: (Boolean) -> Unit,
    onBatchSizeChange: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedBatchIdx by remember(summary) { mutableIntStateOf(0) }
    var copiedBatchIndices by remember(summary) { mutableStateOf(emptySet<Int>()) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val saveTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val textToSave = summary?.fullExportText.orEmpty()
        if (uri == null || textToSave.isBlank()) return@rememberLauncherForActivityResult
        scope.launch {
            val writeResult = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(textToSave.toByteArray(Charsets.UTF_8))
                    } ?: error("无法写入目标文件")
                }
            }
            writeResult.onSuccess {
                Toast.makeText(context, "已导出全部待清洗提示词", Toast.LENGTH_SHORT).show()
            }.onFailure { error ->
                Toast.makeText(
                    context,
                    "导出失败：${UserErrorFormatter.format(error, "无法写入文件")}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "导出待清洗提示词",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "作用范围：$scopeLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text("完成")
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            FilterChip(
                selected = includeCatalogDirectHits,
                onClick = { onToggleIncludeCatalog(!includeCatalogDirectHits) },
                enabled = !isLoading,
                leadingIcon = if (includeCatalogDirectHits) {
                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                } else null,
                label = { Text("包含曲库直匹配条目", style = MaterialTheme.typography.labelMedium) }
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "每批条数:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                listOf(100, 200, 300, 500).forEach { sizeOption ->
                    FilterChip(
                        selected = batchSize == sizeOption,
                        onClick = { if (batchSize != sizeOption) onBatchSizeChange(sizeOption) },
                        enabled = !isLoading,
                        label = { Text("$sizeOption", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            when {
                isLoading || summary == null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                summary.totalSongs == 0 -> {
                    Text(
                        text = "本地曲库为空，请先同步 Bilibili 收藏夹或离线导入后再生成提示词",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                summary.candidateCount == 0 -> {
                    Text(
                        text = "当前 ${summary.totalSongs} 首曲目均已由本地识别曲库直接命中或人工编辑；如需全量导出，可勾选上方“包含曲库直匹配条目”",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                else -> {
                    val batches = summary.batches
                    val safeIdx = selectedBatchIdx.coerceIn(0, batches.lastIndex)
                    val activeBatch = batches[safeIdx]

                    Text(
                        text = "待清洗 ${summary.candidateCount} 首（已自动跳过 ${summary.skippedCount} 首），当前每批 $batchSize 首共 ${batches.size} 批：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (batches.size > 1) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            batches.forEachIndexed { idx, batch ->
                                val isCopied = batch.batchIndex in copiedBatchIndices
                                FilterChip(
                                    selected = idx == safeIdx,
                                    onClick = { selectedBatchIdx = idx },
                                    label = {
                                        Text(
                                            text = buildString {
                                                append("第${batch.batchIndex}批 (${batch.itemCount}首)")
                                                if (isCopied) append(" ✓")
                                            },
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val preview = remember(activeBatch.promptText) {
                            if (activeBatch.promptText.length > 1200) {
                                activeBatch.promptText.take(1200) + "\n...（预览已截断，复制/导出将包含完整内容）"
                            } else {
                                activeBatch.promptText
                            }
                        }
                        Text(
                            text = preview,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 12,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(12.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                copyToClipboard(
                                    context = context,
                                    label = "KaraNavi AI Prompt",
                                    text = activeBatch.promptText
                                )
                                copiedBatchIndices = copiedBatchIndices + activeBatch.batchIndex
                                Toast.makeText(
                                    context,
                                    "已复制第 ${activeBatch.batchIndex} 批提示词（${activeBatch.itemCount} 首），去 AI 对话发送即可",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                if (batches.size > 1) "复制第${activeBatch.batchIndex}批" else "复制提示词",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                if (activeBatch.promptText.length > MAX_DIRECT_SHARE_CHARS) {
                                    Toast.makeText(
                                        context,
                                        "本批文本过长，请点击下方导出 .txt 文件或减小每批条数",
                                        Toast.LENGTH_LONG
                                    ).show()
                                    return@FilledTonalButton
                                }
                                runCatching {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, activeBatch.promptText)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "发送本批提示词给 AI"))
                                }.onFailure {
                                    Toast.makeText(context, "无法唤起系统分享，请改用复制或导出文件", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "分享", modifier = Modifier.size(16.dp))
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = { saveTxtLauncher.launch("karanavi_ai_prompts.txt") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "导出全部 ${summary.candidateCount} 首为 .txt 文件（适合传电脑处理）",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ManualAiResultImportDialog(
    isApplying: Boolean,
    feedback: TestFeedback?,
    onApplyText: (text: String, onSuccess: () -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rawText by remember { mutableStateOf("") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val openFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val readResult = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        ?: error("无法读取所选文件")
                }
            }
            readResult.onSuccess { text ->
                rawText = text
            }.onFailure { error ->
                Toast.makeText(
                    context,
                    "读取失败：${UserErrorFormatter.format(error, "无法读取文件")}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isApplying) onDismiss() },
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "回填 AI 清洗结果",
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "粘贴 AI 返回的 JSON 文本或选择 JSON 文件",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val pasted = readFromClipboard(context)
                        if (pasted.isNullOrBlank()) {
                            Toast.makeText(context, "剪贴板为空或不包含文本", Toast.LENGTH_SHORT).show()
                        } else {
                            rawText = pasted
                        }
                    },
                    enabled = !isApplying,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("粘贴剪贴板", style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = {
                        openFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    enabled = !isApplying,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("从文件读取", style = MaterialTheme.typography.labelMedium)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = rawText,
                onValueChange = { rawText = it },
                enabled = !isApplying,
                label = { Text("AI 返回的 JSON 内容") },
                placeholder = {
                    Text(
                        "{\n  \"items\": [\n    { \"id\": 12, \"song\": \"歌曲名\", \"artist\": \"歌手名\", \"ip\": null, \"lang\": \"日语\" }\n  ]\n}",
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                minLines = 6,
                maxLines = 11,
                modifier = Modifier.fillMaxWidth()
            )

            AnimatedVisibility(visible = feedback != null) {
                FeedbackBanner(feedback = feedback)
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isApplying
                ) {
                    Text("关闭")
                }
                Spacer(modifier = Modifier.width(12.dp))
                Button(
                    onClick = {
                        onApplyText(rawText) {
                            rawText = ""
                        }
                    },
                    enabled = !isApplying && rawText.isNotBlank()
                ) {
                    if (isApplying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("解析应用中...")
                    } else {
                        Text("解析并应用")
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun readFromClipboard(context: Context): String? {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = clipboard.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}
