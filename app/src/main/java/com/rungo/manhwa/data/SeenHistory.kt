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
                    data["COVERS"]?.entries?.sortedBy { it.value }?.forEach { (k, t) ->
                        if (t > cutoff) k.toLongOrNull()?.let { covers[it] = t }
                    }
                    for (area in Area.entries) {
                        data[area.name]?.entries?.sortedBy { it.value }?.forEach { (k, t) ->
                            if (t > cutoff) maps.getValue(area)[k] = t
                        }
                    }
                }
            }.onFailure { Log.w(TAG, "Não deu para ler o histórico: ${it.message}") }
        }
    }

    // "[Uncensored]", "(Remake)", "{Novo}"... e marcas que as scans grudam no título
    private val bracketed = Regex("[\\[(（【{][^\\])）】}]*[\\])）】}]")
    private val noise = Regex(
        "\\b(uncensored|censored|sem censura|remake|official|oficial|colored|colorido|full color|pt[ -]br|raw)\\b",
    )

    /**
     * Mesma obra, mesmo título: sem acento, minúsculo, sem o que vem entre colchetes/parênteses,
     * sem marcas de scan ("uncensored", "remake", "pt-br"...) e só letras e números.
     */
    fun key(title: String): String {
        val base = Normalizer.normalize(title, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()
        val clean = base.replace(bracketed, " ").replace(noise, " ").replace(Regex("[^\\p{L}\\p{N}]+"), "")
        // título que era só marca/colchetes: usa o completo, para não juntar obras diferentes
        return clean.ifEmpty { base.replace(Regex("[^\\p{L}\\p{N}]+"), "") }
    }

    // ---- capas: a mesma obra em outro idioma/fonte tem outro título, mas quase sempre a mesma capa ----
    private val covers = LinkedHashMap<Long, Long>()
    private const val COVER_DISTANCE = 7

    /** Impressão digital da capa (dHash 64 bits): capas iguais em tamanhos/qualidades diferentes dão quase o mesmo número. */
    fun coverHash(bmp0: android.graphics.Bitmap): Long? = runCatching {
        val bmp = if (bmp0.config == android.graphics.Bitmap.Config.HARDWARE) bmp0.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else bmp0
        val small = android.graphics.Bitmap.createScaledBitmap(bmp, 9, 8, true)
        var h = 0L
        for (y in 0 until 8) for (x in 0 until 8) {
            if (luma(small.getPixel(x, y)) > luma(small.getPixel(x + 1, y))) h = h or (1L shl (y * 8 + x))
        }
        if (small !== bmp) small.recycle()
        // capa lisa (quase toda de uma cor) não serve para comparar
        h.takeIf { java.lang.Long.bitCount(it) in 4..60 }
    }.getOrNull()

    private fun luma(c: Int) = ((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114

    fun sameCover(a: Long, b: Long) = java.lang.Long.bitCount(a xor b) <= COVER_DISTANCE

    /** true se uma capa igual passou no Feed há pouco. */
    @Synchronized
    fun coverSeenRecently(hash: Long): Boolean {
        val cutoff = System.currentTimeMillis() - Area.FEED.ttlMs
        return covers.any { (h, t) -> t > cutoff && sameCover(h, hash) }
    }

    @Synchronized
    fun markCover(hash: Long) {
        covers.remove(hash)
        covers[hash] = System.currentTimeMillis()
        while (covers.size > MAX_PER_AREA) covers.remove(covers.keys.first())
        dirty = true
        scheduleSave()
    }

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
        covers.clear()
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
            maps.mapKeys { it.key.name }.mapValues { LinkedHashMap(it.value) } +
                ("COVERS" to LinkedHashMap(covers.mapKeys { it.key.toString() }))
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
