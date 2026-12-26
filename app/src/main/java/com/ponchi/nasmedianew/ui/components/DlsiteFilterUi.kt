package com.ponchi.nasmedianew.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ponchi.nasmedianew.data.dlsite.FilterCategory
import com.ponchi.nasmedianew.data.dlsite.WorkFilterState

private val DlsiteBlue = Color(0xFF1E6FB8)

fun filterCategoryLabel(category: FilterCategory): String = when (category) {
    FilterCategory.GENRE -> "ジャンル"
    FilterCategory.CIRCLE -> "サークル"
    FilterCategory.PERSON -> "声優・作者"
    FilterCategory.YEAR -> "発売年"
}

/** カテゴリチップの並ぶ絞り込みバー。チップをタップすると選択ダイアログが開く。 */
@Composable
fun DlsiteFilterBar(
    state: WorkFilterState,
    onCategoryClick: (FilterCategory) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilterCategory.entries.forEach { category ->
            val count = state.selectedCount(category)
            FilterChip(
                selected = count > 0,
                onClick = { onCategoryClick(category) },
                label = {
                    Text(
                        if (count > 0) {
                            "${filterCategoryLabel(category)} ($count)"
                        } else {
                            filterCategoryLabel(category)
                        }
                    )
                }
            )
        }
        if (state.isActive) {
            TextButton(onClick = onClear) { Text("クリア") }
        }
    }
}

/**
 * DLsiteのこだわり条件風の選択ダイアログ。
 * 2列グリッドのチェック項目（選択中はDLsiteブルーの枠＋薄い青背景、件数つき）。
 * ジャンルのときだけAND/OR切替を出す。
 */
@Composable
fun DlsiteFilterDialog(
    category: FilterCategory,
    options: List<Pair<String, Int>>,
    initialSelected: Set<String>,
    genreOr: Boolean,
    onDismiss: () -> Unit,
    onApply: (selected: Set<String>, genreOr: Boolean) -> Unit
) {
    var selected by remember(category) { mutableStateOf(initialSelected) }
    var orMode by remember(category) { mutableStateOf(genreOr) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${filterCategoryLabel(category)}で絞り込む") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (category == FilterCategory.GENRE) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = orMode,
                            onClick = { orMode = true },
                            label = { Text("どれか一致 (OR)") }
                        )
                        FilterChip(
                            selected = !orMode,
                            onClick = { orMode = false },
                            label = { Text("すべて一致 (AND)") }
                        )
                    }
                }
                if (options.isEmpty()) {
                    Text("選択肢がまだ読み込めていません")
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.heightIn(max = 380.dp)
                    ) {
                        items(options) { (name, count) ->
                            val isSelected = name in selected
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isSelected) {
                                            DlsiteBlue.copy(alpha = 0.14f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        }
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) {
                                            DlsiteBlue
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        },
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        selected = if (isSelected) {
                                            selected - name
                                        } else {
                                            selected + name
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    "$name ($count)",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(selected, orMode) }) { Text("決定") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { selected = emptySet() }) { Text("選択を外す") }
                TextButton(onClick = onDismiss) { Text("キャンセル") }
            }
        }
    )
}
