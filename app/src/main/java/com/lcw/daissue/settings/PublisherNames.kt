package com.lcw.daissue.settings

object PublisherNames {
    private val aliases = mapOf(
        "조선일보" to listOf("chosun.com", "조선일보"),
        "중앙일보" to listOf("joins.com", "joongang.co.kr", "joongangilbo.com", "중앙일보"),
        "한겨레" to listOf("hani.co.kr", "한겨레"),
        "연합뉴스" to listOf("yna.co.kr", "연합뉴스"),
        "동아일보" to listOf("donga.com", "동아일보"),
        "경향신문" to listOf("khan.co.kr", "경향신문"),
        "한국경제" to listOf("hankyung.com", "한국경제"),
        "매일경제" to listOf("mk.co.kr", "매일경제"),
        "KBS" to listOf("kbs.co.kr", "kbs"),
        "MBC" to listOf("imbc.com", "mbc.co.kr", "mbc"),
        "SBS" to listOf("sbs.co.kr", "sbs"),
        "YTN" to listOf("ytn.co.kr", "ytn")
    )
    fun name(raw: String): String {
        val key = raw.trim().lowercase().removePrefix("www.")
        return aliases.entries.firstOrNull { (_, values) -> values.any { key == it || key.endsWith(".$it") } }?.key ?: raw.trim()
    }
    fun matches(raw: String, selected: Set<String>): Boolean = selected.any { name(raw).equals(name(it), true) }
    internal fun supportedSelections(values: Set<String>): Set<String> =
        values.map(::name).filter { it in defaults }.toSet()

    val defaults get() = aliases.keys
}
