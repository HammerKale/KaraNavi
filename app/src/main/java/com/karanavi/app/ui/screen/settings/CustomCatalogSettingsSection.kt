package com.karanavi.app.ui.screen.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karanavi.app.domain.model.CustomCatalogInfo

@Composable
internal fun CustomCatalogSectionHost(
    viewModel: SettingsViewModel,
    onImportCsvClick: () -> Unit,
    onExportTemplateClick: () -> Unit
) {
    val customCatalogs by viewModel.customCatalogs.collectAsStateWithLifecycle()
    val builtInCount by viewModel.builtInCatalogCount.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImportingCatalog.collectAsStateWithLifecycle()
    val feedback by viewModel.catalogFeedback.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.ensureBuiltInCatalogLoaded()
    }

    var deletingCatalog by remember { mutableStateOf<CustomCatalogInfo?>(null) }
    var showFormatGuide by remember { mutableStateOf(false) }

    val customSongTotal = remember(customCatalogs) { customCatalogs.sumOf { it.songCount } }

    SettingsCard(
        icon = Icons.Rounded.LibraryMusic,
        title = "本地识别曲库",
        subtitle = "清洗时将优先匹配下列曲目库信息，命中的条目默认跳过 AI 清洗"
    ) {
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
                        text = "内置曲库 · 偶像大师",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            builtInCount < 0 -> "加载中..."
                            builtInCount == 0 -> "未检测到内置曲库条目"
                            else -> "${builtInCount}个歌曲条目"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = "默认启用",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }

        if (customCatalogs.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "自定义曲库（${customCatalogs.size} 个文件 · ${customSongTotal}个歌曲条目）",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                customCatalogs.forEach { catalog ->
                    CustomCatalogItemRow(
                        catalog = catalog,
                        onDeleteClick = { deletingCatalog = catalog }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = onImportCsvClick,
                enabled = !isImporting,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "导入中...",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.UploadFile,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "导入 CSV 曲库",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedButton(
                onClick = onExportTemplateClick,
                enabled = !isImporting,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "导出示例模板",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(
                onClick = { showFormatGuide = true },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "查看 CSV 格式说明",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        FeedbackBanner(feedback = feedback)
    }

    deletingCatalog?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingCatalog = null },
            title = { Text("移除自定义曲库？") },
            text = {
                Text("将删除「${target.displayName}」（${target.songCount}个歌曲条目）。已写入本地数据库的曲目不会被删除，但后续同步与重洗不再使用该曲库表。")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteCustomCatalog(target.id, target.displayName)
                        deletingCatalog = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("移除")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { deletingCatalog = null }) {
                    Text("取消")
                }
            }
        )
    }

    if (showFormatGuide) {
        CustomCatalogFormatDialog(onDismiss = { showFormatGuide = false })
    }
}

@Composable
private fun CustomCatalogItemRow(
    catalog: CustomCatalogInfo,
    onDeleteClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = catalog.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${catalog.songCount}个歌曲条目",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onDeleteClick) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "删除曲库",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

private const val CUSTOM_CSV_SAMPLE_BLOCK =
    "曲名,演唱者,所属企划,语种,关键词\n" +
        "Snow halation,μ's,LoveLive!,日语,ラブライブ/缪斯\n" +
        "晴天,周杰伦,,国语,"

private const val CUSTOM_CSV_RULES_TEXT =
    "• 曲名（必填）：标准曲目名，自动支持括号/噪音剥离、数字还原与同名消歧。\n" +
        "• 演唱者（可选）：多人用 / 分隔，支持写「角色(CV:声优)」或单独增加 CV 列。\n" +
        "• 所属企划（可选）：多企划用 / 分隔，多级分类可用 > 连接（如 LoveLive! > μ's）；留空则不强制归类。\n" +
        "• 语种（可选）：国语 / 粤语 / 日语 / 韩语 / 英语 / 其他；留空由本地规则自动判定。\n" +
        "• 关键词（可选）：用 / 分隔企划简称或别名，帮助短曲名精准命中与防误判。"

private const val CUSTOM_CSV_FULL_GUIDE_TEXT =
    "KaraNavi 自定义曲库 CSV 格式说明\n" +
        "支持 UTF-8 与 Excel 默认 GBK 编码，自动识别表头，也可直接复用与内置偶像大师曲库相同的三列格式。\n\n" +
        "示例：\n" +
        CUSTOM_CSV_SAMPLE_BLOCK + "\n\n" +
        "字段说明：\n" +
        CUSTOM_CSV_RULES_TEXT

@Composable
private fun CustomCatalogFormatDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义曲库 CSV 格式说明") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "支持 UTF-8 与 Excel 默认 GBK 编码，自动识别表头，也可直接复用与内置偶像大师曲库相同的三列格式：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = CUSTOM_CSV_SAMPLE_BLOCK,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Text(
                    text = CUSTOM_CSV_RULES_TEXT,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        dismissButton = {
            FilledTonalButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("KaraNavi CSV格式说明", CUSTOM_CSV_FULL_GUIDE_TEXT))
                    Toast.makeText(context, "已复制 CSV 格式说明", Toast.LENGTH_SHORT).show()
                }
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "复制说明",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(
                    text = "知道了",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    )
}
