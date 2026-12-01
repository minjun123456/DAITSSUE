package com.lcw.daissue.social

import com.lcw.daissue.ArticleLinks
import com.lcw.daissue.ReadingHistory

import com.lcw.daissue.daitssueDialog
import com.lcw.daissue.paletteColor

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.LifecycleOwner
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.lcw.daissue.ActivityClearAction
import com.lcw.daissue.ActivityListSheet
import com.lcw.daissue.DaitssueSurface
import com.lcw.daissue.R
import com.lcw.daissue.community.CommunityData
import com.lcw.daissue.home.NewsPhoto
import java.text.SimpleDateFormat
import java.util.Locale

internal class MyActivityLists private constructor(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val kind: Kind,
    private val uid: String,
    private val onNews: () -> Unit,
    private val onIssue: (String, String?) -> Unit
) {
    enum class Kind(val title: String, val icon: Int, val emptyTitle: String, val emptyNote: String) {
        SCRAP("스크랩한 이슈", R.drawable.feed_saved, "스크랩한 이슈가 없습니다.", "다시 읽고 싶은 뉴스를 스크랩해 보세요!"),
        LIKE("좋아요한 이슈", R.drawable.feed_heart, "좋아요한 이슈가 없습니다.", "관심 있는 뉴스에 하트를 눌러보세요!"),
        COMMENT("내가 작성한 댓글", R.drawable.feed_comment, "작성한 댓글이 없습니다.", "관심 있는 이슈에 의견을 남겨보세요!")
    }

    companion object {
        fun show(context: Context, owner: LifecycleOwner, kind: Kind, onNews: () -> Unit, onIssue: (String, String?) -> Unit) {
            val uid = SocialStore.uid()
            if (uid == null) {
                Toast.makeText(context, "로그인 후 이용하세요.", Toast.LENGTH_SHORT).show()
                return
            }
            MyActivityLists(context, owner, kind, uid, onNews, onIssue).open()
        }
    }

    private data class Entry(
        val doc: DocumentSnapshot, val issueId: String, val title: String, val body: String,
        val reply: Boolean, val timestamp: Long?
    )
    private data class Article(val title: String, val image: String?, val url: String?)
    private val ui = DaitssueSurface(context)
    private fun dp(value: Int) = ui.dp(value)
    private val dateFormat = SimpleDateFormat("yyyy. MM. dd HH:mm", Locale.KOREA)
    private val articles = mutableMapOf<String, Task<Article>>()
    private val counts = mutableMapOf<String, Task<com.google.firebase.firestore.AggregateQuerySnapshot>>()
    private val pending = mutableSetOf<String>()
    private val clearAll = ActivityClearAction.button(context).apply {
        isEnabled = false
        setOnClickListener { confirmClearAll() }
    }
    private val sheet = ActivityListSheet(context, kind.title, clearAll)
    private val dialog get() = sheet.dialog
    private var serverReady = false
    private var clearing = false
    private val list = RecyclerView(context).apply {
        layoutManager = LinearLayoutManager(context)
        clipToPadding = false
        setPadding(dp(20), dp(4), dp(20), dp(12))
    }
    private val status = ui.label("", 14f, R.color.app_muted).apply {
        setPadding(dp(22), dp(14), dp(22), dp(8))
    }
    private val state = FrameLayout(context)
    private val adapter = Rows()
    private var subscription: ListenerRegistration? = null
    private var entries = emptyList<Entry>()
    private var confirmed = false
    private var stateTitle: String? = null

    private fun open() {
        sheet.body.addView(status)
        sheet.body.addView(FrameLayout(context).apply {
            addView(list, FrameLayout.LayoutParams(-1, -1))
            addView(state, FrameLayout.LayoutParams(-1, -1))
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        list.adapter = adapter
        sheet.show(owner) {
            subscription?.remove()
            list.adapter = null
        }
        listen()
    }

    private fun query(): Query = when (kind) {
        Kind.SCRAP -> SocialStore.db.collection("users").document(uid).collection("scraps")
        Kind.LIKE -> SocialStore.db.collection("issue_likes").whereEqualTo("uid", uid)
        Kind.COMMENT -> SocialStore.db.collection("issue_comments").whereEqualTo("uid", uid)
    }

    private fun listen() {
        subscription?.remove()
        serverReady = false
        updateClearAction()
        if (entries.isEmpty()) showState("활동 기록을 불러오는 중…", loading = true)
        subscription = query().addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (!dialog.isShowing) return@addSnapshotListener
            if (error != null || snapshot == null) {
                serverReady = false
                updateClearAction()
                showState("활동 기록을 불러오지 못했어요.", "인터넷 연결을 확인해 주세요.", "다시 시도", action = ::listen)
                return@addSnapshotListener
            }
            serverReady = !snapshot.metadata.isFromCache && !snapshot.metadata.hasPendingWrites()
            if (!snapshot.metadata.isFromCache) confirmed = true
            entries = snapshot.documents.mapNotNull { doc ->
                val issueId = (doc.getString("issueId") ?: doc.id.takeIf { kind == Kind.SCRAP })
                    ?.takeIf { it.isNotBlank() && '/' !in it } ?: return@mapNotNull null
                if (doc.getBoolean("deleted") == true) return@mapNotNull null
                Entry(doc, issueId, doc.getString("title").orEmpty(), doc.getString("body").orEmpty(),
                    !doc.getString("parentId").isNullOrBlank(),
                    doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time)
            }.sortedWith(compareByDescending<Entry> { it.timestamp }.thenBy { it.doc.id })
            adapter.submitList(entries)
            updateClearAction()
            if (entries.isNotEmpty()) {
                val count = "총 ${entries.size}개"
                status.text = if (snapshot.metadata.isFromCache) "$count · 저장된 기록" else count
                status.visibility = View.VISIBLE
                list.visibility = View.VISIBLE
                state.visibility = View.GONE
                stateTitle = null
            } else if (confirmed || snapshot.metadata.hasPendingWrites()) {
                showState(kind.emptyTitle, kind.emptyNote, "뉴스 보러 가기", illustration = true) {
                    dialog.dismiss()
                    onNews()
                }
            } else {
                showState("활동 기록을 확인하는 중…", "연결이 지연되면 다시 시도해 주세요.", "다시 시도", loading = true, action = ::listen)
            }
        }
    }

    private fun showState(title: String, note: String = "", buttonText: String = "", loading: Boolean = false,
                          illustration: Boolean = false, action: () -> Unit = {}) {
        if (stateTitle == title) return
        stateTitle = title
        status.visibility = View.GONE
        list.visibility = View.GONE
        state.visibility = View.VISIBLE
        state.removeAllViews()
        state.addView(ScrollView(context).apply {
            isFillViewport = true
            addView(column().apply {
                gravity = Gravity.CENTER
                setPadding(dp(24), dp(12), dp(24), dp(12))
                if (illustration) addView(sheet.emptyArt(kind.icon), LinearLayout.LayoutParams(dp(150), dp(128)))
                if (loading) addView(ProgressBar(context), LinearLayout.LayoutParams(dp(32), dp(32)))
                addView(ui.label(title, if (illustration) 22f else 18f, R.color.app_title, true).apply {
                    gravity = Gravity.CENTER
                }, spacing(if (illustration || loading) 16 else 0))
                if (note.isNotEmpty()) addView(ui.label(note, 15f, R.color.app_muted).apply { gravity = Gravity.CENTER }, spacing(6))
                if (buttonText.isNotEmpty()) addView(sheet.action(buttonText, action), spacing(16))
            }, FrameLayout.LayoutParams(-1, -2))
        }, FrameLayout.LayoutParams(-1, -1))
    }

    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun spacing(top: Int) = LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(top) }
    private fun touchSize() = LinearLayout.LayoutParams(dp(48), dp(48))
    private fun icon(resource: Int, label: String, color: Int = R.color.app_accent_text, action: () -> Unit = {}) =
        ImageButton(context, null, android.R.attr.borderlessButtonStyle).apply {
            setImageResource(resource)
            imageTintList = ColorStateList.valueOf(context.paletteColor(color))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = label
            setOnClickListener { action() }
        }

    private fun updateClearAction() {
        clearAll.text = if (clearing) "삭제 중…" else "전체 삭제"
        clearAll.isEnabled = serverReady && entries.isNotEmpty() && !clearing &&
            pending.isEmpty() && SocialStore.uid() == uid
    }

    private fun confirmClearAll() {
        if (!clearAll.isEnabled) return
        val docs = entries.map { it.doc.reference }
        val message = when (kind) {
            Kind.SCRAP -> "스크랩 ${docs.size}개를 모두 해제할까요?"
            Kind.LIKE -> "이슈에 누른 좋아요 ${docs.size}개를 모두 취소할까요?"
            Kind.COMMENT -> "내가 작성한 댓글과 답글 ${docs.size}개를 모두 삭제할까요?"
        }
        ActivityClearAction.confirm(context, message) {
            if (dialog.isShowing && clearAll.isEnabled && SocialStore.uid() == uid) {
                clearing = true
                updateClearAction()
                val groups = docs.chunked(200).iterator()
                fun finish(message: String) {
                    clearing = false
                    updateClearAction()
                    if (dialog.isShowing) Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
                fun clearNext(processed: Int) {
                    if (!groups.hasNext()) {
                        finish("전체 삭제를 완료했어요.")
                        return
                    }
                    val group = groups.next()
                    SocialStore.clearActivityGroup(uid, group, kind == Kind.COMMENT).addOnCompleteListener { task ->
                        if (task.isSuccessful) clearNext(processed + group.size)
                        else finish(if (processed == 0) "전체 삭제를 완료하지 못했어요. 다시 시도해 주세요."
                            else "${processed}개를 처리했어요. 남은 기록은 다시 시도해 주세요.")
                    }
                }
                clearNext(0)
            }
        }
    }

    private fun remove(entry: Entry) {
        if (clearing || SocialStore.uid() != uid || !pending.add(entry.doc.id)) return
        updateClearAction()
        val write = if (kind == Kind.COMMENT) SocialStore.deleteComment(entry.doc) else entry.doc.reference.delete()
        write.addOnCompleteListener {
            pending.remove(entry.doc.id)
            updateClearAction()
            if (dialog.isShowing && !it.isSuccessful) {
                Toast.makeText(context, "변경 사항을 저장하지 못했어요. 다시 시도해 주세요.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openIssue(entry: Entry) {
        if (!dialog.isShowing) return
        val url = communityUrl(entry)
        if (url != null) {
            if (ArticleLinks.open(context, url)) {
                val source = CommunityData.sourceForUrl(url)?.label.orEmpty()
                ReadingHistory.remember(context, entry.title, source, url)
                dialog.dismiss()
            }
            return
        }
        dialog.dismiss()
        onIssue(entry.issueId, entry.doc.id.takeIf { kind == Kind.COMMENT })
    }

    private fun communityUrl(entry: Entry): String? = entry.doc.getString("communityUrl")
        ?.takeIf { entry.issueId.startsWith("community-") && CommunityData.sourceForUrl(it) != null }

    private fun article(doc: DocumentSnapshot): Article {
        val title = doc.getString("title").orEmpty()
        val raw = (doc.get("articles") as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()
        val edition = NewsPhoto.sourcesForTitle(raw, title).firstOrNull()
        val url = listOf("verified_url", "originallink", "url", "link").firstNotNullOfOrNull { key ->
            (edition?.get(key) as? String)?.takeIf { Uri.parse(it).scheme in setOf("https", "http") && !Uri.parse(it).host.isNullOrBlank() }
        }
        return Article((edition?.get("title") as? String).orEmpty().ifBlank { title },
            (edition?.get("image_url") as? String)?.takeIf { it.startsWith("https://") }, url)
    }

    private fun fetchArticle(id: String): Task<Article> = articles.getOrPut(id) {
        SocialStore.db.collection("issues").document(id).get().continueWith { article(it.result) }
    }.also { task ->
        task.addOnFailureListener { if (articles[id] === task) articles.remove(id) }
    }

    private inner class Rows : ListAdapter<Entry, Card>(object : DiffUtil.ItemCallback<Entry>() {
        override fun areItemsTheSame(oldItem: Entry, newItem: Entry) = oldItem.doc.id == newItem.doc.id
        override fun areContentsTheSame(oldItem: Entry, newItem: Entry) =
            oldItem.issueId == newItem.issueId && oldItem.title == newItem.title && oldItem.body == newItem.body &&
                oldItem.reply == newItem.reply && oldItem.timestamp == newItem.timestamp
    }) {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Card(column())
        override fun onBindViewHolder(holder: Card, position: Int) = holder.bind(getItem(position))
        override fun onViewRecycled(holder: Card) { holder.reset() }
    }

    private inner class Card(private val card: LinearLayout) : RecyclerView.ViewHolder(card) {
        private val heading = ui.label("", 17f, R.color.app_title, true).apply {
            setTypeface(null, Typeface.BOLD)
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        private val metadata = ui.label("", 13f, R.color.app_muted)
        private val stamp = ui.label("", 13f, R.color.app_muted)
        private val detail = ui.label("", 13f, R.color.app_accent_text, true)
        private val image = ImageView(context)
        private var token: Any? = null
        private var shareUrl: String? = null
        private val removeLabel = if (kind == Kind.SCRAP) "스크랩 해제" else "좋아요 취소"
        private val saved = icon(kind.icon, removeLabel)
        private val share = icon(R.drawable.activity_share, "뉴스 공유")
        private val menu = icon(R.drawable.activity_more, "댓글 더보기")
        init {
            card.layoutParams = RecyclerView.LayoutParams(-1, -2).apply { bottomMargin = dp(11) }
            card.background = ui.background(R.color.app_surface, 22, border = true, clickable = true)
            card.elevation = dp(1).toFloat()
            card.setPadding(dp(14), dp(12), dp(10), dp(8))
            card.isFocusable = true
            card.addView(LinearLayout(context).apply {
                gravity = Gravity.TOP
                if (kind != Kind.COMMENT) {
                    addView(image, LinearLayout.LayoutParams(dp(88), dp(88)).apply {
                        marginEnd = dp(14)
                        topMargin = dp(3)
                    })
                }
                addView(column().apply {
                    addView(heading)
                    if (kind == Kind.COMMENT) addView(metadata, spacing(6))
                    addView(stamp, spacing(5))
                }, LinearLayout.LayoutParams(0, -2, 1f))
                if (kind == Kind.COMMENT) addView(menu, touchSize())
            })
            if (kind == Kind.COMMENT) card.addView(detail, spacing(6))
            else card.addView(LinearLayout(context).apply {
                gravity = Gravity.END
                addView(saved, touchSize())
                addView(share, touchSize())
            })
        }

        fun reset() {
            token = null
            shareUrl = null
            NewsPhoto.clearThumbnail(image)
            image.visibility = View.GONE
        }

        fun bind(entry: Entry) {
            reset()
            val binding = Any()
            token = binding
            val isComment = kind == Kind.COMMENT
            heading.text = if (isComment) entry.body else entry.title.ifBlank { "뉴스 제목을 불러오는 중…" }
            stamp.text = entry.timestamp?.let { dateFormat.format(it) } ?: "시간 정보 없음"
            card.setOnClickListener { openIssue(entry) }
            if (isComment) {
                val type = if (entry.reply) "답글" else "댓글"
                detail.text = type
                metadata.text = "뉴스 제목을 불러오는 중…"
                metadata.maxLines = 2
                metadata.ellipsize = TextUtils.TruncateAt.END
                menu.setOnClickListener {
                    IssueCommentViews(context).options(menu, listOf("댓글로 이동", "삭제"), destructiveIndex = 1) {
                        if (it == 0) openIssue(entry)
                        else {
                            daitssueDialog(context).setTitle("이 댓글을 삭제할까요?")
                                .setNegativeButton("취소", null)
                                .setPositiveButton("삭제") { _, _ -> remove(entry) }.show()
                        }
                    }
                }
                val id = entry.doc.id
                val countTask = counts.getOrPut(id) {
                    SocialStore.db.collection("comment_likes").whereEqualTo("commentId", id)
                        .count().get(AggregateSource.SERVER)
                }
                countTask.addOnCompleteListener {
                    if (!it.isSuccessful && counts[id] === countTask) counts.remove(id)
                    if (token === binding && dialog.isShowing) {
                        detail.text = if (it.isSuccessful) "$type  ·  좋아요 ${it.result.count}개" else "$type  ·  좋아요 수 확인 불가"
                    }
                }
            } else {
                saved.setOnClickListener { remove(entry) }
                share.setOnClickListener {
                    val url = shareUrl
                    if (url != null) ArticleLinks.share(context, heading.text.toString(), url)
                    else Toast.makeText(context, "공유할 원문 주소를 확인할 수 없어요.", Toast.LENGTH_SHORT).show()
                }
            }
            val postUrl = communityUrl(entry)
            if (postUrl != null && !isComment) {
                heading.text = entry.title
                shareUrl = postUrl
                return
            }
            fetchArticle(entry.issueId).addOnCompleteListener {
                if (token !== binding || !dialog.isShowing) return@addOnCompleteListener
                val article = if (it.isSuccessful) it.result else null
                val title = article?.title.orEmpty().ifBlank { entry.title.ifBlank { "뉴스 제목을 확인할 수 없어요." } }
                if (isComment) metadata.text = title else {
                    heading.text = title
                    shareUrl = article?.url
                    NewsPhoto.showArticlePhoto(image, listOfNotNull(article?.image))
                }
            }
        }
    }
}

