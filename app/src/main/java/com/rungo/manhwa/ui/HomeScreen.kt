package com.rungo.manhwa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App
import com.rungo.manhwa.R
import com.rungo.manhwa.data.ChapterCounts
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun HomeScreen() {
    val nav = LocalNav.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val online by App.instance.connectivity.online.collectAsState()
    val haptic = LocalHapticFeedback.current
    val tabHolder = rememberSaveableStateHolder()
    // "Fontes" não está na barra de baixo: abre por Mais e volta para lá com "voltar".
    BackHandler(enabled = tab == 1) { tab = 3 }
    // Nas outras abas, "voltar" leva ao Início antes de sair do app.
    BackHandler(enabled = tab == 2 || tab == 3 || tab == 4) { tab = 0 }
    fun select(t: Int) {
        if (t != tab) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        tab = t
    }
    // celular: barra embaixo; tablet / tela larga: trilho de navegação na lateral
    val wide = isWideLayout()
    val dests = listOf(
        0 to "Início",
        4 to "Feed",
        2 to "Biblioteca",
        3 to "Mais",
    )
    fun isSelected(t: Int) = if (t == 3) tab == 3 || tab == 1 else tab == t
    Scaffold(
        bottomBar = {
            if (!wide) {
                // no Feed (tela escura) a barra também fica escura
                AppTheme(dark = appIsDark() || tab == 4) {
                    ShortNavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                        dests.forEach { (t, label) ->
                            val sel = isSelected(t)
                            ShortNavigationBarItem(
                                selected = sel,
                                onClick = { select(t) },
                                icon = { MoreBadge(t) { NavTabIcon(t, sel) } },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }
        },
        // com o trilho, o próprio trilho cuida da lateral; o conteúdo só respeita cima/baixo
        contentWindowInsets = if (wide) WindowInsets.systemBars.only(WindowInsetsSides.Vertical + WindowInsetsSides.End) else ScaffoldDefaults.contentWindowInsets,
    ) { pad ->
        val motion = MaterialTheme.motionScheme
        Row(Modifier.fillMaxSize()) {
            if (wide) {
                AppTheme(dark = appIsDark() || tab == 4) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                        Spacer(Modifier.weight(1f))
                        dests.forEach { (t, label) ->
                            val sel = isSelected(t)
                            NavigationRailItem(
                                selected = sel,
                                onClick = { select(t) },
                                icon = { MoreBadge(t) { NavTabIcon(t, sel) } },
                                label = { Text(label) },
                                modifier = Modifier.padding(vertical = 6.dp),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    (fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.97f)) togetherWith
                        fadeOut(motion.fastEffectsSpec())
                },
                modifier = Modifier.weight(1f).fillMaxHeight(),
                label = "tabs",
            ) { t ->
                tabHolder.SaveableStateProvider(t) {
                    // o Feed desenha atrás da status bar (imersivo); as outras abas respeitam as barras
                    // sem internet, Início e Feed mostram só as obras baixadas
                    val offlineTab = !online && (t == 0 || t == 4)
                    val tabPad = if (t == 4 && !offlineTab) PaddingValues(bottom = pad.calculateBottomPadding()) else pad
                    Column(Modifier.fillMaxSize().padding(tabPad)) {
                        when {
                            offlineTab -> OfflineTab(onOpenLibrary = { select(2) })
                            else -> when (t) {
                            0 -> FeedTab(onOpenSources = { tab = 1 })
                            4 -> ReelsTab(onOpenSources = { tab = 1 })
                            1 -> SourcesTab(onBack = { tab = 3 }, onOpenExtensions = { nav.push(Screen.Extensions()) })
                            2 -> LibraryTab(onExplore = { select(0) })
                            else -> MoreTab(onOpenSources = { tab = 1 })
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Ícones animados da barra de navegação no padrão AVD do Mihon. */
@Composable
private fun NavTabIcon(tabId: Int, selected: Boolean) {
    val painter = when (tabId) {
        0 -> rememberEnterExitIconPainter(R.drawable.animated_home_enter, R.drawable.animated_home_exit, selected)
        4 -> rememberEnterExitIconPainter(R.drawable.animated_feed_enter, R.drawable.animated_feed_exit, selected)
        2 -> rememberReversibleIconPainter(R.drawable.animated_library, selected)
        else -> rememberEnterExitIconPainter(R.drawable.animated_more_enter, R.drawable.animated_more_exit, selected)
    }
    Icon(painter = painter, contentDescription = null)
}

/** "Preparando fontes… X/Y" enquanto o [AutoInstaller] trabalha; aviso de falhas depois. */
@Composable
fun InstallBanner() {
    val auto = App.instance.autoInstaller
    val st by auto.state.collectAsState()
    val installed by App.instance.extensions.installed.collectAsState()
    if (st.running) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            Text(
                "Preparando fontes… ${st.done}/${st.total}",
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.height(8.dp))
            LinearWavyProgressIndicator(
                progress = { if (st.total == 0) 0f else st.done.toFloat() / st.total },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else if (st.failed > 0 && installed.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${st.failed} fonte(s) não puderam ser preparadas.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { auto.retry() }) { Text("Tentar de novo") }
        }
    }
}

/** Estado sem nenhuma fonte pronta: carregando, sem internet, pausado ou vazio. */
@Composable
fun NoSourcesState(onOpenExtensions: () -> Unit) {
    val mgr = App.instance.extensions
    val auto = App.instance.autoInstaller
    val available by mgr.available.collectAsState()
    val ready by mgr.ready.collectAsState()
    val indexLoading by mgr.loading.collectAsState()
    val indexError by mgr.error.collectAsState()
    val paused by App.instance.settings.autoPaused.collectAsState()
    val st by auto.state.collectAsState()
    when {
        paused -> Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EmptyBox("Todas as fontes foram removidas.", Modifier, icon = ExtensionIcon)
            Button(onClick = { App.instance.settings.resumeAutoInstall() }) { Text("Reinstalar fontes dos meus idiomas") }
            TextButton(onClick = onOpenExtensions) { Text("Gerenciar extensões") }
        }
        st.offline || (available.isEmpty() && indexError != null && !indexLoading) -> ErrorBox(
            "Sem conexão com a internet.\nConecte-se para baixar as fontes.",
            onRetry = { auto.retry() },
        )
        st.running || !ready || indexLoading || (available.isEmpty() && indexError == null) -> Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LoadingIndicator(Modifier.size(72.dp))
            Spacer(Modifier.height(16.dp))
            Text("Preparando suas fontes…", style = MaterialTheme.typography.titleMediumEmphasized)
            Text(
                "A primeira vez pode levar alguns instantes.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        st.failed > 0 -> ErrorBox("Não foi possível preparar as fontes.", onRetry = { auto.retry() })
        else -> Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EmptyBox("Nenhuma fonte para os idiomas escolhidos.", Modifier, icon = LanguageIcon)
            Button(onClick = { App.instance.settings.reopenOnboarding() }) { Text("Mudar idiomas") }
            TextButton(onClick = onOpenExtensions) { Text("Gerenciar extensões") }
        }
    }
}

/** Campo de busca em pílula (Expressive), usado na Home e no filtro de fontes. */
@Composable
fun PillSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().height(56.dp),
        singleLine = true,
        shape = CircleShape,
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Default.Search, null) },
        trailingIcon = {
            when {
                trailing != null && value.isNotBlank() -> trailing()
                value.isNotEmpty() -> IconButton(onClick = { onValueChange("") }) { Icon(Icons.Default.Clear, "Limpar") }
            }
        },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
    )
}

/**
 * Grade das fontes instaladas (com filtro por nome). Cada fonte aparece assim que fica pronta.
 * Ordem: enquanto instala, as novas entram no FIM (ordem de chegada, a grade não "pula");
 * terminado, fica alfabética. Fontes repetidas da mesma extensão (ex.: XCOMIC "pt" e "pt-BR")
 * aparecem uma vez só (fica a de código mais específico).
 */
@Composable
private fun SourcesTab(onBack: () -> Unit, onOpenExtensions: () -> Unit) {
    val nav = LocalNav.current
    val mgr = App.instance.extensions
    val installed by mgr.installed.collectAsState()
    val available by mgr.available.collectAsState()
    val langs by App.instance.settings.langs.collectAsState()
    val st by App.instance.autoInstaller.state.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }

    val icons = remember(available) { available.associate { it.packageName to it.resources.iconUrl } }
    val nsfw by App.instance.settings.allowNsfw.collectAsState()
    val visible = remember(installed, langs, nsfw, available) {
        val ids = mgr.visibleSources(installed, langs, nsfw).map { it.id }.toSet()
        // installed é um LinkedHashMap: a ordem é a de chegada
        installed.values.filter { it.error == null }.flatMap { e ->
            e.sources.filter { it.id in ids }
                .groupBy { it.name.lowercase() + "|" + it.lang.substringBefore('-').substringBefore('_').lowercase() }
                .values.map { dup -> dup.maxBy { it.lang.length } to e.pkgName }
        }
    }
    val all = if (st.running) visible else remember(visible) { visible.sortedBy { it.first.name.lowercase() } }
    val shown = if (query.isBlank()) all else all.filter { it.first.name.contains(query.trim(), true) }

    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
        Text("Fontes", style = MaterialTheme.typography.headlineMediumEmphasized, modifier = Modifier.weight(1f))
        if (all.isNotEmpty()) {
            Text(
                "${all.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .padding(end = 20.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
    Pane {
    InstallBanner()
    if (all.isEmpty()) {
        NoSourcesState(onOpenExtensions)
        return
    }

    PillSearchField(
        value = query,
        onValueChange = { query = it },
        placeholder = "Filtrar fontes pelo nome",
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(shown, key = { it.first.id }) { (src, pkg) ->
            Column(
                Modifier
                    .animateItem()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { nav.push(Screen.Browse(src.id)) }
                    .padding(vertical = 12.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Thumb(icons[pkg], null, Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)), maxWidth = 128)
                Spacer(Modifier.height(8.dp))
                Text(
                    src.name,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Text(
                    langName(src.lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
    }
}

@Composable
private fun LibraryTab(onExplore: () -> Unit) {
    val nav = LocalNav.current
    val lib = App.instance.library
    val mgr = App.instance.extensions
    val haptic = LocalHapticFeedback.current
    val favorites by lib.favorites.collectAsState()
    val history by lib.history.collectAsState()
    val read by lib.read.collectAsState()
    val cats by lib.categories.collectAsState()
    val mangaCats by lib.mangaCategories.collectAsState()
    var sub by rememberSaveable { mutableIntStateOf(0) }
    // -1 = todas, 0 = sem categoria, outro = id da categoria
    var catFilter by rememberSaveable { mutableLongStateOf(-1L) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var manage by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<List<com.rungo.manhwa.data.MangaRef>?>(null) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ptr = rememberPullToRefreshState()
    val selecting = selected.isNotEmpty()
    BackHandler(selecting) { selected = emptySet() }
    // categoria apagada enquanto estava filtrada: volta para "Todas"
    if (catFilter > 0 && cats.none { it.id == catFilter }) catFilter = -1L

    val uncategorized = favorites.count { mangaCats[it.key].isNullOrEmpty() }
    val all = when {
        sub == 1 -> history
        catFilter == -1L -> favorites
        catFilter == 0L -> favorites.filter { mangaCats[it.key].isNullOrEmpty() }
        else -> favorites.filter { catFilter in mangaCats[it.key].orEmpty() }
    }
    // sem internet: só as obras com capítulos baixados
    val online by App.instance.connectivity.online.collectAsState()
    val downloaded by App.instance.downloads.downloaded.collectAsState()
    val list = if (online) all else all.filter { downloaded[it.key].orEmpty().isNotEmpty() }
    fun toggle(key: String) {
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        selected = if (key in selected) selected - key else selected + key
    }

    if (selecting) {
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp).height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Default.Clear, "Cancelar seleção") }
            Text(
                if (selected.size == 1) "1 selecionada" else "${selected.size} selecionadas",
                style = MaterialTheme.typography.titleLargeEmphasized,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            IconButton(onClick = { selected = list.map { it.key }.toSet() }) { Icon(SelectAllIcon, "Selecionar tudo") }
            if (sub == 0) {
                IconButton(onClick = { picking = favorites.filter { it.key in selected } }) { Icon(LabelIcon, "Mudar categoria") }
            }
            IconButton(onClick = { confirmRemove = true }) {
                Icon(DeleteIcon, if (sub == 0) "Remover da Biblioteca" else "Tirar do histórico")
            }
        }
    } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle("Biblioteca", Modifier.weight(1f))
            if (sub == 0) {
                IconButton(onClick = { manage = true }, modifier = Modifier.padding(end = 8.dp)) { Icon(LabelIcon, "Categorias") }
            }
            if (sub == 1 && history.isNotEmpty()) {
                TextButton(onClick = { confirmClear = true }, modifier = Modifier.padding(end = 12.dp)) { Text("Limpar") }
            }
        }
    }
    ConnectedToggleGroup(
        options = listOf("Favoritos (${favorites.size})", "Histórico"),
        selected = sub,
        onSelect = { sub = it; selected = emptySet() },
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
    if (sub == 0 && cats.isNotEmpty() && favorites.isNotEmpty()) {
        val chips = buildList {
            add(-1L to "Todas (${favorites.size})")
            cats.forEach { c -> add(c.id to "${c.name} (${favorites.count { c.id in mangaCats[it.key].orEmpty() }})") }
            if (uncategorized > 0) add(0L to "Sem categoria ($uncategorized)")
        }
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        ) {
            items(chips.size, key = { chips[it].first }) { i ->
                val (id, label) = chips[i]
                androidx.compose.material3.FilterChip(
                    selected = catFilter == id,
                    onClick = { catFilter = id; selected = emptySet() },
                    label = { Text(label) },
                )
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Pane {
    if (!online) OfflineBanner()
    if (list.isEmpty()) {
        when {
            !online && all.isNotEmpty() -> EmptyBox("Nenhuma obra daqui tem capítulos baixados.", icon = DownloadIcon)
            sub == 1 -> EmptyBox("Você ainda não leu nada.", icon = HistoryIcon, actionLabel = "Explorar o Início", onAction = onExplore)
            favorites.isEmpty() -> EmptyBox(
                "Nada aqui ainda.\nAche um manhwa e toque em Favoritar.",
                icon = Icons.Default.Favorite,
                actionLabel = "Explorar o Início",
                onAction = onExplore,
            )
            else -> EmptyBox(
                "Nenhuma obra nesta categoria.\nSegure uma capa para escolher categorias.",
                icon = LabelIcon,
                actionLabel = "Ver todas",
                onAction = { catFilter = -1L },
            )
        }
    } else PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            // atualiza a contagem de capítulos das obras da lista
            refreshing = true
            ChapterCounts.invalidate(list.map { it.key })
            scope.launch {
                list.map { m -> async { ChapterCounts.load(m, mgr.sourceById(m.sourceId)) } }.awaitAll()
                refreshing = false
            }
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
        LazyVerticalGrid(
            columns = GridCells.Adaptive(112.dp),
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(list, key = { it.key }) { m ->
                val source = mgr.sourceById(m.sourceId)
                LaunchedEffect(m.key, online) { if (online) ChapterCounts.load(m, source) }
                val dlCount = downloaded[m.key]?.size ?: 0
                val badge = when {
                    sub == 1 -> read[m.key]?.lastChapterName?.take(18)
                    !online -> if (dlCount == 1) "1 baixado" else "$dlCount baixados"
                    else -> ChapterCounts.get(m)?.let { "$it caps" }
                }
                val badgeLoading = online && sub == 0 && badge == null && ChapterCounts.isLoading(m)
                val key = coverKey("lib$sub", m)
                MangaCard(
                    m, source, badge = badge, badgeLoading = badgeLoading, sharedKey = key,
                    selected = m.key in selected,
                    onLongClick = { toggle(m.key) },
                ) {
                    if (selecting) toggle(m.key) else nav.push(Screen.Detail(m, key))
                }
            }
        }
    }
    }

    if (manage) ManageCategoriesSheet(onDismiss = { manage = false })
    picking?.let { ms -> CategoryPickerSheet(ms, onDismiss = { picking = null; selected = emptySet() }) }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            icon = { Icon(DeleteIcon, null) },
            title = {
                Text(
                    when {
                        sub == 1 -> if (selected.size == 1) "Tirar do histórico?" else "Tirar ${selected.size} obras do histórico?"
                        selected.size == 1 -> "Remover da Biblioteca?"
                        else -> "Remover ${selected.size} obras?"
                    }
                )
            },
            text = {
                Text(
                    if (sub == 1) "Saem do histórico e do Continuar lendo. Os capítulos lidos continuam marcados."
                    else "Saem dos Favoritos. Os capítulos lidos e os downloads continuam."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (sub == 1) lib.removeFromHistory(selected)
                    else lib.removeFavorites(favorites.filter { it.key in selected })
                    selected = emptySet()
                    confirmRemove = false
                }) { Text("Remover") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") } },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            icon = { Icon(HistoryIcon, null) },
            title = { Text("Limpar histórico?") },
            text = { Text("A lista de leituras recentes será apagada. Os capítulos marcados como lidos continuam marcados.") },
            confirmButton = {
                TextButton(onClick = {
                    lib.clearHistory()
                    confirmClear = false
                }) { Text("Limpar") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } },
        )
    }
}

fun langName(code: String): String = when (code) {
    "all" -> "Vários idiomas"
    "other" -> "Outro"
    else -> Locale.forLanguageTag(code).let { l ->
        l.getDisplayName(Locale.forLanguageTag("pt-BR")).replaceFirstChar { it.uppercase() }.ifBlank { code }
    }
}

/**
 * Ícone da aba "Mais": com notificação não lida, vira um sino (que balança quando chega uma nova)
 * com o número de não lidas; sem notificação, volta ao ícone normal.
 */
@Composable
private fun MoreBadge(tab: Int, icon: @Composable () -> Unit) {
    if (tab != 3) return icon()
    val unread by com.rungo.manhwa.data.Inbox.unread.collectAsState()
    val ring = remember { androidx.compose.animation.core.Animatable(0f) }
    var last by remember { mutableIntStateOf(unread) }
    LaunchedEffect(unread) {
        if (unread > last) {
            // balanço do sino: vai e volta algumas vezes, diminuindo
            for (a in listOf(18f, -16f, 12f, -9f, 5f, 0f)) ring.animateTo(a, androidx.compose.animation.core.tween(70))
        }
        last = unread
    }
    androidx.compose.animation.Crossfade(targetState = unread > 0, label = "moreIcon") { hasUnread ->
        if (!hasUnread) icon() else androidx.compose.material3.BadgedBox(badge = {
            androidx.compose.material3.Badge { Text(if (unread > 99) "99+" else "$unread") }
        }) {
            Icon(
                NotificationsIcon, contentDescription = "$unread notificações não lidas",
                modifier = Modifier.graphicsLayer {
                    rotationZ = ring.value
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.1f)
                },
            )
        }
    }
}
