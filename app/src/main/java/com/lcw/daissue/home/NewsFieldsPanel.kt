package com.lcw.daissue.home

import androidx.core.view.ViewCompat
import com.lcw.daissue.paletteColor
import com.lcw.daissue.community.CommunityData

import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import com.lcw.daissue.settings.PublisherNames
import android.widget.LinearLayout
import android.widget.TextView
import java.text.Collator
import java.util.Locale
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import com.lcw.daissue.settings.NewsPreferences
import android.content.Context
import android.content.DialogInterface
import androidx.activity.OnBackPressedDispatcher
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.lcw.daissue.DaitssueSurface
import com.lcw.daissue.R
import com.lcw.daissue.databinding.NewsFieldsPanelBinding

internal class NewsFieldsPanel(
    private val context: Context,
    private val binding: NewsFieldsPanelBinding,
    dispatcher: OnBackPressedDispatcher,
    owner: LifecycleOwner,
    private val onApplied: () -> Unit,
    private val onCommunityApplied: () -> Unit
) {
    private val ui = DaitssueSurface(context)
    private var showingSelection = false
    private var communityMode = false
    private val pendingSources = mutableSetOf<String>()
    private val excludedSources = mutableSetOf<String>()
    private var pendingExcluded = mutableSetOf<String>()
    private var pendingIncludedPublishers = mutableSetOf<String>()
    private var pendingBlockedPublishers = mutableSetOf<String>()
    private var publisherExpanded = false
    private var publisherRows: LinearLayout? = null
    private val publisherOrder = Collator.getInstance(Locale.KOREAN)
    private var pendingPaths: MutableSet<String> = mutableSetOf()
    private val catalog = NewsCategoryCatalog.load(context)
    private var expandedMajor: String? = null
    private var expandedGroup: String? = null
    
    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { closeDrawer() }
    }

    init {
        dispatcher.addCallback(owner, backCallback)
        binding.btnCloseDrawer.setOnClickListener { closeDrawer() }
        binding.drawerScrim.setOnClickListener { closeDrawer() }
        binding.btnResetCategories.setOnClickListener { confirmReset() }
        binding.btnApplyCategories.setOnClickListener {
            when {
                showingSelection -> renderMode(showSelection = false)
                communityMode -> {
                    CommunityData.saveSelection(context, pendingSources, excludedSources)
                    closeDrawer()
                    onCommunityApplied()
                }
                else -> saveFilters()
            }
        }
    }

    private fun confirmReset() {
        val dialog = MaterialAlertDialogBuilder(context)
            .setBackground(ui.background(R.color.app_surface, radius = 26))
            .setTitle("MY 이슈 초기화")
            .setMessage("저장한 분야와 언론사 조건을 모두 지울까요?")
            .setNegativeButton("취소", null)
            .setPositiveButton("초기화") { _, _ ->
                pendingPaths.clear()
                pendingExcluded.clear()
                pendingIncludedPublishers.clear()
                pendingBlockedPublishers.clear()
                saveFilters()
            }
            .show()
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE)
            .setTextColor(context.paletteColor(R.color.app_accent_text))
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).apply {
            minimumHeight = dp(48)
            setPadding(dp(18), 0, dp(18), 0)
            backgroundTintList = null
            background = ui.background(R.color.brand_primary, radius = 24, clickable = true)
            setTextColor(context.paletteColor(R.color.brand_on_primary))
        }
    }

    private fun saveFilters() {
        NewsPreferences.saveMyIssueFilters(context, pendingPaths, pendingExcluded,
            pendingIncludedPublishers, pendingBlockedPublishers) { ok ->
            if (!ok) android.widget.Toast.makeText(context, "MY 이슈 설정을 기기에 저장했어요. 계정 동기화는 실패했어요.", android.widget.Toast.LENGTH_SHORT).show()
        }
        closeDrawer()
        onApplied()
    }

    fun toggle(showSelection: Boolean = false, community: Boolean = false) {
        if (backCallback.isEnabled) {
            closeDrawer()
            return
        }
        communityMode = community
        publisherRows = null
        if (communityMode) {
            val selection = CommunityData.selection(context)
            pendingSources.clear()
            pendingSources.addAll(selection.included)
            excludedSources.clear()
            excludedSources.addAll(selection.excluded)
        } else {
            pendingPaths = NewsPreferences.preferredCategories(context).toMutableSet()
            pendingExcluded = NewsPreferences.excludedCategories(context).toMutableSet()
            pendingIncludedPublishers = NewsPreferences.includedPublishers(context).toMutableSet()
            pendingBlockedPublishers = NewsPreferences.blockedPublishers(context).toMutableSet()
            pendingIncludedPublishers.removeAll(pendingBlockedPublishers)
            expandedMajor = pendingPaths.firstOrNull()?.substringBefore('/') ?: "경제"
            expandedGroup = null
        }
        renderMode(showSelection)
        val panel = binding.drawerPanel
        val scrim = binding.drawerScrim
        val panelHeight = ((binding.root.parent as View).height * .88f).toInt().coerceAtLeast(1)
        panel.layoutParams = panel.layoutParams.apply { height = panelHeight }
        panel.animate().cancel()
        scrim.animate().cancel()
        panel.translationY = panelHeight.toFloat()
        scrim.alpha = 0f
        binding.root.visibility = View.VISIBLE
        backCallback.isEnabled = true
        panel.animate().translationY(0f).setDuration(205)
            .setInterpolator(android.view.animation.DecelerateInterpolator(1.25f)).start()
        scrim.animate().alpha(1f).setDuration(170).start()
    }

    private fun renderCommunitySources() {
        val previousY = binding.drawerScroll.scrollY
        val container = binding.drawerSections
        container.removeAllViews()
        CommunityData.sources.forEach { source ->
            addCategoryRow(container, source.label, source.id, 0, false, false, null)
        }
        binding.tvPendingCount.text = "포함 ${pendingSources.size}개 · 제외 ${excludedSources.size}개"
        binding.drawerScroll.scrollTo(0, previousY)
    }

    fun closeDrawer() {
        val current = binding
        if (!backCallback.isEnabled) return
        backCallback.isEnabled = false
        publisherRows = null
        current.drawerPanel.animate().cancel()
        current.drawerScrim.animate().cancel()
        current.drawerScrim.animate().alpha(0f).setDuration(145).start()
        current.drawerPanel.animate().translationY(current.drawerPanel.height.toFloat())
            .setDuration(155).setInterpolator(android.view.animation.AccelerateInterpolator())
            .withEndAction { current.root.visibility = View.GONE }.start()
    }

    private fun renderMode(showSelection: Boolean) {
        showingSelection = showSelection
        binding.tvFieldsTitle.text = when {
            communityMode && showSelection -> "내가 선택한 출처"
            communityMode -> "MY 커뮤니티 출처 설정"
            showSelection -> "내가 선택한 분야"
            else -> "MY 이슈 분야 설정"
        }
        binding.tvFieldsHint.text = when {
            communityMode && showSelection -> "MY 커뮤니티에 적용된 포함·제외 출처예요."
            communityMode -> "MY 커뮤니티에 적용 · 한 번 ✓ 포함 · 두 번 − 제외 · 세 번 해제"
            showSelection -> "MY 이슈에 적용된 포함·제외 항목이에요."
            else -> "MY 이슈에 적용 · 한 번 포함 · 두 번 제외 · 세 번 해제"
        }
        binding.tvPendingCount.visibility = if (showSelection) View.GONE else View.VISIBLE
        binding.btnResetCategories.visibility = if (showSelection || communityMode) View.GONE else View.VISIBLE
        binding.btnApplyCategories.text = if (showSelection) "분야 편집" else "적용하기"
        binding.btnApplyCategories.setIconResource(if (showSelection) R.drawable.nav_fields else 0)
        binding.drawerScroll.scrollTo(0, 0)
        when {
            showSelection -> renderSelection()
            communityMode -> renderCommunitySources()
            else -> renderDrawer()
        }
    }

    private fun renderSelection() {
        val container = binding.drawerSections
        container.removeAllViews()
        if (communityMode) {
            fun sourceNames(ids: Set<String>) = CommunityData.sources.filter { it.id in ids }.map { it.label }.toSet()
            addSelectionSection("포함", sourceNames(pendingSources), emptySet(), R.color.app_accent_text)
            addSelectionSection("제외", sourceNames(excludedSources), emptySet(), R.color.app_muted)
            return
        }
        addSelectionSection("포함", pendingPaths, pendingIncludedPublishers, R.color.app_accent_text)
        addSelectionSection("제외", pendingExcluded, pendingBlockedPublishers, R.color.app_muted)
    }

    private fun addSelectionSection(
        title: String, categories: Set<String>, publishers: Set<String>, color: Int
    ) {
        val names = categories.sorted().map { it.replace("/", " › ") } +
            publishers.sorted().map { "언론사 · $it" }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = ui.background(R.color.app_surface, radius = 16, border = true)
            addView(ui.label("$title ${names.size}개", 14f, color, medium = true).apply {
                ViewCompat.setAccessibilityHeading(this, true)
            })
            for (name in names.ifEmpty { listOf("${title}한 항목이 없어요.") }) {
                addView(ui.label(name, 14f, if (names.isEmpty()) R.color.app_muted else R.color.app_text).apply {
                    setPadding(0, dp(8), 0, 0)
                })
            }
        }
        binding.drawerSections.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(16), dp(12), dp(16), 0)
        })
    }

    private fun renderDrawer() {
        val previousY = binding.drawerScroll.scrollY
        val container = binding.drawerSections
        container.removeAllViews()
        container.addView(drawerText("대분류를 펼쳐 중·소분류를 선택하세요.", 14, muted = true))
        catalog.forEach { major ->
            addCategoryRow(container, major.name, major.path, 0, true,
                expandedMajor == major.path, toggleExpand = {
                expandedMajor = if (expandedMajor == major.path) null else major.path
                expandedGroup = null
                renderDrawer()
            })
            if (expandedMajor == major.path) {
                major.groups.forEach { middle ->
                    addCategoryRow(container, middle.name, middle.path, 1, true,
                        expandedGroup == middle.path, toggleExpand = {
                        expandedGroup = if (expandedGroup == middle.path) null else middle.path
                        renderDrawer()
                    })
                    if (expandedGroup == middle.path) {
                        middle.tags.forEach { small ->
                            addCategoryRow(container, small.name, small.path, 2, false, false, null)
                        }
                    }
                }
            }
        }
        addPublisherSection(container)
        updatePendingCount()
        binding.drawerScroll.post {
            binding.drawerScroll.scrollTo(0, previousY)
        }
    }

    private fun addPublisherSection(container: LinearLayout) {
        publisherRows = null
        addCategoryRow(container, "언론사", "", 0, true, publisherExpanded, toggleExpand = {
            publisherExpanded = !publisherExpanded
            renderDrawer()
        }, selectable = false)
        if (!publisherExpanded) return

        publisherRows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        container.addView(publisherRows)
        renderPublisherRows()
    }

    private fun renderPublisherRows() {
        val rows = publisherRows ?: return
        rows.removeAllViews()
        val names = PublisherNames.defaults.sortedWith(publisherOrder)
        val selected = pendingIncludedPublishers + pendingBlockedPublishers
        val pinned = names.filter { it in selected }

        fun addRows(title: String, names: List<String>) {
            if (names.isEmpty()) return
            rows.addView(drawerText(title, 14, muted = true).apply { ViewCompat.setAccessibilityHeading(this, true) })
            names.forEach { addCategoryRow(rows, it, "publisher:$it", 1, false, false, null) }
        }

        addRows("내가 선택한 언론사", pinned)
        addRows("주요 언론사", names - selected)
    }

    private fun addCategoryRow(
        parent: LinearLayout, name: String, path: String, level: Int,
        expandable: Boolean, expanded: Boolean, toggleExpand: (() -> Unit)?, selectable: Boolean = true
    ) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14 + level * 13), 0, dp(12), 0)
            minimumHeight = dp(if (level == 0) 54 else 49)
            if (level > 0 || expanded) {
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(context.paletteColor(if (expanded) R.color.app_accent_soft else R.color.app_bg))
                }
            }
        }
        val title = TextView(context).apply {
            text = name
            textSize = if (level == 0) 15f else 14f
            setTextColor(ContextCompat.getColor(context, R.color.app_text))
            if (level == 0) setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(11), 0, dp(11))
            setOnClickListener {
                if (expandable) toggleExpand?.invoke() else togglePath(path)
            }
        }
        row.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (expandable) {
            val arrow = TextView(context).apply {
                text = if (expanded) "⌃" else "⌄"
                textSize = 20f
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(context, R.color.app_muted))
                setOnClickListener { toggleExpand?.invoke() }
            }
            row.addView(arrow, LinearLayout.LayoutParams(dp(36), dp(48)))
        }
        if (!selectable) {
            row.addView(View(context), LinearLayout.LayoutParams(dp(46), dp(48)))
            addDrawerRow(parent, row)
            return
        }
        val isPublisher = path.startsWith("publisher:")
        val key = path.removePrefix("publisher:")
        val selected = if (communityMode) pendingSources else if (isPublisher) pendingIncludedPublishers else pendingPaths
        val excluded = if (communityMode) excludedSources else if (isPublisher) pendingBlockedPublishers else pendingExcluded
        val state = when { key in excluded -> 2; key in selected -> 1; else -> 0 }
        val color = when(state) { 1 -> context.paletteColor(R.color.brand_primary); 2 -> Color.rgb(229,83,83); else -> ContextCompat.getColor(context,R.color.app_muted) }
        val box = TextView(context).apply {
            text = when(state) { 1 -> "✓"; 2 -> "−"; else -> "" }
            textSize = 20f; gravity = Gravity.CENTER; setTextColor(color)
            setTypeface(null,Typeface.BOLD)
            background = GradientDrawable().apply { cornerRadius = dp(7).toFloat(); setStroke(dp(1), color); setColor(if (state == 1) context.paletteColor(R.color.app_accent_soft) else Color.TRANSPARENT) }
            contentDescription = "$name ${when(state){1->"포함";2->"제외";else->"미선택"}}"
            setOnClickListener { togglePath(path) }
        }
        val target = android.widget.FrameLayout(context).apply {
            addView(box,android.widget.FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER))
            setOnClickListener { togglePath(path) }
        }
        row.addView(target, LinearLayout.LayoutParams(dp(46),dp(48)))
        addDrawerRow(parent, row)
    }

    private fun addDrawerRow(parent: LinearLayout, row: LinearLayout) {
        parent.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val line = View(context).apply {
            setBackgroundColor(ContextCompat.getColor(context, R.color.app_border))
        }
        parent.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
    }

    private fun togglePath(path: String) {
        val publisher = path.startsWith("publisher:")
        val key = path.removePrefix("publisher:")
        val selected = if (communityMode) pendingSources else if (publisher) pendingIncludedPublishers else pendingPaths
        val excluded = if (communityMode) excludedSources else if (publisher) pendingBlockedPublishers else pendingExcluded
        when { excluded.remove(key) -> Unit; selected.remove(key) -> excluded.add(key); else -> selected.add(key) }
        when {
            communityMode -> renderCommunitySources()
            publisher && publisherRows != null -> {
                renderPublisherRows()
                updatePendingCount()
            }
            else -> renderDrawer()
        }
    }

    private fun drawerText(text: String, padding: Int, muted: Boolean = false): TextView =
        TextView(context).apply {
            this.text = text
            textSize = 12f
            setTextColor(ContextCompat.getColor(context, if (muted) R.color.app_muted else R.color.app_text))
            setPadding(dp(padding), dp(12), dp(padding), dp(12))
        }

    private fun updatePendingCount() {
        binding.tvPendingCount.text = "포함 ${pendingPaths.size + pendingIncludedPublishers.size}개 · 제외 ${pendingExcluded.size + pendingBlockedPublishers.size}개"
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()
}
