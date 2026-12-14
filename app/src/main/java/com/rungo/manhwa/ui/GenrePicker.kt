package com.rungo.manhwa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Checkbox
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App

/**
 * Lista dos gêneros com caixa de seleção: marcado = aparece; desmarcado = escondido do Início,
 * Feed, categorias e buscas. Lê e grava direto em [com.rungo.manhwa.data.Settings.hiddenGenres].
 */
@Composable
fun GenrePicker(pt: Boolean, modifier: Modifier = Modifier) {
    val settings = App.instance.settings
    val hidden by settings.hiddenGenres.collectAsState()
    val genres = GenreFilter.choices.sortedWith(compareBy(java.text.Collator.getInstance(java.util.Locale("pt"))) { it.label(pt) })
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        genres.forEachIndexed { i, g ->
            val on = g.id !in hidden
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(groupShape(i, genres.size))
                    .background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { settings.setGenreHidden(g.id, on) }
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape)
                        .background(if (on) MaterialTheme.colorScheme.surface.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        genreIcon(g.id), null, Modifier.size(20.dp),
                        tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(14.dp))
                Text(g.label(pt), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Checkbox(checked = on, onCheckedChange = { settings.setGenreHidden(g.id, !it) })
            }
        }
    }
}

/** Etiqueta "Beta" ao lado do título de algo ainda em teste. */
@Composable
fun BetaTag(modifier: Modifier = Modifier) {
    Text(
        "BETA",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.tertiaryContainer)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** Resumo para a linha dos Ajustes: "Todos" ou "Sem Romance, Terror". */
fun hiddenGenresSummary(hidden: Set<String>, pt: Boolean): String {
    val names = GenreFilter.choices.filter { it.id in hidden }.map { it.label(pt) }
    return if (names.isEmpty()) "Todos aparecem" else "Escondidos: " + names.joinToString(", ")
}

/** Ajustes → Gêneros: a mesma escolha das boas-vindas, em tela cheia. */
@Composable
fun GenresScreen() {
    val nav = LocalNav.current
    val settings = App.instance.settings
    val hidden by settings.hiddenGenres.collectAsState()
    val langs by settings.langs.collectAsState()
    val pt = langs.isEmpty() || langs.any { it == "pt" || it == "es" }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Row(Modifier.padding(start = 4.dp).weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text("Gêneros", style = MaterialTheme.typography.titleLargeEmphasized)
                BetaTag(Modifier.padding(start = 8.dp))
            }
            if (hidden.isNotEmpty()) {
                TextButton(onClick = { hidden.forEach { settings.setGenreHidden(it, false) } }) { Text("Marcar todos") }
            }
        }
        Column(
            Modifier.fillMaxSize().pane().verticalScroll(rememberScrollState()).centeredMaxWidth()
                .padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 24.dp).navigationBarsPadding(),
        ) {
            Text(
                "Desmarque o que você não quer ver. Obras desses gêneros somem do Início, do Feed e das buscas.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Spacer(Modifier.size(16.dp))
            GenrePicker(pt)
        }
    }
}
