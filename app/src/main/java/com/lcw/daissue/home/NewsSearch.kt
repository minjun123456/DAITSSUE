package com.lcw.daissue.home

import android.content.Context
import android.view.View
import androidx.lifecycle.LifecycleOwner
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.lcw.daissue.R
import com.lcw.daissue.paletteColor

internal fun showNewsSearch(
    context: Context,
    viewLifecycleOwner: LifecycleOwner,
    db: FirebaseFirestore,
    currentIssues: () -> List<Issue>,
    parseIssue: (Any?) -> Issue?,
    openIssue: (Issue) -> Unit
) {
    val panel = com.lcw.daissue.SearchPanel(context, "뉴스 검색", "제목 또는 검색어", "news_search")
    val dialog = panel.dialog
    val page = panel.page
    val query = panel.query
    fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()
    val status = android.widget.TextView(context).apply {
        setTextColor(context.getColor(R.color.app_muted))
        setPadding(0, dp(6), 0, dp(8))
    }
    page.addView(status)
    val list = android.widget.ListView(context).apply { divider = null }
    page.addView(list, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
    val archiveButton = android.widget.Button(context, null, android.R.attr.borderlessButtonStyle).apply {
        text = "이전 뉴스도 검색"
        setTextColor(context.paletteColor(R.color.app_accent_text))
    }
    page.addView(archiveButton, page.indexOfChild(list))
    var archivePage: List<Issue> = emptyList()
    var archiveCursor: DocumentSnapshot? = null
    var archiveEnd = false
    var archivePending = false
    var generation = 0
    var terms = emptyList<String>()
    val adapter = object : android.widget.ArrayAdapter<Issue>(context, 0) {
        override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View {
            val issue = getItem(position) ?: return android.view.View(context)
            val card = com.google.android.material.card.MaterialCardView(context).apply {
                radius = dp(18).toFloat()
                cardElevation = 0f
                strokeWidth = dp(1)
                strokeColor = context.getColor(R.color.app_border)
                setCardBackgroundColor(context.getColor(R.color.app_surface))
            }
            val content = android.widget.LinearLayout(context).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(13))
            }
            content.addView(android.widget.TextView(context).apply {
                text = listOf(issue.category, issue.publishers.firstOrNull().orEmpty())
                    .filter { it.isNotBlank() }.joinToString("  ·  ")
                textSize = 12f
                setTextColor(context.paletteColor(R.color.app_accent_text))
            })
            content.addView(android.widget.TextView(context).apply {
                val title = android.text.SpannableString(issue.title)
                for (term in terms) {
                    val start = issue.title.indexOf(term, ignoreCase = true)
                    if (start >= 0) title.setSpan(
                        android.text.style.ForegroundColorSpan(context.paletteColor(R.color.app_accent_text)),
                        start, start + term.length, 0
                    )
                }
                text = title
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                textSize = 17f
                setTextColor(context.getColor(R.color.app_title))
                setLineSpacing(dp(3).toFloat(), 1f)
                setPadding(0, dp(5), 0, 0)
            })
            card.addView(content)
            return android.widget.FrameLayout(context).apply {
                setPadding(0, 0, 0, dp(8))
                addView(card, android.widget.FrameLayout.LayoutParams(-1, -2))
            }
        }
    }
    list.adapter = adapter
    list.setOnItemClickListener { _, _, index, _ ->
        val issue = adapter.getItem(index) ?: return@setOnItemClickListener
        panel.rememberQuery()
        dialog.dismiss()
        openIssue(issue)
    }

    fun update() {
        terms = query.text.toString().trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        archiveButton.visibility = if (terms.isEmpty() || archiveEnd) View.GONE else View.VISIBLE
        archiveButton.isEnabled = !archivePending
        archiveButton.text = when {
            archivePending -> "이전 뉴스 검색 중…"
            archiveCursor != null -> "더 오래된 뉴스 검색"
            else -> "이전 뉴스도 검색"
        }
        val results = if (terms.isEmpty()) emptyList() else (currentIssues() + archivePage).distinctBy { it.id }.filter { issue ->
            val content = listOf(issue.title, issue.description, issue.category, issue.publishers.joinToString(" ")).joinToString(" ")
            terms.all { content.contains(it, ignoreCase = true) }
        }
        val ranked = results.sortedByDescending { issue -> terms.count { issue.title.contains(it, ignoreCase = true) } }
        status.visibility = if (terms.isEmpty() && panel.hasRecentQueries) View.GONE else View.VISIBLE
        status.text = when {
            terms.isEmpty() -> "검색어를 입력해 주세요."
            results.isEmpty() -> "현재 수집된 뉴스에 일치하는 기사가 없어요."
            else -> "검색 결과 ${results.size}건"
        }
        adapter.setNotifyOnChange(false)
        adapter.clear()
        adapter.addAll(ranked)
        adapter.notifyDataSetChanged()
        list.setSelection(0)
    }
    archiveButton.setOnClickListener {
        val currentGeneration = generation
        archivePending = true
        update()
        val archive = db.collection("issues").orderBy("published_at", Query.Direction.DESCENDING)
        (archiveCursor?.let { archive.startAfter(it) } ?: archive).limit(30).get(Source.SERVER)
            .addOnCompleteListener { task ->
                if (!dialog.isShowing || currentGeneration != generation) return@addOnCompleteListener
                archivePending = false
                if (task.isSuccessful) {
                    val docs = task.result.documents
                    archivePage = archivePage + docs.mapNotNull { doc -> parseIssue(doc.data.orEmpty() + ("id" to doc.id)) }
                    archiveCursor = docs.lastOrNull() ?: archiveCursor
                    archiveEnd = docs.size < 30
                }
                update()
                if (!task.isSuccessful) status.text = "이전 뉴스 검색에 실패했어요. 다시 시도해 주세요."
                else if (archiveEnd && list.count == 0) status.text = "검색 결과가 없어요."
            }
    }
    query.addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            generation++
            archivePage = emptyList()
            archiveCursor = null
            archivePending = false
            archiveEnd = false
            update()
        }
        override fun afterTextChanged(s: android.text.Editable?) = Unit
    })
    update()
    panel.show(viewLifecycleOwner)
}
