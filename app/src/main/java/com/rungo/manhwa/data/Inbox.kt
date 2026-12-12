package com.rungo.manhwa.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Um aviso recebido pelo Firebase (guardado para a tela "Notificações" em Mais). */
@Serializable
data class Notice(
    val id: String,
    val title: String,
    val body: String,
    val url: String? = null,
    val time: Long,
    val read: Boolean = false,
)

/**
 * Caixa de notificações: guarda as últimas [MAX] em SharedPreferences (JSON).
 * Recebe tanto com o app aberto quanto fechado (ver PushService.handleIntent).
 */
object Inbox {
    private const val MAX = 100
    private const val KEY = "notices"

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(Notice.serializer())
    private var prefs: android.content.SharedPreferences? = null

    private val _items = MutableStateFlow<List<Notice>>(emptyList())
    /** Mais nova primeiro. */
    val items: StateFlow<List<Notice>> = _items.asStateFlow()

    private val _unread = MutableStateFlow(0)
    val unread: StateFlow<Int> = _unread.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("inbox", Context.MODE_PRIVATE)
        prefs = p
        val list = p.getString(KEY, null)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty()
        set(list, save = false)
    }

    /** Chegou um aviso. [id] repetido (a mesma mensagem entregue de novo) é ignorado. */
    fun add(context: Context, id: String, title: String, body: String, url: String?) {
        init(context)
        if (title.isBlank() && body.isBlank()) return
        if (_items.value.any { it.id == id }) return
        set((listOf(Notice(id, title, body, url?.takeIf { it.startsWith("http") }, System.currentTimeMillis())) + _items.value).take(MAX))
    }

    fun markRead(id: String) {
        if (_items.value.none { it.id == id && !it.read }) return
        set(_items.value.map { if (it.id == id) it.copy(read = true) else it })
    }

    fun markUnread(id: String) = set(_items.value.map { if (it.id == id) it.copy(read = false) else it })

    fun markAllRead() {
        if (_unread.value == 0) return
        set(_items.value.map { it.copy(read = true) })
    }

    fun delete(id: String) = set(_items.value.filterNot { it.id == id })

    fun clear() = set(emptyList())

    @Synchronized
    private fun set(list: List<Notice>, save: Boolean = true) {
        _items.update { list }
        _unread.value = list.count { !it.read }
        if (save) prefs?.edit()?.putString(KEY, json.encodeToString(serializer, list))?.apply()
    }
}
