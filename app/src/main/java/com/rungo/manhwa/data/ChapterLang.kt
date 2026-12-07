package com.rungo.manhwa.data

import eu.kanade.tachiyomi.source.model.SChapter
import java.text.Normalizer

/**
 * Algumas fontes listam o mesmo capítulo várias vezes, uma por versão/idioma, indicando-a no campo
 * "scanlator" (ex.: "Sem texto", "Original", "Português"). Quando há repetição, fica só a versão no idioma
 * escolhido pelo usuário; se nenhuma versão do grupo casar com o idioma, o grupo é mantido inteiro.
 */
private val LANG_WORDS: Map<String, List<String>> = mapOf(
    "pt" to listOf("portugues", "portuguese", "pt-br", "ptbr", "pt br", "brasil", "brazil", "(pt)", "[pt]"),
    "en" to listOf("english", "ingles", "(en)", "[en]"),
    "es" to listOf("espanol", "spanish", "castellano", "(es)", "[es]"),
    "fr" to listOf("francais", "french", "(fr)", "[fr]"),
    "it" to listOf("italiano", "italian", "(it)", "[it]"),
    "id" to listOf("indonesia", "indonesian", "(id)", "[id]"),
    "ru" to listOf("russian", "russo", "русский"),
    "ko" to listOf("korean", "coreano", "한국어"),
    "ja" to listOf("japanese", "japones", "日本語"),
    "zh" to listOf("chinese", "chines", "中文"),
    "tr" to listOf("turkish", "turco", "turkce"),
    "vi" to listOf("vietnamese", "vietnamita", "tieng viet"),
    "th" to listOf("thai", "tailandes", "ไทย"),
    "ar" to listOf("arabic", "arabe", "العربية"),
)

private fun fold(s: String): String =
    Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

private fun chapterKey(c: SChapter): String = fold(c.name).replace(Regex("\\s+"), " ").trim()

fun filterChaptersByLang(chapters: List<SChapter>, langs: Set<String>): List<SChapter> {
    if (langs.isEmpty() || chapters.size < 2) return chapters
    val words = langs.flatMap { LANG_WORDS[it.substringBefore('-').lowercase()].orEmpty() }
    if (words.isEmpty()) return chapters
    val groups = chapters.groupBy { chapterKey(it) }
    if (groups.size == chapters.size) return chapters // sem repetição
    val keep = HashSet<SChapter>()
    for (g in groups.values) {
        if (g.size == 1) {
            keep += g
        } else {
            val match = g.filter { c -> c.scanlator?.let { sc -> fold(sc).let { f -> words.any { it in f } } } == true }
            keep += if (match.isNotEmpty()) match else g
        }
    }
    return chapters.filter { it in keep }
}
