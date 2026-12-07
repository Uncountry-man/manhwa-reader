package com.rungo.manhwa.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
        ?: com.rungo.manhwa.data.MetaCache.get(key)?.let { com.rungo.manhwa.data.MetaCache.toChapters(it) }
            ?.takeIf { it.isNotEmpty() }?.also { map[key] = it }
        ?: emptyList()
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

    /** Mostra na hora o que está no cache; a rede só é consultada se estiver velho (ou se pedirem). */
    private fun restoreFromCache(): Boolean {
        val e = com.rungo.manhwa.data.MetaCache.get(manga.key) ?: return false
        if (e.hasDetails && details == null) details = com.rungo.manhwa.data.MetaCache.toManga(e)
        if (chapters.isEmpty() && e.chapters.isNotEmpty()) {
            chapters = com.rungo.manhwa.data.MetaCache.toChapters(e)
            ChapterCache.map[manga.key] = chapters
        }
        fromCache = true
        return e.hasDetails && e.chapters.isNotEmpty()
    }

    fun load(force: Boolean = false) {
        val src = source
        if (!loaded && !fromCache) {
            val complete = restoreFromCache()
            // dados completos e recentes: nem vai na rede
            if (!force && complete && com.rungo.manhwa.data.MetaCache.isFresh(manga.key)) {
                loaded = true
                return
            }
        }
        if (src == null) return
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
                val update = withContext(Dispatchers.IO) { src.getMangaUpdate(sm, emptyList(), true, true) }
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

    LaunchedEffect(Unit) { state.load() }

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
    val chapters = state.chapters
    val shown = if (oldestFirst) chapters.asReversed() else chapters
    val cover = d?.thumbnail_url ?: state.manga.thumbnailUrl
    val resume = readState?.lastChapterUrl?.takeIf { u -> chapters.any { it.url == u } }
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex < 3 } }

    Scaffold(
        containerColor = bg,
        floatingActionButton = {
            AnimatedVisibility(
                visible = chapters.isNotEmpty(),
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
        // Itens de informações (capa, categorias, ações, sinopse) e da lista de capítulos:
        // no celular ficam numa lista só; no tablet largo, em dois painéis lado a lado.
        val infoItems: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
            // Capa grande com degradê, botões por cima e título embaixo
            item(key = "header") {
                Box(Modifier.fillMaxWidth().height(HEADER_HEIGHT)) {
                    Thumb(
                        cover,
                        src,
                        Modifier.sharedCover(coverKey ?: coverKey("detail", state.manga)).fillMaxSize(),
                        maxWidth = 1000,
                    )
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0.0f to Color(0x80000000),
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
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                    ) {
                        Icon(
                            if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            null,
                            Modifier.size(ToggleButtonDefaults.IconSize),
                        )
                        Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
                        Text(if (isFav) "Favoritado" else "Favoritar")
                    }
                    // migrar: às vezes a obra funciona em outro site
                    FilledTonalButton(
                        onClick = { nav.push(Screen.Migrate(state.manga)) },
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                    ) {
                        Icon(MigrateIcon, null, Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text("Migrar")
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
                            if (descExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            if (descExpanded) "Mostrar menos" else "Mostrar mais",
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
                    Text(
                        if (state.loading && chapters.isEmpty()) "Carregando capítulos…" else "${chapters.size} capítulos",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                    Spacer(Modifier.height(8.dp))
                    ConnectedToggleGroup(
                        options = listOf("Recentes", "Antigos"),
                        selected = if (oldestFirst) 1 else 0,
                        onSelect = { App.instance.settings.setOldestFirst(it == 1) },
                    )
                }
            }
            val err = state.error
            if (err != null && chapters.isEmpty()) {
                item(key = "error") {
                    ErrorBox(
                        err.friendly(),
                        Modifier.fillMaxWidth(),
                        onRetry = { state.load(force = true) },
                        onWebView = (src as? HttpSource)?.let { h -> { nav.push(Screen.Web(h.baseUrl, src.id)) } },
                    )
                }
            }
            if (state.loading && chapters.isEmpty()) item(key = "loading") { LoadingBox(Modifier.fillMaxWidth().height(140.dp)) }
            itemsIndexed(shown, key = { _, ch -> ch.url }) { i, ch ->
                val isRead = readState?.read?.contains(ch.url) == true
                val isLast = readState?.lastChapterUrl == ch.url
                // capítulo lido: capa, título e data ficam bem mais escuros e aparece um olho
                val dim = if (isRead) 0.38f else 1f
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 1.dp)
                        .clip(groupShape(i, shown.size))
                        .background(
                            if (isLast) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer,
                        )
                        .clickable { nav.push(Screen.Reader(state.manga, ch.url)) }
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
                    if (isRead) {
                        // toque no olho = desmarcar como lido
                        IconButton(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.ToggleOff)
                            lib.markRead(state.manga, ch.url, false)
                        }) {
                            Icon(EyeIcon, "Lido (toque para desmarcar)", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        val bar: @Composable () -> Unit = {
        CollapsingBar(
            title = d?.title ?: state.manga.title,
            collapse = collapse,
            onBack = { nav.pop() },
            onRefresh = { state.load(force = true) },
        )
        }
        if (!twoPane) {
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
      }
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
