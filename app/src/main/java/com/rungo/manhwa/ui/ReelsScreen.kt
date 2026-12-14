package com.rungo.manhwa.ui

import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App
import com.rungo.manhwa.R
import com.rungo.manhwa.data.MangaRef
import com.rungo.manhwa.data.ManhwaFilter
import com.rungo.manhwa.data.MetaCache
import com.rungo.manhwa.data.SeenHistory
import androidx.compose.ui.graphics.asAndroidBitmap
import com.rungo.manhwa.data.filterChaptersByLang
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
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

private val reelsScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

/** Título normalizado (sem acento/pontuação), para não repetir a mesma obra vinda de fontes diferentes. */
private fun titleKey(s: String) = SeenHistory.key(s)

/** A obra já passou (mesma capa com outro título): sai da lista sem contar como falha. */
private class DuplicateException : Exception("repetida")

/** Uma obra do Feed: capítulo 1 + algumas páginas do começo dele (a "prévia"). */
class ReelItem(val manga: MangaRef, val source: CatalogueSource) {
    val key: String get() = manga.key
    var ready by mutableStateOf(false)
    var details by mutableStateOf<SManga?>(null)
    /** Primeira tela da prévia já decodificada (troca instantânea ao deslizar). */
    var cover by mutableStateOf<List<ImageBitmap>?>(null)
    var chapter: SChapter? = null
    var chapterCount = 0
    var chapterKey = ""
    /** Telas da prévia: cada uma junta páginas seguidas até encher a altura (fatias de webtoon). */
    var screens: List<List<Page>> = emptyList()
    var job: Job? = null
    /** Impressão digital da capa, para achar a mesma obra com outro título. */
    var coverHash: Long? = null
    /** Veio da reserva de já vistas (as fontes acabaram): não descarta por ter passado antes. */
    var rerun = false
}

/**
 * Feed "gostinho": obras populares de várias fontes sorteadas (até [MAX_SOURCES] por vez),
 * intercaladas, sem repetidos e embaralhadas. Cada obra é preparada
 * (capítulos → páginas do cap. 1 → primeira imagem) só quando está perto da tela: a atual e as
 * três seguintes, no máximo [PREP_PARALLEL] ao mesmo tempo. Obra que falha sai da lista em silêncio.
 */
class ReelsState private constructor() {
    val items = mutableStateListOf<ReelItem>()
    val pager = PagerState { items.size }
    var failed by mutableStateOf(false)
        private set

    /** Medidas da área da prévia (definidas pela tela). */
    var targetWidth = 900
    var aspect = 2f

    /** Uma fonte consultada aos poucos ("Populares", página a página). */
    private class Feeder(val source: CatalogueSource) {
        var page = 0
        var hasNext = true
        var busy = false
        val buffer = ArrayDeque<MangaRef>()
    }

    private val feeders = mutableListOf<Feeder>()
    private val tried = HashSet<Long>()
    private val seen = HashSet<String>()
    /** Obras vistas há pouco (ou já na Biblioteca): só entram se as fontes não tiverem nada novo. */
    private val stale = ArrayList<Pair<MangaRef, CatalogueSource>>()
    private val fetchLimit = Semaphore(3)
    private val prepLimit = Semaphore(PREP_PARALLEL)
    private val jobs = mutableListOf<Job>()
    /** Por fonte: assinatura (tamanho + proporção) das páginas iniciais já vistas → capítulo onde apareceu. */
    private val signatures = HashMap<Long, HashMap<String, String>>()
    private var anySource = false
    private var failStreak = 0
    private var anyReady = false

    fun retry() {
        jobs.forEach { it.cancel() }
        jobs.clear()
        items.forEach { it.job?.cancel() }
        items.clear()
        feeders.clear()
        tried.clear()
        seen.clear()
        stale.clear()
        failStreak = 0
        anySource = false
        anyReady = false
        failed = false
        pager.requestScrollToPage(0)
        pull()
    }

    /**
     * Garante obras à frente: completa as fontes ativas, distribui o que já chegou (uma de cada
     * fonte por vez) e pede a próxima página das fontes com pouco estoque. Cada fonte responde
     * no seu tempo — a primeira que chegar já enche a tela, sem esperar as lentas.
     */
    fun pull() {
        if (failed) return
        topUp()
        // fonte recém-escolhida já começa a buscar (para logo se intercalar com as outras)
        for (f in feeders.toList()) if (!f.busy && f.page == 0 && f.hasNext) fetch(f)
        drain()
        val ahead = items.size - pager.currentPage
        if (ahead <= LOOKAHEAD) {
            for (f in feeders.toList()) if (!f.busy && f.hasNext && f.page < MAX_PAGES && f.buffer.size < 4) fetch(f)
        }
        val idle = feeders.none { it.busy || it.buffer.isNotEmpty() }
        if (items.isEmpty() && idle && stale.isEmpty() && (feeders.isEmpty() || feeders.none { it.hasNext })) failed = true
    }

    private fun drain() {
        // enquanto só uma fonte respondeu, pega pouco dela: as outras chegam e se intercalam
        val sources = feeders.count { it.buffer.isNotEmpty() }
        val target = if (sources >= 2 || feeders.none { it.busy }) LOOKAHEAD * 2 else 3
        while (items.size - pager.currentPage < target) {
            // a próxima vem da fonte com mais estoque, evitando repetir a fonte da obra anterior
            val lastId = items.lastOrNull()?.source?.id
            val withStock = feeders.filter { it.buffer.isNotEmpty() }
            val f = withStock.filter { it.source.id != lastId }.maxByOrNull { it.buffer.size }
                ?: withStock.firstOrNull() ?: break
            val m = f.buffer.removeFirst()
            val k = titleKey(m.title)
            if (k in seen) continue
            if (SeenHistory.isStale(SeenHistory.Area.FEED, m.title)) {
                stale += m to f.source // fica para o fim: busca a próxima página atrás de obra nova
                continue
            }
            seen += k
            items += ReelItem(m, f.source)
        }
        feeders.removeAll { (!it.hasNext || it.page >= MAX_PAGES) && !it.busy && it.buffer.isEmpty() }
        // nada novo chegando: usa as já vistas, das mais antigas para as mais recentes
        val waiting = feeders.any { it.busy || it.buffer.isNotEmpty() || (it.hasNext && it.page < MAX_PAGES) }
        if (!waiting && items.size - pager.currentPage < target && stale.isNotEmpty()) {
            stale.sortBy { SeenHistory.lastSeen(SeenHistory.Area.FEED, it.first.title) }
            val it = stale.iterator()
            while (items.size - pager.currentPage < target && it.hasNext()) {
                val (m, src) = it.next()
                it.remove()
                if (seen.add(titleKey(m.title))) items += ReelItem(m, src).apply { rerun = true }
            }
        }
    }

    /** Até [MAX_SOURCES] fontes ativas, sorteadas entre as visíveis (as focadas em manhwa primeiro). */
    private fun topUp() {
        if (feeders.size >= MAX_SOURCES) return
        // nenhuma fonte respondeu depois de várias tentativas: provavelmente sem internet
        if (!anySource && tried.size >= 12) return
        val mgr = App.instance.extensions
        val manhwaPkgs = mgr.available.value.filter { ManhwaFilter.isManhwa(it) }.map { it.packageName }.toSet()
        val candidates = mgr.visibleSources()
            .filter { it.id !in tried }
            .shuffled()
            .sortedBy(mgr.feedRank(manhwaPkgs)) // +18 ligado: scans +18 primeiro; depois as de manhwa
        for (src in candidates) {
            if (feeders.size >= MAX_SOURCES) break
            tried += src.id
            feeders += Feeder(src)
        }
    }

    private fun fetch(f: Feeder) {
        f.busy = true
        jobs.removeAll { !it.isActive }
        jobs += reelsScope.launch {
            try {
                val p = f.page + 1
                val res = fetchLimit.withPermit {
                    withTimeout(15_000) { withContext(Dispatchers.IO) { f.source.getPopularManga(p) } }
                }
                f.buffer += withContext(Dispatchers.IO) { GenreFilter.refs(res.mangas, f.source.id) }.shuffled()
                f.page = p
                f.hasNext = res.hasNextPage && res.mangas.isNotEmpty()
                if (res.mangas.isNotEmpty()) anySource = true
            } catch (e: Throwable) {
                if (e is CancellationException && e !is TimeoutCancellationException) throw e
                Log.w("Reels", "${f.source.name} falhou: ${e.message}")
                f.hasNext = false
            } finally {
                f.busy = false
            }
            onPage(pager.currentPage)
        }
    }

    /** Chamado quando a obra atual muda: prepara a atual e as próximas, cancela o que ficou para trás. */
    fun onPage(cur: Int) {
        items.getOrNull(cur)?.let { cur ->
            SeenHistory.mark(SeenHistory.Area.FEED, cur.manga.title)
            cur.coverHash?.let { SeenHistory.markCover(it) }
        }
        if (items.size - cur <= 5) pull()
        items.toList().forEachIndexed { i, item ->
            when {
                i in cur..cur + PREFETCH -> prepare(item)
                !item.ready && item.job?.isActive == true -> {
                    item.job?.cancel()
                    item.job = null
                }
            }
            // solta da memória as imagens das obras longe da tela
            if (i < cur - 2 || i > cur + PREFETCH + 1) item.cover = null
        }
    }

    private fun prepare(item: ReelItem) {
        if (item.job?.isActive == true) return
        if (item.ready) {
            if (item.cover == null) item.job = reelsScope.launch { item.cover = decodeFirst(item) }
            return
        }
        item.job = reelsScope.launch {
            val ok = try {
                prepLimit.withPermit { withTimeout(30_000) { load(item) } }
                true
            } catch (e: DuplicateException) {
                Log.i("Reels", "${item.source.name}: ${item.manga.title} já passou (mesma capa)")
                items.remove(item)
                onPage(pager.currentPage)
                return@launch
            } catch (e: TimeoutCancellationException) {
                Log.w("Reels", "${item.source.name}: ${item.manga.title} demorou demais")
                false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w("Reels", "${item.source.name}: ${item.manga.title} falhou: ${e.message}")
                false
            }
            if (ok) {
                item.ready = true
                anyReady = true
                failStreak = 0
            } else {
                drop(item)
            }
        }
    }

    private fun drop(item: ReelItem) {
        items.remove(item)
        failStreak++
        // nada funciona (sem internet, fontes fora do ar...): mostra o erro em vez de tentar para sempre
        if (!anyReady && failStreak >= 25) {
            items.forEach { it.job?.cancel() }
            items.clear()
            failed = true
            return
        }
        onPage(pager.currentPage)
    }

    /** Mesma capa de uma obra que já está na lista ou passou no Feed há pouco = repetida. */
    private suspend fun checkCover(item: ReelItem, url: String?) {
        if (url.isNullOrBlank() || item.coverHash != null) return
        val bmp = runCatching { App.instance.images.loadThumb(url, item.source) }.getOrNull() ?: return
        val h = withContext(Dispatchers.Default) { SeenHistory.coverHash(bmp.asAndroidBitmap()) } ?: return
        val dup = items.toList().any { it !== item && it.coverHash?.let { o -> SeenHistory.sameCover(o, h) } == true }
        if (dup || (!item.rerun && SeenHistory.coverSeenRecently(h))) throw DuplicateException()
        item.coverHash = h
    }

    private suspend fun load(item: ReelItem) {
        val src = item.source
        val m = item.manga
        checkCover(item, m.thumbnailUrl)
        var chapters = ChapterCache.load(m.key)
        val cached = withContext(Dispatchers.IO) { MetaCache.get(m.key) }
        if (cached?.hasDetails == true) item.details = withContext(Dispatchers.Default) { MetaCache.toManga(cached) }
        if (GenreFilter.hides(cached?.genre)) error("gênero escondido")
        if (chapters.isEmpty()) {
            val sm = SManga.create().apply {
                url = m.url
                title = m.title
                thumbnail_url = m.thumbnailUrl
            }
            val update = withContext(Dispatchers.IO) { com.rungo.manhwa.data.SourceCalls.mangaUpdate(src, sm, true, true) }
            val d = update.manga
            if (runCatching { d.title }.getOrNull().isNullOrBlank()) d.title = m.title
            if (runCatching { d.url }.getOrNull().isNullOrBlank()) d.url = m.url
            if (d.thumbnail_url.isNullOrBlank()) d.thumbnail_url = m.thumbnailUrl
            chapters = filterChaptersByLang(update.chapters, App.instance.settings.langs.value)
            if (chapters.isEmpty()) error("sem capítulos")
            ChapterCache.map[m.key] = chapters
            item.details = d
            val list = chapters
            withContext(Dispatchers.IO) { MetaCache.put(m.key, d, list, m.title, m.url) }
            if (GenreFilter.hides(d.genre)) error("gênero escondido")
            // algumas fontes só mandam a capa nos detalhes
            if (m.thumbnailUrl.isNullOrBlank()) checkCover(item, d.thumbnail_url)
        }
        // a lista vem do mais novo para o mais antigo (igual ao "Começar a ler" do Detalhe)
        val ch = chapters.last()
        val ck = "${src.id}|${ch.url}"
        val pages = MetaCache.pages(ck)
            ?: withContext(Dispatchers.IO) { src.getPageList(ch) }.also { if (it.isNotEmpty()) MetaCache.putPages(ck, it) }
        if (pages.isEmpty()) error("capítulo sem páginas")
        item.chapter = ch
        item.chapterCount = chapters.size
        item.chapterKey = ck
        item.screens = buildScreens(src, pages, ck)
        if (item.screens.isEmpty()) error("imagens não carregaram")
        item.cover = decodeFirst(item) ?: error("imagem não carregou")
    }

    /**
     * Baixa as primeiras páginas (de 4 em 4) e agrupa em até [PREVIEW_PAGES] telas: páginas baixinhas
     * (fatias de webtoon) se empilham até encher a altura; página de mangá ou tira alta fica sozinha.
     * Capítulos longos costumam abrir com créditos/aviso da scan: pula a primeira página.
     */
    private suspend fun buildScreens(src: CatalogueSource, pages: List<Page>, ck: String): List<List<Page>> {
        val images = App.instance.images
        val start = if (pages.size >= 8) 1 else 0
        val end = minOf(pages.size, start + 20)
        val screens = ArrayList<List<Page>>()
        var cur = ArrayList<Page>()
        var sum = 0f
        var i = start
        while (i < end && screens.size < PREVIEW_PAGES) {
            val batch = pages.subList(i, minOf(i + 4, end))
            val infos = coroutineScope {
                batch.map { p ->
                    async(Dispatchers.IO) {
                        runCatching {
                            val f = images.downloadPage(src, p, ck)
                            images.imageRatio(f)?.let { it to "${f.length()}|$it" }
                        }.getOrNull()
                    }
                }.awaitAll()
            }
            val seenHere = signatures.getOrPut(src.id) { HashMap() }
            for ((p, info) in batch.zip(infos)) {
                if (screens.size >= PREVIEW_PAGES) break
                val (r, sig) = info ?: continue // página que não baixou: fica de fora
                if (r <= 0f) continue
                // mesma imagem já vista em outro capítulo desta fonte = página padrão da scan (créditos, aviso)
                val owner = seenHere.getOrPut(sig) { ck }
                if (owner != ck) continue
                if (cur.isNotEmpty() && sum + r > aspect * 1.15f) {
                    // primeira tela com só uma faixa baixa (banner de créditos da scan, em geral): descarta
                    if (screens.isNotEmpty() || cur.size > 1 || sum >= 0.8f) screens += cur
                    cur = ArrayList()
                    sum = 0f
                }
                cur += p
                sum += r
                if (sum >= aspect * 0.75f) {
                    screens += cur
                    cur = ArrayList()
                    sum = 0f
                }
            }
            i += batch.size
        }
        if (cur.isNotEmpty() && screens.size < PREVIEW_PAGES) screens += cur
        return screens
    }

    private suspend fun decodeFirst(item: ReelItem): List<ImageBitmap>? =
        decodeScreen(item, 0, targetWidth, aspect).takeIf { it.isNotEmpty() }

    companion object {
        const val PREVIEW_PAGES = 4

        /** Decodifica as páginas de uma tela da prévia (cada uma limitada à altura da tela). */
        suspend fun decodeScreen(item: ReelItem, index: Int, width: Int, aspect: Float): List<ImageBitmap> = coroutineScope {
            val images = App.instance.images
            item.screens[index].map { p ->
                async {
                    runCatching { images.decodeTop(images.downloadPage(item.source, p, item.chapterKey), width, aspect) }.getOrNull()
                }
            }.awaitAll().filterNotNull()
        }
        const val MAX_SOURCES = 4
        /** Até quantas páginas de cada fonte buscar atrás de obras ainda não vistas. */
        const val MAX_PAGES = 8
        /** Quantas obras manter enfileiradas à frente da atual. */
        const val LOOKAHEAD = 6
        const val PREFETCH = 3
        const val PREP_PARALLEL = 3

        private var cached: Pair<String, ReelsState>? = null

        /** Um feed por combinação de idiomas/+18; trocar de aba e voltar mantém posição e itens. */
        fun of(nsfw: Boolean, langs: Set<String>, hidden: Set<String> = emptySet()): ReelsState {
            val k = "$nsfw|${langs.sorted()}|${hidden.sorted()}"
            cached?.let { (key, st) -> if (key == k) return st else st.items.forEach { it.job?.cancel() } }
            return ReelsState().also { cached = k to it }
        }
    }
}

/** Aba "Feed": manhwas em tela cheia, desliza para cima para o próximo e para o lado para provar. */
@Composable
fun ReelsTab(onOpenSources: () -> Unit) {
    val mgr = App.instance.extensions
    val installed by mgr.installed.collectAsState()
    val langs by App.instance.settings.langs.collectAsState()
    val nsfw by App.instance.settings.allowNsfw.collectAsState()
    val available by mgr.available.collectAsState()
    val hasSources = remember(installed, langs, nsfw, available) { mgr.visibleSources(installed, langs, nsfw).isNotEmpty() }

    DisposableEffect(Unit) {
        SystemBars.feedOnTop = true
        onDispose { SystemBars.feedOnTop = false }
    }

    ReaderTheme {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (!hasSources) {
                Box(Modifier.fillMaxSize().statusBarsPadding()) { NoSourcesState(onOpenSources) }
                return@Box
            }
            val hiddenGenres by App.instance.settings.hiddenGenres.collectAsState()
            val state = remember(nsfw, langs, hiddenGenres) { ReelsState.of(nsfw, langs, hiddenGenres) }
            // Tablet / tela deitada: o feed vira uma coluna em pé no centro (proporção de celular),
            // com a capa da obra atual borrada preenchendo as laterais.
            val wide = isWideLayout()
            val colMax = if (wide) (windowHeight() * 0.62f).coerceAtLeast(420.dp) else androidx.compose.ui.unit.Dp.Infinity
            if (wide) {
                state.items.getOrNull(state.pager.currentPage)?.let { cur ->
                    Thumb(cur.manga.thumbnailUrl, cur.source, Modifier.fillMaxSize().blur(48.dp))
                    Box(Modifier.fillMaxSize().background(Color(0xB3000000)))
                }
            }
            Box(Modifier.align(Alignment.TopCenter).fillMaxHeight().widthIn(max = colMax).clip(RoundedCornerShape(if (wide) 28.dp else 0.dp))) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val density = LocalDensity.current
                    val wPx = with(density) { maxWidth.toPx() }
                    val hPx = with(density) { maxHeight.toPx() }
                    state.targetWidth = wPx.toInt().coerceIn(360, 900)
                    state.aspect = (hPx / wPx).coerceIn(1f, 3f)
                }
                LaunchedEffect(state) {
                    if (state.items.isEmpty()) state.pull()
                    snapshotFlow { state.pager.currentPage }.collect { state.onPage(it) }
                }
                when {
                    state.items.isEmpty() && state.failed -> ErrorBox(
                        "Não deu para montar o feed agora.\nConfira a internet e tente de novo.",
                        onRetry = { state.retry() },
                    )
                    state.items.isEmpty() -> Column(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        LoadingIndicator(Modifier.size(72.dp))
                        Spacer(Modifier.height(16.dp))
                        Text("Preparando seu feed…", style = MaterialTheme.typography.titleMediumEmphasized, color = Color.White)
                        Text(
                            "Separando um gostinho de cada manhwa.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.7f),
                        )
                    }
                    else -> VerticalPager(
                        state = state.pager,
                        key = { state.items.getOrNull(it)?.key ?: "x$it" },
                        modifier = Modifier.fillMaxSize(),
                    ) { i ->
                        state.items.getOrNull(i)?.let { ReelPage(it, state) }
                    }
                }
            }
            // título discreto no topo (sobre um degradê, para ler em cima de qualquer imagem)
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(0f to Color(0x99000000), 1f to Color.Transparent))
                    .statusBarsPadding()
                    .padding(start = 20.dp, top = 8.dp, bottom = 20.dp),
            ) {
                Text("Feed", style = MaterialTheme.typography.titleLargeEmphasized, color = Color.White)
            }
        }
    }
}

@Composable
private fun ReelPage(item: ReelItem, state: ReelsState) {
    val nav = LocalNav.current
    Box(Modifier.fillMaxSize()) {
        if (!item.ready) {
            // enquanto prepara: capa borrada + indicador
            Thumb(item.manga.thumbnailUrl, item.source, Modifier.fillMaxSize().blur(28.dp))
            Box(Modifier.fillMaxSize().background(Color(0x99000000)))
            LoadingIndicator(Modifier.align(Alignment.Center).size(64.dp))
            ReelInfo(item, Modifier.align(Alignment.BottomCenter), dots = null)
            return@Box
        }
        val count = item.screens.size + 1 // +1 = cartão "Continuar lendo"
        val hp = rememberPagerState { count }
        val scope = rememberCoroutineScope()
        HorizontalPager(hp, Modifier.fillMaxSize(), key = { it }) { p ->
            if (p < item.screens.size) {
                PreviewImage(
                    item, p, state,
                    Modifier.pointerInput(item.key, p) {
                        // toque à direita avança, à esquerda volta (como stories)
                        detectTapGestures { o ->
                            val target = when {
                                o.x > size.width * 0.6f -> p + 1
                                o.x < size.width * 0.3f -> p - 1
                                else -> return@detectTapGestures
                            }
                            if (target in 0 until count) scope.launch { hp.animateScrollToPage(target) }
                        }
                    },
                )
            } else {
                EndCard(item) { item.chapter?.let { nav.push(Screen.Reader(item.manga, it.url)) } }
            }
        }
        AnimatedVisibility(
            hp.currentPage < item.screens.size,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ReelInfo(item, Modifier, dots = hp)
        }
    }
}

private class Loaded(val bmps: List<ImageBitmap>?, val failed: Boolean = false)

@Composable
private fun PreviewImage(item: ReelItem, index: Int, state: ReelsState, modifier: Modifier) {
    val first = if (index == 0) item.cover else null
    val loaded by produceState(Loaded(first), item.key, index) {
        if (value.bmps != null) return@produceState
        val list = ReelsState.decodeScreen(item, index, state.targetWidth, state.aspect)
        value = if (list.isEmpty()) Loaded(null, true) else Loaded(list)
    }
    Box(modifier.fillMaxSize().background(Color.Black).clipToBounds(), contentAlignment = Alignment.Center) {
        val bmps = loaded.bmps
        when {
            bmps != null && bmps.size == 1 -> {
                val bmp = bmps[0]
                // página alta (webtoon): preenche a tela pelo topo; página curta: largura toda, centralizada
                val tall = bmp.height.toFloat() / bmp.width >= state.aspect * 0.85f
                Image(
                    bmp,
                    contentDescription = null,
                    contentScale = if (tall) ContentScale.Crop else ContentScale.FillWidth,
                    alignment = if (tall) Alignment.TopCenter else Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            bmps != null -> {
                // fatias de webtoon empilhadas, sem espaço (o que passar da tela é cortado)
                val total = bmps.sumOf { it.height.toDouble() / it.width }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(if (total >= state.aspect) Alignment.Top else Alignment.CenterVertically, unbounded = true),
                ) {
                    bmps.forEach { b ->
                        Image(
                            b,
                            contentDescription = null,
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth().aspectRatio(b.width.toFloat() / b.height.coerceAtLeast(1)),
                        )
                    }
                }
            }
            loaded.failed -> Text(
                "Não deu para carregar esta página.",
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(32.dp),
            )
            else -> LoadingIndicator()
        }
    }
}

/** Título, fonte, gêneros, sinopse curta e ações, sobre um degradê escuro. */
@Composable
private fun ReelInfo(item: ReelItem, modifier: Modifier, dots: PagerState?) {
    val nav = LocalNav.current
    val haptic = LocalHapticFeedback.current
    val lib = App.instance.library
    val favorites by lib.favorites.collectAsState()
    val isFav = favorites.any { it.key == item.key }
    val d = item.details
    val manga = item.manga.let { m ->
        if (d == null) m else m.copy(thumbnailUrl = d.thumbnail_url?.takeIf { it.isNotBlank() } ?: m.thumbnailUrl)
    }
    val genres = d?.genre?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
        ?.distinctBy { it.lowercase() }?.take(3).orEmpty()

    Column(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color(0xAA000000), 1f to Color(0xEE000000)))
            .padding(start = 20.dp, end = 20.dp, top = 72.dp, bottom = 16.dp),
    ) {
        if (dots != null && dots.pageCount > 1) {
            PageDots(dots)
            Spacer(Modifier.height(12.dp))
        }
        Text(
            manga.title,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            buildString {
                append(item.source.name)
                if (item.chapterCount > 0) append(" • ${item.chapterCount} capítulos")
            },
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = 0.75f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
        if (genres.isNotEmpty()) {
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                genres.forEach { g ->
                    Text(
                        g,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
        rememberRichText(d?.description, compact = true).takeIf { it.isNotEmpty() }?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.8f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { item.chapter?.let { nav.push(Screen.Reader(manga, it.url)) } },
                enabled = item.ready,
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Icon(BookOpenIcon, null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Ler")
            }
            FilledTonalButton(
                onClick = { nav.push(Screen.Detail(manga)) },
                modifier = Modifier.weight(1f).height(48.dp),
            ) { Text("Detalhes") }
            FilledIconToggleButton(
                checked = isFav,
                onCheckedChange = {
                    haptic.performHapticFeedback(if (isFav) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                    lib.toggleFavorite(manga)
                },
                shapes = IconButtonDefaults.toggleableShapes(),
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    painter = rememberReversibleIconPainter(R.drawable.animated_favorite, isFav),
                    contentDescription = if (isFav) "Desfavoritar" else "Favoritar",
                )
            }
        }
    }
}

/** Indicador de páginas da prévia: o ponto atual vira uma pílula. */
@Composable
private fun PageDots(pager: PagerState) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(pager.pageCount) { i ->
            val selected = pager.currentPage == i
            val w by animateDpAsState(if (selected) 22.dp else 7.dp, label = "dot")
            val c by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.45f),
                label = "dotColor",
            )
            Box(Modifier.size(width = w, height = 7.dp).clip(CircleShape).background(c))
        }
    }
}

/** Último cartão da prévia: chamada para continuar no leitor. */
@Composable
private fun EndCard(item: ReelItem, onRead: () -> Unit) {
    val nav = LocalNav.current
    val thumb = item.details?.thumbnail_url?.takeIf { it.isNotBlank() } ?: item.manga.thumbnailUrl
    Box(Modifier.fillMaxSize()) {
        Thumb(thumb, item.source, Modifier.fillMaxSize().blur(32.dp))
        Box(Modifier.fillMaxSize().background(Color(0xB3000000)))
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Thumb(thumb, item.source, Modifier.width(150.dp).height(225.dp).clip(RoundedCornerShape(28.dp)))
            Spacer(Modifier.height(24.dp))
            Text(
                "Curtiu o gostinho?",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.75f),
            )
            Text(
                item.details?.let { runCatching { it.title }.getOrNull() } ?: item.manga.title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onRead,
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                modifier = Modifier.height(56.dp),
            ) {
                Text(
                    "Continuar lendo • " + (item.chapter?.name?.takeIf { it.isNotBlank() }?.take(28) ?: "Capítulo 1"),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(ButtonDefaults.IconSize))
            }
            TextButton(onClick = { nav.push(Screen.Detail(item.manga)) }) { Text("Ver detalhes", color = Color.White) }
        }
    }
}

