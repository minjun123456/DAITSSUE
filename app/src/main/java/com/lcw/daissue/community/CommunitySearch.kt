package com.lcw.daissue.community

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.LifecycleOwner
import com.lcw.daissue.DaitssueSurface
import com.lcw.daissue.R
import com.lcw.daissue.SearchPanel
import com.lcw.daissue.paletteColor

internal fun showCommunitySearch(
    ctx: Context,
    owner: LifecycleOwner,
    postActions: CommunityPostActions,
    posts: () -> List<CommunityPost>,
    openPost: (CommunityPost) -> Unit,
    onDismiss: () -> Unit
): () -> Unit {
    val panel = SearchPanel(ctx, "커뮤니티 검색", "제목 또는 검색어", "community_search")
    val ui = DaitssueSurface(ctx)
    val message = TextView(ctx).apply {
        textSize = 13f
        setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8))
        setTextColor(ctx.paletteColor(R.color.app_muted))
    }
    val results = ListView(ctx).apply { divider = null }
    val resultRows = CommunityPostAdapter(ctx, postActions, openPost)
    results.adapter = resultRows
    results.setOnItemClickListener { _, _, position, _ ->
        resultRows.getItem(position)?.let { post ->
            panel.rememberQuery()
            panel.dialog.dismiss()
            openPost(post)
        }
    }
    panel.page.addView(message)
    panel.page.addView(results, LinearLayout.LayoutParams(-1, 0, 1f))
    fun update() {
        val terms = panel.query.text.toString().trim().split(Regex("\\s+")).filter(String::isNotBlank)
        val matching = if (terms.isEmpty()) emptyList() else posts().filter { post ->
            terms.all { term ->
                post.title.contains(term, ignoreCase = true) || post.source.label.contains(term, ignoreCase = true)
            }
        }
        message.visibility = if (terms.isEmpty()) View.GONE else View.VISIBLE
        message.text = if (matching.isEmpty()) "검색 결과가 없어요." else "검색 결과 %,d개".format(matching.size)
        resultRows.setNotifyOnChange(false)
        resultRows.clear()
        resultRows.addAll(matching)
        resultRows.notifyDataSetChanged()
    }
    panel.query.doAfterTextChanged { update() }
    update()
    panel.show(owner, onDismiss)
    return ::update
}
