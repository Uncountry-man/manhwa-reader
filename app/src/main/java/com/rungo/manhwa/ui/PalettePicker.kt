package com.rungo.manhwa.ui

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.toPath

/** Opções do seletor: "Dinâmico" (só Android 12+) + paletas prontas. */
fun paletteOptions(): List<Pair<String, String>> =
    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) listOf(PALETTE_DYNAMIC to "Dinâmico") else emptyList()) +
        PRESET_PALETTES.map { it.id to it.label }

/**
 * Seletor de paleta no estilo "Papel de parede e estilo" do Pixel: bolinhas com 3 partes
 * (primária em cima, secundária e terciária embaixo). A escolhida vira um "cookie" com ✓.
 */
@Composable
fun PalettePicker(
    selected: String,
    dark: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    locked: (String) -> Boolean = { false },
    onLocked: (String) -> Unit = {},
) {
    val options = remember { paletteOptions() }
    val state = rememberLazyListState()
    LaunchedEffect(Unit) {
        val i = options.indexOfFirst { it.first == selected }
        if (i > 2) state.scrollToItem(i - 1)
    }
    LazyRow(
        modifier,
        state = state,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        contentPadding = PaddingValues(horizontal = 0.dp),
    ) {
        items(options, key = { it.first }) { (id, label) ->
            val isLocked = locked(id)
            PaletteSwatch(paletteScheme(id, dark), paletteScheme(id, !dark), label, id == selected, isLocked) {
                if (isLocked) onLocked(id) else onSelect(id)
            }
        }
    }
}

@Composable
private fun PaletteSwatch(
    scheme: androidx.compose.material3.ColorScheme,
    other: androidx.compose.material3.ColorScheme,
    label: String,
    selected: Boolean,
    locked: Boolean,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    // embaixo: secundária e terciária em tom médio (entre a versão clara e a escura), mais vivas
    val second = lerp(scheme.secondary, other.secondary, 0.5f)
    val third = lerp(scheme.tertiary, other.tertiary, 0.5f)
    val progress by animateFloatAsState(
        if (selected) 1f else 0f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "swatch",
    )
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val shape = remember(progress) { MorphShape(morph, progress) }
    Column(
        Modifier
            .width(76.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (!selected) {
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onClick()
                }
            }
            .semantics {
                role = Role.RadioButton
                this.selected = selected
                contentDescription = "Cores: $label"
            }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(60.dp)
                .graphicsLayer {
                    rotationZ = progress * 30f
                    val s = 1f - 0.06f * (1f - progress)
                    scaleX = s
                    scaleY = s
                }
                .clip(shape),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawRect(scheme.primary, Offset.Zero, Size(w, h / 2))
                drawRect(second, Offset(0f, h / 2), Size(w / 2, h / 2))
                drawRect(third, Offset(w / 2, h / 2), Size(w / 2, h / 2))
            }
            // paleta do Komi VIP: cadeado por cima
            if (locked) {
                Box(
                    Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.32f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Lock, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(20.dp))
                }
            }
            if (progress > 0.01f) {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .graphicsLayer {
                            rotationZ = -progress * 30f
                            scaleX = progress
                            scaleY = progress
                        }
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Check, null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                }
            }
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** Forma que interpola (morph) entre duas formas do Material conforme [progress]. */
private class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = morph.toPath(progress).asComposePath()
        path.transform(Matrix().apply { scale(size.width, size.height) })
        return Outline.Generic(path)
    }
}
