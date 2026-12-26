package com.ponchi.nasmedianew.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ponchi.nasmedianew.data.dlsite.DlsiteWorkInfo
import com.ponchi.nasmedianew.data.dlsite.findDlsiteProductId
import com.ponchi.nasmedianew.data.dlsite.findDlsiteProductIdInPath
import com.ponchi.nasmedianew.data.dlsite.loadDlsiteCoverBitmap
import com.ponchi.nasmedianew.data.dlsite.loadDlsiteWorkInfo
import com.ponchi.nasmedianew.data.dlsite.loadDlsiteWorkInfoForPath

/** 名前（ファイル名・フォルダ名）からDLsite作品情報を非同期で読み込む。RJコードが無ければ null のまま。 */
@Composable
fun rememberDlsiteWorkInfo(name: String): DlsiteWorkInfo? {
    val context = LocalContext.current
    var info by remember(name) { mutableStateOf<DlsiteWorkInfo?>(null) }
    LaunchedEffect(name) {
        info = if (findDlsiteProductId(name) != null) {
            runCatching { loadDlsiteWorkInfo(context, name) }.getOrNull()
        } else {
            null
        }
    }
    return info
}

/** SMBパスから作品情報を読み込む。末尾フォルダにRJが無ければ親フォルダをさかのぼる。 */
@Composable
fun rememberDlsiteWorkInfoForPath(path: String): DlsiteWorkInfo? {
    val context = LocalContext.current
    var info by remember(path) { mutableStateOf<DlsiteWorkInfo?>(null) }
    LaunchedEffect(path) {
        info = if (findDlsiteProductIdInPath(path) != null) {
            runCatching { loadDlsiteWorkInfoForPath(context, path) }.getOrNull()
        } else {
            null
        }
    }
    return info
}

/** 作品情報からジャケット画像を非同期で読み込む。 */
@Composable
fun rememberDlsiteCoverBitmap(info: DlsiteWorkInfo?): Bitmap? {
    val context = LocalContext.current
    var bitmap by remember(info?.productId) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(info) {
        bitmap = info?.let {
            runCatching { loadDlsiteCoverBitmap(context, it) }.getOrNull()
        }
    }
    return bitmap
}

/** 一覧用の表紙サムネイル。読み込み前や対象外のときはプレースホルダを表示する。 */
@Composable
fun DlsiteCoverThumb(
    name: String,
    size: Dp = 54.dp,
    placeholderText: String = "RJ"
) {
    val info = rememberDlsiteWorkInfo(name)
    val bitmap = rememberDlsiteCoverBitmap(info)
    DlsiteCoverImage(bitmap = bitmap, size = size, placeholderText = placeholderText)
}

@Composable
fun DlsiteCoverImage(
    bitmap: Bitmap?,
    size: Dp,
    placeholderText: String = "RJ"
) {
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size)
        )
    } else {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(size)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    placeholderText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
