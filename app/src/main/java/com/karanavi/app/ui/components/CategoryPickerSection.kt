package com.karanavi.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.karanavi.app.data.db.dao.CategoryWithCount

data class CategoryPickerEntry(
    val category: CategoryWithCount,
    val displayName: String
)

/**
 * 将分类列表扁平化排序：已选中分类无视条目数固定置顶，其余按曲目数从多到少排序；
 * 子分类自动拼接父级前缀（如「偶像大师 / 灰姑娘女孩」）。
 */
fun buildFlatSortedCategoryEntries(
    availableCategories: List<CategoryWithCount>,
    selectedCategoryIds: Set<Long> = emptySet()
): List<CategoryPickerEntry> {
    if (availableCategories.isEmpty()) return emptyList()
    val byId = availableCategories.associateBy { it.id }

    fun resolveDisplayName(cat: CategoryWithCount): String {
        val parts = mutableListOf(cat.name)
        var parentId = cat.parentId
        val visited = mutableSetOf(cat.id)
        while (parentId != null && visited.add(parentId)) {
            val parent = byId[parentId] ?: break
            parts.add(parent.name)
            parentId = parent.parentId
        }
        return parts.asReversed().joinToString(" / ")
    }

    return availableCategories
        .map { cat -> CategoryPickerEntry(category = cat, displayName = resolveDisplayName(cat)) }
        .sortedWith(
            compareByDescending<CategoryPickerEntry> { it.category.id in selectedCategoryIds }
                .thenByDescending { it.category.songCount }
                .thenBy { it.displayName.lowercase() }
        )
}

/**
 * 统一的 IP / 分类多选组件：
 * - 上方展示已选标签（可点 × 一键移出）
 * - 实时搜索过滤，搜不到时支持一键新建并自动选中
 * - 下方为按曲目数降序排列的规整单列滚动列表（子分类带「父级 / 子级」前缀）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryPickerSection(
    title: String,
    availableCategories: List<CategoryWithCount>,
    selectedCategoryIds: List<Long>,
    onToggleCategory: (Long) -> Unit,
    onCreateCategory: ((name: String, onCreated: (Long) -> Unit) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }

    // 仅在可用分类变化时构建一次父子展示路径与小写索引，避免勾选时反复重建分类树
    val baseEntries = remember(availableCategories) {
        buildFlatSortedCategoryEntries(availableCategories, emptySet())
    }
    // 直接读取集合元素生成不可变 Set，避免调用方传入 SnapshotStateList 时因引用不变导致 remember 不刷新
    val selectedIdSet = selectedCategoryIds.toSet()
    val allEntries = remember(baseEntries, selectedIdSet) {
        if (selectedIdSet.isEmpty()) {
            baseEntries
        } else {
            val selected = ArrayList<CategoryPickerEntry>(selectedIdSet.size)
            val rest = ArrayList<CategoryPickerEntry>(baseEntries.size)
            for (entry in baseEntries) {
                if (entry.category.id in selectedIdSet) selected.add(entry) else rest.add(entry)
            }
            selected.addAll(rest)
            selected
        }
    }
    val entriesById = remember(baseEntries) {
        baseEntries.associateBy { it.category.id }
    }
    val selectedEntries = remember(selectedIdSet, entriesById) {
        selectedIdSet.mapNotNull { entriesById[it] }
    }
    val listState = rememberLazyListState()
    var isCreatingCategory by remember { mutableStateOf(false) }

    val trimmedQuery = searchQuery.trim()
    val filteredEntries = remember(allEntries, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            allEntries
        } else {
            allEntries.filter { entry ->
                entry.displayName.contains(trimmedQuery, ignoreCase = true) ||
                    entry.category.name.contains(trimmedQuery, ignoreCase = true)
            }
        }
    }

    val hasExactMatch = remember(baseEntries, trimmedQuery) {
        trimmedQuery.isNotEmpty() && baseEntries.any {
            it.category.name.equals(trimmedQuery, ignoreCase = true) ||
                it.displayName.equals(trimmedQuery, ignoreCase = true)
        }
    }

    // 仅吸收向下拖拽到顶时的剩余位移，避免误触拉低 ModalBottomSheet，同时允许向上滑动流畅传导至外层表单
    val isolateSheetScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset = if (available.y > 0f) Offset(0f, available.y) else Offset.Zero

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity
            ): Velocity = if (available.y > 0f) Velocity(0f, available.y) else Velocity.Zero
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall
            )
            if (selectedCategoryIds.isNotEmpty()) {
                Text(
                    text = "已选 ${selectedCategoryIds.size} 项",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (selectedEntries.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                selectedEntries.forEach { entry ->
                    InputChip(
                        selected = true,
                        onClick = { onToggleCategory(entry.category.id) },
                        label = {
                            Text(
                                text = entry.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "移除 ${entry.displayName}",
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = {
                Text(
                    text = if (onCreateCategory != null) "搜索或输入新分类名称" else "搜索分类名称",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = if (searchQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清除搜索",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        )

        if (onCreateCategory != null && trimmedQuery.isNotEmpty() && !hasExactMatch) {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !isCreatingCategory) {
                        isCreatingCategory = true
                        onCreateCategory(trimmedQuery) { newId ->
                            if (newId !in selectedIdSet) {
                                onToggleCategory(newId)
                            }
                            searchQuery = ""
                            isCreatingCategory = false
                        }
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "新建分类「$trimmedQuery」并选中",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (filteredEntries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp, horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (allEntries.isEmpty()) "当前收藏夹暂无分类，可在上方输入名称新建" else "未找到匹配的分类",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .nestedScroll(isolateSheetScrollConnection)
                ) {
                    itemsIndexed(
                        items = filteredEntries,
                        key = { _, item -> item.category.id },
                        contentType = { _, _ -> "category_picker_item" }
                    ) { index, entry ->
                        val isSelected = entry.category.id in selectedIdSet
                        Surface(
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleCategory(entry.category.id) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = null
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = entry.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${entry.category.songCount} 首",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (index < filteredEntries.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                        }
                    }
                }
            }
        }
    }
}
