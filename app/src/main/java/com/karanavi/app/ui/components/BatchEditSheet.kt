package com.karanavi.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.domain.model.SongLanguage

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BatchEditSheet(
    selectedCount: Int,
    availableCategories: List<CategoryWithCount>,
    onDismiss: () -> Unit,
    onCreateCategory: (String, onCreated: (Long) -> Unit) -> Unit,
    onApply: (categoryIds: List<Long>, replaceCategories: Boolean, language: String?) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var replaceCategories by remember { mutableStateOf(false) }
    var selectedLanguage by remember { mutableStateOf<String?>(null) }
    val selectedCatIds = remember { mutableStateListOf<Long>() }
    var showClearCategoriesConfirm by remember { mutableStateOf(false) }

    val isClearingAllCategories = replaceCategories && selectedCatIds.isEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "批量调整（$selectedCount 首歌曲）",
                    style = MaterialTheme.typography.titleLarge
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "批量修改语言（可选）",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = selectedLanguage == null,
                        onClick = { selectedLanguage = null },
                        label = { Text("保持原样") }
                    )
                    SongLanguage.displayOrder.forEach { lang ->
                        FilterChip(
                            selected = selectedLanguage == lang.label,
                            onClick = { selectedLanguage = lang.label },
                            label = { Text(lang.label) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "分类调整方式",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !replaceCategories,
                        onClick = { replaceCategories = false },
                        label = { Text("追加到现有分类") }
                    )
                    FilterChip(
                        selected = replaceCategories,
                        onClick = { replaceCategories = true },
                        label = { Text("覆盖原有分类") }
                    )
                }

                if (isClearingAllCategories) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "提示：当前未勾选任何目标分类，应用后将清空所选 $selectedCount 首曲目的全部已有分类。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                CategoryPickerSection(
                    title = "选择目标分类（可多选）",
                    availableCategories = availableCategories,
                    selectedCategoryIds = selectedCatIds.toList(),
                    onToggleCategory = { catId ->
                        if (selectedCatIds.contains(catId)) selectedCatIds.remove(catId)
                        else selectedCatIds.add(catId)
                    },
                    onCreateCategory = onCreateCategory
                )

                Spacer(modifier = Modifier.height(12.dp))
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(onClick = onDismiss) {
                    Text("取消")
                }
                Spacer(modifier = Modifier.width(12.dp))
                Button(
                    onClick = {
                        if (isClearingAllCategories) {
                            showClearCategoriesConfirm = true
                        } else {
                            onApply(selectedCatIds.toList(), replaceCategories, selectedLanguage)
                        }
                    },
                    enabled = selectedCatIds.isNotEmpty() || replaceCategories || selectedLanguage != null,
                    colors = if (isClearingAllCategories) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    }
                ) {
                    Text(if (isClearingAllCategories) "清空分类并应用" else "应用修改")
                }
            }
        }
    }

    if (showClearCategoriesConfirm) {
        AlertDialog(
            onDismissRequest = { showClearCategoriesConfirm = false },
            title = { Text("确认清空分类？") },
            text = {
                Text("未选择任何目标分类且开启了「覆盖原有分类」，确认将清除所选 $selectedCount 首歌曲的全部已有分类。")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearCategoriesConfirm = false
                        onApply(emptyList(), true, selectedLanguage)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("确认清空")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showClearCategoriesConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }
}
