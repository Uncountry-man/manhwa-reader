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

/** WebView para passar por Cloudflare/captchas. Os cookies ficam salvos e o app passa a usá-los. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebScreen(url: String, sourceId: Long?) {
    val nav = LocalNav.current
    val source = sourceId?.let { App.instance.extensions.sourceById(it) } as? HttpSource
    var title by remember { mutableStateOf(url) }
    var loading by remember { mutableStateOf(true) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            CookieManager.getInstance().flush()
            webView?.destroy()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    AnimatedIconButton(motion = IconMotion.NudgeLeft, onClick = {
                        val w = webView
                        if (w != null && w.canGoBack()) w.goBack() else nav.pop()
                    }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                },
                actions = {
                    AnimatedIconButton(motion = IconMotion.Spin, onClick = { webView?.reload() }) { Icon(Icons.Default.Refresh, "Recarregar") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (loading) androidx.compose.material3.LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            Text(
                "Resolva a verificação (se houver) e volte. Os cookies serão usados pelo app.",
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

private fun Int.dp() = androidx.compose.ui.unit.Dp(this.toFloat())
