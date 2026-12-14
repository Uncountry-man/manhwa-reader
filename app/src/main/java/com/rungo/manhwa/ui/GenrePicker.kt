package com.rungo.manhwa.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App

/**
 * Chips dos gêneros: marcado = aparece; desmarcado = escondido do Início, Feed, categorias e buscas.
 * Lê e grava direto em [com.rungo.manhwa.data.Settings.hiddenGenres].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GenrePicker(pt: Boolean, modifier: Modifier = Modifier) {
    val settings = App.instance.settings
    val hidden by settings.hiddenGenres.collectAsState()
    val genres = GenreFilter.choices.sortedWith(compareBy(java.text.Collator.getInstance(java.util.Locale("pt"))) { it.label(pt) })
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        genres.forEach { g ->
            val on = g.id !in hidden
            FilterChip(
                selected = on,
                onClick = { settings.setGenreHidden(g.id, on) },
                label = { Text(g.label(pt)) },
                leadingIcon = if (on) ({ Icon(Icons.Default.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null,
            )
        }
    }
}

/** Resumo para a linha dos Ajustes: "Todos" ou "Sem Romance, Terror". */
fun hiddenGenresSummary(hidden: Set<String>, pt: Boolean): String {
    val names = GenreFilter.choices.filter { it.id in hidden }.map { it.label(pt) }
    return if (names.isEmpty()) "Todos aparecem" else "Escondidos: " + names.joinToString(", ")
}

/** Ajustes → Gêneros: a mesma escolha das boas-vindas, numa folha de baixo. */
@Composable
fun GenresSheet(pt: Boolean, onDismiss: () -> Unit) {
    val settings = App.instance.settings
    val hidden by settings.hiddenGenres.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text("Gêneros", style = MaterialTheme.typography.headlineSmallEmphasized)
            Spacer(Modifier.size(8.dp))
            Text(
                "Desmarque o que você não quer ver. Obras desses gêneros somem do Início, do Feed e das buscas.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(16.dp))
            GenrePicker(pt)
            if (hidden.isNotEmpty()) {
                TextButton(
                    onClick = { hidden.forEach { settings.setGenreHidden(it, false) } },
                    modifier = Modifier.padding(top = 8.dp),
                ) { Text("Mostrar todos") }
            }
        }
    }
}
