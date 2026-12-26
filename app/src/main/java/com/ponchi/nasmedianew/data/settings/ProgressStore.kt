package com.ponchi.nasmedianew.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import org.json.JSONObject

private val Context.progressDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nas_media_new_progress"
)

data class AudioResume(
    val trackIndex: Int,
    val trackPath: String,
    val positionMs: Long
)

/**
 * 進捗・軽い設定の保存先。第1弾では Room を入れず、DataStore Preferences に
 * JSON文字列で持つ（brief.md の詰まり対策）。
 * - マンガ読書位置: { zipName: pageIndex }
 * - 音声キュー:     { folderPath: {index, trackPath, positionMs} }
 * - 音声の再生速度: { folderPath: speed }
 */
class ProgressStore(private val context: Context) {

    private val mangaPagesKey = stringPreferencesKey("manga_pages_json")
    private val audioQueuesKey = stringPreferencesKey("audio_queues_json")
    private val audioSpeedsKey = stringPreferencesKey("audio_speeds_json")

    private suspend fun readJson(key: Preferences.Key<String>): JSONObject {
        val raw = context.progressDataStore.data.first()[key]
        return runCatching { JSONObject(raw ?: "{}") }.getOrElse { JSONObject() }
    }

    private suspend fun writeJson(key: Preferences.Key<String>, json: JSONObject) {
        context.progressDataStore.edit { prefs -> prefs[key] = json.toString() }
    }

    suspend fun mangaPage(zipName: String): Int =
        readJson(mangaPagesKey).optInt(zipName, 0).coerceAtLeast(0)

    suspend fun saveMangaPage(zipName: String, page: Int) {
        val json = readJson(mangaPagesKey)
        json.put(zipName, page)
        writeJson(mangaPagesKey, json)
    }

    suspend fun audioResume(folderPath: String): AudioResume? {
        val entry = readJson(audioQueuesKey).optJSONObject(folderPath) ?: return null
        return AudioResume(
            trackIndex = entry.optInt("index", 0),
            trackPath = entry.optString("trackPath", ""),
            positionMs = entry.optLong("positionMs", 0L)
        )
    }

    suspend fun saveAudioQueue(folderPath: String, trackIndex: Int, trackPath: String, positionMs: Long) {
        val json = readJson(audioQueuesKey)
        json.put(
            folderPath,
            JSONObject()
                .put("index", trackIndex)
                .put("trackPath", trackPath)
                .put("positionMs", positionMs)
        )
        writeJson(audioQueuesKey, json)
    }

    suspend fun clearAudioQueue(folderPath: String) {
        val json = readJson(audioQueuesKey)
        json.remove(folderPath)
        writeJson(audioQueuesKey, json)
    }

    suspend fun audioSpeed(folderPath: String): Float =
        readJson(audioSpeedsKey).optDouble(folderPath, 1.0).toFloat()

    suspend fun saveAudioSpeed(folderPath: String, speed: Float) {
        val json = readJson(audioSpeedsKey)
        json.put(folderPath, speed.toDouble())
        writeJson(audioSpeedsKey, json)
    }
}
