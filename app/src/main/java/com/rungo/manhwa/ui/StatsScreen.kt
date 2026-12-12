package com.rungo.manhwa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App
import com.rungo.manhwa.data.MangaRef
import com.rungo.manhwa.data.Stats
import com.rungo.manhwa.data.Streak
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private val FIRE = Color(0xFFFF7A1A)
private val PT = Locale.forLanguageTag("pt-BR")

/** Mais → Estatísticas: sequência, totais, semana, calendário, obras, fontes, gêneros e horários. */
@Composable
fun StatsScreen() {
    val nav = LocalNav.current
    val data by Stats.data.collectAsState()
    val streak by Stats.streak.collectAsState()
    val today = LocalDate.now()

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Text("Estatísticas", style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.padding(start = 4.dp))
        }
        Column(
            Modifier.fillMaxSize().pane().verticalScroll(rememberScrollState()).centeredMaxWidth()
                .padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StreakHero(streak)
            Totals(data, today)
            AchievementsSection()
            StatsCard("Últimos 7 dias") { WeekBars(data, today) }
            StatsCard("Calendário de leitura") { Heatmap(data, streak, today) }
            TopMangas(data, onOpen = { nav.push(Screen.Detail(it)) })
            TopSources(data)
            Genres(data)
            Hours(data)
            if (data.startedAt > 0) Text(
                "Registro desde " + java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, PT).format(java.util.Date(data.startedAt)) +
                    ". Só conta o que você lê no leitor do app" +
                    (if (data.before > 0) "; os ${java.text.NumberFormat.getIntegerInstance(PT).format(data.before)} capítulos lidos antes entram só no total." else "."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

// ---------- sequência ----------

@Composable
private fun StreakHero(s: Streak) {
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.tertiaryContainer).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(c.surface.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                Icon(FireIcon, null, tint = if (s.current > 0) FIRE else c.outline, modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (s.current == 1) "1 dia" else "${s.current} dias",
                    style = MaterialTheme.typography.headlineMediumEmphasized, color = c.onTertiaryContainer,
                )
                Text(if (s.current == 1) "seguido lendo" else "seguidos lendo", style = MaterialTheme.typography.titleSmall, color = c.onTertiaryContainer)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${s.best}", style = MaterialTheme.typography.titleLargeEmphasized, color = c.onTertiaryContainer)
                Text("recorde", style = MaterialTheme.typography.labelMedium, color = c.onTertiaryContainer.copy(alpha = 0.8f))
            }
        }
        Spacer(Modifier.height(12.dp))
        val hint = when {
            s.current == 0 -> "Leia um capítulo para começar."
            !s.readToday -> "Leia hoje para não perder."
            else -> "Hoje já conta. Volte amanhã."
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = c.onTertiaryContainer, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(c.surface.copy(alpha = 0.5f)).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (s.freezeAvailable) c.primary else c.outline))
            Spacer(Modifier.width(8.dp))
            Text(
                if (s.freezeAvailable) "Folga livre" else "Folga usada",
                style = MaterialTheme.typography.labelMedium, color = c.onSurface, maxLines = 1,
            )
        }
        }
    }
}

// ---------- totais ----------

@Composable
private fun Totals(d: Stats.Data, today: LocalDate) {
    val t = d.days[today.toString()]
    val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val week = d.days.filterKeys { runCatching { !LocalDate.parse(it).isBefore(weekStart) }.getOrDefault(false) }.values
    val nf = java.text.NumberFormat.getIntegerInstance(PT)
    val total = d.totalChapters + d.before
    val todayCh = t?.chapters ?: 0
    val weekCh = week.sumOf { it.chapters }
    val tiles = listOf(
        Triple(BookOpenIcon, nf.format(total), "capítulos lidos"),
        Triple(HistoryIcon, formatReadTime(d.totalSeconds).replace("menos de 1 min", "0 min"), "tempo lendo"),
        Triple(DoneAllIcon, nf.format(d.caughtUp.size), if (d.caughtUp.size == 1) "obra em dia" else "obras em dia"),
        Triple(StatsIcon, nf.format(todayCh), "hoje · ${nf.format(weekCh)} na semana"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (icon, value, label) -> StatTile(icon, value, label, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

@Composable
private fun StatTile(icon: ImageVector, value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(8.dp))
        Text(value, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Cartão padrão de todas as seções da tela: mesmo raio, recuo e título. */
@Composable
fun StatsCard(title: String, trailing: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
}

// ---------- semana ----------

@Composable
private fun WeekBars(d: Stats.Data, today: LocalDate) {
    val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val values = days.map { d.days[it.toString()]?.chapters ?: 0 }
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(140.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        days.forEachIndexed { i, day ->
            val v = values[i]
            val isToday = day == today
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Text(if (v > 0) "$v" else "", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier.fillMaxWidth().weight(1f, fill = false)
                        .height((96f * v / max).coerceAtLeast(if (v > 0) 8f else 4f).dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (v == 0) c.surfaceContainerHighest else if (isToday) c.primary else c.primary.copy(alpha = 0.55f)),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    day.dayOfWeek.getDisplayName(TextStyle.NARROW, PT).uppercase(PT),
                    style = if (isToday) MaterialTheme.typography.labelMediumEmphasized else MaterialTheme.typography.labelMedium,
                    color = if (isToday) c.primary else c.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------- calendário (estilo GitHub) ----------

@Composable
private fun Heatmap(d: Stats.Data, s: Streak, today: LocalDate) {
    val weeks = 18
    val gap = 3.dp
    val labelW = 18.dp
    val c = MaterialTheme.colorScheme
    val lastMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val firstMonday = lastMonday.minusWeeks((weeks - 1).toLong())
    fun color(v: Int): Color = when {
        v <= 0 -> c.surfaceContainerHighest
        v == 1 -> c.primary.copy(alpha = 0.3f)
        v <= 3 -> c.primary.copy(alpha = 0.5f)
        v <= 6 -> c.primary.copy(alpha = 0.75f)
        else -> c.primary
    }
    // colunas por peso: com tamanho fixo em dp, o arredondamento cortava a última semana
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = labelW), horizontalArrangement = Arrangement.spacedBy(gap)) {
            for (w in 0 until weeks) {
                val monday = firstMonday.plusWeeks(w.toLong())
                val newMonth = w == 0 || monday.month != monday.minusWeeks(1).month
                Box(Modifier.weight(1f)) {
                    if (newMonth && w < weeks - 1) Text(
                        monday.month.getDisplayName(TextStyle.SHORT, PT).trimEnd('.'),
                        style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, softWrap = false,
                        modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true),
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        val dayLabels = listOf("S", "", "Q", "", "S", "", "D")
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            for (dow in 0 until 7) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                    Text(dayLabels[dow], style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, modifier = Modifier.width(labelW - gap))
                    for (w in 0 until weeks) {
                        val day = firstMonday.plusWeeks(w.toLong()).plusDays(dow.toLong())
                        var m = Modifier.weight(1f).aspectRatio(1f)
                        if (!day.isAfter(today)) {
                            val v = d.days[day.toString()]?.chapters ?: 0
                            m = m.clip(RoundedCornerShape(4.dp)).background(if (day in s.freezes) c.tertiary.copy(alpha = 0.45f) else color(v))
                            if (day == today) m = m.border(1.5.dp, c.onSurface, RoundedCornerShape(4.dp))
                        }
                        Box(m)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Menos", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            listOf(0, 1, 2, 5, 9).forEach {
                Box(Modifier.padding(end = 3.dp).size(12.dp).clip(RoundedCornerShape(3.dp)).background(color(it)))
            }
            Spacer(Modifier.width(3.dp))
            Text("Mais", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(c.tertiary.copy(alpha = 0.45f)))
            Spacer(Modifier.width(6.dp))
            Text("Folga", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
        }
    }
}

// ---------- obras, fontes, gêneros, horários ----------

private fun refOf(key: String, m: Stats.MangaStat): MangaRef? {
    val i = key.indexOf('|')
    if (i <= 0) return null
    return MangaRef(m.sourceId, key.substring(i + 1), m.title, m.thumb)
}

@Composable
private fun TopMangas(d: Stats.Data, onOpen: (MangaRef) -> Unit) {
    val top = remember(d.mangas) { d.mangas.entries.filter { it.value.chapters > 0 }.sortedByDescending { it.value.chapters }.take(5) }
    if (top.isEmpty()) return
    StatsCard("Obras mais lidas") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            top.forEachIndexed { i, (key, m) ->
                val ref = refOf(key, m)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = ref != null) { ref?.let(onOpen) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(24.dp))
                    Thumb(m.thumb, App.instance.extensions.sourceById(m.sourceId), Modifier.width(40.dp).height(56.dp).clip(RoundedCornerShape(8.dp)), maxWidth = 160)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            (if (m.chapters == 1) "1 capítulo" else "${m.chapters} capítulos") +
                                if (m.seconds >= 60) " · " + formatReadTime(m.seconds) else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShareBars(rows: List<Pair<String, Int>>) {
    val total = rows.sumOf { it.second }.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { (name, v) ->
            Column {
                Row {
                    Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${v * 100 / total}%", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(progress = { v.toFloat() / total }, modifier = Modifier.fillMaxWidth().height(6.dp), gapSize = 0.dp, drawStopIndicator = {})
            }
        }
    }
}

@Composable
private fun TopSources(d: Stats.Data) {
    val rows = remember(d.mangas) {
        d.mangas.values.groupBy { it.sourceId }.mapValues { e -> e.value.sumOf { it.chapters } }
            .filterValues { it > 0 }.entries.sortedByDescending { it.value }
            .map { (id, v) -> (App.instance.extensions.sourceById(id)?.name ?: "Fonte removida") to v }
    }
    if (rows.isEmpty()) return
    val shown = rows.take(4) + if (rows.size > 4) listOf("Outras" to rows.drop(4).sumOf { it.second }) else emptyList()
    StatsCard("Fontes que você mais usa") { ShareBars(shown) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Genres(d: Stats.Data) {
    // gêneros vêm do cache de detalhes das obras (pesa pelos capítulos lidos)
    val genres = remember(d.mangas) {
        val count = HashMap<String, Int>()
        d.mangas.forEach { (key, m) ->
            val g = com.rungo.manhwa.data.MetaCache.get(key)?.genre ?: return@forEach
            g.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.forEach {
                val name = it.replaceFirstChar { ch -> ch.uppercase() }
                count[name] = (count[name] ?: 0) + m.chapters.coerceAtLeast(1)
            }
        }
        count.entries.sortedByDescending { it.value }.take(8)
    }
    if (genres.isEmpty()) return
    StatsCard("Gêneros favoritos") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            genres.forEachIndexed { i, (name, _) ->
                Text(
                    name,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun Hours(d: Stats.Data) {
    val h = d.byHour
    if (h.sum() == 0) return
    val parts = listOf(
        "Madrugada (0h–6h)" to (0..5), "Manhã (6h–12h)" to (6..11),
        "Tarde (12h–18h)" to (12..17), "Noite (18h–24h)" to (18..23),
    ).map { (name, r) -> name to r.sumOf { h.getOrElse(it) { 0 } } }
    val peak = parts.maxBy { it.second }.first.substringBefore(" (").lowercase(PT)
    val max = parts.maxOf { it.second }.coerceAtLeast(1)
    val total = parts.sumOf { it.second }.coerceAtLeast(1)
    val c = MaterialTheme.colorScheme
    StatsCard("Quando você lê", trailing = "mais de $peak") {
        Row(Modifier.fillMaxWidth().height(140.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            parts.forEach { (name, v) ->
                val top = v == max && v > 0
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    Text("${v * 100 / total}%", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier.fillMaxWidth().height((64f * v / max).coerceAtLeast(4f).dp).clip(RoundedCornerShape(8.dp))
                            .background(if (v == 0) c.surfaceContainerHighest else if (top) c.primary else c.primary.copy(alpha = 0.55f)),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(name.substringBefore(" ("), style = MaterialTheme.typography.labelMedium, color = if (top) c.primary else c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(name.substringAfter("(").trimEnd(')'), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}
