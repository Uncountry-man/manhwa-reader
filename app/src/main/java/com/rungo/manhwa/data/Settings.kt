package com.rungo.manhwa.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Idioma exibido na tela de boas-vindas; [bases] casa com códigos do índice (pt → pt, pt-BR...). */
data class LangOption(val label: String, val bases: List<String>)

val LANG_OPTIONS = listOf(
    LangOption("Português", listOf("pt")),
    LangOption("English", listOf("en")),
    LangOption("Español", listOf("es")),
    LangOption("한국어 (Coreano)", listOf("ko")),
    LangOption("Français", listOf("fr")),
    LangOption("Italiano", listOf("it")),
    LangOption("Bahasa Indonesia", listOf("id")),
    LangOption("Tiếng Việt", listOf("vi")),
    LangOption("ไทย", listOf("th")),
    LangOption("Русский", listOf("ru")),
    LangOption("Türkçe", listOf("tr")),
    LangOption("العربية", listOf("ar")),
    LangOption("中文", listOf("zh")),
    LangOption("日本語", listOf("ja")),
)

/** Vale para "pt" casar "pt" e "pt-BR", "zh" casar "zh-Hans" etc. */
fun langMatches(code: String, bases: Collection<String>) =
    bases.any { code.equals(it, true) || code.startsWith("$it-", true) || code.startsWith("${it}_", true) }

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _onboarded = MutableStateFlow(prefs.getBoolean("onboarded", false))
    val onboarded: StateFlow<Boolean> = _onboarded.asStateFlow()

    /** Bases de idioma escolhidas (ex.: "pt", "en"). */
    private val _langs = MutableStateFlow(prefs.getStringSet("langs", emptySet()).orEmpty())
    val langs: StateFlow<Set<String>> = _langs.asStateFlow()

    /** Viu a apresentação (páginas de boas-vindas); ao reabrir Idiomas vai direto à escolha. */
    private val _introSeen = MutableStateFlow(prefs.getBoolean("introSeen", false))
    val introSeen: StateFlow<Boolean> = _introSeen.asStateFlow()

    fun setIntroSeen() {
        prefs.edit().putBoolean("introSeen", true).apply()
        _introSeen.value = true
    }

    /**
     * Tela "Preparando" em tela cheia (só em memória): pedida ao concluir a escolha de idiomas
     * e ao ligar +18, enquanto o [AutoInstaller] instala as novas fontes.
     */
    private val _preparing = MutableStateFlow(false)
    val preparing: StateFlow<Boolean> = _preparing.asStateFlow()

    fun requestPreparing() {
        _preparing.value = true
    }

    fun finishPreparing() {
        _preparing.value = false
    }

    /** Voltar da escolha de idiomas reaberta por "Mais": nada muda. */
    fun cancelReopen() {
        if (_langs.value.isNotEmpty()) _onboarded.value = true
    }

    fun finishOnboarding(langs: Set<String>) {
        _preparing.value = true
        // escolher idiomas de novo reativa a instalação automática (se "Remover todas" a pausou)
        prefs.edit().putStringSet("langs", langs).putBoolean("onboarded", true)
            .putBoolean("autoPaused", false).apply()
        _autoPaused.value = false
        _langs.value = langs
        _onboarded.value = true
    }

    private val _autoUpdate = MutableStateFlow(prefs.getBoolean("autoUpdate", true))
    val autoUpdate: StateFlow<Boolean> = _autoUpdate.asStateFlow()

    fun setAutoUpdate(v: Boolean) {
        prefs.edit().putBoolean("autoUpdate", v).apply()
        _autoUpdate.value = v
    }

    /**
     * Conteúdo +18 (extensões com contentWarning == 3 no índice).
     * Padrão DESLIGADO: a instalação automática pula essas extensões e a tela de
     * Extensões as esconde. Ligando, elas passam a ser instaladas/mostradas.
     */
    private val _allowNsfw = MutableStateFlow(prefs.getBoolean("allowNsfw", false))
    val allowNsfw: StateFlow<Boolean> = _allowNsfw.asStateFlow()

    fun setAllowNsfw(v: Boolean) {
        prefs.edit().putBoolean("allowNsfw", v).apply()
        _allowNsfw.value = v
    }

    /**
     * Gêneros escondidos (ids de [com.rungo.manhwa.ui.GENRES], ex.: "romance"): obras com eles
     * não aparecem no Início, no Feed, nas categorias nem nas buscas. Padrão: nenhum.
     */
    private val _hiddenGenres = MutableStateFlow(prefs.getStringSet("hiddenGenres", emptySet()).orEmpty().toSet())
    val hiddenGenres: StateFlow<Set<String>> = _hiddenGenres.asStateFlow()

    fun setGenreHidden(id: String, hidden: Boolean) {
        val now = if (hidden) _hiddenGenres.value + id else _hiddenGenres.value - id
        if (now == _hiddenGenres.value) return
        prefs.edit().putStringSet("hiddenGenres", now).apply()
        _hiddenGenres.value = now
    }

    /**
     * Pacotes que o usuário removeu manualmente: a instalação automática não
     * os reinstala (até ele instalar de novo pela tela de Extensões).
     */
    private val _dismissed = MutableStateFlow(prefs.getStringSet("dismissed", emptySet()).orEmpty().toSet())
    val dismissed: StateFlow<Set<String>> = _dismissed.asStateFlow()

    fun setDismissed(pkg: String, dismissed: Boolean) {
        val now = if (dismissed) _dismissed.value + pkg else _dismissed.value - pkg
        if (now == _dismissed.value) return
        prefs.edit().putStringSet("dismissed", now).apply()
        _dismissed.value = now
    }

    /**
     * Instalação automática pausada (ligada por "Remover todas" na tela de Extensões).
     * Volta a funcionar quando o usuário escolhe idiomas de novo ou toca em
     * "Reinstalar fontes dos meus idiomas" ([resumeAutoInstall]).
     */
    private val _autoPaused = MutableStateFlow(prefs.getBoolean("autoPaused", false))
    val autoPaused: StateFlow<Boolean> = _autoPaused.asStateFlow()

    fun setAutoPaused(v: Boolean) {
        prefs.edit().putBoolean("autoPaused", v).apply()
        _autoPaused.value = v
    }

    /** Despausa e esquece as remoções manuais: reinstala tudo dos idiomas escolhidos. */
    fun resumeAutoInstall() {
        prefs.edit().putBoolean("autoPaused", false).putStringSet("dismissed", emptySet()).apply()
        _dismissed.value = emptySet()
        _autoPaused.value = false
    }

    /** Colunas da grade do feed (2, 3 ou 4). Padrão 2. */
    /** Ordem dos capítulos no Detalhe (true = antigos primeiro), lembrada para todas as obras. */
    private val _oldestFirst = MutableStateFlow(prefs.getBoolean("oldestFirst", false))
    val oldestFirst: StateFlow<Boolean> = _oldestFirst.asStateFlow()

    fun setOldestFirst(v: Boolean) {
        prefs.edit().putBoolean("oldestFirst", v).apply()
        _oldestFirst.value = v
    }

    private val _gridCols = MutableStateFlow(prefs.getInt("gridCols", 2))
    val gridCols: StateFlow<Int> = _gridCols.asStateFlow()

    fun setGridCols(v: Int) {
        prefs.edit().putInt("gridCols", v).apply()
        _gridCols.value = v
    }

    /** Tema do app: 0 = seguir o sistema, 1 = claro, 2 = escuro. O leitor é sempre escuro. */
    private val _themeMode = MutableStateFlow(prefs.getInt("themeMode", 0))
    val themeMode: StateFlow<Int> = _themeMode.asStateFlow()

    fun setThemeMode(v: Int) {
        prefs.edit().putInt("themeMode", v).apply()
        _themeMode.value = v
    }

    /**
     * Paleta de cores do app ("dynamic" = Material You, "purple" = padrão, ou outra de
     * `ui/Palettes.kt`). Sem escolha salva, herda a antiga chave "dynamicColor" (padrão ligada).
     */
    private val _palette = MutableStateFlow(
        prefs.getString("palette", null)
            ?: if (prefs.getBoolean("dynamicColor", true)) "dynamic" else "purple"
    )
    val palette: StateFlow<String> = _palette.asStateFlow()

    /**
     * Paleta que o usuário já usava antes do Komi VIP existir: continua liberada para ele
     * (gravada uma vez, na primeira abertura desta versão).
     */
    val legacyPalette: String = prefs.getString("legacyPalette", null)
        ?: _palette.value.also { prefs.edit().putString("legacyPalette", it).apply() }

    fun setPalette(v: String) {
        prefs.edit().putString("palette", v).apply()
        _palette.value = v
    }

    /** Leitor: 0 = Webtoon (rolagem contínua), 1 = Paginado (horizontal). */
    private val _readerMode = MutableStateFlow(prefs.getInt("readerMode", 0))
    val readerMode: StateFlow<Int> = _readerMode.asStateFlow()

    fun setReaderMode(v: Int) {
        prefs.edit().putInt("readerMode", v).apply()
        _readerMode.value = v
    }

    /** Leitor (modo paginado): 0 = Folhear (livro), 1 = Deslizar, 2 = Sem animação. */
    private val _pageAnim = MutableStateFlow(prefs.getInt("pageAnim", 0))
    val pageAnim: StateFlow<Int> = _pageAnim.asStateFlow()

    fun setPageAnim(v: Int) {
        prefs.edit().putInt("pageAnim", v).apply()
        _pageAnim.value = v
    }

    /** Leitor: 0 = livre (segue o sistema), 1 = retrato, 2 = paisagem. */
    private val _readerRotation = MutableStateFlow(prefs.getInt("readerRotation", 0))
    val readerRotation: StateFlow<Int> = _readerRotation.asStateFlow()

    fun setReaderRotation(v: Int) {
        prefs.edit().putInt("readerRotation", v).apply()
        _readerRotation.value = v
    }

    /** Leitor: corta margens uniformes (brancas/pretas) das páginas. */
    private val _cropBorders = MutableStateFlow(prefs.getBoolean("cropBorders", false))
    val cropBorders: StateFlow<Boolean> = _cropBorders.asStateFlow()

    fun setCropBorders(v: Boolean) {
        prefs.edit().putBoolean("cropBorders", v).apply()
        _cropBorders.value = v
    }

    /** Leitor: mostrar sequência e progresso do dia (fim do capítulo e aviso ao subir a sequência). */
    private val _readerStats = MutableStateFlow(prefs.getBoolean("readerStats", true))
    val readerStats: StateFlow<Boolean> = _readerStats.asStateFlow()

    fun setReaderStats(v: Boolean) {
        prefs.edit().putBoolean("readerStats", v).apply()
        _readerStats.value = v
    }

    /** Leitor: manter a tela ligada enquanto lê. */
    private val _readerKeepOn = MutableStateFlow(prefs.getBoolean("readerKeepOn", true))
    val readerKeepOn: StateFlow<Boolean> = _readerKeepOn.asStateFlow()

    fun setReaderKeepOn(v: Boolean) {
        prefs.edit().putBoolean("readerKeepOn", v).apply()
        _readerKeepOn.value = v
    }

    /** Leitor: brilho próprio (0.01..1) ou -1 = o do sistema. */
    private val _readerBrightness = MutableStateFlow(prefs.getFloat("readerBrightness", -1f))
    val readerBrightness: StateFlow<Float> = _readerBrightness.asStateFlow()

    fun setReaderBrightness(v: Float) {
        prefs.edit().putFloat("readerBrightness", v).apply()
        _readerBrightness.value = v
    }

    /** Leitor: filtro de luz azul (0 = desligado, até 1 = forte). */
    private val _readerFilter = MutableStateFlow(prefs.getFloat("readerFilter", 0f))
    val readerFilter: StateFlow<Float> = _readerFilter.asStateFlow()

    fun setReaderFilter(v: Float) {
        prefs.edit().putFloat("readerFilter", v).apply()
        _readerFilter.value = v
    }

    /** Leitor: velocidade da rolagem automática (1 = devagar .. 10 = rápido). */
    private val _readerAutoSpeed = MutableStateFlow(prefs.getInt("readerAutoSpeed", 4))
    val readerAutoSpeed: StateFlow<Int> = _readerAutoSpeed.asStateFlow()

    fun setReaderAutoSpeed(v: Int) {
        prefs.edit().putInt("readerAutoSpeed", v).apply()
        _readerAutoSpeed.value = v
    }

    /** Tema escuro com preto puro (Komi Ultra). */
    private val _amoled = MutableStateFlow(prefs.getBoolean("amoled", false))
    val amoled: StateFlow<Boolean> = _amoled.asStateFlow()

    fun setAmoled(v: Boolean) {
        prefs.edit().putBoolean("amoled", v).apply()
        _amoled.value = v
    }

    /** Ícone do app no launcher ([AppIconChoice.id]); Komi Ultra. */
    private val _appIcon = MutableStateFlow(prefs.getString("appIcon", AppIconChoice.DEFAULT.id)!!)
    val appIcon: StateFlow<String> = _appIcon.asStateFlow()

    fun setAppIconPref(v: String) {
        // commit (síncrono): trocar o alias do launcher pode encerrar o app logo em seguida
        prefs.edit().putString("appIcon", v).commit()
        _appIcon.value = v
    }

    fun reopenOnboarding() {
        _onboarded.value = false
    }
}
