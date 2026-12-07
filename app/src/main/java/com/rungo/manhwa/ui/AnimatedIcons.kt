package com.rungo.manhwa.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Animações dos ícones (estilo Material 3 Expressive: molas rápidas com um pouco de exagero).
 * Cada ícone ganha um movimento que combina com o que ele faz.
 */
enum class IconMotion {
    /** Pulinho com leve achatada (padrão). */
    Bounce,
    /** Gira uma volta (atualizar, recarregar). */
    Spin,
    /** Gira um quarto de volta (fechar, limpar, ajustes). */
    Twist,
    /** Balança de um lado para o outro (apagar, editar). */
    Wiggle,
    /** Dá um tranco para a esquerda (voltar). */
    NudgeLeft,
    /** Sobe e volta (subir item). */
    NudgeUp,
    /** Desce e volta (baixar, descer item). */
    Drop,
    /** Sai por cima e entra por baixo, como trocar de vídeo (Feed). */
    Swipe,
    /** Inclina como uma etiqueta ou livro abrindo. */
    Tilt,
    /** Cresce e volta (selecionar, favoritar). */
    Pop,
}

/** Estado das animações de um ícone: escala, giro e deslocamento, todos com mola. */
@Stable
class IconAnim internal constructor(private val scope: CoroutineScope, private val enabled: Boolean, private val unit: Float) {
    internal val scale = Animatable(1f)
    internal val scaleY = Animatable(1f)
    internal val rotation = Animatable(0f)
    internal val dx = Animatable(0f)
    internal val dy = Animatable(0f)
    internal val alpha = Animatable(1f)

    private val bouncy = spring<Float>(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow)
    private val snappy = spring<Float>(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)

    /** Afunda um pouco enquanto o dedo está em cima. */
    fun press(down: Boolean) {
        if (!enabled) return
        scope.launch { scale.animateTo(if (down) 0.82f else 1f, if (down) tween(90) else bouncy) }
    }

    fun play(motion: IconMotion) {
        if (!enabled) return
        scope.launch {
            when (motion) {
                IconMotion.Bounce -> {
                    launch { dy.animateTo(0f, keyframes { durationMillis = 420; 0f at 0; -7f * unit at 120; 1.5f * unit at 260; 0f at 420 }) }
                    scaleY.animateTo(1f, keyframes { durationMillis = 420; 1f at 0; 1.12f at 120; 0.9f at 260; 1f at 420 })
                }
                IconMotion.Spin -> {
                    rotation.snapTo(0f)
                    rotation.animateTo(360f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow))
                    rotation.snapTo(0f)
                }
                IconMotion.Twist -> {
                    rotation.snapTo(0f)
                    rotation.animateTo(90f, snappy)
                    rotation.snapTo(0f)
                }
                IconMotion.Wiggle -> rotation.animateTo(0f, keyframes {
                    durationMillis = 480; 0f at 0; -16f at 80; 14f at 180; -9f at 280; 5f at 370; 0f at 480
                })
                IconMotion.NudgeLeft -> dx.animateTo(0f, keyframes { durationMillis = 380; 0f at 0; -6f * unit at 110; 1.5f * unit at 250; 0f at 380 })
                IconMotion.NudgeUp -> dy.animateTo(0f, keyframes { durationMillis = 380; 0f at 0; -6f * unit at 110; 1.5f * unit at 250; 0f at 380 })
                IconMotion.Drop -> dy.animateTo(0f, keyframes { durationMillis = 460; 0f at 0; 6f * unit at 140; -2f * unit at 300; 0f at 460 })
                IconMotion.Swipe -> {
                    launch { alpha.animateTo(0f, tween(110)) }
                    dy.animateTo(-12f * unit, tween(110))
                    dy.snapTo(12f * unit)
                    launch { alpha.animateTo(1f, tween(140)) }
                    dy.animateTo(0f, bouncy)
                }
                IconMotion.Tilt -> {
                    launch { rotation.animateTo(0f, keyframes { durationMillis = 460; 0f at 0; -18f at 130; 8f at 290; 0f at 460 }) }
                    scaleY.animateTo(1f, keyframes { durationMillis = 460; 1f at 0; 1.1f at 130; 1f at 460 })
                }
                IconMotion.Pop -> {
                    scaleY.snapTo(1f)
                    scale.animateTo(1.28f, tween(110))
                    scale.animateTo(1f, bouncy)
                }
            }
        }
    }
}

/** Respeita "Remover animações" das opções do Android. */
@Composable
private fun animationsOn(): Boolean {
    val ctx = LocalContext.current
    return remember {
        runCatching { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }
            .getOrDefault(1f) > 0f
    }
}

@Composable
fun rememberIconAnim(): IconAnim {
    val scope = rememberCoroutineScope()
    val on = animationsOn()
    val unit = with(LocalDensity.current) { 1.dp.toPx() }
    return remember(scope, on, unit) { IconAnim(scope, on, unit) }
}

fun Modifier.iconAnim(a: IconAnim): Modifier = graphicsLayer {
    scaleX = a.scale.value
    scaleY = a.scale.value * a.scaleY.value
    rotationZ = a.rotation.value
    translationX = a.dx.value
    translationY = a.dy.value
    alpha = a.alpha.value
}

/**
 * Igual ao IconButton do Material 3, mas o ícone afunda ao pressionar e faz [motion] ao tocar.
 */
@Composable
fun AnimatedIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    motion: IconMotion = IconMotion.Bounce,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    content: @Composable () -> Unit,
) {
    val anim = rememberIconAnim()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    LaunchedEffect(pressed) { anim.press(pressed) }
    IconButton(
        onClick = {
            anim.play(motion)
            onClick()
        },
        modifier = modifier,
        enabled = enabled,
        colors = colors,
        interactionSource = source,
    ) {
        Box(Modifier.iconAnim(anim)) { content() }
    }
}

/**
 * Ícone da barra de navegação: anima toda vez que a aba é tocada ([taps] aumenta),
 * inclusive ao tocar de novo na aba que já está aberta.
 */
@Composable
fun NavIcon(icon: ImageVector, taps: Int, motion: IconMotion) {
    val anim = rememberIconAnim()
    LaunchedEffect(taps) { if (taps > 0) anim.play(motion) }
    Icon(icon, null, Modifier.iconAnim(anim))
}

/**
 * Faz o conteúdo dar um "pop" quando [key] muda (não na primeira vez que aparece).
 * Com [burst], desenha um anel que se expande e some (ex.: ao favoritar).
 */
@Composable
fun PopOnChange(key: Any?, modifier: Modifier = Modifier, burst: Color? = null, content: @Composable () -> Unit) {
    val anim = rememberIconAnim()
    val ring = remember { Animatable(1f) }
    var first by remember { mutableIntStateOf(0) }
    LaunchedEffect(key) {
        if (first++ == 0) return@LaunchedEffect
        anim.play(IconMotion.Pop)
        if (burst != null) {
            ring.snapTo(0f)
            ring.animateTo(1f, tween(420))
        }
    }
    Box(
        modifier
            .drawBehind {
                val p = ring.value
                if (burst != null && p < 1f) {
                    drawCircle(
                        color = burst.copy(alpha = (1f - p) * 0.6f),
                        radius = size.minDimension * (0.45f + p * 0.75f),
                        center = Offset(size.width / 2, size.height / 2),
                        style = Stroke(width = 2.dp.toPx() * (1f - p) + 0.5f),
                    )
                }
            }
            .iconAnim(anim),
    ) { content() }
}

