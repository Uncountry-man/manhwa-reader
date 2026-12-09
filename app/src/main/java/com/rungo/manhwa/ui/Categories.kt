package com.rungo.manhwa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App
import com.rungo.manhwa.data.Category
import com.rungo.manhwa.data.MangaRef

/**
 * Escolher as categorias de uma ou mais obras (aparece ao favoritar e no "Mover" da Biblioteca).
 * Começa marcado com o que as obras já têm em comum.
 */
@Composable
fun CategoryPickerSheet(mangas: List<MangaRef>, onDismiss: () -> Unit) {
    val lib = App.instance.library
    val cats by lib.categories.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val before = remember { mangas.associateWith { lib.categoriesOf(it) } }
    var chosen by remember {
        mutableStateOf(before.values.reduceOrNull { a, b -> a intersect b }.orEmpty())
    }
    // Categorias que só parte das obras tem: ficam "parciais" (cada obra mantém a sua) até o usuário tocar.
    var partial by remember {
        mutableStateOf(before.values.fold(emptySet<Long>()) { a, b -> a + b } - chosen)
    }
    fun toggle(id: Long) {
        when {
            id in partial -> { partial = partial - id; chosen = chosen + id }
            id in chosen -> chosen = chosen - id
            else -> chosen = chosen + id
        }
    }
    var creating by remember { mutableStateOf(false) }
    // limite de categorias do plano (Komi VIP)
    var vipNeed by remember { mutableStateOf<VipNeed?>(null) }
    vipNeed?.let { n -> VipRequiredDialog(n.minLevel, n.title, n.text, onDismiss = { vipNeed = null }) }
    fun startCreating() {
        if (VipCheck.canAddCategory()) creating = true else vipNeed = VipCheck.categoryNeed()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text(
                if (mangas.size == 1) "Categorias" else "Categorias de ${mangas.size} obras",
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Spacer(Modifier.size(4.dp))
            Text(
                "Organize a Biblioteca. Pode marcar mais de uma ou nenhuma.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(12.dp))
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                cats.forEach { c ->
                    val state = when (c.id) {
                        in chosen -> ToggleableState.On
                        in partial -> ToggleableState.Indeterminate
                        else -> ToggleableState.Off
                    }
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                            .clickable { toggle(c.id) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TriStateCheckbox(state = state, onClick = { toggle(c.id) })
                        Text(c.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    }
                }
                TextButton(onClick = { startCreating() }) {
                    Icon(Icons.Default.Add, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Nova categoria")
                }
            }
            Spacer(Modifier.size(12.dp))
            Button(
                onClick = {
                    lib.setCategories(before.mapValues { (_, old) -> chosen + (old intersect partial) })
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shapes = ButtonDefaults.shapes(),
            ) { Text("Salvar") }
        }
    }
    if (creating) {
        CategoryNameDialog("Nova categoria", "", onDismiss = { creating = false }) { name ->
            val c = lib.addCategory(name) ?: return@CategoryNameDialog false
            chosen = chosen + c.id
            true
        }
    }
}

/** Criar, renomear, reordenar e apagar categorias. */
@Composable
fun ManageCategoriesSheet(onDismiss: () -> Unit) {
    val lib = App.instance.library
    val cats by lib.categories.collectAsState()
    val mangaCats by lib.mangaCategories.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var creating by remember { mutableStateOf(false) }
    // limite de categorias do plano (Komi VIP)
    var vipNeed by remember { mutableStateOf<VipNeed?>(null) }
    vipNeed?.let { n -> VipRequiredDialog(n.minLevel, n.title, n.text, onDismiss = { vipNeed = null }) }
    fun startCreating() {
        if (VipCheck.canAddCategory()) creating = true else vipNeed = VipCheck.categoryNeed()
    }
    var renaming by remember { mutableStateOf<Category?>(null) }
    var deleting by remember { mutableStateOf<Category?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(
                "Categorias",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Spacer(Modifier.size(12.dp))
            if (cats.isEmpty()) {
                Text(
                    "Nenhuma categoria. Crie uma para separar o que está lendo, quer ler, terminou…",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(8.dp),
                )
            }
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                cats.forEachIndexed { i, c ->
                    val count = mangaCats.values.count { c.id in it }
                    Row(
                        Modifier.fillMaxWidth().clip(groupShape(i, cats.size))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(LabelIcon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.name, style = MaterialTheme.typography.bodyLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (count == 1) "1 obra" else "$count obras",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { lib.moveCategory(c.id, -1) }, enabled = i > 0) { Icon(Icons.Default.KeyboardArrowUp, "Subir") }
                        IconButton(onClick = { lib.moveCategory(c.id, 1) }, enabled = i < cats.lastIndex) {
                            Icon(Icons.Default.KeyboardArrowDown, "Descer")
                        }
                        IconButton(onClick = { renaming = c }) { Icon(EditIcon, "Renomear") }
                        IconButton(onClick = { deleting = c }) { Icon(DeleteIcon, "Apagar") }
                    }
                }
            }
            Spacer(Modifier.size(16.dp))
            OutlinedButton(onClick = { startCreating() }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(Icons.Default.Add, null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Nova categoria")
            }
        }
    }
    if (creating) {
        CategoryNameDialog("Nova categoria", "", onDismiss = { creating = false }) { lib.addCategory(it) != null }
    }
    renaming?.let { c ->
        CategoryNameDialog("Renomear categoria", c.name, onDismiss = { renaming = null }) { lib.renameCategory(c.id, it) }
    }
    deleting?.let { c ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            icon = { Icon(DeleteIcon, null) },
            title = { Text("Apagar \"${c.name}\"?") },
            text = { Text("As obras continuam na Biblioteca, só saem desta categoria.") },
            confirmButton = { TextButton(onClick = { lib.deleteCategory(c.id); deleting = null }) { Text("Apagar") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } },
        )
    }
}

/** Diálogo com campo de nome; [onSave] devolve false quando o nome é inválido/repetido. */
@Composable
private fun CategoryNameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Boolean) {
    var name by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40); error = false },
                singleLine = true,
                isError = error,
                supportingText = if (error) ({ Text("Nome vazio ou já usado") }) else null,
                label = { Text("Nome") },
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton(onClick = { if (onSave(name)) onDismiss() else error = true }) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
