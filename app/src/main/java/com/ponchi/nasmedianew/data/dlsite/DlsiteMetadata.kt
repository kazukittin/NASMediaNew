package com.ponchi.nasmedianew.data.dlsite

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.Html
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * DLsite連携（NASMediaApp v2 の DlsiteMetadata.kt から移植）。
 * ファイル名・フォルダ名から RJコードを抽出し、DLsite作品ページのHTMLから
 * タイトル・サークル・ジャケット等を取得する。メタデータは端末内に30日キャッシュ。
 * RJコードが名前に無い作品は対象外。
 */
data class DlsiteWorkInfo(
    val productId: String,
    val title: String,
    val circleName: String,
    val description: String,
    val coverUrl: String,
    val productUrl: String,
    val releaseDate: String,
    val voiceActors: List<String>,
    val genres: List<String>,
    val authors: List<String> = emptyList()
)

private val DLSITE_PRODUCT_ID = Regex("(?i)(?<![A-Z0-9])RJ\\d{6,8}(?!\\d)")
private const val DLSITE_CACHE_PREFERENCES = "dlsite_work_metadata"
private const val DLSITE_CACHE_MAX_AGE_MILLIS = 30L * 24L * 60L * 60L * 1_000L

/** 全角英数字を半角に寄せる（ＲＪ１２３４５６ のような表記ゆれ対策）。 */
private fun normalizeHalfWidth(text: String): String =
    text.map { ch ->
        when (ch) {
            in 'Ａ'..'Ｚ' -> (ch.code - 'Ａ'.code + 'A'.code).toChar()
            in 'ａ'..'ｚ' -> (ch.code - 'ａ'.code + 'a'.code).toChar()
            in '０'..'９' -> (ch.code - '０'.code + '0'.code).toChar()
            else -> ch
        }
    }.joinToString("")

fun findDlsiteProductId(text: String): String? =
    DLSITE_PRODUCT_ID.find(normalizeHalfWidth(text))?.value?.uppercase()

/**
 * SMBパス全体からRJコードを探す。末尾のフォルダ名に無ければ親フォルダをさかのぼる。
 * 例: 「RJ391174→WAV（MP3）」フォルダの中や、その配下のWAVフォルダからでも
 * 作品フォルダのRJコードを拾えるようにするため。
 */
fun findDlsiteProductIdInPath(path: String): String? {
    val segments = path.split('\\', '/').filter { it.isNotBlank() }
    for (segment in segments.asReversed()) {
        findDlsiteProductId(segment)?.let { return it }
    }
    return null
}

/** ファイルパスから、その作品フォルダ（RJコードを含む最も深い階層）のパスを返す。無ければnull。 */
fun findWorkRootPath(filePath: String): String? {
    val segments = filePath.split('\\', '/').filter { it.isNotBlank() }.dropLast(1)
    val index = segments.indexOfLast { findDlsiteProductId(it) != null }
    if (index < 0) return null
    return segments.subList(0, index + 1).joinToString("\\")
}

suspend fun loadDlsiteWorkInfo(
    context: Context,
    name: String
): DlsiteWorkInfo? {
    val productId = findDlsiteProductId(name) ?: return null
    return loadDlsiteWorkInfoById(context, productId)
}

/** パス（フォルダ階層）からRJコードを解決して作品情報を読み込む。 */
suspend fun loadDlsiteWorkInfoForPath(
    context: Context,
    path: String
): DlsiteWorkInfo? {
    val productId = findDlsiteProductIdInPath(path) ?: return null
    return loadDlsiteWorkInfoById(context, productId)
}

private suspend fun loadDlsiteWorkInfoById(
    context: Context,
    productId: String
): DlsiteWorkInfo? = withContext(Dispatchers.IO) {
    val preferences = context.getSharedPreferences(
        DLSITE_CACHE_PREFERENCES,
        Context.MODE_PRIVATE
    )
    val cached = preferences.getString(productId, null)?.let(::decodeCachedWorkInfo)
    if (cached != null && System.currentTimeMillis() - cached.second < DLSITE_CACHE_MAX_AGE_MILLIS) {
        return@withContext cached.first
    }
    runCatching { fetchDlsiteWorkInfo(productId) }
        .onSuccess { workInfo ->
            preferences.edit()
                .putString(productId, encodeCachedWorkInfo(workInfo, System.currentTimeMillis()))
                .apply()
        }
        .getOrNull() ?: cached?.first
}

suspend fun loadDlsiteCoverBitmap(
    context: Context,
    workInfo: DlsiteWorkInfo
): Bitmap? = withContext(Dispatchers.IO) {
    if (workInfo.coverUrl.isBlank()) return@withContext null
    val directory = File(context.cacheDir, "dlsite-cover-cache").apply { mkdirs() }
    val cached = File(directory, "${workInfo.productId}.jpg")
    if (!cached.isFile || cached.length() == 0L) {
        val partial = File(directory, "${workInfo.productId}.part")
        partial.delete()
        runCatching {
            openConnection(workInfo.coverUrl).run {
                inputStream.use { input ->
                    partial.outputStream().use { output -> input.copyTo(output) }
                }
                disconnect()
            }
            if (partial.length() > 0L) {
                cached.delete()
                check(partial.renameTo(cached))
            }
        }.onFailure { partial.delete() }.getOrNull()
    }
    BitmapFactory.decodeFile(cached.absolutePath)
}

private fun fetchDlsiteWorkInfo(productId: String): DlsiteWorkInfo {
    val requestedUrl =
        "https://www.dlsite.com/home/work/=/product_id/$productId.html/?locale=ja_JP"
    val html = openConnection(requestedUrl).run {
        inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }.also { disconnect() }
    }
    val titleWithCircle = metaContent(html, "og:title")
        ?.substringBefore(" | DLsite")
        ?.trim()
        .orEmpty()
    require(titleWithCircle.isNotBlank()) { "DLsite作品情報を取得できません" }
    val titleAndCircle = Regex("^(.*) \\[([^]]+)]$").matchEntire(titleWithCircle)
    val title = titleAndCircle?.groupValues?.get(1)?.trim().orEmpty()
        .ifBlank { titleWithCircle }
    val circle = titleAndCircle?.groupValues?.get(2)?.trim().orEmpty()
    return DlsiteWorkInfo(
        productId = productId,
        title = title,
        circleName = circle,
        description = metaContent(html, "og:description").orEmpty(),
        coverUrl = metaContent(html, "og:image")
            ?: metaContent(html, "twitter:image:src").orEmpty(),
        productUrl = metaContent(html, "og:url") ?: requestedUrl,
        releaseDate = outlineValue(html, "販売日").orEmpty(),
        voiceActors = outlineListValues(html, "声優", splitOnSlash = true),
        genres = outlineListValues(html, "ジャンル", splitOnSlash = false),
        authors = outlineListValues(html, "作者", splitOnSlash = true)
    )
}

private fun openConnection(url: String): HttpURLConnection =
    (URL(url).openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = true
        connectTimeout = 15_000
        readTimeout = 20_000
        setRequestProperty("User-Agent", "NASMediaNew/1.0 Android")
        setRequestProperty("Accept-Language", "ja-JP,ja;q=0.9")
        setRequestProperty("Cookie", "adultchecked=1")
        connect()
        check(responseCode in 200..299) { "DLsiteへの接続に失敗しました: $responseCode" }
    }

private fun metaContent(html: String, key: String): String? {
    val tag = Regex(
        "<meta[^>]+(?:property|name)=[\\\"']${Regex.escape(key)}[\\\"'][^>]*>",
        RegexOption.IGNORE_CASE
    ).find(html)?.value ?: return null
    val value = Regex("content=[\\\"'](.*?)[\\\"']", RegexOption.IGNORE_CASE)
        .find(tag)?.groupValues?.get(1) ?: return null
    return Html.fromHtml(value, Html.FROM_HTML_MODE_LEGACY).toString()
}

private fun outlineRawValue(html: String, label: String): String? {
    // 現在のDLsiteは <dt class="c-productInfo__key">ラベル</dt><dd class="c-productInfo__value">値</dd> 形式
    val dtPattern = Regex(
        "<dt[^>]*>\\s*${Regex.escape(label)}\\s*</dt>\\s*<dd[^>]*>([\\s\\S]*?)</dd>",
        RegexOption.IGNORE_CASE
    )
    dtPattern.find(html)?.groupValues?.get(1)?.let { return it }
    // 旧レイアウト（テーブル形式）のフォールバック
    val thPattern = Regex(
        "<th[^>]*>\\s*${Regex.escape(label)}\\s*</th>[\\s\\S]*?<td[^>]*>([\\s\\S]*?)</td>",
        RegexOption.IGNORE_CASE
    )
    return thPattern.find(html)?.groupValues?.get(1)
}

private fun stripHtmlFragment(raw: String): String {
    val withoutComments = raw.replace(Regex("<!--[\\s\\S]*?-->"), " ")
    return Html.fromHtml(withoutComments, Html.FROM_HTML_MODE_LEGACY)
        .toString()
        .replace(Regex("\\s+"), " ")
        .trim()
}

private fun outlineValue(html: String, label: String): String? {
    val rawValue = outlineRawValue(html, label) ?: return null
    return stripHtmlFragment(rawValue)
}

private fun outlineListValues(
    html: String,
    label: String,
    splitOnSlash: Boolean
): List<String> {
    val rawValue = outlineRawValue(html, label) ?: return emptyList()
    // ジャンルや声優は値ごとに <a> リンクになっているので、リンク単位で拾うのが正確
    val linkTexts = Regex("<a[^>]*>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE)
        .findAll(rawValue)
        .map { stripHtmlFragment(it.groupValues[1]) }
        .filter(String::isNotEmpty)
        .toList()
    if (linkTexts.isNotEmpty()) return linkTexts.distinct()
    val text = stripHtmlFragment(rawValue)
    if (text.isEmpty()) return emptyList()
    val parts = if (splitOnSlash) {
        text.split(Regex("\\s*(?:/|／)\\s*|\\s+"))
    } else {
        // ジャンル名自体に「/」を含むものがあるため、空白でのみ区切る
        text.split(Regex("\\s+"))
    }
    return parts.map(String::trim).filter(String::isNotEmpty).distinct()
}

private fun encodeCachedWorkInfo(info: DlsiteWorkInfo, fetchedAt: Long): String =
    JSONObject()
        .put("productId", info.productId)
        .put("title", info.title)
        .put("circleName", info.circleName)
        .put("description", info.description)
        .put("coverUrl", info.coverUrl)
        .put("productUrl", info.productUrl)
        .put("releaseDate", info.releaseDate)
        .put("voiceActors", info.voiceActors.joinToString("\n"))
        .put("genres", info.genres.joinToString("\n"))
        .put("authors", info.authors.joinToString("\n"))
        .put("schemaVersion", 4)
        .put("fetchedAt", fetchedAt)
        .toString()

private fun decodeCachedWorkInfo(json: String): Pair<DlsiteWorkInfo, Long>? = runCatching {
    val value = JSONObject(json)
    DlsiteWorkInfo(
        productId = value.getString("productId"),
        title = value.getString("title"),
        circleName = value.optString("circleName"),
        description = value.optString("description"),
        coverUrl = value.optString("coverUrl"),
        productUrl = value.optString("productUrl"),
        releaseDate = value.optString("releaseDate"),
        voiceActors = value.optString("voiceActors").lineSequence().filter(String::isNotBlank).toList(),
        genres = value.optString("genres").lineSequence().filter(String::isNotBlank).toList(),
        authors = value.optString("authors").lineSequence().filter(String::isNotBlank).toList()
    ) to if (value.optInt("schemaVersion") >= 4) value.optLong("fetchedAt") else 0L
}.getOrNull()
