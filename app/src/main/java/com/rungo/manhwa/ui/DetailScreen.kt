package com.rungo.manhwa.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.PlainTooltip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumExtendedFloatingActionButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App
import com.rungo.manhwa.R
import com.rungo.manhwa.data.MangaRef
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Capítulos já carregados, para o leitor não precisar buscar de novo (memória + disco). */
object ChapterCache {
    val map = HashMap<String, List<SChapter>>()

    fun get(key: String): List<SChapter> = map[key]
        ?: (com.rungo.manhwa.data.MetaCache.get(key) ?: App.instance.downloads.entry(key))
            ?.let { com.rungo.manhwa.data.MetaCache.toChapters(it) }
            ?.takeIf { it.isNotEmpty() }?.also { map[key] = it }
        ?: emptyList()

    /** Igual a [get], mas lê o disco em segundo plano (para chamar da interface). */
    suspend fun load(key: String): List<SChapter> = map[key] ?: withContext(Dispatchers.IO) { get(key) }
}

private val detailScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

class DetailState(var manga: MangaRef) {
    val source: CatalogueSource? get() = App.instance.extensions.sourceById(manga.sourceId)
    var details by mutableStateOf<SManga?>(null)
    var chapters by mutableStateOf<List<SChapter>>(emptyList())
    var loading by mutableStateOf(false)
    var error by mutableStateOf<Throwable?>(null)
    var loaded = false
    private var fromCache = false

    private class Cached(val details: SManga?, val chapters: List<SChapter>, val complete: Boolean, val fresh: Boolean)

    /**
     * Lê o cache (disco + JSON de centenas de capítulos) em segundo plano: antes isso rodava na
     * thread principal bem no meio da animação de abrir a obra.
     */
    private suspend fun readCache(): Cached? = withContext(Dispatchers.IO) {
        val key = manga.key
        val e = com.rungo.manhwa.data.MetaCache.get(key) ?: App.instance.downloads.entry(key)
        if (e == null) {
            // só capítulos baixados (sem detalhes): o mínimo para abrir offline
            val dl = App.instance.downloads.chaptersOf(key)
            return@withContext if (dl.isEmpty()) null else Cached(null, dl, complete = false, fresh = false)
        }
        Cached(
            details = if (e.hasDetails) com.rungo.manhwa.data.MetaCache.toManga(e) else null,
            chapters = com.rungo.manhwa.data.MetaCache.toChapters(e),
            complete = e.hasDetails && e.chapters.isNotEmpty(),
            fresh = System.currentTimeMillis() - e.savedAt < com.rungo.manhwa.data.MetaCache.FRESH_MS,
        )
    }

    private var restoring = false

    fun load(force: Boolean = false) {
        if (!loaded && !fromCache) {
            if (restoring) return
            restoring = true
            detailScope.launch {
                val c = runCatching { readCache() }.getOrNull()
                restoring = false
                fromCache = true
                if (c != null) {
                    if (c.details != null && details == null) details = c.details
                    if (chapters.isEmpty() && c.chapters.isNotEmpty()) {
                        chapters = c.chapters
                        ChapterCache.map[manga.key] = c.chapters
                    }
                    // dados completos e recentes: nem vai na rede
                    if (!force && c.complete && c.fresh) {
                        loaded = true
                        return@launch
                    }
                }
                fetch(force)
            }
            return
        }
        fetch(force)
    }

    private fun fetch(force: Boolean) {
        val src = source ?: return
        if (loading || (loaded && !force)) return
        loading = true
        error = null
        detailScope.launch {
            try {
                val sm = SManga.create().apply {
                    url = manga.url
                    title = manga.title
                    thumbnail_url = manga.thumbnailUrl
                }
                val update = withContext(Dispatchers.IO) { com.rungo.manhwa.data.SourceCalls.mangaUpdate(src, sm, true, true) }
                val d = update.manga
                // url/title são lateinit e algumas fontes não os preenchem nos detalhes
                if (runCatching { d.title }.getOrNull().isNullOrBlank()) d.title = manga.title
                if (runCatching { d.url }.getOrNull().isNullOrBlank()) d.url = manga.url
                if (d.thumbnail_url.isNullOrBlank()) d.thumbnail_url = manga.thumbnailUrl
                details = d
                val list = com.rungo.manhwa.data.filterChaptersByLang(update.chapters, App.instance.settings.langs.value)
                chapters = list
                ChapterCache.map[manga.key] = list
                val key = manga.key
                withContext(Dispatchers.IO) { com.rungo.manhwa.data.MetaCache.put(key, d, list, manga.title, manga.url) }
                val newRef = manga.copy(title = d.title, thumbnailUrl = d.thumbnail_url)
                App.instance.library.updateFavoriteInfo(newRef)
                manga = newRef
                loaded = true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // sem internet mas com cache: continua mostrando o que já tinha, sem tela de erro
                error = e
                if (chapters.isNotEmpty()) loaded = true
            } finally {
                loading = false
            }
        }
    }
}

private val HEADER_HEIGHT = 440.dp
/** Largura do painel de informações no tablet (layout em dois painéis). */
private val DETAIL_PANE_WIDTH = 440.dp

@Composable
fun DetailScreen(state: DetailState, coverKey: String? = null) {
    val nav = LocalNav.current
    val haptic = LocalHapticFeedback.current
    val lib = App.instance.library
    val src = state.source
    val favorites by lib.favorites.collectAsState()
    val readMap by lib.read.collectAsState()
    val isFav = favorites.any { it.key == state.manga.key }
    val readState = readMap[state.manga.key]
    var descExpanded by rememberSaveable { mutableStateOf(false) }
    val oldestFirst by App.instance.settings.oldestFirst.collectAsState()
    val bg = MaterialTheme.colorScheme.background
    val listState = rememberLazyListState()
    // tablet largo: informações num painel à esquerda (com rolagem própria) e capítulos à direita
    val twoPane = isExpandedLayout()
    val infoState = rememberLazyListState()
    val headerState = if (twoPane) infoState else listState
    val downloads = App.instance.downloads
    val downloaded by downloads.downloaded.collectAsState()
    val online by App.instance.connectivity.online.collectAsState()
    val dlStatus by downloads.status.collectAsState()
    val cats by lib.categories.collectAsState()
    var picking by remember { mutableStateOf(false) }
    // seleção de capítulos (toque longo): ações em lote
    var selected by remember { mutableStateOf(setOf<String>()) }
    val selecting = selected.isNotEmpty()
    androidx.activity.compose.BackHandler(selecting) { selected = emptySet() }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val notifPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }
    // recursos do Komi VIP (limite de downloads, migrar)
    var vipNeed by remember { mutableStateOf<VipNeed?>(null) }
    vipNeed?.let { n -> VipRequiredDialog(n.minLevel, n.title, n.text, onDismiss = { vipNeed = null }) }

    /** Põe na fila; na primeira vez pede permissão de notificação (para mostrar o progresso). */
    fun download(all: List<SChapter>) {
        val list = all.filter { !downloads.isDownloaded(state.manga.key, it.url) }
        if (list.isEmpty()) return
        val left = VipCheck.downloadsLeft()
        if (list.size > left) {
            val lvl = App.instance.vip.level
            val max = com.rungo.manhwa.data.VipLimits.maxDownloads(lvl)
            val used = max - left
            val next = if (lvl < 1 && used + list.size <= com.rungo.manhwa.data.VipLimits.maxDownloads(1)) 1 else 2
            vipNeed = VipNeed(
                next,
                "Limite de downloads",
                if (left == 0) "Você já tem $max capítulos baixados, o máximo do seu plano. Apague alguns em Downloads para liberar espaço."
                else "Seu plano guarda até $max capítulos e cabem só mais $left. Baixe menos de uma vez ou apague alguns em Downloads.",
            )
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        downloads.enqueue(state.manga, list, state.chapters)
        android.widget.Toast.makeText(
            ctx,
            if (list.size == 1) "Baixando ${list[0].name}" else "${list.size} capítulos na fila de download",
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }

    LaunchedEffect(Unit) {
        // voltou do WebView (Cloudflare) com erro: busca de novo com os cookies novos, mesmo tendo cache
        if (WebReturn.consume(state.manga.sourceId) && (state.error != null || state.chapters.isEmpty())) state.load(force = true)
        else state.load()
    }
    // a internet voltou e a lista não tinha carregado: busca de novo
    LaunchedEffect(online) { if (online && !state.loaded) state.load() }

    // status bar com ícones claros enquanto a capa (escurecida em cima) está atrás dela
    // 0 = capa inteira visível, 1 = capa rolada para baixo da barra fixa (título já "encaixado" na barra)
    val collapseRangePx = with(LocalDensity.current) { (HEADER_HEIGHT - 150.dp).toPx() }
    val collapse by remember(headerState) {
        derivedStateOf {
            if (headerState.firstVisibleItemIndex > 0) 1f
            else (headerState.firstVisibleItemScrollOffset / collapseRangePx).coerceIn(0f, 1f)
        }
    }
    val overCover by remember { derivedStateOf { collapse < 0.7f } }
    SideEffect { SystemBars.overDarkContent = overCover }
    DisposableEffect(Unit) { onDispose { SystemBars.overDarkContent = false } }

    if (src == null) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            ErrorBox("A extensão desta obra não está instalada.", Modifier.fillMaxSize())
        }
        return
    }
    val d = state.details
    // sem internet: só os capítulos baixados (o resto não abriria)
    val chapters = if (online) state.chapters else {
        val have = downloaded[state.manga.key].orEmpty()
        state.chapters.filter { it.url in have }.ifEmpty { downloads.chaptersOf(state.manga.key) }
    }
    val shown = if (oldestFirst) chapters.asReversed() else chapters
    val cover = d?.thumbnail_url ?: state.manga.thumbnailUrl
    val resume = readState?.lastChapterUrl?.takeIf { u -> chapters.any { it.url == u } }
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex < 3 } }

    Scaffold(
        containerColor = bg,
        floatingActionButton = {
            AnimatedVisibility(
                visible = chapters.isNotEmpty() && !selecting,
                enter = scaleIn(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeIn(),
                exit = scaleOut() + fadeOut(),
            ) {
                MediumExtendedFloatingActionButton(
                    text = {
                        Text(
                            if (resume != null) "Continuar ${readState.lastChapterName.orEmpty()}" else "Começar a ler",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 220.dp),
                        )
                    },
                    icon = { Icon(BookOpenIcon, null) },
                    onClick = {
                        val target = resume ?: chapters.lastOrNull()?.url ?: return@MediumExtendedFloatingActionButton
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        nav.push(Screen.Reader(state.manga, target))
                    },
                    expanded = fabExpanded,
                )
            }
        },
    ) { pad ->
      Box(Modifier.fillMaxSize()) {
        // Capa de fundo FIXA: não rola com a lista. O conteúdo (degradê + fundo sólido) desliza por cima dela.
        val headerPx = with(LocalDensity.current) { HEADER_HEIGHT.toPx() }
        val backdrop: @Composable (androidx.compose.foundation.lazy.LazyListState) -> Unit = { st ->
            Box(Modifier.fillMaxWidth().height(HEADER_HEIGHT)) {
                Thumb(
                    cover,
                    src,
                    Modifier.sharedCover(coverKey ?: coverKey("detail", state.manga)).fillMaxSize(),
                    maxWidth = 1000,
                )
                // escurece o topo (ícones da status bar legíveis)
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(0.0f to Color(0x80000000), 0.3f to Color.Transparent),
                    ),
                )
            }
            // fundo sólido que acompanha o fim do cabeçalho e cobre a capa conforme o conteúdo sobe
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = if (st.firstVisibleItemIndex > 0) 0f
                        else (headerPx - st.firstVisibleItemScrollOffset - 1f).coerceAtLeast(0f)
                    }
                    .background(bg),
            )
        }
        // Itens de informações (capa, categorias, ações, sinopse) e da lista de capítulos:
        // no celular ficam numa lista só; no tablet largo, em dois painéis lado a lado.
        val infoItems: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
            // Capa grande com degradê, botões por cima e título embaixo
            item(key = "header") {
                // a capa em si fica fixa atrás da lista (Backdrop); aqui só o degradê, que rola por cima dela
                Box(Modifier.fillMaxWidth().height(HEADER_HEIGHT)) {
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.3f to Color.Transparent,
                                0.7f to bg.copy(alpha = 0.65f),
                                1.0f to bg,
                            ),
                        ),
                    )
                    // título grande: some e sobe conforme rola, reaparecendo pequeno na barra fixa
                    Column(
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 20.dp)
                            .graphicsLayer {
                                val t = (collapse * 1.6f).coerceIn(0f, 1f)
                                alpha = 1f - t
                                translationY = -t * 24.dp.toPx()
                                val sc = 1f - 0.12f * t
                                scaleX = sc
                                scaleY = sc
                                transformOrigin = TransformOrigin(0f, 1f)
                            },
                    ) {
                        Text(
                            d?.title ?: state.manga.title,
                            style = MaterialTheme.typography.headlineMediumEmphasized,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            d?.let {
                                Pill(statusText(it.status), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                            Pill(src.name, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    }
                }
            }
            // Categorias: cardzinhos com rolagem horizontal (de ponta a ponta da tela)
            val genres = d?.getGenres().orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
            if (genres.isNotEmpty()) {
                item(key = "genres") {
                    androidx.compose.foundation.lazy.LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    ) {
                        items(genres.size, key = { genres[it] }) { i ->
                            androidx.compose.material3.Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ) {
                                Text(
                                    genres[i],
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
            // Ações: favoritar (toggle que muda de forma), migrar e abrir no site
            item(key = "actions") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ToggleButton(
                        checked = isFav,
                        onCheckedChange = {
                            haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                            lib.toggleFavorite(state.manga)
                            // ao favoritar, já pergunta a categoria (se houver alguma)
                            if (it && cats.isNotEmpty()) picking = true
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                    ) {
                        Icon(
                            painter = rememberReversibleIconPainter(R.drawable.animated_favorite, isFav),
                            contentDescription = null,
                            modifier = Modifier.size(ToggleButtonDefaults.IconSize),
                        )
                        Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
                        Text(if (isFav) "Favoritado" else "Favoritar")
                    }
                    // migrar: às vezes a obra funciona em outro site
                    FilledTonalButton(
                        onClick = {
                            if (App.instance.vip.has(com.rungo.manhwa.data.VipLimits.MIGRATE)) nav.push(Screen.Migrate(state.manga))
                            else vipNeed = VipNeed(
                                com.rungo.manhwa.data.VipLimits.MIGRATE,
                                "Migrar obra",
                                "Procura esta obra nas outras fontes e troca de site mantendo o seu progresso.",
                            )
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                    ) {
                        Icon(MigrateIcon, null, Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text("Migrar")
                    }
                    if (isFav) {
                        FilledTonalIconButton(onClick = { picking = true }, modifier = Modifier.size(56.dp)) {
                            Icon(LabelIcon, "Categorias")
                        }
                    }
                    if (src is HttpSource) {
                        FilledTonalIconButton(
                            onClick = {
                                val url = runCatching {
                                    src.getMangaUrl(SManga.create().apply { url = state.manga.url; title = state.manga.title })
                                }.getOrDefault(src.baseUrl)
                                nav.push(Screen.Web(url, src.id))
                            },
                            modifier = Modifier.size(56.dp),
                        ) {
                            Icon(OpenInBrowserIcon, "Abrir no site")
                        }
                    }
                }
            }
            // Sinopse com seta para expandir
            d?.description?.takeIf { it.isNotBlank() }?.let { desc ->
                item(key = "desc") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .clickable { descExpanded = !descExpanded }
                            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            rememberRichText(desc),
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = if (descExpanded) Int.MAX_VALUE else 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            painter = rememberReversibleIconPainter(R.drawable.animated_caret_flip, descExpanded),
                            contentDescription = if (descExpanded) "Mostrar menos" else "Mostrar mais",
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
            }
        }
        val chapterItems: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
            // Ordenação
            item(key = "sort") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when {
                                !online -> if (chapters.size == 1) "1 capítulo baixado" else "${chapters.size} capítulos baixados"
                                state.loading && chapters.isEmpty() -> "Carregando capítulos…"
                                else -> "${chapters.size} capítulos"
                            },
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            modifier = Modifier.weight(1f),
                        )
                        if (online && chapters.isNotEmpty()) {
                            Box {
                                var menu by remember { mutableStateOf(false) }
                                FilledTonalIconButton(onClick = { menu = true }) { Icon(DownloadIcon, "Baixar capítulos") }
                                androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    val have = downloaded[state.manga.key].orEmpty()
                                    // ordem de leitura: do mais antigo ao mais novo, a partir de onde parou
                                    val reading = chapters.asReversed()
                                    val unread = reading.filter { readState?.read?.contains(it.url) != true }
                                    val fromResume = resume?.let { r -> reading.dropWhile { it.url != r } } ?: unread
                                    @Composable fun pick(label: String, list: List<SChapter>) = androidx.compose.material3.DropdownMenuItem(
                                        text = { Text(label) },
                                        enabled = list.any { it.url !in have },
                                        onClick = { menu = false; download(list) },
                                    )
                                    pick("Próximo capítulo", fromResume.filter { it.url !in have }.take(1))
                                    pick("Próximos 5", fromResume.filter { it.url !in have }.take(5))
                                    pick("Próximos 10", fromResume.filter { it.url !in have }.take(10))
                                    pick("Não lidos (${unread.size})", unread)
                                    pick("Todos (${chapters.size})", reading)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    ConnectedToggleGroup(
                        options = listOf("Recentes", "Antigos"),
                        selected = if (oldestFirst) 1 else 0,
                        onSelect = { App.instance.settings.setOldestFirst(it == 1) },
                    )
                }
            }
            val err = state.error
            if (!online && chapters.isEmpty()) {
                item(key = "offline") {
                    EmptyBox("Sem internet e nenhum capítulo desta obra foi baixado.", Modifier.fillMaxWidth(), icon = DownloadIcon)
                }
            } else if (err != null && chapters.isEmpty()) {
                item(key = "error") {
                    ErrorBox(
                        err.friendly(),
                        Modifier.fillMaxWidth(),
                        onRetry = { state.load(force = true) },
                        onWebView = (src as? HttpSource)?.let { h -> { nav.push(Screen.Web(h.baseUrl, src.id)) } },
                    )
                }
            }
            if (online && state.loading && chapters.isEmpty()) item(key = "loading") { LoadingBox(Modifier.fillMaxWidth().height(140.dp)) }
            itemsIndexed(shown, key = { _, ch -> ch.url }) { i, ch ->
                val isRead = readState?.read?.contains(ch.url) == true
                val isLast = readState?.lastChapterUrl == ch.url
                val isSel = ch.url in selected
                // capítulo lido: capa, título e data ficam bem mais escuros e aparece um olho
                val dim = if (isRead && !isSel) 0.38f else 1f
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 1.dp)
                        .clip(groupShape(i, shown.size))
                        .background(
                            when {
                                isSel -> MaterialTheme.colorScheme.tertiaryContainer
                                isLast -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceContainer
                            },
                        )
                        .combinedClickable(
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                selected = if (isSel) selected - ch.url else selected + ch.url
                            },
                        ) {
                            if (selecting) {
                                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                selected = if (isSel) selected - ch.url else selected + ch.url
                            } else {
                                nav.push(Screen.Reader(state.manga, ch.url))
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(Modifier.weight(1f).alpha(dim), verticalAlignment = Alignment.CenterVertically) {
                        Thumb(cover, src, Modifier.width(112.dp).height(64.dp).clip(RoundedCornerShape(14.dp)), maxWidth = 320)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                ch.name,
                                style = if (isLast) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium,
                                color = if (isLast) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = listOfNotNull(
                                if (isLast) "Parou aqui" else null,
                                ch.date_upload.takeIf { it > 0 }?.let {
                                    android.text.format.DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString()
                                },
                                ch.scanlator?.takeIf { it.isNotBlank() },
                            ).joinToString(" • ")
                            if (sub.isNotEmpty()) {
                                Text(
                                    sub,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (isRead && !selecting) {
                        // toque no olho = desmarcar como lido
                        IconButton(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.ToggleOff)
                            lib.markRead(state.manga, ch.url, false)
                        }) {
                            Icon(EyeIcon, "Lido (toque para desmarcar)", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (!selecting) {
                        ChapterDownloadButton(
                            done = downloaded[state.manga.key]?.containsKey(ch.url) == true,
                            status = dlStatus[state.manga.key + "|" + ch.url],
                            onDownload = { download(listOf(ch)) },
                            onCancel = { downloads.cancel(state.manga.key, ch.url) },
                            onDelete = { downloads.delete(state.manga.key, listOf(ch.url)) },
                            onRetry = { downloads.retryFailed() },
                        )
                    }
                }
            }
        }
        val bar: @Composable () -> Unit = {
            if (selecting) {
                SelectionBar(
                    count = selected.size,
                    onClose = { selected = emptySet() },
                    onSelectAll = { selected = chapters.map { it.url }.toSet() },
                    onInvert = { selected = chapters.map { it.url }.toSet() - selected },
                )
            } else {
                CollapsingBar(
                    title = d?.title ?: state.manga.title,
                    collapse = collapse,
                    onBack = { nav.pop() },
                    onRefresh = { state.load(force = true) },
                )
            }
        }
        if (!twoPane) {
            backdrop(listState)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = pad.calculateBottomPadding() + 112.dp),
            ) {
                infoItems()
                chapterItems()
            }
            bar()
        } else {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(DETAIL_PANE_WIDTH).fillMaxHeight()) {
                    backdrop(infoState)
                    LazyColumn(
                        state = infoState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = pad.calculateBottomPadding() + 24.dp),
                    ) { infoItems() }
                    bar()
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxHeight().statusBarsPadding(),
                    contentPadding = PaddingValues(top = 8.dp, end = 8.dp, bottom = pad.calculateBottomPadding() + 112.dp),
                ) { chapterItems() }
            }
        }
        // ações da seleção (embaixo)
        AnimatedVisibility(
            visible = selecting,
            enter = fadeIn() + androidx.compose.animation.slideInVertically { it },
            exit = fadeOut() + androidx.compose.animation.slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            val sel = chapters.filter { it.url in selected }
            val have = downloaded[state.manga.key].orEmpty()
            SelectionActions(
                onRead = { lib.markRead(state.manga, selected, true); selected = emptySet() },
                onUnread = { lib.markRead(state.manga, selected, false); selected = emptySet() },
                // anteriores = mais antigos que o selecionado (a lista vem do mais novo para o mais antigo)
                onReadBelow = if (sel.size == 1) ({
                    val i = chapters.indexOfFirst { it.url == sel[0].url }
                    lib.markRead(state.manga, chapters.drop(i + 1).map { it.url }, true)
                    selected = emptySet()
                }) else null,
                onDownload = if (sel.any { it.url !in have }) ({
                    download(sel.filter { it.url !in have }.asReversed())
                    selected = emptySet()
                }) else null,
                onDelete = if (sel.any { it.url in have }) ({
                    downloads.delete(state.manga.key, sel.map { it.url }.filter { it in have })
                    selected = emptySet()
                }) else null,
            )
        }
      }
    }
    if (picking) CategoryPickerSheet(listOf(state.manga), onDismiss = { picking = false })
}

/** Indicador/ação de download de um capítulo (baixar, progresso, baixado, falhou). */
@Composable
private fun ChapterDownloadButton(
    done: Boolean,
    status: com.rungo.manhwa.data.Downloads.Status?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit,
) {
    Box {
        var menu by remember { mutableStateOf(false) }
        IconButton(onClick = {
            when {
                done -> menu = true
                status is com.rungo.manhwa.data.Downloads.Status.Failed -> menu = true
                status != null -> onCancel()
                else -> onDownload()
            }
        }) {
            when {
                done -> Icon(DownloadDoneIcon, "Baixado", tint = MaterialTheme.colorScheme.primary)
                status is com.rungo.manhwa.data.Downloads.Status.Running -> androidx.compose.material3.CircularProgressIndicator(
                    progress = { if (status.total > 0) status.done.toFloat() / status.total else 0f },
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 3.dp,
                )
                status is com.rungo.manhwa.data.Downloads.Status.Failed ->
                    Icon(androidx.compose.material.icons.Icons.Default.Warning, "Falhou", tint = MaterialTheme.colorScheme.error)
                status != null -> androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                else -> Icon(DownloadIcon, "Baixar", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (status is com.rungo.manhwa.data.Downloads.Status.Failed) {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("Tentar de novo") },
                    leadingIcon = { Icon(Icons.Default.Refresh, null) },
                    onClick = { menu = false; onRetry() },
                )
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("Cancelar") },
                    leadingIcon = { Icon(androidx.compose.material.icons.Icons.Default.Clear, null) },
                    onClick = { menu = false; onCancel() },
                )
            } else {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("Apagar download") },
                    leadingIcon = { Icon(DeleteIcon, null) },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
    }
}

@Composable
private fun SelectionBar(count: Int, onClose: () -> Unit, onSelectAll: () -> Unit, onInvert: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .statusBarsPadding()
            .height(64.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) { Icon(androidx.compose.material.icons.Icons.Default.Clear, "Cancelar seleção") }
        Text(
            if (count == 1) "1 selecionado" else "$count selecionados",
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        IconButton(onClick = onSelectAll) { Icon(SelectAllIcon, "Selecionar todos") }
        IconButton(onClick = onInvert) { Icon(Icons.Default.Refresh, "Inverter seleção") }
    }
}

/**
 * Ações da seleção de capítulos: barra flutuante do M3 Expressive (cor vibrante, botões de ícone
 * com dica ao segurar) e o botão de destaque "Marcar como lido" ao lado.
 */
@Composable
private fun SelectionActions(
    onRead: () -> Unit,
    onUnread: () -> Unit,
    onReadBelow: (() -> Unit)?,
    onDownload: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.HorizontalFloatingToolbar(
            expanded = true,
            colors = androidx.compose.material3.FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
            floatingActionButton = {
                androidx.compose.material3.FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = onRead) {
                    Icon(DoneAllIcon, "Marcar como lido")
                }
            },
        ) {
            SelAction(EyeOffIcon, "Marcar como não lido", onUnread)
            if (onReadBelow != null) SelAction(ReadBelowIcon, "Marcar anteriores como lidos", onReadBelow)
            if (onDownload != null) SelAction(DownloadIcon, "Baixar", onDownload)
            if (onDelete != null) SelAction(DeleteIcon, "Apagar download", onDelete)
        }
    }
}

@Composable
private fun SelAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    androidx.compose.material3.TooltipBox(
        positionProvider = androidx.compose.material3.TooltipDefaults.rememberTooltipPositionProvider(
            androidx.compose.material3.TooltipAnchorPosition.Above,
        ),
        tooltip = { PlainTooltip { Text(label) } },
        state = androidx.compose.material3.rememberTooltipState(),
    ) {
        IconButton(onClick = onClick) { Icon(icon, label) }
    }
}

/**
 * Barra fixa do Detalhe: transparente sobre a capa (botões em círculo) e, ao rolar, ganha fundo
 * e o título da obra desliza para dentro dela.
 */
@Composable
private fun CollapsingBar(title: String, collapse: Float, onBack: () -> Unit, onRefresh: () -> Unit) {
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val titleT = ((collapse - 0.55f) / 0.45f).coerceIn(0f, 1f)
    Column {
    Row(
        Modifier
            .fillMaxWidth()
            .background(surface.copy(alpha = collapse))
            .statusBarsPadding()
            .height(64.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarIcon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", collapse, onBack)
        Text(
            title,
            style = MaterialTheme.typography.titleLargeEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
                .graphicsLayer {
                    alpha = titleT
                    translationY = (1f - titleT) * 16.dp.toPx()
                },
        )
        BarIcon(Icons.Default.Refresh, "Recarregar", collapse, onRefresh)
    }
    // com o título fixo, os cantos de cima do conteúdo ficam arredondados embaixo da barra
    val cornerColor = surface.copy(alpha = ((collapse - 0.7f) / 0.3f).coerceIn(0f, 1f))
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(28.dp)) {
        val r = size.height
        val corners = androidx.compose.ui.graphics.Path().apply {
            addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, r))
        }
        val content = androidx.compose.ui.graphics.Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    0f, 0f, size.width, r * 2,
                    topLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(r),
                    topRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(r),
                ),
            )
        }
        drawPath(
            androidx.compose.ui.graphics.Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, corners, content),
            cornerColor,
        )
    }
    }
}

/** Ícone que começa dentro de um círculo (legível sobre a capa) e vira ícone simples na barra. */
@Composable
private fun BarIcon(icon: ImageVector, desc: String, collapse: Float, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f * (1f - collapse)))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = MaterialTheme.colorScheme.onSurface) }
}

@Composable
private fun RoundIcon(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = MaterialTheme.colorScheme.onSurface) }
}

@Composable
private fun Pill(text: String, container: Color, content: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = content,
        maxLines = 1,
        modifier = Modifier.clip(CircleShape).background(container).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

private fun statusText(s: Int) = when (s) {
    SManga.ONGOING -> "Em andamento"
    SManga.COMPLETED -> "Completo"
    SManga.LICENSED -> "Licenciado"
    SManga.PUBLISHING_FINISHED -> "Publicação encerrada"
    SManga.CANCELLED -> "Cancelado"
    SManga.ON_HIATUS -> "Em hiato"
    else -> "Status desconhecido"
}
