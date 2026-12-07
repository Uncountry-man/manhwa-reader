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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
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

/** Aba "Mais": configurações e Sobre, em grupos de lista Expressive. */
@Composable
fun MoreTab(onOpenSources: () -> Unit) {
    val nav = LocalNav.current
    val settings = App.instance.settings
    val haptic = LocalHapticFeedback.current
    val autoUpdate by settings.autoUpdate.collectAsState()
    val allowNsfw by settings.allowNsfw.collectAsState()
    val langs by settings.langs.collectAsState()
    val cols by settings.gridCols.collectAsState()
    val themeMode by settings.themeMode.collectAsState()
    val palette by settings.palette.collectAsState()
    val dark = appIsDark()
    // ligar +18 instala as fontes adultas: mostra a tela "Preparando" enquanto isso
    fun setNsfw(on: Boolean) {
        haptic.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        settings.setAllowNsfw(on)
        if (on) settings.requestPreparing()
    }

    // cache: tamanho calculado fora da thread principal; recalcula depois de limpar
    var cacheVersion by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    val cacheSize by produceState<Long?>(null, cacheVersion) {
        value = withContext(Dispatchers.IO) { App.instance.cacheBytes() }
    }
    val scope = rememberCoroutineScope()
    var showPix by remember { mutableStateOf(false) }
    val updater = App.instance.updater
    val updState by updater.state.collectAsState()
    if (showPix) PixDialog(onDismiss = { showPix = false })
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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).centeredMaxWidth().padding(bottom = 24.dp)) {
        ScreenTitle("Mais")

        Group(
            "Aparência",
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

        Group(
            "Leitura",
            { shape ->
                SettingRow(shape, LanguageIcon, "Idiomas", langs.sorted().joinToString(", ").ifBlank { "Nenhum" }, onClick = {
                    settings.reopenOnboarding()
                })
            },
            { shape -> SettingRow(shape, ExploreIcon, "Fontes", "Ver as fontes instaladas e buscar por nome", onClick = onOpenSources) },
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

        Group(
            "Extensões",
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

        Group(
            "Armazenamento",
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

        Group(
            "App",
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

private const val PIX_KEY = "netofilho1314@gmail.com"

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
                "O app é gratuito e sem anúncios. Se ele te ajuda, qualquer valor via Pix faz diferença 💜",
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
                    .padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Chave Pix · e-mail", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(PIX_KEY, style = MaterialTheme.typography.bodyLargeEmphasized, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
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
    Text(
        title,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 28.dp, top = 20.dp, bottom = 8.dp),
    )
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
                Text(title, style = MaterialTheme.typography.bodyLargeEmphasized)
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

/** Atalho: [SettingRow] com conteúdo embaixo (botões conectados). */
@Composable
private fun SettingBlock(shape: Shape, icon: ImageVector, title: String, subtitle: String, below: @Composable () -> Unit) =
    SettingRow(shape, icon, title, subtitle, enabled = true, onClick = null, trailing = null, below = below)

private fun formatBytes(b: Long): String = when {
    b >= 1024L * 1024 * 1024 -> "%.1f GB".format(b / (1024.0 * 1024 * 1024))
    b >= 1024L * 1024 -> "%.0f MB".format(b / (1024.0 * 1024))
    else -> "%.0f KB".format(b / 1024.0)
}
