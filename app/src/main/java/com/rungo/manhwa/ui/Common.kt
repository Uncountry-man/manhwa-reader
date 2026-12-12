package com.rungo.manhwa.ui

import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App
import com.rungo.manhwa.data.MangaRef
import eu.kanade.tachiyomi.source.CatalogueSource

@Composable
fun Thumb(url: String?, source: CatalogueSource?, modifier: Modifier = Modifier, maxWidth: Int = 360) {
    val images = App.instance.images
    val bmp: ImageBitmap? by produceState(initialValue = url?.let { images.cached(it) }, url) {
        if (value == null && !url.isNullOrBlank()) value = images.loadThumb(url, source, maxWidth)
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        bmp?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Chave do elemento compartilhado da capa (por origem, para não repetir chave na mesma tela). */
fun coverKey(origin: String, manga: MangaRef) = "cover|$origin|${manga.key}"

@Composable
fun MangaCard(
    manga: MangaRef,
    source: CatalogueSource?,
    badge: String? = null,
    badgeLoading: Boolean = false,
    sharedKey: String? = null,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier
            .padding(4.dp)
            .clip(shape)
            .combinedClickable(onLongClick = onLongClick, onClick = onClick),
    ) {
        Thumb(
            manga.thumbnailUrl,
            source,
            Modifier.sharedCover(sharedKey).clip(shape).fillMaxWidth().aspectRatio(2f / 3f),
        )
        Box(
            Modifier
                .matchParentSize()
                .background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0xE6000000))),
        )
        Text(
            manga.title,
            color = Color.White,
            style = MaterialTheme.typography.labelLargeEmphasized,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
        )
        if (badge == null && badgeLoading) {
            CapsLoadingPill(Modifier.align(Alignment.TopStart).padding(8.dp))
        }
        if (selected) {
            Box(
                Modifier
                    .matchParentSize()
                    .border(3.dp, MaterialTheme.colorScheme.primary, shape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
            )
            Icon(
                androidx.compose.material.icons.Icons.Default.CheckCircle,
                "Selecionado",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp)
                    .background(MaterialTheme.colorScheme.onPrimary, androidx.compose.foundation.shape.CircleShape),
            )
        }
        if (badge != null) {
            Text(
                badge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

/** Pílula da contagem de capítulos enquanto ela é buscada: indicador M3E pequeno. */
@Composable
fun CapsLoadingPill(modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PulseDots(MaterialTheme.colorScheme.onPrimaryContainer)
        Spacer(Modifier.size(5.dp))
        Text("caps", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

/** Três pontos pulsando: a animação mexe só no desenho (sem recompor nem medir de novo). */
@Composable
private fun PulseDots(color: Color) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition("dots")
    val phase by t.animateFloat(
        0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.LinearEasing)),
        label = "phase",
    )
    androidx.compose.foundation.Canvas(Modifier.size(width = 18.dp, height = 18.dp)) {
        val r = size.height * 0.13f
        for (i in 0 until 3) {
            val p = ((phase - i * 0.18f) % 1f + 1f) % 1f
            val a = 0.3f + 0.7f * (1f - kotlin.math.abs(p * 2f - 1f))
            drawCircle(color.copy(alpha = a), r, androidx.compose.ui.geometry.Offset(size.width * (0.2f + 0.3f * i), size.height / 2))
        }
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier, contentAlignment = Alignment.Center) { LoadingIndicator() }
}

/** Ícone dentro de uma forma expressiva (cookie/flor), usado nos estados vazio/erro. */
@Composable
fun ShapeIcon(
    icon: ImageVector,
    shape: Shape = MaterialShapes.Cookie9Sided.toShape(),
    size: Dp = 96.dp,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    content: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    Box(Modifier.size(size).clip(shape).background(container), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = content, modifier = Modifier.size(size * 0.42f))
    }
}

@Composable
fun ErrorBox(
    message: String,
    modifier: Modifier = Modifier.fillMaxSize(),
    onRetry: (() -> Unit)? = null,
    onWebView: (() -> Unit)? = null,
) {
    Column(
        modifier.padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ShapeIcon(
            Icons.Default.Warning,
            shape = MaterialShapes.SoftBurst.toShape(),
            container = MaterialTheme.colorScheme.errorContainer,
            content = MaterialTheme.colorScheme.onErrorContainer,
        )
        Text(
            message,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(vertical = 16.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            onRetry?.let {
                Button(onClick = it, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                    Icon(Icons.Default.Refresh, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Tentar de novo")
                }
            }
            onWebView?.let { OutlinedButton(onClick = it) { Text("Abrir no WebView") } }
        }
    }
}

@Composable
fun EmptyBox(
    text: String,
    modifier: Modifier = Modifier.fillMaxSize(),
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            ShapeIcon(icon)
            Spacer(Modifier.height(20.dp))
        }
        Text(
            text,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/**
 * Forma de item em grupo de lista (Expressive): cantos externos grandes, internos pequenos.
 */
fun groupShape(index: Int, count: Int, outer: Dp = 24.dp, inner: Dp = 6.dp): Shape = when {
    count <= 1 -> RoundedCornerShape(outer)
    index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
    index == count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
    else -> RoundedCornerShape(inner)
}

/** Cantos arredondados no topo do conteúdo, separando-o da barra superior. */
val PaneShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** Fundo do painel de conteúdo (abaixo da barra superior), com os cantos de cima arredondados. */
@Composable
fun Modifier.pane(): Modifier = this.clip(PaneShape).background(MaterialTheme.colorScheme.surfaceContainerLow)

/** Painel de conteúdo de tela inteira com os cantos de cima arredondados. */
@Composable
inline fun Pane(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(modifier.fillMaxSize().pane(), content = content)
}

/** Título grande "emphasized" das abas. */
@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.headlineLargeEmphasized,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp),
    )
}

fun Throwable.friendly(): String {
    val msg = message.orEmpty()
    return when {
        this is java.net.UnknownHostException -> "Sem conexão com a internet ou site fora do ar."
        msg.contains("403") ->
            "O site recusou o acesso pelo app. Dá para ler pelo WebView ou procurar a obra em outra fonte."
        msg.contains("503") || msg.contains("Cloudflare", true) ->
            "O site pediu uma verificação (Cloudflare). Abra no WebView, passe pela verificação e tente de novo."
        msg.isBlank() -> javaClass.simpleName
        else -> msg
    }
}

val Small = Modifier.size(18.dp)
