package com.rungo.manhwa.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration

/**
 * Sinopses vêm das fontes em qualquer formato: texto puro, HTML (<b>, <i>, <br>, <p>, <a>, listas,
 * entidades &amp;…), Markdown (**negrito**, *itálico*, ~~riscado~~, `código`, # títulos, listas,
 * > citações, [links](url)) ou uma mistura. Tudo vira HTML e é convertido de uma vez em AnnotatedString
 * (links clicáveis abrem no navegador).
 *
 * [compact]: para prévias de 2–4 linhas (cards/Feed): sem títulos grandes e com as quebras de linha
 * viradas espaço, para caber mais texto.
 */
@Composable
fun rememberRichText(raw: String?, compact: Boolean = false): AnnotatedString {
    val link = MaterialTheme.colorScheme.primary
    return remember(raw, compact, link) {
        if (raw.isNullOrBlank()) AnnotatedString("") else runCatching {
            val html = toHtml(raw.trim(), compact)
            AnnotatedString.fromHtml(
                html,
                linkStyles = TextLinkStyles(style = SpanStyle(color = link, textDecoration = TextDecoration.Underline)),
            ).trimBlank()
        }.getOrElse { AnnotatedString(raw.trim()) }
    }
}

/** Só tags HTML de verdade; "<Nome da Obra>" no meio do texto é texto, não tag. */
private val TAG = Regex(
    "</?(a|b|strong|i|em|u|s|strike|del|ins|br|p|div|span|font|h[1-6]|ul|ol|li|blockquote|code|tt|pre|sup|sub|small|big|img|hr|table|thead|tbody|tr|td|th|center|mark|cite|q|abbr)(\\s[^<>]*)?/?>",
    RegexOption.IGNORE_CASE,
)
/** Escapes do Markdown: \[ \] \! \< \* … mostram o caractere literal. */
private val ESCAPE = Regex("\\\\([\\\\`*_{}\\[\\]()#+\\-.!|<>~\"'=:;/^&$%@?,])")
private val BLOCK_TAG = Regex("<(br|p|div|li|ul|ol|h[1-6]|blockquote|tr|table)\\b", RegexOption.IGNORE_CASE)

private fun toHtml(src: String, compact: Boolean): String {
    // \n literais (escapados) que algumas fontes mandam
    var s = src.replace("\\r\\n", "\n").replace("\\n", "\n").replace("\r\n", "\n").replace('\r', '\n')
        // "\" no fim da linha = quebra de linha forçada do Markdown
        .replace(Regex("\\\\[ \t]*\n"), "\n")
    // se já é HTML com estrutura de blocos, as quebras de linha do texto são só espaço
    val htmlBlocks = BLOCK_TAG.containsMatchIn(ESCAPE.replace(s, ""))
    val lines = s.split('\n')
    val out = StringBuilder()
    for ((i, line0) in lines.withIndex()) {
        var line = line0.trimEnd().removeSuffix("\\").trimEnd()
        val t = line.trimStart()
        line = when {
            Regex("^#{1,6}\\s+").containsMatchIn(t) -> {
                val text = inline(t.replace(Regex("^#{1,6}\\s+"), "").trimEnd('#', ' '))
                if (compact) "<b>$text</b>" else "<b><big>$text</big></b>"
            }
            Regex("^(-{3,}|\\*{3,}|_{3,})$").matches(t) -> if (compact) "" else "———"
            t.startsWith(">") -> "<i>" + inline(t.trimStart('>', ' ')) + "</i>"
            Regex("^[-*+•]\\s+").containsMatchIn(t) -> "• " + inline(t.replace(Regex("^[-*+•]\\s+"), ""))
            else -> inline(line)
        }
        out.append(line)
        if (i < lines.lastIndex) out.append(if (compact || htmlBlocks) " " else "<br>")
    }
    var html = out.toString()
    if (compact) {
        // prévia: blocos HTML viram espaço e títulos não aumentam
        html = html.replace(Regex("<br\\s*/?>|</?(p|div|li|ul|ol|blockquote|tr|table)\\b[^>]*>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("</?h[1-6][^>]*>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s{2,}"), " ")
    } else {
        // no máximo uma linha em branco seguida
        html = html.replace(Regex("(<br\\s*/?>\\s*){3,}", RegexOption.IGNORE_CASE), "<br><br>")
    }
    return html
}

/** Markdown em linha → HTML, sem mexer no que já é tag HTML. */
private fun inline(text0: String): String {
    // escapes do Markdown viram marcadores (o caractere volta no fim, já escapado para HTML)
    val esc = ArrayList<String>()
    val text = ESCAPE.replace(text0) { esc += htmlEscape(it.groupValues[1]); "\u0002${esc.lastIndex}\u0002" }
    // separa tags HTML existentes para não estragá-las (ex.: <a href="..._x_...">)
    val parts = ArrayList<Pair<Boolean, String>>()
    var last = 0
    for (m in TAG.findAll(text)) {
        if (m.range.first > last) parts += false to text.substring(last, m.range.first)
        parts += true to m.value
        last = m.range.last + 1
    }
    if (last < text.length) parts += false to text.substring(last)
    val html = parts.joinToString("") { (isTag, p) -> if (isTag) p else md(htmlEscape(p, keepEntities = true)) }
    return Regex("\u0002(\\d+)\u0002").replace(html) { esc[it.groupValues[1].toInt()] }
}

/** < > & do texto viram entidades (sem estragar entidades que já vieram, como &amp; ou &#39;). */
private fun htmlEscape(t: String, keepEntities: Boolean = false): String =
    (if (keepEntities) t.replace(Regex("&(?!#?[a-zA-Z0-9]+;)"), "&amp;") else t.replace("&", "&amp;"))
        .replace("<", "&lt;")
        .replace(">", "&gt;")

private fun md(p: String): String {
    var s = p
    val codes = ArrayList<String>()
    // `código` primeiro, protegido do resto
    s = Regex("`([^`]+)`").replace(s) { codes += it.groupValues[1]; "\u0000${codes.lastIndex}\u0000" }
    val links = ArrayList<String>()
    // [texto](url) e URLs soltas viram link (protegidas para os _ e * da URL não virarem itálico)
    s = Regex("\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)").replace(s) {
        links += "<a href=\"${it.groupValues[2]}\">${it.groupValues[1]}</a>"; "\u0001${links.lastIndex}\u0001"
    }
    s = Regex("https?://[^\\s<>\"')\\]]+").replace(s) {
        links += "<a href=\"${it.value}\">${it.value}</a>"; "\u0001${links.lastIndex}\u0001"
    }
    s = s.replace(Regex("\\*\\*\\*(.+?)\\*\\*\\*"), "<b><i>$1</i></b>")
        .replace(Regex("\\*\\*(.+?)\\*\\*"), "<b>$1</b>")
        .replace(Regex("(?<![\\w_])__(.+?)__(?![\\w_])"), "<b>$1</b>")
        .replace(Regex("~~(.+?)~~"), "<s>$1</s>")
        .replace(Regex("(?<![\\w*])\\*(?!\\s)(.+?)(?<!\\s)\\*(?![\\w*])"), "<i>$1</i>")
        .replace(Regex("(?<![\\w_])_(?!\\s)(.+?)(?<!\\s)_(?![\\w_])"), "<i>$1</i>")
        .replace(Regex("\\|\\|(.+?)\\|\\|"), "<i>$1</i>") // spoiler: só destaca
    s = Regex("\u0001(\\d+)\u0001").replace(s) { links[it.groupValues[1].toInt()] }
    s = Regex("\u0000(\\d+)\u0000").replace(s) { "<tt>${codes[it.groupValues[1].toInt()]}</tt>" }
    return s
}

private fun AnnotatedString.trimBlank(): AnnotatedString {
    var a = 0
    var b = length
    while (a < b && text[a].isWhitespace()) a++
    while (b > a && text[b - 1].isWhitespace()) b--
    return if (a == 0 && b == length) this else subSequence(a, b)
}
