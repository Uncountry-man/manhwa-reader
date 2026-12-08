package com.rungo.manhwa.data

import android.content.Context
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Cache inteligente dos dados (não das imagens):
 *  - detalhes + capítulos de cada mangá, em disco: a tela abre na hora com o que já se sabe
 *    e só atualiza por trás (stale-while-revalidate);
 *  - contagem de capítulos das capas, em disco, com validade;
 *  - lista de páginas dos capítulos, em memória (deixa o próximo capítulo pronto antes de chegar nele).
 * Tudo é descartável: se sumir, o app só busca de novo.
 */
object MetaCache {

    @Serializable
    data class Chapter(
        val url: String,
        val name: String,
        val date: Long = 0,
        val number: Float = -1f,
        val scanlator: String? = null,
    )

    @Serializable
    data class Entry(
        val title: String,
        val url: String,
        val thumb: String? = null,
        val author: String? = null,
        val artist: String? = null,
        val description: String? = null,
        val genre: String? = null,
        val status: Int = 0,
        val chapters: List<Chapter> = emptyList(),
        val savedAt: Long = 0,
        val hasDetails: Boolean = true,
    )

    @Serializable
    private data class Count(val n: Int, val at: Long)

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private lateinit var dir: File
    private lateinit var countsFile: File
    private val mem = ConcurrentHashMap<String, Entry>()
    private val counts = ConcurrentHashMap<String, Count>()
    @Volatile private var countsDirty = false

    /** Dados com menos que isso não são buscados de novo ao abrir a tela. */
    const val FRESH_MS = 10 * 60_000L
    /** Contagem de capítulos nas capas vale por esse tempo (depois mostra a antiga e atualiza). */
    const val COUNT_TTL_MS = 6 * 60 * 60_000L
    private const val MAX_BYTES = 30L * 1024 * 1024

    fun init(context: Context) {
        dir = File(context.cacheDir, "meta").apply { mkdirs() }
        countsFile = File(dir, "_counts.json")
        // em segundo plano: não atrasa a abertura do app (o mapa é concorrente)
        Thread({
            runCatching {
                if (countsFile.exists()) {
                    json.decodeFromString<Map<String, Count>>(countsFile.readText()).forEach { (k, v) -> counts.putIfAbsent(k, v) }
                }
            }
        }, "meta-init").start()
    }

    // ---------- detalhes + capítulos ----------

    fun get(key: String): Entry? {
        mem[key]?.let { return it }
        val f = file(key)
        if (!f.exists()) return null
        return runCatching { json.decodeFromString<Entry>(f.readText()) }.getOrNull()?.also {
            mem[key] = it
            f.setLastModified(System.currentTimeMillis()) // LRU: usado agora
        }
    }

    fun isFresh(key: String) = get(key)?.let { System.currentTimeMillis() - it.savedAt < FRESH_MS } == true

    fun put(key: String, manga: SManga?, chapters: List<SChapter>, fallbackTitle: String, fallbackUrl: String) {
        val old = get(key)
        val e = Entry(
            title = manga?.let { runCatching { it.title }.getOrNull() } ?: old?.title ?: fallbackTitle,
            url = fallbackUrl,
            thumb = manga?.thumbnail_url ?: old?.thumb,
            author = manga?.author ?: old?.author,
            artist = manga?.artist ?: old?.artist,
            description = manga?.description ?: old?.description,
            genre = manga?.genre ?: old?.genre,
            status = manga?.status ?: old?.status ?: 0,
            chapters = chapters.map {
                Chapter(it.url, it.name, it.date_upload, it.chapter_number, it.scanlator)
            },
            savedAt = System.currentTimeMillis(),
            hasDetails = manga != null || old?.hasDetails == true,
        )
        mem[key] = e
        setCount(key, chapters.size)
        runCatching { file(key).writeText(json.encodeToString(Entry.serializer(), e)) }
    }

    fun toManga(e: Entry): SManga = SManga.create().apply {
        url = e.url
        title = e.title
        thumbnail_url = e.thumb
        author = e.author
        artist = e.artist
        description = e.description
        genre = e.genre
        status = e.status
        initialized = true
    }

    fun toChapters(e: Entry): List<SChapter> = e.chapters.map { c ->
        SChapter.create().apply {
            url = c.url
            name = c.name
            date_upload = c.date
            chapter_number = c.number
            scanlator = c.scanlator
        }
    }

    // ---------- contagem de capítulos ----------

    fun count(key: String): Int? = counts[key]?.n

    fun countIsFresh(key: String) = counts[key]?.let { System.currentTimeMillis() - it.at < COUNT_TTL_MS } == true

    fun setCount(key: String, n: Int) {
        counts[key] = Count(n, System.currentTimeMillis())
        countsDirty = true
    }

    fun forgetCounts(keys: Collection<String>) {
        keys.forEach { k -> counts[k]?.let { counts[k] = it.copy(at = 0) } } // mantém o número, mas marca como velho
        countsDirty = true
    }

    // ---------- páginas (memória) ----------

    private class Pages(val list: List<Page>, val at: Long)
    private val pages = object : LinkedHashMap<String, Pages>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pages>?) = size > 12
    }

    /** Links de imagem costumam expirar: a lista vale por 20 min. */
    fun pages(chapterKey: String): List<Page>? = synchronized(pages) {
        pages[chapterKey]?.takeIf { System.currentTimeMillis() - it.at < 20 * 60_000L }?.list
    }

    fun putPages(chapterKey: String, list: List<Page>) {
        synchronized(pages) { pages[chapterKey] = Pages(list, System.currentTimeMillis()) }
    }

    fun dropPages(chapterKey: String) {
        synchronized(pages) { pages.remove(chapterKey) }
    }

    // ---------- manutenção ----------

    /** Grava o que ficou pendente e mantém o diretório abaixo do limite (apaga o menos usado). */
    fun flushAndTrim() {
        if (countsDirty) {
            countsDirty = false
            runCatching {
                // não deixa o mapa crescer para sempre: guarda as 5000 mais recentes
                val keep = counts.entries.sortedByDescending { it.value.at }.take(5000).associate { it.key to it.value }
                countsFile.writeText(json.encodeToString(keep))
            }
        }
        val files = dir.listFiles()?.filter { it != countsFile }?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= MAX_BYTES) break
            total -= f.length()
            f.delete()
        }
    }

    fun clear() {
        mem.clear()
        counts.clear()
        synchronized(pages) { pages.clear() }
        dir.listFiles()?.forEach { it.delete() }
    }

    fun clearMemory() {
        mem.clear()
        synchronized(pages) { pages.clear() }
    }

    fun sizeBytes(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

    private fun file(key: String) = File(dir, md5(key))

    private fun md5(s: String): String =
        MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
