package com.rungo.manhwa.ui

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.data.Inbox
import com.rungo.manhwa.data.Notice

/** Mais → Notificações: os avisos que chegaram pelo Firebase, com lidas e não lidas. */
@Composable
fun NotificationsScreen() {
    val nav = LocalNav.current
    val items by Inbox.items.collectAsState()
    val unread by Inbox.unread.collectAsState()
    var onlyUnread by rememberSaveable { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var showReminders by remember { mutableStateOf(false) }
    if (showReminders) ReminderSettingsSheet(onDismiss = { showReminders = false })

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Apagar todas?") },
        text = { Text("As ${items.size} notificações saem desta lista. Não dá para desfazer.") },
        confirmButton = { TextButton(onClick = { Inbox.clear(); confirmClear = false }) { Text("Apagar") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } },
    )

    val newOnes = items.filter { !it.read }
    val old = if (onlyUnread) emptyList() else items.filter { it.read }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Text(
                "Notificações",
                style = MaterialTheme.typography.titleLargeEmphasized,
                modifier = Modifier.padding(start = 4.dp).weight(1f),
            )
            IconButton(onClick = { showReminders = true }) { Icon(TuneIcon, "Lembretes de leitura") }
            if (unread > 0) IconButton(onClick = { Inbox.markAllRead() }) { Icon(DoneAllIcon, "Marcar todas como lidas") }
            if (items.isNotEmpty()) IconButton(onClick = { confirmClear = true }) { Icon(DeleteIcon, "Apagar todas") }
        }

        Pane {
        Spacer(Modifier.height(12.dp))
        if (items.isEmpty()) {
            EmptyBox(
                "Nenhuma notificação ainda.\nNovidades e avisos do Komi aparecem aqui.",
                icon = NotificationsIcon,
            )
            return@Column
        }

        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !onlyUnread, onClick = { onlyUnread = false }, label = { Text("Todas") })
            FilterChip(
                selected = onlyUnread, onClick = { onlyUnread = true },
                label = { Text(if (unread > 0) "Não lidas ($unread)" else "Não lidas") },
            )
        }

        LazyColumn(
            Modifier.fillMaxSize().centeredMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (newOnes.isNotEmpty()) {
                item(key = "h-new") { SectionLabel("Não lidas") }
                itemsIndexed(newOnes, key = { _, n -> "n-" + n.id }) { i, n ->
                    NoticeRow(n, groupShape(i, newOnes.size), Modifier.animateItem())
                }
            }
            if (old.isNotEmpty()) {
                item(key = "h-old") { SectionLabel("Lidas") }
                itemsIndexed(old, key = { _, n -> "n-" + n.id }) { i, n ->
                    NoticeRow(n, groupShape(i, old.size), Modifier.animateItem())
                }
            }
            if (onlyUnread && newOnes.isEmpty()) {
                item(key = "none") {
                    EmptyBox("Tudo lido por aqui.", Modifier.fillMaxWidth().padding(top = 48.dp), icon = DoneAllIcon)
                }
            }
        }
        Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun SectionLabel(text: String) = Text(
    text,
    style = MaterialTheme.typography.titleSmallEmphasized,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 12.dp, top = 16.dp, bottom = 8.dp),
)

/**
 * Toque: marca como lida e abre/fecha o texto inteiro (ou abre o link, se tiver).
 * Toque longo: marcar como lida/não lida, abrir link, apagar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoticeRow(n: Notice, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var expanded by rememberSaveable(n.id) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    fun openLink() {
        val url = n.url ?: return
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (n.read) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.secondaryContainer)
                .combinedClickable(
                    onClick = {
                        Inbox.markRead(n.id)
                        if (n.url != null) openLink() else expanded = !expanded
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menu = true
                    },
                )
                .heightIn(min = 72.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(
                    if (n.read) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.primary,
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    NotificationsIcon, null, Modifier.size(22.dp),
                    tint = if (n.read) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimary,
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        n.title.ifBlank { "Komi" },
                        style = if (n.read) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyLargeEmphasized,
                        color = if (n.read) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = if (expanded) Int.MAX_VALUE else 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!n.read) {
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                    }
                }
                if (n.body.isNotBlank()) Text(
                    n.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Text(
                    buildString {
                        append(DateUtils.getRelativeTimeSpanString(n.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS))
                        if (n.url != null) append(" · toque para abrir o link")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(if (n.read) "Marcar como não lida" else "Marcar como lida") },
                leadingIcon = { Icon(if (n.read) NotificationsIcon else DoneAllIcon, null) },
                onClick = { if (n.read) Inbox.markUnread(n.id) else Inbox.markRead(n.id); menu = false },
            )
            if (n.url != null) DropdownMenuItem(
                text = { Text("Abrir link") },
                leadingIcon = { Icon(OpenInBrowserIcon, null) },
                onClick = { Inbox.markRead(n.id); openLink(); menu = false },
            )
            DropdownMenuItem(
                text = { Text("Apagar") },
                leadingIcon = { Icon(DeleteIcon, null) },
                onClick = { Inbox.delete(n.id); menu = false },
            )
        }
    }
}

/** Ajustes dos lembretes locais (sem Firebase): liga/desliga cada tipo. */
@Composable
private fun ReminderSettingsSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val p by com.rungo.manhwa.data.Reminders.settings.collectAsState()
    val update = com.rungo.manhwa.data.Reminders::update
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text("Lembretes de leitura", style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                "No máximo 1 por dia, nunca entre 22h e 9h e nunca com o app aberto.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
            ReminderSwitch(NotificationsIcon, "Lembretes", "Liga ou desliga todos", p.enabled) { update(p.copy(enabled = it)) }
            ReminderSwitch(FireIcon, "Sequência em risco", "À noite, só se a sequência (3+ dias) for zerar hoje", p.streak, p.enabled) { update(p.copy(streak = it)) }
            ReminderSwitch(BookOpenIcon, "Voltar a ler", "Depois de 3, 7 e 21 dias sem ler; depois para", p.comeback, p.enabled) { update(p.copy(comeback = it)) }
            ReminderSwitch(StatsIcon, "Resumo da semana", "Domingo à noite, se você leu na semana", p.weekly, p.enabled) { update(p.copy(weekly = it)) }
            androidx.compose.material3.OutlinedButton(
                onClick = {
                    if (!com.rungo.manhwa.data.Reminders.preview(ctx)) {
                        android.widget.Toast.makeText(ctx, "Leia alguma obra primeiro (ou permita notificações)", android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.padding(top = 8.dp),
            ) { Text("Mandar um exemplo agora") }
        }
    }
}

@Composable
private fun ReminderSwitch(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.material3.Switch(checked = checked && enabled, onCheckedChange = onChange, enabled = enabled)
    }
}
