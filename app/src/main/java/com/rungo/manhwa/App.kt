package com.rungo.manhwa

import android.app.Application
import android.content.Context
import kotlinx.coroutines.launch
import com.rungo.manhwa.data.AutoInstaller
import com.rungo.manhwa.data.ExtensionManager
import com.rungo.manhwa.data.ImageLoader
import com.rungo.manhwa.data.Library
import com.rungo.manhwa.data.Settings
import eu.kanade.tachiyomi.network.JavaScriptEngine
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingleton
import uy.kohesive.injekt.api.addSingletonFactory

class App : Application() {

    lateinit var network: NetworkHelper
        private set
    lateinit var extensions: ExtensionManager
        private set
    lateinit var library: Library
        private set
    lateinit var images: ImageLoader
        private set
    lateinit var settings: Settings
        private set
    lateinit var vip: com.rungo.manhwa.data.Vip
        private set
    lateinit var autoInstaller: AutoInstaller
        private set
    lateinit var updater: com.rungo.manhwa.data.Updater
        private set
    lateinit var downloads: com.rungo.manhwa.data.Downloads
        private set
    lateinit var connectivity: com.rungo.manhwa.data.Connectivity
        private set
    lateinit var crashes: com.rungo.manhwa.data.CrashReporter
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        crashes = com.rungo.manhwa.data.CrashReporter(this).also { it.install() }

        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }
        network = NetworkHelper(this)
        connectivity = com.rungo.manhwa.data.Connectivity(this)

        // O que as extensões pedem via Injekt (igual ao Mihon)
        Injekt.addSingleton<Application>(this)
        Injekt.addSingleton<Context>(this)
        Injekt.addSingleton<Json>(json)
        Injekt.addSingleton<ProtoBuf>(ProtoBuf)
        Injekt.addSingleton<NetworkHelper>(network)
        Injekt.addSingletonFactory<JavaScriptEngine> { JavaScriptEngine(this) }

        Thread({
            runCatching {
                val p = android.text.TextPaint().apply { textSize = 40f }
                for (s in listOf("한국어 웹툰", "日本語のマンガ", "中文漫画", "ภาษาไทย", "Tiếng Việt", "Русский", "العربية", "😀")) {
                    android.text.StaticLayout.Builder.obtain(s, 0, s.length, p, 1000).build()
                }
            }
        }, "font-warmup").apply { priority = Thread.MIN_PRIORITY }.start()
        settings = Settings(this)
        vip = com.rungo.manhwa.data.Vip(this)
        resetLapsedVipIcon()
        // Ultra liberado para todos? (interruptor no site); se acabou, devolve o ícone padrão
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            vip.syncPromo(network.client)
            resetLapsedVipIcon()
        }
        library = Library(this, json)
        com.rungo.manhwa.data.Stats.init(this, library)
        com.rungo.manhwa.data.Achievements.init(this, library)
        // lembretes locais (sequência em risco, voltar a ler, resumo da semana)
        com.rungo.manhwa.data.Reminders.init(this)
        images = ImageLoader(this, network)
        com.rungo.manhwa.data.MetaCache.init(this)
        com.rungo.manhwa.data.SeenHistory.init(this)
        // faxina do cache em segundo plano (LRU), sem atrasar a abertura
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            kotlinx.coroutines.delay(5_000)
            runCatching { images.trimCoverCache(); images.trimPageCache(); com.rungo.manhwa.data.MetaCache.flushAndTrim() }
        }
        extensions = ExtensionManager(this, network)
        extensions.init()
        // instala sozinho as extensões dos idiomas escolhidos (ver AutoInstaller)
        autoInstaller = AutoInstaller(extensions, settings).also { it.start() }
        updater = com.rungo.manhwa.data.Updater(this, network, json)
        downloads = com.rungo.manhwa.data.Downloads(this, json).also { it.init() }
        // avisos para todos (Firebase): canal + inscrição no tópico "todos"
        com.rungo.manhwa.data.Push.init(this)
        // widgets da tela inicial acompanham a biblioteca
        com.rungo.manhwa.widget.Widgets.observe(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        images.trimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) com.rungo.manhwa.data.MetaCache.clearMemory()
        // app foi para o fundo: grava as contagens e arruma o disco
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                runCatching { com.rungo.manhwa.data.MetaCache.flushAndTrim(); images.trimCoverCache() }
                com.rungo.manhwa.data.SeenHistory.flush()
                runCatching { library.flush() }
                runCatching { com.rungo.manhwa.data.Stats.flush() }
            }
        }
    }

    /** Tamanho total do cache (capas, páginas, dados e rede), em bytes. */
    fun cacheBytes(): Long = images.coverBytes() + images.pageBytes() + com.rungo.manhwa.data.MetaCache.sizeBytes() +
        (runCatching { network.client.cache?.size() }.getOrNull() ?: 0L)

    fun clearCache() {
        images.clearAll()
        com.rungo.manhwa.data.MetaCache.clear()
        com.rungo.manhwa.ui.ChapterCache.map.clear()
        com.rungo.manhwa.data.SeenHistory.clear()
        runCatching { network.client.cache?.evictAll() }
    }

    /** Plano venceu (ou acabou a liberação geral): volta o ícone padrão do app. */
    private fun resetLapsedVipIcon() {
        if (vip.has(com.rungo.manhwa.data.VipLimits.APP_ICONS)) return
        if (settings.appIcon.value == com.rungo.manhwa.data.AppIconChoice.DEFAULT.id) return
        settings.setAppIconPref(com.rungo.manhwa.data.AppIconChoice.DEFAULT.id)
        runCatching { com.rungo.manhwa.data.AppIconChoice.apply(this, com.rungo.manhwa.data.AppIconChoice.DEFAULT) }
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
