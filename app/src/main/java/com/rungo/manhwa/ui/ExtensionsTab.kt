package com.rungo.manhwa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App
import com.rungo.manhwa.data.InstalledExtension
import com.rungo.manhwa.data.StoreExtension
import com.rungo.manhwa.data.langMatches
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import kotlinx.coroutines.launch

/** Tela avançada de extensões, aberta pela engrenagem da Home. */
@Composable
fun ExtensionsScreen() {
    val nav = LocalNav.current
    androidx.compose.material3.Scaffold(
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = { Text("Extensões (avançado)") },
                navigationIcon = {
                    AnimatedIconButton(motion = IconMotion.NudgeLeft, onClick = { nav.pop() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
                    }
                },
            )
        },
    ) { pad -> Column(Modifier.padding(pad).fillMaxSize()) { ExtensionsTab() } }
}

@Composable
fun ExtensionsTab() {
    val mgr = App.instance.extensions
    val available by mgr.available.collectAsState()
    val installed by mgr.installed.collectAsState()
    val loading by mgr.loading.collectAsState()
    val error by mgr.error.collectAsState()
    val busy by mgr.busy.collectAsState()
    val scope = rememberCoroutineScope()

    var query by rememberSaveable { mutableStateOf("") }
    val myBases by App.instance.settings.langs.collectAsState()
    val mine = "Meus idiomas"
    var selLangs by rememberSaveable { mutableStateOf(if (myBases.isNotEmpty()) listOf(mine) else emptyList<String>()) }
    // +18 persistente: o mesmo switch controla a lista e a instalação automática (AutoInstaller)
    val showNsfw by App.instance.settings.allowNsfw.collectAsState()

    val langs = listOfNotNull(if (myBases.isNotEmpty()) mine else null, "Todos") +
        available.flatMap { it.langs }.distinct()
            .sortedWith(compareBy({ !langMatches(it, myBases) }, { it != "en" }, { it != "ko" }, { it }))

    val filtered = available.filter { ext ->
        (showNsfw || !ext.isNsfw) &&
            (selLangs.isEmpty() || "all" in ext.langs ||
                selLangs.any { l -> if (l == mine) ext.langs.any { langMatches(it, myBases) } else l in ext.langs }) &&
            (query.isBlank() || ext.name.contains(query, true))
    }
    val installedList = filtered.filter { it.packageName in installed } +
        installed.values.filter { i -> available.none { it.packageName == i.pkgName } }.map { it.toStore() }
    val notInstalled = filtered.filter { it.packageName !in installed }

    Column(Modifier.fillMaxSize()) {
        if (loading) androidx.compose.material3.LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Buscar extensão") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                modifier = Modifier.weight(1f).padding(vertical = 6.dp),
            )
            AnimatedIconButton(motion = IconMotion.Spin, onClick = { scope.launch { mgr.refresh() } }) { Icon(Icons.Default.Refresh, "Atualizar") }
            AnimatedIconButton(motion = IconMotion.Twist, onClick = { App.instance.settings.reopenOnboarding() }) { Icon(Icons.Default.Settings, "Idiomas") }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(langs) { l ->
                FilterChip(
                    selected = if (l == "Todos") selLangs.isEmpty() else l in selLangs,
                    onClick = {
                        selLangs = when {
                            l == "Todos" -> emptyList()
                            l in selLangs -> selLangs - l
                            else -> selLangs + l
                        }
                    },
                    label = { Text(l) },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${available.size} extensões no Keiyoushi",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text("+18", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.width(6.dp))
            Switch(checked = showNsfw, onCheckedChange = { App.instance.settings.setAllowNsfw(it) })
        }
        val outdated = available.filter { e -> installed[e.packageName]?.let { it.versionCode < e.versionCode } == true }
        val autoUpdate by App.instance.settings.autoUpdate.collectAsState()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (outdated.isNotEmpty()) {
                Button(onClick = { mgr.updateAll() }) { Text("Atualizar todas (${outdated.size})") }
            } else {
                Text("Tudo atualizado", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            Text("Atualizar sozinho", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.width(6.dp))
            Switch(checked = autoUpdate, onCheckedChange = { App.instance.settings.setAutoUpdate(it) })
        }
        var confirmRemoveAll by rememberSaveable { mutableStateOf(false) }
        val paused by App.instance.settings.autoPaused.collectAsState()
        if (confirmRemoveAll) {
            AlertDialog(
                onDismissRequest = { confirmRemoveAll = false },
                title = { Text("Remover todas?") },
                text = {
                    Text(
                        "${installed.size} extensões serão removidas. A instalação automática fica pausada " +
                            "até você tocar em \"Reinstalar fontes dos meus idiomas\" ou trocar os idiomas.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = { confirmRemoveAll = false; mgr.uninstallAll() }) { Text("Remover ${installed.size}") }
                },
                dismissButton = { TextButton(onClick = { confirmRemoveAll = false }) { Text("Cancelar") } },
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { App.instance.settings.resumeAutoInstall() }, modifier = Modifier.weight(1f)) {
                Text("Reinstalar fontes dos meus idiomas", maxLines = 2, style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(onClick = { confirmRemoveAll = true }, enabled = installed.isNotEmpty()) {
                Text("Remover todas", style = MaterialTheme.typography.labelMedium)
            }
        }
        if (paused) {
            Text(
                "Instalação automática pausada.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        error?.let {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x33FF5252))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { mgr.clearError() }) { Text("OK") }
            }
        }

        if (available.isEmpty() && installed.isEmpty() && !loading) {
            ErrorBox("Lista de extensões vazia.", onRetry = { scope.launch { mgr.refresh() } })
            return
        }

        LazyColumn(Modifier.fillMaxSize().centeredMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (installedList.isNotEmpty()) {
                item { Header("Instaladas (${installedList.size})") }
                items(installedList, key = { "i_" + it.packageName }) { ext ->
                    ExtensionRow(ext, installed[ext.packageName], ext.packageName in busy)
                }
            }
            item { Header("Disponíveis (${notInstalled.size})") }
            items(notInstalled, key = { "a_" + it.packageName }) { ext ->
                ExtensionRow(ext, null, ext.packageName in busy)
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp),
    )
}

@Composable
private fun ExtensionRow(ext: StoreExtension, inst: InstalledExtension?, busy: Boolean) {
    val mgr = App.instance.extensions
    var confirmRemove by rememberSaveable(ext.packageName) { mutableStateOf(false) }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remover ${ext.name}?") },
            text = { Text("A extensão será apagada. Você pode instalar de novo depois.") },
            confirmButton = {
                TextButton(onClick = { confirmRemove = false; mgr.uninstall(ext.packageName) }) { Text("Remover") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") } },
        )
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumb(ext.resources.iconUrl, null, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)), maxWidth = 96)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ext.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (ext.isNsfw) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFFD32F2F)).padding(horizontal = 4.dp),
                    ) { Text("18+", style = MaterialTheme.typography.labelSmall, color = Color.White) }
                }
            }
            Text(
                "v${inst?.versionName ?: ext.versionName} • " + ext.langs.joinToString(", ").ifBlank { "—" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            inst?.error?.let {
                Text("Erro: $it", style = MaterialTheme.typography.bodySmall, color = Color(0xFFFF8A80), maxLines = 2)
            }
        }
        Spacer(Modifier.width(8.dp))
        when {
            busy -> CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            inst == null -> Button(onClick = { mgr.install(ext) }) { Text("Instalar") }
            inst.versionCode < ext.versionCode -> Button(onClick = { mgr.install(ext) }) { Text("Atualizar") }
            else -> OutlinedButton(onClick = { confirmRemove = true }) { Text("Remover") }
        }
    }
}

private fun InstalledExtension.toStore() = StoreExtension(
    name = name,
    packageName = pkgName,
    resources = com.rungo.manhwa.data.Resources(apkUrl = ""),
    versionCode = versionCode,
    versionName = versionName,
)
