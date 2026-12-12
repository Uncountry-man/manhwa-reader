package com.rungo.manhwa.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Registro de leitura (base das estatísticas, sequência e conquistas). Tudo local, em JSON.
 *
 * - Capítulo conta quando o leitor o marca como lido pela primeira vez (reler não conta de novo;
 *   marcar como lido na tela da obra também não, porque não foi lido de verdade).
 * - Tempo conta só com o leitor na frente e a pessoa mexendo (parado por mais de 2 min, pausa).
 * - O que foi lido antes desta versão não tem data: fica só no total, como [Data.before].
 */
object Stats {

    /** Um dia de leitura (chave "yyyy-MM-dd" em [Data.days]). */
    @Serializable
    data class Day(
        val chapters: Int = 0,
        val seconds: Long = 0,
        /** Obras lidas no dia (chave da obra). */
        val mangas: Set<String> = emptySet(),
    )

    /** Totais por obra: para "obra mais lida", fontes e gêneros. */
    @Serializable
    data class MangaStat(
        val title: String = "",
        val thumb: String? = null,
        val sourceId: Long = 0,
        val chapters: Int = 0,
        val seconds: Long = 0,
        val lastRead: Long = 0,
    )

    @Serializable
    data class Data(
        val days: Map<String, Day> = emptyMap(),
        val mangas: Map<String, MangaStat> = emptyMap(),
        /** Capítulos lidos por hora do dia (0..23). */
        val byHour: List<Int> = List(24) { 0 },
        /** Obras em que a pessoa chegou ao último capítulo disponível. */
        val caughtUp: Set<String> = emptySet(),
        /** Capítulos que já estavam lidos quando o registro começou (sem data). */
        val before: Int = 0,
        val startedAt: Long = 0,
    ) {
        val totalChapters: Int get() = days.values.sumOf { it.chapters }
        val totalSeconds: Long get() = days.values.sumOf { it.seconds }
    }

    /** Sequência de dias lendo (regras em [StreakCalc]); recalcula quando lê e na virada do dia. */
    val streak: StateFlow<Streak> by lazy {
        val today = flow { while (true) { emit(LocalDate.now()); delay(60_000) } }.distinctUntilChanged()
        combine(_data, today) { d, t -> StreakCalc.compute(readDays(d), t) }
            .stateIn(scope, SharingStarted.Eagerly, StreakCalc.compute(readDays(_data.value), LocalDate.now()))
    }

    /** Dias com pelo menos 1 capítulo lido. */
    fun readDays(d: Data): Set<LocalDate> =
        d.days.filterValues { it.chapters > 0 }.keys.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()

    private const val PREFS = "stats"
    private const val KEY = "data"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private lateinit var prefs: android.content.SharedPreferences
    private val _data = MutableStateFlow(Data())
    val data: StateFlow<Data> = _data.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var saveJob: Job? = null
    @Volatile private var dirty = false

    fun init(context: Context, library: Library) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString(Data.serializer(), it) }.getOrNull() }
        if (saved != null) {
            _data.value = saved
        } else {
            // primeira vez: o que já estava lido entra só no total, sem data
            _data.value = Data(before = library.read.value.values.sumOf { it.read.size }, startedAt = System.currentTimeMillis())
            dirty = true
            flush()
        }
    }

    private fun today(): String = LocalDate.now().toString()

    /** Capítulo lido no leitor. [isLatest] = era o capítulo mais novo da obra. */
    fun chapterRead(manga: MangaRef, isLatest: Boolean) {
        val now = System.currentTimeMillis()
        val hour = LocalDateTime.now().hour
        _data.update { d ->
            val key = today()
            val day = d.days[key] ?: Day()
            val m = d.mangas[manga.key] ?: MangaStat()
            d.copy(
                days = d.days + (key to day.copy(chapters = day.chapters + 1, mangas = day.mangas + manga.key)),
                mangas = d.mangas + (manga.key to m.copy(
                    title = manga.title, thumb = manga.thumbnailUrl ?: m.thumb, sourceId = manga.sourceId,
                    chapters = m.chapters + 1, lastRead = now,
                )),
                byHour = d.byHour.toMutableList().also { if (it.size == 24) it[hour] = it[hour] + 1 },
                caughtUp = if (isLatest) d.caughtUp + manga.key else d.caughtUp,
            )
        }
        save()
    }

    /** Tempo de leitura ativo na obra (somado ao dia de hoje). */
    fun addTime(manga: MangaRef, seconds: Long) {
        if (seconds <= 0) return
        _data.update { d ->
            val key = today()
            val day = d.days[key] ?: Day()
            val m = d.mangas[manga.key] ?: MangaStat(title = manga.title, thumb = manga.thumbnailUrl, sourceId = manga.sourceId)
            d.copy(
                days = d.days + (key to day.copy(seconds = day.seconds + seconds, mangas = day.mangas + manga.key)),
                mangas = d.mangas + (manga.key to m.copy(seconds = m.seconds + seconds, lastRead = System.currentTimeMillis())),
            )
        }
        save()
    }

    // ---------- backup ----------

    /**
     * Junta um backup sem contar duas vezes: por dia e por obra fica o MAIOR valor
     * (importar o próprio backup no mesmo celular não dobra nada).
     */
    fun merge(b: Data) {
        _data.update { d ->
            val days = d.days.toMutableMap()
            b.days.forEach { (k, x) ->
                val c = days[k]
                days[k] = if (c == null) x else Day(maxOf(c.chapters, x.chapters), maxOf(c.seconds, x.seconds), c.mangas + x.mangas)
            }
            val mangas = d.mangas.toMutableMap()
            b.mangas.forEach { (k, x) ->
                val c = mangas[k]
                mangas[k] = if (c == null) x else c.copy(
                    chapters = maxOf(c.chapters, x.chapters), seconds = maxOf(c.seconds, x.seconds),
                    lastRead = maxOf(c.lastRead, x.lastRead), thumb = c.thumb ?: x.thumb,
                )
            }
            d.copy(
                days = days,
                mangas = mangas,
                byHour = List(24) { maxOf(d.byHour.getOrElse(it) { 0 }, b.byHour.getOrElse(it) { 0 }) },
                caughtUp = d.caughtUp + b.caughtUp,
                before = maxOf(d.before, b.before),
                startedAt = listOf(d.startedAt, b.startedAt).filter { it > 0 }.minOrNull() ?: 0,
            )
        }
        save()
    }

    // ---------- gravação ----------

    private fun save() {
        dirty = true
        if (saveJob?.isActive == true) return
        saveJob = scope.launch { delay(1_500); flush() }
    }

    /** Grava já (app foi para o fundo). */
    fun flush() {
        if (!dirty || !::prefs.isInitialized) return
        dirty = false
        prefs.edit().putString(KEY, json.encodeToString(Data.serializer(), _data.value)).apply()
    }
}
