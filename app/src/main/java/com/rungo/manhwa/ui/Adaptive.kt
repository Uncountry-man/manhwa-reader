package com.rungo.manhwa.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Layout adaptável (celular / tablet), pelas classes de largura do Material:
 *  - compacta  < 600dp: celular em pé — barra de navegação embaixo, uma coluna;
 *  - média    >= 600dp: tablet em pé / celular deitado — trilho de navegação na lateral;
 *  - expandida>= 840dp: tablet deitado — Detalhe em dois painéis, conteúdo com largura limitada.
 */

/** Largura atual da janela (acompanha rotação e tela dividida). */
@Composable
fun windowWidth(): Dp = LocalConfiguration.current.screenWidthDp.dp

/** Altura atual da janela. */
@Composable
fun windowHeight(): Dp = LocalConfiguration.current.screenHeightDp.dp

/** Largura média ou maior: navegação vai para a lateral. */
@Composable
fun isWideLayout(): Boolean = windowWidth() >= 600.dp

/** Largura expandida: dá para usar dois painéis. */
@Composable
fun isExpandedLayout(): Boolean = windowWidth() >= 840.dp

/** Largura máxima confortável para listas e textos (configurações, sobre, etc.). */
val ReadableWidth = 720.dp

/** Ocupa a largura toda até [max]; acima disso fica centralizado (listas não esticam no tablet). */
fun Modifier.centeredMaxWidth(max: Dp = ReadableWidth): Modifier =
    this.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max)
