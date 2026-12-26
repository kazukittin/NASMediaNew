package com.ponchi.nasmedianew.data.smb

import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare

/**
 * SMB接続の土台。参照プロジェクト (v2) の withDiskShare / classifyNasConnectionError を
 * 移植・分割したもの。接続は呼び出しごとに張って閉じる（常駐接続は持たない）。
 */
inline fun <T> withDiskShare(
    credentials: NasCredentials,
    shareName: String,
    block: (DiskShare) -> T
): T {
    SMBClient().use { client ->
        client.connect(credentials.server).use { connection ->
            val authentication = AuthenticationContext(
                credentials.username,
                credentials.password.toCharArray(),
                null
            )
            connection.authenticate(authentication).use { session ->
                (session.connectShare(shareName) as DiskShare).use { share ->
                    return block(share)
                }
            }
        }
    }
}

/** 接続テスト: Manga共有のルート一覧が取れれば接続成功とみなす。 */
fun testConnection(credentials: NasCredentials) {
    withDiskShare(credentials, Shares.MANGA) { share ->
        share.list("")
    }
}

fun joinSmbPath(parent: String, child: String): String =
    if (parent.isEmpty()) child else "$parent\\$child"

fun parentSmbPath(path: String): String = path.substringBeforeLast('\\', "")

fun fileNameOf(path: String): String = path.substringAfterLast('\\')

/** 数字を数値として比べる自然順ソート（参照実装から移植）。 */
fun compareNaturally(left: String, right: String): Int {
    val leftParts = NATURAL_SORT_PARTS.findAll(left.lowercase()).map { it.value }.toList()
    val rightParts = NATURAL_SORT_PARTS.findAll(right.lowercase()).map { it.value }.toList()
    val commonSize = minOf(leftParts.size, rightParts.size)
    for (index in 0 until commonSize) {
        val leftPart = leftParts[index]
        val rightPart = rightParts[index]
        val comparison = if (leftPart.all(Char::isDigit) && rightPart.all(Char::isDigit)) {
            val normalizedLeft = leftPart.trimStart('0').ifEmpty { "0" }
            val normalizedRight = rightPart.trimStart('0').ifEmpty { "0" }
            normalizedLeft.length.compareTo(normalizedRight.length)
                .takeIf { it != 0 }
                ?: normalizedLeft.compareTo(normalizedRight)
        } else {
            leftPart.compareTo(rightPart)
        }
        if (comparison != 0) return comparison
    }
    return leftParts.size.compareTo(rightParts.size)
}

private val NATURAL_SORT_PARTS = Regex("\\d+|\\D+")

/** 接続エラーを原因別メッセージに振り分ける（参照実装から移植）。 */
fun classifyNasConnectionError(error: Throwable): String {
    val details = generateSequence(error) { it.cause }
        .flatMap { throwable ->
            sequenceOf(throwable.javaClass.name, throwable.message.orEmpty())
        }
        .joinToString(" ")
        .lowercase()
    return when {
        details.contains("logon_failure") || details.contains("logon failure") ||
            details.contains("access_denied") || details.contains("access denied") ||
            details.contains("authentication") || details.contains("ntlm") ||
            details.contains("パスワード") ->
            "認証に失敗しました。ユーザー名とパスワードを確認してください"
        details.contains("bad_network_name") || details.contains("bad network name") ||
            details.contains("object_name_not_found") || details.contains("object name not found") ||
            details.contains("object_path_not_found") || details.contains("no such file") ||
            (details.contains("share") && details.contains("not found")) ->
            "共有フォルダが見つかりません。NASの共有フォルダ（Manga / Voice）を確認してください"
        details.contains("unknownhost") || details.contains("timed out") ||
            details.contains("timeout") || details.contains("connectexception") ||
            details.contains("noroutetohost") || details.contains("unreachable") ||
            details.contains("ehostunreach") || details.contains("etimedout") ||
            details.contains("connection refused") || details.contains("failed to connect") ->
            "NASに接続できません。NASの電源とIPアドレス、同じネットワークに接続しているか確認してください"
        else -> "接続できません。NASとネットワークの状態を確認してください"
    }
}
