package com.rungo.manhwa.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.rungo.manhwa.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Quando o app fecha por erro, grava o relatório em disco; na próxima abertura mostra um aviso
 * para o usuário enviar (vira uma issue no GitHub do app, já preenchida) ou compartilhar.
 */
class CrashReporter(private val context: Context) {

    data class Report(val file: File, val title: String, val text: String)

    private val dir = File(context.filesDir, "crashes").apply { mkdirs() }

    private val _pending = MutableStateFlow<Report?>(null)
    /** Falha da última sessão ainda não vista pelo usuário. */
    val pending: StateFlow<Report?> = _pending.asStateFlow()

    fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { write(thread, e) }
            previous?.uncaughtException(thread, e)
        }
        _pending.value = dir.listFiles { f -> f.name.endsWith(".new") }?.maxByOrNull { it.lastModified() }?.let(::read)
        // guarda só os 10 mais recentes
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(10)?.forEach { it.delete() }
    }

    private fun write(thread: Thread, e: Throwable) {
        val sw = StringWriter()
        e.printStackTrace(PrintWriter(sw))
        val now = Date()
        val text = buildString {
            appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Aparelho: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Data: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(now)}")
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(sw.toString())
        }
        File(dir, "crash-${now.time}.new").writeText(text)
    }

    private fun read(f: File): Report? = runCatching {
        val text = f.readText()
        val first = text.lineSequence().dropWhile { it.isNotBlank() }.firstOrNull { it.isNotBlank() }.orEmpty()
        Report(f, first.take(120), text)
    }.getOrNull()

    /** O usuário já viu o aviso: não mostra de novo. */
    fun dismiss() {
        _pending.value?.file?.let { f -> f.renameTo(File(f.path.removeSuffix(".new") + ".txt")) }
        _pending.value = null
    }

    /** Abre uma issue no GitHub do app já com o relatório (o usuário só confirma o envio). */
    fun issueIntent(r: Report): Intent {
        val body = "**O que você estava fazendo quando o app fechou?**\n\n\n\n**Relatório**\n```\n" +
            r.text.take(6000) + "\n```"
        val url = Uri.parse("https://github.com/${BuildConfig.UPDATE_REPO}/issues/new").buildUpon()
            .appendQueryParameter("title", "Falha: ${r.title}")
            .appendQueryParameter("body", body)
            .appendQueryParameter("labels", "crash")
            .build()
        return Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun shareIntent(r: Report): Intent =
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "Relatório de falha · Manhwa Reader ${BuildConfig.VERSION_NAME}")
                .putExtra(Intent.EXTRA_TEXT, r.text),
            "Enviar relatório",
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
