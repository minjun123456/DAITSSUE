package com.lcw.daissue.notifications

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

internal data class NewsAlert(
    val id: String,
    val title: String,
    val body: String,
    val receivedAt: Long,
    val issueId: String?,
    val commentId: String?,
    val imageUrl: String?,
    val read: Boolean = false
)

internal object NewsAlertInbox {
    private const val LIMIT = 80
    private const val FILE = "received_news_alerts"

    fun preferences(context: Context): SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun fromPayload(id: String, data: Map<String, String>, receivedAt: Long): NewsAlert? {
        val title = data["title"]?.trim()?.take(150).orEmpty()
        if (id.isBlank() || title.isEmpty()) return null
        fun document(key: String) = data[key]?.takeIf { it.isNotBlank() && it.length <= 1500 && '/' !in it }
        val image = data["imageUrl"]?.takeIf {
            val uri = Uri.parse(it)
            uri.scheme == "https" && !uri.host.isNullOrBlank()
        }
        return NewsAlert(id, title, data["body"].orEmpty().take(800), receivedAt, document("issueId"),
            document("commentId"), image)
    }

    fun list(context: Context, uid: String): List<NewsAlert> {
        val stored = preferences(context).getString(uid, null)
        val rows = runCatching { JSONArray(stored ?: "[]") }.getOrElse { JSONArray() }
        return (0 until rows.length()).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            val payload = listOf("title", "body", "issueId", "commentId", "imageUrl").associateWith { row.optString(it) }
            fromPayload(row.optString("id"), payload, row.optLong("receivedAt"))?.copy(read = row.optBoolean("read"))
        }
    }

    @Synchronized
    fun add(context: Context, uid: String, alert: NewsAlert): Boolean {
        val entries = list(context, uid)
        if (entries.any { it.id == alert.id }) return false
        write(context, uid, (entries + alert).sortedByDescending { it.receivedAt }.take(LIMIT))
        return true
    }

    @Synchronized
    fun markRead(context: Context, uid: String, id: String) {
        val entries = list(context, uid)
        if (entries.none { it.id == id && !it.read }) return
        write(context, uid, entries.map { if (it.id == id) it.copy(read = true) else it })
    }

    private fun write(context: Context, uid: String, alerts: List<NewsAlert>) {
        val rows = JSONArray()
        alerts.forEach {
            rows.put(JSONObject().put("id", it.id).put("title", it.title).put("body", it.body)
                .put("receivedAt", it.receivedAt).put("issueId", it.issueId.orEmpty())
                .put("commentId", it.commentId.orEmpty()).put("imageUrl", it.imageUrl.orEmpty())
                .put("read", it.read))
        }
        preferences(context).edit().putString(uid, rows.toString()).apply()
    }
}

