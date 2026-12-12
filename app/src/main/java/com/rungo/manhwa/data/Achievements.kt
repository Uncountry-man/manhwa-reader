package com.rungo.manhwa.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Conquistas (medalhas). Saem das estatísticas ([Stats]) e da Biblioteca; uma vez desbloqueada,
 * fica para sempre (perder a sequência não tira a medalha).
 */
object Achievements {

    enum class Tier { BRONZE, SILVER, GOLD }

    /** Tipo de ícone (a tela escolhe o desenho). */
    enum class Kind { CHAPTERS, STREAK, MARATHON, TIME, CAUGHT_UP, NIGHT, MORNING, SOURCES, MANGAS, FAVORITES }

    /** O que as medalhas olham para calcular o progresso. */
    class Ctx(val data: Stats.Data, val bestStreak: Int, val favorites: Int) {
        val chapters = data.totalChapters + data.before
        val bestDay = data.days.values.maxOfOrNull { it.chapters } ?: 0
        val hours = (data.totalSeconds / 3600).toInt()
        val night = (0..4).sumOf { data.byHour.getOrElse(it) { 0 } }
        val morning = (5..7).sumOf { data.byHour.getOrElse(it) { 0 } }
        val sources = data.mangas.values.filter { it.chapters > 0 }.map { it.sourceId }.toSet().size
        val mangas = data.mangas.values.count { it.chapters > 0 }
    }

    data class Def(
        val id: String,
        val title: String,
        val desc: String,
        val kind: Kind,
        val tier: Tier,
        val target: Int,
        val value: (Ctx) -> Int,
    )

    val all: List<Def> = buildList {
        fun chapters(id: String, title: String, n: Int, tier: Tier) =
            add(Def(id, title, if (n == 1) "Leia seu primeiro capítulo" else "Leia $n capítulos", Kind.CHAPTERS, tier, n) { it.chapters })
        chapters("ch1", "Primeira página", 1, Tier.BRONZE)
        chapters("ch10", "Pegando o ritmo", 10, Tier.BRONZE)
        chapters("ch100", "Leitor de verdade", 100, Tier.SILVER)
        chapters("ch500", "Devorador", 500, Tier.SILVER)
        chapters("ch1000", "Mil capítulos", 1000, Tier.GOLD)
        chapters("ch5000", "Lenda do Komi", 5000, Tier.GOLD)

        fun streak(id: String, title: String, n: Int, tier: Tier) =
            add(Def(id, title, "Leia $n dias seguidos", Kind.STREAK, tier, n) { it.bestStreak })
        streak("st3", "Aquecendo", 3, Tier.BRONZE)
        streak("st7", "Uma semana", 7, Tier.BRONZE)
        streak("st30", "Um mês sem parar", 30, Tier.SILVER)
        streak("st100", "Cem dias", 100, Tier.GOLD)
        streak("st365", "Um ano inteiro", 365, Tier.GOLD)

        add(Def("day10", "Maratona", "Leia 10 capítulos em um dia", Kind.MARATHON, Tier.BRONZE, 10) { it.bestDay })
        add(Def("day30", "Maratona épica", "Leia 30 capítulos em um dia", Kind.MARATHON, Tier.SILVER, 30) { it.bestDay })
        add(Def("day100", "Não dormi", "Leia 100 capítulos em um dia", Kind.MARATHON, Tier.GOLD, 100) { it.bestDay })

        add(Def("h1", "Primeira hora", "Passe 1 hora lendo", Kind.TIME, Tier.BRONZE, 1) { it.hours })
        add(Def("h10", "Dez horas", "Passe 10 horas lendo", Kind.TIME, Tier.SILVER, 10) { it.hours })
        add(Def("h100", "Cem horas", "Passe 100 horas lendo", Kind.TIME, Tier.GOLD, 100) { it.hours })

        add(Def("up1", "Em dia", "Chegue ao capítulo mais novo de uma obra", Kind.CAUGHT_UP, Tier.BRONZE, 1) { it.data.caughtUp.size })
        add(Def("up10", "Esperando o próximo", "Fique em dia com 10 obras", Kind.CAUGHT_UP, Tier.SILVER, 10) { it.data.caughtUp.size })

        add(Def("m10", "Explorador", "Leia 10 obras diferentes", Kind.MANGAS, Tier.BRONZE, 10) { it.mangas })
        add(Def("m50", "Colecionador de histórias", "Leia 50 obras diferentes", Kind.MANGAS, Tier.SILVER, 50) { it.mangas })
        add(Def("src5", "Rato de fontes", "Leia em 5 fontes diferentes", Kind.SOURCES, Tier.BRONZE, 5) { it.sources })
        add(Def("fav50", "Biblioteca cheia", "Tenha 50 obras na Biblioteca", Kind.FAVORITES, Tier.SILVER, 50) { it.favorites })

        add(Def("night", "Coruja", "Leia 20 capítulos de madrugada (0h–5h)", Kind.NIGHT, Tier.SILVER, 20) { it.night })
        add(Def("morning", "Madrugador", "Leia 20 capítulos cedo (5h–8h)", Kind.MORNING, Tier.SILVER, 20) { it.morning })
    }

    /** Medalha desbloqueada agora (para o aviso). */
    data class Unlock(val defs: List<Def>)

    private const val PREFS = "achievements"
    private const val KEY = "unlocked"
    private val ser = MapSerializer(String.serializer(), Long.serializer())
    private val json = Json { ignoreUnknownKeys = true }

    private lateinit var prefs: android.content.SharedPreferences
    private val _unlocked = MutableStateFlow<Map<String, Long>>(emptyMap())
    /** id → quando desbloqueou. */
    val unlocked: StateFlow<Map<String, Long>> = _unlocked.asStateFlow()

    private val _events = MutableSharedFlow<Unlock>(extraBufferCapacity = 4)
    /** Desbloqueios novos (a tela mostra um aviso). */
    val events: SharedFlow<Unlock> = _events.asSharedFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun ctx(): Ctx = Ctx(Stats.data.value, Stats.streak.value.best, runCatching { com.rungo.manhwa.App.instance.library.favorites.value.size }.getOrDefault(0))

    @OptIn(FlowPreview::class)
    fun init(context: Context, library: Library) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString(ser, it) }.getOrNull() }
        _unlocked.value = saved.orEmpty()
        // primeira vez: o que já foi conquistado entra sem aviso (não despeja 10 avisos de uma vez)
        var silent = saved == null
        scope.launch {
            combine(Stats.data, Stats.streak, library.favorites) { d, s, f -> Ctx(d, s.best, f.size) }
                .debounce(500)
                .collect { c ->
                    check(context, c, silent)
                    silent = false
                }
        }
    }

    private fun check(context: Context, c: Ctx, silent: Boolean) {
        val now = System.currentTimeMillis()
        val fresh = all.filter { it.id !in _unlocked.value && it.value(c) >= it.target }
        if (fresh.isEmpty()) {
            if (silent) save()
            return
        }
        _unlocked.value = _unlocked.value + fresh.associate { it.id to now }
        save()
        if (silent) return
        _events.tryEmit(Unlock(fresh))
        val title = if (fresh.size == 1) "Conquista desbloqueada: ${fresh[0].title}" else "${fresh.size} conquistas desbloqueadas"
        val body = fresh.joinToString("\n") { "${it.title}: ${it.desc}" }
        Inbox.add(context, "ach-" + fresh.joinToString("-") { it.id }, title, body, null)
    }

    /** Junta um backup (fica a data mais antiga de cada medalha). */
    fun merge(b: Map<String, Long>) {
        _unlocked.value = (_unlocked.value.keys + b.keys).associateWith { k ->
            listOfNotNull(_unlocked.value[k], b[k]).min()
        }
        save()
    }

    private fun save() {
        if (::prefs.isInitialized) prefs.edit().putString(KEY, json.encodeToString(ser, _unlocked.value)).apply()
    }
}
