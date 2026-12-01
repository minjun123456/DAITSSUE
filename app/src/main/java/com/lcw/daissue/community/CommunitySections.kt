package com.lcw.daissue.community

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.lcw.daissue.DaitssueSurface
import com.lcw.daissue.R
import com.lcw.daissue.home.newsCategoryChip
import com.lcw.daissue.paletteColor

internal const val MY_COMMUNITY = "my_community"

internal fun renderCommunitySections(
    box: LinearLayout,
    posts: List<CommunityPost>,
    selectedCount: Int,
    now: Long,
    quickSource: String?,
    refreshing: Boolean,
    select: (String?) -> Unit,
    openInterests: () -> Unit,
    showTopic: (List<CommunityPost>) -> Unit,
    refresh: () -> Unit
): TextView {
    val ctx = box.context
    fun dp(value: Int) = (value * ctx.resources.displayMetrics.density).toInt()
    fun column() = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    fun label(value: String, size: Float, bold: Boolean = false) = TextView(ctx).apply {
        text = value
        textSize = size
        setTextColor(ctx.getColor(if (bold) R.color.app_title else R.color.app_text))
        typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
        setPadding(dp(12), dp(8), dp(12), dp(8))
    }
    fun pill(color: Int) = GradientDrawable().apply {
        setColor(ctx.getColor(color))
        cornerRadius = dp(12).toFloat()
    }

    box.removeAllViews()
    box.setPadding(0, dp(2), 0, dp(4))

    val ui = DaitssueSurface(ctx)
    val topics = CommunityTopics.group(posts, now)
    if (topics.isNotEmpty()) box.addView(label("여러 커뮤니티에서 화제", 20f, true))
    for (topic in topics) {
        val sources = topic.map { it.source.label }.distinct()
        box.addView(column().apply {
            background = pill(R.color.app_accent_soft)
            addView(label(topic.first().title, 16f, true))
            addView(label("${sources.size}곳 · ${sources.joinToString(" · ")}   ›", 13f))
            setOnClickListener { showTopic(topic) }
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
    }

    val chips = LinearLayout(ctx)
    fun chip(id: String?, title: String) {
        chips.addView(newsCategoryChip(ctx, title).apply {
            isChecked = quickSource == id
            setOnClickListener { select(id) }
        }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
    }
    chip(MY_COMMUNITY, "MY 커뮤니티 $selectedCount")
    chip(null, "전체")
    CommunityData.sources.forEach { chip(it.id, it.label) }
    box.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
    if (quickSource == MY_COMMUNITY) {
        box.addView(label("내가 선택한 출처", 13f).apply {
            val accent = ctx.paletteColor(R.color.app_accent_text)
            setTextColor(accent)
            val icon = ctx.getDrawable(R.drawable.nav_fields)?.mutate()?.apply {
                setTint(accent)
                setBounds(0, 0, dp(18), dp(18))
            }
            setCompoundDrawablesRelative(icon, null, null, null)
            compoundDrawablePadding = dp(5)
            background = ui.background(R.color.app_surface, 22, border = true, clickable = true)
            minimumHeight = dp(44)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { openInterests() }
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
    }
    val status = label("", 12f)
    box.addView(LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(status, LinearLayout.LayoutParams(0, -2, 1f))
        addView(LayoutInflater.from(ctx).inflate(R.layout.community_refresh_button, this, false).apply {
            isEnabled = !refreshing
            setOnClickListener { refresh() }
        })
    })
    return status
}
