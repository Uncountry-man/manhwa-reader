package com.rungo.manhwa.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.rungo.manhwa.App
import com.rungo.manhwa.data.MangaRef
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface PageResult {
    data object Loading : PageResult
    class Ok(val strips: List<ImageBitmap>) : PageResult
    class Err(val e: Throwable) : PageResult
}

private sealed interface ChapterLoad {
    data object Loading : ChapterLoad
    class Ok(val chapter: SChapter, val pages: List<Page>) : ChapterLoad
    class Err(val e: Throwable) : ChapterLoad
}

/** Cor das barras do leitor (escura e translúcida, como no Mihon). */
private val BarColor = Color(0xF02B2930)
private const val MODE_WEBTOON = 0
private const val MODE_PAGED = 1
private const val PAGE_ANIM_CURL = 0
private const val PAGE_ANIM_SLIDE = 1
private const val PAGE_ANIM_NONE = 2

@Composable
fun ReaderScreen(manga: MangaRef, startChapterUrl: String) {
    val nav = LocalNav.current
    val app = App.instance
    val settings = app.settings
    val source = app.extensions.sourceById(manga.sourceId)
    if (source == null) {
        ErrorBox("Extensão não instalada.", onRetry = { nav.pop() })
        return
    }
    // rememberSaveable: sobrevive a sair da tela (ex.: "Detalhes da obra" e voltar) sem voltar ao capítulo inicial
    var chapterUrl by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(startChapterUrl) }
    var showUi by remember { mutableStateOf(true) }
    var reloadKey by remember { mutableIntStateOf(0) }
    val mode by settings.readerMode.collectAsState()
    val pageAnim by settings.pageAnim.collectAsState()
    val rotation by settings.readerRotation.collectAsState()
    val crop by settings.cropBorders.collectAsState()
    // página atual por capítulo (só nesta sessão): mantém a posição ao trocar de modo ou recarregar
    val pageMemo = remember { HashMap<String, Pair<Int, Float>>() }
    // última vez que a pessoa mexeu no leitor (para o tempo de leitura das estatísticas)
    val lastActive = remember { longArrayOf(android.os.SystemClock.elapsedRealtime()) }
    val touch = { lastActive[0] = android.os.SystemClock.elapsedRealtime() }

    // Tela ligada (opcional) + brilho próprio + modo imersivo
    val view = LocalView.current
    val activity = remember(view) { view.context.findActivity() }
    val originalOrientation = remember { activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    val keepOn by settings.readerKeepOn.collectAsState()
    val brightness by settings.readerBrightness.collectAsState()
    var autoPlay by remember { mutableStateOf(false) }
    LaunchedEffect(keepOn, autoPlay) { view.keepScreenOn = keepOn || autoPlay }
    LaunchedEffect(brightness) {
        activity?.window?.let { w ->
            w.attributes = w.attributes.also {
                it.screenBrightness = if (brightness < 0f) android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                else brightness.coerceIn(0.01f, 1f)
            }
        }
    }
    DisposableEffect(Unit) {
        app.images.trimPageCache()
        onDispose {
            view.keepScreenOn = false
            activity?.let { act ->
                act.window.attributes = act.window.attributes.also {
                    it.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
                WindowCompat.getInsetsController(act.window, view).show(WindowInsetsCompat.Type.systemBars())
                act.requestedOrientation = originalOrientation
            }
        }
    }
    LaunchedEffect(rotation) {
        activity?.requestedOrientation = when (rotation) {
            1 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> originalOrientation
        }
    }
    LaunchedEffect(showUi) {
        activity?.let { act ->
            val c = WindowCompat.getInsetsController(act.window, view)
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (showUi) c.show(WindowInsetsCompat.Type.systemBars()) else c.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    // abre com as barras visíveis e some sozinho (modo imersivo) após alguns segundos
    LaunchedEffect(chapterUrl) {
        showUi = true
        delay(3000)
        showUi = false
    }

    var chaptersError by remember { mutableStateOf<Throwable?>(null) }
    val chapters by produceState(ChapterCache.map[manga.key] ?: emptyList(), manga.key, reloadKey) {
        if (value.isEmpty()) value = ChapterCache.load(manga.key)
        // cache vazio ou velho demais (não tem o capítulo pedido): busca na fonte
        if (value.isEmpty() || value.none { it.url == chapterUrl }) {
            chaptersError = null
            var fromNetwork = false
            value = try {
                withContext(Dispatchers.IO) {
                    val sm = SManga.create().apply { url = manga.url; title = manga.title }
                    com.rungo.manhwa.data.filterChaptersByLang(com.rungo.manhwa.data.SourceCalls.mangaUpdate(source, sm, false, true).chapters, App.instance.settings.langs.value)
                }.also { fromNetwork = true }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                android.util.Log.w("KomiReader", "capítulos falharam: ${source.name} ${manga.url}", e)
                // sem internet: segue com os capítulos baixados, se o pedido estiver entre eles
                app.downloads.chaptersOf(manga.key).takeIf { dl -> dl.any { it.url == chapterUrl } }
                    ?: run { chaptersError = e; emptyList() }
            }
            if (value.isNotEmpty() && fromNetwork) {
                ChapterCache.map[manga.key] = value
                val list = value
                withContext(Dispatchers.IO) { com.rungo.manhwa.data.MetaCache.put(manga.key, null, list, manga.title, manga.url) }
            }
        }
    }

    val load by produceState<ChapterLoad>(ChapterLoad.Loading, chapterUrl, chapters, reloadKey, chaptersError) {
        value = ChapterLoad.Loading
        val ch = chapters.firstOrNull { it.url == chapterUrl } ?: if (chapters.isEmpty()) {
            chaptersError?.let { value = ChapterLoad.Err(it) }
            return@produceState
        } else {
            value = ChapterLoad.Err(IllegalStateException("Capítulo não encontrado"))
            return@produceState
        }
        value = try {
            val ck = "${source.id}|${ch.url}"
            // lista de páginas já preparada (pré-carregamento do próximo capítulo)? usa na hora
            val pages = app.downloads.localPages(manga, ch.url)
                ?: com.rungo.manhwa.data.MetaCache.pages(ck)
                ?: withContext(Dispatchers.IO) { source.getPageList(ch) }.also {
                    if (it.isNotEmpty()) com.rungo.manhwa.data.MetaCache.putPages(ck, it)
                }
            if (pages.isEmpty()) ChapterLoad.Err(IllegalStateException("Capítulo sem páginas")) else ChapterLoad.Ok(ch, pages)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            android.util.Log.w("KomiReader", "getPageList falhou: ${source.name} ${ch.url}", e)
            ChapterLoad.Err(e)
        }
    }

    // Tempo de leitura: soma só com o leitor na frente, capítulo aberto e alguém mexendo (até 2 min parado)
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(manga.key) {
        var last = android.os.SystemClock.elapsedRealtime()
        fun tick() {
            val now = android.os.SystemClock.elapsedRealtime()
            val dt = ((now - last) / 1000).coerceIn(0, 30)
            last = now
            val active = autoPlay || now - lastActive[0] < 120_000
            if (active && load is ChapterLoad.Ok && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                com.rungo.manhwa.data.Stats.addTime(manga, dt)
            }
        }
        try {
            while (true) { delay(15_000); tick() }
        } finally {
            tick()
        }
    }

    val index = chapters.indexOfFirst { it.url == chapterUrl }
    val nextChapter = if (index > 0) chapters[index - 1] else null // lista vem do mais novo pro mais antigo
    val prevChapter = if (index >= 0 && index < chapters.lastIndex) chapters[index + 1] else null
    val chapterName = chapters.getOrNull(index)?.name ?: ""
    val openWeb: (() -> Unit)? = (source as? HttpSource)?.let { h ->
        {
            val url = runCatching { h.getChapterUrl(chapters[index]) }.getOrDefault(h.baseUrl)
            nav.push(Screen.Web(url, source.id))
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when (val l = load) {
            ChapterLoad.Loading -> LoadingBox()
            is ChapterLoad.Err -> ErrorBox(l.e.friendly(), onRetry = { reloadKey++ }, onWebView = openWeb)
            // A chave é o capítulo CARREGADO (l.chapter.url), não o pedido (chapterUrl): ao trocar de
            // capítulo com as páginas já pré-carregadas, o estado pula direto de Ok(antigo) para Ok(novo)
            // sem passar por Loading; com chapterUrl na chave o leitor nascia com as páginas do capítulo
            // antigo e não era recriado, ficando com a contagem de páginas velha (não avançava a página).
            is ChapterLoad.Ok -> key(l.chapter.url, reloadKey, mode) {
                ChapterReader(
                    source = source,
                    manga = manga,
                    chapter = l.chapter,
                    pages = l.pages,
                    mode = mode,
                    pageAnim = pageAnim,
                    rotation = rotation,
                    crop = crop,
                    initialPage = pageMemo[l.chapter.url],
                    onPageChanged = { p, off -> pageMemo[l.chapter.url] = p to off; touch() },
                    nextChapter = nextChapter,
                    prevChapter = prevChapter,
                    showUi = showUi,
                    chapterName = chapterName,
                    onToggleUi = { showUi = !showUi; touch() },
                    onHideUi = { showUi = false },
                    onNext = {
                        // avançar para o próximo capítulo conta o atual como lido
                        countChapterRead(manga, chapterUrl, isLatest = nextChapter == null)
                        nextChapter?.let { pageMemo.clear(); chapterUrl = it.url }
                    },
                    onPrev = { prevChapter?.let { pageMemo.clear(); chapterUrl = it.url } },
                    onBack = { nav.pop() },
                    onOpenWeb = openWeb,
                    onReload = {
                        app.images.clearChapter("${source.id}|${l.chapter.url}", l.pages.size)
                        com.rungo.manhwa.data.MetaCache.dropPages("${source.id}|${l.chapter.url}")
                        reloadKey++
                    },
                    onDetails = {
                        val prev = nav.stack.getOrNull(nav.stack.size - 2)
                        if (prev is Screen.Detail && prev.manga.key == manga.key) nav.pop() else nav.push(Screen.Detail(manga))
                    },
                    autoPlay = autoPlay,
                    onAutoPlay = { autoPlay = it; if (it) showUi = false },
                )
            }
        }
        StreakCelebration(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp))
        if (load !is ChapterLoad.Ok) {
            IconButton(onClick = { nav.pop() }, modifier = Modifier.statusBarsPadding()) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", tint = Color.White)
            }
        }
    }
}

/**
 * Marca o capítulo como lido e, se for a primeira vez, conta nas estatísticas
 * (reler um capítulo já lido não conta de novo).
 */
private fun countChapterRead(manga: MangaRef, chapterUrl: String, isLatest: Boolean) {
    val lib = App.instance.library
    if (chapterUrl !in lib.readState(manga).read) com.rungo.manhwa.data.Stats.chapterRead(manga, isLatest)
    lib.markRead(manga, chapterUrl)
}

/** Largura máxima da página no leitor (tablets e celular deitado). */
private val READER_MAX_WIDTH = 760.dp

@Composable
private fun ChapterReader(
    source: CatalogueSource,
    manga: MangaRef,
    chapter: SChapter,
    pages: List<Page>,
    mode: Int,
    pageAnim: Int,
    rotation: Int,
    crop: Boolean,
    initialPage: Pair<Int, Float>?,
    onPageChanged: (Int, Float) -> Unit,
    nextChapter: SChapter?,
    prevChapter: SChapter?,
    showUi: Boolean,
    chapterName: String,
    onToggleUi: () -> Unit,
    onHideUi: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onBack: () -> Unit,
    onOpenWeb: (() -> Unit)?,
    onReload: () -> Unit,
    onDetails: () -> Unit,
    autoPlay: Boolean,
    onAutoPlay: (Boolean) -> Unit,
) {
    val app = App.instance
    val lib = app.library
    val settings = app.settings
    val chapterKey = "${source.id}|${chapter.url}"
    val saved = remember { lib.readState(manga) }
    // retoma onde parou (página + ponto dentro dela), a menos que o capítulo já esteja lido (aí abre do começo)
    val resume: Pair<Int, Float> = initialPage?.let { it.first.coerceIn(0, pages.lastIndex) to it.second }
        ?: if (saved.lastChapterUrl == chapter.url && chapter.url !in saved.read) {
            saved.lastPage.coerceIn(0, pages.lastIndex) to saved.lastOffset
        } else {
            0 to 0f
        }
    val startIndex = resume.first
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    // Os dois modos ficam vivos só um por vez; o estado de cada um nasce na página atual.
    val list = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
    val pager = rememberPagerState(initialPage = startIndex) { pages.size + 1 } // +1 = página "Fim do capítulo"
    val curlPager = rememberPageCurlState(initialPage = startIndex) { pages.size + 1 }
    val paged = mode == MODE_PAGED
    val useCurl = paged && pageAnim == PAGE_ANIM_CURL

    // Mantém a página sincronizada se o usuário trocar a animação (Folhear <-> Deslizar) nos ajustes
    var prevUseCurl by remember { mutableStateOf(useCurl) }
    LaunchedEffect(useCurl) {
        if (useCurl != prevUseCurl) {
            if (useCurl) curlPager.scrollToPage(pager.currentPage) else pager.scrollToPage(curlPager.currentPage)
            prevUseCurl = useCurl
        }
    }

    fun pagedCurrent(): Int = if (useCurl) curlPager.currentPage else pager.currentPage

    /** Página atual (0-based, limitada às páginas reais) e a última visível (para a regra de "lido"). */
    fun currentPage(): Int = (if (paged) pagedCurrent() else list.firstVisibleItemIndex).coerceIn(0, pages.lastIndex)
    fun lastVisible(): Int = if (paged) pagedCurrent() else list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
    fun seek(i: Int) {
        scope.launch {
            when {
                useCurl -> curlPager.scrollToPage(i)
                paged -> pager.scrollToPage(i)
                else -> list.scrollToItem(i)
            }
        }
    }

    // Rolagem vertical de cada página no modo paginado (para salvar/voltar ao ponto exato)
    val pageScroll = remember { HashMap<Int, androidx.compose.foundation.ScrollState>() }
    fun scrollOf(p: Int) = pageScroll.getOrPut(p) { androidx.compose.foundation.ScrollState(0) }
    // páginas cuja imagem já carregou (antes disso a altura é a do "carregando", não a real)
    val loaded = remember { androidx.compose.runtime.mutableStateMapOf<Int, Boolean>() }

    /** Quanto da página atual já passou do topo da tela (0..1). */
    fun currentOffset(): Float {
        val f = if (paged) {
            val sc = pageScroll[pagedCurrent()]
            if (sc == null || sc.maxValue <= 0 || sc.maxValue == Int.MAX_VALUE) 0f else sc.value.toFloat() / sc.maxValue
        } else {
            val info = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == list.firstVisibleItemIndex }
            if (info == null || info.size <= 0) 0f else list.firstVisibleItemScrollOffset.toFloat() / info.size
        }
        return (f.coerceIn(0f, 1f) * 1000f).roundToInt() / 1000f
    }

    // Volta ao ponto exato dentro da página assim que a imagem dela carregar (antes não se sabe a altura)
    var restored by remember { mutableStateOf(resume.second <= 0.001f) }
    LaunchedEffect(Unit) {
        if (restored) return@LaunchedEffect
        try {
            kotlinx.coroutines.withTimeoutOrNull(20_000) {
                snapshotFlow { loaded[startIndex] == true }.first { it }
                androidx.compose.runtime.withFrameNanos { }
                androidx.compose.runtime.withFrameNanos { }
                if (currentPage() != startIndex) return@withTimeoutOrNull // o leitor já saiu dessa página
                if (paged) {
                    val sc = scrollOf(startIndex)
                    snapshotFlow { sc.maxValue }.first { it in 1 until Int.MAX_VALUE }
                    if (sc.value == 0) sc.scrollTo((resume.second * sc.maxValue).roundToInt())
                } else {
                    val size = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == startIndex }?.size
                    if (size != null && list.firstVisibleItemScrollOffset == 0) {
                        list.scrollToItem(startIndex, (resume.second * size).roundToInt())
                    }
                }
            }
        } finally {
            restored = true
        }
    }

    // Progresso salvo (página na hora; ponto dentro da página quando a rolagem para) + posição para trocar de modo
    LaunchedEffect(chapter.url, paged) {
        var lastSaved = -1
        snapshotFlow { Triple(restored, currentPage(), currentOffset()) }.distinctUntilChanged().collectLatest { (ok, i, off) ->
            if (!ok) return@collectLatest // não sobrescreve o ponto salvo antes de voltar a ele
            if (i == lastSaved) delay(400)
            lastSaved = i
            lib.setProgress(manga, chapter.url, chapter.name, i, off)
            onPageChanged(i, off)
        }
    }
    // ao sair do leitor/capítulo: grava o ponto exato (a gravação adiada acima pode não ter rodado)
    DisposableEffect(chapter.url, paged) {
        onDispose {
            if (restored) {
                val i = currentPage()
                val off = currentOffset()
                lib.setProgress(manga, chapter.url, chapter.name, i, off)
                onPageChanged(i, off)
            }
        }
    }
    // Lido = chegou ao fim ou passou de ~85% das páginas
    LaunchedEffect(chapter.url, paged) {
        snapshotFlow { lastVisible() }.distinctUntilChanged().collect { last ->
            if (last >= pages.lastIndex || (pages.size >= 6 && last >= (pages.size * 0.85).toInt())) {
                countChapterRead(manga, chapter.url, isLatest = nextChapter == null)
            }
        }
    }
    // Pré-carrega as próximas páginas
    val prefetched = remember { HashSet<Int>() }
    LaunchedEffect(chapter.url, paged) {
        snapshotFlow { currentPage() }.distinctUntilChanged().collect { first ->
            for (i in first..minOf(first + 4, pages.lastIndex)) {
                if (prefetched.add(i)) {
                    launch(Dispatchers.IO) { runCatching { app.images.downloadPage(source, pages[i], chapterKey) } }
                }
            }
        }
    }
    // Perto do fim, já deixa o próximo capítulo pronto: lista de páginas + primeiras imagens
    LaunchedEffect(chapter.url, nextChapter?.url) {
        val next = nextChapter ?: return@LaunchedEffect
        snapshotFlow { lastVisible() >= (pages.size * 0.7f).toInt() }.first { it }
        val nk = "${source.id}|${next.url}"
        runCatching {
            val nextPages = app.downloads.localPages(manga, next.url)
                ?: com.rungo.manhwa.data.MetaCache.pages(nk)
                ?: withContext(Dispatchers.IO) { source.getPageList(next) }.also {
                    if (it.isNotEmpty()) com.rungo.manhwa.data.MetaCache.putPages(nk, it)
                }
            nextPages.take(3).forEach { p ->
                launch(Dispatchers.IO) { runCatching { app.images.downloadPage(source, p, nk) } }
            }
        }
    }
    // Leitura imersiva: arrastar a página esconde as barras (no PageCurl isso vem via onDragStart)
    LaunchedEffect(paged, useCurl) {
        if (useCurl) return@LaunchedEffect
        val interactions = if (paged) pager.interactionSource.interactions else list.interactionSource.interactions
        interactions.collect { if (it is DragInteraction.Start) onHideUi() }
    }

    // Rolagem automática: webtoon desce sozinho (o dedo pausa enquanto arrasta);
    // paginado vira a página a cada alguns segundos. Para no fim do capítulo.
    val autoSpeed by settings.readerAutoSpeed.collectAsState()
    val autoDensity = LocalDensity.current.density
    LaunchedEffect(autoPlay, paged, useCurl, pageAnim, autoSpeed) {
        if (!autoPlay) return@LaunchedEffect
        if (paged) {
            while (true) {
                delay((12 - autoSpeed) * 700L)
                if (useCurl) {
                    if (curlPager.currentPage >= pages.size) break
                    curlPager.animateScrollToPage(curlPager.currentPage + 1)
                } else {
                    if (pager.currentPage >= pages.size) break
                    if (pageAnim == PAGE_ANIM_NONE) pager.scrollToPage(pager.currentPage + 1)
                    else pager.animateScrollToPage(pager.currentPage + 1)
                }
            }
        } else {
            val pxPerSec = autoSpeed * 45f * autoDensity
            var last = androidx.compose.runtime.withFrameNanos { it }
            while (true) {
                val now = androidx.compose.runtime.withFrameNanos { it }
                val dt = ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
                last = now
                try {
                    list.scrollBy(pxPerSec * dt)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    // o usuário arrastou: espera soltar e continua de onde ele deixou
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    snapshotFlow { list.isScrollInProgress }.first { !it }
                    last = androidx.compose.runtime.withFrameNanos { it }
                }
                if (!list.canScrollForward) break
            }
        }
        onAutoPlay(false)
    }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(pagedCurrent(), paged) {
        scale = 1f
        offsetX = 0f
        offsetY = 0f
    }

    var showSettings by remember { mutableStateOf(false) }
    if (showSettings) ReaderSettingsSheet(onDismiss = { showSettings = false })

    // Aviso curto ao trocar modo / rotação / corte
    var toast by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var toastSeq by remember { mutableIntStateOf(0) }
    fun say(msg: String) {
        toastSeq++
        toast = msg to toastSeq
    }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(1800)
            toast = null
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        // Tablet / tela deitada: a página não estica além de [READER_MAX_WIDTH]; sobra vira margem preta
        // (a rolagem e os toques continuam valendo na tela toda).
        val side = ((maxWidth - READER_MAX_WIDTH) / 2).coerceAtLeast(0.dp)
        val widthPx = with(density) { (maxWidth - side * 2).roundToPx() }
        val fullWidthPx = with(density) { maxWidth.roundToPx() }
        val maxOffsetX = (fullWidthPx * (scale - 1f)) / 2f
        val heightPx = with(density) { maxHeight.toPx() }
        val maxOffsetY = (heightPx * (scale - 1f)) / 2f

        // Pinça para zoom (2 dedos). Com zoom: no webtoon 1 dedo arrasta para os lados;
        // no paginado 1 dedo move a página em qualquer direção (e não vira a página).
        val zoomModifier = Modifier
            .pointerInput(paged) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val mx = (size.width * (scale - 1f)) / 2f
                        val my = (size.height * (scale - 1f)) / 2f
                        if (event.changes.size >= 2) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, 3f)
                            val pan = event.calculatePan()
                            offsetX = (offsetX + pan.x).coerceIn(-mx, mx)
                            if (paged) offsetY = (offsetY + pan.y).coerceIn(-my, my)
                            event.changes.forEach { it.consume() }
                        } else if (scale > 1f) {
                            val pan = event.calculatePan()
                            offsetX = (offsetX + pan.x).coerceIn(-mx, mx)
                            if (paged) {
                                offsetY = (offsetY + pan.y).coerceIn(-my, my)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    if (scale < 1.05f) {
                        scale = 1f
                        offsetX = 0f
                        offsetY = 0f
                    }
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offsetX.coerceIn(-maxOffsetX, maxOffsetX)
                translationY = if (paged) offsetY.coerceIn(-maxOffsetY, maxOffsetY) else 0f
            }

        val endOfChapter: @Composable () -> Unit = {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Fim de: ${chapter.name}", color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMediumEmphasized)
                ChapterRecap()
                if (nextChapter != null && !paged) {
                    Text(
                        "Continue arrastando para o próximo capítulo",
                        color = Color.Gray,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                } else if (nextChapter != null) {
                    Button(
                        onClick = onNext,
                        modifier = Modifier.padding(top = 16.dp).heightIn(min = 56.dp),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(SkipNextIcon, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Próximo: ${nextChapter.name}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(androidx.compose.material.icons.Icons.Default.CheckCircle, null, tint = Color.LightGray, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Você está em dia!", color = Color.LightGray)
                    }
                    OutlinedButton(onClick = onBack, modifier = Modifier.padding(top = 12.dp)) { Text("Voltar") }
                }
            }
        }

        // ---------- Puxar além do fim/começo para trocar de capítulo (webtoon) ----------
        // No fim, arrastar mais para baixo e segurar abre o próximo; no topo, arrastar para cima abre o anterior.
        // overPull > 0: puxando além do fim; < 0: puxando além do topo.
        val armPx = with(density) { 88.dp.toPx() }
        val maxPullPx = with(density) { 150.dp.toPx() }
        var overPull by remember(chapter.url) { mutableFloatStateOf(0f) }
        val hold = remember(chapter.url) { androidx.compose.animation.core.Animatable(0f) }
        val armedDir = when {
            overPull >= armPx -> 1
            overPull <= -armPx -> -1
            else -> 0
        }
        val pullChapters = remember(chapter.url, nextChapter, prevChapter) {
            object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
                    // dedo voltando enquanto puxa: desfaz o puxão antes de rolar a lista
                    if (overPull > 0f && available.y > 0f) {
                        val used = minOf(available.y, overPull)
                        overPull -= used
                        return Offset(0f, used)
                    }
                    if (overPull < 0f && available.y < 0f) {
                        val used = maxOf(available.y, overPull)
                        overPull -= used
                        return Offset(0f, used)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
                    if (source != androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput) return Offset.Zero
                    // sobra de rolagem = a lista já chegou ao fim (y < 0) ou ao topo (y > 0)
                    if (available.y < 0f && nextChapter != null) {
                        overPull = (overPull - available.y * 0.5f).coerceAtMost(maxPullPx)
                        return Offset(0f, available.y)
                    }
                    if (available.y > 0f && prevChapter != null) {
                        overPull = (overPull - available.y * 0.5f).coerceAtLeast(-maxPullPx)
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                    // soltou o dedo: cancela
                    if (overPull != 0f) {
                        overPull = 0f
                        return available
                    }
                    return androidx.compose.ui.unit.Velocity.Zero
                }
            }
        }
        LaunchedEffect(armedDir) {
            if (armedDir != 0) {
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                hold.animateTo(1f, androidx.compose.animation.core.tween(1000, easing = androidx.compose.animation.core.LinearEasing))
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                overPull = 0f
                if (armedDir > 0) onNext() else onPrev()
            } else {
                hold.snapTo(0f)
            }
        }

        if (!paged) {
            LazyColumn(
                state = list,
                contentPadding = PaddingValues(horizontal = side),
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(pullChapters)
                    .graphicsLayer { translationY = -overPull }
                    .then(zoomModifier)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onToggleUi() },
            ) {
                itemsIndexed(pages, key = { i, _ -> i }) { i, page ->
                    PageView(source, page, chapterKey, widthPx, crop, onLoaded = { loaded[i] = true })
                }
                item { endOfChapter() }
            }
        } else if (useCurl) {
            PageCurlPager(
                state = curlPager,
                userScrollEnabled = scale <= 1.01f,
                onDragStart = onHideUi,
                onTap = { pos, width ->
                    val third = width / 3f
                    val at = curlPager.targetPage
                    val normY = ((pos.y / heightPx.coerceAtLeast(1f)) * 2f - 1f).coerceIn(-0.75f, 0.75f)
                    val tapTilt = if (kotlin.math.abs(normY) < 0.22f) 0.36f else normY
                    when {
                        pos.x < third && at > 0 -> scope.launch { curlPager.animateScrollToPage(at - 1, tapTilt) }
                        pos.x > third * 2f && at < pages.size -> scope.launch { curlPager.animateScrollToPage(at + 1, tapTilt) }
                        else -> onToggleUi()
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .then(zoomModifier),
            ) { p ->
                Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                    Column(Modifier.fillMaxWidth().verticalScroll(scrollOf(p)).padding(horizontal = side)) {
                        if (p < pages.size) PageView(source, pages[p], chapterKey, widthPx, crop, onLoaded = { loaded[p] = true }) else endOfChapter()
                    }
                }
            }
        } else {
            HorizontalPager(
                state = pager,
                beyondViewportPageCount = 1,
                key = { it },
                modifier = Modifier
                    .fillMaxSize()
                    .then(zoomModifier)
                    .pointerInput(pages.size, pageAnim) {
                        // toque: terço esquerdo volta, terço direito avança, centro mostra/esconde as barras
                        // (targetPage: toques rápidos seguidos somam, em vez de repetir a mesma página)
                        detectTapGestures { pos ->
                            val third = size.width / 3f
                            val at = pager.targetPage
                            when {
                                pos.x < third && at > 0 -> scope.launch {
                                    if (pageAnim == PAGE_ANIM_NONE) pager.scrollToPage(at - 1) else pager.animateScrollToPage(at - 1)
                                }
                                pos.x > third * 2 && at < pages.size -> scope.launch {
                                    if (pageAnim == PAGE_ANIM_NONE) pager.scrollToPage(at + 1) else pager.animateScrollToPage(at + 1)
                                }
                                else -> onToggleUi()
                            }
                        }
                    },
            ) { p ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(Modifier.fillMaxWidth().verticalScroll(scrollOf(p)).padding(horizontal = side)) {
                        if (p < pages.size) PageView(source, pages[p], chapterKey, widthPx, crop, onLoaded = { loaded[p] = true }) else endOfChapter()
                    }
                }
            }
        }

        // indicador do puxão: fica na faixa preta que abre entre a página e a borda da tela
        val pullTarget = if (overPull > 0f) nextChapter else if (overPull < 0f) prevChapter else null
        if (!paged && pullTarget != null) {
            val toNext = overPull > 0f
            val gap = with(density) { kotlin.math.abs(overPull).toDp() }
            Box(
                Modifier
                    .align(if (toNext) Alignment.BottomCenter else Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(gap)
                    .clipToBounds()
                    .graphicsLayer { alpha = (kotlin.math.abs(overPull) / armPx).coerceIn(0f, 1f) },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.wrapContentHeight(unbounded = true)) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularWavyProgressIndicator(
                            progress = { if (armedDir != 0) hold.value else (kotlin.math.abs(overPull) / armPx).coerceIn(0f, 1f) * 0.15f },
                            modifier = Modifier.size(40.dp),
                        )
                        Icon(if (toNext) SkipNextIcon else SkipPreviousIcon, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Text(
                        if (armedDir != 0) "Segure…" else if (toNext) "Próximo: ${pullTarget.name}" else "Anterior: ${pullTarget.name}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp),
                    )
                }
            }
        }

        // ---------- Filtro de luz azul (tom âmbar por cima das páginas; não bloqueia toques) ----------
        val filter by settings.readerFilter.collectAsState()
        if (filter > 0f) {
            Box(Modifier.fillMaxSize().background(Color(0xFFFF8A00).copy(alpha = 0.08f + filter * 0.32f)))
        }

        // ---------- Barra superior: voltar, título/capítulo, menu ----------
        AnimatedVisibility(
            showUi,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(BarColor)
                    .statusBarsPadding()
                    .height(64.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                Column(Modifier.weight(1f).padding(start = 4.dp, end = 8.dp)) {
                    Text(manga.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (chapterName.isNotBlank()) {
                        Text(
                            chapterName,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box {
                    var menu by remember { mutableStateOf(false) }
                    IconButton(onClick = { menu = true }) { Icon(MoreVertIcon, "Mais opções") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (onOpenWeb != null) {
                            DropdownMenuItem(
                                text = { Text("Abrir no navegador") },
                                leadingIcon = { Icon(OpenInBrowserIcon, null) },
                                onClick = { menu = false; onOpenWeb() },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Recarregar capítulo") },
                            leadingIcon = { Icon(RefreshIcon, null) },
                            onClick = { menu = false; onReload() },
                        )
                        DropdownMenuItem(
                            text = { Text("Detalhes da obra") },
                            leadingIcon = { Icon(InfoIcon, null) },
                            onClick = { menu = false; onDetails() },
                        )
                    }
                }
            }
        }

        // ---------- Lateral direita: capítulo anterior, slider vertical de páginas, próximo capítulo ----------
        val sliderHeight = (maxHeight - 380.dp).coerceIn(96.dp, 340.dp)
        AnimatedVisibility(
            showUi,
            enter = fadeIn() + slideInHorizontally { it },
            exit = fadeOut() + slideOutHorizontally { it },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 8.dp, bottom = 64.dp + 20.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                RoundBarButton(ChapterPrevIcon, "Capítulo anterior", enabled = prevChapter != null) {
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onPrev()
                }
                Spacer(Modifier.height(8.dp))
                val current by remember { androidx.compose.runtime.derivedStateOf { currentPage() } }
                VerticalPageSlider(
                    current = current,
                    total = pages.size,
                    height = sliderHeight,
                    onSeek = { seek(it) },
                    onTick = { haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) },
                )
                Spacer(Modifier.height(8.dp))
                RoundBarButton(ChapterNextIcon, "Próximo capítulo", enabled = nextChapter != null) {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    onNext()
                }
            }
        }

        // ---------- Aviso (modo / rotação / corte) ----------
        AnimatedVisibility(
            toast != null,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 64.dp + 20.dp),
        ) {
            var last by remember { mutableStateOf("") }
            toast?.let { last = it.first }
            Text(
                last,
                color = MaterialTheme.colorScheme.inverseOnSurface,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.inverseSurface)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            )
        }

        // ---------- Barra inferior: modo de leitura, rotação, cortar bordas ----------
        AnimatedVisibility(
            showUi,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(BarColor)
                    .navigationBarsPadding()
                    .height(64.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {
                    val m = if (paged) MODE_WEBTOON else MODE_PAGED
                    settings.setReaderMode(m)
                    haptic.performHapticFeedback(HapticFeedbackType.ToggleOn)
                    say(if (m == MODE_PAGED) "Modo: Paginado (horizontal)" else "Modo: Webtoon (contínuo)")
                }) {
                    Icon(if (paged) PagedModeIcon else WebtoonModeIcon, "Modo de leitura")
                }
                IconButton(onClick = {
                    val r = (rotation + 1) % 3
                    settings.setReaderRotation(r)
                    haptic.performHapticFeedback(HapticFeedbackType.ToggleOn)
                    say("Rotação: " + listOf("Livre", "Retrato", "Paisagem")[r])
                }) {
                    Icon(
                        when (rotation) {
                            1 -> RotationPortraitIcon
                            2 -> RotationLandscapeIcon
                            else -> RotationFreeIcon
                        },
                        "Rotação",
                        tint = if (rotation != 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.ToggleOn)
                    onAutoPlay(!autoPlay)
                    if (!autoPlay) say("Rolagem automática: toque de novo para parar")
                }) {
                    Icon(
                        if (autoPlay) PauseIcon else AutoScrollIcon,
                        if (autoPlay) "Parar rolagem automática" else "Rolagem automática",
                        tint = if (autoPlay) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(onClick = { showSettings = true }) { Icon(TuneIcon, "Ajustes de leitura") }
                IconButton(onClick = {
                    settings.setCropBorders(!crop)
                    haptic.performHapticFeedback(if (crop) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                    say(if (!crop) "Cortar bordas: ligado" else "Cortar bordas: desligado")
                }) {
                    Icon(
                        if (crop) CropIcon else CropOffIcon,
                        "Cortar bordas",
                        tint = if (crop) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun RoundBarButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(BarColor)
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.38f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, modifier = Modifier.size(22.dp))
    }
}

/**
 * Slider vertical de páginas (estilo Mihon): página atual em cima, total embaixo,
 * marcas por página e trecho percorrido na cor primária. Tocar/arrastar vai para a página.
 */
@Composable
private fun VerticalPageSlider(current: Int, total: Int, height: Dp, onSeek: (Int) -> Unit, onTick: () -> Unit) {
    var dragIndex by remember { mutableStateOf<Int?>(null) }
    val shown = (dragIndex ?: current).coerceIn(0, (total - 1).coerceAtLeast(0))
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    Column(
        Modifier
            .width(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(BarColor)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("${shown + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(10.dp))
        Canvas(
            Modifier
                .width(56.dp)
                .height(height)
                .pointerInput(total) {
                    fun indexAt(y: Float): Int {
                        if (total <= 1) return 0
                        val f = (y / size.height).coerceIn(0f, 1f)
                        return Math.round(f * (total - 1))
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        var idx = indexAt(down.position.y)
                        dragIndex = idx
                        onSeek(idx)
                        do {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull() ?: break
                            if (ch.pressed) {
                                ch.consume()
                                val n = indexAt(ch.position.y)
                                if (n != idx) {
                                    idx = n
                                    dragIndex = n
                                    onTick()
                                    onSeek(n)
                                }
                            }
                        } while (ev.changes.any { it.pressed })
                        dragIndex = null
                    }
                },
        ) {
            val trackW = 14.dp.toPx()
            val x0 = (size.width - trackW) / 2f
            val h = size.height
            val f = if (total <= 1) 1f else shown.toFloat() / (total - 1)
            val y = f * h
            val gap = 6.dp.toPx()
            val radius = CornerRadius(trackW / 2f)
            // trecho percorrido
            if (y - gap > 0f) {
                drawRoundRect(primary, Offset(x0, 0f), Size(trackW, y - gap), radius)
            }
            // trecho restante
            if (y + gap < h) {
                drawRoundRect(Color.White.copy(alpha = 0.14f), Offset(x0, y + gap), Size(trackW, h - y - gap), radius)
            }
            // marcas por página (só quando cabem)
            if (total > 1) {
                val step = h / (total - 1)
                if (step >= 5.dp.toPx()) {
                    for (i in 0 until total) {
                        val ty = i * step
                        if (kotlin.math.abs(ty - y) < gap + 2.dp.toPx()) continue
                        val inside = ty in 3.dp.toPx()..(h - 3.dp.toPx())
                        if (!inside) continue
                        drawCircle(
                            if (ty < y) onPrimary.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.55f),
                            radius = 2.dp.toPx(),
                            center = Offset(size.width / 2f, ty),
                        )
                    }
                }
            }
            // indicador (linha mais larga que a trilha)
            val thumbW = 44.dp.toPx()
            drawRoundRect(
                primary,
                Offset((size.width - thumbW) / 2f, y - 2.dp.toPx()),
                Size(thumbW, 4.dp.toPx()),
                CornerRadius(2.dp.toPx()),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text("$total", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun PageView(source: CatalogueSource, page: Page, chapterKey: String, widthPx: Int, crop: Boolean, onLoaded: () -> Unit = {}) {
    val images = App.instance.images
    var retry by remember(chapterKey, page) { mutableIntStateOf(0) }
    // chapterKey/page na chave: a página N de outro capítulo é outra imagem, mesmo com o mesmo índice
    val result by produceState<PageResult>(PageResult.Loading, chapterKey, page, retry, crop) {
        value = PageResult.Loading
        value = try {
            val file = images.downloadPage(source, page, chapterKey)
            val strips = images.decodeStrip(file, widthPx, crop)
            if (strips.isEmpty()) PageResult.Err(IllegalStateException("Não foi possível decodificar a imagem")) else PageResult.Ok(strips)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            PageResult.Err(e)
        }
    }
    when (val r = result) {
        PageResult.Loading -> {
            val progress by page.progressFlow.collectAsState()
            Box(Modifier.fillMaxWidth().aspectRatio(0.7f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (progress in 1..99) {
                        CircularWavyProgressIndicator(progress = { progress / 100f })
                    } else {
                        LoadingIndicator()
                    }
                    Text(
                        "${page.number}" + if (progress in 1..99) " • $progress%" else "",
                        color = Color.Gray,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
        is PageResult.Err -> Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                Text("Página ${page.number}: ${r.e.friendly()}", color = Color.LightGray, textAlign = TextAlign.Center)
                TextButton(onClick = { retry++ }) { Text("Tentar de novo") }
            }
        }
        is PageResult.Ok -> Column {
            LaunchedEffect(r) { onLoaded() }
            r.strips.forEach { bmp ->
                Image(
                    bitmap = bmp,
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height.coerceAtLeast(1)),
                )
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Ajustes de leitura: brilho, filtro de luz azul, tela ligada e velocidade da rolagem automática. */
@Composable
private fun ReaderSettingsSheet(onDismiss: () -> Unit) {
    val settings = App.instance.settings
    val brightness by settings.readerBrightness.collectAsState()
    val filter by settings.readerFilter.collectAsState()
    val keepOn by settings.readerKeepOn.collectAsState()
    val speed by settings.readerAutoSpeed.collectAsState()
    val pageAnim by settings.pageAnim.collectAsState()
    val sheet = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
        ) {
            Text("Ajustes de leitura", style = MaterialTheme.typography.headlineSmallEmphasized)
            Spacer(Modifier.height(16.dp))

            val animLabels = listOf("Folhear", "Deslizar", "Nenhuma")
            SettingHeader(BookOpenIcon, "Animação de página", animLabels.getOrElse(pageAnim) { "Folhear" })
            Spacer(Modifier.height(8.dp))
            ConnectedToggleGroup(
                options = animLabels,
                selected = pageAnim.coerceIn(0, 2),
                onSelect = { settings.setPageAnim(it) },
            )
            Spacer(Modifier.height(16.dp))

            SettingHeader(BrightnessIcon, "Brilho", if (brightness < 0f) "Do sistema" else "${(brightness * 100).roundToInt()}%")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Usar o do sistema", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(
                    checked = brightness < 0f,
                    onCheckedChange = { settings.setReaderBrightness(if (it) -1f else 0.5f) },
                )
            }
            androidx.compose.material3.Slider(
                value = if (brightness < 0f) 0.5f else brightness,
                onValueChange = { settings.setReaderBrightness(it.coerceIn(0.01f, 1f)) },
                valueRange = 0.01f..1f,
                enabled = brightness >= 0f,
            )
            Spacer(Modifier.height(12.dp))

            SettingHeader(NightIcon, "Filtro de luz azul", if (filter <= 0f) "Desligado" else "${(filter * 100).roundToInt()}%")
            androidx.compose.material3.Slider(
                value = filter,
                onValueChange = { settings.setReaderFilter(if (it < 0.03f) 0f else it) },
                valueRange = 0f..1f,
            )
            Spacer(Modifier.height(12.dp))

            SettingHeader(AutoScrollIcon, "Velocidade da rolagem automática", "$speed")
            androidx.compose.material3.Slider(
                value = speed.toFloat(),
                onValueChange = { settings.setReaderAutoSpeed(it.roundToInt().coerceIn(1, 10)) },
                valueRange = 1f..10f,
                steps = 8,
            )
            Spacer(Modifier.height(12.dp))

            val showStats by settings.readerStats.collectAsState()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(FireIcon, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Mostrar sequência e progresso", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "No fim do capítulo e quando a sequência de dias sobe",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                androidx.compose.material3.Switch(checked = showStats, onCheckedChange = { settings.setReaderStats(it) })
            }
            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(LightbulbIcon, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Manter a tela ligada", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "A tela não apaga enquanto você lê",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                androidx.compose.material3.Switch(checked = keepOn, onCheckedChange = { settings.setReaderKeepOn(it) })
            }
        }
    }
}

@Composable
private fun SettingHeader(icon: ImageVector, title: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Fim do capítulo: "🔥 5 dias seguidos · 12 capítulos hoje · 40 min hoje". */
@Composable
private fun ChapterRecap() {
    val enabled by App.instance.settings.readerStats.collectAsState()
    if (!enabled) return
    val data by com.rungo.manhwa.data.Stats.data.collectAsState()
    val streak by com.rungo.manhwa.data.Stats.streak.collectAsState()
    val today = data.days[java.time.LocalDate.now().toString()] ?: return
    if (today.chapters == 0) return
    Row(
        Modifier
            .padding(top = 14.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (streak.current > 0) {
            Icon(FireIcon, null, tint = Color(0xFFFF8A3D), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                if (streak.current == 1) "1 dia" else "${streak.current} dias",
                color = Color.White, style = MaterialTheme.typography.labelLarge,
            )
            Text("  ·  ", color = Color.Gray, style = MaterialTheme.typography.labelLarge)
        }
        Text(
            buildString {
                append(if (today.chapters == 1) "1 capítulo hoje" else "${today.chapters} capítulos hoje")
                if (today.seconds >= 60) append("  ·  ").append(formatReadTime(today.seconds))
            },
            color = Color.LightGray, style = MaterialTheme.typography.labelLarge,
        )
    }
}

/**
 * Aviso que desce no topo do leitor quando a sequência sobe (primeiro capítulo do dia)
 * ou bate o recorde. Some sozinho.
 */
@Composable
private fun StreakCelebration(modifier: Modifier = Modifier) {
    val enabled by App.instance.settings.readerStats.collectAsState()
    val streak by com.rungo.manhwa.data.Stats.streak.collectAsState()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var prev by remember { mutableStateOf(streak) }
    var message by remember { mutableStateOf<Pair<String, String>?>(null) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(streak) {
        val p = prev
        prev = streak
        if (!enabled || !streak.readToday || streak.current <= p.current) return@LaunchedEffect
        message = when {
            streak.current == 1 -> "Sequência começou!" to "Leia amanhã para chegar a 2 dias"
            streak.current > p.best -> "Novo recorde: ${streak.current} dias!" to "Sua maior sequência até agora"
            else -> "${streak.current} dias seguidos!" to "Recorde: ${streak.best} dias"
        }
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
        visible = true
        delay(3_500)
        visible = false
    }
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = androidx.compose.animation.slideInVertically { -it } + androidx.compose.animation.fadeIn() +
            androidx.compose.animation.scaleIn(initialScale = 0.8f),
        exit = androidx.compose.animation.slideOutVertically { -it } + androidx.compose.animation.fadeOut(),
    ) {
        val (title, sub) = message ?: return@AnimatedVisibility
        val pulse = remember { androidx.compose.animation.core.Animatable(0.6f) }
        LaunchedEffect(Unit) {
            pulse.animateTo(1.25f, androidx.compose.animation.core.tween(220))
            pulse.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.4f))
        }
        Row(
            Modifier
                .padding(horizontal = 24.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.tertiaryContainer)
                .padding(start = 14.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                FireIcon, null, tint = Color(0xFFFF7A1A),
                modifier = Modifier.size(32.dp).graphicsLayer { scaleX = pulse.value; scaleY = pulse.value },
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.onTertiaryContainer)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f))
            }
        }
    }
}

/** "45 min", "2 h 10 min", "menos de 1 min". */
fun formatReadTime(seconds: Long): String {
    val m = seconds / 60
    return when {
        m < 1 -> "menos de 1 min"
        m < 60 -> "$m min"
        m % 60 == 0L -> "${m / 60} h"
        else -> "${m / 60} h ${m % 60} min"
    }
}
