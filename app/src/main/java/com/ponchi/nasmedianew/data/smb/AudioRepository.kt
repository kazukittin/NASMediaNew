package com.ponchi.nasmedianew.data.smb

import com.hierynomus.msfscc.FileAttributes

/** Voice共有のフォルダ階層ブラウズ（参照実装 SmbMedia.kt から移植・分割）。 */

fun loadAudioEntries(credentials: NasCredentials, path: String): List<AudioEntry> =
    withDiskShare(credentials, Shares.VOICE) { share ->
        share.list(path).asSequence()
            .filterNot { it.fileName == "." || it.fileName == ".." }
            .mapNotNull { info ->
                val directory =
                    info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L
                val audio = info.fileName.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS
                if (!directory && !audio) return@mapNotNull null
                AudioEntry(info.fileName, joinSmbPath(path, info.fileName), directory)
            }
            .sortedWith { left, right ->
                when {
                    left.isDirectory && !right.isDirectory -> -1
                    !left.isDirectory && right.isDirectory -> 1
                    else -> compareNaturally(left.name, right.name)
                }
            }.toList()
    }

private const val MAX_AUDIO_AUTO_ADVANCE_DEPTH = 12

/** 単一フォルダだけの階層は自動で潜る（参照実装の挙動を踏襲）。 */
fun resolveAudioDirectory(credentials: NasCredentials, initialPath: String): ResolvedAudioDirectory {
    var path = initialPath
    repeat(MAX_AUDIO_AUTO_ADVANCE_DEPTH) {
        val entries = loadAudioEntries(credentials, path)
        val onlyEntry = entries.singleOrNull()
        if (onlyEntry == null || !onlyEntry.isDirectory) {
            return ResolvedAudioDirectory(path, entries)
        }
        path = onlyEntry.path
    }
    return ResolvedAudioDirectory(path, loadAudioEntries(credentials, path))
}
