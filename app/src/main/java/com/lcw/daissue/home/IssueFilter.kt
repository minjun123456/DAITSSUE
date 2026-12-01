package com.lcw.daissue.home

import com.lcw.daissue.settings.PublisherNames

object IssueFilter {
    fun apply(issues: List<Issue>, selected: Set<String>, excluded: Set<String>, included: Set<String>, blocked: Set<String>, limit: Int = 10): List<Issue> = issues.mapNotNull { issue ->
        if (selected.isNotEmpty() && selected.none { it in issue.tagPaths }) return@mapNotNull null
        if (excluded.any { it == issue.category || it in issue.tagPaths }) return@mapNotNull null
        if (included.isEmpty() && blocked.isEmpty()) return@mapNotNull issue
        fun allowed(name: String) = !PublisherNames.matches(name, blocked) && (included.isEmpty() || PublisherNames.matches(name,included))
        if (issue.publisherStats.isEmpty()) {
            if (issue.publishers.none(::allowed)) return@mapNotNull null
            return@mapNotNull issue.copy(publishers=issue.publishers.filter(::allowed), articleCount=-1, naverCount=0, googleCount=0, description="언론사 필터 적용 · 상세 기사에서 확인")
        }
        val remaining=issue.publisherStats.filterKeys(::allowed)
        if(remaining.isEmpty()) return@mapNotNull null
        issue.copy(publishers=remaining.keys.toList(),articleCount=remaining.values.sumOf { it["count"] ?: 0 },naverCount=remaining.values.sumOf { it["naver"] ?: 0 },googleCount=remaining.values.sumOf { it["google"] ?: 0 }, description="언론사 필터 적용 · 상세 기사에서 확인")
    }.distinctBy { it.id }.sortedWith(compareByDescending<Issue>{it.score}.thenBy{it.rank}.thenBy{it.id}).take(limit)
}
