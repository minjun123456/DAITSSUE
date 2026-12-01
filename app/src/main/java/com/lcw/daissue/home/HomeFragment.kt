package com.lcw.daissue.home

import com.lcw.daissue.MyApplication
import com.lcw.daissue.paletteColor

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.ConcatAdapter
import com.lcw.daissue.databinding.HomeFeedHeaderBinding
import com.lcw.daissue.R
import com.lcw.daissue.databinding.FragmentHomeBinding
import com.lcw.daissue.settings.NewsPreferences

class HomeFragment : Fragment() {
    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private val db = MyApplication.db
    private lateinit var adapter: IssueAdapter
    private lateinit var header: HomeFeedHeaderBinding
    private var featured: FeaturedIssues? = null
    private val previews by lazy { IssuePreviews(db) }
    private var shownIds: List<String> = emptyList()
    private var featuredSource: List<Issue>? = null
    private var cachedLeaders = emptyList<Pair<String, Issue>>()
    private val catalog by lazy { NewsCategoryCatalog.load(requireContext()) }
    private val issueParser by lazy { RankedIssueParser(catalog) }
    private val rankings by lazy { NewsRankingRepository(db, issueParser) }
    private var activeTopic = ""
    private var excludedPaths: Set<String> = emptySet()
    private var includedPublishers: Set<String> = emptySet()
    private var blockedPublishers: Set<String> = emptySet()
    private var myNews = false
    private var maximum = 10
    private var explicitMaximum = false
    private var visibleLimit = 10
    private lateinit var more: android.widget.ImageButton
    private var foldMore = false
    private var footerAfterFold = false

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        myNews = savedInstanceState?.getBoolean("myNews") ?: false
        val display = requireContext().getSharedPreferences("news_display", 0)
        maximum = display.getInt("limit", 10).takeIf { it in listOf(10, 20, 30, 50) } ?: 10
        explicitMaximum = display.contains("limit")
        visibleLimit = savedInstanceState?.getInt("visibleLimit", 10) ?: 10
        val topic = NewsPreferences.homeTopic(requireContext())
        activeTopic = topic.takeIf { path -> catalog.any { it.path == path } }.orEmpty()
        excludedPaths = NewsPreferences.excludedCategories(requireContext())
        includedPublishers = NewsPreferences.includedPublishers(requireContext())
        blockedPublishers = NewsPreferences.blockedPublishers(requireContext())
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val list = binding.root
        list.layoutManager = LinearLayoutManager(requireContext())
        header = HomeFeedHeaderBinding.inflate(layoutInflater, list, false)
        val headerAdapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = 1
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
                object : RecyclerView.ViewHolder(header.root) {}
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
        }
        adapter = IssueAdapter { openIssue(it, useMyIssueFilters = myNews) }
        featured = FeaturedIssues(header) { openIssue(it) }
        val footer = NewsHomeFooter(
            context = requireContext(),
            maximum = { maximum },
            onMaximum = { value ->
                saveMaximum(value)
                visibleLimit = visibleLimit.coerceAtMost(maximum)
                showIssues(force = true)
            },
            onMore = {
                if (foldMore) {
                    visibleLimit = 10
                    footerAfterFold = true
                    showIssues(fold = true)
                } else {
                    footerAfterFold = false
                    if (!explicitMaximum) saveMaximum(20)
                    visibleLimit = (visibleLimit + 10).coerceAtMost(maximum)
                    showIssues(extra = true)
                }
            }
        )
        more = footer.more
        val footerAdapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = 1
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = object : RecyclerView.ViewHolder(footer.view) {}
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
        }
        list.adapter = ConcatAdapter(headerAdapter, adapter, footerAdapter)
        header.viewMyInterests.setOnClickListener { (activity as? HomeActivity)?.showMyInterests() }
        header.homeTagline.text = android.text.SpannableString(header.homeTagline.text).apply {
            val start = indexOf("한눈에.")
            if (start >= 0) setSpan(android.text.style.ForegroundColorSpan(requireContext().paletteColor(R.color.brand_primary)),
                start, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        header.openNewsSearch.setOnClickListener { searchNews() }
        rankings.onChange = ::renderRankingChange
        header.btnRefresh.setOnClickListener { rankings.refresh() }
        showIssues(force = true)
        NewsPreferences.sync(requireContext().applicationContext) {
            if (_binding != null) {
                reloadFilters()
            }
        }
        requireActivity().supportFragmentManager.setFragmentResultListener("interestsChanged", viewLifecycleOwner) { _, _ -> showIssues(force = true) }
    }

    private fun openIssue(issue: Issue, useMyIssueFilters: Boolean = false) {
        val nav = findNavController()
        if (nav.currentDestination?.id != R.id.homeFragment) return
        nav.navigate(R.id.detailFragment, bundleOf(
            "issueId" to issue.id, "title" to issue.title, "category" to issue.category, "excerpt" to issue.description,
            "useMyIssueFilters" to useMyIssueFilters
        ))
    }

    override fun onStart() {
        super.onStart()
        rankings.start()
    }

    override fun onStop() {
        rankings.stop()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null && rankings.isLoaded) showIssues(force = true)
    }

    private fun saveMaximum(value: Int) {
        maximum = value
        explicitMaximum = true
        requireContext().getSharedPreferences("news_display", 0).edit().putInt("limit", value).apply()
    }

    private fun renderRankingChange(change: NewsRankingRepository.Change) {
        header.progressBar.visibility = if (rankings.refreshing) View.VISIBLE else View.GONE
        val message = change.error
        if (message != null) showRankingError(message)
        else if (change.render) showIssues(force = change.force, manual = change.manual)
    }

    private fun showRankingError(message: String) {
        header.tvStatus.visibility = View.VISIBLE
        header.tvStatus.text = message
        if (!rankings.isLoaded) {
            header.tvEmpty.text = "뉴스를 불러올 수 없어요.\n새로고침을 다시 눌러주세요."
            header.tvEmpty.visibility = View.VISIBLE
        }
    }

    fun searchNews() {
        showNewsSearch(requireContext(), viewLifecycleOwner, db, { rankings.issues }, issueParser::parse) { issue ->
            openIssue(issue)
        }
    }

    private fun showIssues(force: Boolean = false, manual: Boolean = false, extra: Boolean = false, fold: Boolean = false) {
        if (_binding == null) return
        val interests = NewsPreferences.preferredCategories(requireContext())
        val hasMyIssueFilters = interests.isNotEmpty() || excludedPaths.isNotEmpty() ||
            includedPublishers.isNotEmpty() || blockedPublishers.isNotEmpty()
        fun ranked(issues: List<Issue>, limit: Int): List<Issue> {
            if (myNews && !hasMyIssueFilters) return emptyList()
            val categoryIssues = if (myNews || activeTopic.isEmpty()) issues else issues.filter { it.category == activeTopic }
            return IssueFilter.apply(categoryIssues, if (myNews) interests else emptySet(),
                if (myNews) excludedPaths else emptySet(),
                if (myNews) includedPublishers else emptySet(),
                if (myNews) blockedPublishers else emptySet(), limit)
        }
        val current = ranked(rankings.issues, Int.MAX_VALUE)
        val cap = if (explicitMaximum) maximum else 20
        val availableCount = minOf(current.size, cap)
        val canExpand = rankings.isLoaded && visibleLimit < availableCount
        foldMore = rankings.isLoaded && !canExpand && availableCount > 10 && visibleLimit > 10
        more.visibility = if (canExpand || foldMore) View.VISIBLE else View.GONE
        more.setImageResource(if (foldMore) R.drawable.feed_up else R.drawable.feed_down)
        more.contentDescription = if (foldMore) "추가 뉴스 접기" else "뉴스 더보기"
        updateNewsHomeCategories(header, catalog, interests + excludedPaths, myNews, activeTopic) { path ->
            myNews = path == MY_ISSUES_TAB
            visibleLimit = 10
            if (!myNews) {
                activeTopic = path
                NewsPreferences.saveHomeTopic(requireContext(), path)
            }
            showIssues(force = true)
        }
        val previous = rankings.previousIssues?.let { ranked(it, 50) }
        val priorRanks = previous?.mapIndexed { index, issue -> issue.id to index }?.toMap()
        val filtered = current.take(visibleLimit.coerceAtMost(maximum)).mapIndexed { index, issue ->
            val old = priorRanks?.let { it[issue.id] ?: -1 }
            val movement = when {
                old == null -> "—"
                old == -1 -> "NEW"
                old > index -> "▲${old-index}"
                old < index -> "▼${index-old}"
                else -> "—"
            }
            issue.copy(movement=movement)
        }
        val ids = filtered.map { it.id }
        val changed = force || ids != shownIds
        shownIds = ids
        renderFeed(filtered)
        val screen = _binding
        if (!fold) {
            previews.load((featuredLeaders().map { it.second } + filtered).distinctBy { it.id }, force = manual,
                onLoaded = { if (_binding === screen) renderFeed(visibleIssues) },
                onFinished = { success ->
                    if (extra && !success && screen != null && _binding === screen) {
                        android.widget.Toast.makeText(screen.root.context,
                            "일부 기사 정보를 불러오지 못했어요.", android.widget.Toast.LENGTH_SHORT).show()
                    }
                })
        }
        val heading = if (myNews) "MY 이슈" else activeTopic.ifEmpty { "분야별" }
        header.tvTopTen.text = "$heading TOP 10"
        header.tvStatus.text = when {
            !rankings.isLoaded -> "뉴스를 불러오는 중..."
            rankings.usesFallback -> "이전 뉴스 목록 · ${filtered.size}건"
            manual && !changed -> "이미 최신 이슈입니다."
            else -> ""
        }
        header.tvStatus.visibility = if (header.tvStatus.text.isEmpty()) View.GONE else View.VISIBLE
        header.tvEmpty.text = when {
            myNews && !hasMyIssueFilters -> "관심 분야를 선택하면 여기에서 모아 볼 수 있어요."
            !rankings.isLoaded -> "뉴스를 불러오는 중..."
            rankings.issues.isEmpty() -> "아직 표시할 뉴스가 없어요. 잠시 뒤 새로고침해 주세요."
            else -> "선택한 분야에 해당하는 뉴스가 없어요.\n다른 카테고리를 선택해 보세요."
        }
        header.tvEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private var visibleIssues = emptyList<Issue>()

    private fun renderFeed(issues: List<Issue>) {
        visibleIssues = issues
        val details = issues.mapNotNull { issue ->
            previews.get(issue, if (myNews) includedPublishers else emptySet(),
                if (myNews) blockedPublishers else emptySet())?.let { issue.id to it }
        }.toMap()
        val screen = _binding
        adapter.updateItems(issues, details) {
            if (footerAfterFold && _binding === screen && issues.size <= 10) {
                footerAfterFold = false
                screen?.root?.let { list ->
                    list.stopScroll()
                    list.scrollToPosition(issues.size + 1)
                }
            }
        }
        val leaders = featuredLeaders()
        featured?.show(leaders.map { (category, issue) ->
            Triple(category, issue, previews.get(issue, emptySet(), emptySet()))
        })
    }

    private fun featuredLeaders(): List<Pair<String, Issue>> {
        val issues = rankings.issues
        if (featuredSource !== issues) {
            val ranked = IssueFilter.apply(issues, emptySet(), emptySet(), emptySet(), emptySet(), limit = Int.MAX_VALUE)
            cachedLeaders = catalog.mapNotNull { category ->
                ranked.firstOrNull { it.category == category.path }?.let { category.name to it }
            }
            featuredSource = issues
        }
        return cachedLeaders
    }

    fun reloadFilters() {
        if (_binding == null) return
        excludedPaths = NewsPreferences.excludedCategories(requireContext())
        includedPublishers = NewsPreferences.includedPublishers(requireContext())
        blockedPublishers = NewsPreferences.blockedPublishers(requireContext())
        showIssues(force = true)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("myNews", myNews)
        outState.putInt("visibleLimit", visibleLimit)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroyView() {
        rankings.detach()
        featured?.close()
        featured = null
        binding.root.adapter = null
        footerAfterFold = false
        _binding = null
        super.onDestroyView()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
