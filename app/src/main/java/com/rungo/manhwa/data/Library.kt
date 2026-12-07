package com.rungo.manhwa.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Serializable
data class MangaRef(
    val sourceId: Long,
    val url: String,
    val title: String,
    val thumbnailUrl: String? = null,
) {
    val key: String get() = "$sourceId|$url"
}

@Serializable
data class ReadState(
    val read: Set<String> = emptySet(),
    val lastChapterUrl: String? = null,
    val lastChapterName: String? = null,
    val lastPage: Int = 0,
    /** Quanto da página [lastPage] já tinha passado do topo da tela (0..1): volta no ponto exato. */
    val lastOffset: Float = 0f,
)

/** Biblioteca simples guardada em SharedPreferences (JSON). */
class Library(context: Context, private val json: Json) {

    private val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)

    private val favSerializer = ListSerializer(MangaRef.serializer())
    private val readSerializer = MapSerializer(String.serializer(), ReadState.serializer())

    private val _favorites = MutableStateFlow(load(KEY_FAV, favSerializer) ?: emptyList())
    val favorites: StateFlow<List<MangaRef>> = _favorites.asStateFlow()

    private val _read = MutableStateFlow(load(KEY_READ, readSerializer) ?: emptyMap())
    val read: StateFlow<Map<String, ReadState>> = _read.asStateFlow()

    private val _history = MutableStateFlow(load(KEY_HISTORY, favSerializer) ?: emptyList())
    val history: StateFlow<List<MangaRef>> = _history.asStateFlow()

    fun isFavorite(manga: MangaRef) = _favorites.value.any { it.key == manga.key }

    fun toggleFavorite(manga: MangaRef) {
        _favorites.update { list ->
            if (list.any { it.key == manga.key }) list.filterNot { it.key == manga.key } else listOf(manga) + list
        }
        save(KEY_FAV, favSerializer, _favorites.value)
    }

    fun updateFavoriteInfo(manga: MangaRef) {
        if (!isFavorite(manga)) return
        _favorites.update { list -> list.map { if (it.key == manga.key) manga else it } }
        save(KEY_FAV, favSerializer, _favorites.value)
    }

    fun readState(manga: MangaRef): ReadState = _read.value[manga.key] ?: ReadState()

    fun setProgress(manga: MangaRef, chapterUrl: String, chapterName: String, page: Int, offset: Float = 0f) {
        _read.update { map ->
            val cur = map[manga.key] ?: ReadState()
            map + (manga.key to cur.copy(lastChapterUrl = chapterUrl, lastChapterName = chapterName, lastPage = page, lastOffset = offset))
        }
        save(KEY_READ, readSerializer, _read.value)
        _history.update { list -> (listOf(manga) + list.filterNot { it.key == manga.key }).take(60) }
        save(KEY_HISTORY, favSerializer, _history.value)
    }

    fun markRead(manga: MangaRef, chapterUrl: String, read: Boolean = true) {
        _read.update { map ->
            val cur = map[manga.key] ?: ReadState()
            map + (manga.key to cur.copy(read = if (read) cur.read + chapterUrl else cur.read - chapterUrl))
        }
        save(KEY_READ, readSerializer, _read.value)
    }

    /**
     * Migração (estilo Mihon): passa a obra de uma fonte para outra.
     * [read]/[last] já vêm convertidos para os capítulos da nova fonte.
     * [removeOld] = migrar (tira a antiga da Biblioteca e do histórico); senão = copiar (mantém as duas).
     */
    fun migrate(old: MangaRef, new: MangaRef, read: Set<String>, last: Pair<String, String>?, removeOld: Boolean) {
        val wasFav = isFavorite(old)
        _favorites.update { list ->
            var l = list.filterNot { it.key == new.key }
            if (wasFav) {
                val i = l.indexOfFirst { it.key == old.key }
                l = if (removeOld && i >= 0) l.toMutableList().also { it[i] = new } else listOf(new) + l
            }
            l
        }
        save(KEY_FAV, favSerializer, _favorites.value)
        _read.update { map ->
            val cur = map[new.key] ?: ReadState()
            var m = map + (new.key to cur.copy(
                read = cur.read + read,
                lastChapterUrl = last?.first ?: cur.lastChapterUrl,
                lastChapterName = last?.second ?: cur.lastChapterName,
                lastPage = if (last != null) 0 else cur.lastPage,
                lastOffset = if (last != null) 0f else cur.lastOffset,
            ))
            if (removeOld) m = m - old.key
            m
        }
        save(KEY_READ, readSerializer, _read.value)
        _history.update { list ->
            val inHist = list.any { it.key == old.key }
            when {
                !inHist -> list
                removeOld -> list.map { if (it.key == old.key) new else it }.distinctBy { it.key }
                else -> (listOf(new) + list.filterNot { it.key == new.key }).take(60)
            }
        }
        save(KEY_HISTORY, favSerializer, _history.value)
    }

    fun clearHistory() {
        _history.value = emptyList()
        save(KEY_HISTORY, favSerializer, emptyList())
    }

    private fun <T> load(key: String, s: kotlinx.serialization.KSerializer<T>): T? =
        prefs.getString(key, null)?.let { runCatching { json.decodeFromString(s, it) }.getOrNull() }

    private fun <T> save(key: String, s: kotlinx.serialization.KSerializer<T>, value: T) {
        prefs.edit().putString(key, json.encodeToString(s, value)).apply()
    }

    private companion object {
        const val KEY_FAV = "favorites"
        const val KEY_READ = "read"
        const val KEY_HISTORY = "history"
    }
}
