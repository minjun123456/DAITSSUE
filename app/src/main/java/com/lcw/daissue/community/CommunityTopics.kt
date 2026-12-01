package com.lcw.daissue.community

internal object CommunityTopics {
    private val words = Regex("[가-힣A-Za-z0-9]{2,}")
    private val tags = Regex("^\\s*(?:\\[[^\\]]{1,16}\\]\\s*)+")
    private val endings = Regex("(에서|으로|에게|에는|에도|은|는|을|를|의|와|과)$")
    private val noise = setOf("논란", "근황", "이유", "오늘", "최근", "현재", "사진", "영상", "반응", "화제", "정리", "jpg", "gif", "mp4", "ㅋㅋ", "사람", "이슈")
    private fun tokens(title: String) = words.findAll(title.replace(tags, "").lowercase())
        .map { it.value }.map { if (it.length >= 3) it.replace(endings, "") else it }
        .filter { it.length >= 2 && it !in noise }.toSet()

    private fun matches(a: Set<String>, b: Set<String>): Boolean {
        val common = a.count { it in b }
        return common >= 2 && common * 2 >= minOf(a.size, b.size) && common * 3 >= maxOf(a.size, b.size)
    }

    fun related(a: String, b: String) = matches(tokens(a), tokens(b))

    fun group(posts: List<CommunityPost>, now: Long): List<List<CommunityPost>> {
        val recent = posts.filter { it.collectedAt in (now - 7200)..now }.sortedByDescending { it.collectedAt }
        val groups = mutableListOf<MutableList<CommunityPost>>()
        val keys = recent.associate { it.url to tokens(it.title) }
        for (post in recent) {
            val group = groups.firstOrNull { postsInGroup ->
                postsInGroup.all { matches(keys.getValue(it.url), keys.getValue(post.url)) }
            }
            if (group == null) groups.add(mutableListOf(post)) else group.add(post)
        }
        fun sourceCount(group: List<CommunityPost>) = group.distinctBy { it.source.id }.size
        return groups.filter { sourceCount(it) >= 2 }.sortedWith(
            compareByDescending<List<CommunityPost>> { sourceCount(it) }.thenByDescending { it.first().collectedAt }
        )
    }
}
