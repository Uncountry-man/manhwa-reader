package com.rungo.manhwa.data

import androidx.compose.runtime.mutableStateMapOf
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A listagem das fontes não traz o número de capítulos, então ele é buscado sob demanda
 * (só para as capas que aparecem na tela), com no máx. 3 pedidos ao mesmo tempo.
 * Fica guardado em disco ([MetaCache]): a badge aparece na hora com o último valor conhecido
 * e só é atualizada por trás quando ficou velha. A lista de capítulos buscada aqui também vai
 * para o cache, então abrir o mangá depois já mostra os capítulos sem esperar.
 */
object ChapterCounts {
    private val counts = mutableStateMapOf<String, Int>()
    private val checked = HashSet<String>() // já conferidos nesta sessão (ou falharam)
    /** Mangás cuja contagem está sendo buscada sem valor para mostrar: a badge mostra um indicador. */
    private val loading = mutableStateMapOf<String, Boolean>()

    fun isLoading(manga: MangaRef): Boolean = loading[manga.key] == true
    private val gate = Semaphore(3)

    fun get(manga: MangaRef): Int? = counts[manga.key] ?: MetaCache.count(manga.key)

    /** Marca como velhas (ex.: puxar para atualizar a Biblioteca): o número continua na tela até chegar o novo. */
    fun invalidate(keys: Collection<String>) {
        synchronized(checked) { checked.removeAll(keys.toSet()) }
        MetaCache.forgetCounts(keys)
    }

    suspend fun load(manga: MangaRef, source: CatalogueSource?) {
        val key = manga.key
        if (source == null) return
        MetaCache.count(key)?.let { if (counts[key] != it) counts[key] = it }
        if (synchronized(checked) { key in checked }) return
        if (MetaCache.countIsFresh(key)) {
            synchronized(checked) { checked += key }
            return
        }
        val showSpinner = get(manga) == null
        if (showSpinner) loading[key] = true
        try { gate.withPermit {
            if (synchronized(checked) { !checked.add(key) }) return
            val list = withTimeoutOrNull(20_000) {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val sm = SManga.create().apply {
                            url = manga.url
                            title = manga.title
                            thumbnail_url = manga.thumbnailUrl
                        }
                        filterChaptersByLang(
                            com.rungo.manhwa.data.SourceCalls.mangaUpdate(source, sm, false, true).chapters,
                            com.rungo.manhwa.App.instance.settings.langs.value,
                        )
                    }
                }.getOrNull()
            }
            if (list != null) {
                counts[key] = list.size
                withContext(Dispatchers.IO) { MetaCache.put(key, null, list, manga.title, manga.url) }
            }
        } } finally {
            loading.remove(key)
        }
    }
}
