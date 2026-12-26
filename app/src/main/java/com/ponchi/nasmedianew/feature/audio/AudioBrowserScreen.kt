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
import com.ponchi.nasmedianew.ui.components.DlsiteCoverThumb
import com.ponchi.nasmedianew.ui.components.EmptyState
import com.ponchi.nasmedianew.ui.components.ErrorState
import com.ponchi.nasmedianew.ui.components.LoadingState
import com.ponchi.nasmedianew.ui.components.rememberDlsiteWorkInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Voice共有のフォルダ階層ブラウズ。
 * ファイルをタップすると、そのフォルダ内の全ファイルをキューとして再生画面を開く。
 * 同じフォルダ・同じトラックの保存済みキューがあれば、その位置から再開する。
 */
@Composable
fun AudioBrowserScreen(
    credentials: NasCredentials,
    progressStore: ProgressStore,
    onOpenPlaylist: (AudioPlaylist) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var currentPath by rememberSaveable { mutableStateOf("") }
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

    BackHandler(enabled = currentPath.isNotEmpty()) {
        currentPath = parentSmbPath(currentPath)
    }

    fun openFile(entry: AudioEntry) {
        val files = entries.orEmpty().filterNot { it.isDirectory }
        val index = files.indexOf(entry)
        if (index < 0) return
        scope.launch {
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
            else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                if (currentPath.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .clickable { currentPath = parentSmbPath(currentPath) }
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Text("← 上のフォルダへ", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                items(currentEntries) { entry ->
                    // スロット再利用時の呼び出し不整合を避けるため無条件に呼ぶ（ファイル名は通常RJを含まず即null）
                    val workInfo = rememberDlsiteWorkInfo(entry.name)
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
                            DlsiteCoverThumb(name = entry.name)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    workInfo?.title ?: entry.name,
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
