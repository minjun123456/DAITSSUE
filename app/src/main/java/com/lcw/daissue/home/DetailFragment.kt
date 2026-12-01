package com.lcw.daissue.home

import com.lcw.daissue.MyApplication
import com.lcw.daissue.ArticleLinks
import com.lcw.daissue.ReadingHistory

import androidx.core.view.doOnPreDraw
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.lcw.daissue.DaitssueSurface
import com.lcw.daissue.paletteColor
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.lcw.daissue.R
import com.lcw.daissue.databinding.FragmentDetailBinding
import com.lcw.daissue.settings.NewsPreferences

class DetailFragment : Fragment() {

    private var _binding: FragmentDetailBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val issueId = arguments?.getString("issueId")
        if (issueId.isNullOrBlank()) {
            binding.tvDetailBody.text = "뉴스 정보를 찾을 수 없습니다."
            return
        }
        binding.tvDetailTitle.text = arguments?.getString("title").orEmpty()
        binding.tvDetailCategory.text = arguments?.getString("category").orEmpty()
        binding.tvDetailBody.text = "기사 본문을 불러오는 중…"
        view.isFocusableInTouchMode = true
        view.requestFocus()
        val ui = DaitssueSurface(requireContext())
        val dp = ui::dp
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { root, insets ->
            val bottom = insets.getInsets(WindowInsetsCompat.Type.ime() or WindowInsetsCompat.Type.navigationBars()).bottom
            root.setPadding(root.paddingLeft, root.paddingTop, root.paddingRight, bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
        fun iconButton(icon: Int, label: String) = android.widget.ImageButton(
            requireContext(), null, android.R.attr.borderlessButtonStyle
        ).apply {
            setImageResource(icon)
            contentDescription = label
            minimumHeight = (48 * resources.displayMetrics.density).toInt()
        }
        val commentButton = iconButton(R.drawable.feed_comment, "댓글").apply {
            setOnClickListener {
                val section = binding.issueComments
                binding.detailScroll.smoothScrollTo(0, section.top)
                binding.commentComposer.visibility = View.VISIBLE
            }
        }
        val parent = binding.tvDetailTitle.parent as LinearLayout
        val actions = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL }
        val like = iconButton(R.drawable.feed_heart_outline, "좋아요")
        val scrap = iconButton(R.drawable.feed_save, "스크랩").apply { isEnabled = false }
        fun setSaved(saved: Boolean) {
            scrap.setImageResource(if (saved) R.drawable.feed_saved else R.drawable.feed_save)
            scrap.contentDescription = if (saved) "스크랩 취소" else "스크랩"
        }
        val share = iconButton(R.drawable.activity_share, "공유").apply { isEnabled = false }
        val likeCount = ui.label("", 12f, R.color.app_accent_text)
        val commentCount = ui.label("", 12f, R.color.app_accent_text)
        fun divider() = View(requireContext()).apply {
            setBackgroundColor(requireContext().paletteColor(R.color.app_border))
        }
        actions.gravity = android.view.Gravity.CENTER_VERTICAL
        for ((button, count) in listOf(like to likeCount, scrap to null, commentButton to commentCount, share to null)) {
            if (actions.childCount > 0) actions.addView(divider(), LinearLayout.LayoutParams(dp(1), dp(22)))
            val cell = LinearLayout(requireContext()).apply {
                gravity = android.view.Gravity.CENTER
                orientation = LinearLayout.HORIZONTAL
                addView(button, LinearLayout.LayoutParams(dp(42), dp(48)))
                if (count != null) addView(count)
                setOnClickListener { if (button.isEnabled) button.performClick() }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            actions.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val actionPanel = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            addView(divider(), LinearLayout.LayoutParams(-1, dp(1)))
            addView(actions, LinearLayout.LayoutParams(-1, -2))
            addView(divider(), LinearLayout.LayoutParams(-1, dp(1)))
        }
        parent.addView(actionPanel, parent.indexOfChild(binding.tvArticleCount) + 1,
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        fun toast(message:String) { context?.let { Toast.makeText(it,message,Toast.LENGTH_SHORT).show() } }
        fun refreshLike() {
            com.lcw.daissue.social.SocialStore.likes(issueId).get().addOnSuccessListener { q ->
                if (_binding?.root === view) {
                    likeCount.text = q.size().toString()
                    val liked = q.documents.any { it.getString("uid") == com.lcw.daissue.social.SocialStore.uid() }
                    like.setImageResource(if (liked) R.drawable.feed_heart_liked else R.drawable.feed_heart_outline)
                    like.contentDescription = "${if (liked) "좋아요 취소" else "좋아요"} ${q.size()}개"
                }
            }
        }
        fun refreshScrap() {
            val uid = com.lcw.daissue.social.SocialStore.uid() ?: return
            com.lcw.daissue.social.SocialStore.scrapRef(uid,issueId).get().addOnSuccessListener { if (_binding != null) setSaved(it.exists()) }
        }
        like.setOnClickListener {
            val uid=com.lcw.daissue.social.SocialStore.uid()
            if(uid==null) { toast("로그인 후 이용하세요.");return@setOnClickListener }
            like.isEnabled=false
            com.lcw.daissue.social.SocialStore.toggleLike(issueId,uid).addOnCompleteListener { like.isEnabled=true;if(it.isSuccessful)refreshLike() else toast("좋아요 저장 실패") }
        }
        scrap.setOnClickListener {
            val uid=com.lcw.daissue.social.SocialStore.uid()
            if(uid==null) { toast("로그인 후 이용하세요.");return@setOnClickListener }
            scrap.isEnabled=false
            val screen = binding
            com.lcw.daissue.social.SocialStore.toggleScrap(issueId,uid,screen.tvDetailTitle.text.toString()).addOnCompleteListener {
                if (_binding !== screen) return@addOnCompleteListener
                scrap.isEnabled = true
                if (it.isSuccessful) setSaved(it.result)
                val message = com.lcw.daissue.social.scrapMessage(it)
                com.google.android.material.snackbar.Snackbar.make(screen.root, message,
                    com.google.android.material.snackbar.Snackbar.LENGTH_SHORT).show()
            }
        }
        refreshLike();refreshScrap()
        val requestedScreen = binding
        val targetComment = arguments?.getString("commentId")
        val scroll = requestedScreen.detailScroll
        var jumpRequested = false
        var jumpScheduled = false
        fun jumpToComment() {
            if (!jumpRequested || jumpScheduled) return
            jumpScheduled = true
            scroll.doOnPreDraw {
                scroll.post {
                    jumpScheduled = false
                    if (_binding !== requestedScreen || !jumpRequested) return@post
                    val target = targetComment?.let { requestedScreen.issueComments.findViewWithTag<View>(it) }
                        ?: requestedScreen.issueComments
                    val bounds = android.graphics.Rect(0, 0, target.width, target.height)
                    scroll.offsetDescendantRectToMyCoords(target, bounds)
                    scroll.scrollTo(0, bounds.top)
                }
            }
        }
        if (targetComment != null) {
            requestedScreen.issueComments.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> jumpToComment() }
            scroll.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE) {
                    jumpRequested = false
                }
                false
            }
        }
        com.lcw.daissue.social.IssueComments.attach(binding.issueComments, binding.commentComposer, viewLifecycleOwner, issueId,
            jumpTo = targetComment, onTargetReady = {
                jumpRequested = true
                jumpToComment()
            }) { count ->
            commentCount.text = count.toString()
            commentButton.contentDescription = "댓글 ${count}개"
        }
        MyApplication.db.collection("issues").document(issueId).get()
            .addOnSuccessListener { doc ->
                if (_binding !== requestedScreen) return@addOnSuccessListener
                if (!doc.exists()) {
                    binding.tvDetailBody.text = "삭제되었거나 존재하지 않는 이슈입니다."
                    return@addOnSuccessListener
                }
                binding.tvDetailCategory.text = doc.getString("category") ?: "기타"
                scrap.isEnabled=true
                val raw = doc.get("articles") as? List<*> ?: emptyList<Any>()
                val useMyIssueFilters = arguments?.getBoolean("useMyIssueFilters") == true
                val blocked = if (useMyIssueFilters) NewsPreferences.blockedPublishers(requireContext()) else emptySet()
                val included = if (useMyIssueFilters) NewsPreferences.includedPublishers(requireContext()) else emptySet()
                val articles = raw.filter { item ->
                    val publisher = (item as? Map<*, *>)?.get("publisher")?.toString().orEmpty()
                    !com.lcw.daissue.settings.PublisherNames.matches(publisher,blocked) && (included.isEmpty() || com.lcw.daissue.settings.PublisherNames.matches(publisher,included))
                }
                val articleMaps = articles.filterIsInstance<Map<*, *>>()
                val editions = NewsPhoto.sourcesForTitle(articleMaps, doc.getString("title").orEmpty())
                val candidates = editions.flatMap { article ->
                    listOf("verified_url", "originallink", "url", "link").mapNotNull { article[it] as? String }
                        .filter { Uri.parse(it).scheme in setOf("https", "http") }
                        .map { article to it }
                }.sortedBy { Uri.parse(it.second).host == "news.google.com" }
                    .distinctBy { it.second }.take(4)
                val screen = binding
                val loading = "기사 본문을 불러오는 중…"
                val issueTitle = doc.getString("title") ?: "제목 없음"
                var link = ""
                var excerpt = ""
                val cacheTitle = editions.firstOrNull()?.get("title")?.toString().orEmpty()
                var knownPhotos = listOfNotNull(editions.firstOrNull()?.get("image_url") as? String).filter { it.startsWith("https://") }
                fun selectSource(candidate: Pair<Map<*, *>, String>?) {
                    val item = candidate?.first
                    val source = candidate?.second.orEmpty()
                    link = if (source.startsWith("http://")) "https://" + source.removePrefix("http://") else source
                    excerpt = (item?.get("description") as? String).orEmpty()
                    screen.tvDetailTitle.text = cacheTitle.ifBlank { issueTitle }
                    val date = ((item?.get("published_at") ?: doc.get("published_at")) as? com.google.firebase.Timestamp)?.toDate()
                    val stamp = date?.let { android.text.format.DateFormat.format("yyyy.MM.dd HH:mm", it).toString() }
                    screen.tvArticleCount.text = listOfNotNull(item?.get("publisher") as? String, stamp).joinToString("  ·  ")
                    share.isEnabled = link.isNotBlank()
                    share.setOnClickListener { ArticleLinks.share(screen.root.context, screen.tvDetailTitle.text.toString(), link) }
                    screen.btnOpenOriginal.visibility = if (link.isNotBlank()) View.VISIBLE else View.GONE
                    screen.btnOpenOriginal.setOnClickListener { ArticleLinks.open(requireContext(), link) }
                }
                fun complete(text: String): Boolean {
                    val trimmed = text.trim()
                    return trimmed.isNotBlank() && !trimmed.endsWith("…") && !trimmed.endsWith("...") &&
                        trimmed != excerpt.trim() && !trimmed.equals("Access Denied", true)
                }
                fun render(page: NewsPhoto.ArticlePage?) {
                    if (_binding !== screen) return
                    screen.tvDetailBody.text = page?.body?.takeIf { it.isNotBlank() } ?: loading
                    screen.tvDetailBody.visibility = View.VISIBLE
                    bindExpandableBody(screen) { _binding === screen }
                    if (!page?.photos.isNullOrEmpty()) knownPhotos = page!!.photos
                    val photos = knownPhotos
                    NewsPhoto.rememberPhoto(issueId, cacheTitle, photos)
                    if (page != null && (cacheTitle.endsWith("…") || cacheTitle.endsWith("..."))) screen.tvDetailTitle.text = page.headline
                    fun retryImage() {
                        if (_binding !== screen || page == null) return
                        screen.btnRetryArticle.text = "기사 사진 다시 불러오기"
                        screen.btnRetryArticle.visibility = View.VISIBLE
                        screen.btnRetryArticle.setOnClickListener {
                            screen.btnRetryArticle.visibility = View.GONE
                            if (photos.isEmpty()) {
                                NewsPhoto.loadArticle(listOf(link), cacheTitle) { refreshed ->
                                    if (_binding === screen) render(refreshed ?: page)
                                }
                            } else NewsPhoto.showArticlePhoto(screen.detailPhoto, photos, fitImage = true, onFailure = ::retryImage)
                        }
                    }
                    NewsPhoto.showArticlePhoto(screen.detailPhoto, photos, fitImage = true, onFailure = ::retryImage)
                    if (photos.isEmpty() && page?.imageStatus == NewsPhoto.ImageStatus.UNRESOLVED) retryImage()
                    jumpToComment()
                }
                fun trySource(index: Int) {
                    if (_binding !== screen) return
                    val routes = candidates.filter { Uri.parse(it.second).host != "news.google.com" }
                    val item = routes.getOrNull(index)
                    if (item == null) {
                        selectSource(candidates.firstOrNull())
                        render(null)
                        if (link.isNotBlank()) {
                            val original = link
                            screen.btnOpenOriginal.setOnClickListener { ArticleLinks.open(requireContext(), original) }
                        }
                        screen.tvDetailBody.text = listOf(excerpt.takeIf { it.isNotBlank() }?.let { "기사 발췌\n$it" }.orEmpty(), if (link.isBlank()) "이 기사에 읽을 수 있는 원문 주소가 없어요." else "기사 본문을 불러오지 못했어요. 원문 더보기에서 확인해 주세요.")
                            .filter { it.isNotBlank() }.joinToString("\n\n")
                        bindExpandableBody(screen) { _binding === screen }
                        screen.btnRetryArticle.visibility = if (link.isNotBlank()) View.VISIBLE else View.GONE
                        screen.btnRetryArticle.text = "본문 다시 불러오기"
                        screen.btnRetryArticle.setOnClickListener { trySource(0) }
                        return
                    }
                    selectSource(item)
                    render(null)
                    screen.btnRetryArticle.visibility = View.GONE
                    val source = link
                    val fallback = { trySource(index + 1) }
                    NewsPhoto.loadArticle(listOf(source), screen.tvDetailTitle.text.toString()) { page ->
                        if (_binding === screen) {
                            if (complete(page?.body.orEmpty())) render(page)
                            else {
                                if (!page?.photos.isNullOrEmpty()) knownPhotos = page!!.photos
                                fallback()
                            }
                        }
                    }
                }
                val stored = editions.firstOrNull()
                val storedText = stored?.get("verified_body") as? String
                val verifiedUrl = stored?.get("verified_url") as? String
                if (!storedText.isNullOrBlank() && !verifiedUrl.isNullOrBlank()) {
                    selectSource(stored to verifiedUrl)
                    screen.tvDetailBody.text = storedText
                    screen.tvDetailBody.visibility = View.VISIBLE
                    bindExpandableBody(screen) { _binding === screen }
                    NewsPhoto.showArticlePhoto(screen.detailPhoto, knownPhotos, fitImage = true)
                    jumpToComment()
                } else trySource(0)
                ReadingHistory.remember(requireContext(), screen.tvDetailTitle.text.toString(), screen.tvDetailCategory.text.toString(), issueId, true, knownPhotos.firstOrNull().orEmpty())
            }
            .addOnFailureListener { error ->
                if (_binding == null) return@addOnFailureListener
                binding.tvDetailBody.text = "뉴스를 불러오지 못했어요. 인터넷 연결을 확인해 주세요."
                Toast.makeText(requireContext(), error.localizedMessage ?: "뉴스 연결 실패", Toast.LENGTH_SHORT).show()
            }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
