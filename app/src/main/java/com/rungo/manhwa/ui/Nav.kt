package com.rungo.manhwa.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rungo.manhwa.data.MangaRef

private var nextScreenId = 0L

/** Telas. Cada instância guarda o próprio estado, então voltar não recarrega nada. */
sealed class Screen {
    /** Identidade estável da tela (chave do estado salvo e da animação). */
    val id: Long = nextScreenId++

    class Home : Screen()
    class Browse(val sourceId: Long) : Screen() {
        val state = BrowseState(sourceId)
    }
    class GlobalSearch(val query: String) : Screen() {
        val state = GlobalSearchState(query)
    }
    /** Busca: campo + grade de categorias. */
    class Search : Screen()
    /** Feed de um gênero (aberto pelas categorias da busca). */
    class Genre(val genre: com.rungo.manhwa.ui.Genre) : Screen()
    /** [coverKey]: chave do elemento compartilhado da capa (animação capa da grade → capa do Detalhe). */
    class Detail(val manga: MangaRef, val coverKey: String? = null) : Screen() {
        val state = DetailState(manga)
    }
    /** Migrar a obra para outra fonte (busca o título nas demais). */
    class Migrate(val manga: MangaRef) : Screen() {
        val state = MigrateState(manga)
    }
    class Reader(val manga: MangaRef, val chapterUrl: String) : Screen()
    class Web(val url: String, val sourceId: Long?) : Screen()
    /** Área avançada: gerenciar extensões manualmente (fora do fluxo principal). */
    class Extensions : Screen()
    /** Sobre o app (tela, não diálogo). */
    class About : Screen()
    /** Fila de downloads e capítulos baixados. */
    class Downloads : Screen()
    /** Uma seção de configurações (aberta por "Mais"). */
    class Settings(val section: SettingsSection) : Screen()
    /** Mais → Notificações (avisos recebidos, lidas e não lidas). */
    class Notifications : Screen()
    /** Mais → Estatísticas (sequência, tempo, calendário de leitura). */
    class Stats : Screen()
    /** Ajustes → Gêneros (quais gêneros aparecem). */
    class Genres : Screen()
    /** Planos do Komi VIP. */
    class VipPlans : Screen()
}

class Navigator {
    val stack = mutableStateListOf<Screen>(Screen.Home())
    val current: Screen get() = stack.last()

    /** Direção da última navegação (para a transição deslizar para o lado certo). */
    var lastWasPop by mutableStateOf(false)
        private set

    /** Ids das telas removidas, para o estado salvo delas ser descartado. */
    val removed = ArrayList<Long>()

    fun push(screen: Screen) {
        lastWasPop = false
        stack.add(screen)
    }

    fun replace(screen: Screen) {
        lastWasPop = false
        removed += stack.removeAt(stack.lastIndex).id
        stack.add(screen)
    }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        lastWasPop = true
        removed += stack.removeAt(stack.lastIndex).id
        return true
    }
}
