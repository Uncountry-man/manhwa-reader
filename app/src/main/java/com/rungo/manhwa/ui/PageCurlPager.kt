package com.rungo.manhwa.ui

import android.graphics.BlurMaskFilter
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Estado da paginação com animação de folhear (Page Curl estilo Google Play Livros).
 *
 * Mantém a página atual, o destino de animações encadeadas (ex.: vários toques seguidos)
 * e o estado visual da dobra em andamento:
 * - [turningPage]: índice da página que está fisicamente dobrando por cima.
 * - [underPage]: índice da página revelada por baixo.
 * - [progress]: 0f = [turningPage] totalmente fechada; 1f = [turningPage] totalmente virada para fora à esquerda.
 * - [tilt]: inclinação da dobra (-1f puxando pelo topo .. +1f puxando por baixo), dando o formato
 *   de canto de folha levantando como num livro real.
 */
@Stable
class PageCurlState(
    initialPage: Int,
    pageCountProvider: () -> Int,
) {
    private val pageCountProviderState = mutableStateOf(pageCountProvider)
    val pageCount: Int get() = pageCountProviderState.value().coerceAtLeast(1)

    var currentPage by mutableIntStateOf(initialPage.coerceIn(0, (pageCountProvider() - 1).coerceAtLeast(0)))
        internal set

    var targetPage by mutableIntStateOf(currentPage)
        internal set

    /** Página que está dobrando por cima durante um arrasto ou animação, ou -1 quando parado. */
    var turningPage by mutableIntStateOf(-1)
        internal set

    /** Página visível por baixo durante a dobra, ou -1 quando parado. */
    var underPage by mutableIntStateOf(-1)
        internal set

    /** Direção do giro atual: +1 avançando (dobrando para esquerda), -1 voltando (desdobrando da esquerda). */
    internal var turnDirection by mutableIntStateOf(0)

    /** Progresso da dobra de [turningPage]: 0f = fechada, 1f = completamente virada à esquerda. */
    var progress by mutableFloatStateOf(0f)
        internal set

    /** Inclinação vertical da linha de dobra (-1f = canto superior, 0f = reta, +1f = canto inferior). */
    var tilt by mutableFloatStateOf(0.35f)
        internal set

    /** True enquanto há uma dobra visível (arrasto ou animação). */
    val isTurning: Boolean get() = turningPage >= 0 && underPage >= 0

    internal var animJob: Job? = null
    private var turnSeq: Int = 0

    fun updatePageCountProvider(provider: () -> Int) {
        pageCountProviderState.value = provider
        val maxIdx = (pageCount - 1).coerceAtLeast(0)
        if (currentPage > maxIdx) currentPage = maxIdx
        if (targetPage > maxIdx) targetPage = maxIdx
    }

    /** Pula instantaneamente para a página [page] (usado pelo slider vertical). */
    fun snapToPage(page: Int) {
        turnSeq++
        animJob?.cancel()
        animJob = null
        val clamped = page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        currentPage = clamped
        targetPage = clamped
        turningPage = -1
        underPage = -1
        turnDirection = 0
        progress = 0f
    }

    /** Alias compatível com PagerState. */
    fun scrollToPage(page: Int) = snapToPage(page)

    /**
     * Anima o folhear até [page].
     * Se for uma página adjacente (+1 ou -1), executa o Page Curl completo com inclinação natural.
     * Se houver toques rápidos seguidos, conclui a virada anterior e inicia a próxima suavemente.
     */
    suspend fun animateScrollToPage(page: Int, preferredTilt: Float = 0.36f) {
        val mySeq = ++turnSeq
        val prevJob = animJob
        animJob = currentCoroutineContext()[Job]
        if (prevJob != animJob) prevJob?.cancel()

        val maxIdx = (pageCount - 1).coerceAtLeast(0)
        val dest = page.coerceIn(0, maxIdx)
        if (dest == currentPage && !isTurning) return

        // Se já havia uma dobra em andamento e o usuário pediu outra página, fecha a anterior na hora
        if (isTurning) {
            if (turnDirection > 0 && underPage in 0..maxIdx) {
                currentPage = underPage
            } else if (turnDirection < 0 && turningPage in 0..maxIdx) {
                currentPage = turningPage
            }
            turningPage = -1
            underPage = -1
            turnDirection = 0
            progress = 0f
        }

        if (dest == currentPage) {
            targetPage = dest
            return
        }

        targetPage = dest
        val forward = dest > currentPage
        val fromPage = (if (forward) dest - 1 else dest + 1).coerceIn(0, maxIdx)
        currentPage = fromPage

        try {
            if (forward) {
                turningPage = currentPage
                underPage = dest
                turnDirection = 1
                tilt = preferredTilt
                progress = 0.001f
                animate(
                    initialValue = 0.001f,
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 420, easing = CurlTurnEasing),
                ) { v, _ -> if (mySeq == turnSeq) progress = v }
                if (mySeq == turnSeq) currentPage = dest
            } else {
                turningPage = dest
                underPage = currentPage
                turnDirection = -1
                tilt = preferredTilt
                progress = 0.999f
                animate(
                    initialValue = 0.999f,
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 420, easing = CurlTurnEasing),
                ) { v, _ -> if (mySeq == turnSeq) progress = v }
                if (mySeq == turnSeq) currentPage = dest
            }
        } finally {
            if (mySeq == turnSeq) {
                turningPage = -1
                underPage = -1
                turnDirection = 0
                progress = 0f
                targetPage = currentPage
            }
        }
    }

    internal fun startDrag(direction: Int, initialTilt: Float): Boolean {
        turnSeq++
        animJob?.cancel()
        animJob = null
        val maxIdx = (pageCount - 1).coerceAtLeast(0)
        if (direction > 0) {
            if (currentPage >= maxIdx) return false
            turningPage = currentPage
            underPage = currentPage + 1
            turnDirection = 1
            tilt = initialTilt
            targetPage = underPage
            progress = 0.001f
            return true
        } else {
            if (currentPage <= 0) return false
            turningPage = currentPage - 1
            underPage = currentPage
            turnDirection = -1
            tilt = initialTilt
            targetPage = turningPage
            progress = 0.999f
            return true
        }
    }

    internal fun updateDrag(newProgress: Float, newTilt: Float) {
        if (!isTurning) return
        tilt = tilt * 0.78f + newTilt * 0.22f
        progress = newProgress.coerceIn(0.001f, 0.999f)
    }

    internal suspend fun finishDrag(velocityPxPerSec: Float) {
        if (!isTurning) return
        val mySeq = ++turnSeq
        val dir = turnDirection
        val p = progress
        val flingThreshold = 520f // px/s

        val commit = if (dir > 0) {
            // Avançando: velocidade negativa (arrastando p/ esquerda) ou passou de 32%
            velocityPxPerSec < -flingThreshold || (velocityPxPerSec <= flingThreshold && p > 0.32f)
        } else {
            // Voltando: velocidade positiva (arrastando p/ direita) ou puxou além de 32% (p < 0.68)
            velocityPxPerSec > flingThreshold || (velocityPxPerSec >= -flingThreshold && p < 0.68f)
        }

        val targetProgress = when {
            dir > 0 && commit -> 1f
            dir > 0 && !commit -> 0f
            dir < 0 && commit -> 0f
            else -> 1f
        }
        val remaining = abs(targetProgress - p)
        val duration = (150 + remaining * 260).toInt().coerceIn(130, 400)
        val finalPage = when {
            dir > 0 && commit -> underPage
            dir < 0 && commit -> turningPage
            else -> currentPage
        }
        targetPage = finalPage

        try {
            animate(
                initialValue = p,
                targetValue = targetProgress,
                animationSpec = tween(durationMillis = duration, easing = CurlReleaseEasing),
            ) { v, _ -> if (mySeq == turnSeq) progress = v }
            if (mySeq == turnSeq) currentPage = finalPage
        } catch (e: CancellationException) {
            throw e
        } finally {
            if (mySeq == turnSeq) {
                turningPage = -1
                underPage = -1
                turnDirection = 0
                progress = 0f
                targetPage = currentPage
            }
        }
    }
}

private val CurlTurnEasing = CubicBezierEasing(0.26f, 0.08f, 0.22f, 1.0f)
private val CurlReleaseEasing = CubicBezierEasing(0.18f, 0.86f, 0.28f, 1.0f)

@Composable
fun rememberPageCurlState(
    initialPage: Int = 0,
    pageCount: () -> Int,
): PageCurlState {
    val state = remember { PageCurlState(initialPage, pageCount) }
    state.updatePageCountProvider(pageCount)
    return state
}

/**
 * Paginador horizontal com animação de folha dobrando (Page Curl), inspirada no Google Play Livros:
 * - Acompanha o dedo em tempo real (inclusive a altura do toque inclina a dobra da folha).
 * - Renderiza o verso da página refletido e translúcido com iluminação cilíndrica 3D e sombra projetada.
 * - Convive com rolagem vertical interna (só captura gestos predominantemente horizontais).
 * - Mantém as páginas vizinhas (-1, atual, +1) montadas para virada instantânea sem piscar.
 */
@Composable
fun PageCurlPager(
    state: PageCurlState,
    modifier: Modifier = Modifier,
    userScrollEnabled: Boolean = true,
    onDragStart: () -> Unit = {},
    onTap: ((position: Offset, width: Float) -> Unit)? = null,
    pageContent: @Composable (page: Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val topPageLayer = rememberGraphicsLayer()

    // Reutilizados por frame para evitar alocações durante o arrasto
    val drawResources = remember { CurlDrawResources() }

    val pageCount = state.pageCount
    val cur = state.currentPage.coerceIn(0, pageCount - 1)
    val isTurning = state.isTurning
    val activeTop = if (isTurning) state.turningPage else cur
    val activeUnder = if (isTurning) state.underPage else -1

    // Mantém vizinhas (-1, atual, +1) e as páginas sob a dobra montadas para transição instantânea
    val activePages = buildList {
        if (cur - 1 >= 0) add(cur - 1)
        add(cur)
        if (cur + 1 < pageCount) add(cur + 1)
        if (activeTop in 0 until pageCount && activeTop !in this) add(activeTop)
        if (activeUnder in 0 until pageCount && activeUnder !in this) add(activeUnder)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(state, userScrollEnabled) {
                if (!userScrollEnabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
                    if (down.isConsumed) return@awaitEachGesture

                    val downPos = down.position
                    val downTime = down.uptimeMillis
                    val pointerId = down.id
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, downPos)

                    var dragging = false
                    var dragDirection = 0
                    var startDragX = downPos.x
                    var canceledByVertical = false
                    var pointerCountExceeded = false
                    var lastPos = downPos
                    var wasConsumedByChild = false

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        if (event.changes.size > 1) {
                            pointerCountExceeded = true
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            if (change.isConsumed) wasConsumedByChild = true
                            lastPos = change.position
                            velocityTracker.addPosition(change.uptimeMillis, lastPos)
                            break
                        }

                        lastPos = change.position
                        velocityTracker.addPosition(change.uptimeMillis, lastPos)

                        if (!dragging) {
                            if (change.isConsumed) {
                                wasConsumedByChild = true
                                break
                            }
                            val dx = lastPos.x - downPos.x
                            val dy = lastPos.y - downPos.y
                            val dist = sqrt(dx * dx + dy * dy)
                            if (dist > touchSlop) {
                                if (abs(dx) > abs(dy) * 1.15f) {
                                    val dir = if (dx < 0f) 1 else -1
                                    val h = size.height.coerceAtLeast(1).toFloat()
                                    val normY = ((lastPos.y / h) * 2f - 1f).coerceIn(-1f, 1f)
                                    if (state.startDrag(dir, normY * 0.72f)) {
                                        dragging = true
                                        dragDirection = dir
                                        startDragX = lastPos.x
                                        onDragStart()
                                        change.consume()
                                    } else {
                                        // Limite do capítulo (primeira ou última página)
                                        canceledByVertical = true
                                        break
                                    }
                                } else {
                                    // Gesto vertical: deixa o verticalScroll interno rolar a página
                                    canceledByVertical = true
                                    break
                                }
                            }
                        } else {
                            change.consume()
                            val w = size.width.coerceAtLeast(1).toFloat()
                            val h = size.height.coerceAtLeast(1).toFloat()
                            val span = w * 0.85f
                            val rawProgress = if (dragDirection > 0) {
                                // Avançando: arrastar para esquerda aumenta progresso 0 -> 1
                                ((startDragX - lastPos.x) / span).coerceIn(0.001f, 0.999f)
                            } else {
                                // Voltando: arrastar para direita diminui progresso 1 -> 0
                                (1f - (lastPos.x - startDragX) / span).coerceIn(0.001f, 0.999f)
                            }
                            val normY = ((lastPos.y / h) * 2f - 1f).coerceIn(-1f, 1f)
                            state.updateDrag(rawProgress, normY * 0.72f)
                        }
                    }

                    if (dragging) {
                        val vx = runCatching { velocityTracker.calculateVelocity().x }.getOrDefault(0f)
                        state.animJob = scope.launch {
                            state.finishDrag(vx)
                        }
                    } else if (!canceledByVertical && !pointerCountExceeded && !wasConsumedByChild) {
                        // Toque limpo (sem arrastar e não consumido por botões internos como "Próximo capítulo")
                        val elapsed = android.os.SystemClock.uptimeMillis() - downTime
                        val moved = (lastPos - downPos).getDistance()
                        if (moved <= touchSlop && elapsed < 400L) {
                            onTap?.invoke(downPos, size.width.toFloat())
                        }
                    }
                }
            },
    ) {
        for (p in activePages) {
            key(p) {
                val isTop = p == activeTop
                val isUnder = isTurning && p == activeUnder
                val isHiddenPreload = !isTop && !isUnder

                val layerZ = when {
                    isTop -> 2f
                    isUnder -> 1f
                    else -> 0f
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(layerZ)
                        .graphicsLayer {
                            // Páginas pré-carregadas fora de cena ficam invisíveis e fora do hit-test
                            alpha = if (isHiddenPreload) 0f else 1f
                            translationX = if (isHiddenPreload) size.width * 2f else 0f
                        }
                        .then(
                            if (isTop && isTurning) {
                                Modifier.drawWithContent {
                                    drawCurledPage(
                                        progress = state.progress,
                                        tilt = state.tilt,
                                        layer = topPageLayer,
                                        res = drawResources,
                                    )
                                }
                            } else {
                                Modifier
                            },
                        )
                        .background(Color.Black),
                ) {
                    pageContent(p)
                }
            }
        }
    }
}

/** Recursos gráficos reutilizados a cada frame da dobra (evita GC durante 60/120fps). */
private class CurlDrawResources {
    val frontPath = Path()
    val backPath = Path()
    val revealedPath = Path()
    val reflectMatrix = Matrix()
    val matrixValues = FloatArray(9)
    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(128, 0, 0, 0)
        style = Paint.Style.FILL
    }
    var lastBlurPx = -1f

    fun ensureBlur(radiusPx: Float) {
        val r = radiusPx.coerceIn(1f, 44f)
        if (abs(r - lastBlurPx) > 1f) {
            lastBlurPx = r
            shadowPaint.maskFilter = BlurMaskFilter(r, BlurMaskFilter.Blur.NORMAL)
        }
    }
}

/** Cor base do verso da folha no leitor escuro (tom grafite de papel). */
private val PaperBackColor = Color(0xFF1E1E24)

/**
 * Renderiza a página de cima com dobra física realista estilo Google Play Livros:
 * 1. Captura o conteúdo vivo da página em [layer] (GPU GraphicsLayer).
 * 2. Calcula a linha de dobra (posição + inclinação que respeita a lombada esquerda).
 * 3. Recorta e desenha:
 *    - Sombra projetada sobre a página de baixo (revelada à direita da dobra).
 *    - Frente da página de cima à esquerda da dobra + sombra projetada pela aba dobrada.
 *    - Verso refletido e semi-translúcido da página de cima (com iluminação cilíndrica 3D + highlight + borda).
 *    - Vinco sutil na lombada esquerda durante a virada.
 */
private fun ContentDrawScope.drawCurledPage(
    progress: Float,
    tilt: Float,
    layer: GraphicsLayer,
    res: CurlDrawResources,
) {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0.0005f) {
        drawContent()
        return
    }
    if (p >= 0.9995f) {
        return
    }

    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) {
        drawContent()
        return
    }

    // Captura a página atual na GraphicsLayer (não desenha diretamente na tela)
    layer.record {
        this@drawCurledPage.drawContent()
    }

    // Envoltória suave de intensidade nas pontas (0 nos extremos, 1 no meio da virada)
    val envelope = sin(p * PI).toFloat().coerceIn(0f, 1f)

    // Ângulo máximo de inclinação (~19°): mantém a folha ancorada naturalmente à lombada esquerda
    // Suaviza o ângulo ao se aproximar de p = 1 para a dobra alinhar perfeitamente com a lombada (x = 0)
    val angleFade = (1f - p * 0.72f).coerceIn(0.18f, 1f)
    val maxAngleRad = Math.toRadians(19.0).toFloat()
    val theta = tilt.coerceIn(-1f, 1f) * maxAngleRad * angleFade

    val nx = cos(theta)
    val ny = sin(theta)

    // Projeta os 4 cantos da tela no eixo normal N para que:
    // - em p = 0, a dobra comece exatamente no canto mais avançado
    // - em p = 1, a dobra ultrapasse o canto mais recuado à esquerda (página some 100%)
    val minProj = minOf(0f, w * nx, h * ny, w * nx + h * ny)
    val maxProj = maxOf(0f, w * nx, h * ny, w * nx + h * ny)

    val foldProj = maxProj - p * (maxProj - minProj)
    val mx = foldProj * nx
    val my = foldProj * ny

    val screenRect = listOf(
        Offset(0f, 0f),
        Offset(w, 0f),
        Offset(w, h),
        Offset(0f, h),
    )

    // Semi-plano frente: (Q · N) <= foldProj
    val frontPoly = clipPolygonHalfPlane(screenRect, nx, ny, foldProj, keepLessOrEqual = true)
    // Semi-plano dobrado (origem do verso): (Q · N) >= foldProj
    val foldedSrcPoly = clipPolygonHalfPlane(screenRect, nx, ny, foldProj, keepLessOrEqual = false)

    // Reflexão exata de cada vértice da área dobrada em torno da linha de dobra
    val backPoly = foldedSrcPoly.map { q ->
        val dist = q.x * nx + q.y * ny - foldProj
        Offset(q.x - 2f * dist * nx, q.y - 2f * dist * ny)
    }

    res.frontPath.reset()
    fillPath(res.frontPath, frontPoly)

    res.backPath.reset()
    fillPath(res.backPath, backPoly)

    res.revealedPath.reset()
    fillPath(res.revealedPath, foldedSrcPoly)

    // ---------- 1. Sombra projetada pela folha levantada sobre a página de baixo (revelada) ----------
    val underShadowWidth = (w * 0.24f * (0.35f + 0.65f * envelope)).coerceAtLeast(18.dp.toPx())
    val underShadowAlpha = (0.60f * sqrt(envelope)).coerceIn(0f, 0.64f)
    if (underShadowAlpha > 0.01f && foldedSrcPoly.size >= 3) {
        val shadowBrush = Brush.linearGradient(
            0.0f to Color.Black.copy(alpha = underShadowAlpha),
            0.22f to Color.Black.copy(alpha = underShadowAlpha * 0.52f),
            0.55f to Color.Black.copy(alpha = underShadowAlpha * 0.16f),
            1.0f to Color.Transparent,
            start = Offset(mx, my),
            end = Offset(mx + nx * underShadowWidth, my + ny * underShadowWidth),
        )
        clipPath(res.revealedPath) {
            drawRect(brush = shadowBrush)
        }
    }

    // ---------- 2. Frente da página de cima (à esquerda da dobra) ----------
    if (frontPoly.size >= 3) {
        clipPath(res.frontPath) {
            drawLayer(layer)

            // Sombra sutil junto ao vinco interno da dobra
            val creaseW = 14.dp.toPx()
            val creaseBrush = Brush.linearGradient(
                0.0f to Color.Black.copy(alpha = 0.24f * envelope),
                1.0f to Color.Transparent,
                start = Offset(mx, my),
                end = Offset(mx - nx * creaseW, my - ny * creaseW),
            )
            drawRect(brush = creaseBrush)

            // Sombra projetada pela aba dobrada sobre a própria frente da página
            if (backPoly.size >= 3) {
                val blurRadius = (18.dp.toPx() * (0.4f + 0.6f * envelope)).coerceAtLeast(6f)
                res.ensureBlur(blurRadius)
                res.shadowPaint.alpha = (135 * sqrt(envelope)).toInt().coerceIn(0, 150)
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.save()
                    val offsetDist = 5.dp.toPx() * envelope
                    canvas.nativeCanvas.translate(-nx * offsetDist, -ny * offsetDist)
                    canvas.nativeCanvas.drawPath(res.backPath.asAndroidPath(), res.shadowPaint)
                    canvas.nativeCanvas.restore()
                }
            }
        }
    }

    // ---------- 3. Verso dobrado da página (reflexão realista + iluminação cilíndrica 3D) ----------
    if (backPoly.size >= 3) {
        // Matriz afim de reflexão sobre a reta nx*x + ny*y + d = 0 (d = -foldProj)
        val d = -foldProj
        val m = res.matrixValues
        m[0] = 1f - 2f * nx * nx
        m[1] = -2f * nx * ny
        m[2] = -2f * nx * d
        m[3] = -2f * nx * ny
        m[4] = 1f - 2f * ny * ny
        m[5] = -2f * ny * d
        m[6] = 0f
        m[7] = 0f
        m[8] = 1f
        res.reflectMatrix.setValues(m)

        // Profundidade máxima da aba dobrada ao longo de -N para calibrar o sombreamento cilíndrico
        var maxBackDepth = 0f
        for (pt in backPoly) {
            val depth = foldProj - (pt.x * nx + pt.y * ny)
            if (depth > maxBackDepth) maxBackDepth = depth
        }
        val cylWidth = maxBackDepth.coerceAtLeast(24.dp.toPx())

        clipPath(res.backPath) {
            // Base de fundo do verso
            drawRect(PaperBackColor)

            // Conteúdo espelhado da página (sem mutar layer.alpha no RenderNode)
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                nc.save()
                nc.concat(res.reflectMatrix)
                drawLayer(layer)
                nc.restore()
            }

            // Véu translúcido de papel: deixa a imagem espelhada visível em ~42% como papel de livro
            drawRect(PaperBackColor.copy(alpha = 0.58f))

            // Iluminação cilíndrica 3D na curva do papel (sombra na dobra -> brilho especular -> sombra de curva)
            val highlightSpan = minOf(cylWidth, w * 0.34f).coerceAtLeast(28.dp.toPx())
            val cylBrush = Brush.linearGradient(
                0.00f to Color.Black.copy(alpha = 0.36f),
                0.08f to Color.White.copy(alpha = 0.16f * (0.4f + 0.6f * envelope)),
                0.22f to Color.White.copy(alpha = 0.25f * (0.4f + 0.6f * envelope)),
                0.42f to Color.White.copy(alpha = 0.06f),
                0.72f to Color.Black.copy(alpha = 0.22f),
                1.00f to Color.Black.copy(alpha = 0.08f),
                start = Offset(mx, my),
                end = Offset(mx - nx * highlightSpan, my - ny * highlightSpan),
            )
            drawRect(brush = cylBrush)

            // Escurecimento suave nas extremidades longas do verso
            if (cylWidth > highlightSpan) {
                val tailBrush = Brush.linearGradient(
                    0.0f to Color.Transparent,
                    1.0f to Color.Black.copy(alpha = 0.18f),
                    start = Offset(mx - nx * highlightSpan, my - ny * highlightSpan),
                    end = Offset(mx - nx * cylWidth, my - ny * cylWidth),
                )
                drawRect(brush = tailBrush)
            }
        }

        // Borda sutil da folha dobrada para manter contorno nítido mesmo em páginas totalmente pretas
        drawPath(
            path = res.backPath,
            color = Color.White.copy(alpha = 0.16f * envelope),
            style = Stroke(width = 1.dp.toPx()),
        )
    }

    // ---------- 4. Vinco sutil na lombada esquerda durante a virada ----------
    val spineW = 14.dp.toPx()
    val spineAlpha = 0.30f * envelope
    if (spineAlpha > 0.01f) {
        drawRect(
            brush = Brush.horizontalGradient(
                0.0f to Color.Black.copy(alpha = spineAlpha),
                1.0f to Color.Transparent,
                startX = 0f,
                endX = spineW,
            ),
            size = Size(spineW, h),
        )
    }
}

/**
 * Recorte de polígono convexo contra o semi-plano (x*nx + y*ny <= limit) ou (>= limit)
 * pelo algoritmo de Sutherland-Hodgman.
 */
private fun clipPolygonHalfPlane(
    polygon: List<Offset>,
    nx: Float,
    ny: Float,
    limit: Float,
    keepLessOrEqual: Boolean,
): List<Offset> {
    if (polygon.isEmpty()) return emptyList()
    val output = ArrayList<Offset>(polygon.size + 2)

    fun signedDist(pt: Offset): Float {
        val v = pt.x * nx + pt.y * ny - limit
        return if (keepLessOrEqual) -v else v // >= 0 significa "dentro"
    }

    var prev = polygon.last()
    var prevDist = signedDist(prev)

    for (curr in polygon) {
        val currDist = signedDist(curr)
        val currInside = currDist >= 0f
        val prevInside = prevDist >= 0f

        if (currInside) {
            if (!prevInside) {
                val denom = prevDist - currDist
                if (abs(denom) > 1e-6f) {
                    val t = prevDist / denom
                    output.add(Offset(prev.x + t * (curr.x - prev.x), prev.y + t * (curr.y - prev.y)))
                }
            }
            output.add(curr)
        } else if (prevInside) {
            val denom = prevDist - currDist
            if (abs(denom) > 1e-6f) {
                val t = prevDist / denom
                output.add(Offset(prev.x + t * (curr.x - prev.x), prev.y + t * (curr.y - prev.y)))
            }
        }
        prev = curr
        prevDist = currDist
    }
    return output
}

private fun fillPath(path: Path, points: List<Offset>) {
    if (points.size < 3) return
    path.moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size) {
        path.lineTo(points[i].x, points[i].y)
    }
    path.close()
}
