package com.ponchi.nasmedianew.feature.audio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ponchi.nasmedianew.data.settings.ProgressStore
import com.ponchi.nasmedianew.data.smb.AudioEntry
import com.ponchi.nasmedianew.data.smb.AudioPlaylist
import com.ponchi.nasmedianew.data.smb.NasCredentials
import com.ponchi.nasmedianew.data.smb.classifyNasConnectionError
import com.ponchi.nasmedianew.data.smb.parentSmbPath
import com.ponchi.nasmedianew.data.smb.resolveAudioDirectory
import androidx.compose.ui.platform.LocalContext
import com.ponchi.nasmedianew.data.dlsite.DlsiteWorkInfo
import com.ponchi.nasmedianew.data.dlsite.FilterCategory
import com.ponchi.nasmedianew.data.dlsite.WorkFilterState
import com.ponchi.nasmedianew.data.dlsite.filterOptions
import com.ponchi.nasmedianew.data.dlsite.findDlsiteProductId
import com.ponchi.nasmedianew.data.dlsite.findDlsiteProductIdInPath
import com.ponchi.nasmedianew.data.dlsite.findWorkRootPath
import com.ponchi.nasmedianew.data.dlsite.loadDlsiteWorkInfoForPath
import com.ponchi.nasmedianew.data.smb.collectWorkAudioFiles
import com.ponchi.nasmedianew.ui.components.DlsiteCoverImage
import com.ponchi.nasmedianew.ui.components.DlsiteFilterBar
import com.ponchi.nasmedianew.ui.components.DlsiteFilterDialog
import com.ponchi.nasmedianew.ui.components.EmptyState
import com.ponchi.nasmedianew.ui.components.rememberDlsiteCoverBitmap
import com.ponchi.nasmedianew.ui.components.rememberDlsiteWorkInfoForPath
import com.ponchi.nasmedianew.ui.components.ErrorState
import com.ponchi.nasmedianew.ui.components.LoadingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Voice共有のフォルダ階層ブラウズ。
 * ファイルをタップすると、作品フォルダ（RJコードのある階層）配下の全ファイルを
 * キューとして再生画面を開く（複数フォルダの通し再生）。作品外はそのフォルダ内のみ。
 * 同じフォルダ・同じトラックの保存済みキューがあれば、その位置から再開する。
 */
@Composable
fun AudioBrowserScreen(
    credentials: NasCredentials,
    progressStore: ProgressStore,
    onOpenPlaylist: (AudioPlaylist) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var currentPath by rememberSaveable { mutableStateOf("") }
    var workInfos by remember { mutableStateOf<Map<String, DlsiteWorkInfo>>(emptyMap()) }
    var filterState by remember { mutableStateOf(WorkFilterState()) }
    var dialogCategory by remember { mutableStateOf<FilterCategory?>(null) }
    var entries by remember { mutableStateOf<List<AudioEntry>?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(currentPath, reloadKey) {
        entries = null
        errorMessage = null
        runCatching {
            withContext(Dispatchers.IO) {
                resolveAudioDirectory(credentials, currentPath)
            }
        }.onSuccess { resolved ->
            if (resolved.path != currentPath) {
                currentPath = resolved.path
            }
            entries = resolved.entries
        }.onFailure {
            errorMessage = classifyNasConnectionError(it)
        }
    }

    // 絞り込み用に、フォルダのDLsite情報を裏で読み込む
    LaunchedEffect(entries) {
        val list = entries ?: return@LaunchedEffect
        for (entry in list) {
            if (!entry.isDirectory || entry.path in workInfos) continue
            if (findDlsiteProductIdInPath(entry.path) == null) continue
            runCatching { loadDlsiteWorkInfoForPath(context, entry.path) }.getOrNull()?.let { info ->
                workInfos = workInfos + (entry.path to info)
            }
        }
    }

    BackHandler(enabled = currentPath.isNotEmpty()) {
        currentPath = parentSmbPath(currentPath)
    }

    fun openFile(entry: AudioEntry) {
        scope.launch {
            val workRoot = findWorkRootPath(entry.path)
            if (workRoot != null) {
                // 作品フォルダ配下の全ファイルを集めて通し再生する
                val files = withContext(Dispatchers.IO) {
                    runCatching { collectWorkAudioFiles(credentials, workRoot) }
                        .getOrDefault(emptyList())
                }
                val index = files.indexOfFirst { it.path == entry.path }
                if (index < 0) return@launch
                val resume = progressStore.audioResume(workRoot)
                val resumePosition = if (
                    resume != null &&
                    resume.trackPath == entry.path &&
                    resume.trackIndex == index
                ) {
                    resume.positionMs
                } else {
                    0L
                }
                onOpenPlaylist(
                    AudioPlaylist(
                        folderPath = workRoot,
                        paths = files.map { it.path },
                        initialIndex = index,
                        resumePositionMs = resumePosition
                    )
                )
                return@launch
            }
            val files = entries.orEmpty().filterNot { it.isDirectory }
            val index = files.indexOf(entry)
            if (index < 0) return@launch
            val resume = progressStore.audioResume(currentPath)
            val resumePosition = if (
                resume != null &&
                resume.trackPath == entry.path &&
                resume.trackIndex == index
            ) {
                resume.positionMs
            } else {
                0L
            }
            onOpenPlaylist(
                AudioPlaylist(
                    folderPath = currentPath,
                    paths = files.map { it.path },
                    initialIndex = index,
                    resumePositionMs = resumePosition
                )
            )
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Text(
            if (currentPath.isEmpty()) "音声" else currentPath,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(16.dp)
        )
        if (entries != null) {
            DlsiteFilterBar(
                state = filterState,
                onCategoryClick = { dialogCategory = it },
                onClear = { filterState = WorkFilterState() }
            )
        }
        // LazyColumnの内容ラムダは遅れて実行されることがあるため、
        // 状態をローカルに確定させてから渡す（entries!! の遅延評価でNPEになる事故の対策）
        val currentEntries = entries
        val currentError = errorMessage
        when {
            currentError != null -> ErrorState(
                message = currentError,
                onRetry = { reloadKey++ }
            )
            currentEntries == null -> LoadingState("フォルダを読み込み中…")
            currentEntries.isEmpty() -> EmptyState(
                message = "このフォルダには音声ファイルがありません",
                onRetry = { reloadKey++ }
            )
            else -> {
                // LazyColumnのcontentラムダ内ではsnapshot stateを読まない。
                // item providerがスナップショット適用中にcontentを再実行したとき、
                // 状態変化の途中の値に当たって落ちる事故が起きるため、ここで確定させる。
                val currentFilter = filterState
                val currentWorkInfos = workInfos
                val currentPathSnapshot = currentPath
                val visibleEntries = currentEntries.filter { entry ->
                    !entry.isDirectory || currentFilter.matches(currentWorkInfos[entry.path])
                }
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                if (currentPathSnapshot.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .clickable { currentPath = parentSmbPath(currentPathSnapshot) }
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Text("← 上のフォルダへ", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                items(visibleEntries) { entry ->
                    // スロット再利用時の呼び出し不整合を避けるため無条件に呼ぶ（RJが無ければ即null）
                    val workInfo = rememberDlsiteWorkInfoForPath(entry.path)
                    val coverBitmap = rememberDlsiteCoverBitmap(workInfo)
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clickable {
                                if (entry.isDirectory) {
                                    currentPath = entry.path
                                } else {
                                    openFile(entry)
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (entry.isDirectory) {
                            DlsiteCoverImage(bitmap = coverBitmap, size = 54.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                // 自分の名前にRJが無い配下フォルダ（WAV等）はフォルダ名を主表示にし、
                                // 作品名はサブに出す（全部同じ作品名になって見分けがつかなくなるため）
                                val ownHasId = findDlsiteProductId(entry.name) != null
                                Text(
                                    if (ownHasId) workInfo?.title ?: entry.name else entry.name,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                val subText = listOfNotNull(
                                    if (!ownHasId) workInfo?.title else null,
                                    workInfo?.circleName?.ifBlank { null }
                                ).joinToString(" / ")
                                if (subText.isNotBlank()) {
                                    Text(
                                        subText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            Text(
                                "♪ ${entry.name}",
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }
            }
        }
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
