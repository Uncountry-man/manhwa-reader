package com.rungo.manhwa.ui

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App

/** Paleta tonal roxa (fallback quando não há cores dinâmicas). */
internal val LightPurple = lightColorScheme(
    primary = Color(0xFF6B4EA8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEBDDFF),
    onPrimaryContainer = Color(0xFF25005A),
    secondary = Color(0xFF8A3D8F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFD6FB),
    onSecondaryContainer = Color(0xFF370039),
    tertiary = Color(0xFF7D5260),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD8E4),
    onTertiaryContainer = Color(0xFF31111D),
    background = Color(0xFFFEF7FF),
    onBackground = Color(0xFF1D1B20),
    surface = Color(0xFFFEF7FF),
    onSurface = Color(0xFF1D1B20),
    surfaceVariant = Color(0xFFE7E0EB),
    onSurfaceVariant = Color(0xFF49454F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F1FA),
    surfaceContainer = Color(0xFFF2ECF5),
    surfaceContainerHigh = Color(0xFFECE6EF),
    surfaceContainerHighest = Color(0xFFE6E0E9),
    outline = Color(0xFF7A757F),
    outlineVariant = Color(0xFFCAC4CF),
)

internal val DarkPurple = darkColorScheme(
    primary = Color(0xFFD3BBFF),
    onPrimary = Color(0xFF3B1D76),
    primaryContainer = Color(0xFF52368E),
    onPrimaryContainer = Color(0xFFEBDDFF),
    secondary = Color(0xFFFFA9F9),
    onSecondary = Color(0xFF55095C),
    secondaryContainer = Color(0xFF6F2475),
    onSecondaryContainer = Color(0xFFFFD6FB),
    tertiary = Color(0xFFEFB8C8),
    onTertiary = Color(0xFF492532),
    tertiaryContainer = Color(0xFF633B48),
    onTertiaryContainer = Color(0xFFFFD8E4),
    background = Color(0xFF141218),
    onBackground = Color(0xFFE6E0E9),
    surface = Color(0xFF141218),
    onSurface = Color(0xFFE6E0E9),
    surfaceVariant = Color(0xFF49454F),
    onSurfaceVariant = Color(0xFFCAC4D0),
    surfaceContainerLowest = Color(0xFF0F0D13),
    surfaceContainerLow = Color(0xFF1D1B20),
    surfaceContainer = Color(0xFF211F26),
    surfaceContainerHigh = Color(0xFF2B2930),
    surfaceContainerHighest = Color(0xFF36343B),
    outline = Color(0xFF938F99),
    outlineVariant = Color(0xFF49454F),
)

/** Cantos bem arredondados (Expressive). */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/** true se o app (fora do leitor) está escuro, conforme a configuração "Tema". */
@Composable
fun appIsDark(): Boolean {
    val mode by App.instance.settings.themeMode.collectAsState()
    return when (mode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
}

/** Esquema da paleta escolhida em "Mais" ("Dinâmico" só no Android 12+; senão cai na padrão). */
@Composable
fun paletteScheme(id: String, dark: Boolean): ColorScheme {
    val ctx = LocalContext.current
    return if (id == PALETTE_DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    } else {
        val p = presetPalette(if (id == PALETTE_DYNAMIC) PALETTE_DEFAULT else id)
        if (dark) p.dark else p.light
    }
}

@Composable
private fun scheme(dark: Boolean): ColorScheme {
    val settings = App.instance.settings
    val id by settings.palette.collectAsState()
    val amoled by settings.amoled.collectAsState()
    val license by App.instance.vip.license.collectAsState()
    val level = license?.tier?.level ?: 0
    // paleta paga sem plano ativo (ex.: venceu): volta para a padrão
    val usable = if (paletteAllowed(id, level)) id else PALETTE_DYNAMIC
    val base = paletteScheme(usable, dark)
    return animateScheme(if (dark && amoled && level >= com.rungo.manhwa.data.VipLimits.AMOLED) base.amoled() else base)
}

/** Paletas grátis, a que o usuário já usava antes do VIP, ou todas com Plus+. */
fun paletteAllowed(id: String, level: Int) =
    id in com.rungo.manhwa.data.VipLimits.FREE_PALETTES ||
        id == App.instance.settings.legacyPalette ||
        level >= com.rungo.manhwa.data.VipLimits.PALETTES

/** Escuro com preto puro (Komi Ultra): fundo preto e superfícies quase pretas. */
private fun ColorScheme.amoled() = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0B0B0D),
    surfaceContainer = Color(0xFF121215),
    surfaceContainerHigh = Color(0xFF1A1A1E),
    surfaceContainerHighest = Color(0xFF232328),
)

/** Troca de paleta/tema com transição suave das cores. */
@Composable
private fun animateScheme(target: ColorScheme): ColorScheme {
    val spec = tween<Color>(400)
    @Composable
    fun a(c: Color) = animateColorAsState(c, spec, label = "scheme").value
    return target.copy(
        primary = a(target.primary),
        onPrimary = a(target.onPrimary),
        primaryContainer = a(target.primaryContainer),
        onPrimaryContainer = a(target.onPrimaryContainer),
        inversePrimary = a(target.inversePrimary),
        secondary = a(target.secondary),
        onSecondary = a(target.onSecondary),
        secondaryContainer = a(target.secondaryContainer),
        onSecondaryContainer = a(target.onSecondaryContainer),
        tertiary = a(target.tertiary),
        onTertiary = a(target.onTertiary),
        tertiaryContainer = a(target.tertiaryContainer),
        onTertiaryContainer = a(target.onTertiaryContainer),
        background = a(target.background),
        onBackground = a(target.onBackground),
        surface = a(target.surface),
        onSurface = a(target.onSurface),
        surfaceVariant = a(target.surfaceVariant),
        onSurfaceVariant = a(target.onSurfaceVariant),
        surfaceTint = a(target.surfaceTint),
        inverseSurface = a(target.inverseSurface),
        inverseOnSurface = a(target.inverseOnSurface),
        outline = a(target.outline),
        outlineVariant = a(target.outlineVariant),
        surfaceBright = a(target.surfaceBright),
        surfaceDim = a(target.surfaceDim),
        surfaceContainer = a(target.surfaceContainer),
        surfaceContainerHigh = a(target.surfaceContainerHigh),
        surfaceContainerHighest = a(target.surfaceContainerHighest),
        surfaceContainerLow = a(target.surfaceContainerLow),
        surfaceContainerLowest = a(target.surfaceContainerLowest),
    )
}

/** Tema do app: Material 3 Expressive, cores dinâmicas e motion expressivo. */
@Composable
fun AppTheme(dark: Boolean = appIsDark(), content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = scheme(dark),
        motionScheme = MotionScheme.expressive(),
        shapes = AppShapes,
    ) {
        // a cor de conteúdo herdada de fora (ex.: tema claro em volta do leitor escuro) não deve vazar
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
            content = content,
        )
    }
}

/** O leitor fica sempre escuro (mesma paleta, versão escura). */
@Composable
fun ReaderTheme(content: @Composable () -> Unit) = AppTheme(dark = true, content = content)
