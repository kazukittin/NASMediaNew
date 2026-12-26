package com.ponchi.nasmedianew

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ponchi.nasmedianew.feature.manga.MangaVolumeKeyHandler
import com.ponchi.nasmedianew.ui.theme.NASMediaNewTheme

class MainActivity : ComponentActivity() {
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val handler = MangaVolumeKeyHandler.handler
        if (handler != null) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    handler(true)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    handler(false)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NASMediaNewTheme {
                NasApp(cacheDirectory = cacheDir)
            }
        }
    }
}
