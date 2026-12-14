package com.rungo.manhwa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.em
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.rungo.manhwa.App
import com.rungo.manhwa.data.LANG_OPTIONS
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

/* ---------- Forma que morfa (MaterialShapes + androidx.graphics.shapes.Morph) ---------- */

/**
 * Desenha uma forma Expressive que passa de uma [MaterialShapes] para a próxima (morph),
 * segurando cada uma um pouco e girando devagar.
 */
@Composable
fun MorphingShape(
    shapes: List<RoundedPolygon>,
    color: Color,
    modifier: Modifier = Modifier,
    stepMs: Int = 1600,
    spin: Boolean = true,
) {
    val morphs = remember(shapes) { shapes.indices.map { Morph(shapes[it], shapes[(it + 1) % shapes.size]) } }
    // limites somados de todas as formas, para centralizar/escalar igual em todo o ciclo
    val bounds = remember(shapes) {
        val b = shapes.map { it.calculateBounds() }
        floatArrayOf(b.minOf { it[0] }, b.minOf { it[1] }, b.maxOf { it[2] }, b.maxOf { it[3] })
    }
    val tr = rememberInfiniteTransition(label = "morph")
    val phase by tr.animateFloat(
        0f, shapes.size.toFloat(),
        infiniteRepeatable(tween(stepMs * shapes.size, easing = LinearEasing)),
        label = "phase",
    )
    val rot by tr.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(stepMs * shapes.size * 2, easing = LinearEasing)),
        label = "rot",
    )
    val path = remember { Path() }
    Canvas(modifier) {
        val i = phase.toInt().coerceIn(0, shapes.lastIndex)
        val local = phase - i
        val p = FastOutSlowInEasing.transform(((local - 0.4f) / 0.6f).coerceIn(0f, 1f))
        path.reset()
        val cubics = morphs[i].asCubics(p)
        cubics.firstOrNull()?.let { path.moveTo(it.anchor0X, it.anchor0Y) }
        cubics.forEach { c -> path.cubicTo(c.control0X, c.control0Y, c.control1X, c.control1Y, c.anchor1X, c.anchor1Y) }
        path.close()
        val w = bounds[2] - bounds[0]
        val h = bounds[3] - bounds[1]
        val sc = min(size.width / w, size.height / h)
        rotate(if (spin) rot else 0f) {
            translate(size.width / 2 - (bounds[0] + w / 2) * sc, size.height / 2 - (bounds[1] + h / 2) * sc) {
                scale(sc, sc, pivot = Offset.Zero) { drawPath(path, color) }
            }
        }
    }
}

/** Forma que morfa com um ícone no meio. */
@Composable
fun MorphIcon(
    shapes: List<RoundedPolygon>,
    icon: ImageVector,
    size: Dp,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    content: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    stepMs: Int = 1600,
) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        MorphingShape(shapes, container, Modifier.fillMaxSize(), stepMs)
        Icon(icon, null, tint = content, modifier = Modifier.size(size * 0.36f))
    }
}

/* ---------- Fluxo de boas-vindas: apresentação → idiomas ---------- */

@Composable
fun WelcomeScreen() {
    val settings = App.instance.settings
    // ao reabrir "Idiomas" (já viu a apresentação), vai direto à escolha
    var step by rememberSaveable { mutableIntStateOf(if (settings.introSeen.value) 1 else 0) }
    var chosenLangs by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = step,
        transitionSpec = {
            val fwd = targetState > initialState
            (slideInHorizontally(motion.defaultSpatialSpec()) { if (fwd) it / 3 else -it / 3 } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                (slideOutHorizontally(motion.defaultSpatialSpec()) { if (fwd) -it / 3 else it / 3 } + fadeOut(motion.fastEffectsSpec()))
        },
        label = "welcome",
    ) { s ->
        if (s == 0) {
            IntroPager(onDone = {
                settings.setIntroSeen()
                step = 1
            })
        } else if (s == 1) {
            val reopened = settings.langs.value.isNotEmpty()
            LanguagesStep(
                onBack = if (reopened) ({ settings.cancelReopen() }) else ({ step = 0 }),
                // reabrir "Idiomas" pelos Ajustes não repete a escolha de gêneros (ela tem linha própria lá)
                onContinue = { l -> if (reopened) settings.finishOnboarding(l) else { chosenLangs = l.toList(); step = 2 } },
            )
        } else {
            GenresStep(
                pt = chosenLangs.isEmpty() || chosenLangs.any { it == "pt" || it == "es" },
                onBack = { step = 1 },
                onContinue = { settings.finishOnboarding(chosenLangs.toSet()) },
            )
        }
    }
}

private class IntroPage(
    val title: String,
    val body: String,
    val icon: ImageVector,
    val shapes: List<RoundedPolygon>,
)

@Composable
private fun IntroPager(onDone: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val pages = remember {
        listOf(
            IntroPage(
                "Komi",
                "Seus manhwas, manhuas e mangás favoritos, de várias fontes, num só lugar. De graça.",
                BookOpenIcon,
                listOf(MaterialShapes.Cookie9Sided, MaterialShapes.Flower, MaterialShapes.SoftBurst, MaterialShapes.Clover8Leaf),
            ),
            IntroPage(
                "Centenas de fontes",
                "Escolha os idiomas e o app instala sozinho as fontes de leitura. Nada de configurar nada.",
                ExploreIcon,
                listOf(MaterialShapes.Pentagon, MaterialShapes.Gem, MaterialShapes.Cookie6Sided),
            ),
            IntroPage(
                "Leitor vertical",
                "Feito para webtoon: rolagem contínua, tela cheia, zoom com pinça e o próximo capítulo a um toque.",
                SkipNextIcon,
                listOf(MaterialShapes.Pill, MaterialShapes.Oval, MaterialShapes.Arch),
            ),
            IntroPage(
                "Seu progresso salvo",
                "Favoritos, histórico e capítulos lidos ficam marcados. Continue de onde parou direto do Início.",
                Icons.Default.Favorite,
                listOf(MaterialShapes.Heart, MaterialShapes.Cookie12Sided, MaterialShapes.Puffy),
            ),
        )
    }
    val pager = rememberPagerState { pages.size }
    val last = pager.currentPage == pages.lastIndex

    Column(Modifier.fillMaxSize().safeDrawingPadding().centeredMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDone, modifier = Modifier.heightIn(min = 48.dp)) { Text("Pular") }
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { i ->
            val page = pages[i]
            val off = (pager.currentPage - i) + pager.currentPageOffsetFraction
            Column(
                Modifier.fillMaxSize().padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier.graphicsLayer {
                        // paralaxe: a forma anda mais devagar que o texto e encolhe ao sair
                        translationX = off * size.width * 0.35f
                        val s = 1f - 0.25f * min(1f, abs(off))
                        scaleX = s
                        scaleY = s
                    },
                ) {
                    MorphIcon(
                        page.shapes,
                        page.icon,
                        if (i == 0) 240.dp else 200.dp,
                        container = if (i % 2 == 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                        content = if (i % 2 == 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
                Spacer(Modifier.height(40.dp))
                Text(
                    page.title,
                    style = if (i == 0) MaterialTheme.typography.displayMediumEmphasized else MaterialTheme.typography.headlineLargeEmphasized,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    page.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // indicador de página: pílula larga na atual
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pages.indices.forEach { i ->
                    val w by animateDpAsState(if (pager.currentPage == i) 28.dp else 8.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "dot")
                    Box(
                        Modifier
                            .size(width = w, height = 8.dp)
                            .clip(CircleShape)
                            .background(
                                if (pager.currentPage == i) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHighest,
                            ),
                    )
                }
            }
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                },
                modifier = Modifier.height(64.dp).width(if (last) 180.dp else 150.dp),
                shapes = ButtonDefaults.shapes(),
            ) { Text(if (last) "Começar" else "Próximo", style = MaterialTheme.typography.titleMediumEmphasized) }
        }
    }
}

@Composable
private fun LanguagesStep(onBack: () -> Unit, onContinue: (Set<String>) -> Unit) {
    val settings = App.instance.settings
    var selected by rememberSaveable { mutableStateOf(settings.langs.value.ifEmpty { setOf("pt") }.toList()) }
    BackHandler(onBack = onBack)

    Column(Modifier.fillMaxSize().safeDrawingPadding().centeredMaxWidth().padding(horizontal = 20.dp)) {
        IconButton(onClick = onBack, modifier = Modifier.padding(top = 4.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
        }
        Text("Em quais idiomas você quer ler?", style = MaterialTheme.typography.headlineMediumEmphasized)
        Spacer(Modifier.height(8.dp))
        Text(
            "As fontes desses idiomas são preparadas automaticamente (Português inclui pt e pt-BR). " +
                "Pode escolher vários e mudar depois em Mais.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(LANG_OPTIONS) { i, opt ->
                val on = opt.bases.all { it in selected }
                fun toggle() {
                    selected = if (on) selected - opt.bases.toSet() else (selected + opt.bases).distinct()
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(groupShape(i, LANG_OPTIONS.size))
                        .background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { toggle() }
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(opt.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Checkbox(checked = on, onCheckedChange = { toggle() })
                }
            }
        }
        val nsfw by settings.allowNsfw.collectAsState()
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable { settings.setAllowNsfw(!nsfw) }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Text("Incluir fontes +18", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = nsfw, onCheckedChange = { settings.setAllowNsfw(it) })
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { onContinue(selected.toSet()) },
            enabled = selected.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).height(64.dp),
            shapes = ButtonDefaults.shapes(),
        ) { Text("Continuar", style = MaterialTheme.typography.titleMediumEmphasized) }
    }
}

/** Boas-vindas, 3º passo: o que a pessoa quer ver. Tudo marcado; desmarcar esconde o gênero. */
@Composable
private fun GenresStep(pt: Boolean, onBack: () -> Unit, onContinue: () -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().safeDrawingPadding().centeredMaxWidth().padding(horizontal = 20.dp)) {
        IconButton(onClick = onBack, modifier = Modifier.padding(top = 4.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("O que você quer ver?", style = MaterialTheme.typography.headlineMediumEmphasized, modifier = Modifier.weight(1f, fill = false))
            BetaTag(Modifier.padding(start = 10.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Desmarque os gêneros que não te interessam: eles não aparecem no Início, no Feed nem nas buscas. " +
                "Dá para mudar depois em Mais → Leitura → Gêneros.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        GenrePicker(pt, Modifier.weight(1f).verticalScroll(androidx.compose.foundation.rememberScrollState()))
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onContinue,
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).height(64.dp),
            shapes = ButtonDefaults.shapes(),
        ) { Text("Continuar", style = MaterialTheme.typography.titleMediumEmphasized) }
    }
}

/* ---------- Preparando (instalação das fontes em tela cheia) ---------- */

private enum class PrepPhase { WORKING, DONE, ERROR }

private val TIPS = listOf(
    "Não feche o app enquanto preparamos suas fontes.",
    "Você pode trocar os idiomas depois, em Mais → Idiomas.",
    "Toque no [book] dos destaques do Início para ler na hora.",
    "Capítulos lidos ficam marcados com o olho [eye] e mais escuros.",
    "Puxe a lista do Início para baixo para atualizar.",
    "No leitor, toque na página para mostrar ou esconder os controles.",
    "Toque em Favoritar para guardar a obra na Biblioteca.",
)

/** Dica com ícones no meio do texto: "[book]" e "[eye]" viram os ícones do app. */
@Composable
private fun TipText(tip: String) {
    val icons = mapOf("book" to BookOpenIcon, "eye" to EyeIcon)
    val text = androidx.compose.ui.text.buildAnnotatedString {
        var i = 0
        Regex("""\[(\w+)]""").findAll(tip).forEach { m ->
            append(tip.substring(i, m.range.first))
            if (m.groupValues[1] in icons) appendInlineContent(m.groupValues[1], "·") else append(m.value)
            i = m.range.last + 1
        }
        append(tip.substring(i))
    }
    val inline = icons.mapValues { (_, icon) ->
        androidx.compose.foundation.text.InlineTextContent(
            androidx.compose.ui.text.Placeholder(
                1.25.em, 1.25.em, androidx.compose.ui.text.PlaceholderVerticalAlign.TextCenter,
            ),
        ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxSize()) }
    }
    Text(text, style = MaterialTheme.typography.bodyMedium, minLines = 2, inlineContent = inline)
}

@Composable
fun PreparingScreen() {
    val app = App.instance
    val settings = app.settings
    val mgr = app.extensions
    val auto = app.autoInstaller
    val haptic = LocalHapticFeedback.current
    val st by auto.state.collectAsState()
    val ready by mgr.ready.collectAsState()
    val available by mgr.available.collectAsState()
    val indexLoading by mgr.loading.collectAsState()
    val indexError by mgr.error.collectAsState()
    val installed by mgr.installed.collectAsState()
    val langs by settings.langs.collectAsState()
    val nsfw by settings.allowNsfw.collectAsState()

    var sawRunning by remember { mutableStateOf(false) }
    var startedAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            now = System.currentTimeMillis()
        }
    }
    LaunchedEffect(st.running) { if (st.running) sawRunning = true }
    val readyCount = remember(installed, langs, nsfw, available) { mgr.visibleSources(installed, langs, nsfw).size }

    val indexFailed = available.isEmpty() && indexError != null && !indexLoading
    val phase = when {
        st.running -> PrepPhase.WORKING
        indexFailed -> PrepPhase.ERROR
        sawRunning && (st.offline || (st.failed > 0 && readyCount == 0)) -> PrepPhase.ERROR
        sawRunning -> PrepPhase.DONE
        // nada a instalar (ex.: idiomas iguais): conclui depois de um instante
        ready && available.isNotEmpty() && !indexLoading && now - startedAt > 2500 -> PrepPhase.DONE
        else -> PrepPhase.WORKING
    }
    LaunchedEffect(phase) {
        if (phase == PrepPhase.DONE) {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            delay(2400)
            settings.finishPreparing()
        }
    }
    // voltar = continuar em segundo plano (a Home mostra o progresso)
    BackHandler { settings.finishPreparing() }

    var tip by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(4000)
            tip = (tip + 1) % TIPS.size
        }
    }
    val motion = MaterialTheme.motionScheme

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        AnimatedContent(
            targetState = phase,
            transitionSpec = {
                (scaleIn(motion.defaultSpatialSpec(), initialScale = 0.6f) + fadeIn(motion.defaultEffectsSpec())) togetherWith
                    fadeOut(motion.fastEffectsSpec())
            },
            label = "prepIcon",
        ) { p ->
            when (p) {
                PrepPhase.WORKING -> MorphIcon(
                    listOf(
                        MaterialShapes.Cookie9Sided, MaterialShapes.Pentagon, MaterialShapes.SoftBurst,
                        MaterialShapes.Clover4Leaf, MaterialShapes.Oval, MaterialShapes.Sunny,
                    ),
                    BookOpenIcon,
                    220.dp,
                    container = MaterialTheme.colorScheme.primary,
                    content = MaterialTheme.colorScheme.onPrimary,
                    stepMs = 1100,
                )
                PrepPhase.DONE -> ShapeIcon(
                    Icons.Default.Check,
                    shape = MaterialShapes.Cookie12Sided.toShape(),
                    size = 220.dp,
                    container = MaterialTheme.colorScheme.primary,
                    content = MaterialTheme.colorScheme.onPrimary,
                )
                PrepPhase.ERROR -> ShapeIcon(
                    Icons.Default.Warning,
                    shape = MaterialShapes.SoftBurst.toShape(),
                    size = 200.dp,
                    container = MaterialTheme.colorScheme.errorContainer,
                    content = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
        Spacer(Modifier.height(36.dp))
        Text(
            when (phase) {
                PrepPhase.WORKING -> "Preparando suas fontes"
                PrepPhase.DONE -> "Tudo pronto!"
                PrepPhase.ERROR -> "Não deu para preparar"
            },
            style = MaterialTheme.typography.headlineLargeEmphasized,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            when {
                phase == PrepPhase.ERROR -> "Parece que você está sem internet. Conecte-se e tente de novo."
                phase == PrepPhase.DONE -> if (readyCount > 0) "$readyCount fontes prontas para ler." else "Nenhuma fonte nova era necessária."
                st.running && st.total > 0 -> "Instalando ${st.done} de ${st.total}" + (st.lastName?.let { "\nPronta: $it" } ?: "")
                else -> "Baixando a lista de fontes…"
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            minLines = 2,
        )
        Spacer(Modifier.height(20.dp))
        if (phase == PrepPhase.WORKING) {
            if (st.running && st.total > 0) {
                LinearWavyProgressIndicator(
                    progress = { st.done.toFloat() / st.total },
                    modifier = Modifier.fillMaxWidth().height(14.dp),
                )
            } else {
                LinearWavyProgressIndicator(Modifier.fillMaxWidth().height(14.dp))
            }
        } else {
            Spacer(Modifier.height(14.dp))
        }
        Spacer(Modifier.weight(1f))

        // dicas rotativas
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(40.dp).clip(MaterialShapes.Cookie6Sided.toShape()).background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(22.dp)) }
            Spacer(Modifier.width(14.dp))
            AnimatedContent(
                targetState = tip,
                transitionSpec = {
                    (slideInVertically(motion.defaultSpatialSpec()) { it / 2 } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                        (slideOutVertically(motion.defaultSpatialSpec()) { -it / 2 } + fadeOut(motion.fastEffectsSpec()))
                },
                modifier = Modifier.weight(1f),
                label = "tip",
            ) { t ->
                TipText(TIPS[t])
            }
        }
        Spacer(Modifier.height(16.dp))
        when (phase) {
            PrepPhase.DONE -> Button(
                onClick = { settings.finishPreparing() },
                modifier = Modifier.fillMaxWidth().height(64.dp),
                shapes = ButtonDefaults.shapes(),
            ) { Text("Começar a ler", style = MaterialTheme.typography.titleMediumEmphasized) }
            PrepPhase.ERROR -> {
                Button(
                    onClick = {
                        auto.retry()
                        sawRunning = false
                        startedAt = System.currentTimeMillis()
                    },
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Tentar de novo", style = MaterialTheme.typography.titleMediumEmphasized) }
                TextButton(onClick = { settings.finishPreparing() }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Continuar mesmo assim")
                }
            }
            PrepPhase.WORKING -> {
                // só depois de algumas fontes prontas dá para sair e ler enquanto o resto instala
                if (readyCount >= 5) {
                    OutlinedButton(
                        onClick = { settings.finishPreparing() },
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) { Text("Continuar em segundo plano ($readyCount prontas)") }
                } else {
                    Spacer(Modifier.height(56.dp))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
