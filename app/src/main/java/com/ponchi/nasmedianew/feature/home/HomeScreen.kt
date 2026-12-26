package com.ponchi.nasmedianew.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ponchi.nasmedianew.data.settings.SecureNasCredentials
import com.ponchi.nasmedianew.ui.components.formatFileSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    server: String,
    mangaCacheBytes: Long,
    onOpenManga: () -> Unit,
    onOpenAudio: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("NAS Media New", style = MaterialTheme.typography.headlineMedium)
        Text(
            "接続先: $server",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        MediaEntryCard(
            title = "マンガ",
            description = "Manga共有のZIP一覧・リーダー",
            onClick = onOpenManga
        )
        MediaEntryCard(
            title = "音声",
            description = "Voice共有のフォルダ閲覧・再生",
            onClick = onOpenAudio
        )
        Text(
            "マンガキャッシュ: ${formatFileSize(mangaCacheBytes)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth()) {
            Text("切断する")
        }
        TextButton(
            onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) { SecureNasCredentials.clear(context) }
                    onDisconnect()
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("保存したログイン情報も削除して切断")
        }
    }
}

@Composable
private fun MediaEntryCard(title: String, description: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(description, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
