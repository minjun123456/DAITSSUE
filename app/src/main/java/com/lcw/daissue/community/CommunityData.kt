package com.lcw.daissue.community

import android.content.Context
import android.net.Uri
import com.google.firebase.firestore.DocumentSnapshot
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal data class CommunitySource(val id: String, val label: String, val board: String, val hosts: Set<String>)
internal data class CommunityPost(
    val source: CommunitySource, val title: String, val url: String, val webReference: Boolean = false,
    val collectedAt: Long = 0, val postedAt: String = "", val views: Long? = null,
    val recommendations: Long? = null, val comments: Long? = null
)
internal data class CommunitySourceState(val status: String, val lastSuccess: Long, val retryAt: Long)
internal data class CommunitySnapshot(
    val date: String, val posts: List<CommunityPost>, val live: Boolean = false,
    val states: Map<String, CommunitySourceState> = emptyMap()
)

internal object CommunityData {
    val sources = listOf(
        CommunitySource("dc", "디시인사이드", "https://gall.dcinside.com/board/lists/?id=dcbest", setOf("gall.dcinside.com")),
        CommunitySource("theqoo", "더쿠", "https://theqoo.net/hot", setOf("theqoo.net")),
        CommunitySource("dogdrip", "개드립", "https://www.dogdrip.net/dogdrip", setOf("www.dogdrip.net", "dogdrip.net")),
        CommunitySource("ruliweb", "루리웹", "https://bbs.ruliweb.com/best", setOf("bbs.ruliweb.com", "m.ruliweb.com")),
        CommunitySource("pann", "네이트판", "https://pann.nate.com/talk/ranking", setOf("pann.nate.com")),
        CommunitySource("fmkorea", "에펨코리아", "https://www.fmkorea.com/best", setOf("www.fmkorea.com"))
    )
    val directSites = sources
    val liveSources = sources
    private fun prefs(context: Context) = context.getSharedPreferences("community_preferences", Context.MODE_PRIVATE)
    data class SourceSelection(val included: Set<String>, val excluded: Set<String>) {
        fun accepts(id: String): Boolean = when {
            id in excluded -> false
            included.isNotEmpty() -> id in included
            else -> excluded.isNotEmpty()
        }
    }

    fun selection(context: Context): SourceSelection {
        val saved = prefs(context)
        val available = sources.map { it.id }.toSet()
        val included = saved.getStringSet("visible_sources", null)?.intersect(available)
            ?: return SourceSelection(emptySet(), emptySet())
        val excluded = saved.getStringSet("excluded_sources", null)?.intersect(available)
            ?: (available - included)
        return SourceSelection(included - excluded, excluded)
    }

    fun saveSelection(context: Context, included: Set<String>, excluded: Set<String>) {
        prefs(context).edit().putStringSet("visible_sources", included.toSet())
            .putStringSet("excluded_sources", excluded.toSet()).apply()
    }
    fun sourceForUrl(url: String): CommunitySource? = sources.firstOrNull { valid(it, "community", url) }

    private fun valid(source: CommunitySource, title: String, url: String): Boolean {
        val uri = Uri.parse(url)
        return title.isNotBlank() && uri.scheme == "https" && uri.host in source.hosts && uri.userInfo == null && uri.port in listOf(-1, 443)
    }
    fun load(context: Context): CommunitySnapshot {
        val root = context.assets.open("community_snapshot.json").bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
        val array = root.getJSONArray("posts")
        val posts = (0 until array.length()).mapNotNull { i ->
            val row = array.getJSONObject(i)
            val source = sources.firstOrNull { it.id == row.optString("source") } ?: return@mapNotNull null
            val title = row.optString("title").trim()
            val url = row.optString("url")
            if (!valid(source, title, url)) return@mapNotNull null
            CommunityPost(source, title, url, row.optString("origin") == "web_reference")
        }.distinctBy { it.url }
        return CommunitySnapshot(root.getString("snapshot_date"), posts)
    }
    fun formatTime(seconds: Long): String {
        if (seconds <= 0) return "기록 없음"
        return SimpleDateFormat("MM-dd HH:mm", Locale.KOREA).apply {
            timeZone = TimeZone.getTimeZone("Asia/Seoul")
        }.format(Date(seconds * 1000))
    }
    fun fromFirestore(doc: DocumentSnapshot): CommunitySnapshot? {
        if (!doc.exists() || doc.getLong("schema_version") != 1L) return null
        val raw = doc.get("sources") as? Map<*, *> ?: return null
        val states = linkedMapOf<String, CommunitySourceState>()
        val groups = liveSources.map { source ->
            val entry = raw[source.id] as? Map<*, *> ?: emptyMap<Any, Any>()
            val success = (entry["last_success_at"] as? Number)?.toLong() ?: 0L
            states[source.id] = CommunitySourceState(entry["status"] as? String ?: "pending", success,
                (entry["retry_at"] as? Number)?.toLong() ?: 0L)
            val rows = entry["posts"] as? List<*> ?: emptyList<Any>()
            rows.take(50).mapNotNull { item ->
                val p = item as? Map<*, *> ?: return@mapNotNull null
                val title = (p["title"] as? String)?.trim() ?: return@mapNotNull null
                val url = p["url"] as? String ?: return@mapNotNull null
                if (!valid(source, title, url) || p["source"] != source.id) return@mapNotNull null
                fun count(key: String) = (p[key] as? Number)?.toLong()?.takeIf { it >= 0 }
                CommunityPost(source, title, url, collectedAt = success,
                    postedAt = p["posted_at"] as? String ?: "", views = count("views"),
                    recommendations = count("recommendations"), comments = count("comments"))
            }.distinctBy { it.url }
        }
        val mixed = (0 until (groups.maxOfOrNull { it.size } ?: 0)).flatMap { i -> groups.mapNotNull { it.getOrNull(i) } }
        return CommunitySnapshot(formatTime(doc.getLong("updated_at") ?: 0L), mixed, true, states)
    }
    fun highlights(posts: List<CommunityPost>): List<CommunityPost> = posts.asSequence()
        .filter { !it.webReference && it.collectedAt > 0 &&
            listOfNotNull(it.views, it.recommendations, it.comments).any { count -> count > 0 } }
        .sortedWith(compareByDescending<CommunityPost> {
            (it.recommendations ?: 0).toDouble() + (it.comments ?: 0).toDouble()
        }.thenByDescending { it.views ?: 0 }.thenByDescending { it.collectedAt }.thenBy { it.url })
        .distinctBy { it.title.trim().lowercase(Locale.ROOT) }
        .take(5)
        .toList()

}
