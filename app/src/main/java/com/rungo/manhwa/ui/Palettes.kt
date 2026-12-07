package com.rungo.manhwa.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Paleta de cores escolhível em "Mais › Aparência".
 * [id] é o valor salvo em [com.rungo.manhwa.data.Settings.palette].
 */
class AppPalette(val id: String, val label: String, val light: ColorScheme, val dark: ColorScheme)

const val PALETTE_DYNAMIC = "dynamic"
const val PALETTE_DEFAULT = "purple"

/**
 * Tons ao estilo Material 3: "tom" = luminosidade L* (CIELAB, 0..100), como no HCT.
 * A cor é gerada em LCh(ab) com o matiz/croma pedidos e o croma é reduzido até caber no sRGB,
 * então o contraste entre tons é o mesmo do Material (ex.: tom 40 sobre 100 ≥ 4.5:1).
 */
private class Tonal(private val hue: Double, private val chroma: Double) {
    operator fun get(tone: Int): Color = lchToColor(tone.toDouble(), if (tone >= 85) minOf(chroma, 32.0) else chroma, hue)
}

private fun lchToColor(l: Double, c: Double, h: Double): Color {
    fun rgb(cc: Double): DoubleArray {
        val rad = Math.toRadians(h)
        return labToLinearRgb(l, cc * cos(rad), cc * sin(rad))
    }
    fun inGamut(v: DoubleArray) = v.all { it in -1e-4..1.0001 }
    var best = c
    if (!inGamut(rgb(c))) {
        var lo = 0.0
        var hi = c
        repeat(20) {
            val m = (lo + hi) / 2
            if (inGamut(rgb(m))) lo = m else hi = m
        }
        best = lo
    }
    val v = rgb(best)
    fun ch(x: Double): Int {
        val s = x.coerceIn(0.0, 1.0)
        val g = if (s <= 0.0031308) 12.92 * s else 1.055 * s.pow(1 / 2.4) - 0.055
        return (g * 255).roundToInt().coerceIn(0, 255)
    }
    return Color(ch(v[0]), ch(v[1]), ch(v[2]))
}

private fun labToLinearRgb(l: Double, a: Double, b: Double): DoubleArray {
    val k = 24389.0 / 27.0
    val e = 216.0 / 24389.0
    val fy = (l + 16) / 116
    val fx = fy + a / 500
    val fz = fy - b / 200
    fun f(t: Double) = if (t * t * t > e) t * t * t else (116 * t - 16) / k
    val x = 0.95047 * f(fx)
    val y = if (l > k * e) fy * fy * fy else l / k
    val z = 1.08883 * f(fz)
    return doubleArrayOf(
        3.2404542 * x - 1.5371385 * y - 0.4985314 * z,
        -0.9692660 * x + 1.8760108 * y + 0.0415560 * z,
        0.0556434 * x - 0.2040259 * y + 1.0572252 * z,
    )
}

/**
 * Gera os esquemas claro e escuro (todos os papéis, como o "tonal spot" do Material You).
 * Matizes em graus LCh(ab): vermelho ≈ 30, laranja ≈ 60, âmbar ≈ 85, verde ≈ 140,
 * teal ≈ 200, azul ≈ 275, roxo ≈ 310, rosa ≈ 355.
 */
private fun preset(
    id: String,
    label: String,
    hue: Double,
    chroma: Double = 48.0,
    tertiaryHue: Double = hue + 60,
    secondaryChroma: Double = 16.0,
    tertiaryChroma: Double = 24.0,
    neutralChroma: Double = 4.0,
): AppPalette {
    val p = Tonal(hue, chroma)
    val s = Tonal(hue, secondaryChroma)
    val t = Tonal(tertiaryHue % 360, tertiaryChroma)
    val n = Tonal(hue, neutralChroma)
    val nv = Tonal(hue, neutralChroma * 2)
    val light = lightColorScheme(
        primary = p[40], onPrimary = p[100], primaryContainer = p[90], onPrimaryContainer = p[10],
        inversePrimary = p[80], surfaceTint = p[40],
        secondary = s[40], onSecondary = s[100], secondaryContainer = s[90], onSecondaryContainer = s[10],
        tertiary = t[40], onTertiary = t[100], tertiaryContainer = t[90], onTertiaryContainer = t[10],
        background = n[98], onBackground = n[10], surface = n[98], onSurface = n[10],
        surfaceVariant = nv[90], onSurfaceVariant = nv[30],
        inverseSurface = n[20], inverseOnSurface = n[95],
        surfaceDim = n[87], surfaceBright = n[98],
        surfaceContainerLowest = n[100], surfaceContainerLow = n[96], surfaceContainer = n[94],
        surfaceContainerHigh = n[92], surfaceContainerHighest = n[90],
        outline = nv[50], outlineVariant = nv[80],
    )
    val dark = darkColorScheme(
        primary = p[80], onPrimary = p[20], primaryContainer = p[30], onPrimaryContainer = p[90],
        inversePrimary = p[40], surfaceTint = p[80],
        secondary = s[80], onSecondary = s[20], secondaryContainer = s[30], onSecondaryContainer = s[90],
        tertiary = t[80], onTertiary = t[20], tertiaryContainer = t[30], onTertiaryContainer = t[90],
        background = n[6], onBackground = n[90], surface = n[6], onSurface = n[90],
        surfaceVariant = nv[30], onSurfaceVariant = nv[80],
        inverseSurface = n[90], inverseOnSurface = n[20],
        surfaceDim = n[6], surfaceBright = n[24],
        surfaceContainerLowest = n[4], surfaceContainerLow = n[10], surfaceContainer = n[12],
        surfaceContainerHigh = n[17], surfaceContainerHighest = n[22],
        outline = nv[60], outlineVariant = nv[30],
    )
    return AppPalette(id, label, light, dark)
}

/** Paletas prontas (sem "Dinâmico", que depende do papel de parede). A primeira é a padrão. */
val PRESET_PALETTES: List<AppPalette> by lazy {
    listOf(
        AppPalette(PALETTE_DEFAULT, "Roxo", LightPurple, DarkPurple),
        preset("blue", "Azul", hue = 275.0, tertiaryHue = 320.0),
        preset("teal", "Turquesa", hue = 200.0, chroma = 40.0, tertiaryHue = 255.0),
        preset("green", "Verde", hue = 140.0, tertiaryHue = 200.0),
        preset("amber", "Âmbar", hue = 85.0, chroma = 55.0, tertiaryHue = 140.0),
        preset("orange", "Laranja", hue = 60.0, chroma = 55.0, tertiaryHue = 100.0),
        preset("red", "Coral", hue = 30.0, chroma = 55.0, tertiaryHue = 70.0),
        preset("pink", "Rosa", hue = 355.0, chroma = 50.0, tertiaryHue = 40.0),
        preset("gray", "Cinza", hue = 270.0, chroma = 0.0, secondaryChroma = 0.0, tertiaryChroma = 0.0, neutralChroma = 0.0),
    )
}

fun presetPalette(id: String): AppPalette = PRESET_PALETTES.firstOrNull { it.id == id } ?: PRESET_PALETTES.first()
