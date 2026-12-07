package com.rungo.manhwa.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

/** Formato do index.pb (extension store v2 do Mihon 0.20.1+), usado pelo Keiyoushi. */
@Serializable
data class StoreIndex(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(2) val badgeLabel: String = "",
    @ProtoNumber(3) val signingKey: String = "",
    @ProtoNumber(5) val iconUrl: String? = null,
    @ProtoNumber(101) val extensionList: ExtensionList? = null,
    @ProtoNumber(102) val extensionListUrl: String? = null,
)

@Serializable
data class ExtensionList(@ProtoNumber(1) val extensions: List<StoreExtension> = emptyList())

@Serializable
data class StoreExtension(
    @ProtoNumber(1) val name: String,
    @ProtoNumber(2) val packageName: String,
    @ProtoNumber(3) val resources: Resources,
    @ProtoNumber(4) val extensionLib: String = "",
    @ProtoNumber(5) val versionCode: Long = 0,
    @ProtoNumber(6) val versionName: String = "",
    @ProtoNumber(7) val contentWarning: Int = 0,
    @ProtoNumber(8) val sources: List<StoreSource> = emptyList(),
) {
    val isNsfw: Boolean get() = contentWarning == 3
    val langs: List<String> get() = sources.map { it.language }.distinct()
}

@Serializable
data class Resources(
    @ProtoNumber(1) val apkUrl: String,
    @ProtoNumber(2) val iconUrl: String = "",
)

@Serializable
data class StoreSource(
    @ProtoNumber(1) val id: Long,
    @ProtoNumber(2) val name: String,
    @ProtoNumber(3) val language: String,
    @ProtoNumber(4) val homeUrl: String = "",
)

object ManhwaFilter {
    /**
     * O índice não diz o "tipo" de obra de cada fonte, então filtramos pelas fontes
     * focadas em manhwa/webtoon: nome ou site com termos típicos, sites coreanos
     * e grupos de scan (que quase sempre traduzem manhwa).
     */
    private val keywords = Regex(
        "manhwa|webtoon|toon|scan|asura|flame|olympus|ikigai|lezhin|tapas|toptoon|" +
            "hiperdex|mangasushi|murim|naver|kakao|ridi|bomtoon|toomics|mangatoon|tappy|" +
            "lunar|reaper|drake|nyx|vortex|thunder|madara|luminous|kaiscan|lycan|" +
            "taurus|sinensis|argos|gekkou|ler ?manhwa|mundo ?manhwa",
        RegexOption.IGNORE_CASE,
    )
    private val excluded = Regex("manga ?dex|nhentai|e-?hentai|comick|j-?n books", RegexOption.IGNORE_CASE)

    private val galleries = Regex("hentai|porn|doujin|gallery|yiff|rule ?34|8muses|akuma", RegexOption.IGNORE_CASE)
    private val strong = Regex("manhwa|toon", RegexOption.IGNORE_CASE)

    fun isManhwa(ext: StoreExtension): Boolean {
        if (excluded.containsMatchIn(ext.name)) return false
        // galerias genéricas multi-idioma não são manhwa
        if (galleries.containsMatchIn(ext.name) && !strong.containsMatchIn(ext.name)) return false
        // fontes coreanas
        if (ext.langs.isNotEmpty() && ext.langs.all { it == "ko" }) return true
        if (keywords.containsMatchIn(ext.name)) return true
        return ext.sources.any { keywords.containsMatchIn(it.homeUrl) || keywords.containsMatchIn(it.name) }
    }
}
