package com.lcw.daissue.home

import android.net.Uri
import android.os.SystemClock
import androidx.collection.LruCache
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.lcw.daissue.settings.PublisherNames

internal data class IssuePreview(
    val publishedAt: Long?,
    val imageUrl: String?,
    val originalUrl: String?,
    val shareUrl: String?,
    val verified: Boolean,
    val fallback: Map<String, Any>?
)

internal class IssuePreviews(private val db: FirebaseFirestore) {
    private data class Cached(val loadedAt: Long, val data: Map<String, Any>?)
    private val cache = LruCache<String, Cached>(75)
    private val inflight = mutableSetOf<String>()

    fun get(issue: Issue, included: Set<String>, blocked: Set<String>): IssuePreview? {
        val data = cache.get(issue.id)?.data ?: return null
        val articles = (data["articles"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()
            .filter {
                val publisher = it["publisher"]?.toString().orEmpty()
                !PublisherNames.matches(publisher, blocked) &&
                    (included.isEmpty() || PublisherNames.matches(publisher, included))
            }
        val lead = articles.firstOrNull { it["title"] == issue.title }
            ?: return null
        val publishedAt = (lead["published_at"] as? Timestamp)?.toDate()?.time
        val original = https(lead["verified_url"])
        val share = original ?: sequenceOf("originallink", "url", "link").mapNotNull { https(lead[it]) }.firstOrNull()
        val image = https(lead["image_url"])
        val fallback = if (image == null && lead["image_status"] != "not_declared" &&
            included.isEmpty() && blocked.isEmpty()) {
            share?.let { mapOf("articles" to listOf(mapOf("title" to issue.title, "url" to it))) }
        } else null
        return IssuePreview(publishedAt, image, original, share, original != null &&
            (lead["image_status"] == null || lead["image_status"] == "accessible"), fallback)
    }

    fun load(issues: List<Issue>, force: Boolean, onFinished: (Boolean) -> Unit = {}, onLoaded: () -> Unit) {
        val now = SystemClock.elapsedRealtime()
        val ids = issues.map { it.id }.distinct().filter { id ->
            '/' !in id && id !in inflight && (force || cache.get(id)?.let { now - it.loadedAt > 240_000 } ?: true)
        }
        val batches = ids.chunked(25)
        if (batches.isEmpty()) { onFinished(true); return }
        inflight.addAll(ids)
        var pending = batches.size
        var successful = true
        var receivedSnapshot = false
        batches.forEach { batch ->
            db.collection("issues").whereIn(FieldPath.documentId(), batch).get().addOnCompleteListener { task ->
                inflight.removeAll(batch.toSet())
                if (task.isSuccessful) {
                    val snapshot = task.result
                    val docs = snapshot.documents.associateBy { it.id }
                    val loadedAt = SystemClock.elapsedRealtime()
                    batch.forEach { id ->
                        val data = docs[id]?.data
                        if (data != null || !snapshot.metadata.isFromCache) cache.put(id, Cached(loadedAt, data))
                    }
                    if (snapshot.metadata.isFromCache && batch.any { it !in docs }) successful = false
                    receivedSnapshot = true
                } else successful = false
                if (--pending == 0) {
                    if (receivedSnapshot) onLoaded()
                    onFinished(successful)
                }
            }
        }
    }

    companion object {
        private fun https(value: Any?): String? = (value as? String)?.takeIf {
            val uri = Uri.parse(it)
            uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.host != "news.google.com"
        }
    }
}

