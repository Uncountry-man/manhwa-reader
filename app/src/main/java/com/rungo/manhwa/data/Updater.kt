package com.rungo.manhwa.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.util.Log
import com.rungo.manhwa.BuildConfig
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.Headers
import java.io.File

/**
 * Atualização automática pelo GitHub Releases.
 *
 * Publique uma Release no repositório [BuildConfig.UPDATE_REPO] com a tag `vX.Y.Z` e o APK
 * assinado anexado. O app lê `releases/latest`, compara com a própria versão, baixa o APK e
 * instala pelo PackageInstaller (o Android pede confirmação ao usuário).
 */
class Updater(private val context: Context, private val network: NetworkHelper, private val json: Json) {

    @Serializable
    data class Asset(
        val name: String,
        @SerialName("browser_download_url") val url: String,
        val size: Long = 0,
    )

    @Serializable
    data class Release(
        @SerialName("tag_name") val tag: String,
        val name: String? = null,
        val body: String? = null,
        val draft: Boolean = false,
        val prerelease: Boolean = false,
        @SerialName("html_url") val htmlUrl: String? = null,
        val assets: List<Asset> = emptyList(),
    ) {
        val version get() = tag.trimStart('v', 'V')
        val apk get() = assets.firstOrNull { it.name.endsWith(".apk", true) }
    }

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: Release) : State
        /** [progress] de 0 a 1, ou -1 quando o tamanho é desconhecido. */
        data class Downloading(val release: Release, val progress: Float) : State
        data class Installing(val release: Release) : State
        data class Failed(val message: String, val release: Release? = null) : State
    }

    private val prefs = context.getSharedPreferences("updater", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    /** Release nova encontrada na checagem automática e ainda não dispensada: mostra o aviso. */
    private val _prompt = MutableStateFlow<Release?>(null)
    val prompt: StateFlow<Release?> = _prompt.asStateFlow()

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    /**
     * Atualização obrigatória: ao abrir (e ao voltar para) o app, consulta o GitHub.
     * Se já se sabe de uma versão nova (mesmo offline), a tela de atualização bloqueia o app na hora.
     */
    fun autoCheck() {
        if (BuildConfig.UPDATE_REPO.isBlank() && BuildConfig.UPDATE_URL.isBlank()) return
        cachedRelease()?.takeIf { isNewer(it.version) && it.apk != null }?.let {
            if (_state.value !is State.Downloading && _state.value !is State.Installing) _state.value = State.Available(it)
            _prompt.value = it
        }
        check(manual = false)
    }

    fun check(manual: Boolean = true) {
        if (job?.isActive == true) return
        job = scope.launch {
            if (manual || _prompt.value == null) _state.value = State.Checking
            try {
                val rel = fetchLatest()
                prefs.edit().putLong("lastCheck", System.currentTimeMillis())
                    .putString("cached", json.encodeToString(Release.serializer(), rel)).apply()
                if (isNewer(rel.version) && rel.apk != null) {
                    _state.value = State.Available(rel)
                    _prompt.value = rel
                } else {
                    _prompt.value = null
                    _state.value = State.UpToDate
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: eu.kanade.tachiyomi.network.HttpException) {
                // 404 = repositório sem release: nada a exigir, esquece o que estava guardado
                if (e.code == 404) {
                    prefs.edit().remove("cached").apply()
                    _prompt.value = null
                    _state.value = if (manual) State.UpToDate else State.Idle
                } else {
                    _state.value = _prompt.value?.let { State.Available(it) } ?: if (manual) State.Failed("Não foi possível verificar (HTTP ${e.code})") else State.Idle
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Falha ao checar atualização", e)
                _state.value = when {
                    _prompt.value != null -> State.Available(_prompt.value!!)
                    manual -> State.Failed("Não foi possível verificar: ${e.message}")
                    else -> State.Idle
                }
            }
        }
    }

    /** Permissão "instalar apps desconhecidos" para este app (Android 8+). */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun installPermissionIntent(): Intent =
        Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    fun download(release: Release) {
        if (job?.isActive == true) return
        val asset = release.apk ?: run { _state.value = State.Failed("A release não tem APK", release); return }
        job = scope.launch {
            try {
                val file = File(context.cacheDir, "update/${asset.name}").apply { parentFile?.mkdirs() }
                _state.value = State.Downloading(release, 0f)
                network.client.newCall(GET(asset.url, cache = CacheControl.FORCE_NETWORK)).awaitSuccess().use { resp ->
                    val total = resp.body.contentLength().takeIf { it > 0 } ?: asset.size
                    resp.body.byteStream().use { input ->
                        file.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            var read = 0L
                            var lastEmit = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                read += n
                                if (read - lastEmit > 128 * 1024) {
                                    lastEmit = read
                                    _state.value = State.Downloading(release, if (total > 0) read.toFloat() / total else -1f)
                                }
                            }
                        }
                    }
                }
                verify(file)
                _state.value = State.Installing(release)
                install(file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "Falha ao atualizar", e)
                _state.value = State.Failed(e.message ?: "Erro ao baixar", release)
            }
        }
    }

    /** Confere pacote, versão e assinatura antes de mandar ao instalador (mensagem clara em vez de erro genérico). */
    @Suppress("DEPRECATION")
    private fun verify(file: File) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val apk = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: error("APK baixado está corrompido")
        check(apk.packageName == context.packageName) { "O APK é de outro app (${apk.packageName})" }
        val mine = pm.getPackageInfo(context.packageName, flags)
        val apkCode = if (Build.VERSION.SDK_INT >= 28) apk.longVersionCode else apk.versionCode.toLong()
        val myCode = if (Build.VERSION.SDK_INT >= 28) mine.longVersionCode else mine.versionCode.toLong()
        check(apkCode > myCode) { "O APK não é mais novo (versionCode $apkCode ≤ $myCode)" }
        fun sigs(i: android.content.pm.PackageInfo) =
            (if (Build.VERSION.SDK_INT >= 28) i.signingInfo?.apkContentsSigners else i.signatures)
                .orEmpty().map { it.toCharsString() }.toSet()
        check(sigs(apk).isNotEmpty() && sigs(apk) == sigs(mine)) { "Assinatura do APK não confere com a do app instalado" }
    }

    private suspend fun install(file: File) = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            if (Build.VERSION.SDK_INT >= 34) setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            file.inputStream().use { input ->
                session.openWrite("app.apk", 0, file.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val intent = Intent(context, InstallReceiver::class.java).setPackage(context.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
        }
    }

    internal fun onInstallResult(status: Int, message: String?) {
        val rel = (state.value as? State.Installing)?.release
        _state.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> State.Idle
            PackageInstaller.STATUS_FAILURE_ABORTED -> rel?.let { State.Available(it) } ?: State.Idle
            else -> State.Failed("Instalação falhou: ${message ?: status}", rel)
        }
        if (status == PackageInstaller.STATUS_SUCCESS) File(context.cacheDir, "update").deleteRecursively()
    }

    private fun cachedRelease(): Release? =
        prefs.getString("cached", null)?.let { runCatching { json.decodeFromString(Release.serializer(), it) }.getOrNull() }

    private suspend fun fetchLatest(): Release {
        // UPDATE_URL vazio = GitHub; preenchido só para testes com servidor local
        val url = BuildConfig.UPDATE_URL.ifBlank { "https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest" }
        val headers = Headers.headersOf("Accept", "application/vnd.github+json", "X-GitHub-Api-Version", "2022-11-28")
        val body = network.client.newCall(GET(url, headers, CacheControl.FORCE_NETWORK)).awaitSuccess().use { it.body.string() }
        return json.decodeFromString(Release.serializer(), body)
    }

    fun isNewer(remote: String): Boolean = compareVersions(remote, currentVersion) > 0

    companion object {
        private const val TAG = "Updater"

        /** Compara "1.2.10" com "1.2.9" numericamente; sufixos como "-beta" são ignorados. */
        fun compareVersions(a: String, b: String): Int {
            fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val x = parts(a)
            val y = parts(b)
            for (i in 0 until maxOf(x.size, y.size)) {
                val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
                if (c != 0) return c
            }
            return 0
        }
    }
}

/** Recebe o resultado do PackageInstaller; se o sistema pedir confirmação, abre a tela dele. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            else intent.getParcelableExtra(Intent.EXTRA_INTENT)
            confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { context.startActivity(it) }
            return
        }
        com.rungo.manhwa.App.instance.updater.onInstallResult(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}
