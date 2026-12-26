package com.ponchi.nasmedianew.data.smb

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.share.DiskShare
import java.io.File as LocalFile
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.EnumSet
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException

/** Manga共有のZIP一覧・ダウンロード・ZIP読み出し（参照実装 SmbMedia.kt から移植・分割）。 */

fun loadMangaZipNames(credentials: NasCredentials): List<String> =
    withDiskShare(credentials, Shares.MANGA) { share ->
        share.list("")
            .map { it.fileName }
            .filter { it.endsWith(".zip", ignoreCase = true) }
            .sortedWith(::compareNaturally)
    }

fun downloadAndOpenManga(
    credentials: NasCredentials,
    zipName: String,
    cacheDirectory: LocalFile,
    onProgress: ((Long, Long) -> Unit)? = null,
    downloadControl: DownloadControl? = null
): MangaBook {
    val previewDirectory = LocalFile(cacheDirectory, "manga-preview").apply { mkdirs() }
    val cachedZip = LocalFile(previewDirectory, "${zipName.hashCode()}.zip")
    return withDiskShare(credentials, Shares.MANGA) { share ->
        val information = share.getFileInformation(zipName)
        val remoteSize = information.standardInformation.endOfFile
        val remoteModified = information.basicInformation.lastWriteTime.toEpochMillis()
        val cacheIsCurrent = cachedZip.isFile &&
            cachedZip.length() == remoteSize &&
            cachedZip.lastModified() == remoteModified
        var downloadedNow = false
        if (!cacheIsCurrent) {
            downloadRemoteFile(share, zipName, cachedZip, remoteSize, onProgress, downloadControl)
            cachedZip.setLastModified(remoteModified)
            downloadedNow = true
        }
        runCatching {
            readMangaBook(cachedZip, zipName)
        }.recoverCatching {
            if (downloadedNow) throw it
            cachedZip.delete()
            downloadRemoteFile(share, zipName, cachedZip, remoteSize, onProgress, downloadControl)
            cachedZip.setLastModified(remoteModified)
            readMangaBook(cachedZip, zipName)
        }.getOrThrow()
    }
}

fun downloadRemoteFile(
    share: DiskShare,
    remotePath: String,
    destination: LocalFile,
    expectedSize: Long,
    onProgress: ((Long, Long) -> Unit)? = null,
    downloadControl: DownloadControl? = null
) {
    val partialFile = LocalFile(destination.parentFile, "${destination.name}.part")
    partialFile.delete()
    try {
        share.openFile(
            remotePath,
            EnumSet.of(AccessMask.GENERIC_READ),
            EnumSet.noneOf(FileAttributes::class.java),
            EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ),
            SMB2CreateDisposition.FILE_OPEN,
            EnumSet.of(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE)
        ).use { remoteFile ->
            remoteFile.inputStream.use { input ->
                partialFile.outputStream().use { output ->
                    val buffer = ByteArray(256 * 1024)
                    var copied = 0L
                    while (true) {
                        if (downloadControl?.cancelled == true) {
                            throw CancellationException("ダウンロードをキャンセルしました")
                        }
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        copied += read.toLong()
                        onProgress?.invoke(copied, expectedSize)
                    }
                }
            }
        }
        require(partialFile.length() == expectedSize) { "ファイルの取得が完了していません" }
        destination.delete()
        require(partialFile.renameTo(destination)) { "キャッシュを保存できません" }
    } finally {
        partialFile.delete()
    }
}

fun readMangaBook(zip: LocalFile, zipName: String): MangaBook =
    runCatching {
        readMangaBook(zip, zipName, StandardCharsets.UTF_8)
    }.recoverCatching {
        readMangaBook(zip, zipName, Charset.forName("MS932"))
    }.getOrThrow()

fun readMangaBook(zip: LocalFile, zipName: String, charset: Charset): MangaBook {
    ZipFile(zip, charset).use { archive ->
        val pageNames = archive.entries().asSequence()
            .filterNot { it.isDirectory }
            .filter { entry ->
                entry.name.substringAfterLast('.', "").lowercase() in IMAGE_EXTENSIONS
            }
            .map { it.name }
            .sortedWith(::compareNaturally)
            .toList()
        require(pageNames.isNotEmpty()) { "ZIP内に対応画像がありません" }
        return MangaBook(zipName, zip, pageNames, charset)
    }
}

fun readPage(book: MangaBook, pageIndex: Int, maxSide: Int = 2048): Bitmap {
    ZipFile(book.cachedZip, book.charset).use { archive ->
        val entry = archive.getEntry(book.pageNames[pageIndex])
            ?: error("ページが見つかりません")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        archive.getInputStream(entry).use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "画像を読み取れません" }
        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight, maxSide)
        }
        return archive.getInputStream(entry).use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("画像を読み取れません")
    }
}

fun calculateSampleSize(width: Int, height: Int, maxSide: Int): Int {
    var sampleSize = 1
    while (width / sampleSize > maxSide || height / sampleSize > maxSide) {
        sampleSize *= 2
    }
    return sampleSize
}

fun mangaCacheSizeBytes(cacheDirectory: LocalFile): Long {
    val previewDirectory = LocalFile(cacheDirectory, "manga-preview")
    if (!previewDirectory.isDirectory) return 0L
    return previewDirectory.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

fun isMangaCached(cacheDirectory: LocalFile, zipName: String): Boolean {
    val cachedZip = LocalFile(
        LocalFile(cacheDirectory, "manga-preview"), "${zipName.hashCode()}.zip"
    )
    return cachedZip.isFile && cachedZip.length() > 0L
}
