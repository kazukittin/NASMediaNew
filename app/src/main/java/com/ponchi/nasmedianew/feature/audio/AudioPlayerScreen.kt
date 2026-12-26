@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.ponchi.nasmedianew.feature.audio

import android.content.ComponentName
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ponchi.nasmedianew.data.settings.ProgressStore
import com.ponchi.nasmedianew.data.smb.AudioPlaylist
import com.ponchi.nasmedianew.data.smb.NasCredentials
import com.ponchi.nasmedianew.data.smb.fileNameOf
import com.ponchi.nasmedianew.playback.AudioPlaybackRequest
import com.ponchi.nasmedianew.playback.AudioPlaybackRequestStore
import com.ponchi.nasmedianew.playback.AudioPlaybackService
import com.ponchi.nasmedianew.ui.components.DlsiteCoverImage
import com.ponchi.nasmedianew.ui.components.formatPlaybackTime
import com.ponchi.nasmedianew.ui.components.rememberDlsiteCoverBitmap
import com.ponchi.nasmedianew.ui.components.rememberDlsiteWorkInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 音声再生画面。MediaController 経由で AudioPlaybackService（MediaSession）を操作する。
 * 機能: 再生/一時停止、±15秒、次/前、シーク、再生速度（フォルダ別に保存）、
 * スリープタイマー（10/20/30/60分、終了30秒前からフェードアウト）、
 * 再生位置の定期保存（フォルダごとの途中再開用）。フォルダ名にRJコードがあれば
 * DLsiteのジャケットと作品名も表示する。しおりは未実装。
 */
@Composable
fun AudioPlayerScreen(
    playlist: AudioPlaylist,
    credentials: NasCredentials,
    progressStore: ProgressStore,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var currentIndex by remember(playlist) { mutableIntStateOf(playlist.initialIndex) }
    var position by remember(playlist) { mutableLongStateOf(0L) }
    var duration by remember(playlist) { mutableLongStateOf(0L) }
    var isPlaying by remember(playlist) { mutableStateOf(false) }
    var playbackSpeed by remember(playlist) { mutableStateOf(1.0f) }
    var sleepMinutes by remember(playlist) { mutableIntStateOf(0) }
    var sleepDeadline by remember(playlist) { mutableLongStateOf(0L) }
    var sleepRemaining by remember(playlist) { mutableLongStateOf(0L) }
    var sleepBaseVolume by remember(playlist) { mutableStateOf(1f) }
    var wasNewRequest by remember { mutableStateOf(false) }

    val controllerFuture = remember(playlist, credentials) {
        val newRequest = AudioPlaybackRequest(credentials, playlist)
        wasNewRequest = AudioPlaybackRequestStore.request != newRequest
        if (wasNewRequest) {
            AudioPlaybackRequestStore.request = newRequest
            ContextCompat.startForegroundService(
                context,
                Intent(context, AudioPlaybackService::class.java)
                    .setAction(AudioPlaybackService.ACTION_LOAD_PLAYLIST)
            )
        }
        MediaController.Builder(
            context,
            SessionToken(context, ComponentName(context, AudioPlaybackService::class.java))
        ).buildAsync()
    }
    var connectedPlayer by remember { mutableStateOf<MediaController?>(null) }
    DisposableEffect(controllerFuture) {
        controllerFuture.addListener(
            { connectedPlayer = runCatching { controllerFuture.get() }.getOrNull() },
            ContextCompat.getMainExecutor(context)
        )
        onDispose { MediaController.releaseFuture(controllerFuture) }
    }
    val player: Player = connectedPlayer ?: run {
        Surface(modifier.fillMaxSize()) {
            Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
        return
    }

    LaunchedEffect(playlist.folderPath) {
        playbackSpeed = progressStore.audioSpeed(playlist.folderPath)
    }
    LaunchedEffect(player, playbackSpeed) { player.setPlaybackSpeed(playbackSpeed) }

    LaunchedEffect(player) {
        var lastSavedIndex = -1
        var lastSavedBucket = -1L
        while (true) {
            currentIndex = player.currentMediaItemIndex.coerceAtLeast(0)
            position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.takeIf { it > 0L } ?: 0L
            isPlaying = player.isPlaying
            val bucket = position / 5_000L
            if (currentIndex != lastSavedIndex || bucket != lastSavedBucket) {
                lastSavedIndex = currentIndex
                lastSavedBucket = bucket
                playlist.paths.getOrNull(currentIndex)?.let { trackPath ->
                    scope.launch {
                        progressStore.saveAudioQueue(
                            playlist.folderPath, currentIndex, trackPath, position
                        )
                    }
                }
            }
            if (sleepDeadline > 0L) {
                val remaining = sleepDeadline - System.currentTimeMillis()
                sleepRemaining = remaining.coerceAtLeast(0L)
                if (remaining <= 0L) {
                    player.pause()
                    player.volume = sleepBaseVolume
                    sleepDeadline = 0L
                    sleepMinutes = 0
                } else if (remaining <= 30_000L) {
                    player.volume = sleepBaseVolume * (remaining / 30_000f)
                }
            }
            delay(250L)
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentIndex = player.currentMediaItemIndex.coerceAtLeast(0)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    scope.launch { progressStore.clearAudioQueue(playlist.folderPath) }
                }
            }
        }
        player.addListener(listener)
        onDispose {
            val index = player.currentMediaItemIndex.coerceAtLeast(0)
            playlist.paths.getOrNull(index)?.let { trackPath ->
                scope.launch {
                    progressStore.saveAudioQueue(
                        playlist.folderPath, index, trackPath,
                        player.currentPosition.coerceAtLeast(0L)
                    )
                }
            }
            player.removeListener(listener)
        }
    }

    BackHandler(onBack = onBack)
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val folderName = playlist.folderPath.substringAfterLast('\\')
            val workInfo = rememberDlsiteWorkInfo(folderName)
            val coverBitmap = rememberDlsiteCoverBitmap(workInfo)
            if (coverBitmap != null) {
                DlsiteCoverImage(bitmap = coverBitmap, size = 180.dp)
            }
            if (workInfo != null) {
                Text(workInfo.title, style = MaterialTheme.typography.titleMedium)
                if (workInfo.circleName.isNotBlank()) {
                    Text(
                        workInfo.circleName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                playlist.paths.getOrNull(currentIndex)?.let { fileNameOf(it) }.orEmpty(),
                style = MaterialTheme.typography.titleLarge
            )
            Slider(
                value = position.coerceAtMost(duration).toFloat(),
                onValueChange = { position = it.toLong() },
                onValueChangeFinished = { player.seekTo(position) },
                valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
                modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatPlaybackTime(position))
                Text(formatPlaybackTime(duration))
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { player.seekToPreviousMediaItem() },
                    enabled = currentIndex > 0
                ) { Text("|◀") }
                TextButton(
                    onClick = { player.seekTo((player.currentPosition - 15_000L).coerceAtLeast(0L)) }
                ) { Text("↶15") }
                Button(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                    Text(if (isPlaying) "一時停止" else "再生")
                }
                TextButton(
                    onClick = { player.seekTo(player.currentPosition + 15_000L) }
                ) { Text("15↷") }
                TextButton(
                    onClick = { player.seekToNextMediaItem() },
                    enabled = currentIndex < playlist.paths.lastIndex
                ) { Text("▶|") }
            }
            Text("再生速度", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                    FilterChip(
                        selected = playbackSpeed == speed,
                        onClick = {
                            playbackSpeed = speed
                            player.setPlaybackSpeed(speed)
                            scope.launch { progressStore.saveAudioSpeed(playlist.folderPath, speed) }
                        },
                        label = { Text("×$speed") }
                    )
                }
            }
            Text("スリープタイマー", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(10, 20, 30, 60).forEach { minutes ->
                    FilterChip(
                        selected = sleepMinutes == minutes,
                        onClick = {
                            sleepMinutes = minutes
                            sleepBaseVolume = player.volume
                            sleepDeadline = System.currentTimeMillis() + minutes * 60_000L
                        },
                        label = { Text("${minutes}分") }
                    )
                }
                if (sleepMinutes > 0) {
                    TextButton(onClick = {
                        sleepMinutes = 0
                        sleepDeadline = 0L
                        player.volume = sleepBaseVolume
                    }) { Text("解除") }
                }
            }
            if (sleepDeadline > 0L) {
                Text(
                    "あと ${formatPlaybackTime(sleepRemaining)} で停止します",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text("トラック一覧", style = MaterialTheme.typography.titleSmall)
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                itemsIndexed(playlist.paths) { index, path ->
                    val isCurrent = index == currentIndex
                    Text(
                        text = (if (isCurrent) "▶ " else "") + fileNameOf(path),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.fillMaxWidth()
                            .clickable { player.seekTo(index, 0L) }
                            .padding(vertical = 8.dp)
                    )
                }
            }
        }
    }
}
