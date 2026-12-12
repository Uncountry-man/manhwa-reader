package com.rungo.manhwa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rungo.manhwa.BuildConfig

/** Tela "Sobre" (aberta por Mais). */
@Composable
fun AboutScreen() {
    val nav = LocalNav.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Text("Sobre", style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.padding(start = 4.dp))
        }
    Column(
        Modifier
            .fillMaxSize()
            .pane()
            .verticalScroll(rememberScrollState())
            .centeredMaxWidth()
            .navigationBarsPadding()
            .padding(top = 16.dp, bottom = 24.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MorphIcon(
                listOf(MaterialShapes.Cookie9Sided, MaterialShapes.Flower, MaterialShapes.Clover8Leaf, MaterialShapes.SoftBurst),
                BookOpenIcon,
                168.dp,
                stepMs = 2000,
            )
            Spacer(Modifier.height(20.dp))
            Text("Komi", style = MaterialTheme.typography.displaySmallEmphasized, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(
                "Versão ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "Leitor de manhwa, manhua e mangá para Android, com leitor vertical feito para webtoon.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        AboutGroup(
            "Como funciona",
            listOf(
                Triple(ExtensionIcon, "Extensões Keiyoushi", "As obras vêm das extensões do repositório Keiyoushi, no formato do Mihon."),
                Triple(LanguageIcon, "Instalação automática", "Você escolhe os idiomas e o app baixa e prepara sozinho as fontes deles, dentro do app."),
                Triple(BookOpenIcon, "Tudo no aparelho", "Favoritos, histórico e capítulos lidos ficam salvos só no seu celular."),
            ),
        )
        AboutGroup(
            "Créditos",
            listOf(
                Triple(Icons.Default.Favorite, "Mihon", "Código de source-api e network adaptado do Mihon (licença Apache 2.0)."),
                Triple(ExploreIcon, "Keiyoushi", "Extensões de fontes mantidas pela comunidade Keiyoushi."),
            ),
        )

        Text(
            "RunGo Studios",
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 28.dp),
        )
    }
    }
}

@Composable
private fun AboutGroup(title: String, rows: List<Triple<ImageVector, String, String>>) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 28.dp, top = 24.dp, bottom = 8.dp),
    )
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { i, (icon, t, body) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(groupShape(i, rows.size))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(22.dp)) }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(t, style = MaterialTheme.typography.bodyLargeEmphasized)
                    Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
