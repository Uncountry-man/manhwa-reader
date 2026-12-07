package com.rungo.manhwa.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App
import com.rungo.manhwa.data.ChapterCounts
import com.rungo.manhwa.data.MangaRef
import com.rungo.manhwa.data.MetaCache
import com.rungo.manhwa.data.filterChaptersByLang
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.SChapter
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.text.Normalizer

/* ---------- Migração (igual à do Mihon: busca o título nas outras fontes e transfere o progresso) ---------- */

private val migrateScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

class MigrateState(val manga: MangaRef) {
    var query by mutableStateOf(manga.title)
    var rows by mutableStateOf<List<SearchRow>>(emptyList())
        private set
    private var job: Job? = null
    private var searched: String? = null

    fun search(q: String = query) {
        val text = q.trim()
        if (text.isEmpty() || text == searched) return
        searched = text
        job?.cancel()
        val sources = App.instance.extensions.visibleSources().filter { it.id != manga.sourceId }
        val newRows = sources.map { SearchRow(it) }
        rows = newRows
        val limit = Semaphore(5)
        job = migrateScope.launch {
            newRows.map { row ->
                async(Dispatchers.IO) {
                    limit.withPermit {
                        try {
                            val res = withTimeout(30_000) { row.source.getSearchManga(1, text, row.source.getFilterList()) }
                            row.items = res.mangas.map { it.toRef(row.source.id) }.sortedBy { titleDistance(text, it.title) }
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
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

/** 0 = mesmo título; quanto maior, menos parecido. Usado para pôr o melhor resultado na frente. */
private fun titleDistance(a: String, b: String): Int {
    val x = normalize(a)
    val y = normalize(b)
    if (x == y) return 0
    if (y.contains(x) || x.contains(y)) return 1
    val wx = x.split(' ').filter { it.length > 1 }.toSet()
    val wy = y.split(' ').filter { it.length > 1 }.toSet()
    if (wx.isEmpty() || wy.isEmpty()) return 10
    val common = wx.intersect(wy).size
    return 2 + (8 * (1 - common.toFloat() / maxOf(wx.size, wy.size))).toInt()
}

private fun normalize(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "")
    .replace(Regex("[^a-z0-9 ]"), " ")
    .replace(Regex("\\s+"), " ")
    .trim()

/** Número do capítulo: o que a fonte informa ou, se não tiver, o tirado do nome ("Capítulo 12.5"). */
fun SChapter.number(): Float? {
    if (chapter_number >= 0f) return chapter_number
    val n = name
    Regex("""(?:cap[ií]tulo|cap\.?|chapter|ch\.?|ep(?:is[oó]dio)?\.?)\s*(\d+(?:[.,]\d+)?)""", RegexOption.IGNORE_CASE)
        .find(n)?.let { return it.groupValues[1].replace(',', '.').toFloatOrNull() }
    return Regex("""(\d+(?:[.,]\d+)?)""").findAll(n).lastOrNull()?.groupValues?.get(1)?.replace(',', '.')?.toFloatOrNull()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MigrateScreen(state: MigrateState) {
    val nav = LocalNav.current
    LaunchedEffect(Unit) { state.search() }
    val oldSource = App.instance.extensions.sourceById(state.manga.sourceId)
    var target by remember { mutableStateOf<Pair<MangaRef, CatalogueSource>?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Migrar", maxLines = 1)
                        Text(
                            "de ${oldSource?.name ?: "fonte removida"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    AnimatedIconButton(motion = IconMotion.NudgeLeft, onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                },
            )
        },
    ) { pad ->
        val sorted = state.rows.sortedWith(
            compareBy<SearchRow>({ if (it.items.isNotEmpty()) 0 else if (it.loading) 1 else 2 })
                .thenBy { r -> r.items.firstOrNull()?.let { titleDistance(state.query, it.title) } ?: 99 },
        )
        LazyColumn(Modifier.padding(pad).fillMaxSize().centeredMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "query") {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = { state.query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    label = { Text("Título para buscar nas outras fontes") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) AnimatedIconButton(motion = IconMotion.Twist, onClick = { state.query = "" }) { Icon(Icons.Default.Clear, "Limpar") }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { state.search() }),
                )
            }
            if (state.rows.isEmpty()) item(key = "none") {
                Text(
                    "Nenhuma outra fonte instalada nos seus idiomas.",
                    Modifier.padding(24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            sorted.forEach { row ->
                item(key = "h" + row.source.id) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(row.source.name, style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.weight(1f))
                        Text(row.source.lang, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item(key = "r" + row.source.id) {
                    when {
                        row.loading -> LoadingIndicator(Modifier.padding(start = 16.dp).size(36.dp))
                        row.error != null -> Text(row.error!!, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        row.items.isEmpty() -> Text("Sem resultados", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else -> LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
                            items(row.items, key = { it.url }) { m ->
                                // contagem de capítulos ajuda a escolher a fonte mais completa
                                LaunchedEffect(m.key) { ChapterCounts.load(m, row.source) }
                                val caps = ChapterCounts.get(m)?.let { "$it caps" }
                                Column(Modifier.width(118.dp).height(190.dp)) {
                                    MangaCard(m, row.source, badge = caps, badgeLoading = caps == null && ChapterCounts.isLoading(m)) {
                                        target = m to row.source
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    target?.let { (m, src) ->
        MigrateDialog(
            old = state.manga,
            new = m,
            newSource = src,
            onDismiss = { target = null },
            onDone = { newRef ->
                target = null
                nav.pop() // sai da migração
                nav.replace(Screen.Detail(newRef)) // e troca o Detalhe antigo pelo novo
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MigrateDialog(
    old: MangaRef,
    new: MangaRef,
    newSource: CatalogueSource,
    onDismiss: () -> Unit,
    onDone: (MangaRef) -> Unit,
) {
    val lib = App.instance.library
    var copyRead by remember { mutableStateOf(true) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun run(removeOld: Boolean) {
        working = true
        error = null
        scope.launch {
            try {
                val sm = SManga.create().apply { url = new.url; title = new.title; thumbnail_url = new.thumbnailUrl }
                val update = withContext(Dispatchers.IO) { com.rungo.manhwa.data.SourceCalls.mangaUpdate(newSource, sm, true, true) }
                val d = update.manga
                val newChapters = filterChaptersByLang(update.chapters, App.instance.settings.langs.value)
                val ref = new.copy(
                    title = runCatching { d.title }.getOrNull()?.takeIf { it.isNotBlank() } ?: new.title,
                    thumbnailUrl = d.thumbnail_url ?: new.thumbnailUrl,
                )
                withContext(Dispatchers.IO) { MetaCache.put(ref.key, d, newChapters, ref.title, ref.url) }
                ChapterCache.map[ref.key] = newChapters

                var read = emptySet<String>()
                var last: Pair<String, String>? = null
                if (copyRead) {
                    // capítulos da fonte antiga (memória/disco; a fonte pode até estar fora do ar)
                    val oldChapters = withContext(Dispatchers.IO) { ChapterCache.get(old.key) }
                    val rs = lib.readState(old)
                    val byUrl = oldChapters.associateBy { it.url }
                    val readNums = rs.read.mapNotNull { byUrl[it]?.number() }.toSet()
                    read = newChapters.filter { it.number()?.let { n -> n in readNums } == true }.map { it.url }.toSet()
                    val lastNum = rs.lastChapterUrl?.let { byUrl[it]?.number() }
                    last = lastNum?.let { n -> newChapters.firstOrNull { it.number() == n } }?.let { it.url to it.name }
                }
                lib.migrate(old, ref, read, last, removeOld)
                onDone(ref)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = "Não deu para carregar a obra nessa fonte: ${e.friendly()}"
                working = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text(if (working) "Migrando…" else "Migrar para ${newSource.name}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(new.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (working) {
                    LoadingIndicator(Modifier.align(Alignment.CenterHorizontally).size(48.dp))
                } else {
                    Row(
                        Modifier.fillMaxWidth().clickable { copyRead = !copyRead },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = copyRead, onCheckedChange = { copyRead = it })
                        Spacer(Modifier.width(4.dp))
                        Text("Levar os capítulos lidos e onde parei")
                    }
                    Text(
                        "Migrar troca a obra na Biblioteca e no histórico. Copiar mantém as duas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }
        },
        confirmButton = {
            if (!working) Button(onClick = { run(removeOld = true) }) { Text("Migrar") }
        },
        dismissButton = {
            if (!working) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onDismiss) { Text("Cancelar") }
                FilledTonalButton(onClick = { run(removeOld = false) }) { Text("Copiar") }
            }
        },
    )
}
