package com.rungo.manhwa.data

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import dalvik.system.DelegateLastClassLoader
import dalvik.system.PathClassLoader
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import okhttp3.CacheControl
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

data class InstalledExtension(
    val pkgName: String,
    val name: String,
    val versionCode: Long,
    val versionName: String,
    val sources: List<CatalogueSource>,
    val error: String? = null,
    /** Extensão +18 (meta "tachiyomi.extension.nsfw" == 1 no APK). */
    val nsfw: Boolean = false,
)

class ExtensionManager(
    private val context: Context,
    private val network: NetworkHelper,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val extDir = File(context.filesDir, "exts").apply { mkdirs() }
    private val indexFile = File(context.filesDir, "keiyoushi_index.pb")

    private val _available = MutableStateFlow<List<StoreExtension>>(emptyList())
    val available: StateFlow<List<StoreExtension>> = _available.asStateFlow()

    private val _installed = MutableStateFlow<Map<String, InstalledExtension>>(emptyMap())
    val installed: StateFlow<Map<String, InstalledExtension>> = _installed.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** pacote -> progresso/estado de instalação */
    private val _busy = MutableStateFlow<Set<String>>(emptySet())
    val busy: StateFlow<Set<String>> = _busy.asStateFlow()

    /** true depois que as extensões já baixadas foram carregadas do disco (evita baixar de novo). */
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    /** Limita downloads simultâneos (instalação manual, automática e atualizações). */
    private val downloads = Semaphore(MAX_PARALLEL_DOWNLOADS)

    private var signingKey: String = KEIYOUSHI_SIGNING_KEY

    fun init() {
        scope.launch {
            runCatching { if (indexFile.exists()) parseIndex(indexFile.readBytes()) }
            loadInstalled()
            refresh()
            if (com.rungo.manhwa.App.instance.settings.autoUpdate.value) updateAll()
        }
    }

    /** Extensões instaladas com versão mais nova no índice. */
    fun outdated(): List<StoreExtension> {
        val inst = _installed.value
        return _available.value.filter { e -> inst[e.packageName]?.let { it.versionCode < e.versionCode } == true }
    }

    fun updateAll() {
        outdated().forEach { install(it) }
    }

    /**
     * Fontes mostradas na Home e usadas na busca global: só as dos idiomas escolhidos.
     * Extensões multi-idioma (ex.: MangaDex, 60+ fontes) mostram só as fontes que casam;
     * se nenhuma casa (extensão "all" ou instalada manualmente em outro idioma), mostra todas.
     */
    fun visibleSources(
        installed: Map<String, InstalledExtension> = _installed.value,
        langs: Set<String> = com.rungo.manhwa.App.instance.settings.langs.value,
        allowNsfw: Boolean = com.rungo.manhwa.App.instance.settings.allowNsfw.value,
    ): List<CatalogueSource> {
        // +18 desligado: esconde (sem desinstalar) as extensões adultas já instaladas
        val nsfwPkgs = if (allowNsfw) emptySet() else nsfwPackages()
        return installed.values.filter { allowNsfw || (!it.nsfw && it.pkgName !in nsfwPkgs) }.flatMap { ext ->
            val matching = ext.sources.filter { langMatches(it.lang, langs) }
            if (langs.isEmpty() || matching.isEmpty()) ext.sources else matching
        }
    }

    /** Pacotes marcados como +18 no índice (contentWarning == 3) ou no próprio APK. */
    fun nsfwPackages(): Set<String> =
        _available.value.filter { it.isNsfw }.map { it.packageName }.toSet() +
            _installed.value.values.filter { it.nsfw }.map { it.pkgName }

    /**
     * Ordem de preferência das fontes para os feeds (Início e Feed), menor = primeiro:
     * com +18 ligado, as fontes +18 vêm antes; depois, as focadas em manhwa.
     */
    fun feedRank(
        manhwaPkgs: Set<String>,
        allowNsfw: Boolean = com.rungo.manhwa.App.instance.settings.allowNsfw.value,
    ): (CatalogueSource) -> Int {
        val pkgOf = _installed.value.values.flatMap { e -> e.sources.map { it.id to e.pkgName } }.toMap()
        val nsfwPkgs = if (allowNsfw) nsfwPackages() else emptySet()
        return { src ->
            val pkg = pkgOf[src.id]
            (if (pkg in nsfwPkgs) 0 else 2) + (if (pkg in manhwaPkgs) 0 else 1)
        }
    }

    /** true se a extensão é +18 e o usuário desligou +18 (então fica escondida). */
    fun isHiddenNsfw(pkg: String): Boolean =
        !com.rungo.manhwa.App.instance.settings.allowNsfw.value && pkg in nsfwPackages()

    fun sourceById(id: Long): CatalogueSource? =
        _installed.value.values.asSequence().flatMap { it.sources }.firstOrNull { it.id == id }

    fun allSources(): List<CatalogueSource> =
        _installed.value.values.flatMap { it.sources }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        _loading.value = true
        _error.value = null
        try {
            val bytes = network.client
                .newCall(GET(INDEX_URL, cache = CacheControl.FORCE_NETWORK))
                .awaitSuccess()
                .use { it.body.bytes() }
            parseIndex(bytes)
            indexFile.writeBytes(bytes)
        } catch (e: Throwable) {
            Log.e(TAG, "Falha ao baixar o índice", e)
            _error.value = "Não foi possível baixar a lista de extensões: ${e.message}"
        } finally {
            _loading.value = false
        }
    }

    private fun parseIndex(raw: ByteArray) {
        val bytes = if (raw.size > 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()) {
            GZIPInputStream(raw.inputStream()).use { it.readBytes() }
        } else {
            raw
        }
        val index = ProtoBuf.decodeFromByteArray<StoreIndex>(bytes)
        if (index.signingKey.isNotBlank()) signingKey = index.signingKey.lowercase()
        _available.value = index.extensionList?.extensions.orEmpty()
            .filter { it.extensionLib in SUPPORTED_LIBS }
            .sortedBy { it.name.lowercase() }
    }

    /** Instalação manual (tela de Extensões / atualizar). */
    fun install(ext: StoreExtension) {
        if (!markBusy(ext.packageName)) return
        com.rungo.manhwa.App.instance.settings.setDismissed(ext.packageName, false)
        scope.launch { doInstall(ext, reportError = true) }
    }

    /**
     * Usado pela instalação automática: suspende até terminar e devolve o erro (ou null).
     * Não mostra o erro na tela (seriam dezenas de mensagens); quem chama contabiliza.
     */
    suspend fun installAwait(ext: StoreExtension): Throwable? {
        if (!markBusy(ext.packageName)) return null
        return doInstall(ext, reportError = false)
    }

    private fun markBusy(pkg: String): Boolean {
        var added = false
        _busy.update { if (pkg in it) it else { added = true; it + pkg } }
        return added
    }

    private suspend fun doInstall(ext: StoreExtension, reportError: Boolean): Throwable? = withContext(Dispatchers.IO) {
            try {
                val tmp = File(context.cacheDir, "${ext.packageName}.apk")
                downloads.withPermit {
                    network.client.newCall(GET(ext.resources.apkUrl, cache = CacheControl.FORCE_NETWORK))
                        .awaitSuccess()
                        .use { resp -> tmp.outputStream().use { resp.body.byteStream().copyTo(it) } }
                }

                val info = archiveInfo(tmp) ?: error("APK inválido")
                check(isExtension(info)) { "O APK não é uma extensão" }
                val sigs = signatures(info)
                check(signingKey in sigs) { "Assinatura não confere com o Keiyoushi" }

                val target = File(extDir, "${ext.packageName}.ext")
                // download automático que terminou depois de "Remover todas": descarta
                if (!reportError && com.rungo.manhwa.App.instance.settings.autoPaused.value) {
                    tmp.delete()
                    return@withContext null
                }
                mutex.withLock {
                    unload(ext.packageName)
                    if (target.exists()) {
                        target.setWritable(true)
                        target.delete()
                    }
                    tmp.copyTo(target, overwrite = true)
                    target.setReadOnly() // obrigatório no Android 14+ para carregar código
                    tmp.delete()
                    loadFile(target)?.let { loaded -> _installed.update { it + (loaded.pkgName to loaded) } }
                }
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "Falha ao instalar ${ext.packageName}", e)
                if (reportError) _error.value = "Erro ao instalar ${ext.name}: ${e.message}"
                e
            } finally {
                _busy.update { it - ext.packageName }
            }
    }

    fun uninstall(pkgName: String) {
        // lembra a remoção para a instalação automática não trazer de volta
        com.rungo.manhwa.App.instance.settings.setDismissed(pkgName, true)
        scope.launch {
            mutex.withLock {
                unload(pkgName)
                File(extDir, "$pkgName.ext").apply {
                    setWritable(true)
                    delete()
                }
            }
        }
    }

    /**
     * Remove todas as extensões. Pausa a instalação automática antes (senão ela reinstalaria
     * tudo na hora); ela volta ao trocar idiomas ou em "Reinstalar fontes dos meus idiomas".
     */
    fun uninstallAll() {
        com.rungo.manhwa.App.instance.settings.setAutoPaused(true)
        scope.launch {
            mutex.withLock {
                _installed.value.keys.forEach { pkg ->
                    unload(pkg)
                    File(extDir, "$pkg.ext").apply {
                        setWritable(true)
                        delete()
                    }
                }
            }
        }
    }

    fun clearError() {
        _error.value = null
    }

    private fun unload(pkgName: String) {
        _installed.update { it - pkgName }
    }

    /** Carrega uma a uma, publicando cada fonte assim que fica pronta (a Home já pode abrir). */
    private suspend fun loadInstalled() {
        mutex.withLock {
            extDir.listFiles { f -> f.isFile && f.extension == "ext" }
                .orEmpty()
                .forEach { file ->
                    if (file.canWrite()) file.setReadOnly()
                    loadFile(file)?.let { loaded -> _installed.update { it + (loaded.pkgName to loaded) } }
                }
        }
        _ready.value = true
    }

    @Suppress("DEPRECATION")
    private fun archiveInfo(file: File): PackageInfo? {
        val flags = PackageManager.GET_META_DATA or PackageManager.GET_CONFIGURATIONS or
            PackageManager.GET_SIGNATURES or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else 0)
        return context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)?.also {
            it.applicationInfo?.apply {
                if (sourceDir == null) sourceDir = file.absolutePath
                if (publicSourceDir == null) publicSourceDir = file.absolutePath
            }
        }
    }

    private fun isExtension(info: PackageInfo) =
        info.reqFeatures.orEmpty().any { it.name == "tachiyomi.extension" }

    @Suppress("DEPRECATION")
    private fun signatures(info: PackageInfo): List<String> {
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val s = info.signingInfo ?: return emptyList()
            if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory
        } else {
            info.signatures
        } ?: return emptyList()
        return sigs.map { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }
    }

    private fun loadFile(file: File): InstalledExtension? {
        val info = archiveInfo(file) ?: return null
        if (!isExtension(info)) return null
        val pkg = info.packageName
        val meta = info.applicationInfo?.metaData
        val name = meta?.getString("tachiyomix.name")
            ?: info.applicationInfo?.let {
                context.packageManager.getApplicationLabel(it).toString().substringAfter("Tachiyomi: ")
            } ?: pkg
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        fun failed(msg: String) = InstalledExtension(pkg, name, versionCode, info.versionName.orEmpty(), emptyList(), msg)

        if (signingKey !in signatures(info)) return failed("Assinatura não confiável")
        val classes = meta?.getString("tachiyomi.extension.class")
        if (classes.isNullOrBlank()) return failed("Extensão malformada")

        return try {
            val loader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                DelegateLastClassLoader(file.absolutePath, null, context.classLoader)
            } else {
                PathClassLoader(file.absolutePath, null, context.classLoader)
            }
            val sources = classes.split(";").map { it.trim() }.filter { it.isNotEmpty() }
                .map { if (it.startsWith(".")) pkg + it else it }
                .flatMap { cls ->
                    when (val obj = Class.forName(cls, false, loader).getDeclaredConstructor().newInstance()) {
                        is Source -> listOf(obj)
                        is SourceFactory -> obj.createSources()
                        else -> error("Classe desconhecida: ${obj.javaClass}")
                    }
                }
                .filterIsInstance<CatalogueSource>()
            InstalledExtension(
                pkg, name, versionCode, info.versionName.orEmpty(), sources,
                nsfw = meta.getInt("tachiyomi.extension.nsfw", 0) == 1,
            )
        } catch (e: Throwable) {
            Log.e(TAG, "Erro ao carregar $pkg", e)
            failed("${e.javaClass.simpleName}: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "ExtensionManager"
        const val INDEX_URL = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.pb"
        const val KEIYOUSHI_SIGNING_KEY = "9add655a78e96c4ec7a53ef89dccb557cb5d767489fac5e785d671a5a75d4da2"
        private val SUPPORTED_LIBS = setOf("1.4", "1.6")
        const val MAX_PARALLEL_DOWNLOADS = 4
    }
}
