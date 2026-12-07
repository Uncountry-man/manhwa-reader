package com.rungo.manhwa.data

import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * As extensões recusam duas atualizações simultâneas da mesma obra
 * ("update must not be called concurrently for same manga"). Várias telas pedem a mesma obra
 * ao mesmo tempo (destaque do Início + Detalhe, leitor + contagem de capítulos...), então toda
 * chamada passa por aqui: uma por obra de cada vez, e se mesmo assim a extensão reclamar, tenta de novo.
 */
object SourceCalls {
    private val locks = ConcurrentHashMap<String, Mutex>()

    suspend fun mangaUpdate(
        source: CatalogueSource,
        manga: SManga,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
        chapters: List<SChapter> = emptyList(),
    ): SMangaUpdate {
        val lock = locks.getOrPut("${source.id}|${manga.url}") { Mutex() }
        var attempt = 0
        while (true) {
            try {
                return lock.withLock { source.getMangaUpdate(manga, chapters, fetchDetails, fetchChapters) }
            } catch (e: IllegalStateException) {
                // outra chamada (de fora deste app, ex.: a própria extensão) ainda rodando: espera e repete
                if (attempt++ >= 3 || e.message?.contains("concurrently", true) != true) throw e
                delay(300L * attempt)
            }
        }
    }
}
