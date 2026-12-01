package com.lcw.daissue.home

import com.lcw.daissue.relativeTime

import com.lcw.daissue.paletteColor

import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import androidx.core.view.doOnLayout
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.target.Target
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.lcw.daissue.DaitssueSurface
import com.lcw.daissue.R
import com.lcw.daissue.databinding.HomeFeedHeaderBinding

internal class FeaturedIssues(
    private val header: HomeFeedHeaderBinding,
    private val onOpen: (Issue) -> Unit
) {
    private data class Card(val category: String, val issue: Issue, val preview: IssuePreview?)
    private val context = header.root.context
    private val ui = DaitssueSurface(context)
    private val pager = header.featuredPager
    private val photoLoader = Glide.with(header.root)
    private data class Photo(val url: String, val width: Int, val height: Int)
    private val preloads = mutableMapOf<Photo, Target<Drawable>>()
    private var closed = false
    private val sizeChanges = View.OnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
        if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) preloadNeighbors()
    }
    private var cards = emptyList<Card>()
    private val pages = object : RecyclerView.Adapter<Page>() {
        override fun getItemCount() = cards.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Page()
        override fun onBindViewHolder(holder: Page, position: Int) = holder.bind(cards[position])
        override fun onViewRecycled(holder: Page) = holder.clearPhoto()
    }
    private val dots = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val indicator = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            updateIndicators(position)
            preloadNeighbors()
        }
    }

    private val previous = navigationArrow("이전 1위 뉴스", -1)
    private val next = navigationArrow("다음 1위 뉴스", 1)

    init {
        header.featuredFrame.addView(previous, FrameLayout.LayoutParams(ui.dp(48), ui.dp(48), Gravity.START or Gravity.CENTER_VERTICAL).apply {
            marginStart = ui.dp(2)
        })
        header.featuredFrame.addView(next, FrameLayout.LayoutParams(ui.dp(48), ui.dp(48), Gravity.END or Gravity.CENTER_VERTICAL).apply {
            marginEnd = ui.dp(2)
        })
        header.featuredIndicators.addView(dots, FrameLayout.LayoutParams(-1, -1))
        header.featuredPager.adapter = pages
        pager.registerOnPageChangeCallback(indicator)
        pager.addOnLayoutChangeListener(sizeChanges)
    }

    private fun navigationArrow(label: String, direction: Int) =
        ImageButton(context, null, android.R.attr.borderlessButtonStyle).apply {
            setImageResource(if (direction < 0) R.drawable.feed_previous_arrow else R.drawable.settings_next)
            setColorFilter(Color.WHITE)
            val circle = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x80243750.toInt())
            }
            background = InsetDrawable(circle, ui.dp(7))
            contentDescription = label
            visibility = View.GONE
            setOnClickListener {
                pager.post {
                    val count = cards.size
                    if (!closed && count > 1) {
                        val destination = (pager.currentItem + direction + count) % count
                        pager.setCurrentItem(destination, kotlin.math.abs(destination - pager.currentItem) == 1)
                    }
                }
            }
        }

    fun show(leaders: List<Triple<String, Issue, IssuePreview?>>) {
        val nextCards = leaders.map { (category, issue, preview) -> Card(category, issue, preview) }
        if (cards == nextCards) return
        val selected = cards.getOrNull(pager.currentItem)?.category
        cards = nextCards
        header.featuredSection.visibility = if (cards.isEmpty()) View.GONE else View.VISIBLE
        previous.visibility = if (cards.size > 1) View.VISIBLE else View.GONE
        next.visibility = previous.visibility
        pages.notifyDataSetChanged()
        if (cards.isNotEmpty()) {
            val index = cards.indexOfFirst { it.category == selected }.coerceAtLeast(0)
            pager.setCurrentItem(index, false)
        }
        updateIndicators(pager.currentItem)
        preloadNeighbors()
    }

    private fun photo(card: Card): Photo? {
        val url = card.preview?.takeIf { it.verified }?.imageUrl ?: return null
        if (pager.width <= 0 || pager.height <= 0) return null
        return Photo(url, pager.width, pager.height)
    }

    private fun request(photo: Photo) = photoLoader.load(photo.url)
        .override(photo.width, photo.height)
        .centerCrop()
        .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)

    private fun preloadNeighbors() {
        if (closed) return
        val neighbors = if (cards.size <= 1) emptySet() else {
            val index = pager.currentItem
            setOf((index + 1) % cards.size, (index + cards.size - 1) % cards.size)
                .mapNotNull { photo(cards[it]) }.toSet()
        }
        val current = cards.getOrNull(pager.currentItem)?.let(::photo)
        val outdated = preloads.keys.filter { it !in neighbors && it != current }
        outdated.forEach { key -> preloads.remove(key)?.let(photoLoader::clear) }
        for (photo in neighbors) {
            if (photo != current && photo !in preloads) {
                preloads[photo] = request(photo).preload(photo.width, photo.height)
            }
        }
    }

    private fun updateIndicators(selected: Int) {
        header.featuredIndicators.visibility = if (cards.isNotEmpty()) View.VISIBLE else View.GONE
        while (dots.childCount > cards.size) dots.removeViewAt(dots.childCount - 1)
        while (dots.childCount < cards.size) dots.addView(View(context))
        for (index in cards.indices) {
            val isCurrent = index == selected
            val dot = dots.getChildAt(index)
            dot.isSelected = isCurrent
            dot.layoutParams = LinearLayout.LayoutParams(ui.dp(if (isCurrent) 14 else 6), ui.dp(5)).apply {
                marginStart = ui.dp(3)
                marginEnd = ui.dp(3)
            }
            dot.background = ui.background(if (isCurrent) R.color.brand_primary else R.color.app_border, 3)
        }
        header.featuredIndicators.contentDescription =
            if (cards.isEmpty()) null else "${cards.size}개 중 ${selected + 1}번째 뉴스"
    }

    fun close() {
        closed = true
        pager.removeOnLayoutChangeListener(sizeChanges)
        pager.unregisterOnPageChangeCallback(indicator)
        preloads.values.forEach(photoLoader::clear)
        preloads.clear()
        pager.adapter = null
    }

    private inner class Page : RecyclerView.ViewHolder(FrameLayout(context)) {
        private val root = itemView as FrameLayout
        private val image = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        private var boundCard: Card? = null
        private val title = ui.label("", 18f, R.color.white, true).apply {
            maxLines = 3
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        private val badge = ui.label("", 11f, R.color.white, true)
        private val date = ui.label("", 12f, R.color.navy_on_gradient)
        init {
            root.layoutParams = RecyclerView.LayoutParams(-1, -1)
            root.background = ui.background(R.color.navy_gradient_end, 18)
            root.clipToOutline = true
            root.isFocusable = true
            root.addView(image, FrameLayout.LayoutParams(-1, -1))
            root.addView(View(context).apply {
                background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(0xEE111F3C.toInt(), 0x90111F3C.toInt(), 0x33111F3C))
            }, FrameLayout.LayoutParams(-1, -1))
            root.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.BOTTOM
                setPadding(ui.dp(52), ui.dp(10), ui.dp(52), ui.dp(15))
                addView(LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(ui.label("분야별 1위 뉴스", 12f, R.color.white, true))
                    addView(badge.apply {
                        background = ui.background(R.color.navy_gradient_mid, 12)
                        setPadding(ui.dp(8), ui.dp(3), ui.dp(8), ui.dp(3))
                    }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = ui.dp(8) })
                }, LinearLayout.LayoutParams(-1, -2))
                addView(title, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(8) })
                addView(date, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(5) })
            }, FrameLayout.LayoutParams(-1, -1))
        }

        fun bind(card: Card) {
            title.text = card.issue.title
            badge.text = "${card.category} 1위"
            date.text = card.preview?.publishedAt?.let(::relativeTime).orEmpty()
            root.setOnClickListener { onOpen(card.issue) }
            boundCard = card
            pager.doOnLayout {
                if (closed || boundCard !== card) return@doOnLayout
                val source = photo(card)
                if (source == null) photoLoader.clear(image)
                else request(source).into(image)
            }
        }

        fun clearPhoto() {
            boundCard = null
            photoLoader.clear(image)
        }
    }
}
