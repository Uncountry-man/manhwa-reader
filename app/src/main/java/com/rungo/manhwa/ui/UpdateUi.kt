package com.rungo.manhwa.ui

import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App
import com.rungo.manhwa.data.Updater

/** Abre a tela de atualização quando o [Updater] encontra versão nova (ao abrir o app ou pela tela Mais). */
@Composable
fun UpdatePrompt() {
    val updater = App.instance.updater
    // checa ao abrir e sempre que o app volta para a frente
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.currentStateFlow.collect { if (it == androidx.lifecycle.Lifecycle.State.RESUMED) updater.autoCheck() }
    }
    val release by updater.prompt.collectAsState()
    var last by remember { mutableStateOf<Updater.Release?>(null) }
    if (release != null) last = release
    AnimatedVisibility(
        visible = release != null,
        enter = fadeIn() + slideInVertically { it / 6 },
        exit = fadeOut() + slideOutVertically { it / 6 },
    ) {
        last?.let { UpdateScreen(it) }
    }
}

/** Tela cheia: versão nova, changelog (markdown da Release) e o botão de atualizar com progresso. */
@Composable
private fun UpdateScreen(release: Updater.Release) {
    val updater = App.instance.updater
    val ctx = LocalContext.current
    val state by updater.state.collectAsState()
    val busy = state is Updater.State.Downloading || state is Updater.State.Installing
    // obrigatória: voltar só minimiza o app, não deixa usar sem atualizar
    val activity = ctx as? android.app.Activity
    BackHandler { activity?.moveTaskToBack(true) }
    val spin = rememberInfiniteTransition(label = "upd")
    val rot by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(20_000, easing = LinearEasing)), label = "rot")
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Text(
                "Atualização obrigatória",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            )
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).centeredMaxWidth()
                    .padding(horizontal = 24.dp),
            ) {
                Spacer(Modifier.height(12.dp))
                Box(Modifier.size(112.dp).align(Alignment.CenterHorizontally), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.matchParentSize()
                            .graphicsLayer { rotationZ = rot }
                            .clip(MaterialShapes.Cookie9Sided.toShape())
                            .background(MaterialTheme.colorScheme.tertiaryContainer),
                    )
                    Icon(UpdateIcon, null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(48.dp))
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    "Nova versão disponível",
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                    VersionChip(updater.currentVersion, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("  →  ", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    VersionChip(release.version, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                }
                release.apk?.size?.takeIf { it > 0 }?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Download de %.1f MB".format(it / 1048576.0),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                Spacer(Modifier.height(24.dp))
                Text("O que mudou", style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
                val notes = release.body?.trim().orEmpty().ifEmpty { "Sem notas para esta versão." }
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(20.dp),
                ) {
                    Text(rememberRichText(notes), style = MaterialTheme.typography.bodyLarge)
                }
                Spacer(Modifier.height(24.dp))
            }
            // rodapé fixo: progresso / erro + ações
            Column(Modifier.fillMaxWidth().centeredMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp, top = 8.dp)) {
                when (val s = state) {
                    is Updater.State.Downloading -> {
                        Text(
                            if (s.progress >= 0) "Baixando… ${(s.progress * 100).toInt()}%" else "Baixando…",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Spacer(Modifier.height(8.dp))
                        if (s.progress >= 0) LinearWavyProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                        else LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                        Spacer(Modifier.height(16.dp))
                    }
                    is Updater.State.Failed -> {
                        Text(s.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(12.dp))
                    }
                    else -> Unit
                }
                Button(
                    onClick = {
                        if (!updater.canInstall()) {
                            Toast.makeText(ctx, "Permita instalar apps desta fonte e volte para atualizar", Toast.LENGTH_LONG).show()
                            ctx.startActivity(updater.installPermissionIntent())
                        } else {
                            updater.download(release)
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(
                        when (state) {
                            is Updater.State.Downloading -> "Baixando…"
                            is Updater.State.Installing -> "Instalando…"
                            is Updater.State.Failed -> "Tentar de novo"
                            else -> "Atualizar agora"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Para continuar usando o app, instale a nova versão.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun VersionChip(text: String, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = fg,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(bg).padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

/** Subtítulo da linha "Atualizações" em Mais, conforme o estado do [Updater]. */
fun updateSubtitle(s: Updater.State, current: String): String = when (s) {
    Updater.State.Idle -> "Versão $current · toque para verificar"
    Updater.State.Checking -> "Verificando…"
    Updater.State.UpToDate -> "Você está na versão mais recente ($current)"
    is Updater.State.Available -> "Nova versão ${s.release.version} disponível · toque para atualizar"
    is Updater.State.Downloading -> if (s.progress >= 0) "Baixando ${s.release.version}… ${(s.progress * 100).toInt()}%" else "Baixando ${s.release.version}…"
    is Updater.State.Installing -> "Instalando ${s.release.version}…"
    is Updater.State.Failed -> s.message
}

/** Barra de progresso do download (aparece embaixo da linha em Mais). */
@Composable
fun UpdateProgress(s: Updater.State) {
    if (s is Updater.State.Downloading) {
        Spacer(Modifier.height(8.dp))
        if (s.progress >= 0) LinearWavyProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
        else LinearWavyProgressIndicator(Modifier.fillMaxWidth())
    }
}

/** Na abertura depois de uma falha: pede para enviar o relatório (issue no GitHub ou compartilhar). */
@Composable
fun CrashPrompt() {
    val crashes = App.instance.crashes
    val report by crashes.pending.collectAsState()
    val ctx = LocalContext.current
    val r = report ?: return
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { crashes.dismiss() },
        icon = { Icon(BugIcon, null) },
        title = { Text("O app fechou inesperadamente") },
        text = {
            Column {
                Text("Enviar o relatório ajuda a corrigir o problema na próxima atualização. Ele não tem dados pessoais, só o erro e o modelo do aparelho.")
                Spacer(Modifier.height(12.dp))
                Text(
                    r.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                runCatching { ctx.startActivity(crashes.issueIntent(r)) }
                crashes.dismiss()
            }) { Text("Enviar no GitHub") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    runCatching { ctx.startActivity(crashes.shareIntent(r)) }
                    crashes.dismiss()
                }) { Text("Compartilhar") }
                TextButton(onClick = { crashes.dismiss() }) { Text("Agora não") }
            }
        },
    )
}
