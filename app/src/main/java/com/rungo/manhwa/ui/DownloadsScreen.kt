package com.rungo.manhwa.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App
import com.rungo.manhwa.data.Downloads
import com.rungo.manhwa.data.MangaRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Fila de downloads e obras baixadas (para ler offline). */
@Composable
fun DownloadsScreen() {
    val nav = LocalNav.current
    val d = App.instance.downloads
    val queue by d.queue.collectAsState()
    val status by d.status.collectAsState()
    val paused by d.paused.collectAsState()
    val downloaded by d.downloaded.collectAsState()
    val mangas = remember(downloaded) { d.mangas().sortedBy { it.title.lowercase() } }
    val sizes by produceState(emptyMap<String, Long>(), downloaded) {
        value = withContext(Dispatchers.IO) { mangas.associate { it.key to d.sizeOf(it.key) } }
    }
    var deleting by remember { mutableStateOf<MangaRef?>(null) }
    val anyFailed = status.values.any { it is Downloads.Status.Failed }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            AnimatedIconButton(motion = IconMotion.NudgeLeft, onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text("Downloads", style = MaterialTheme.typography.titleLargeEmphasized)
                val total = sizes.values.sum()
                if (total > 0) {
                    Text(
                        "${downloaded.values.sumOf { it.size }} capítulos · ${formatSize(total)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (queue.isEmpty() && mangas.isEmpty()) {
            EmptyBox(
                "Nenhum capítulo baixado.\nNa página da obra, toque no ícone de download do capítulo ou em \"Baixar capítulos\".",
                icon = DownloadIcon,
            )
            return@Column
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (queue.isNotEmpty()) {
                item(key = "qhead") {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (paused) "Pausado · ${queue.size} na fila" else "Baixando · ${queue.size} na fila",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        if (anyFailed) {
                            TextButton(onClick = { d.retryFailed() }) { Text("Tentar falhas") }
                        }
                        AnimatedIconButton(motion = IconMotion.Pop, onClick = { d.setPaused(!paused) }) {
                            Icon(if (paused) Icons.Default.PlayArrow else PauseIcon, if (paused) "Retomar" else "Pausar")
                        }
                        AnimatedIconButton(motion = IconMotion.Twist, onClick = { d.cancelAll() }) { Icon(Icons.Default.Clear, "Cancelar tudo") }
                    }
                }
                itemsIndexed(queue, key = { _, t -> "q|" + t.manga.key + "|" + t.chapter.url }) { i, t ->
                    val st = status[t.manga.key + "|" + t.chapter.url]
                    Row(
                        Modifier.fillMaxWidth().clip(groupShape(i, queue.size))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(t.manga.title, style = MaterialTheme.typography.bodyLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                when (st) {
                                    is Downloads.Status.Running -> "${t.chapter.name} · ${st.done}/${st.total}"
                                    is Downloads.Status.Failed -> "${t.chapter.name} · falhou: ${st.message}"
                                    else -> "${t.chapter.name} · na fila"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (st is Downloads.Status.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (st is Downloads.Status.Running && st.total > 0) {
                                Spacer(Modifier.height(6.dp))
                                LinearWavyProgressIndicator(progress = { st.done.toFloat() / st.total }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                        if (st is Downloads.Status.Failed) {
                            AnimatedIconButton(motion = IconMotion.Spin, onClick = { d.retryFailed() }) { Icon(Icons.Default.Refresh, "Tentar de novo") }
                        }
                        AnimatedIconButton(motion = IconMotion.Twist, onClick = { d.cancel(t.manga.key, t.chapter.url) }) { Icon(Icons.Default.Clear, "Cancelar") }
                    }
                }
            }
            if (mangas.isNotEmpty()) {
                item(key = "dhead") {
                    Text(
                        "Baixados",
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 12.dp, top = 16.dp, bottom = 8.dp),
                    )
                }
                itemsIndexed(mangas, key = { _, m -> "d|" + m.key }) { i, m ->
                    val count = downloaded[m.key]?.size ?: 0
                    Row(
                        Modifier.fillMaxWidth().clip(groupShape(i, mangas.size))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable { nav.push(Screen.Detail(m)) }
                            .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Thumb(
                            m.thumbnailUrl,
                            App.instance.extensions.sourceById(m.sourceId),
                            Modifier.width(48.dp).height(68.dp).clip(RoundedCornerShape(10.dp)),
                            maxWidth = 160,
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.title, style = MaterialTheme.typography.bodyLargeEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                (if (count == 1) "1 capítulo" else "$count capítulos") + (sizes[m.key]?.let { " · " + formatSize(it) } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AnimatedIconButton(motion = IconMotion.Wiggle, onClick = { deleting = m }) { Icon(DeleteIcon, "Apagar downloads") }
                    }
                }
            }
        }
    }
    deleting?.let { m ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            icon = { Icon(DeleteIcon, null) },
            title = { Text("Apagar downloads?") },
            text = { Text("Os capítulos baixados de \"${m.title}\" serão apagados do aparelho. A obra continua na Biblioteca.") },
            confirmButton = { TextButton(onClick = { d.deleteManga(m.key); deleting = null }) { Text("Apagar") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } },
        )
    }
}

fun formatSize(b: Long): String = when {
    b >= 1024L * 1024 * 1024 -> "%.1f GB".format(b / (1024.0 * 1024 * 1024))
    b >= 1024L * 1024 -> "%.0f MB".format(b / (1024.0 * 1024))
    else -> "%.0f KB".format(b / 1024.0)
}
