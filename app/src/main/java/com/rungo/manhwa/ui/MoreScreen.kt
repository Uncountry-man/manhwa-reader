package com.rungo.manhwa.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material.icons.filled.Delete
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App
import com.rungo.manhwa.BuildConfig

/** Seções de configurações: cada uma abre a própria tela a partir de "Mais". */
enum class SettingsSection(val title: String) {
    Appearance("Aparência"),
    Reading("Leitura"),
    Extensions("Extensões"),
    Storage("Armazenamento"),
    Backup("Backup"),
}

/** Aba "Mais": um menu curto; cada seção abre a própria tela. */
@Composable
fun MoreTab(onOpenSources: () -> Unit) {
    val nav = LocalNav.current
    val settings = App.instance.settings
    val haptic = LocalHapticFeedback.current
    val autoUpdate by settings.autoUpdate.collectAsState()
    val langs by settings.langs.collectAsState()
    val themeMode by settings.themeMode.collectAsState()
    val downloads = App.instance.downloads
    val dlQueue by downloads.queue.collectAsState()
    var showPix by remember { mutableStateOf(false) }
    val updater = App.instance.updater
    val updState by updater.state.collectAsState()
    val unreadNotices by com.rungo.manhwa.data.Inbox.unread.collectAsState()
    val streak by com.rungo.manhwa.data.Stats.streak.collectAsState()
    val todayChapters = com.rungo.manhwa.data.Stats.data.collectAsState().value.days[java.time.LocalDate.now().toString()]?.chapters ?: 0
    if (showPix) PixDialog(onDismiss = { showPix = false })
    fun open(s: SettingsSection) = nav.push(Screen.Settings(s))

    ScreenTitle("Mais")
    Column(Modifier.fillMaxSize().pane().verticalScroll(rememberScrollState()).centeredMaxWidth().padding(top = 8.dp, bottom = 24.dp)) {

        VipBanner(onClick = { nav.push(Screen.VipPlans()) })

        Group(
            "Você",
            { shape ->
                SettingRow(
                    shape, StatsIcon, "Estatísticas",
                    buildString {
                        append(if (streak.current > 0) "${streak.current} ${if (streak.current == 1) "dia seguido" else "dias seguidos"}" else "Sequência, tempo e calendário de leitura")
                        if (todayChapters > 0) append(" · $todayChapters hoje")
                    },
                    onClick = { nav.push(Screen.Stats()) },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (streak.current > 0) {
                                Icon(FireIcon, null, tint = if (streak.readToday) androidx.compose.ui.graphics.Color(0xFFFF7A1A) else MaterialTheme.colorScheme.outline, modifier = Modifier.size(20.dp))
                                Text("${streak.current}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 2.dp))
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                )
            },
        )

        Group(
            "Configurações",
            { shape ->
                NavRow(shape, ContrastIcon, "Aparência", "Tema ${listOf("do sistema", "claro", "escuro").getOrElse(themeMode) { "" }} · cores, ícone e grade") {
                    open(SettingsSection.Appearance)
                }
            },
            { shape ->
                NavRow(shape, LanguageIcon, "Leitura", "Idiomas: ${langs.sorted().joinToString(", ").ifBlank { "nenhum" }} · categorias e +18") {
                    open(SettingsSection.Reading)
                }
            },
            { shape -> NavRow(shape, ExploreIcon, "Fontes", "Ver as fontes instaladas e buscar por nome", onClick = onOpenSources) },
            { shape ->
                NavRow(shape, ExtensionIcon, "Extensões", if (autoUpdate) "Atualizam sozinhas ao abrir o app" else "Atualização automática desligada") {
                    open(SettingsSection.Extensions)
                }
            },
            { shape ->
                NavRow(shape, DownloadIcon, "Armazenamento", if (dlQueue.isNotEmpty()) "Baixando · ${dlQueue.size} na fila" else "Downloads e cache") {
                    open(SettingsSection.Storage)
                }
            },
            { shape -> NavRow(shape, BackupIcon, "Backup", "Salvar e restaurar sua Biblioteca") { open(SettingsSection.Backup) } },
        )

        Group(
            "App",
            { shape ->
                SettingRow(
                    shape, NotificationsIcon, "Notificações",
                    when (unreadNotices) {
                        0 -> "Novidades e avisos do Komi"
                        1 -> "1 não lida"
                        else -> "$unreadNotices não lidas"
                    },
                    onClick = { nav.push(Screen.Notifications()) },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (unreadNotices > 0) androidx.compose.material3.Badge { Text(if (unreadNotices > 99) "99+" else "$unreadNotices") }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                )
            },
            { shape ->
                SettingRow(shape, Icons.Default.Favorite, "Apoie o projeto", "Doe qualquer valor via Pix", onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    showPix = true
                })
            },
            { shape ->
                SettingRow(
                    shape, UpdateIcon, "Atualizações", updateSubtitle(updState, updater.currentVersion),
                    onClick = {
                        when (updState) {
                            is com.rungo.manhwa.data.Updater.State.Available -> updater.check()
                            is com.rungo.manhwa.data.Updater.State.Downloading, is com.rungo.manhwa.data.Updater.State.Installing, com.rungo.manhwa.data.Updater.State.Checking -> Unit
                            is com.rungo.manhwa.data.Updater.State.Failed -> updater.check()
                            else -> updater.check()
                        }
                    },
                    below = if (updState is com.rungo.manhwa.data.Updater.State.Downloading) ({ UpdateProgress(updState) }) else null,
                )
            },
            { shape -> SettingRow(shape, Icons.Default.Info, "Sobre", "Versão ${BuildConfig.VERSION_NAME}", onClick = { nav.push(Screen.About()) }) },
        )
    }
}

/** Tela de uma seção de configurações (aberta por "Mais"). */
@Composable
fun SettingsSectionScreen(section: SettingsSection) {
    val nav = LocalNav.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Text(section.title, style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.padding(start = 4.dp))
        }
        Column(
            Modifier.fillMaxSize().pane().verticalScroll(rememberScrollState()).centeredMaxWidth()
                .navigationBarsPadding().padding(top = 8.dp, bottom = 24.dp),
        ) {
            when (section) {
                SettingsSection.Appearance -> AppearanceSettings()
                SettingsSection.Reading -> ReadingSettings()
                SettingsSection.Extensions -> ExtensionSettings()
                SettingsSection.Storage -> StorageSettings()
                SettingsSection.Backup -> BackupSettings()
            }
        }
    }
}

@Composable
private fun AppearanceSettings() {
    val settings = App.instance.settings
    val haptic = LocalHapticFeedback.current
    val cols by settings.gridCols.collectAsState()
    val themeMode by settings.themeMode.collectAsState()
    val palette by settings.palette.collectAsState()
    val amoled by settings.amoled.collectAsState()
    val dark = appIsDark()
    val vipLvl = vipLevel()
    var vipNeed by remember { mutableStateOf<VipNeed?>(null) }
    vipNeed?.let { n -> VipRequiredDialog(n.minLevel, n.title, n.text, onDismiss = { vipNeed = null }) }
        Group(
            "",
            { shape ->
                SettingBlock(shape, ContrastIcon, "Tema", "O leitor fica sempre escuro") {
                    ConnectedToggleGroup(
                        options = listOf("Sistema", "Claro", "Escuro"),
                        selected = themeMode,
                        onSelect = { settings.setThemeMode(it) },
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            },
            { shape ->
                val label = paletteOptions().firstOrNull { it.first == palette }?.second ?: "Roxo"
                SettingBlock(
                    shape,
                    PaletteIcon,
                    "Cores",
                    if (palette == PALETTE_DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "Dinâmico · cores do seu papel de parede" else label,
                ) {
                    PalettePicker(
                        selected = palette.takeIf { it != PALETTE_DYNAMIC || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S } ?: PALETTE_DEFAULT,
                        dark = dark,
                        onSelect = { settings.setPalette(it) },
                        modifier = Modifier.padding(top = 8.dp),
                        locked = { !paletteAllowed(it, vipLvl) },
                        onLocked = {
                            vipNeed = VipNeed(
                                com.rungo.manhwa.data.VipLimits.PALETTES,
                                "Paletas de cores",
                                "Deixe o Komi com a sua cara: todas as paletas ficam liberadas.",
                            )
                        },
                    )
                }
            },
            { shape ->
                fun setAmoled(on: Boolean) {
                    if (on && vipLvl < com.rungo.manhwa.data.VipLimits.AMOLED) {
                        vipNeed = VipNeed(
                            com.rungo.manhwa.data.VipLimits.AMOLED,
                            "Modo AMOLED",
                            "Fundo preto puro no tema escuro: mais bonito à noite e economiza bateria em telas OLED.",
                        )
                        return
                    }
                    haptic.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    settings.setAmoled(on)
                }
                val on = amoled && vipLvl >= com.rungo.manhwa.data.VipLimits.AMOLED
                SettingRow(
                    shape,
                    NightIcon,
                    "Preto puro (AMOLED)",
                    if (vipLvl >= com.rungo.manhwa.data.VipLimits.AMOLED) "Fundo preto no tema escuro" else "Komi Ultra · fundo preto no tema escuro",
                    onClick = { setAmoled(!on) },
                    trailing = { Switch(checked = on, onCheckedChange = { setAmoled(it) }) },
                )
            },
            { shape ->
                val iconsLocked = vipLvl < com.rungo.manhwa.data.VipLimits.APP_ICONS
                SettingBlock(shape, StarIconSmall, "Ícone do app", if (iconsLocked) "Komi Ultra · Dourado e Noite" else "Como o Komi aparece na tela inicial") {
                    AppIconPicker(
                        locked = iconsLocked,
                        onLocked = {
                            vipNeed = VipNeed(
                                com.rungo.manhwa.data.VipLimits.APP_ICONS,
                                "Ícones do app",
                                "Troque o ícone do Komi na tela inicial: Dourado ou Noite.",
                            )
                        },
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            },
            { shape ->
                SettingBlock(shape, GridIcon, "Colunas da grade", "Quantas capas por linha no Início") {
                    ConnectedToggleGroup(
                        options = listOf("2", "3", "4"),
                        selected = (cols - 2).coerceIn(0, 2),
                        onSelect = { settings.setGridCols(it + 2) },
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            },
        )

}

@Composable
private fun ReadingSettings() {
    val nav = LocalNav.current
    val settings = App.instance.settings
    val haptic = LocalHapticFeedback.current
    val allowNsfw by settings.allowNsfw.collectAsState()
    val langs by settings.langs.collectAsState()
    var manageCats by remember { mutableStateOf(false) }
    if (manageCats) ManageCategoriesSheet(onDismiss = { manageCats = false })
    val hiddenGenres by settings.hiddenGenres.collectAsState()
    val pt = langs.isEmpty() || langs.any { it == "pt" || it == "es" }
    // ligar +18 instala as fontes adultas: mostra a tela "Preparando" enquanto isso
    fun setNsfw(on: Boolean) {
        haptic.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        settings.setAllowNsfw(on)
        if (on) settings.requestPreparing()
    }
        Group(
            "",
            { shape ->
                SettingRow(shape, LanguageIcon, "Idiomas", langs.sorted().joinToString(", ").ifBlank { "Nenhum" }, onClick = {
                    settings.reopenOnboarding()
                })
            },
            { shape ->
                SettingRow(shape, TuneIcon, "Gêneros", hiddenGenresSummary(hiddenGenres, pt), onClick = { nav.push(Screen.Genres()) }, beta = true)
            },
            { shape ->
                SettingRow(shape, LabelIcon, "Categorias da Biblioteca", "Criar, renomear, ordenar e apagar", onClick = { manageCats = true })
            },
            { shape ->
                SettingRow(
                    shape,
                    Icons.Default.Warning,
                    "Incluir fontes +18",
                    "Instala e mostra fontes adultas",
                    onClick = { setNsfw(!allowNsfw) },
                    trailing = { Switch(checked = allowNsfw, onCheckedChange = { setNsfw(it) }) },
                )
            },
        )

}

@Composable
private fun ExtensionSettings() {
    val nav = LocalNav.current
    val settings = App.instance.settings
    val autoUpdate by settings.autoUpdate.collectAsState()
        Group(
            "",
            { shape ->
                SettingRow(
                    shape,
                    Icons.Default.Refresh,
                    "Atualizar sozinho",
                    "Atualiza as extensões ao abrir o app",
                    onClick = { settings.setAutoUpdate(!autoUpdate) },
                    trailing = { Switch(checked = autoUpdate, onCheckedChange = { settings.setAutoUpdate(it) }) },
                )
            },
            { shape ->
                SettingRow(shape, ExtensionIcon, "Extensões (avançado)", "Instalar, remover, reinstalar e atualizar manualmente", onClick = {
                    nav.push(Screen.Extensions())
                })
            },
        )

}

@Composable
private fun StorageSettings() {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val downloads = App.instance.downloads
    val dlQueue by downloads.queue.collectAsState()
    val dlDone by downloads.downloaded.collectAsState()
    // cache: tamanho calculado fora da thread principal; recalcula depois de limpar
    var cacheVersion by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    val cacheSize by produceState<Long?>(null, cacheVersion) {
        value = withContext(Dispatchers.IO) { App.instance.cacheBytes() }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Limpar cache?") },
            text = { Text("Apaga capas, páginas e dados guardados para abrir mais rápido. Favoritos e capítulos lidos não são afetados.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch {
                        withContext(Dispatchers.IO) { App.instance.clearCache() }
                        cacheVersion++
                    }
                }) { Text("Limpar") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } },
        )
    }

        Group(
            "",
            { shape ->
                val chapters = dlDone.values.sumOf { it.size }
                SettingRow(
                    shape,
                    DownloadIcon,
                    "Downloads",
                    when {
                        dlQueue.isNotEmpty() -> "Baixando · ${dlQueue.size} na fila"
                        chapters > 0 -> "$chapters capítulos para ler sem internet"
                        else -> "Capítulos baixados para ler sem internet"
                    },
                    onClick = { nav.push(Screen.Downloads()) },
                )
            },
            { shape ->
                SettingRow(
                    shape,
                    Icons.Default.Delete,
                    "Limpar cache",
                    cacheSize?.let { "Ocupando ${formatBytes(it)} · capas, páginas e dados salvos" } ?: "Calculando…",
                    onClick = { confirmClear = true },
                )
            },
        )

}

@Composable
private fun BackupSettings() {
    val scope = rememberCoroutineScope()
    // backup: exportar/importar pelo seletor de arquivos do sistema
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var backupBusy by remember { mutableStateOf(false) }
    var backupMsg by remember { mutableStateOf<String?>(null) }
    var restoreResult by remember { mutableStateOf<com.rungo.manhwa.data.Backup.Result?>(null) }
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        backupBusy = true
        scope.launch {
            backupMsg = runCatching { com.rungo.manhwa.data.Backup.export(ctx, uri) }
                .fold({ "Backup salvo. Guarde o arquivo em um lugar seguro (Drive, PC…) para restaurar depois." }, { "Não foi possível salvar: ${it.message}" })
            backupBusy = false
        }
    }
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        backupBusy = true
        scope.launch {
            runCatching { com.rungo.manhwa.data.Backup.import(ctx, uri) }
                .onSuccess { restoreResult = it }
                .onFailure { backupMsg = it.message ?: "Não foi possível restaurar" }
            backupBusy = false
        }
    }
    backupMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { backupMsg = null },
            icon = { Icon(BackupIcon, null) },
            title = { Text("Backup") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { backupMsg = null }) { Text("OK") } },
        )
    }
    restoreResult?.let { r ->
        AlertDialog(
            onDismissRequest = { restoreResult = null },
            icon = { Icon(RestoreIcon, null) },
            title = { Text("Backup restaurado") },
            text = {
                Text(
                    buildString {
                        append("Formato: ${r.format}\n")
                        append("${r.added} obras novas na Biblioteca (${r.mangas} no backup)\n")
                        append("${r.chaptersRead} capítulos lidos\n")
                        if (r.categories > 0) append("${r.categories} categorias\n")
                        if (r.missing.isNotEmpty()) append("\nFaltam ${r.missing.size} extensões para abrir algumas obras: " + r.missing.joinToString(", ") { it.name })
                        if (r.unknownSources > 0) append("\n\n${r.unknownSources} fontes do backup não existem mais no repositório.")
                    },
                )
            },
            confirmButton = {
                if (r.missing.isNotEmpty()) {
                    TextButton(onClick = {
                        r.missing.forEach { App.instance.extensions.install(it) }
                        restoreResult = null
                    }) { Text("Instalar extensões") }
                } else {
                    TextButton(onClick = { restoreResult = null }) { Text("OK") }
                }
            },
            dismissButton = if (r.missing.isNotEmpty()) ({ TextButton(onClick = { restoreResult = null }) { Text("Agora não") } }) else null,
        )
    }
        Group(
            "",
            { shape ->
                SettingRow(
                    shape, BackupIcon, "Fazer backup",
                    if (backupBusy) "Trabalhando…" else "Salva Biblioteca, categorias, capítulos lidos e ajustes num arquivo",
                    enabled = !backupBusy,
                    onClick = { exportLauncher.launch(com.rungo.manhwa.data.Backup.fileName()) },
                )
            },
            { shape ->
                SettingRow(
                    shape, RestoreIcon, "Restaurar backup",
                    "Deste app ou do Mihon/Tachiyomi (.tachibk). Junta com o que você já tem",
                    enabled = !backupBusy,
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                )
            },
        )

}

private const val PIX_KEY = com.rungo.manhwa.data.PixCode.KEY

/** Doação via Pix: folha de baixo (Expressive) com a chave e botão de copiar. */
@Composable
private fun PixDialog(onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val haptic = LocalHapticFeedback.current
    val sheet = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var copied by remember { mutableStateOf(false) }
    fun copy() {
        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Chave Pix", PIX_KEY))
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        copied = true
        // Android 13+ já mostra um aviso próprio ao copiar
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            android.widget.Toast.makeText(ctx, "Chave Pix copiada", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    // o coração "pulsa" e o formato gira devagar
    val spin = androidx.compose.animation.core.rememberInfiniteTransition(label = "pix")
    val rot by spin.animateFloat(
        0f, 360f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(18_000, easing = androidx.compose.animation.core.LinearEasing)),
        label = "rot",
    )
    val beat by spin.animateFloat(
        1f, 1.12f,
        androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(700, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "beat",
    )
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { rotationZ = rot }
                        .clip(MaterialShapes.Cookie9Sided.toShape())
                        .background(MaterialTheme.colorScheme.primaryContainer),
                )
                Icon(
                    Icons.Default.Favorite,
                    null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(44.dp).graphicsLayer { scaleX = beat; scaleY = beat },
                )
            }
            Spacer(Modifier.height(20.dp))
            Text("Apoie o projeto", style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                "O app é gratuito e sem anúncios. Se ele te ajuda, qualquer valor via Pix faz diferença. Quer benefícios em troca? Veja o Komi VIP.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            // chave: cartão com rótulo + botão de copiar ao lado
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .clickable { copy() }
                    .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    PIX_KEY,
                    style = MaterialTheme.typography.bodyLargeEmphasized,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                androidx.compose.material3.FilledTonalIconButton(onClick = { copy() }) {
                    androidx.compose.animation.AnimatedContent(copied, label = "copied") { done ->
                        Icon(if (done) Icons.Default.Check else CopyIcon, if (done) "Copiada" else "Copiar")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { copy() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shapes = androidx.compose.material3.ButtonDefaults.shapes(),
            ) {
                Icon(if (copied) Icons.Default.Check else CopyIcon, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (copied) "Chave copiada!" else "Copiar chave Pix", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "No app do seu banco: Pix → Pagar com chave → cole a chave.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Grupo de lista: título + itens com cantos externos grandes e internos pequenos. */
@Composable
private fun Group(title: String, vararg rows: @Composable (Shape) -> Unit) {
    if (title.isNotEmpty()) Text(
        title,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 28.dp, top = 20.dp, bottom = 8.dp),
    ) else Spacer(Modifier.height(8.dp))
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { i, row -> row(groupShape(i, rows.size)) }
    }
}

@Composable
private fun SettingRow(
    shape: Shape,
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    below: (@Composable () -> Unit)? = null,
    beta: Boolean = false,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .then(if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.alpha(if (enabled) 1f else 0.5f)) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(22.dp)) }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.bodyLargeEmphasized)
                    if (beta) BetaTag(Modifier.padding(start = 8.dp))
                }
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
        }
        if (below != null) {
            Spacer(Modifier.height(2.dp))
            below()
        }
    }
}

/** Linha que abre outra tela: seta no fim. */
@Composable
private fun NavRow(shape: Shape, icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) =
    SettingRow(shape, icon, title, subtitle, onClick = onClick, trailing = {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    })

/** Atalho: [SettingRow] com conteúdo embaixo (botões conectados). */
@Composable
private fun SettingBlock(shape: Shape, icon: ImageVector, title: String, subtitle: String, below: @Composable () -> Unit) =
    SettingRow(shape, icon, title, subtitle, enabled = true, onClick = null, trailing = null, below = below)

private fun formatBytes(b: Long): String = when {
    b >= 1024L * 1024 * 1024 -> "%.1f GB".format(b / (1024.0 * 1024 * 1024))
    b >= 1024L * 1024 -> "%.0f MB".format(b / (1024.0 * 1024))
    else -> "%.0f KB".format(b / 1024.0)
}

private val StarIconSmall = Icons.Default.Star
