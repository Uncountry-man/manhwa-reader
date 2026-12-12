package com.rungo.manhwa.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Headers
import java.io.File
import java.security.MessageDigest

class ImageLoader(context: Context, private val network: NetworkHelper) {

    private val coverDir = File(context.cacheDir, "covers").apply { mkdirs() }
    private val pageDir = File(context.cacheDir, "pages").apply { mkdirs() }
    private val netLimit = Semaphore(4)

    private val memory = object : LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 8).toInt().coerceAtMost(64 * 1024 * 1024),
    ) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun cached(url: String): ImageBitmap? = memory.get(url)

    /** Capas e ícones (usa o client/headers da fonte quando houver, por causa de Referer etc.). */
    suspend fun loadThumb(url: String, source: CatalogueSource?, maxWidth: Int = 360): ImageBitmap? {
        if (url.isBlank()) return null
        memory.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val file = coverFile(url, source) ?: return@runCatching null
                decodeSampled(file, maxWidth)?.let { toGpu(it) }?.asImageBitmap()?.also { memory.put(url, it) }
            }.getOrNull()
        }
    }

    /** Arquivo da capa no cache em disco, baixando se ainda não tiver (também usado pelos widgets). */
    suspend fun coverFile(url: String, source: CatalogueSource?): File? = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(coverDir, md5(url))
            if (file.exists() && file.length() > 0L) {
                file.setLastModified(System.currentTimeMillis()) // LRU: usada agora
            } else {
                val http = source as? HttpSource
                val client = http?.client ?: network.client
                val headers = http?.headers ?: Headers.headersOf()
                netLimit.withPermit {
                    client.newCall(GET(url, headers)).awaitSuccess().use { resp ->
                        val tmp = File(file.path + ".tmp")
                        tmp.outputStream().use { resp.body.byteStream().copyTo(it) }
                        tmp.renameTo(file)
                    }
                }
            }
            file
        }.getOrNull()
    }

    /** Baixa a imagem de uma página para o cache em disco. */
    private val locks = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.sync.Mutex>()

    suspend fun downloadPage(source: CatalogueSource, page: Page, chapterKey: String): File {
        // capítulo baixado: a página já está no aparelho
        page.imageUrl?.takeIf { it.startsWith("file://") }?.let { return File(it.removePrefix("file://")) }
        val name = md5("$chapterKey#${page.index}")
        val lock = locks.getOrPut(name) { kotlinx.coroutines.sync.Mutex() }
        return lock.withLock { downloadPageLocked(source, page, File(pageDir, name)) }
    }

    /**
     * Grava a imagem de uma página em [target] (downloads). Se ela já estiver no cache do leitor,
     * só copia; senão baixa direto para o destino.
     */
    suspend fun fetchPageTo(source: CatalogueSource, page: Page, chapterKey: String, target: File) = withContext(Dispatchers.IO) {
        val cached = File(pageDir, md5("$chapterKey#${page.index}"))
        val tmp = File(target.path + ".tmp")
        if (cached.exists() && cached.length() > 0) {
            cached.copyTo(tmp, overwrite = true)
        } else {
            val http = source as? HttpSource
            if (page.imageUrl.isNullOrEmpty()) page.imageUrl = http?.getImageUrl(page) ?: page.url
            val response = if (http != null) http.getImage(page) else network.client.newCall(GET(page.imageUrl!!)).awaitSuccess()
            response.use { resp -> tmp.outputStream().use { resp.body.byteStream().copyTo(it) } }
        }
        check(tmp.length() > 0) { "Imagem vazia" }
        if (!tmp.renameTo(target)) { tmp.copyTo(target, overwrite = true); tmp.delete() }
    }

    private suspend fun downloadPageLocked(source: CatalogueSource, page: Page, file: File): File =
        withContext(Dispatchers.IO) {
            if (file.exists() && file.length() > 0) {
                file.setLastModified(System.currentTimeMillis()) // LRU: usada agora
                return@withContext file
            }
            val http = source as? HttpSource
            if (page.imageUrl.isNullOrEmpty()) {
                page.imageUrl = http?.getImageUrl(page) ?: page.url
            }
            val response = if (http != null) {
                http.getImage(page)
            } else {
                network.client.newCall(GET(page.imageUrl!!)).awaitSuccess()
            }
            val tmp = File(file.path + ".tmp")
            response.use { resp -> tmp.outputStream().use { resp.body.byteStream().copyTo(it) } }
            tmp.renameTo(file)
            file
        }

    /**
     * Decodifica uma página de webtoon (que pode ser altíssima) em fatias,
     * já reduzidas para a largura da tela, evitando estourar memória/limite de textura.
     */
    suspend fun decodeStrip(file: File, targetWidth: Int, crop: Boolean = false): List<ImageBitmap> =
        withContext(Dispatchers.Default) {
            val raw = decodeStripRaw(file, targetWidth)
            (if (crop) cropBorders(raw) else raw).map { it.asImageBitmap() }
        }

    /**
     * Só o topo da página, na proporção [aspect] (altura/largura) e com ~[targetWidth] de largura.
     * Usado nas prévias do Feed: uma tira de webtoon altíssima vira uma "tela" só, sem decodificar o resto.
     */
    suspend fun decodeTop(file: File, targetWidth: Int, aspect: Float): ImageBitmap? =
        withContext(Dispatchers.Default) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                val w = bounds.outWidth
                val h = bounds.outHeight
                val bmp: Bitmap? = if (w <= 0 || h <= 0) {
                    decodeWithImageDecoder(file, targetWidth)?.let { topOf(it, aspect) }
                } else {
                    var sample = 1
                    while (w / (sample * 2) >= targetWidth) sample *= 2
                    val regionH = minOf(h, (w * aspect).toInt().coerceAtLeast(1))
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    if (regionH >= h) {
                        BitmapFactory.decodeFile(file.absolutePath, opts)
                    } else {
                        val decoder = runCatching {
                            if (Build.VERSION.SDK_INT >= 31) {
                                BitmapRegionDecoder.newInstance(file.absolutePath)
                            } else {
                                @Suppress("DEPRECATION")
                                BitmapRegionDecoder.newInstance(file.absolutePath, false)
                            }
                        }.getOrNull()
                        if (decoder != null) {
                            try {
                                decoder.decodeRegion(Rect(0, 0, w, regionH), opts)
                            } finally {
                                decoder.recycle()
                            }
                        } else {
                            decodeSampled(file, targetWidth)?.let { topOf(it, aspect) }
                        }
                    }
                }
                bmp?.let { b ->
                    if (b.width > targetWidth * 5 / 4) {
                        val nh = (b.height * (targetWidth.toFloat() / b.width)).toInt().coerceAtLeast(1)
                        Bitmap.createScaledBitmap(b, targetWidth, nh, true).also { if (it !== b) b.recycle() }
                    } else {
                        b
                    }
                }?.asImageBitmap()
            }.getOrNull()
        }

    /** Proporção altura/largura da imagem (sem decodificar os pixels, quando o formato permite). */
    fun imageRatio(file: File): Float? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            bounds.outHeight.toFloat() / bounds.outWidth
        } else {
            decodeWithImageDecoder(file, 64)?.let { b -> (b.height.toFloat() / b.width).also { b.recycle() } }
        }
    }.getOrNull()

    private fun topOf(full: Bitmap, aspect: Float): Bitmap {
        val hh = minOf(full.height, (full.width * aspect).toInt().coerceAtLeast(1))
        if (hh >= full.height) return full
        return Bitmap.createBitmap(full, 0, 0, full.width, hh).also { if (it !== full) full.recycle() }
    }

    private fun decodeStripRaw(file: File, targetWidth: Int): List<Bitmap> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) {
            // Formato que o BitmapFactory não entende (ex.: AVIF) -> tenta ImageDecoder
            val full = decodeWithImageDecoder(file, targetWidth) ?: return emptyList()
            return splitBitmap(full)
        }
        var sample = 1
        while (w / (sample * 2) >= targetWidth) sample *= 2
        val outH = h / sample
        if (outH <= SLICE) {
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            return listOfNotNull(BitmapFactory.decodeFile(file.absolutePath, opts))
        }
        val decoder = runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                BitmapRegionDecoder.newInstance(file.absolutePath)
            } else {
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(file.absolutePath, false)
            }
        }.getOrNull() ?: return listOfNotNull(decodeSampled(file, targetWidth))
        try {
            val sliceSrc = SLICE * sample
            val out = ArrayList<Bitmap>()
            var top = 0
            while (top < h) {
                val bottom = minOf(h, top + sliceSrc)
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                decoder.decodeRegion(Rect(0, top, w, bottom), opts)?.let { out += it }
                top = bottom
            }
            return out
        } finally {
            decoder.recycle()
        }
    }

    /**
     * Corta margens uniformes (brancas ou pretas) de uma página já fatiada.
     * Atua só no bitmap decodificado: o arquivo em cache fica intacto, então ligar/desligar é seguro.
     */
    private fun cropBorders(slices: List<Bitmap>): List<Bitmap> {
        if (slices.isEmpty()) return slices
        val first = slices.first()
        val bg = listOf(
            first.getPixel(0, 0),
            first.getPixel(first.width - 1, 0),
            slices.last().let { it.getPixel(it.width - 1, it.height - 1) },
        ).firstOrNull { isWhiteOrBlack(it) } ?: return slices
        // limites do conteúdo em cada fatia: (esq, topo, dir, base) ou null se for só fundo
        val bounds = slices.map { contentBounds(it, bg) }
        val firstIdx = bounds.indexOfFirst { it != null }
        if (firstIdx < 0) return slices // página toda em branco/preto: não mexe
        val lastIdx = bounds.indexOfLast { it != null }
        val width = first.width
        var left = bounds.filterNotNull().minOf { it[0] }
        var right = bounds.filterNotNull().maxOf { it[2] }
        if (right - left + 1 < width * 0.3f) { // corte suspeito demais: só no vertical
            left = 0
            right = width - 1
        }
        val out = ArrayList<Bitmap>()
        for (i in firstIdx..lastIdx) {
            val b = slices[i]
            val top = if (i == firstIdx) bounds[i]!![1] else 0
            val bottom = if (i == lastIdx) bounds[i]!![3] else b.height - 1
            val r = minOf(right, b.width - 1)
            val cw = r - left + 1
            val ch = bottom - top + 1
            if (cw <= 0 || ch <= 0) continue
            if (left == 0 && top == 0 && cw == b.width && ch == b.height) {
                out += b
            } else {
                out += Bitmap.createBitmap(b, left, top, cw, ch)
            }
        }
        if (out.isEmpty()) return slices
        slices.forEach { s -> if (out.none { it === s }) s.recycle() }
        return out
    }

    private fun isWhiteOrBlack(c: Int): Boolean {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return (r > 225 && g > 225 && b > 225) || (r < 30 && g < 30 && b < 30)
    }

    private fun contentBounds(bmp: Bitmap, bg: Int): IntArray? {
        val w = bmp.width
        val h = bmp.height
        val br = (bg shr 16) and 0xFF
        val bgG = (bg shr 8) and 0xFF
        val bb = bg and 0xFF
        val row = IntArray(w)
        var l = w
        var r = -1
        var t = -1
        var btm = -1
        var y = 0
        while (y < h) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            var x = 0
            var any = false
            while (x < w) {
                val c = row[x]
                val d = maxOf(
                    kotlin.math.abs(((c shr 16) and 0xFF) - br),
                    kotlin.math.abs(((c shr 8) and 0xFF) - bgG),
                    kotlin.math.abs((c and 0xFF) - bb),
                )
                if (d > 40) {
                    any = true
                    if (x < l) l = x
                    if (x > r) r = x
                }
                x += 2
            }
            if (any) {
                if (t < 0) t = y
                btm = y
            }
            y += 2
        }
        if (r < 0) return null
        return intArrayOf(
            l.coerceAtLeast(0),
            t.coerceAtLeast(0),
            (r + 1).coerceAtMost(w - 1),
            (btm + 1).coerceAtMost(h - 1),
        )
    }

    /** Apaga as páginas em cache de um capítulo (usado por "Recarregar capítulo"). */
    fun clearChapter(chapterKey: String, pageCount: Int) {
        for (i in 0 until pageCount + 2) File(pageDir, md5("$chapterKey#$i")).delete()
    }

    private fun splitBitmap(full: Bitmap): List<Bitmap> {
        if (full.height <= SLICE) return listOf(full)
        val out = ArrayList<Bitmap>()
        var top = 0
        while (top < full.height) {
            val h = minOf(SLICE, full.height - top)
            out += Bitmap.createBitmap(full, 0, top, full.width, h)
            top += h
        }
        full.recycle()
        return out
    }

    private fun toGpu(b: Bitmap): Bitmap =
        runCatching { b.copy(Bitmap.Config.HARDWARE, false) }.getOrNull()?.also { if (it !== b) b.recycle() } ?: b

    private fun decodeSampled(file: File, maxWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0) return decodeWithImageDecoder(file, maxWidth)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxWidth) sample *= 2
        // nunca passar de ~SLICE px de altura em um único bitmap
        while (bounds.outHeight / sample > SLICE * 2) sample *= 2
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun decodeWithImageDecoder(file: File, maxWidth: Int): Bitmap? {
        // 1) decodificador nativo (AVIF, JXL, HEIF...)
        runCatching {
            ca.mpreg.imagedecoder.ImageDecoder.open(file.inputStream().buffered()).use { dec ->
                dec.decodeNext().use { frame ->
                    val full = Bitmap.createBitmap(frame.width, frame.height, Bitmap.Config.ARGB_8888)
                    full.copyPixelsFromBuffer(frame.image)
                    if (frame.width > maxWidth) {
                        val h = (frame.height * (maxWidth.toFloat() / frame.width)).toInt().coerceAtLeast(1)
                        Bitmap.createScaledBitmap(full, maxWidth, h, true).also { if (it !== full) full.recycle() }
                    } else {
                        full
                    }
                }
            }
        }.getOrNull()?.let { return it }
        // 2) ImageDecoder do Android
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { dec, info, _ ->
                val sw = info.size.width
                if (sw > maxWidth) {
                    val scale = maxWidth.toFloat() / sw
                    dec.setTargetSize(maxWidth, (info.size.height * scale).toInt().coerceAtLeast(1))
                }
                dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull()
    }

    fun clearPageCache() {
        pageDir.listFiles()?.forEach { it.delete() }
    }

    /** Mantém as páginas abaixo do limite apagando as menos usadas recentemente (LRU). */
    fun trimPageCache(maxBytes: Long = PAGE_LIMIT) = trimDir(pageDir, maxBytes)

    /** Capas: LRU com limite próprio (as da Biblioteca são tocadas sempre, então ficam). */
    fun trimCoverCache(maxBytes: Long = COVER_LIMIT) = trimDir(coverDir, maxBytes)

    private fun trimDir(dir: File, maxBytes: Long) {
        val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        val now = System.currentTimeMillis()
        for (f in files) {
            // sobra de download interrompido
            if (f.name.endsWith(".tmp") && now - f.lastModified() > 60_000) { total -= f.length(); f.delete(); continue }
            if (total <= maxBytes) break
            total -= f.length()
            f.delete()
        }
    }

    /** O sistema pediu memória: solta bitmaps proporcionalmente à urgência. */
    fun trimMemory(level: Int) {
        when {
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> memory.evictAll()
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> memory.trimToSize(memory.maxSize() / 2)
        }
    }

    fun clearAll() {
        memory.evictAll()
        clearPageCache()
        coverDir.listFiles()?.forEach { it.delete() }
    }

    fun coverBytes(): Long = coverDir.listFiles()?.sumOf { it.length() } ?: 0L
    fun pageBytes(): Long = pageDir.listFiles()?.sumOf { it.length() } ?: 0L

    private fun md5(s: String): String =
        MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val SLICE = 2048
        const val PAGE_LIMIT = 300L * 1024 * 1024
        const val COVER_LIMIT = 150L * 1024 * 1024
    }
}
