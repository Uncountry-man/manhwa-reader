package com.rungo.manhwa.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.data.Achievements
import com.rungo.manhwa.data.Achievements.Kind
import com.rungo.manhwa.data.Achievements.Tier
import com.rungo.manhwa.data.Stats
import kotlinx.coroutines.delay

fun Tier.color(): Color = when (this) {
    Tier.BRONZE -> Color(0xFFCD7F32)
    Tier.SILVER -> Color(0xFF9EB2BF)
    Tier.GOLD -> Color(0xFFF5B400)
}

fun Kind.icon(): ImageVector = when (this) {
    Kind.CHAPTERS -> BookOpenIcon
    Kind.STREAK -> FireIcon
    Kind.MARATHON -> StatsIcon
    Kind.TIME -> HistoryIcon
    Kind.CAUGHT_UP -> DoneAllIcon
    Kind.NIGHT -> NightIcon
    Kind.MORNING -> LightbulbIcon
    Kind.SOURCES -> ExploreIcon
    Kind.MANGAS -> LibraryIcon
    Kind.FAVORITES -> Icons.Default.Favorite
}

/** Medalha redonda: colorida se desbloqueada; cinza com anel de progresso se não. */
@Composable
fun Medal(def: Achievements.Def, unlocked: Boolean, progress: Float, size: Dp = 56.dp) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (!unlocked) CircularProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxSize(),
            color = def.tier.color().copy(alpha = 0.8f),
            trackColor = c.surfaceContainerHighest,
            strokeWidth = 3.dp,
            gapSize = 0.dp,
        )
        val inner = size - 10.dp
        Box(
            Modifier.size(inner).clip(CircleShape)
                .background(if (unlocked) def.tier.color() else c.surfaceContainerHigh)
                .then(if (unlocked) Modifier.border(2.dp, Color.White.copy(alpha = 0.5f), CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (unlocked) def.kind.icon() else Icons.Default.Lock, null,
                tint = if (unlocked) Color.White else c.outline,
                modifier = Modifier.size(inner * 0.5f),
            )
        }
    }
}

/** Seção "Conquistas" da tela de Estatísticas. */
@Composable
fun AchievementsSection() {
    val unlocked by Achievements.unlocked.collectAsState()
    // recalcula o progresso quando as estatísticas mudam
    val data by Stats.data.collectAsState()
    val streak by Stats.streak.collectAsState()
    val ctx = remember(data, streak) { Achievements.ctx() }
    var open by remember { mutableStateOf<Achievements.Def?>(null) }
    val defs = Achievements.all.sortedWith(compareByDescending<Achievements.Def> { it.id in unlocked }.thenBy { -(it.value(ctx).toFloat() / it.target) })

    open?.let { d ->
        val at = unlocked[d.id]
        val v = d.value(ctx).coerceAtMost(d.target)
        AlertDialog(
            onDismissRequest = { open = null },
            icon = { Medal(d, at != null, v.toFloat() / d.target, 72.dp) },
            title = { Text(d.title, textAlign = TextAlign.Center) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(d.desc, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    if (at != null) {
                        Text(
                            "Desbloqueada em " + java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, java.util.Locale.forLanguageTag("pt-BR")).format(java.util.Date(at)),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        LinearProgressIndicator(progress = { v.toFloat() / d.target }, modifier = Modifier.fillMaxWidth().height(8.dp), drawStopIndicator = {})
                        Spacer(Modifier.height(6.dp))
                        Text("$v de ${d.target}", style = MaterialTheme.typography.labelLarge)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = null }) { Text("Fechar") } },
        )
    }

    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Conquistas", style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.weight(1f))
            Text("${unlocked.size} de ${Achievements.all.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        defs.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                row.forEach { d ->
                    val done = d.id in unlocked
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { open = d }.padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Medal(d, done, (d.value(ctx).toFloat() / d.target).coerceIn(0f, 1f))
                        Spacer(Modifier.height(6.dp))
                        Text(
                            d.title, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = if (done) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 2.dp),
                        )
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Aviso que desce no topo do app (qualquer tela) quando uma conquista é desbloqueada. */
@Composable
fun AchievementToast() {
    val nav = LocalNav.current
    val haptic = LocalHapticFeedback.current
    var current by remember { mutableStateOf<Achievements.Unlock?>(null) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        Achievements.events.collect { u ->
            current = u
            visible = true
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            delay(4_500)
            visible = false
            delay(400)
        }
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 12.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically { -it } + fadeIn() + scaleIn(initialScale = 0.85f),
            exit = slideOutVertically { -it } + fadeOut(),
        ) {
            val u = current ?: return@AnimatedVisibility
            val first = u.defs.first()
            val spin = remember { Animatable(-25f) }
            LaunchedEffect(Unit) {
                spin.animateTo(15f, tween(200))
                spin.animateTo(0f, spring(dampingRatio = 0.35f))
            }
            Row(
                Modifier
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.inverseSurface)
                    .clickable { visible = false; if (nav.current !is Screen.Stats) nav.push(Screen.Stats()) }
                    .padding(start = 10.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.graphicsLayer { rotationZ = spin.value }) { Medal(first, true, 1f, 48.dp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f, fill = false)) {
                    Text(
                        if (u.defs.size == 1) "Conquista desbloqueada!" else "${u.defs.size} conquistas desbloqueadas!",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.8f),
                    )
                    Text(
                        u.defs.joinToString(", ") { it.title },
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
