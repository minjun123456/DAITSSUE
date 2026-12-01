package com.lcw.daissue.community

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.lcw.daissue.DaitssueSurface
import com.lcw.daissue.R

internal class CommunityHighlights(private val host: LinearLayout, private val open: (CommunityPost) -> Unit) {
    private val context = host.context
    private val ui = DaitssueSurface(context)
    private val pager = ViewPager2(context)
    private val dots = LinearLayout(context).apply { gravity = Gravity.CENTER }
    private var posts = emptyList<CommunityPost>()
    private var previous: ImageButton
    private var next: ImageButton
    private val callback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) = drawDots(position)
    }
    private val adapter = object : RecyclerView.Adapter<Page>() {
        override fun getItemCount() = posts.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Page()
        override fun onBindViewHolder(holder: Page, position: Int) = holder.bind(posts[position])
    }

    init {
        val frame = FrameLayout(context)
        frame.addView(pager, FrameLayout.LayoutParams(-1, -1))
        previous = arrow(frame, -1)
        next = arrow(frame, 1)
        host.addView(frame, LinearLayout.LayoutParams(-1, ui.dp(170)))
        host.addView(dots, LinearLayout.LayoutParams(-1, ui.dp(20)))
        pager.adapter = adapter
        pager.registerOnPageChangeCallback(callback)
        host.visibility = View.GONE
    }

    private fun arrow(frame: FrameLayout, direction: Int) = ImageButton(context).apply {
        setImageResource(if (direction < 0) R.drawable.feed_previous_arrow else R.drawable.settings_next)
        setColorFilter(Color.WHITE)
        background = android.graphics.drawable.InsetDrawable(GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x36FFFFFF)
        }, ui.dp(8))
        contentDescription = if (direction < 0) "이전 인기글" else "다음 인기글"
        setOnClickListener {
            if (posts.size > 1) {
                val destination = (pager.currentItem + direction + posts.size) % posts.size
                pager.setCurrentItem(destination, kotlin.math.abs(destination - pager.currentItem) == 1)
            }
        }
        val side = if (direction < 0) Gravity.START else Gravity.END
        frame.addView(this, FrameLayout.LayoutParams(ui.dp(48), ui.dp(48), side or Gravity.CENTER_VERTICAL))
    }

    fun show(articles: List<CommunityPost>, searching: Boolean) {
        host.visibility = if (articles.isNotEmpty() && !searching) View.VISIBLE else View.GONE
        if (posts == articles) return
        val shown = posts.getOrNull(pager.currentItem)?.url
        posts = articles
        adapter.notifyDataSetChanged()
        if (posts.isNotEmpty()) pager.setCurrentItem(posts.indexOfFirst { it.url == shown }.coerceAtLeast(0), false)
        previous.visibility = if (posts.size > 1) View.VISIBLE else View.GONE
        next.visibility = previous.visibility
        drawDots(pager.currentItem)
    }

    private fun drawDots(current: Int) {
        dots.removeAllViews()
        dots.contentDescription = if (posts.isEmpty()) null else "인기글 ${current + 1} / ${posts.size}"
        posts.indices.forEach { index ->
            val active = index == current
            dots.addView(View(context).apply {
                background = ui.background(if (active) R.color.brand_primary else R.color.app_border, 4)
            }, LinearLayout.LayoutParams(ui.dp(if (active) 14 else 6), ui.dp(5)).apply {
                marginStart = ui.dp(3)
                marginEnd = ui.dp(3)
            })
        }
    }

    fun close() {
        pager.unregisterOnPageChangeCallback(callback)
        pager.adapter = null
    }

    private inner class Page : RecyclerView.ViewHolder(LinearLayout(context)) {
        private val root = itemView as LinearLayout
        private val badge = ui.label("", 12f, R.color.white, true).apply {
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.community_flame, 0, 0, 0)
            compoundDrawablePadding = ui.dp(6)
        }
        private val title = ui.label("", 18f, R.color.white, true).apply {
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
        }
        private val info = ui.label("", 12f, R.color.navy_on_gradient).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        init {
            root.layoutParams = RecyclerView.LayoutParams(-1, -1)
            root.orientation = LinearLayout.VERTICAL
            root.gravity = Gravity.CENTER_VERTICAL
            root.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(
                0xFF331827.toInt(), 0xFF853445.toInt()
            )).apply { cornerRadius = ui.dp(18).toFloat() }
            root.setPaddingRelative(ui.dp(50), ui.dp(12), ui.dp(50), ui.dp(12))
            root.isFocusable = true
            root.addView(badge)
            root.addView(title, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(6) })
            root.addView(info, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(7) })
        }

        fun bind(post: CommunityPost) {
            val inset = ui.dp(if (posts.size > 1) 48 else 18)
            root.setPaddingRelative(inset, ui.dp(12), inset, ui.dp(12))
            badge.text = "인기글 · ${post.source.label}"
            title.text = post.title
            val numbers = listOfNotNull(post.views?.let { "조회 %,d".format(it) },
                post.recommendations?.let { "추천 %,d".format(it) }, post.comments?.let { "댓글 %,d".format(it) })
            info.text = numbers.joinToString(" · ")
            root.setOnClickListener { open(post) }
        }
    }
}
