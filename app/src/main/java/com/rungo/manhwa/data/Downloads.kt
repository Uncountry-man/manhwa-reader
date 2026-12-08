package com.rungo.manhwa.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * Capítulos baixados para ler sem internet.
 *
 * Fica em `files/downloads` (não é cache: "Limpar cache" não apaga):
 * `<md5(obra)>/manga.json` (dados da obra para abrir offline) e
 * `<md5(obra)>/<md5(capítulo)>/` com as páginas `0000`, `0001`... e `chapter.json` (só existe quando terminou).
 * A fila é gravada em disco e continua sozinha se o app for fechado no meio.
 */
class Downloads(private val context: Context, private val json: Json) {

    @Serializable
    data class ChapterInfo(
        val url: String,
        val name: String,
        val number: Float = -1f,
        val date: Long = 0,
        val scanlator: String? = null,
        /** Posição na lista da fonte (0 = mais novo), para ordenar offline. */
        val order: Int = 0,
        val pages: Int = 0,
    )

    @Serializable
    data class MangaInfo(val manga: MangaRef, val entry: MetaCache.Entry? = null)

    @Serializable
    data class Task(val manga: MangaRef, val chapter: ChapterInfo)

    sealed interface Status {
        data object Queued : Status
        data class Running(val done: Int, val total: Int) : Status
        data class Failed(val message: String) : Status
    }

    private val root = File(context.filesDir, "downloads").apply { mkdirs() }
    private val queueFile = File(root, "_queue.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val taskSerializer = ListSerializer(Task.serializer())

    /** Obra (key) → capítulos baixados (url → info). */
    private val _downloaded = MutableStateFlow<Map<String, Map<String, ChapterInfo>>>(emptyMap())
    val downloaded: StateFlow<Map<String, Map<String, ChapterInfo>>> = _downloaded.asStateFlow()

    private val _queue = MutableStateFlow<List<Task>>(emptyList())
    val queue: StateFlow<List<Task>> = _queue.asStateFlow()

    /** Estado de cada item da fila, por "obra|capítulo". */
    private val _status = MutableStateFlow<Map<String, Status>>(emptyMap())
    val status: StateFlow<Map<String, Status>> = _status.asStateFlow()

    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = _paused.asStateFlow()

    private val mangaInfo = HashMap<String, MangaInfo>()
    private var worker: Job? = null
    private var current: Job? = null

    fun init() {
        scope.launch {
            val q = withContext(Dispatchers.IO) {
                scan()
                runCatching { if (queueFile.exists()) json.decodeFromString(taskSerializer, queueFile.readText()) else null }.getOrNull()
            }
            if (q != null) _queue.value = q
            _queue.value.forEach { setStatus(it, Status.Queued) }
            if (_queue.value.isNotEmpty()) startWorker()
        }
    }

    private fun scan() {
        val map = HashMap<String, Map<String, ChapterInfo>>()
        root.listFiles()?.filter { it.isDirectory }?.forEach { mdir ->
            val info = runCatching { json.decodeFromString(MangaInfo.serializer(), File(mdir, "manga.json").readText()) }.getOrNull()
                ?: return@forEach
            val chapters = mdir.listFiles()?.filter { it.isDirectory }?.mapNotNull { cdir ->
                val f = File(cdir, "chapter.json")
                if (!f.exists()) {
                    cdir.deleteRecursively() // sobra de download interrompido sem estar na fila: refaz quando pedirem
                    null
                } else {
                    runCatching { json.decodeFromString(ChapterInfo.serializer(), f.readText()) }.getOrNull()
                }
            }.orEmpty()
            synchronized(mangaInfo) { mangaInfo[info.manga.key] = info }
            if (chapters.isNotEmpty()) map[info.manga.key] = chapters.associateBy { it.url }
        }
        _downloaded.value = map
    }

    // ---------- consulta ----------

    fun isDownloaded(mangaKey: String, chapterUrl: String) = _downloaded.value[mangaKey]?.containsKey(chapterUrl) == true

    /** Páginas locais de um capítulo baixado (imageUrl = file://...), ou null. */
    fun localPages(manga: MangaRef, chapterUrl: String): List<Page>? {
        val info = _downloaded.value[manga.key]?.get(chapterUrl) ?: return null
        val dir = chapterDir(manga.key, chapterUrl)
        val files = (0 until info.pages).map { File(dir, pageName(it)) }
        if (files.any { !it.exists() }) return null
        return files.mapIndexed { i, f -> Page(i, "", "file://" + f.absolutePath) }
    }

    /** Dados da obra guardados junto com os downloads (para abrir sem internet). */
    fun entry(mangaKey: String): MetaCache.Entry? = synchronized(mangaInfo) { mangaInfo[mangaKey]?.entry }

    /** Capítulos baixados, como a fonte devolveria (mais novo primeiro). */
    fun chaptersOf(mangaKey: String): List<SChapter> =
        _downloaded.value[mangaKey]?.values?.sortedBy { it.order }?.map { c ->
            SChapter.create().apply {
                url = c.url
                name = c.name
                chapter_number = c.number
                date_upload = c.date
                scanlator = c.scanlator
            }
        }.orEmpty()

    fun mangas(): List<MangaRef> = synchronized(mangaInfo) {
        _downloaded.value.keys.mapNotNull { mangaInfo[it]?.manga }
    }

    fun sizeOf(mangaKey: String): Long = File(root, md5(mangaKey)).walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    fun totalBytes(): Long = root.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    // ---------- fila ----------

    /** Põe capítulos na fila ([all] = lista completa da fonte, para guardar a ordem). */
    fun enqueue(manga: MangaRef, chapters: List<SChapter>, all: List<SChapter>) {
        val have = _downloaded.value[manga.key].orEmpty()
        val queued = _queue.value.map { it.manga.key + "|" + it.chapter.url }.toSet()
        val tasks = chapters.filter { it.url !in have && (manga.key + "|" + it.url) !in queued }.map { ch ->
            Task(manga, ChapterInfo(ch.url, ch.name, ch.chapter_number, ch.date_upload, ch.scanlator, all.indexOfFirst { it.url == ch.url }.coerceAtLeast(0)))
        }
            // baixa na ordem de leitura (mais antigo primeiro)
            .sortedByDescending { it.chapter.order }
        if (tasks.isEmpty()) return
        saveMangaInfo(manga)
        _queue.update { it + tasks }
        tasks.forEach { setStatus(it, Status.Queued) }
        persistQueue()
        _paused.value = false
        startWorker()
    }

    fun cancel(mangaKey: String, chapterUrl: String) {
        val head = _queue.value.firstOrNull()
        _queue.update { q -> q.filterNot { it.manga.key == mangaKey && it.chapter.url == chapterUrl } }
        _status.update { it - "$mangaKey|$chapterUrl" }
        persistQueue()
        if (head != null && head.manga.key == mangaKey && head.chapter.url == chapterUrl) current?.cancel()
        if (!isDownloaded(mangaKey, chapterUrl)) chapterDir(mangaKey, chapterUrl).deleteRecursively()
    }

    fun cancelAll() {
        val q = _queue.value
        _queue.value = emptyList()
        _status.value = emptyMap()
        persistQueue()
        current?.cancel()
        q.forEach { t -> if (!isDownloaded(t.manga.key, t.chapter.url)) chapterDir(t.manga.key, t.chapter.url).deleteRecursively() }
    }

    fun setPaused(p: Boolean) {
        _paused.value = p
        if (p) current?.cancel() else startWorker()
    }

    /** Tenta de novo os que falharam. */
    fun retryFailed() {
        _status.update { m -> m.mapValues { (_, s) -> if (s is Status.Failed) Status.Queued else s } }
        _paused.value = false
        startWorker()
    }

    fun delete(mangaKey: String, chapterUrls: Collection<String>) {
        chapterUrls.forEach { chapterDir(mangaKey, it).deleteRecursively() }
        _downloaded.update { map ->
            val left = map[mangaKey].orEmpty() - chapterUrls.toSet()
            if (left.isEmpty()) map - mangaKey else map + (mangaKey to left)
        }
        if (_downloaded.value[mangaKey] == null && _queue.value.none { it.manga.key == mangaKey }) deleteManga(mangaKey)
    }

    fun deleteManga(mangaKey: String) {
        _queue.value.filter { it.manga.key == mangaKey }.forEach { cancel(it.manga.key, it.chapter.url) }
        File(root, md5(mangaKey)).deleteRecursively()
        synchronized(mangaInfo) { mangaInfo.remove(mangaKey) }
        _downloaded.update { it - mangaKey }
    }

    // ---------- trabalho ----------

    private fun startWorker() {
        if (worker?.isActive == true) return
        if (_queue.value.isEmpty()) return
        DownloadService.start(context)
        worker = scope.launch {
            // as extensões carregam de forma assíncrona ao abrir o app
            val mgr = com.rungo.manhwa.App.instance.extensions
            mgr.ready.first { it }
            while (true) {
                if (_paused.value) break
                val task = _queue.value.firstOrNull { _status.value[key(it)] !is Status.Failed } ?: break
                val job = launch { runTask(task) }
                current = job
                job.join()
                current = null
            }
        }
    }

    private suspend fun runTask(t: Task) {
        val k = key(t)
        val source = com.rungo.manhwa.App.instance.extensions.sourceById(t.manga.sourceId)
        if (source == null) {
            setStatus(t, Status.Failed("Extensão não instalada"))
            return
        }
        val dir = chapterDir(t.manga.key, t.chapter.url).apply { mkdirs() }
        try {
            val sch = SChapter.create().apply { url = t.chapter.url; name = t.chapter.name }
            val pages = retry { source.getPageList(sch) }
            if (pages.isEmpty()) error("Capítulo sem páginas")
            setStatus(t, Status.Running(0, pages.size))
            val done = java.util.concurrent.atomic.AtomicInteger(0)
            val limit = Semaphore(3)
            coroutineScopeAll(pages.mapIndexed { i, p ->
                suspend {
                    limit.withPermit {
                        val target = File(dir, pageName(i))
                        if (!(target.exists() && target.length() > 0)) {
                            retry { com.rungo.manhwa.App.instance.images.fetchPageTo(source, p, "${source.id}|${t.chapter.url}", target) }
                        }
                        setStatus(t, Status.Running(done.incrementAndGet(), pages.size))
                    }
                }
            })
            val info = t.chapter.copy(pages = pages.size)
            File(dir, "chapter.json").writeText(json.encodeToString(ChapterInfo.serializer(), info))
            _downloaded.update { map -> map + (t.manga.key to (map[t.manga.key].orEmpty() + (info.url to info))) }
            _queue.update { q -> q.filterNot { key(it) == k } }
            _status.update { it - k }
            persistQueue()
        } catch (e: CancellationException) {
            if (_queue.value.any { key(it) == k }) setStatus(t, Status.Queued)
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "download falhou: ${t.manga.title} ${t.chapter.name}", e)
            setStatus(t, Status.Failed(e.message ?: e.javaClass.simpleName))
        }
    }

    private suspend fun coroutineScopeAll(blocks: List<suspend () -> Unit>) = kotlinx.coroutines.coroutineScope {
        blocks.map { b -> async { b() } }.awaitAll()
    }

    private suspend fun <T> retry(block: suspend () -> T): T {
        var last: Throwable? = null
        repeat(3) { attempt ->
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                last = e
                delay(800L * (attempt + 1))
            }
        }
        throw last!!
    }

    private fun saveMangaInfo(manga: MangaRef) {
        val info = MangaInfo(manga, MetaCache.get(manga.key))
        synchronized(mangaInfo) { mangaInfo[manga.key] = info }
        scope.launch {
            val dir = File(root, md5(manga.key)).apply { mkdirs() }
            runCatching { File(dir, "manga.json").writeText(json.encodeToString(MangaInfo.serializer(), info)) }
        }
    }

    private fun persistQueue() {
        val q = _queue.value
        scope.launch { runCatching { queueFile.writeText(json.encodeToString(taskSerializer, q)) } }
    }

    private fun setStatus(t: Task, s: Status) = _status.update { it + (key(t) to s) }

    private fun key(t: Task) = t.manga.key + "|" + t.chapter.url

    private fun chapterDir(mangaKey: String, chapterUrl: String) = File(File(root, md5(mangaKey)), md5(chapterUrl))

    private fun pageName(i: Int) = "%04d".format(i)

    private fun md5(s: String): String =
        MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        private const val TAG = "Downloads"
    }
}

/** Mantém o app vivo enquanto baixa (notificação com o progresso); para sozinho quando a fila acaba. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PAUSE) {
            com.rungo.manhwa.App.instance.downloads.setPaused(true)
        }
        startForegroundCompat(build("Preparando downloads…", null))
        if (job == null) job = scope.launch { observe() }
        return START_NOT_STICKY
    }

    private suspend fun observe() {
        val d = com.rungo.manhwa.App.instance.downloads
        kotlinx.coroutines.flow.combine(d.queue, d.status, d.paused) { q, st, p -> Triple(q, st, p) }.collect { (q, st, p) ->
            val active = q.filter { st[it.manga.key + "|" + it.chapter.url] !is Downloads.Status.Failed }
            if (active.isEmpty() || p) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return@collect
            }
            val head = active.first()
            val s = st[head.manga.key + "|" + head.chapter.url] as? Downloads.Status.Running
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIF_ID, build("${head.manga.title} · ${head.chapter.name}", s, active.size))
        }
    }

    private fun build(text: String, s: Downloads.Status.Running?, left: Int = 0): Notification {
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        val pause = PendingIntent.getService(
            this, 1, Intent(this, DownloadService::class.java).setAction(ACTION_PAUSE), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(if (left > 1) "Baixando · faltam $left capítulos" else "Baixando capítulo")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, "Pausar", pause)
            .setProgress(s?.total ?: 0, s?.done ?: 0, s == null)
            .build()
    }

    private fun startForegroundCompat(n: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    override fun onDestroy() {
        scope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+: limite de tempo do dataSync; pausa (o usuário retoma tocando em Baixar)
        com.rungo.manhwa.App.instance.downloads.setPaused(true)
        stopSelf()
    }

    companion object {
        private const val CHANNEL = "downloads"
        private const val NOTIF_ID = 4201
        private const val ACTION_PAUSE = "pause"

        fun start(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
            }
            runCatching { ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java)) }
                .onFailure { Log.w("Downloads", "serviço não iniciou (app em segundo plano?)", it) }
        }
    }
}
