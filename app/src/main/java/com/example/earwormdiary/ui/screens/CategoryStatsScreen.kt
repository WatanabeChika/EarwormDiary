package com.example.earwormdiary.ui.screens

import androidx.compose.foundation.BorderStroke

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.earwormdiary.data.model.Category
import com.example.earwormdiary.data.model.DailyRecord
import com.example.earwormdiary.data.model.buildSongHistories
import com.example.earwormdiary.data.model.SongHistory
import com.example.earwormdiary.data.model.UNCATEGORIZED_CATEGORY_ID
import com.example.earwormdiary.data.model.UncategorizedCategory
import com.example.earwormdiary.ui.components.SongRecordCard
import java.time.LocalDate

@Composable
fun CategoryStatsScreen(
    categoryId: String,
    categories: List<Category>,
    records: Map<LocalDate, DailyRecord>,
    onSongClick: (String) -> Unit,
    sortByFrequency: Boolean,
    histories: List<SongHistory>? = null
) {
    val category = if (categoryId == UNCATEGORIZED_CATEGORY_ID) UncategorizedCategory
        else categories.find { it.id == categoryId }
    val listState = rememberLazyListState()
    val songHistories = histories ?: remember(records) { buildSongHistories(records) }
    val matches = remember(songHistories, categories, categoryId, sortByFrequency) {
        val knownCategoryIds = categories.map { it.id }.filterNot { it == UNCATEGORIZED_CATEGORY_ID }.toSet()
        songHistories.mapNotNull { it.inCategory(categoryId, knownCategoryIds) }.let { songs ->
            if (sortByFrequency) {
                songs.sortedWith(compareByDescending<SongHistory> { it.count }
                    .thenByDescending { it.latest.date }.thenBy { it.key })
            } else {
                songs.sortedWith(compareByDescending<SongHistory> { it.latest.date }
                    .thenBy { it.key })
            }
        }
    }

    if (category == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "该类别不存在",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "summary") {
            CategoryStatsHeader(
                category = category,
                recordCount = matches.sumOf { it.count },
                songCount = matches.size,
                sortByFrequency = sortByFrequency
            )
        }

        if (matches.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "当前没有歌曲记录使用这个类别。",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "归档后历史标签仍会保留；只要有记录带着这个类别，它们都会继续显示在这里。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(matches, key = { it.key }) { match ->
                SongRecordCard(
                    date = match.latest.date,
                    entry = match.latest.entry,
                    categories = categories,
                    showCategories = false,
                    appearanceCount = match.count,
                    onClick = { onSongClick(match.key) }
                )
            }
        }
    }
}

@Composable
private fun CategoryStatsHeader(
    category: Category,
    recordCount: Int,
    songCount: Int,
    sortByFrequency: Boolean
) {
    val tagColor = getCategoryColor(category.id)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(tagColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Label,
                        contentDescription = null,
                        tint = Color(0xFF202126),
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.size(12.dp))

                SelectionContainer {
                    Text(
                        text = category.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Text(
                text = "共 $songCount 首歌曲，在此类别中出现 $recordCount 次。",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = if (sortByFrequency) "排序：出现频次（从高到低）" else "排序：最近出现（从近到远）",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
