package com.ponchi.nasmedianew.feature.manga

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ponchi.nasmedianew.data.smb.DownloadControl
import com.ponchi.nasmedianew.data.smb.MangaBook
import com.ponchi.nasmedianew.data.smb.NasCredentials
import com.ponchi.nasmedianew.data.smb.classifyNasConnectionError
import com.ponchi.nasmedianew.data.smb.downloadAndOpenManga
import com.ponchi.nasmedianew.data.smb.isMangaCached
import com.ponchi.nasmedianew.data.smb.loadMangaZipNames
import com.ponchi.nasmedianew.data.dlsite.DlsiteWorkInfo
import com.ponchi.nasmedianew.data.dlsite.FilterCategory
import com.ponchi.nasmedianew.data.dlsite.WorkFilterState
import com.ponchi.nasmedianew.data.dlsite.filterOptions
import com.ponchi.nasmedianew.data.dlsite.findDlsiteProductId
import com.ponchi.nasmedianew.data.dlsite.loadDlsiteWorkInfo
import com.ponchi.nasmedianew.ui.components.DlsiteCoverThumb
import com.ponchi.nasmedianew.ui.components.DlsiteFilterBar
import com.ponchi.nasmedianew.ui.components.DlsiteFilterDialog
import com.ponchi.nasmedianew.ui.components.EmptyState
import com.ponchi.nasmedianew.ui.components.ErrorState
import com.ponchi.nasmedianew.ui.components.LoadingState
import com.ponchi.nasmedianew.ui.components.rememberDlsiteWorkInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File as LocalFile

/**
 * マンガ一覧（第1弾: 検索なし）。タップでダウンロード（進捗表示・キャンセル可）し、
 * 完了したら onOpenBook でリーダーを開く。RJコードがある作品はDLsiteの表紙と
 * 作品名・サークル名を表示する。
 */
@Composable
fun MangaListScreen(
    credentials: NasCredentials,
    onOpenBook: (MangaBook) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var zipNames by remember { mutableStateOf<List<String>?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var downloadName by remember { mutableStateOf<String?>(null) }
    var downloadPercent by remember { mutableStateOf(-1) }
    var downloadControl by remember { mutableStateOf<DownloadControl?>(null) }
    var downloadError by remember { mutableStateOf<String?>(null) }
    var workInfos by remember { mutableStateOf<Map<String, DlsiteWorkInfo>>(emptyMap()) }
    var filterState by remember { mutableStateOf(WorkFilterState()) }
    var dialogCategory by remember { mutableStateOf<FilterCategory?>(null) }

    // 絞り込み用に、全作品のDLsite情報を裏で読み込む（キャッシュが効くので2回目以降は速い）
    LaunchedEffect(zipNames) {
        val names = zipNames ?: return@LaunchedEffect
        for (name in names) {
            if (name in workInfos || findDlsiteProductId(name) == null) continue
            runCatching { loadDlsiteWorkInfo(context, name) }.getOrNull()?.let { info ->
                workInfos = workInfos + (name to info)
            }
        }
    }

    LaunchedEffect(reloadKey) {
        zipNames = null
        errorMessage = null
        runCatching {
            withContext(Dispatchers.IO) { loadMangaZipNames(credentials) }
        }.onSuccess { zipNames = it }
            .onFailure { errorMessage = classifyNasConnectionError(it) }
    }

    fun openZip(zipName: String) {
        if (downloadName != null) return
        val control = DownloadControl()
        downloadControl = control
        downloadName = zipName
        downloadPercent = -1
        downloadError = null
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    downloadAndOpenManga(
                        credentials = credentials,
                        zipName = zipName,
                        cacheDirectory = context.cacheDir,
                        onProgress = { copied, total ->
                            if (total > 0) {
                                downloadPercent = (copied * 100 / total).toInt()
                            }
                        },
                        downloadControl = control
                    )
                }
            }.onSuccess { book ->
                downloadName = null
                downloadControl = null
                onOpenBook(book)
            }.onFailure { error ->
                downloadName = null
                downloadControl = null
                if (!control.cancelled) {
                    downloadError = error.message ?: "ダウンロードに失敗しました"
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Text(
            "マンガ",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(16.dp)
        )
        if (zipNames != null) {
            DlsiteFilterBar(
                state = filterState,
                onCategoryClick = { dialogCategory = it },
                onClear = { filterState = WorkFilterState() }
            )
        }
        // LazyColumnの内容ラムダは遅れて実行されることがあるため、状態をローカルに確定させてから渡す
        val currentZipNames = zipNames
        val currentError = errorMessage
        when {
            currentError != null -> ErrorState(
                message = currentError,
                onRetry = { reloadKey++ }
            )
            currentZipNames == null -> LoadingState("ZIP一覧を読み込み中…")
            currentZipNames.isEmpty() -> EmptyState(
                message = "Manga共有にZIPがありません",
                onRetry = { reloadKey++ }
            )
            else -> {
                val filteredNames = currentZipNames.filter {
                    filterState.matches(workInfos[it])
                }
                if (filteredNames.isEmpty()) {
                    EmptyState(
                        message = "条件に合う作品がありません",
                        onRetry = { filterState = WorkFilterState() }
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(filteredNames) { zipName ->
                    val cached = remember(zipName, downloadName) {
                        isMangaCached(context.cacheDir, zipName)
                    }
                    val workInfo = rememberDlsiteWorkInfo(zipName)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { openZip(zipName) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        DlsiteCoverThumb(name = zipName)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                workInfo?.title
                                    ?: zipName.removeSuffix(".zip").removeSuffix(".ZIP"),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            if (workInfo != null && workInfo.circleName.isNotBlank()) {
                                Text(
                                    workInfo.circleName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (cached) {
                            Text(
                                "キャッシュ済み",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        }
                    }
                }
            }
        }
    }
    }

    if (downloadName != null) {
        AlertDialog(
            onDismissRequest = { downloadControl?.cancelled = true },
            title = { Text("ダウンロード中") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(downloadName!!)
                    if (downloadPercent >= 0) {
                        LinearProgressIndicator(
                            progress = { downloadPercent / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("${downloadPercent}%")
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { downloadControl?.cancelled = true }) {
                    Text("キャンセル")
                }
            }
        )
    }
    if (downloadError != null) {
        AlertDialog(
            onDismissRequest = { downloadError = null },
            title = { Text("エラー") },
            text = { Text(downloadError!!) },
            confirmButton = {
                TextButton(onClick = { downloadError = null }) { Text("閉じる") }
            }
        )
    }

    dialogCategory?.let { category ->
        DlsiteFilterDialog(
            category = category,
            options = filterOptions(workInfos.values, category),
            initialSelected = when (category) {
                FilterCategory.GENRE -> filterState.genres
                FilterCategory.CIRCLE -> filterState.circles
                FilterCategory.PERSON -> filterState.people
                FilterCategory.YEAR -> filterState.years
            },
            genreOr = filterState.genreOr,
            onDismiss = { dialogCategory = null },
            onApply = { selected, orMode ->
                filterState = when (category) {
                    FilterCategory.GENRE -> filterState.copy(genres = selected, genreOr = orMode)
                    FilterCategory.CIRCLE -> filterState.copy(circles = selected)
                    FilterCategory.PERSON -> filterState.copy(people = selected)
                    FilterCategory.YEAR -> filterState.copy(years = selected)
                }
                dialogCategory = null
            }
        )
    }
}
