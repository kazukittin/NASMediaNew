package com.ponchi.nasmedianew.data.smb

import java.io.File as LocalFile
import java.nio.charset.Charset

/** NASへの接続情報（メモリ上のみ。永続化は SecureNasCredentials が担う）。 */
data class NasCredentials(
    val server: String,
    val username: String,
    val password: String
)

data class AudioEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean
)

data class ResolvedAudioDirectory(
    val path: String,
    val entries: List<AudioEntry>
)

data class AudioPlaylist(
    val folderPath: String,
    val paths: List<String>,
    val initialIndex: Int,
    val resumePositionMs: Long = 0L
)

data class MangaBook(
    val zipName: String,
    val cachedZip: LocalFile,
    val pageNames: List<String>,
    val charset: Charset
)

/** ダウンロードのキャンセルフラグ。ダウンロード処理側がポーリングする。 */
class DownloadControl {
    @Volatile var cancelled: Boolean = false
}

object Shares {
    const val MANGA = "Manga"
    const val VOICE = "Voice"
    // 第2弾以降: Picture / video
}

val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav")
val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
