package com.ponchi.nasmedianew

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ponchi.nasmedianew.data.settings.ProgressStore
import com.ponchi.nasmedianew.data.smb.AudioPlaylist
import com.ponchi.nasmedianew.data.smb.MangaBook
import com.ponchi.nasmedianew.data.smb.NasCredentials
import com.ponchi.nasmedianew.data.smb.mangaCacheSizeBytes
import com.ponchi.nasmedianew.feature.audio.AudioBrowserScreen
import com.ponchi.nasmedianew.feature.audio.AudioPlayerScreen
import com.ponchi.nasmedianew.feature.connect.ConnectScreen
import com.ponchi.nasmedianew.feature.home.HomeScreen
import com.ponchi.nasmedianew.feature.manga.MangaListScreen
import com.ponchi.nasmedianew.feature.manga.MangaReaderScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File as LocalFile

object Routes {
    const val HOME = "home"
    const val MANGA = "manga"
    const val READER = "reader"
    const val AUDIO = "audio"
    const val PLAYER = "player"
}

/**
 * アプリ全体の土台。未接続なら ConnectScreen、接続後は下部ナビ付き NavHost を出す。
 * 開いているマンガ本・プレイリストはここで保持し、各画面へコールバックで渡す
 * （第1弾では画面間の引き渡しをシンプルにするため NavArgs を使わない）。
 */
@Composable
fun NasApp(cacheDirectory: LocalFile, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val progressStore = remember { ProgressStore(context) }
    var credentials by remember { mutableStateOf<NasCredentials?>(null) }
    var openedBook by remember { mutableStateOf<MangaBook?>(null) }
    var openedPlaylist by remember { mutableStateOf<AudioPlaylist?>(null) }
    var mangaCacheBytes by remember { mutableStateOf(0L) }

    val currentCredentials = credentials
    if (currentCredentials == null) {
        ConnectScreen(
            onConnected = { credentials = it },
            modifier = modifier
        )
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in listOf(Routes.HOME, Routes.MANGA, Routes.AUDIO)

    LaunchedEffect(currentRoute) {
        if (currentRoute == Routes.HOME) {
            mangaCacheBytes = withContext(Dispatchers.IO) {
                mangaCacheSizeBytes(cacheDirectory)
            }
        }
    }

    fun disconnect() {
        openedBook = null
        openedPlaylist = null
        credentials = null
    }

    Scaffold(
        modifier = modifier,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == Routes.HOME,
                        onClick = {
                            navController.navigate(Routes.HOME) {
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Text("⌂") },
                        label = { Text("ホーム") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.MANGA,
                        onClick = {
                            navController.navigate(Routes.MANGA) {
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Text("📖") },
                        label = { Text("マンガ") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.AUDIO,
                        onClick = {
                            navController.navigate(Routes.AUDIO) {
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Text("♪") },
                        label = { Text("音声") }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    server = currentCredentials.server,
                    mangaCacheBytes = mangaCacheBytes,
                    onOpenManga = { navController.navigate(Routes.MANGA) },
                    onOpenAudio = { navController.navigate(Routes.AUDIO) },
                    onDisconnect = { disconnect() }
                )
            }
            composable(Routes.MANGA) {
                MangaListScreen(
                    credentials = currentCredentials,
                    onOpenBook = { book ->
                        openedBook = book
                        navController.navigate(Routes.READER)
                    }
                )
            }
            composable(Routes.READER) {
                val book = openedBook
                if (book == null) {
                    LaunchedEffect(Unit) { navController.popBackStack() }
                } else {
                    ReaderRoute(
                        book = book,
                        progressStore = progressStore,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
            composable(Routes.AUDIO) {
                AudioBrowserScreen(
                    credentials = currentCredentials,
                    progressStore = progressStore,
                    onOpenPlaylist = { playlist ->
                        openedPlaylist = playlist
                        navController.navigate(Routes.PLAYER)
                    }
                )
            }
            composable(Routes.PLAYER) {
                val playlist = openedPlaylist
                if (playlist == null) {
                    LaunchedEffect(Unit) { navController.popBackStack() }
                } else {
                    AudioPlayerScreen(
                        playlist = playlist,
                        credentials = currentCredentials,
                        progressStore = progressStore,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}

/** 保存済みの続きページを読み込んでからリーダーを開くラッパ。 */
@Composable
private fun ReaderRoute(
    book: MangaBook,
    progressStore: ProgressStore,
    onBack: () -> Unit
) {
    var initialPage by remember(book) { mutableStateOf<Int?>(null) }
    LaunchedEffect(book) {
        initialPage = progressStore.mangaPage(book.zipName)
    }
    val start = initialPage
    if (start != null) {
        MangaReaderScreen(
            book = book,
            initialPage = start,
            progressStore = progressStore,
            onBack = onBack
        )
    }
}
