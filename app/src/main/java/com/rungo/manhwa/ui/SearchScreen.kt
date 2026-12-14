package com.rungo.manhwa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.App
import com.rungo.manhwa.R
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap

/** "Barra de busca" da Início: só aparência; ao tocar abre a tela de busca. */
@Composable
fun SearchLauncher(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth().height(56.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            Text("Buscar manhwa", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Matiz de cada categoria (o tom/saturação vem do tema claro/escuro). */
private val GENRE_HUES = mapOf(
    "action" to 205f, "romance" to 335f, "fantasy" to 28f, "comedy" to 12f, "drama" to 222f,
    "isekai" to 262f, "martial" to 0f, "adventure" to 210f, "horror" to 280f, "slice" to 345f,
    "school" to 25f, "supernatural" to 250f, "mystery" to 190f, "scifi" to 170f, "adult" to 350f,
)

/** Imagens das categorias decodificadas em segundo plano e guardadas na memória. */
object GenreArt {
    private val cache = java.util.concurrent.ConcurrentHashMap<Int, androidx.compose.ui.graphics.ImageBitmap>()

    fun cached(id: String) = cache[genreArt(id)]

    suspend fun load(id: String): androidx.compose.ui.graphics.ImageBitmap? {
        val res = genreArt(id)
        cache[res]?.let { return it }
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                android.graphics.BitmapFactory.decodeResource(App.instance.resources, res).asImageBitmap()
                    .also { it.prepareToDraw(); cache[res] = it }
            }.getOrNull()
        }
    }

    /** Chamado da Início: quando a busca abrir, as imagens já estão prontas. */
    suspend fun preload() = GENRES.forEach { load(it.id) }
}

/** Imagem fixa de cada categoria (embutida no app: nada a baixar ao abrir a busca). */
private fun genreArt(id: String): Int = when (id) {
    "action" -> R.drawable.genre_action
    "romance" -> R.drawable.genre_romance
    "fantasy" -> R.drawable.genre_fantasy
    "comedy" -> R.drawable.genre_comedy
    "drama" -> R.drawable.genre_drama
    "isekai" -> R.drawable.genre_isekai
    "martial" -> R.drawable.genre_martial
    "adventure" -> R.drawable.genre_adventure
    "horror" -> R.drawable.genre_horror
    "slice" -> R.drawable.genre_slice
    "school" -> R.drawable.genre_school
    "supernatural" -> R.drawable.genre_supernatural
    "mystery" -> R.drawable.genre_mystery
    "scifi" -> R.drawable.genre_scifi
    else -> R.drawable.genre_adult
}

/** Busca: campo (já focado) e, abaixo, a grade de categorias com capas. */
@Composable
fun SearchScreen() {
    val nav = LocalNav.current
    val langs by App.instance.settings.langs.collectAsState()
    val pt = langs.isEmpty() || langs.any { it == "pt" || it == "es" }
    val nsfw by App.instance.settings.allowNsfw.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    fun search() {
        if (query.isNotBlank()) nav.push(Screen.GlobalSearch(query.trim()))
    }
    // Adultos só com o conteúdo +18 ligado, e sempre no fim
    val hidden by App.instance.settings.hiddenGenres.collectAsState()
    val genres = remember(pt, nsfw, hidden) {
        GenreFilter.choices.filter { it.id !in hidden }
            .sortedWith(compareBy(java.text.Collator.getInstance(java.util.Locale("pt"))) { it.label(pt) }) +
            (if (nsfw) GENRES.filter { it.id == "adult" } else emptyList())
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Spacer(Modifier.width(4.dp))
            PillSearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = "O que está procurando?",
                modifier = Modifier.weight(1f),
                trailing = {
                    FilledIconButton(onClick = { search() }, modifier = Modifier.padding(end = 4.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, "Buscar")
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
            )
        }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().pane().navigationBarsPadding(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "title") {
            Text(
                if (pt) "Categorias" else "Categories",
                style = MaterialTheme.typography.headlineLargeEmphasized,
                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp, start = 4.dp),
            )
        }
        items(genres, key = { it.id }) { g ->
            CategoryCard(g, g.label(pt)) { nav.push(Screen.Genre(g)) }
        }
    }
    }
}

/** Card colorido da categoria com a capa de uma obra do gênero entrando em diagonal pela direita. */
@Composable
private fun CategoryCard(genre: Genre, label: String, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val hue = GENRE_HUES[genre.id] ?: 210f
    val container = if (dark) Color.hsl(hue, 0.38f, 0.33f) else Color.hsl(hue, 0.55f, 0.78f)
    val content = if (dark) Color.White else Color.hsl(hue, 0.6f, 0.14f)

    Box(
        Modifier
            .fillMaxWidth()
            .height(112.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(container)
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
    ) {
        run {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .fillMaxWidth(0.62f)
                    .clip(GenericShape { size, _ ->
                        moveTo(size.width * 0.38f, 0f)
                        lineTo(size.width, 0f)
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    })
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        // dissolve a capa na cor do card, da esquerda para a direita
                        drawRect(
                            Brush.horizontalGradient(0f to Color.Transparent, 0.55f to Color.Black),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                val art by androidx.compose.runtime.produceState(GenreArt.cached(genre.id), genre.id) {
                    if (value == null) value = GenreArt.load(genre.id)
                }
                art?.let { Image(
                    it,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                ) }
            }
        }
        Text(
            label,
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = content,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 18.dp, end = 56.dp),
        )
    }
}

/** Feed de um gênero, aberto por uma categoria da busca. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenreScreen(genre: Genre) {
    val nav = LocalNav.current
    val langs by App.instance.settings.langs.collectAsState()
    val pt = langs.isEmpty() || langs.any { it == "pt" || it == "es" }
    val nsfw by App.instance.settings.allowNsfw.collectAsState()
    val hidden by App.instance.settings.hiddenGenres.collectAsState()
    val state = remember(genre, nsfw, hidden) { FeedState.of(genre, nsfw, hidden) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(genre.label(pt), style = MaterialTheme.typography.titleLargeEmphasized) },
                navigationIcon = {
                    IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                },
            )
        },
    ) { pad ->
        Box(Modifier.padding(top = pad.calculateTopPadding()).fillMaxSize().pane()) {
            FeedGrid(state, pt = pt)
        }
    }
}
