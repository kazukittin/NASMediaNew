package com.ponchi.nasmedianew.feature.manga

import android.app.Activity
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.ponchi.nasmedianew.data.settings.ProgressStore
import com.ponchi.nasmedianew.data.smb.MangaBook
import com.ponchi.nasmedianew.data.smb.readPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SWIPE_THRESHOLD_PX = 80f

/**
 * ZIPリーダー。左開き（右→左に読む）前提で、参照実装の操作を踏襲する:
 * - 右タップ / 左スワイプ / 音量＋ = 次ページ
 * - 左タップ / 右スワイプ / 音量－ = 前ページ
 * - 中央タップ = 上部バー（タイトル＋スライダー）表示切替
 * ページ変更のたびに ProgressStore へ終了位置を保存する。
 */
@Composable
fun MangaReaderScreen(
    book: MangaBook,
    initialPage: Int,
    progressStore: ProgressStore,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activity = LocalContext.current as? Activity
    val scope = rememberCoroutineScope()
    var currentPage by remember(book) {
        mutableIntStateOf(initialPage.coerceIn(0, book.pageNames.lastIndex))
    }
    var bitmap by remember(book) { mutableStateOf<Bitmap?>(null) }
    var errorMessage by remember(book) { mutableStateOf<String?>(null) }
    var showUi by remember(book) { mutableStateOf(true) }
    val pageCache = remember(book) { mutableMapOf<Int, Bitmap>() }

    BackHandler(onBack = onBack)

    DisposableEffect(book) {
        MangaVolumeKeyHandler.handler = { next ->
            if (next) {
                if (currentPage < book.pageNames.lastIndex) currentPage++
            } else if (currentPage > 0) {
                currentPage--
            }
        }
        onDispose { MangaVolumeKeyHandler.handler = null }
    }

    DisposableEffect(activity) {
        val controller = activity?.let {
            WindowCompat.getInsetsController(it.window, it.window.decorView)
        }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    LaunchedEffect(book, currentPage) {
        val requestedPage = currentPage
        scope.launch { progressStore.saveMangaPage(book.zipName, requestedPage) }
        errorMessage = null
        bitmap = pageCache[requestedPage]
        runCatching {
            pageCache[requestedPage] ?: withContext(Dispatchers.IO) {
                readPage(book, requestedPage)
            }
        }.onSuccess { loaded ->
            pageCache[requestedPage] = loaded
            bitmap = loaded
            // 前後ページだけ先読みし、それ以外はキャッシュから落とす
            val pagesToKeep = listOf(requestedPage - 1, requestedPage, requestedPage + 1)
                .filter { it in book.pageNames.indices }.toSet()
            pageCache.keys.filterNot { it in pagesToKeep }.toList()
                .forEach { pageCache.remove(it) }
            pagesToKeep.filterNot { pageCache.containsKey(it) }.forEach { page ->
                runCatching {
                    withContext(Dispatchers.IO) { readPage(book, page) }
                }.onSuccess { pageCache[page] = it }
            }
        }.onFailure {
            errorMessage = "このページを読み取れませんでした"
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        when {
            bitmap != null -> Box(
                modifier = Modifier.fillMaxSize().pointerInput(currentPage, book.pageNames.size) {
                    var totalDrag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { totalDrag = 0f },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            totalDrag += dragAmount
                        },
                        onDragEnd = {
                            when {
                                totalDrag < -SWIPE_THRESHOLD_PX &&
                                    currentPage < book.pageNames.lastIndex -> currentPage++
                                totalDrag > SWIPE_THRESHOLD_PX &&
                                    currentPage > 0 -> currentPage--
                            }
                        }
                    )
                }
            ) {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = "${book.zipName}の${currentPage + 1}ページ目",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
                Row(modifier = Modifier.fillMaxSize()) {
                    TapZone(
                        modifier = Modifier.weight(1f),
                        enabled = currentPage > 0,
                        onClick = { currentPage-- }
                    )
                    TapZone(
                        modifier = Modifier.weight(1f),
                        enabled = true,
                        onClick = { showUi = !showUi }
                    )
                    TapZone(
                        modifier = Modifier.weight(1f),
                        enabled = currentPage < book.pageNames.lastIndex,
                        onClick = { currentPage++ }
                    )
                }
            }
            errorMessage != null -> Text(
                errorMessage!!,
                color = Color.White,
                modifier = Modifier.align(Alignment.Center)
            )
            else -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }

        if (showUi) {
            Box(
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    book.zipName,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Box(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${currentPage + 1} / ${book.pageNames.size}",
                        color = Color.White,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    // 左開き: スライダーは右が先頭ページになるよう反転表示する
                    Slider(
                        value = (book.pageNames.lastIndex - currentPage).toFloat(),
                        onValueChange = { value ->
                            currentPage = book.pageNames.lastIndex - value.toInt()
                        },
                        valueRange = 0f..book.pageNames.lastIndex.toFloat(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun TapZone(modifier: Modifier = Modifier, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = modifier.fillMaxHeight().clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
    )
}
