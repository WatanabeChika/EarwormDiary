package com.example.earwormdiary.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.example.earwormdiary.data.model.Category
import com.example.earwormdiary.data.model.HistoryCategoryEdit
import com.example.earwormdiary.data.model.SongHistory
import com.example.earwormdiary.ui.screens.getCategoryColor
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged

private val historyDateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd E", Locale.SIMPLIFIED_CHINESE)

/** Owned and presented exclusively by AppEntry, never by an individual destination. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Suppress("DEPRECATION")
@Composable
fun SongHistorySheet(
    history: SongHistory,
    categories: List<Category>,
    sheetState: SheetState,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onDateSelected: (LocalDate) -> Unit,
    onEditCategory: (HistoryCategoryEdit) -> Unit,
    onVisibleDatesChanged: (List<LocalDate>) -> Unit = {}
) {
    val dates = remember(history) { history.occurrences.groupBy { it.date }.toList() }
    val timelineState = rememberLazyListState()
    val reportVisibleDates by rememberUpdatedState(onVisibleDatesChanged)
    LaunchedEffect(dates, timelineState) {
        snapshotFlow {
            timelineState.layoutInfo.visibleItemsInfo.mapNotNull { dates.getOrNull(it.index)?.first }
        }.distinctUntilChanged().collect { visibleDates ->
            if (visibleDates.isNotEmpty()) reportVisibleDates(visibleDates)
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = enabled),
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        // Material 3 1.3 bases this separate window's bars on the system theme.
        // Match the artwork theme even when the phone itself uses a light theme.
        val sheetWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        val navigationColor = MaterialTheme.colorScheme.surface.compositeOver(TodayArtworkStyle.base)
        SideEffect {
            sheetWindow?.let { window ->
                window.navigationBarColor = navigationColor.toArgb()
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height((LocalConfiguration.current.screenHeightDp * 0.56f).dp)
                .padding(horizontal = 24.dp)
                // Keep input blocking inside the translated sheet content. A pointer modifier
                // outside Material's offset intercepts taps intended for the scrim above it.
                .then(if (enabled) Modifier else Modifier.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                })
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = MaterialTheme.shapes.medium) {
                    AlbumCover(history.song, Modifier.size(72.dp), contentDescription = history.song.title)
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(history.song.title, style = MaterialTheme.typography.titleLarge,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(history.song.artist, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    Text("出现 ${history.count} 次", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
            FlowRow(
                modifier = Modifier.padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                history.categoryIds.forEach { categoryId ->
                    HistoryCategoryChip(categoryId, categories, if (enabled) {
                        { onEditCategory(HistoryCategoryEdit(categoryId)) }
                    } else null)
                }
            }
            Text("点类别批量修改 · 点日期回到日历", modifier = Modifier.padding(vertical = 12.dp),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            val timelineColor = MaterialTheme.colorScheme.outlineVariant
            val dotColor = MaterialTheme.colorScheme.primary
            LazyColumn(state = timelineState, modifier = Modifier.testTag("history-timeline"),
                contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
                items(dates, key = { it.first.toEpochDay() }) { (date, occurrences) ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.width(20.dp).fillMaxHeight()) {
                            drawLine(timelineColor, Offset(size.width / 2, 0f),
                                Offset(size.width / 2, size.height), strokeWidth = 1.dp.toPx())
                            drawCircle(dotColor, 4.dp.toPx(), Offset(size.width / 2, size.height / 2))
                        }
                        Text(
                            text = date.format(historyDateFormat),
                            modifier = Modifier.weight(1f)
                                .clickable(enabled = enabled) { onDateSelected(date) }
                                .padding(horizontal = 8.dp, vertical = 22.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.widthIn(max = 140.dp)) {
                            occurrences.map { it.entry.categoryId }.distinct().forEach { categoryId ->
                                HistoryCategoryChip(categoryId, categories, if (enabled) {
                                    { onEditCategory(HistoryCategoryEdit(categoryId, date)) }
                                } else null)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HistoryCategoryChip(categoryId: String?, categories: List<Category>, onClick: (() -> Unit)? = null) {
    val category = categories.find { it.id == categoryId }
    val color = categoryId?.let { getCategoryColor(it).copy(alpha = 0.2f) }
        ?: MaterialTheme.colorScheme.surfaceVariant
    Surface(
        color = color,
        shape = RoundedCornerShape(50),
        modifier = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = category?.name ?: "未分类",
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (category?.archived == true) {
                Icon(Icons.Default.Archive, contentDescription = "已归档类别", Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
