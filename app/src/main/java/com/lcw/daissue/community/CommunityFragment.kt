package com.lcw.daissue.community

import com.lcw.daissue.MyApplication
import com.lcw.daissue.ArticleLinks
import com.lcw.daissue.ReadingHistory

import com.lcw.daissue.home.HomeActivity
import com.lcw.daissue.daitssueDialog

import androidx.core.os.bundleOf
import androidx.navigation.fragment.findNavController
import android.graphics.Typeface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.lcw.daissue.R
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source

class CommunityFragment : Fragment() {
    private var list: ListView? = null
    private var status: TextView? = null
    private var snapshot: CommunitySnapshot? = null
    private var fallback: CommunitySnapshot? = null
    private var listener: ListenerRegistration? = null
    private var refreshing = false
    private var connectionGeneration = 0
    private var highlights: CommunityHighlights? = null
    private val postActions = CommunityPostActions()
    private var updateSearchResults: (() -> Unit)? = null
    private var rows: ArrayAdapter<CommunityPost>? = null
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private var sections: LinearLayout? = null
    private var quickSource: String? = null

    private fun column() = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
    private fun label(value: String, size: Float, bold: Boolean = false) = TextView(requireContext()).apply {
        text = value
        textSize = size
        setTextColor(context.getColor(if (bold) R.color.app_title else R.color.app_text))
        typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
        setPadding(dp(12), dp(8), dp(12), dp(8))
    }
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        quickSource = savedInstanceState?.getString("quickSource")
        return column().apply {
            setBackgroundColor(ctx.getColor(R.color.app_bg))
            isFocusableInTouchMode = true
            addView(inflater.inflate(R.layout.community_search_entry, this, false).apply {
                setOnClickListener { showSearch() }
            })
            list = ListView(ctx).apply {
                setPadding(dp(16), dp(8), dp(16), dp(8))
                clipToPadding = false
                divider = null
                sections = column()
                val banner = column()
                highlights = CommunityHighlights(banner, ::showPost)
                addHeaderView(column().apply {
                    addView(banner)
                    addView(sections)
                }, null, false)
                rows = CommunityPostAdapter(ctx, postActions, ::showPost)
                adapter = rows
                setOnItemClickListener { _, _, position, _ ->
                    rows?.getItem((position - headerViewsCount).takeIf { it >= 0 } ?: return@setOnItemClickListener)
                        ?.let(::showPost)
                }
            }
            addView(list, LinearLayout.LayoutParams(-1, 0, 1f))

        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("quickSource", quickSource)
    }

    private fun drawSections(posts: List<CommunityPost>, selectedCount: Int, now: Long) {
        val container = sections ?: return
        status = renderCommunitySections(
            box = container,
            posts = posts,
            selectedCount = selectedCount,
            now = now,
            quickSource = quickSource,
            refreshing = refreshing,
            select = { source ->
                quickSource = source
                render(resetScroll = true)
            },
            openInterests = { (activity as? HomeActivity)?.showCommunityInterests() },
            showTopic = ::showTopic,
            refresh = ::refreshLatest
        )
    }

    private fun showTopic(posts: List<CommunityPost>) {
        val ctx = requireContext()
        val body = column()
        val dialog = daitssueDialog(ctx).setTitle(posts.first().title)
            .setView(android.widget.ScrollView(ctx).apply { addView(body) }).setPositiveButton("닫기", null).create()
        body.addView(label("관련 뉴스", 17f, true))
        val news = column()
        body.addView(news)
        news.addView(label("뉴스 확인 중…", 14f))
        body.addView(label("커뮤니티 글", 17f, true))
        posts.forEach { post -> body.addView(label("${post.source.label}  ›\n${post.title}", 15f).apply {
            setOnClickListener { showPost(post) }
        }) }
        dialog.show()
        val owner = viewLifecycleOwner
        owner.lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onDestroy(owner: androidx.lifecycle.LifecycleOwner) { dialog.dismiss() }
        }.also { observer -> dialog.setOnDismissListener { owner.lifecycle.removeObserver(observer) } })
        MyApplication.db.collection("news_rankings").document("current").get().addOnCompleteListener { task ->
            if (!isAdded || !dialog.isShowing) return@addOnCompleteListener
            news.removeAllViews()
            val items = if (task.isSuccessful) task.result.get("issues") as? List<*> else null
            items.orEmpty().filterIsInstance<Map<*, *>>().forEach { item ->
                val title = item["title"] as? String ?: return@forEach
                val id = item["id"] as? String ?: return@forEach
                if (posts.any { CommunityTopics.related(it.title, title) }) {
                    news.addView(label(title, 15f).apply { setOnClickListener {
                        dialog.dismiss()
                        findNavController().navigate(R.id.detailFragment, bundleOf("issueId" to id))
                    } })
                }
            }
            if (news.childCount == 0) news.addView(label(if (task.isSuccessful) "일치하는 뉴스가 없어요." else "뉴스를 불러오지 못했어요.", 14f))
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        fallback = try { CommunityData.load(requireContext()) } catch (_: Exception) { null }
        snapshot = fallback
        render()
        requireActivity().supportFragmentManager.setFragmentResultListener(SOURCES_APPLIED, viewLifecycleOwner) { _, _ ->
            reloadSources()
        }
    }

    override fun onStart() {
        super.onStart()
        postActions.clearReads()
        connect()
    }

    override fun onStop() {
        connectionGeneration++
        listener?.remove(); listener = null
        refreshing = false
        super.onStop()
    }

    private fun reloadSources() {
        quickSource = MY_COMMUNITY
        render(resetScroll = true)
    }

    private val feed get() = MyApplication.db.collection("community_feed").document("current")

    private fun refreshLatest() {
        if (refreshing) return
        refreshing = true
        render()
        val generation = connectionGeneration
        feed.get(Source.SERVER).addOnCompleteListener { task ->
            if (view == null || generation != connectionGeneration) return@addOnCompleteListener
            refreshing = false
            val latest = if (task.isSuccessful) CommunityData.fromFirestore(task.result) else null
            if (latest == null) {
                Toast.makeText(requireContext(), "최신 게시글을 불러오지 못했어요.", Toast.LENGTH_SHORT).show()
            } else {
                snapshot = latest
            }
            render()
        }
    }

    private fun connect() {
        listener?.remove()
        val generation = ++connectionGeneration
        render()
        listener = feed
            .addSnapshotListener(MetadataChanges.INCLUDE) { doc, error ->
                if (generation != connectionGeneration || view == null || !isAdded) return@addSnapshotListener
                if (error != null) {
                    render()
                    return@addSnapshotListener
                }
                if (doc == null) return@addSnapshotListener
                val data = CommunityData.fromFirestore(doc)
                if (data != null) {
                    snapshot = data
                } else if (!doc.metadata.isFromCache) {
                    snapshot = fallback
                }
                render()
            }
    }

    private fun availableSnapshot(): CommunitySnapshot? {
        val current = snapshot
        return if (current?.live == true && current.posts.isEmpty()) fallback ?: current else current
    }

    private fun showSearch() {
        if (updateSearchResults != null) return
        updateSearchResults = showCommunitySearch(
            requireContext(), viewLifecycleOwner, postActions,
            posts = { availableSnapshot()?.posts.orEmpty() },
            openPost = ::showPost,
            onDismiss = { updateSearchResults = null }
        )
    }

    private fun render(resetScroll: Boolean = false) {
        val target = list ?: return
        val ctx = requireContext()
        val data = availableSnapshot()
        updateSearchResults?.invoke()

        val selection = CommunityData.selection(ctx)
        if (data == null) {
            drawSections(emptyList(), selection.included.size, System.currentTimeMillis() / 1000)
            status?.text = "저장된 게시글 파일을 불러오지 못했습니다."
            highlights?.show(emptyList(), false)
            rows?.clear()
            return
        }
        val all = data.posts
        val tabPosts = when (quickSource) {
            MY_COMMUNITY -> all.filter { selection.accepts(it.source.id) }
            null -> all
            else -> all.filter { it.source.id == quickSource }
        }
        val posts = tabPosts
        val first = target.firstVisiblePosition
        val offset = target.getChildAt(0)?.top ?: 0
        val now = System.currentTimeMillis() / 1000
        highlights?.show(if (data.live) CommunityData.highlights(all) else emptyList(), false)
        drawSections(if (quickSource == MY_COMMUNITY) tabPosts else all, selection.included.size, now)
        val countText = when {
            quickSource == MY_COMMUNITY && selection.included.isEmpty() && selection.excluded.isEmpty() ->
                "출처를 선택하면 여기에서 모아 볼 수 있어요."
            posts.isEmpty() -> "표시할 게시글이 없어요."
            data.live -> "%,d개 게시글".format(posts.size)
            else -> "%,d개 · 저장 기록".format(posts.size)
        }
        status?.text = countText
        rows?.apply {
            setNotifyOnChange(false)
            clear()
            addAll(posts)
            notifyDataSetChanged()
        }
        target.setSelectionFromTop(if (resetScroll) 0 else first.coerceIn(0, posts.size),
            if (resetScroll) 0 else offset)
    }

    private fun showPost(post: CommunityPost) {
        val ctx = requireContext()
        if (ArticleLinks.open(ctx, post.url)) ReadingHistory.remember(ctx, post.title, post.source.label, post.url)
    }

    override fun onDestroyView() {
        list?.onItemClickListener = null
        list?.adapter = null
        connectionGeneration++
        listener?.remove(); listener = null
        highlights?.close()
        highlights = null
        rows = null
        updateSearchResults = null
        sections = null; list = null; status = null; snapshot = null; fallback = null
        super.onDestroyView()
    }

    companion object {
        internal const val SOURCES_APPLIED = "communitySourcesApplied"
    }
}
