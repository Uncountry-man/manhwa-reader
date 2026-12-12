package com.rungo.manhwa.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import com.rungo.manhwa.App
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.system.setDefaultSettings
import eu.kanade.tachiyomi.util.system.setUserAgent

/**
 * Avisa a tela de baixo que o usuário voltou do WebView de uma fonte (provavelmente passou pelo
 * Cloudflare), para ela tentar carregar de novo sozinha.
 */
object WebReturn {
    private var sourceId: Long? = null

    fun mark(id: Long?) { sourceId = id }

    /** true uma vez só, se a última volta do WebView foi desta fonte. */
    fun consume(id: Long?): Boolean {
        if (id == null || sourceId != id) return false
        sourceId = null
        return true
    }
}

/** WebView para passar por Cloudflare/captchas. Os cookies ficam salvos e o app passa a usá-los. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebScreen(url: String, sourceId: Long?) {
    val nav = LocalNav.current
    val source = sourceId?.let { App.instance.extensions.sourceById(it) } as? HttpSource
    var title by remember { mutableStateOf(url) }
    var loading by remember { mutableStateOf(true) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    // a página mostrou o desafio do Cloudflare e depois saiu dele: volta sozinho para o app
    var sawChallenge by remember { mutableStateOf(false) }
    var passed by remember { mutableStateOf(false) }
    LaunchedEffect(passed) {
        if (passed) {
            CookieManager.getInstance().flush()
            delay(900)
            if (nav.current is Screen.Web) nav.pop()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            CookieManager.getInstance().flush()
            webView?.destroy()
            WebReturn.mark(sourceId)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = {
                        val w = webView
                        if (w != null && w.canGoBack()) w.goBack() else nav.pop()
                    }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                },
                actions = {
                    IconButton(onClick = { webView?.reload() }) { Icon(Icons.Default.Refresh, "Recarregar") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().pane()) {
            if (loading) androidx.compose.material3.LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            Text(
                if (passed) "Verificação concluída! Voltando para o app…"
                else "Resolva a verificação (se houver). Quando passar, o app volta e recarrega sozinho.",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 12.dp(), vertical = 4.dp()),
            )
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        setDefaultSettings()
                        val ua = source?.headers?.get("User-Agent") ?: App.instance.network.defaultUserAgentProvider()
                        setUserAgent(ua)
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                loading = true
                            }

                            override fun onPageFinished(view: WebView, url: String?) {
                                loading = false
                                title = view.title ?: url.orEmpty()
                                if (isChallengeTitle(view.title)) sawChallenge = true
                                else if (sawChallenge && !passed) passed = true
                            }
                        }
                        val headers = source?.headers?.toMultimap()
                            ?.mapValues { it.value.firstOrNull().orEmpty() }
                            ?.filterKeys { !it.equals("User-Agent", true) }
                            .orEmpty()
                        loadUrl(url, headers)
                        webView = this
                    }
                },
            )
        }
    }
}

/** Títulos da página de verificação do Cloudflare (em vários idiomas). */
private fun isChallengeTitle(t: String?): Boolean {
    val s = t?.lowercase() ?: return false
    return listOf("just a moment", "um momento", "un momento", "attention required", "checking your browser", "verifying", "verificando", "please wait")
        .any { it in s }
}

private fun Int.dp() = androidx.compose.ui.unit.Dp(this.toFloat())
