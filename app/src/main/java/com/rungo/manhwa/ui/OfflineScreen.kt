package com.rungo.manhwa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App

/** Faixa "Sem internet": avisa que só aparece o que foi baixado. */
@Composable
fun OfflineBanner(modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(DownloadIcon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Sem internet", style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(
                "Mostrando só os capítulos baixados",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

/** Início/Feed sem internet: grade só com as obras baixadas. */
@Composable
fun OfflineTab(onOpenLibrary: () -> Unit) {
    val nav = LocalNav.current
    val downloads = App.instance.downloads
    val mgr = App.instance.extensions
    val downloaded by downloads.downloaded.collectAsState()
    val mangas = remember(downloaded) { downloads.mangas().sortedBy { it.title.lowercase() } }

    ScreenTitle("Baixados")
    Pane {
    OfflineBanner()
    if (mangas.isEmpty()) {
        EmptyBox(
            "Você ainda não baixou nenhum capítulo.\nCom internet, abra uma obra e toque no botão de download.",
            icon = DownloadIcon,
            actionLabel = "Ver a Biblioteca",
            onAction = onOpenLibrary,
        )
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(112.dp),
        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(mangas, key = { it.key }) { m ->
            val n = downloaded[m.key]?.size ?: 0
            val key = coverKey("offline", m)
            MangaCard(m, mgr.sourceById(m.sourceId), badge = if (n == 1) "1 baixado" else "$n baixados", sharedKey = key) {
                nav.push(Screen.Detail(m, key))
            }
        }
    }    }
}
