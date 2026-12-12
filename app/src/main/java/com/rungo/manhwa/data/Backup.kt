@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.rungo.manhwa.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

/**
 * Backup da Biblioteca: exporta/importa o próprio formato (JSON) e importa backups do
 * Mihon/Tachiyomi (.tachibk / .proto.gz). Importar sempre JUNTA com o que já existe, nunca apaga.
 */
object Backup {

    @Serializable
    data class File(
        val app: String = APP_ID,
        val version: Int = 1,
        val createdAt: Long = 0,
        val library: Library.Snapshot = Library.Snapshot(),
        val settings: Map<String, String> = emptyMap(),
        /** Estatísticas de leitura (sequência, tempo, conquistas). Backups antigos não têm. */
        val stats: Stats.Data? = null,
        /** Conquistas desbloqueadas (id → data). */
        val achievements: Map<String, Long>? = null,
    )

    /** Resultado da importação, para mostrar ao usuário. */
    data class Result(
        val format: String,
        val mangas: Int,
        val added: Int,
        val chaptersRead: Int,
        val categories: Int,
        /** Extensões que as obras importadas usam e não estão instaladas (dá para instalar na hora). */
        val missing: List<StoreExtension>,
        /** Fontes que nem existem no repositório (obras ficam salvas, mas não abrem). */
        val unknownSources: Int,
    )

    private const val APP_ID = "manhwa-reader"
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

    /** Configurações que vão junto no backup (as de idioma/+18 ficam de fora: refazem a instalação de fontes). */
    private val SETTING_KEYS = listOf(
        "palette", "themeMode", "readerMode", "readerRotation", "cropBorders", "gridCols", "oldestFirst",
        "readerKeepOn", "readerBrightness", "readerFilter", "readerAutoSpeed", "readerStats",
    )

    fun fileName(): String = "manhwa-reader-" + java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm", java.util.Locale.US).format(java.util.Date()) + ".json"

    suspend fun export(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val settings = SETTING_KEYS.mapNotNull { k -> prefs.all[k]?.let { k to it.toString() } }.toMap()
        val b = File(createdAt = System.currentTimeMillis(), library = com.rungo.manhwa.App.instance.library.snapshot(), settings = settings, stats = Stats.data.value, achievements = Achievements.unlocked.value)
        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.encodeToString(File.serializer(), b).toByteArray()) }
    }

    suspend fun import(context: Context, uri: Uri): Result = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        val bytes = if (raw.size > 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()) {
            GZIPInputStream(ByteArrayInputStream(raw)).use { it.readBytes() }
        } else {
            raw
        }
        val text = bytes.decodeToString().trimStart()
        var stats: Stats.Data? = null
        var achievements: Map<String, Long>? = null
        val (format, snap, settings) = if (text.startsWith("{")) {
            val f = runCatching { json.decodeFromString(File.serializer(), text) }.getOrNull()
                ?.takeIf { it.app == APP_ID } ?: error("Este arquivo não é um backup do app")
            stats = f.stats
            achievements = f.achievements
            Triple("Komi", f.library, f.settings)
        } else {
            val m = runCatching { ProtoBuf.decodeFromByteArray(MihonBackup.serializer(), bytes) }.getOrNull()
                ?.takeIf { it.backupManga.isNotEmpty() || it.backupCategories.isNotEmpty() }
                ?: error("Arquivo não reconhecido. Use um backup deste app ou do Mihon/Tachiyomi (.tachibk)")
            Triple("Mihon/Tachiyomi", fromMihon(m), emptyMap())
        }
        val lib = com.rungo.manhwa.App.instance.library
        val added = withContext(Dispatchers.Main) { lib.merge(snap) }
        if (settings.isNotEmpty()) restoreSettings(context, settings)
        stats?.let { Stats.merge(it) }
        achievements?.let { Achievements.merge(it) }

        // extensões que faltam para abrir as obras importadas
        val mgr = com.rungo.manhwa.App.instance.extensions
        val ids = (snap.favorites + snap.history).map { it.sourceId }.toSet()
        val missingIds = ids.filter { mgr.sourceById(it) == null }
        val available = mgr.available.value
        val missing = missingIds.mapNotNull { id -> available.firstOrNull { e -> e.sources.any { it.id == id } } }
            .distinctBy { it.packageName }
            .filter { it.packageName !in mgr.installed.value }
        val unknown = missingIds.count { id -> available.none { e -> e.sources.any { it.id == id } } }
        Result(
            format = format,
            mangas = snap.favorites.size,
            added = added,
            chaptersRead = snap.read.values.sumOf { it.read.size },
            categories = snap.categories.size,
            missing = missing,
            unknownSources = unknown,
        )
    }

    private fun restoreSettings(context: Context, s: Map<String, String>) {
        val st = com.rungo.manhwa.App.instance.settings
        s["palette"]?.let { st.setPalette(it) }
        s["themeMode"]?.toIntOrNull()?.let { st.setThemeMode(it) }
        s["readerMode"]?.toIntOrNull()?.let { st.setReaderMode(it) }
        s["readerRotation"]?.toIntOrNull()?.let { st.setReaderRotation(it) }
        s["cropBorders"]?.toBooleanStrictOrNull()?.let { st.setCropBorders(it) }
        s["gridCols"]?.toIntOrNull()?.let { st.setGridCols(it) }
        s["oldestFirst"]?.toBooleanStrictOrNull()?.let { st.setOldestFirst(it) }
        s["readerKeepOn"]?.toBooleanStrictOrNull()?.let { st.setReaderKeepOn(it) }
        s["readerBrightness"]?.toFloatOrNull()?.let { st.setReaderBrightness(it) }
        s["readerFilter"]?.toFloatOrNull()?.let { st.setReaderFilter(it) }
        s["readerAutoSpeed"]?.toIntOrNull()?.let { st.setReaderAutoSpeed(it) }
        s["readerStats"]?.toBooleanStrictOrNull()?.let { st.setReaderStats(it) }
    }

    /** Converte o backup do Mihon: favoritos, lidos, onde parou, histórico e categorias. */
    private fun fromMihon(b: MihonBackup): Library.Snapshot {
        // no Mihon, a obra aponta para a categoria pela "order"
        val cats = b.backupCategories.sortedBy { it.order }.mapIndexed { i, c -> Category(i + 1L, c.name) }
        val byOrder = b.backupCategories.sortedBy { it.order }.mapIndexed { i, c -> c.order to (i + 1L) }.toMap()
        val favorites = ArrayList<MangaRef>()
        val read = HashMap<String, ReadState>()
        val mangaCats = HashMap<String, Set<Long>>()
        val recent = ArrayList<Pair<MangaRef, Long>>()
        for (m in b.backupManga) {
            val ref = MangaRef(m.source, m.url, m.title.ifBlank { m.url }, m.thumbnailUrl)
            if (m.favorite) favorites += ref
            val readUrls = m.chapters.filter { it.read }.map { it.url }.toSet()
            // onde parou: capítulo lido por último no histórico
            val last = m.history.maxByOrNull { it.lastRead }
            val lastCh = last?.let { h -> m.chapters.firstOrNull { it.url == h.url } }
            if (readUrls.isNotEmpty() || lastCh != null) {
                read[ref.key] = ReadState(
                    read = readUrls,
                    lastChapterUrl = lastCh?.url,
                    lastChapterName = lastCh?.name,
                    lastPage = lastCh?.lastPageRead?.toInt()?.coerceAtLeast(0) ?: 0,
                )
            }
            if (last != null && last.lastRead > 0) recent += ref to last.lastRead
            val ids = m.categories.mapNotNull { byOrder[it] }.toSet()
            if (m.favorite && ids.isNotEmpty()) mangaCats[ref.key] = ids
        }
        return Library.Snapshot(
            favorites = favorites,
            read = read,
            history = recent.sortedByDescending { it.second }.map { it.first }.take(60),
            categories = cats,
            mangaCategories = mangaCats,
        )
    }

    // ---------- formato do Mihon (só os campos usados; o resto é ignorado) ----------

    @Serializable
    class MihonBackup(
        @ProtoNumber(1) val backupManga: List<MManga> = emptyList(),
        @ProtoNumber(2) val backupCategories: List<MCategory> = emptyList(),
    )

    @Serializable
    class MManga(
        @ProtoNumber(1) val source: Long = 0,
        @ProtoNumber(2) val url: String = "",
        @ProtoNumber(3) val title: String = "",
        @ProtoNumber(9) val thumbnailUrl: String? = null,
        @ProtoNumber(16) val chapters: List<MChapter> = emptyList(),
        @ProtoNumber(17) val categories: List<Long> = emptyList(),
        @ProtoNumber(100) val favorite: Boolean = true,
        @ProtoNumber(104) val history: List<MHistory> = emptyList(),
    )

    @Serializable
    class MChapter(
        @ProtoNumber(1) val url: String = "",
        @ProtoNumber(2) val name: String = "",
        @ProtoNumber(4) val read: Boolean = false,
        @ProtoNumber(6) val lastPageRead: Long = 0,
    )

    @Serializable
    class MCategory(
        @ProtoNumber(1) val name: String = "",
        @ProtoNumber(2) val order: Long = 0,
    )

    @Serializable
    class MHistory(
        @ProtoNumber(1) val url: String = "",
        @ProtoNumber(2) val lastRead: Long = 0,
    )
}
