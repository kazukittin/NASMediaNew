package com.ponchi.nasmedianew.feature.connect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.ponchi.nasmedianew.data.settings.SecureNasCredentials
import com.ponchi.nasmedianew.data.smb.NasCredentials
import com.ponchi.nasmedianew.data.smb.classifyNasConnectionError
import com.ponchi.nasmedianew.data.smb.testConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 接続画面。保存済み認証情報があれば自動入力し、起動時に一度だけ自動接続を試す。
 * 接続成功時は onConnected に（保存するかどうかの判断込みで）認証情報を渡す。
 */
@Composable
fun ConnectScreen(
    onConnected: (NasCredentials) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var server by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var rememberLogin by remember { mutableStateOf(false) }
    var hasSaved by remember { mutableStateOf(SecureNasCredentials.hasSaved(context)) }
    var isConnecting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var autoConnectTried by remember { mutableStateOf(false) }

    fun tryConnect(credentials: NasCredentials, saveLogin: Boolean) {
        if (isConnecting) return
        isConnecting = true
        errorMessage = null
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) { testConnection(credentials) }
            }.onSuccess {
                if (saveLogin) {
                    withContext(Dispatchers.IO) {
                        SecureNasCredentials.save(context, credentials)
                    }
                }
                isConnecting = false
                onConnected(credentials)
            }.onFailure { error ->
                isConnecting = false
                errorMessage = classifyNasConnectionError(error)
            }
        }
    }

    // 保存済みなら自動入力＋自動接続（初回表示時のみ）
    LaunchedEffect(Unit) {
        if (autoConnectTried) return@LaunchedEffect
        autoConnectTried = true
        val saved = withContext(Dispatchers.IO) {
            runCatching { SecureNasCredentials.load(context) }.getOrNull()
        }
        if (saved != null) {
            server = saved.server
            username = saved.username
            password = saved.password
            rememberLogin = true
            tryConnect(saved, saveLogin = true)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("NAS Media New", style = MaterialTheme.typography.headlineMedium)
        Text(
            "NAS（Synology DS223j）にSMBで接続します",
            style = MaterialTheme.typography.bodyMedium
        )
        OutlinedTextField(
            value = server,
            onValueChange = { server = it },
            label = { Text("サーバー（IPアドレス / ホスト名）") },
            singleLine = true,
            enabled = !isConnecting,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("ユーザー名") },
            singleLine = true,
            enabled = !isConnecting,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("パスワード") },
            singleLine = true,
            enabled = !isConnecting,
            visualTransformation = if (showPassword) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                TextButton(onClick = { showPassword = !showPassword }) {
                    Text(if (showPassword) "隠す" else "表示")
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = rememberLogin,
                onCheckedChange = { rememberLogin = it },
                enabled = !isConnecting
            )
            Text("ログイン情報を保存する（Keystoreで暗号化）")
        }
        if (errorMessage != null) {
            Text(
                errorMessage!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Button(
            onClick = {
                tryConnect(
                    NasCredentials(server.trim(), username.trim(), password),
                    saveLogin = rememberLogin
                )
            },
            enabled = !isConnecting && server.isNotBlank() && username.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isConnecting) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
            Text(if (isConnecting) "接続中…" else "接続")
        }
        if (hasSaved && !isConnecting) {
            TextButton(
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { SecureNasCredentials.clear(context) }
                        hasSaved = false
                        password = ""
                        rememberLogin = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("保存したログイン情報を削除")
            }
        }
    }
}
