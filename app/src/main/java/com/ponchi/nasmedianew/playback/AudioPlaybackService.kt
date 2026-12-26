@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.ponchi.nasmedianew.playback

import android.content.Intent
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.ponchi.nasmedianew.data.smb.AudioPlaylist
import com.ponchi.nasmedianew.data.smb.NasCredentials
import com.ponchi.nasmedianew.data.smb.Shares
import com.ponchi.nasmedianew.data.smb.SmbDataSource
import com.ponchi.nasmedianew.data.smb.fileNameOf

data class AudioPlaybackRequest(
    val credentials: NasCredentials,
    val playlist: AudioPlaylist
)

/** 画面→サービスへ再生リクエストを渡すための簡易ホルダ（参照実装の方式を踏襲）。 */
object AudioPlaybackRequestStore {
    @Volatile var request: AudioPlaybackRequest? = null
}

class AudioPlaybackService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setSeekBackIncrementMs(15_000L)
            .setSeekForwardIncrementMs(15_000L)
            .build()
        session = MediaSession.Builder(this, player).build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_LOAD_PLAYLIST) loadRequest()
        return super.onStartCommand(intent, flags, startId)
    }

    private fun loadRequest() {
        val request = AudioPlaybackRequestStore.request ?: return
        val playlist = request.playlist
        val albumTitle = fileNameOf(playlist.folderPath).ifBlank { Shares.VOICE }
        val sources = playlist.paths.map { path ->
            val factory = SmbDataSource.Factory(request.credentials, Shares.VOICE, path)
            val metadata = MediaMetadata.Builder()
                .setTitle(fileNameOf(path).substringBeforeLast('.'))
                .setAlbumTitle(albumTitle)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build()
            val item = MediaItem.Builder()
                .setMediaId(path)
                .setUri(
                    Uri.Builder().scheme("smb").authority(Shares.VOICE)
                        .encodedPath(path.replace('\\', '/')).build()
                )
                .setMediaMetadata(metadata)
                .build()
            ProgressiveMediaSource.Factory(factory).createMediaSource(item)
        }
        player.setMediaSources(sources, playlist.initialIndex, playlist.resumePositionMs)
        player.prepare()
        player.play()
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo
    ): MediaSession = session

    override fun onDestroy() {
        session.release()
        player.release()
        super.onDestroy()
    }

    companion object {
        const val ACTION_LOAD_PLAYLIST = "com.ponchi.nasmedianew.LOAD_AUDIO_PLAYLIST"
    }
}
