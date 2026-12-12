package com.rungo.manhwa.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.rungo.manhwa.App
import com.rungo.manhwa.R
import com.rungo.manhwa.data.MangaRef
import com.rungo.manhwa.ui.AppActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Widgets da tela inicial (RemoteViews, sem dependência extra):
 * - [ContinueWidget] "Continuar lendo": a última obra lida, com capa e capítulo; toque abre o leitor.
 * - [LibraryWidget] "Biblioteca": capas dos favoritos; toque abre o Detalhe.
 * Os dados vêm da [com.rungo.manhwa.data.Library]; as capas, do cache em disco do ImageLoader.
 */
object Widgets {

    const val ACTION_OPEN = "com.rungo.manhwa.WIDGET_OPEN"
    private const val EXTRA_SOURCE = "w_source"
    private const val EXTRA_URL = "w_url"
    private const val EXTRA_TITLE = "w_title"
    private const val EXTRA_THUMB = "w_thumb"
    private const val EXTRA_CHAPTER = "w_chapter"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Redesenha os widgets quando a biblioteca muda (chamado uma vez no App.onCreate). */
    @OptIn(FlowPreview::class)
    fun observe(app: App) {
        val lib = app.library
        scope.launch {
            combine(lib.history, lib.favorites, lib.read, com.rungo.manhwa.data.Stats.streak) { h, f, r, st ->
                listOf(h.firstOrNull(), f.take(LIBRARY_SLOTS), h.firstOrNull()?.let { r[it.key] }, st.current, st.readToday)
            }
                .drop(1)
                .debounce(800)
                .collect { updateAll(app) }
        }
    }

    fun updateAll(context: Context) {
        scope.launch { withTimeoutOrNull(25_000) { refresh(context) } }
    }

    /** Atualiza todos os widgets dos dois tipos (usado pelo onUpdate e pelo [observe]). */
    suspend fun refresh(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val cont = mgr.getAppWidgetIds(ComponentName(context, ContinueWidget::class.java))
        val lib = mgr.getAppWidgetIds(ComponentName(context, LibraryWidget::class.java))
        if (cont.isNotEmpty()) mgr.updateAppWidget(cont, continueViews(context))
        if (lib.isNotEmpty()) mgr.updateAppWidget(lib, libraryViews(context))
    }

    /**
     * Layout responsivo (Android 12+): o launcher escolhe a maior variante que cabe no tamanho
     * atual do widget. Antes do 12, fica a variante "padrão".
     */
    private fun responsive(variants: Map<SizeF, RemoteViews>, fallback: RemoteViews): RemoteViews =
        if (Build.VERSION.SDK_INT >= 31) RemoteViews(variants) else fallback

    // ---------- Continuar lendo ----------

    private class ContinueData(
        val manga: MangaRef,
        val chapter: String,
        val cover: Bitmap?,
        val open: PendingIntent,
        val others: List<Triple<MangaRef, Bitmap?, PendingIntent>>,
    )

    private suspend fun continueViews(context: Context): RemoteViews {
        val library = App.instance.library
        val manga = library.history.value.firstOrNull()
        val data = manga?.let {
            val state = library.readState(it)
            val others = library.history.value.drop(1).take(2)
            val covers = coroutineCovers(context, others, 120, 168)
            ContinueData(
                manga = it,
                chapter = state.lastChapterName ?: context.getString(R.string.widget_start_reading),
                cover = coverBitmap(context, it, 300, 420),
                open = openManga(context, it, state.lastChapterUrl, 0),
                others = others.mapIndexed { i, m -> Triple(m, covers[i], openManga(context, m, library.readState(m).lastChapterUrl, 10 + i)) },
            )
        }
        val wide = buildContinue(context, R.layout.widget_continue, data, thumbs = false)
        return responsive(
            mapOf(
                SizeF(100f, 60f) to buildContinue(context, R.layout.widget_continue_compact, data, thumbs = false),
                SizeF(250f, 100f) to wide,
                SizeF(330f, 130f) to buildContinue(context, R.layout.widget_continue, data, thumbs = true),
                SizeF(150f, 250f) to buildContinue(context, R.layout.widget_continue_tall, data, thumbs = false),
            ),
            wide,
        )
    }

    private fun buildContinue(context: Context, layout: Int, d: ContinueData?, thumbs: Boolean): RemoteViews {
        val rv = RemoteViews(context.packageName, layout)
        if (d == null) {
            rv.setViewVisibility(R.id.w_content, View.GONE)
            rv.setViewVisibility(R.id.w_empty, View.VISIBLE)
            rv.setOnClickPendingIntent(R.id.w_root, launchApp(context))
            return rv
        }
        rv.setViewVisibility(R.id.w_content, View.VISIBLE)
        rv.setViewVisibility(R.id.w_empty, View.GONE)
        rv.setTextViewText(R.id.w_title, d.manga.title)
        rv.setTextViewText(R.id.w_chapter, d.chapter)
        // sequência de dias: laranja se já leu hoje; neutra se ainda falta ler para não perder
        val st = com.rungo.manhwa.data.StreakCalc.compute(
            com.rungo.manhwa.data.Stats.readDays(com.rungo.manhwa.data.Stats.data.value), java.time.LocalDate.now(),
        )
        if (st.current > 0) {
            rv.setViewVisibility(R.id.w_streak, View.VISIBLE)
            rv.setTextViewText(R.id.w_streak, "🔥 ${st.current}")
            rv.setInt(R.id.w_streak, "setBackgroundResource", if (st.readToday) R.drawable.widget_button_bg else R.drawable.widget_count_bg)
            rv.setTextColor(R.id.w_streak, context.getColor(if (st.readToday) R.color.widget_on_accent else R.color.widget_on_bg_variant))
            rv.setContentDescription(R.id.w_streak, "${st.current} dias seguidos lendo" + if (st.readToday) "" else ", leia hoje para continuar")
        } else {
            rv.setViewVisibility(R.id.w_streak, View.GONE)
        }
        if (d.cover != null) rv.setImageViewBitmap(R.id.w_cover, d.cover)
        else rv.setImageViewResource(R.id.w_cover, R.drawable.widget_cover_placeholder)
        rv.setOnClickPendingIntent(R.id.w_root, d.open)
        if (layout != R.layout.widget_continue_compact) rv.setOnClickPendingIntent(R.id.w_button, d.open)
        if (layout == R.layout.widget_continue) {
            // as próximas duas do histórico, pequenas, ao lado do botão (só na variante larga)
            intArrayOf(R.id.w_next1, R.id.w_next2).forEachIndexed { i, id ->
                val o = d.others.getOrNull(i)
                if (!thumbs || o == null) rv.setViewVisibility(id, View.GONE) else {
                    rv.setViewVisibility(id, View.VISIBLE)
                    o.second?.let { rv.setImageViewBitmap(id, it) } ?: rv.setImageViewResource(id, R.drawable.widget_cover_placeholder)
                    rv.setContentDescription(id, o.first.title)
                    rv.setOnClickPendingIntent(id, o.third)
                }
            }
        }
        return rv
    }

    // ---------- Biblioteca ----------

    private const val LIBRARY_SLOTS = 8
    /** Grade fixa de 2 linhas x 4 colunas no XML; cada variante usa [cols] colunas e [rows] linhas. */
    private val SLOT_IDS = intArrayOf(
        R.id.w_slot0, R.id.w_slot1, R.id.w_slot2, R.id.w_slot3,
        R.id.w_slot4, R.id.w_slot5, R.id.w_slot6, R.id.w_slot7,
    )

    private suspend fun libraryViews(context: Context): RemoteViews {
        val favs = App.instance.library.favorites.value
        val shown = favs.take(LIBRARY_SLOTS)
        val covers = coroutineCovers(context, shown, 200, 280)
        val opens = shown.mapIndexed { i, m -> openManga(context, m, null, 100 + i) }
        fun v(cols: Int, rows: Int) = buildLibrary(context, favs.size, shown, covers, opens, cols, rows)
        val def = v(4, 2)
        return responsive(
            mapOf(
                SizeF(150f, 100f) to v(3, 1),
                SizeF(250f, 100f) to v(4, 1),
                SizeF(150f, 220f) to v(3, 2),
                SizeF(250f, 220f) to def,
            ),
            def,
        )
    }

    private fun buildLibrary(
        context: Context, total: Int, shown: List<MangaRef>, covers: List<Bitmap?>,
        opens: List<PendingIntent>, cols: Int, rows: Int,
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_library)
        rv.setOnClickPendingIntent(R.id.w_header, launchApp(context))
        rv.setTextViewText(R.id.w_count, if (total == 0) "" else total.toString())
        if (shown.isEmpty()) {
            rv.setViewVisibility(R.id.w_grid, View.GONE)
            rv.setViewVisibility(R.id.w_empty, View.VISIBLE)
            rv.setOnClickPendingIntent(R.id.w_root, launchApp(context))
            return rv
        }
        rv.setViewVisibility(R.id.w_grid, View.VISIBLE)
        rv.setViewVisibility(R.id.w_empty, View.GONE)
        // segunda linha só se a variante tem 2 linhas e há obras para ela
        rv.setViewVisibility(R.id.w_row2, if (rows > 1 && shown.size > cols) View.VISIBLE else View.GONE)
        for (r in 0 until 2) for (c in 0 until 4) {
            val id = SLOT_IDS[r * 4 + c]
            val i = r * cols + c
            val m = shown.getOrNull(i)
            when {
                c >= cols -> rv.setViewVisibility(id, View.GONE)
                m == null -> rv.setViewVisibility(id, View.INVISIBLE) // mantém a grade alinhada
                else -> {
                    rv.setViewVisibility(id, View.VISIBLE)
                    covers[i]?.let { rv.setImageViewBitmap(id, it) } ?: rv.setImageViewResource(id, R.drawable.widget_cover_placeholder)
                    rv.setContentDescription(id, m.title)
                    rv.setOnClickPendingIntent(id, opens[i])
                }
            }
        }
        return rv
    }

    // ---------- intents ----------

    private fun launchApp(context: Context): PendingIntent {
        val i = Intent(context, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(context, 1, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** [chapterUrl] != null → abre o leitor nesse capítulo (com o Detalhe por baixo); senão, só o Detalhe. */
    private fun openManga(context: Context, manga: MangaRef, chapterUrl: String?, code: Int): PendingIntent {
        val i = Intent(context, AppActivity::class.java).apply {
            action = ACTION_OPEN
            // data única: impede o sistema de reaproveitar o PendingIntent de outra obra
            data = Uri.parse("komi://widget/$code/${manga.key.hashCode()}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_SOURCE, manga.sourceId)
            putExtra(EXTRA_URL, manga.url)
            putExtra(EXTRA_TITLE, manga.title)
            putExtra(EXTRA_THUMB, manga.thumbnailUrl)
            putExtra(EXTRA_CHAPTER, chapterUrl)
        }
        return PendingIntent.getActivity(context, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Pedido vindo de um toque no widget, esperando a navegação do app ficar pronta. */
    data class Link(val manga: MangaRef, val chapterUrl: String?)

    val pending = MutableStateFlow<Link?>(null)

    /** Chamado pela Activity (onCreate/onNewIntent). Devolve true se a intent era de um widget. */
    fun handle(intent: Intent?): Boolean {
        if (intent?.action != ACTION_OPEN) return false
        val url = intent.getStringExtra(EXTRA_URL) ?: return false
        val manga = MangaRef(
            sourceId = intent.getLongExtra(EXTRA_SOURCE, 0L),
            url = url,
            title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
            thumbnailUrl = intent.getStringExtra(EXTRA_THUMB),
        )
        pending.value = Link(manga, intent.getStringExtra(EXTRA_CHAPTER))
        return true
    }

    // ---------- capas ----------

    private suspend fun coroutineCovers(context: Context, list: List<MangaRef>, w: Int, h: Int): List<Bitmap?> =
        kotlinx.coroutines.coroutineScope {
            list.map { async { coverBitmap(context, it, w, h) } }.awaitAll()
        }

    /** Capa recortada (centerCrop) em [w]x[h] com cantos arredondados; null se não deu para obter. */
    private suspend fun coverBitmap(context: Context, manga: MangaRef, w: Int, h: Int): Bitmap? {
        val url = manga.thumbnailUrl?.takeIf { it.isNotBlank() } ?: return null
        val app = App.instance
        val file = withTimeoutOrNull(8_000) {
            app.images.coverFile(url, app.extensions.sourceById(manga.sourceId))
        } ?: return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= w && bounds.outHeight / (sample * 2) >= h) sample *= 2
            val src = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return null
            rounded(src, w, h).also { src.recycle() }
        }.getOrNull()
    }

    private fun rounded(src: Bitmap, w: Int, h: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val scale = maxOf(w.toFloat() / src.width, h.toFloat() / src.height)
        val m = Matrix().apply {
            setScale(scale, scale)
            postTranslate((w - src.width * scale) / 2f, (h - src.height * scale) / 2f)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) }
        }
        val r = w * 0.09f // raio proporcional: o bitmap é escalado na tela
        Canvas(out).drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, paint)
        return out
    }
}

abstract class KomiWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val done = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(9_000) { Widgets.refresh(context) }
            } finally {
                done.finish()
            }
        }
    }
}

class ContinueWidget : KomiWidget()
class LibraryWidget : KomiWidget()
