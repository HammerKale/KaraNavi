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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.domain.model.SongLanguage

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SongEditSheet(
    song: SongItem,
    availableCategories: List<CategoryWithCount>,
    initialCategoryIds: List<Long>,
    onDismiss: () -> Unit,
    onCreateCategory: ((name: String, onCreated: (Long) -> Unit) -> Unit)? = null,
    onSave: (songName: String, artist: String?, language: String, selectedCategoryIds: List<Long>) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var songName by remember(song.id) { mutableStateOf(song.cleanSongName) }
    var artist by remember(song.id) { mutableStateOf(song.cleanArtist ?: "") }
    var selectedLanguage by remember(song.id) {
        mutableStateOf(song.language ?: SongLanguage.MANDARIN.label)
    }
    val selectedCatIds = remember(song.id) { mutableStateListOf<Long>() }
    var userTouchedCategories by remember(song.id) { mutableStateOf(false) }

    // 异步查询 initialCategoryIds 返回后同步回显；若用户已手动调整分类则不再覆盖用户选择
    LaunchedEffect(song.id, initialCategoryIds) {
        if (!userTouchedCategories) {
            selectedCatIds.clear()
            selectedCatIds.addAll(initialCategoryIds)
        }
    }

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (song.videoCoverUrl.isNotBlank()) {
                        BiliCoverImage(
                            url = song.videoCoverUrl,
                            contentDescription = song.cleanSongName,
                            widthPx = 200,
                            heightPx = 128,
                            placeholderIconSize = 20.dp,
                            modifier = Modifier
                                .size(width = 64.dp, height = 42.dp)
                                .clip(RoundedCornerShape(6.dp))
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "编辑歌曲信息",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "原始分P: ${song.partTitle} (${song.bvid} P${song.pageNum})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = songName,
                            onValueChange = { songName = it },
                            label = { Text("歌名") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = artist,
                            onValueChange = { artist = it },
                            label = { Text("歌手 / 演唱者") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    FilledTonalIconButton(
                        onClick = {
                            val temp = songName
                            songName = artist
                            artist = temp
                        },
                        shape = CircleShape,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = "对调歌名与歌手",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "语言分类",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SongLanguage.displayOrder.forEach { lang ->
                        FilterChip(
                            selected = selectedLanguage == lang.label,
                            onClick = { selectedLanguage = lang.label },
                            label = { Text(lang.label) }
                        )
                    }
                }

                if (availableCategories.isNotEmpty() || onCreateCategory != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    CategoryPickerSection(
                        title = "归属分类（可多选）",
                        availableCategories = availableCategories,
                        selectedCategoryIds = selectedCatIds.toList(),
                        onToggleCategory = { catId ->
                            userTouchedCategories = true
                            if (selectedCatIds.contains(catId)) selectedCatIds.remove(catId)
                            else selectedCatIds.add(catId)
                        },
                        onCreateCategory = onCreateCategory
                    )
                }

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
                        val finalCatIds = if (!userTouchedCategories && selectedCatIds.isEmpty() && initialCategoryIds.isNotEmpty()) {
                            initialCategoryIds
                        } else {
                            selectedCatIds.toList()
                        }
                        onSave(
                            songName.trim(),
                            artist.trim().ifBlank { null },
                            selectedLanguage,
                            finalCatIds
                        )
                    },
                    enabled = songName.isNotBlank()
                ) {
                    Text("保存")
                }
            }
        }
    }
}
