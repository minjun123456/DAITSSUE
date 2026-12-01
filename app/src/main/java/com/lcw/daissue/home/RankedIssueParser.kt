package com.lcw.daissue.home

internal class RankedIssueParser(private val catalog: List<NewsCategoryNode>) {
    fun parse(raw: Any?): Issue? {
        val map = raw as? Map<*, *> ?: return null
        val id = map["id"]?.toString().orEmpty()
        val title = map["title"]?.toString().orEmpty()
        if (id.isBlank() || title.isBlank()) return null
        val scoreParts = (map["score_parts"] as? Map<*, *>)
            ?.mapNotNull { (key, value) ->
                if (key is String && value is Number) key to value.toDouble() else null
            }?.toMap() ?: emptyMap()
        val sources = map["source_counts"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val category = when (val value = map["category"]?.toString().orEmpty()) {
            "생활/문화" -> "문화·생활"
            "IT/과학" -> "IT·과학"
            else -> value
        }
        val description = map["description"]?.toString().orEmpty()
        val paths = (map["tag_paths"] as? List<*>)?.mapNotNull { it as? String }?.toSet()
            ?.takeIf { it.isNotEmpty() }
            ?.let { NewsCategoryCatalog.addSupplementalTags(catalog, category, title, description, it) }
            ?: NewsCategoryCatalog.classify(catalog, category, title, description)
        return Issue(
            id = id,
            title = title,
            description = description,
            category = category,
            rank = (map["rank"] as? Number)?.toInt() ?: 0,
            score = (map["score"] as? Number)?.toDouble() ?: 0.0,
            articleCount = (map["article_count"] as? Number)?.toInt() ?: 0,
            publishers = (map["publishers"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            naverCount = (sources["naver"] as? Number)?.toInt() ?: 0,
            googleCount = (sources["google"] as? Number)?.toInt() ?: 0,
            tagPaths = paths,
            publisherStats = (map["publisher_stats"] as? Map<*, *>)?.entries?.mapNotNull { (key,value) ->
                val counts = value as? Map<*, *> ?: return@mapNotNull null
                key.toString() to counts.entries.mapNotNull { (k,v) -> (v as? Number)?.let { k.toString() to it.toInt() } }.toMap()
            }?.toMap().orEmpty(),
            scoreParts = scoreParts
        )
    }
}
