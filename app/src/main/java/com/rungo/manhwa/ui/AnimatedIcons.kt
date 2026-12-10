package com.rungo.manhwa.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.Painter

/**
 * Padrão do Mihon: toca [enter] para frente quando [atEnd] vira true e [exit] para frente quando
 * vira false, em vez de apenas inverter uma animação única. Não anima na primeira composição.
 */
@Composable
fun rememberAnimatedVectorPainter(
    enter: AnimatedImageVector,
    exit: AnimatedImageVector,
    atEnd: Boolean,
): Painter {
    val composed = remember { mutableStateOf(false) }
    SideEffect { composed.value = true }
    return key(atEnd) {
        // Novo grupo a cada troca para a animação começar do primeiro frame
        var playing by remember { mutableStateOf(!composed.value) }
        LaunchedEffect(Unit) { playing = true }
        rememberAnimatedVectorPainter(if (atEnd) enter else exit, playing)
    }
}

/** Atalho para carregar um par de AnimatedVectorDrawable (enter / exit). */
@Composable
fun rememberEnterExitIconPainter(
    @DrawableRes enterRes: Int,
    @DrawableRes exitRes: Int,
    selected: Boolean,
): Painter {
    val enter = AnimatedImageVector.animatedVectorResource(enterRes)
    val exit = AnimatedImageVector.animatedVectorResource(exitRes)
    return rememberAnimatedVectorPainter(enter, exit, selected)
}

/** Atalho para carregar um AnimatedVectorDrawable reversível único. */
@Composable
fun rememberReversibleIconPainter(
    @DrawableRes resId: Int,
    atEnd: Boolean,
): Painter {
    val image = AnimatedImageVector.animatedVectorResource(resId)
    return rememberAnimatedVectorPainter(image, atEnd)
}
