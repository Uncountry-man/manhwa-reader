package com.rungo.manhwa.ui

import android.util.Log
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.rungo.manhwa.App
import com.rungo.manhwa.data.ChapterCounts
import com.rungo.manhwa.data.MangaRef
import com.rungo.manhwa.data.ManhwaFilter
import com.rungo.manhwa.data.ReadState
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.text.Normalizer
import com.rungo.manhwa.data.SeenHistory
import kotlin.random.Random

/** Gênero do feed. [aliases] (sem acento, minúsculo) casam com os nomes dos filtros das fontes (pt/en/es). */
data class Genre(
    val id: String,
    val pt: String,
    val en: String,
    val aliases: Set<String>,
    /** false: só serve para esconder (Ajustes → Gêneros); não vira categoria com capa na busca. */
    val category: Boolean = true,
) {
    fun label(pt: Boolean) = if (pt) this.pt else en
}

val GENRES = listOf(
    Genre("popular", "Populares", "Popular", emptySet()),
    Genre("action", "Ação", "Action", setOf("action", "acao", "accion", "aksi")),
    Genre("romance", "Romance", "Romance", setOf("romance", "romantico", "romantica")),
    Genre("fantasy", "Fantasia", "Fantasy", setOf("fantasy", "fantasia")),
    Genre("comedy", "Comédia", "Comedy", setOf("comedy", "comedia")),
    Genre("drama", "Drama", "Drama", setOf("drama")),
    Genre("isekai", "Isekai", "Isekai", setOf("isekai")),
    Genre("martial", "Artes marciais", "Martial arts", setOf("martial arts", "artes marciais", "artes marciales", "murim")),
    Genre("adventure", "Aventura", "Adventure", setOf("adventure", "aventura")),
    Genre("horror", "Terror", "Horror", setOf("horror", "terror")),
    Genre("slice", "Slice of Life", "Slice of Life", setOf("slice of life", "cotidiano", "vida cotidiana", "recuentos de la vida")),
    Genre("school", "Escolar", "School life", setOf("school life", "vida escolar", "escolar", "school")),
    Genre("supernatural", "Sobrenatural", "Supernatural", setOf("supernatural", "sobrenatural")),
    Genre("mystery", "Mistério", "Mystery", setOf("mystery", "misterio")),
    Genre("scifi", "Ficção científica", "Sci-fi", setOf("sci-fi", "sci fi", "scifi", "science fiction", "ficcao cientifica", "ciencia ficcion")),
    // os de baixo só servem para esconder (Ajustes → Gêneros); não têm capa de categoria
    Genre("bl", "Yaoi / BL", "Yaoi / BL", setOf("yaoi", "bl", "boys love", "boys' love", "boy's love", "boyslove", "shounen ai", "shonen ai", "shounen-ai", "shonen-ai"), category = false),
    Genre("gl", "Yuri / GL", "Yuri / GL", setOf("yuri", "gl", "girls love", "girls' love", "girl's love", "girlslove", "shoujo ai", "shojo ai", "shoujo-ai", "shojo-ai"), category = false),
    Genre("harem", "Harém", "Harem", setOf("harem"), category = false),
    Genre("reverse_harem", "Harém reverso", "Reverse harem", setOf("reverse harem", "harem reverso", "harem inverso"), category = false),
    Genre("ecchi", "Ecchi", "Ecchi", setOf("ecchi", "etchi"), category = false),
    Genre("gender_bender", "Troca de gênero", "Gender bender", setOf("gender bender", "genderswap", "gender swap", "troca de genero", "cambio de genero"), category = false),
    Genre("crossdressing", "Crossdressing", "Crossdressing", setOf("crossdressing", "crossdresser", "cross-dressing"), category = false),
    Genre("shounen", "Shounen", "Shounen", setOf("shounen", "shonen"), category = false),
    Genre("shoujo", "Shoujo", "Shoujo", setOf("shoujo", "shojo"), category = false),
    Genre("seinen", "Seinen", "Seinen", setOf("seinen"), category = false),
    Genre("josei", "Josei", "Josei", setOf("josei"), category = false),
    Genre("psychological", "Psicológico", "Psychological", setOf("psychological", "psicologico"), category = false),
    Genre("tragedy", "Tragédia", "Tragedy", setOf("tragedy", "tragedia"), category = false),
    Genre("thriller", "Suspense", "Thriller", setOf("thriller", "suspense", "suspenso"), category = false),
    Genre("gore", "Gore", "Gore", setOf("gore"), category = false),
    Genre("crime", "Crime / Policial", "Crime", setOf("crime", "police", "policial", "policiaco", "detective", "detetive"), category = false),
    Genre("mafia", "Máfia / Gangues", "Gangsters", setOf("mafia", "gangster", "gangsters", "yakuza"), category = false),
    Genre("delinquents", "Delinquentes", "Delinquents", setOf("delinquents", "delinquentes", "delincuentes"), category = false),
    Genre("revenge", "Vingança", "Revenge", setOf("revenge", "vinganca", "venganza"), category = false),
    Genre("villainess", "Vilã", "Villainess", setOf("villainess", "vila", "villana"), category = false),
    Genre("reincarnation", "Reencarnação", "Reincarnation", setOf("reincarnation", "reencarnacao", "reencarnacion", "transmigration", "transmigracao", "transmigracion"), category = false),
    Genre("regression", "Regressão / Viagem no tempo", "Regression / Time travel", setOf("regression", "regressao", "regresion", "time travel", "viagem no tempo", "viaje en el tiempo", "regressor"), category = false),
    Genre("system", "Sistema / Jogo", "System / Game", setOf("system", "sistema", "game", "games", "jogo", "jogos", "juegos", "video games", "videogames", "gamer", "virtual reality", "realidade virtual", "rpg"), category = false),
    Genre("dungeon", "Dungeons / Torre", "Dungeons / Tower", setOf("dungeon", "dungeons", "masmorra", "masmorras", "tower", "torre"), category = false),
    Genre("cultivation", "Cultivo / Wuxia", "Cultivation / Wuxia", setOf("cultivation", "cultivo", "wuxia", "xianxia", "xuanhuan"), category = false),
    Genre("magic", "Magia", "Magic", setOf("magic", "magia", "mago", "magos", "witch", "bruxa"), category = false),
    Genre("monsters", "Monstros", "Monsters", setOf("monsters", "monstros", "monstruos", "monster"), category = false),
    Genre("demons", "Demônios", "Demons", setOf("demons", "demonios", "demon"), category = false),
    Genre("vampires", "Vampiros", "Vampires", setOf("vampire", "vampires", "vampiro", "vampiros"), category = false),
    Genre("zombies", "Zumbis", "Zombies", setOf("zombie", "zombies", "zumbi", "zumbis"), category = false),
    Genre("apocalypse", "Pós-apocalíptico", "Post-apocalyptic", setOf("post-apocalyptic", "post apocalyptic", "apocalypse", "apocalipse", "apocalipsis", "pos-apocaliptico", "pos apocaliptico", "postapocaliptico"), category = false),
    Genre("survival", "Sobrevivência", "Survival", setOf("survival", "sobrevivencia"), category = false),
    Genre("superhero", "Super-heróis", "Superhero", setOf("superhero", "superheroes", "super hero", "super-herois", "super herois", "superheroes", "superpoderes", "super power", "superpower"), category = false),
    Genre("military", "Militar / Guerra", "Military / War", setOf("military", "militar", "war", "guerra"), category = false),
    Genre("mecha", "Mecha", "Mecha", setOf("mecha", "robots", "robos"), category = false),
    Genre("aliens", "Alienígenas", "Aliens", setOf("aliens", "alien", "alienigenas", "extraterrestres"), category = false),
    Genre("historical", "Histórico", "Historical", setOf("historical", "historico", "historia", "history"), category = false),
    Genre("royalty", "Realeza / Nobreza", "Royalty / Nobility", setOf("royalty", "realeza", "nobility", "nobreza", "nobleza", "royal family"), category = false),
    Genre("sports", "Esportes", "Sports", setOf("sports", "sport", "esportes", "esporte", "deportes", "deporte"), category = false),
    Genre("music", "Música", "Music", setOf("music", "musica"), category = false),
    Genre("cooking", "Culinária", "Cooking", setOf("cooking", "culinaria", "cocina", "gourmet", "comida", "food"), category = false),
    Genre("medical", "Medicina", "Medical", setOf("medical", "medico", "medicina", "medicine"), category = false),
    Genre("office", "Escritório", "Office", setOf("office", "office workers", "escritorio", "workplace", "trabalho"), category = false),
    Genre("family", "Família", "Family", setOf("family", "familia"), category = false),
    Genre("animals", "Animais", "Animals", setOf("animals", "animais", "animales", "pets"), category = false),
    Genre("philosophical", "Filosófico", "Philosophical", setOf("philosophical", "filosofico"), category = false),
    Genre("tragic_romance", "Melodrama", "Melodrama", setOf("melodrama"), category = false),
    // só aparece na busca com o conteúdo +18 ligado
    Genre("adult", "Adultos", "Adult", setOf("adult", "adulto", "adultos", "+18", "18+", "smut", "hentai", "mature", "maduro", "erotico", "erotica", "conteudo adulto")),
)

private fun norm(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase().trim()

private fun titleKey(s: String) = SeenHistory.key(s)

/**
 * Marca o gênero na lista de filtros da fonte. Procura (nesta ordem) item de grupo
 * (CheckBox/TriState, o caso mais comum: "Gêneros"), opção de Select, ou CheckBox/TriState solto.
 * Devolve false se a fonte não tem esse gênero.
 */
private fun applyGenre(filters: FilterList, aliases: Set<String>): Boolean {
    fun hit(name: String) = norm(name) in aliases
    for (f in filters) {
        if (f is Filter.Group<*>) {
            for (item in f.state) {
                when (item) {
                    is Filter.CheckBox -> if (hit(item.name)) { item.state = true; return true }
                    is Filter.TriState -> if (hit(item.name)) { item.state = Filter.TriState.STATE_INCLUDE; return true }
                }
            }
        }
    }
    for (f in filters) {
        if (f is Filter.Select<*>) {
            val idx = f.values.indexOfFirst { hit(it.toString()) }
            if (idx >= 0) { f.state = idx; return true }
        }
    }
    for (f in filters) {
        when (f) {
            is Filter.CheckBox -> if (hit(f.name)) { f.state = true; return true }
            is Filter.TriState -> if (hit(f.name)) { f.state = Filter.TriState.STATE_INCLUDE; return true }
            else -> {}
        }
    }
    return false
}

/**
 * Gêneros que o usuário escondeu ([com.rungo.manhwa.data.Settings.hiddenGenres]).
 * Nas buscas por filtro, pede à fonte para excluir o gênero (quando ela permite); e tira da lista
 * as obras cujo gênero já é conhecido (vem na lista da fonte ou ficou no [com.rungo.manhwa.data.MetaCache]).
 */
object GenreFilter {
    /** Gêneros que dá para esconder. Adultos fica de fora: tem a chave própria do +18. */
    val choices: List<Genre> get() = GENRES.filter { it.aliases.isNotEmpty() && it.id != "adult" }

    private fun hiddenAliases(): Set<String> {
        val h = App.instance.settings.hiddenGenres.value
        if (h.isEmpty()) return emptySet()
        return GENRES.filter { it.id in h }.flatMapTo(HashSet()) { it.aliases }
    }

    /** [genres] no formato das fontes: "Ação, Romance; Fantasia". */
    fun hides(genres: String?, aliases: Set<String> = hiddenAliases()): Boolean {
        if (genres.isNullOrBlank() || aliases.isEmpty()) return false
        return genres.split(',', ';', '/', '|').any { norm(it) in aliases }
    }

    /** Converte a página da fonte para [MangaRef] já sem as obras de gêneros escondidos. Chamar fora da thread principal. */
    fun refs(mangas: List<SManga>, sourceId: Long): List<MangaRef> {
        val aliases = hiddenAliases()
        if (aliases.isEmpty()) return mangas.map { it.toRef(sourceId) }
        return mangas.mapNotNull { sm ->
            val ref = sm.toRef(sourceId)
            val g = runCatching { sm.genre }.getOrNull() ?: com.rungo.manhwa.data.MetaCache.get(ref.key)?.genre
            if (hides(g, aliases)) null else ref
        }
    }

    /** Marca os gêneros escondidos como "excluir" nos filtros da fonte (só existe em filtros de 3 estados). */
    fun exclude(filters: FilterList) {
        val aliases = hiddenAliases()
        if (aliases.isEmpty()) return
        fun mark(t: Filter.TriState) { if (norm(t.name) in aliases && t.state == Filter.TriState.STATE_IGNORE) t.state = Filter.TriState.STATE_EXCLUDE }
        for (f in filters) {
            when (f) {
                is Filter.Group<*> -> f.state.forEach { if (it is Filter.TriState) mark(it) }
                is Filter.TriState -> mark(f)
                else -> {}
            }
        }
    }
}

private val feedScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

/**
 * Feed de um gênero: consulta poucas fontes ([MAX_SOURCES]) com concorrência limitada,
 * intercala os resultados (1 de cada fonte por vez), tira repetidos pelo título e entrega
 * ~[PAGE] por vez. Fonte que falha/estoura o tempo sai e é trocada pela próxima candidata.
 */
class FeedState(val genre: Genre) {
    val items = mutableStateListOf<MangaRef>()
    var loading by mutableStateOf(false)
        private set
    var exhausted by mutableStateOf(false)
        private set
    val grid = LazyGridState()
    /** true depois do primeiro gesto de rolagem; até lá a grade fica presa no topo. */
    var userScrolled = false

    private class Feeder(val source: CatalogueSource) {
        var page = 0
        var hasNext = true
        val buffer = ArrayDeque<MangaRef>()
    }

    private val feeders = mutableListOf<Feeder>()
    private val tried = HashSet<Long>()
    private val seen = HashSet<String>()
    /** Obras vistas há pouco (ou já na Biblioteca): só entram se as fontes não tiverem nada novo. */
    private val stale = ArrayList<MangaRef>()
    private val limit = Semaphore(3)
    private var job: Job? = null

    fun reset() {
        job?.cancel()
        items.clear()
        userScrolled = false
        feeders.clear()
        tried.clear()
        seen.clear()
        stale.clear()
        exhausted = false
        loading = false
        loadMore()
    }

    fun loadMore() {
        if (loading || exhausted) return
        loading = true
        job = feedScope.launch {
            try {
                var added = 0
                var rounds = 0
                while (added < PAGE && rounds < 6) {
                    rounds++
                    withContext(Dispatchers.IO) { topUp() }
                    if (feeders.isEmpty()) break
                    val need = feeders.filter { it.buffer.size < 4 && it.hasNext && it.page < MAX_PAGES }
                    coroutineScope {
                        need.map { f -> async(Dispatchers.IO) { limit.withPermit { fetch(f) } } }.awaitAll()
                    }
                    feeders.removeAll { it.buffer.isEmpty() && (!it.hasNext || it.page >= MAX_PAGES) }
                    // intercala: uma obra de cada fonte por vez
                    while (added < PAGE) {
                        var progressed = false
                        for (f in feeders) {
                            val m = f.buffer.removeFirstOrNull() ?: continue
                            progressed = true
                            val k = titleKey(m.title)
                            if (k in seen) continue
                            if (SeenHistory.isStale(SeenHistory.Area.HOME, m.title)) {
                                stale += m // fica para o fim: busca a próxima página atrás de obra nova
                                continue
                            }
                            seen += k
                            items += m
                            added++
                            if (added >= PAGE) break
                        }
                        if (!progressed) break
                    }
                }
                // as fontes acabaram: completa com as já vistas, das mais antigas para as mais recentes
                if (added < PAGE && feeders.none { it.buffer.isNotEmpty() || (it.hasNext && it.page < MAX_PAGES) }) {
                    stale.sortBy { SeenHistory.lastSeen(SeenHistory.Area.HOME, it.title) }
                    val it = stale.iterator()
                    while (added < PAGE && it.hasNext()) {
                        val m = it.next()
                        it.remove()
                        if (seen.add(titleKey(m.title))) { items += m; added++ }
                    }
                }
                if (added == 0 && feeders.isEmpty() && stale.isEmpty()) exhausted = true
            } finally {
                loading = false
            }
        }
    }

    /** Completa até [MAX_SOURCES] fontes ativas, escolhendo entre as instaladas dos idiomas do usuário. */
    private fun topUp() {
        if (feeders.size >= MAX_SOURCES) return
        val mgr = App.instance.extensions
        val manhwaPkgs = mgr.available.value.filter { ManhwaFilter.isManhwa(it) }.map { it.packageName }.toSet()
        // muda a cada abertura do app, para não cair sempre nas mesmas fontes
        val rnd = Random(genre.id.hashCode().toLong() xor SeenHistory.sessionSeed)
        val candidates = mgr.visibleSources()
            .filter { it.id !in tried }
            .shuffled(rnd)
            .sortedBy(mgr.feedRank(manhwaPkgs)) // +18 ligado: scans +18 primeiro; depois as de manhwa
        var checked = 0
        for (src in candidates) {
            if (feeders.size >= MAX_SOURCES || checked >= 40) break
            checked++
            tried += src.id
            val ok = genre.aliases.isEmpty() ||
                runCatching { applyGenre(src.getFilterList(), genre.aliases) }.getOrDefault(false)
            if (ok) feeders += Feeder(src)
        }
    }

    private suspend fun fetch(f: Feeder) {
        val src = f.source
        try {
            val p = f.page + 1
            val res = withTimeout(20_000) {
                if (genre.aliases.isEmpty()) {
                    src.getPopularManga(p)
                } else {
                    val filters = src.getFilterList()
                    applyGenre(filters, genre.aliases)
                    GenreFilter.exclude(filters)
                    src.getSearchManga(p, "", filters)
                }
            }
            f.buffer += GenreFilter.refs(res.mangas, src.id)
            f.page = p
            f.hasNext = res.hasNextPage && res.mangas.isNotEmpty()
        } catch (e: Throwable) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            Log.w("Feed", "${genre.id}: ${src.name} falhou: ${e.message}")
            f.hasNext = false
        }
    }

    companion object {
        const val PAGE = 15
        const val MAX_SOURCES = 4
        /** Até quantas páginas de cada fonte buscar atrás de obras ainda não vistas. */
        const val MAX_PAGES = 6
        private val cache = HashMap<String, FeedState>()

        /** Cache em memória por gênero: voltar para a Home não refaz as consultas. */
        fun of(
            genre: Genre,
            nsfw: Boolean = App.instance.settings.allowNsfw.value,
            hidden: Set<String> = App.instance.settings.hiddenGenres.value,
        ): FeedState = cache.getOrPut("${genre.id}|$nsfw|${hidden.sorted()}") { FeedState(genre) }
    }
}


/** Aba "Início": continuar lendo, busca e obras por gênero, sem precisar buscar. */
@Composable
fun FeedTab(onOpenSources: () -> Unit) {
    val nav = LocalNav.current
    val haptic = LocalHapticFeedback.current
    val mgr = App.instance.extensions
    val installed by mgr.installed.collectAsState()
    val langs by App.instance.settings.langs.collectAsState()
    val pt = langs.isEmpty() || langs.any { it == "pt" || it == "es" }
    val nsfw by App.instance.settings.allowNsfw.collectAsState()
    val available by mgr.available.collectAsState()
    val hasSources = remember(installed, langs, nsfw, available) { mgr.visibleSources(installed, langs, nsfw).isNotEmpty() }
    val hiddenGenres by App.instance.settings.hiddenGenres.collectAsState()
    val state = remember(nsfw, hiddenGenres) { FeedState.of(GENRES.first(), nsfw, hiddenGenres) }

    // "Continuar lendo": obras do histórico com capítulo em andamento e fonte instalada
    val history by App.instance.library.history.collectAsState()
    val readMap by App.instance.library.read.collectAsState()
    val continueItems = remember(history, readMap, installed) {
        history.mapNotNull { m ->
            val rs = readMap[m.key]
            if (rs?.lastChapterUrl != null && mgr.sourceById(m.sourceId) != null) m to rs else null
        }.take(12)
    }

    InstallBanner()
    if (!hasSources) {
        NoSourcesState(onOpenSources)
        return
    }

    LaunchedEffect(Unit) { kotlinx.coroutines.delay(1500); GenreArt.preload() }
    // a barra só abre a tela de busca (com as categorias); a digitação acontece lá
    SearchLauncher(onClick = { nav.push(Screen.Search()) }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    Pane { FeedGrid(state, continueItems, pt) }
}

/** Grade infinita de um [FeedState] (Início e tela de gênero), com puxar para atualizar. */
@Composable
fun FeedGrid(
    state: FeedState,
    continueItems: List<Pair<MangaRef, ReadState>> = emptyList(),
    pt: Boolean = true,
    topPadding: androidx.compose.ui.unit.Dp = 6.dp,
) {
    val nav = LocalNav.current
    val haptic = LocalHapticFeedback.current
    val mgr = App.instance.extensions
    val genre = state.genre
    // primeira carga (ou nova tentativa quando as fontes ficarem prontas)
    LaunchedEffect(state) {
        if (state.items.isEmpty() && !state.loading) {
            if (state.exhausted) state.reset() else state.loadMore()
        }
    }
    // paginação infinita
    LaunchedEffect(state) {
        snapshotFlow { state.grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last -> if (state.items.isNotEmpty() && last >= state.items.size - 6) state.loadMore() }
    }
    // puxar para atualizar: refaz o feed do gênero
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(state.loading) { if (!state.loading) refreshing = false }
    val ptr = rememberPullToRefreshState()

    val prefCols by App.instance.settings.gridCols.collectAsState()
    // A preferência (2/3/4) é para a largura de um celular; telas maiores ganham mais colunas
    // mantendo o mesmo tamanho de capa.
    val avail = windowWidth() - if (isWideLayout()) 80.dp else 0.dp
    val cols = maxOf(prefCols, (avail / (400.dp / prefCols)).toInt())
    // Destaque de linha inteira a cada 5 ou 6 LINHAS de capas (alterna 5, 6, 5, 6…), com qualquer nº de colunas
    val firstGap = cols * 5
    val secondGap = cols * 6
    val cycle = firstGap + 1 + secondGap + 1
    fun isFeatured(i: Int): Boolean {
        val p = i % cycle
        return p == firstGap || p == firstGap + 1 + secondGap
    }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
            refreshing = true
            state.reset()
        },
        state = ptr,
        indicator = {
            // surge transparente e vai ficando opaco conforme o dedo puxa (opaco enquanto atualiza)
            PullToRefreshDefaults.LoadingIndicator(
                state = ptr,
                isRefreshing = refreshing,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer { alpha = if (refreshing) 1f else ptr.distanceFraction.coerceIn(0f, 1f) },
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        // Enquanto o usuário não rolou, mantém o topo quando a lista chega ou o "Continuar lendo" aparece
        LaunchedEffect(state.grid) {
            snapshotFlow { state.grid.isScrollInProgress }.collect { if (it) state.userScrolled = true }
        }
        LaunchedEffect(state.items.isEmpty(), continueItems.isEmpty(), state.items.size > 0 && state.items.size <= 20) {
            if (!state.userScrolled) state.grid.requestScrollToItem(0)
        }
        LazyVerticalGrid(
            state = state.grid,
            columns = GridCells.Fixed(cols),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = topPadding, bottom = 16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (continueItems.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "continue", contentType = "continue") {
                    ContinueReading(continueItems)
                }
            }
            itemsIndexed(
                state.items,
                key = { _, m -> m.key },
                span = { i, _ -> GridItemSpan(if (isFeatured(i)) maxLineSpan else 1) },
                contentType = { i, _ -> if (isFeatured(i)) "featured" else "card" },
            ) { i, m ->
                val src = mgr.sourceById(m.sourceId)
                LaunchedEffect(m.key) {
                    SeenHistory.mark(SeenHistory.Area.HOME, m.title)
                    ChapterCounts.load(m, src)
                }
                val caps = ChapterCounts.get(m)?.let { "$it caps" }
                val capsLoading = caps == null && ChapterCounts.isLoading(m)
                if (isFeatured(i)) {
                    val key = coverKey("feat", m)
                    FeaturedCard(m, src, caps, capsLoading, key) { nav.push(Screen.Detail(m, key)) }
                } else {
                    val key = coverKey("feed", m)
                    MangaCard(m, src, badge = caps, badgeLoading = capsLoading, sharedKey = key) { nav.push(Screen.Detail(m, key)) }
                }
            }
            // Sem key fixa: com key, o Compose "ancorava" no rodapé quando a lista estava vazia e,
            // ao chegarem os itens, a grade pulava para o fim.
            item(span = { GridItemSpan(maxLineSpan) }, contentType = "footer") {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    when {
                        state.loading -> LoadingIndicator()
                        state.exhausted && state.items.isEmpty() -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "Nenhuma fonte respondeu para \"${genre.label(pt)}\".",
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { state.reset() }) { Text("Tentar de novo") }
                        }
                        state.exhausted -> Text("Fim da lista", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else -> TextButton(onClick = { state.loadMore() }) { Text("Carregar mais") }
                    }
                }
            }
        }
    }
}

/** Faixa "Continuar lendo": toque abre o leitor direto no capítulo/página onde parou. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueReading(items: List<Pair<MangaRef, ReadState>>) {
    val nav = LocalNav.current
    val haptic = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Text(
            "Continuar lendo",
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 8.dp),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items, key = { it.first.key }) { (m, rs) ->
                val src = App.instance.extensions.sourceById(m.sourceId)
                val key = coverKey("cont", m)
                Row(
                    Modifier
                        .width(296.dp)
                        .height(120.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .combinedClickable(
                            onClick = { nav.push(Screen.Reader(m, rs.lastChapterUrl!!)) },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                nav.push(Screen.Detail(m, key))
                            },
                        )
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Thumb(
                        m.thumbnailUrl,
                        src,
                        Modifier.sharedCover(key).clip(RoundedCornerShape(18.dp)).width(68.dp).fillMaxHeight(),
                        maxWidth = 240,
                    )
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(m.title, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            rs.lastChapterName.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(BookOpenIcon, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Continuar", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                    IconButton(onClick = { nav.push(Screen.Detail(m, key)) }) {
                        Icon(Icons.Default.Info, "Detalhes", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Detalhes (gêneros/sinopse) buscados só para os destaques, guardados em memória. */
private val featuredDetails = HashMap<String, SManga?>()

/** Destaque de linha inteira: capa larga em cima, cartão com título, gêneros e sinopse; botão "ler" (livro) em forma de cookie. */
@Composable
private fun FeaturedCard(
    manga: MangaRef,
    source: CatalogueSource?,
    caps: String?,
    capsLoading: Boolean,
    sharedKey: String,
    onOpen: () -> Unit,
) {
    val details by produceState<SManga?>(featuredDetails[manga.key], manga.key) {
        if (value == null && source != null && !featuredDetails.containsKey(manga.key)) {
            value = runCatching {
                withContext(Dispatchers.IO) {
                    val sm = SManga.create().apply {
                        url = manga.url
                        title = manga.title
                        thumbnail_url = manga.thumbnailUrl
                    }
                    com.rungo.manhwa.data.SourceCalls.mangaUpdate(source, sm, true, false).manga
                }
            }.getOrNull()
            featuredDetails[manga.key] = value
        }
    }
    val genres = details?.getGenres().orEmpty().take(3).joinToString(", ")
    val status = details?.status?.let {
        when (it) {
            SManga.ONGOING -> "Em andamento"
            SManga.COMPLETED -> "Completo"
            SManga.ON_HIATUS -> "Em hiato"
            else -> null
        }
    }
    val desc = details?.description?.trim().orEmpty()

    // capa (com o botão de ler na divisa) e textos; no celular um embaixo do outro, no tablet lado a lado
    val coverPart: @Composable (Modifier, Boolean) -> Unit = { m, side ->
        Box(m.zIndex(1f)) {
            Thumb(
                manga.thumbnailUrl,
                source,
                Modifier.sharedCover(sharedKey).clip(RoundedCornerShape(32.dp)).fillMaxSize(),
                maxWidth = 900,
            )
            // botão "ler" (livro aberto) na divisa entre a capa e o texto
            Box(
                Modifier
                    .align(if (side) Alignment.CenterEnd else Alignment.BottomEnd)
                    .offset(x = if (side) 30.dp else (-16).dp, y = if (side) 0.dp else 30.dp)
                    .size(60.dp)
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(onClick = onOpen),
                contentAlignment = Alignment.Center,
            ) { Icon(BookOpenIcon, "Ler", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(28.dp)) }
        }
    }
    val textPart: @Composable (Modifier) -> Unit = { m ->
        Column(m.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp)) {
            Text(
                manga.title,
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 64.dp),
            )
            if (genres.isNotEmpty() || status != null || caps != null || capsLoading) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (status != null) {
                        Text(
                            status,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiaryContainer)
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    if (caps != null) {
                        Text(caps, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        if (genres.isNotEmpty()) Text("  •  ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (capsLoading) {
                        CapsLoadingPill()
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        genres,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (desc.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(rememberRichText(desc, compact = true), style = MaterialTheme.typography.bodyLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier
            .padding(horizontal = 4.dp, vertical = 10.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(32.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onOpen),
    ) {
        if (maxWidth < 600.dp) {
            Column {
                coverPart(Modifier.fillMaxWidth().aspectRatio(16f / 10f), false)
                textPart(Modifier)
            }
        } else {
            // tablet: capa à esquerda, textos à direita (o botão de ler fica na divisa da capa)
            Row(Modifier.height(280.dp), verticalAlignment = Alignment.CenterVertically) {
                coverPart(Modifier.fillMaxHeight().aspectRatio(16f / 10f), true)
                textPart(Modifier.weight(1f).padding(start = 32.dp))
            }
        }
    }
}
