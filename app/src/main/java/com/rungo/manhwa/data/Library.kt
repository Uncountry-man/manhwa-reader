package com.rungo.manhwa.data

import kotlinx.coroutines.launch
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

/** Categoria da Biblioteca ("Lendo", "Quero ler"...). [id] é estável; a ordem é a da lista. */
@Serializable
data class Category(val id: Long, val name: String)

/** Biblioteca simples guardada em SharedPreferences (JSON). */
class Library(context: Context, private val json: Json) {

    private val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)

    // Gravação em segundo plano e agrupada: converter o histórico inteiro para JSON a cada capítulo
    // marcado como lido travava a rolagem do leitor. Os valores são imutáveis, então é seguro.
    // Estes três precisam vir antes dos StateFlows: a primeira abertura chama save() durante a inicialização.
    private val pending = java.util.concurrent.ConcurrentHashMap<String, () -> String>()
    private val saveScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
    @Volatile private var saveJob: kotlinx.coroutines.Job? = null

    private val favSerializer = ListSerializer(MangaRef.serializer())
    private val readSerializer = MapSerializer(String.serializer(), ReadState.serializer())

    private val _favorites = MutableStateFlow(load(KEY_FAV, favSerializer) ?: emptyList())
    val favorites: StateFlow<List<MangaRef>> = _favorites.asStateFlow()

    private val _read = MutableStateFlow(load(KEY_READ, readSerializer) ?: emptyMap())
    val read: StateFlow<Map<String, ReadState>> = _read.asStateFlow()

    private val _history = MutableStateFlow(load(KEY_HISTORY, favSerializer) ?: emptyList())
    val history: StateFlow<List<MangaRef>> = _history.asStateFlow()

    private val catSerializer = ListSerializer(Category.serializer())
    private val mangaCatSerializer = MapSerializer(String.serializer(), kotlinx.serialization.builtins.SetSerializer(Long.serializer()))

    /** Categorias criadas pelo usuário (na primeira vez, já vem com as quatro mais comuns). */
    private val _categories = MutableStateFlow(load(KEY_CATS, catSerializer) ?: DEFAULT_CATEGORIES.also { save(KEY_CATS, catSerializer, it) })
    val categories: StateFlow<List<Category>> = _categories.asStateFlow()

    /** Obra (key) → categorias em que está. Obra sem entrada = "Sem categoria". */
    private val _mangaCats = MutableStateFlow(load(KEY_MANGA_CATS, mangaCatSerializer) ?: emptyMap())
    val mangaCategories: StateFlow<Map<String, Set<Long>>> = _mangaCats.asStateFlow()

    fun addCategory(name: String): Category? {
        val n = name.trim().take(40)
        if (n.isEmpty() || _categories.value.any { it.name.equals(n, true) }) return null
        val c = Category((_categories.value.maxOfOrNull { it.id } ?: 0) + 1, n)
        _categories.update { it + c }
        save(KEY_CATS, catSerializer, _categories.value)
        return c
    }

    fun renameCategory(id: Long, name: String): Boolean {
        val n = name.trim().take(40)
        if (n.isEmpty() || _categories.value.any { it.id != id && it.name.equals(n, true) }) return false
        _categories.update { list -> list.map { if (it.id == id) it.copy(name = n) else it } }
        save(KEY_CATS, catSerializer, _categories.value)
        return true
    }

    fun deleteCategory(id: Long) {
        _categories.update { list -> list.filterNot { it.id == id } }
        _mangaCats.update { map -> map.mapValues { it.value - id }.filterValues { it.isNotEmpty() } }
        save(KEY_CATS, catSerializer, _categories.value)
        save(KEY_MANGA_CATS, mangaCatSerializer, _mangaCats.value)
    }

    /** Move a categoria uma posição para cima (-1) ou para baixo (+1). */
    fun moveCategory(id: Long, delta: Int) {
        val list = _categories.value.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        list.add(j, list.removeAt(i))
        _categories.value = list
        save(KEY_CATS, catSerializer, list)
    }

    fun categoriesOf(manga: MangaRef): Set<Long> = _mangaCats.value[manga.key].orEmpty()

    /** Define as categorias de várias obras de uma vez (substitui as anteriores). */
    fun setCategories(mangas: Collection<MangaRef>, ids: Set<Long>) =
        setCategories(mangas.associateWith { ids })

    /** Define as categorias de cada obra (cada uma pode ficar com um conjunto diferente). */
    fun setCategories(byManga: Map<MangaRef, Set<Long>>) {
        val existing = _categories.value.map { it.id }.toSet()
        _mangaCats.update { map ->
            val m = map.toMutableMap()
            byManga.forEach { (manga, ids) ->
                val valid = ids intersect existing
                if (valid.isEmpty()) m.remove(manga.key) else m[manga.key] = valid
            }
            m
        }
        save(KEY_MANGA_CATS, mangaCatSerializer, _mangaCats.value)
    }

    /** Remove várias obras da Biblioteca. */
    fun removeFavorites(mangas: Collection<MangaRef>) {
        val keys = mangas.map { it.key }.toSet()
        _favorites.update { list -> list.filterNot { it.key in keys } }
        _mangaCats.update { map -> map - keys }
        save(KEY_FAV, favSerializer, _favorites.value)
        save(KEY_MANGA_CATS, mangaCatSerializer, _mangaCats.value)
    }

    fun isFavorite(manga: MangaRef) = _favorites.value.any { it.key == manga.key }

    fun toggleFavorite(manga: MangaRef) {
        if (isFavorite(manga)) removeFavorites(listOf(manga)) else {
            _favorites.update { list -> listOf(manga) + list }
            save(KEY_FAV, favSerializer, _favorites.value)
        }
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

    fun markRead(manga: MangaRef, chapterUrl: String, read: Boolean = true) = markRead(manga, listOf(chapterUrl), read)

    /** Marca/desmarca vários capítulos como lidos de uma vez (uma gravação só). */
    fun markRead(manga: MangaRef, chapterUrls: Collection<String>, read: Boolean) {
        if (chapterUrls.isEmpty()) return
        _read.update { map ->
            val cur = map[manga.key] ?: ReadState()
            val now = if (read) cur.read + chapterUrls else cur.read - chapterUrls.toSet()
            if (now == cur.read) map else map + (manga.key to cur.copy(read = now))
        }
        save(KEY_READ, readSerializer, _read.value)
    }

    // ---------- backup ----------

    @Serializable
    data class Snapshot(
        val favorites: List<MangaRef> = emptyList(),
        val read: Map<String, ReadState> = emptyMap(),
        val history: List<MangaRef> = emptyList(),
        val categories: List<Category> = emptyList(),
        val mangaCategories: Map<String, Set<Long>> = emptyMap(),
    )

    fun snapshot() = Snapshot(_favorites.value, _read.value, _history.value, _categories.value, _mangaCats.value)

    /**
     * Junta um backup com o que já existe (nada é apagado): favoritos novos entram, capítulos lidos
     * somam, e categorias com o mesmo nome são a mesma. Devolve quantas obras novas entraram.
     */
    fun merge(b: Snapshot): Int {
        // categorias: casa por nome; as que não existem são criadas
        val idMap = HashMap<Long, Long>()
        b.categories.forEach { c ->
            val existing = _categories.value.firstOrNull { it.name.equals(c.name, true) } ?: addCategory(c.name)
            if (existing != null) idMap[c.id] = existing.id
        }
        val before = _favorites.value.map { it.key }.toSet()
        val added = b.favorites.filter { it.key !in before }
        _favorites.update { it + added }
        _read.update { map ->
            val m = map.toMutableMap()
            b.read.forEach { (k, r) ->
                val cur = m[k]
                m[k] = if (cur == null) r else cur.copy(
                    read = cur.read + r.read,
                    lastChapterUrl = cur.lastChapterUrl ?: r.lastChapterUrl,
                    lastChapterName = cur.lastChapterName ?: r.lastChapterName,
                )
            }
            m
        }
        _history.update { list -> (list + b.history.filter { h -> list.none { it.key == h.key } }).take(60) }
        _mangaCats.update { map ->
            val m = map.toMutableMap()
            b.mangaCategories.forEach { (k, ids) ->
                val mapped = ids.mapNotNull { idMap[it] }.toSet()
                if (mapped.isNotEmpty()) m[k] = m[k].orEmpty() + mapped
            }
            m
        }
        save(KEY_FAV, favSerializer, _favorites.value)
        save(KEY_READ, readSerializer, _read.value)
        save(KEY_HISTORY, favSerializer, _history.value)
        save(KEY_MANGA_CATS, mangaCatSerializer, _mangaCats.value)
        return added.size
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
        _mangaCats.update { map ->
            val cats = map[old.key] ?: return@update map
            (if (removeOld) map - old.key else map) + (new.key to cats)
        }
        save(KEY_MANGA_CATS, mangaCatSerializer, _mangaCats.value)
    }

    /** Tira obras do histórico (e do "Continuar lendo"); os capítulos lidos continuam. */
    fun removeFromHistory(keys: Collection<String>) {
        val set = keys.toSet()
        _history.update { list -> list.filterNot { it.key in set } }
        save(KEY_HISTORY, favSerializer, _history.value)
    }

    fun clearHistory() {
        _history.value = emptyList()
        save(KEY_HISTORY, favSerializer, emptyList())
    }

    private fun <T> load(key: String, s: kotlinx.serialization.KSerializer<T>): T? =
        prefs.getString(key, null)?.let { runCatching { json.decodeFromString(s, it) }.getOrNull() }

    private fun <T> save(key: String, s: kotlinx.serialization.KSerializer<T>, value: T) {
        pending[key] = { json.encodeToString(s, value) }
        if (saveJob?.isActive != true) {
            saveJob = saveScope.launch {
                kotlinx.coroutines.delay(400)
                flush()
            }
        }
    }

    /** Grava já o que estiver pendente (o app foi para o fundo). */
    fun flush() {
        if (pending.isEmpty()) return
        val e = prefs.edit()
        for (k in pending.keys.toList()) {
            val f = pending.remove(k) ?: continue
            e.putString(k, f())
        }
        e.apply()
    }

    private companion object {
        const val KEY_FAV = "favorites"
        const val KEY_READ = "read"
        const val KEY_HISTORY = "history"
        const val KEY_CATS = "categories"
        const val KEY_MANGA_CATS = "mangaCategories"
        val DEFAULT_CATEGORIES = listOf(
            Category(1, "Lendo"),
            Category(2, "Quero ler"),
            Category(3, "Concluídos"),
            Category(4, "Abandonados"),
        )
    }
}
