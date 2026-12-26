package com.ponchi.nasmedianew.feature.manga

/** マンガリーダーの音量キーページ送り。リーダー表示中のみ MainActivity から呼ばれる。 */
object MangaVolumeKeyHandler {
    /** true = 次のページ, false = 前のページ */
    @Volatile var handler: ((Boolean) -> Unit)? = null
}
