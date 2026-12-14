package com.rungo.manhwa.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App
import com.rungo.manhwa.data.MangaRef
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout

enum class BrowseMode { POPULAR, LATEST, SEARCH }

private val stateScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

class BrowseState(val sourceId: Long) {
    val source: CatalogueSource? get() = App.instance.extensions.sourceById(sourceId)
    var mode by mutableStateOf(BrowseMode.POPULAR)
    var query by mutableStateOf("")
    val items = mutableStateListOf<MangaRef>()
    var page = 0
    var hasNext by mutableStateOf(true)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<Throwable?>(null)
    private var job: Job? = null

    fun reset(newMode: BrowseMode) {
        job?.cancel()
        mode = newMode
        items.clear()
        page = 0
        hasNext = true
        error = null
        loading = false
        loadNext()
    }

    fun loadNext() {
        val src = source ?: return
        if (loading || !hasNext) return
        loading = true
        error = null
        job = stateScope.launch {
            try {
                val p = page + 1
                val result = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    when (mode) {
                        BrowseMode.POPULAR -> src.getPopularManga(p)
                        BrowseMode.LATEST -> src.getLatestUpdates(p)
                        BrowseMode.SEARCH -> src.getSearchManga(p, query, src.getFilterList().also { GenreFilter.exclude(it) })
                    }.let { it to GenreFilter.refs(it.mangas, src.id) }
                }
                val known = items.map { it.url }.toHashSet()
                items += result.second.filter { known.add(it.url) }
                page = p
                hasNext = result.first.hasNextPage && result.first.mangas.isNotEmpty()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = e
            } finally {
                loading = false
            }
        }
    }
}

fun SManga.toRef(sourceId: Long) = MangaRef(sourceId, url, title, thumbnail_url)

@Composable
fun BrowseScreen(state: BrowseState) {
    val nav = LocalNav.current
    val src = state.source
    if (src == null) {
        ErrorBox("Fonte não encontrada. A extensão foi removida?", onRetry = { nav.pop() })
        return
    }
    LaunchedEffect(Unit) {
        // voltou do WebView (Cloudflare) com erro na tela: tenta de novo com os cookies novos
        if (WebReturn.consume(src.id) && state.error != null) state.loadNext()
        else if (state.items.isEmpty() && state.page == 0) state.loadNext()
    }
    val grid = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf {
            val last = grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= grid.layoutInfo.totalItemsCount - 6
        }
    }
    LaunchedEffect(nearEnd, state.items.size) { if (nearEnd && state.items.isNotEmpty()) state.loadNext() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(src.name) },
                navigationIcon = {
                    IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                },
                actions = {
                    val home = (src as? eu.kanade.tachiyomi.source.online.HttpSource)?.getHomeUrl()
                    if (home != null) TextButton(onClick = { nav.push(Screen.Web(home, src.id)) }) { Text("Web") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().pane()) {
            PillSearchField(
                value = state.query,
                onValueChange = { state.query = it },
                placeholder = "Buscar em ${src.name}",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (state.query.isNotBlank()) state.reset(BrowseMode.SEARCH)
                }),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(state.mode == BrowseMode.POPULAR, { state.reset(BrowseMode.POPULAR) }, { Text("Populares") })
                if (src.supportsLatest) {
                    FilterChip(state.mode == BrowseMode.LATEST, { state.reset(BrowseMode.LATEST) }, { Text("Recentes") })
                }
                if (state.mode == BrowseMode.SEARCH) {
                    FilterChip(true, {}, { Text("Busca") })
                }
            }
            val err = state.error
            when {
                state.items.isEmpty() && err != null -> ErrorBox(
                    err.friendly(),
                    onRetry = { state.loadNext() },
                    onWebView = (src as? eu.kanade.tachiyomi.source.online.HttpSource)?.let { h ->
                        { nav.push(Screen.Web(h.getHomeUrl(), src.id)) }
                    },
                )
                state.items.isEmpty() && state.loading -> LoadingBox()
                state.items.isEmpty() -> EmptyBox("Nada encontrado.")
                else -> LazyVerticalGrid(
                    state = grid,
                    columns = GridCells.Adaptive(112.dp),
                    contentPadding = PaddingValues(6.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(state.items, key = { _, m -> m.url }) { _, m ->
                        val key = coverKey("browse", m)
                        MangaCard(m, src, sharedKey = key) { nav.push(Screen.Detail(m, key)) }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.Center) {
                            when {
                                state.loading -> androidx.compose.material3.LoadingIndicator()
                                err != null -> TextButton(onClick = { state.loadNext() }) { Text("Erro. Tentar de novo") }
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ---------- Busca global ---------- */

class SearchRow(val source: CatalogueSource) {
    var loading by mutableStateOf(true)
    var items by mutableStateOf<List<MangaRef>>(emptyList())
    var error by mutableStateOf<String?>(null)
}

class GlobalSearchState(val query: String) {
    val rows = App.instance.extensions.visibleSources().map { SearchRow(it) }
    private var started = false

    fun start() {
        if (started) return
        started = true
        val limit = Semaphore(5)
        stateScope.launch {
            rows.map { row ->
                async(Dispatchers.IO) {
                    limit.withPermit {
                        try {
                            val res = withTimeout(30_000) {
                                row.source.getSearchManga(1, query, row.source.getFilterList().also { GenreFilter.exclude(it) })
                            }
                            row.items = GenreFilter.refs(res.mangas, row.source.id)
                        } catch (e: Throwable) {
                            row.error = e.friendly()
                        } finally {
                            row.loading = false
                        }
                    }
                }
            }.awaitAll()
        }
    }
}

@Composable
fun GlobalSearchScreen(state: GlobalSearchState) {
    val nav = LocalNav.current
    LaunchedEffect(Unit) { state.start() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("\"${state.query}\"") },
                navigationIcon = {
                    IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                },
            )
        },
    ) { pad ->
        val sorted = state.rows.sortedBy { if (it.items.isNotEmpty()) 0 else if (it.loading) 1 else 2 }
        Column(Modifier.padding(pad).fillMaxSize().pane().verticalScroll(rememberScrollState())) {
            sorted.forEach { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(row.source.name, style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.weight(1f))
                    Text(row.source.lang, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                when {
                    row.loading -> androidx.compose.material3.LoadingIndicator(Modifier.padding(start = 12.dp).size(36.dp))
                    row.error != null -> Text(row.error!!, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    row.items.isEmpty() -> Text("Sem resultados", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> LazyRow(contentPadding = PaddingValues(horizontal = 10.dp)) {
                        items(row.items, key = { it.url }) { m ->
                            Column(Modifier.width(110.dp).height(180.dp)) {
                                val key = coverKey("gs", m)
                                MangaCard(m, row.source, sharedKey = key) { nav.push(Screen.Detail(m, key)) }
                            }
                        }
                    }
                }
            }
        }
    }
}
