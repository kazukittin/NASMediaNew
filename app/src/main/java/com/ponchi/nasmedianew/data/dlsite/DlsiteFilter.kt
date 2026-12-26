package com.ponchi.nasmedianew.data.dlsite

/** DLsite絞り込みのカテゴリ。 */
enum class FilterCategory { GENRE, CIRCLE, PERSON, YEAR }

/**
 * DLsite絞り込みの状態（v2の決定: ハイブリッド＋カテゴリ内AND/OR切替を踏襲）。
 * カテゴリ間はAND。ジャンルだけAND/ORを切り替えられる。
 * PERSON は声優と作者をまとめて扱う。
 */
data class WorkFilterState(
    val genres: Set<String> = emptySet(),
    val genreOr: Boolean = true,
    val circles: Set<String> = emptySet(),
    val people: Set<String> = emptySet(),
    val years: Set<String> = emptySet()
) {
    val isActive: Boolean
        get() = genres.isNotEmpty() || circles.isNotEmpty() ||
            people.isNotEmpty() || years.isNotEmpty()

    fun selectedCount(category: FilterCategory): Int = when (category) {
        FilterCategory.GENRE -> genres.size
        FilterCategory.CIRCLE -> circles.size
        FilterCategory.PERSON -> people.size
        FilterCategory.YEAR -> years.size
    }

    fun matches(info: DlsiteWorkInfo?): Boolean {
        if (!isActive) return true
        if (info == null) return false
        if (genres.isNotEmpty()) {
            val ok = if (genreOr) {
                genres.any { it in info.genres }
            } else {
                genres.all { it in info.genres }
            }
            if (!ok) return false
        }
        if (circles.isNotEmpty() && info.circleName !in circles) return false
        if (people.isNotEmpty()) {
            val persons = info.voiceActors + info.authors
            if (people.none { it in persons }) return false
        }
        if (years.isNotEmpty() && releaseYear(info) !in years) return false
        return true
    }
}

fun releaseYear(info: DlsiteWorkInfo): String =
    Regex("\\d{4}").find(info.releaseDate)?.value.orEmpty()

/** 読み込み済み作品情報から、カテゴリごとの選択肢（名前→件数）を作る。件数降順→名前順。 */
fun filterOptions(
    infos: Collection<DlsiteWorkInfo>,
    category: FilterCategory
): List<Pair<String, Int>> {
    val values: List<String> = when (category) {
        FilterCategory.GENRE -> infos.flatMap { it.genres }
        FilterCategory.CIRCLE -> infos.map { it.circleName }.filter { it.isNotBlank() }
        FilterCategory.PERSON -> infos.flatMap { it.voiceActors + it.authors }
        FilterCategory.YEAR -> infos.map { releaseYear(it) }.filter { it.isNotBlank() }
    }
    return values.groupingBy { it }.eachCount().entries
        .map { it.key to it.value }
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
}
