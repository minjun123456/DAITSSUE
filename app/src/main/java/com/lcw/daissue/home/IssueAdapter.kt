package com.lcw.daissue.home

import com.lcw.daissue.ArticleLinks
import com.lcw.daissue.relativeTime

import com.lcw.daissue.paletteColor

import android.graphics.Color
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import com.lcw.daissue.DaitssueSurface
import android.view.ViewGroup
import android.widget.Toast
import androidx.collection.LruCache
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.QuerySnapshot
import androidx.recyclerview.widget.RecyclerView
import com.lcw.daissue.R
import com.lcw.daissue.databinding.ItemIssueBinding
import com.lcw.daissue.social.SocialStore

internal class IssueAdapter(private val onItemClick: (Issue) -> Unit) :
    ListAdapter<IssueAdapter.Row, IssueAdapter.IssueViewHolder>(object : DiffUtil.ItemCallback<Row>() {
        override fun areItemsTheSame(oldItem: Row, newItem: Row) = oldItem.issue.id == newItem.issue.id
        override fun areContentsTheSame(oldItem: Row, newItem: Row) = oldItem == newItem
        override fun getChangePayload(oldItem: Row, newItem: Row): Any? =
            if (oldItem.issue.title == newItem.issue.title) newItem else null
    }) {
    data class Row(val issue: Issue, val position: Int, val preview: IssuePreview?, val endsList: Boolean)
    class IssueViewHolder(val binding: ItemIssueBinding) : RecyclerView.ViewHolder(binding.root) { var generation = 0 }

    private data class Read<T>(val time: Long, val task: Task<T>)
    private val likeReads = LruCache<String, Read<QuerySnapshot>>(75)
    private val scrapReads = LruCache<Pair<String, String>, Read<DocumentSnapshot>>(75)

    private fun <K : Any, T> activityRead(cache: LruCache<K, Read<T>>, key: K,
        fetch: () -> Task<T>): Task<T> {
        val now = SystemClock.elapsedRealtime()
        cache.get(key)?.let { read ->
            if (!read.task.isComplete || (read.task.isSuccessful && now - read.time < 60_000)) return read.task
        }
        return fetch().also { cache.put(key, Read(now, it)) }
    }

    fun updateItems(items: List<Issue>, previews: Map<String, IssuePreview> = emptyMap(), onCommitted: () -> Unit = {}) {
        submitList(items.mapIndexed { position, issue ->
            Row(issue, position, previews[issue.id], position == items.lastIndex)
        }, onCommitted)
    }
    override fun onCreateViewHolder(parent:ViewGroup,viewType:Int)=IssueViewHolder(ItemIssueBinding.inflate(LayoutInflater.from(parent.context),parent,false))
    override fun onBindViewHolder(holder: IssueViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) onBindViewHolder(holder, position) else bindHeadline(holder, getItem(position))
    }

    private fun bindHeadline(holder: IssueViewHolder, row: Row) {
        val issue = row.issue
        val ctx = holder.itemView.context
        with(holder.binding) {
            NewsPhoto.clearThumbnail(photo)
            val fallback = row.preview?.fallback
            if (fallback == null) NewsPhoto.showArticlePhoto(photo, listOfNotNull(row.preview?.imageUrl), hideUntilReady = true)
            else NewsPhoto.bind(photo, issue.id, issue.title, fallback)
            photo.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            tvRank.text = (row.position + 1).toString()
            val rising = issue.movement.startsWith("▲")
            val falling = issue.movement.startsWith("▼")
            if (rising || falling) {
                val direction = if (rising) "상승" else "하락"
                val places = issue.movement.drop(1)
                val arrow = if (rising) "↑" else "↓"
                tvMovement.text = android.text.SpannableString("$arrow $places").apply {
                    setSpan(android.text.style.RelativeSizeSpan(1.5f), 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                tvMovement.contentDescription = "순위 ${places}계단 $direction"
                tvMovement.setTextColor(if (rising) Color.rgb(212, 48, 72) else Color.rgb(47, 111, 213))
            } else {
                tvMovement.text = issue.movement
                tvMovement.contentDescription = if (issue.movement == "NEW") "새로 진입" else "순위 변동 없음"
                tvMovement.setTextColor(ctx.paletteColor(
                    if (issue.movement == "NEW") R.color.brand_primary else R.color.app_muted))
            }
            tvMovement.visibility = if (issue.movement == "—") View.GONE else View.VISIBLE
            tvCategory.text = listOfNotNull(issue.category.takeIf(String::isNotBlank),
                row.preview?.publishedAt?.takeIf { it > 0 }?.let { relativeTime(it) }).joinToString("  ·  ")
            tvTitle.text = issue.title
            val ui = DaitssueSurface(ctx)
            tvRank.background = ui.background(R.color.app_accent_soft, 10)
            rowDivider.visibility = if (row.endsList) View.INVISIBLE else View.VISIBLE
            root.background = android.graphics.drawable.GradientDrawable().apply {
                val top = if (row.position == 0) ui.dp(16).toFloat() else 0f
                val bottom = if (row.endsList) ui.dp(16).toFloat() else 0f
                cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
                setColor(ctx.getColor(R.color.app_surface))
            }
            root.setOnClickListener { onItemClick(issue) }
            btnShare.setOnClickListener {
                val link = row.preview?.shareUrl
                if (link != null) ArticleLinks.share(ctx, issue.title, link)
                else Toast.makeText(ctx, "공유할 원문 주소를 확인할 수 없어요.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onBindViewHolder(holder: IssueViewHolder, position: Int){
        val row = getItem(position)
        val issue = row.issue
        val generation = ++holder.generation
        val ctx = holder.itemView.context
        fun valid() = holder.generation == generation
        fun toast(s: String) = Toast.makeText(ctx,s,Toast.LENGTH_SHORT).show()
        bindHeadline(holder, row)
        with(holder.binding) {
            btnLike.text="—";btnLike.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.feed_heart_outline, 0, 0, 0);btnLike.contentDescription="좋아요";btnScrap.setImageResource(R.drawable.feed_save);btnScrap.contentDescription="스크랩";btnLike.isEnabled=true;btnScrap.isEnabled=true
            fun refreshLike() {
                activityRead(likeReads, issue.id) { SocialStore.likes(issue.id).get() }.addOnSuccessListener { result ->
                    if (valid()) {
                        val liked = result.documents.any { it.getString("uid") == SocialStore.uid() }
                        val icon = if (liked) R.drawable.feed_heart_liked else R.drawable.feed_heart_outline
                        btnLike.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
                        btnLike.text = result.size().toString()
                        btnLike.contentDescription = "${if (liked) "좋아요 취소" else "좋아요"} ${result.size()}개"
                    }
                }
            }
            fun setSaved(saved: Boolean) {
                btnScrap.setImageResource(if (saved) R.drawable.feed_saved else R.drawable.feed_save)
                btnScrap.contentDescription = if (saved) "스크랩 취소" else "스크랩"
            }
            fun refreshScrap() {
                val user = SocialStore.uid() ?: return
                activityRead(scrapReads, user to issue.id) { SocialStore.scrapRef(user, issue.id).get() }
                    .addOnSuccessListener { if (valid() && SocialStore.uid() == user) setSaved(it.exists()) }
            }
            refreshLike()
            refreshScrap()
            btnLike.setOnClickListener {
                val user = SocialStore.uid()
                if (user == null) {
                    toast("로그인 후 이용하세요.")
                    return@setOnClickListener
                }
                btnLike.isEnabled = false
                SocialStore.toggleLike(issue.id, user).addOnCompleteListener { result ->
                    if (result.isSuccessful) likeReads.remove(issue.id)
                    if (valid()) {
                        btnLike.isEnabled = true
                        if (result.isSuccessful) refreshLike() else toast("좋아요 저장 실패")
                    }
                }
            }
            btnScrap.setOnClickListener {
                val user = SocialStore.uid()
                if (user == null) {
                    toast("로그인 후 이용하세요.")
                    return@setOnClickListener
                }
                btnScrap.isEnabled = false
                SocialStore.toggleScrap(issue.id, user, issue.title).addOnCompleteListener { result ->
                    if (result.isSuccessful) scrapReads.remove(user to issue.id)
                    if (valid()) {
                        btnScrap.isEnabled = true
                        if (result.isSuccessful) setSaved(result.result)
                    }
                    if (SocialStore.uid() == user) {
                        toast(com.lcw.daissue.social.scrapMessage(result))
                    }
                }
            }
        }
    }
    override fun onViewRecycled(holder: IssueViewHolder) {
        holder.generation++
        NewsPhoto.clearThumbnail(holder.binding.photo)
        super.onViewRecycled(holder)
    }
}
