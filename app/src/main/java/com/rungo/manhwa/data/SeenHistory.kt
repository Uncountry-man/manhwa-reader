package com.rungo.manhwa.data

import android.content.Context
import android.util.Log
import com.rungo.manhwa.App
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.text.Normalizer
import kotlin.random.Random

/**
 * O que o usuário já viu no Início e no Feed, salvo entre aberturas do app.
 *
 * Uma obra vista há pouco (ou que já está na Biblioteca/Histórico) é "velha": o Início e o Feed
 * a mandam para o fim da fila e buscam as próximas páginas das fontes atrás de obras novas.
 * As velhas só aparecem se as fontes não tiverem mais nada, começando pelas vistas há mais tempo.
 */
object SeenHistory {
    enum class Area(val ttlMs: Long) {
        /** Grade do Início: capas passam rápido, então voltam a valer depois de 1 dia e meio. */
        HOME(36L * 60 * 60 * 1000),
        /** Feed: cada obra ocupa a tela inteira, então demora mais para repetir. */
        FEED(5L * 24 * 60 * 60 * 1000),
    }

    private const val MAX_PER_AREA = 4000
    private const val TAG = "SeenHistory"

    /** Muda a cada abertura do app: o sorteio das fontes não fica sempre igual. */
    val sessionSeed: Long = Random.nextLong()

    private val maps = Area.entries.associateWith { LinkedHashMap<String, Long>() }
    private lateinit var file: File
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saveJob: Job? = null
    private var dirty = false

    // títulos da Biblioteca e do Histórico (recalculado só quando as listas mudam)
    private var libSnapshot: Pair<Any?, Any?>? = null
    private var libKeys: Set<String> = emptySet()

    fun init(context: Context) {
        file = File(context.filesDir, "seen.json")
        scope.launch {
            runCatching {
                if (!file.exists()) return@runCatching
                val data = json.decodeFromString<Map<String, Map<String, Long>>>(file.readText())
                val cutoff = System.currentTimeMillis() - Area.entries.maxOf { it.ttlMs }
                synchronized(this@SeenHistory) {
                    for (area in Area.entries) {
                        data[area.name]?.entries?.sortedBy { it.value }?.forEach { (k, t) ->
                            if (t > cutoff) maps.getValue(area)[k] = t
                        }
                    }
                }
            }.onFailure { Log.w(TAG, "Não deu para ler o histórico: ${it.message}") }
        }
    }

    /** Mesma normalização para todo lugar: sem acento, minúsculo, só letras e números. */
    fun key(title: String): String = Normalizer.normalize(title, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "")

    /** Quando a obra foi vista pela última vez nesta área (0 = nunca). */
    @Synchronized
    fun lastSeen(area: Area, title: String): Long = maps.getValue(area)[key(title)] ?: 0L

    /** true se a obra foi vista há pouco nesta área ou já está na Biblioteca/Histórico. */
    fun isStale(area: Area, title: String): Boolean {
        val t = lastSeen(area, title)
        if (t > 0 && System.currentTimeMillis() - t < area.ttlMs) return true
        return key(title) in libraryKeys()
    }

    @Synchronized
    fun mark(area: Area, title: String) {
        val k = key(title)
        if (k.isEmpty()) return
        val m = maps.getValue(area)
        m.remove(k) // reinsere no fim: o mapa fica ordenado do mais antigo para o mais novo
        m[k] = System.currentTimeMillis()
        while (m.size > MAX_PER_AREA) m.remove(m.keys.first())
        dirty = true
        scheduleSave()
    }

    @Synchronized
    fun clear() {
        maps.values.forEach { it.clear() }
        dirty = true
        scheduleSave()
    }

    /** Grava já (o app foi para o fundo). */
    fun flush() {
        saveJob?.cancel()
        scope.launch { save() }
    }

    private fun scheduleSave() {
        if (saveJob?.isActive == true) return
        saveJob = scope.launch {
            delay(3_000)
            save()
        }
    }

    private fun save() {
        if (!::file.isInitialized) return
        val snapshot = synchronized(this) {
            if (!dirty) return
            dirty = false
            maps.mapKeys { it.key.name }.mapValues { LinkedHashMap(it.value) }
        }
        runCatching {
            val tmp = File(file.parentFile, "seen.json.tmp")
            tmp.writeText(json.encodeToString(snapshot))
            tmp.renameTo(file)
        }.onFailure { Log.w(TAG, "Não deu para salvar o histórico: ${it.message}") }
    }

    private fun libraryKeys(): Set<String> {
        val lib = runCatching { App.instance.library }.getOrNull() ?: return emptySet()
        val fav = lib.favorites.value
        val hist = lib.history.value
        synchronized(this) {
            val snap = libSnapshot
            if (snap == null || snap.first !== fav || snap.second !== hist) {
                libKeys = (fav.asSequence() + hist.asSequence()).map { key(it.title) }.toHashSet()
                libSnapshot = fav to hist
            }
            return libKeys
        }
    }
}
