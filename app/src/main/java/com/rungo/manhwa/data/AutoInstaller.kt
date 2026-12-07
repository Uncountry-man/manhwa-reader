package com.rungo.manhwa.data

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

/** Progresso da instalação automática, mostrado na Home ("Preparando fontes… X/Y"). */
data class AutoInstallState(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val failed: Int = 0,
    /** Todas as tentativas falharam por rede: provavelmente sem internet. */
    val offline: Boolean = false,
    /** Nome da última extensão que ficou pronta (mostrado na tela "Preparando"). */
    val lastName: String? = null,
)

/**
 * Instala sozinho, em segundo plano, as extensões dos idiomas escolhidos na boas-vindas,
 * para o usuário não precisar ir na tela de Extensões.
 *
 * Regras:
 * - Alvo = extensões do índice com alguma fonte cujo idioma casa com [Settings.langs] ([langMatches]).
 * - Extensões só "all"/"other" (Komga, Jellyfin, LANraragi, Cubari, Comick…) NÃO entram: em geral
 *   são servidores próprios que exigem configuração ou estão quebradas; instalar dezenas delas só
 *   pesaria. Exceção: [ALL_WHITELIST], poucas que funcionam sem configurar.
 *   Extensões multi-idioma que TÊM fonte no idioma (MangaDex, Webtoons.com…) entram normalmente;
 *   a Home mostra só as fontes do idioma ([ExtensionManager.visibleSources]).
 * - +18 (contentWarning == 3): só se [Settings.allowNsfw] estiver ligado (padrão desligado).
 * - Pula as já instaladas, as em instalação e as que o usuário removeu ([Settings.dismissed]).
 * - Downloads limitados a [ExtensionManager.MAX_PARALLEL_DOWNLOADS] simultâneos; as focadas em
 *   manhwa ([ManhwaFilter]) vão primeiro na fila. Falhas são contadas e não travam as outras.
 * - Reexecuta quando idiomas / +18 / índice mudam; atualizações seguem o auto-update existente.
 */
class AutoInstaller(
    private val extensions: ExtensionManager,
    private val settings: Settings,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(AutoInstallState())
    val state: StateFlow<AutoInstallState> = _state.asStateFlow()

    private val retryTick = MutableStateFlow(0)

    fun start() {
        scope.launch {
            combine(
                extensions.ready,
                settings.onboarded,
                settings.langs,
                settings.allowNsfw,
                extensions.available,
            ) { ready, onboarded, langs, nsfw, available ->
                if (!ready || !onboarded || langs.isEmpty()) emptyList()
                else available.filter { wanted(it, langs, nsfw) }
            }
                .combine(settings.dismissed) { list, dismissed -> list.filter { it.packageName !in dismissed } }
                // "Remover todas" pausa a instalação automática
                .combine(settings.autoPaused) { list, paused -> if (paused) emptyList() else list }
                // o índice é baixado de novo a cada abertura: só reinicia se o conjunto mudar
                .distinctUntilChanged { a, b -> a.map { it.packageName } == b.map { it.packageName } }
                .combine(retryTick) { list, _ -> list }
                .collectLatest { run(it) }
        }
    }

    /** Tenta de novo (botão da Home): baixa o índice se faltou e reinstala o que falhou. */
    fun retry() {
        scope.launch {
            if (extensions.available.value.isEmpty() || extensions.error.value != null) extensions.refresh()
            retryTick.update { it + 1 }
        }
    }

    private suspend fun run(targets: List<StoreExtension>) {
        val installed = extensions.installed.value
        val todo = targets
            .filter { it.packageName !in installed }
            .sortedWith(compareBy({ !ManhwaFilter.isManhwa(it) }, { it.langs.size > 1 }, { it.name.lowercase() }))
        if (todo.isEmpty()) {
            _state.value = AutoInstallState()
            return
        }
        Log.i(TAG, "Instalando automaticamente ${todo.size} extensões")
        _state.value = AutoInstallState(running = true, total = todo.size)
        var networkFails = 0
        try {
            coroutineScope {
                todo.forEach { ext ->
                    launch {
                        // a concorrência é limitada pelo semáforo dentro do ExtensionManager
                        val err = if (ext.packageName in extensions.installed.value) null else extensions.installAwait(ext)
                        if (err is IOException) synchronized(this@AutoInstaller) { networkFails++ }
                        _state.update {
                            it.copy(
                                done = it.done + 1,
                                failed = it.failed + if (err != null) 1 else 0,
                                lastName = if (err == null) ext.name else it.lastName,
                            )
                        }
                    }
                }
            }
        } finally {
            _state.update {
                it.copy(running = false, offline = it.failed > 0 && networkFails == it.failed && it.failed == it.total)
            }
            Log.i(TAG, "Instalação automática: ${_state.value}")
        }
    }

    companion object {
        private const val TAG = "AutoInstaller"

        /** Extensões só "all" que valem a pena instalar sem perguntar (não exigem servidor próprio). */
        val ALL_WHITELIST = setOf("Taddy INK (Webtoons)")

        fun wanted(ext: StoreExtension, langs: Set<String>, allowNsfw: Boolean): Boolean {
            if (ext.isNsfw && !allowNsfw) return false
            val specific = ext.langs.filter { it != "all" && it != "other" }
            if (specific.any { langMatches(it, langs) }) return true
            return specific.isEmpty() && ext.name in ALL_WHITELIST
        }
    }
}
