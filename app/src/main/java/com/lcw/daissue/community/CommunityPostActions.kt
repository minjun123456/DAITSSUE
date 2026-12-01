package com.lcw.daissue.community

import com.lcw.daissue.ArticleLinks

import android.os.SystemClock
import android.widget.Toast
import androidx.collection.LruCache
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.AggregateQuerySnapshot
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.lcw.daissue.R
import com.lcw.daissue.databinding.CommunityPostActionsBinding
import com.lcw.daissue.social.SocialStore
import com.lcw.daissue.social.scrapMessage
import java.security.MessageDigest

internal class CommunityPostActions {
    private data class Read<T>(val time: Long, val task: Task<T>)
    private val counts = LruCache<String, Read<AggregateQuerySnapshot>>(90)
    private val likes = LruCache<Pair<String, String>, Read<DocumentSnapshot>>(90)
    private val scraps = LruCache<Pair<String, String>, Read<DocumentSnapshot>>(90)
    private val writingLikes = mutableSetOf<Pair<String, String>>()
    private val writingScraps = mutableSetOf<Pair<String, String>>()

    fun clearReads() {
        counts.evictAll()
        likes.evictAll()
        scraps.evictAll()
    }

    private fun <K : Any, T> read(cache: LruCache<K, Read<T>>, key: K, fetch: () -> Task<T>): Task<T> {
        val now = SystemClock.elapsedRealtime()
        cache.get(key)?.let {
            if (!it.task.isComplete || (it.task.isSuccessful && now - it.time < 60_000)) return it.task
        }
        return fetch().also { cache.put(key, Read(now, it)) }
    }

    private fun issueId(post: CommunityPost): String {
        val url = android.net.Uri.parse(post.url).buildUpon().fragment(null).build().toString()
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        return "community-" + digest.joinToString("") { "%02x".format(it) }
    }

    fun bind(view: CommunityPostActionsBinding, post: CommunityPost) {
        val id = issueId(post)
        val user = SocialStore.uid()
        val context = view.root.context
        val stamp = Any()
        view.root.tag = stamp
        var liked = false
        var count: Long? = null
        fun valid() = view.root.tag === stamp && SocialStore.uid() == user
        fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        fun showLike() {
            view.btnLike.setCompoundDrawablesRelativeWithIntrinsicBounds(
                if (liked) R.drawable.feed_heart_liked else R.drawable.feed_heart_outline, 0, 0, 0
            )
            view.btnLike.text = count?.toString() ?: "—"
            view.btnLike.contentDescription = listOfNotNull(
                if (liked) "좋아요 취소" else "좋아요", count?.let { "$it 개" }
            ).joinToString(" ")
        }
        fun showScrap(saved: Boolean) {
            view.btnScrap.setImageResource(if (saved) R.drawable.feed_saved else R.drawable.feed_save)
            view.btnScrap.contentDescription = if (saved) "스크랩 취소" else "스크랩"
        }
        fun refreshCount() {
            val request = read(counts, id) { SocialStore.likes(id).count().get(AggregateSource.SERVER) }
            request.addOnSuccessListener {
                if (valid() && counts.get(id)?.task === request) {
                    count = it.count
                    showLike()
                }
            }
        }

        view.btnLike.isEnabled = true
        view.btnScrap.isEnabled = true
        showLike()
        showScrap(false)
        refreshCount()
        if (user != null) {
            val key = user to id
            val like = read(likes, key) { SocialStore.likeRef(id, user).get() }
            like.addOnSuccessListener {
                if (valid() && likes.get(key)?.task === like) {
                    liked = it.exists()
                    showLike()
                }
            }
            val scrap = read(scraps, key) { SocialStore.scrapRef(user, id).get() }
            scrap.addOnSuccessListener {
                if (valid() && scraps.get(key)?.task === scrap) showScrap(it.exists())
            }
        }
        view.btnLike.setOnClickListener {
            val uid = SocialStore.uid()
            if (uid == null || uid != user) {
                toast("로그인 후 이용하세요.")
                return@setOnClickListener
            }
            val key = uid to id
            if (!writingLikes.add(key)) return@setOnClickListener
            view.btnLike.isEnabled = false
            SocialStore.toggleCommunityLike(id, uid, post.title, post.url).addOnCompleteListener { result ->
                writingLikes.remove(key)
                if (result.isSuccessful) {
                    counts.remove(id)
                    likes.remove(key)
                }
                if (valid()) {
                    view.btnLike.isEnabled = true
                    if (result.isSuccessful) {
                        liked = result.result
                        showLike()
                        refreshCount()
                    }
                }
                if (!result.isSuccessful && SocialStore.uid() == uid) toast("좋아요를 저장하지 못했어요.")
            }
        }
        view.btnScrap.setOnClickListener {
            val uid = SocialStore.uid()
            if (uid == null || uid != user) {
                toast("로그인 후 이용하세요.")
                return@setOnClickListener
            }
            val key = uid to id
            if (!writingScraps.add(key)) return@setOnClickListener
            view.btnScrap.isEnabled = false
            SocialStore.toggleCommunityScrap(id, uid, post.title, post.url).addOnCompleteListener { result ->
                writingScraps.remove(key)
                if (result.isSuccessful) scraps.remove(key)
                if (valid()) {
                    view.btnScrap.isEnabled = true
                    if (result.isSuccessful) showScrap(result.result)
                }
                if (SocialStore.uid() == uid) toast(scrapMessage(result))
            }
        }
        view.btnShare.setOnClickListener { ArticleLinks.share(context, post.title, post.url) }
    }
}
