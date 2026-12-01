package com.lcw.daissue.landing

import androidx.core.view.ViewCompat
import com.lcw.daissue.settings.OnboardingInterests

import com.lcw.daissue.paletteColor
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.ImageButton
import android.widget.ImageView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.ChipGroup
import com.lcw.daissue.DaitssueSurface
import com.lcw.daissue.R
import com.lcw.daissue.home.NewsCategoryCatalog
import com.lcw.daissue.home.newsCategoryChip
import com.lcw.daissue.settings.NewsPreferences

internal class Onboarding(
    private val activity: AppCompatActivity,
    private val initialPage: Int,
    private val onComplete: () -> Unit
) {
    private val previews by lazy { OnboardingPreviews(activity) }
    val currentPage get() = pager.currentItem
    private val ui = DaitssueSurface(activity)
    private val draft = activity.getSharedPreferences(
        com.lcw.daissue.social.SocialStore.uid()?.let { "onboarding_draft_$it" } ?: "onboarding_draft",
        Context.MODE_PRIVATE
    )
    private val savedPaths = NewsPreferences.preferredCategories(activity)
    private val picks = draft.getStringSet("categories", savedPaths).orEmpty().toMutableSet()
    private val pager = ViewPager2(activity)
    private val previous = ImageButton(activity, null, android.R.attr.borderlessButtonStyle)
    private val next = MaterialButton(activity).apply { isAllCaps = false }
    private var selectedPage = 0
    private val indicators = object : View(activity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val radius = ui.dp(4).toFloat()
            val spacing = ui.dp(15)
            for (index in 0..2) {
                paint.color = activity.paletteColor(if (index == selectedPage) R.color.brand_primary else R.color.app_border)
                canvas.drawCircle(width / 2f + (index - 1) * spacing, height / 2f, radius, paint)
            }
        }
    }
    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { pager.setCurrentItem(pager.currentItem - 1, true) }
    }

    fun create(): View {
        val root = column().apply { setBackgroundColor(activity.getColor(R.color.app_surface)) }
        val inset = ui.dp(((activity.resources.configuration.screenWidthDp - 500) / 2).coerceAtLeast(0))
        root.setPadding(inset, 0, inset, 0)
        root.addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(12), 0, ui.dp(18), 0)
            previous.setImageResource(R.drawable.daitssue_back)
            previous.contentDescription = "뒤로"
            previous.setOnClickListener { activity.onBackPressedDispatcher.onBackPressed() }
            addView(previous, LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)))
            addView(View(activity).apply { setBackgroundColor(activity.getColor(R.color.app_border)) },
                LinearLayout.LayoutParams(ui.dp(1), ui.dp(19)).apply { marginEnd = ui.dp(12) })
            addView(previews.logo(15f))
        }, LinearLayout.LayoutParams(-1, -2))
        pager.adapter = object : RecyclerView.Adapter<Page>() {
            override fun getItemCount() = 3
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Page(PageScroll(activity).apply {
                layoutParams = ViewGroup.LayoutParams(-1, -1)
                isFillViewport = true
            })
            override fun onBindViewHolder(holder: Page, position: Int) {
                holder.scroll.removeAllViews()
                holder.scroll.addView(content(position))
            }
        }
        pager.offscreenPageLimit = 1
        root.addView(pager, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ui.dp(24), ui.dp(6), ui.dp(24), ui.dp(12))
            addView(indicators, LinearLayout.LayoutParams(-1, ui.dp(26)))
            next.cornerRadius = ui.dp(26)
            next.textSize = 16f
            next.setOnClickListener {
                if (pager.currentItem < 2) pager.setCurrentItem(pager.currentItem + 1, true)
                else complete()
            }
            addView(next, LinearLayout.LayoutParams(-1, ui.dp(54)))
        })
        activity.onBackPressedDispatcher.addCallback(activity, back)
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateFooter(position)
            }
        })
        pager.setCurrentItem(initialPage.coerceIn(0, 2), false)
        updateFooter(pager.currentItem)
        if (com.lcw.daissue.social.SocialStore.uid() != null) {
            NewsPreferences.sync(activity.applicationContext) {
                if (activity.isDestroyed || activity.isFinishing || draft.contains("categories")) return@sync
                val interests = NewsPreferences.preferredCategories(activity)
                if (interests != picks) {
                    picks.clear()
                    picks.addAll(interests)
                    pager.adapter?.notifyItemChanged(2)
                }
            }
        }
        return root
    }

    private fun complete() {
        next.isEnabled = false
        val edited = draft.contains("categories")
        NewsPreferences.rememberLegacyOnboardingFilter(activity)
        val saved = !edited || NewsPreferences.savePreferred(activity, picks.toSet(), commitLocal = true) { synced ->
            if (!synced && !activity.isDestroyed) {
                android.widget.Toast.makeText(activity, "이 기기에 저장했어요. 계정 동기화는 나중에 다시 확인해 주세요.", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        if (saved && OnboardingInterests.save(activity, picks)) {
            draft.edit().clear().apply()
            onComplete()
        } else {
            next.isEnabled = true
            android.widget.Toast.makeText(activity, "관심 분야를 저장하지 못했어요. 다시 시도해 주세요.", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateFooter(position: Int) {
        back.isEnabled = position > 0
        next.text = if (position == 2) "DAITSSUE 시작하기" else "다음"
        selectedPage = position
        indicators.contentDescription = "3페이지 중 ${position + 1}페이지"
        indicators.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        indicators.invalidate()
    }

    private fun content(position: Int): View = column().apply {
        val compact = activity.resources.configuration.screenHeightDp < 640
        setPadding(ui.dp(24), ui.dp(if (compact) 10 else 16), ui.dp(24), ui.dp(12))
        val title = when (position) {
            0 -> "오늘의 이슈를\n한눈에"
            1 -> "이슈를 읽고,\n생각을 나누세요"
            else -> "어떤 분야에\n관심이 있으신가요?"
        }
        val description = when (position) {
            0 -> "분야별 TOP 10을 살펴보고, 여러 언론사의 보도를 비교해 보세요. 요약에서 원문까지 바로 이어 읽을 수 있어요."
            1 -> "댓글과 답글로 의견을 나누고, 관심 태그로 읽고 싶은 뉴스를 골라 보세요."
            else -> "관심 분야를 여러 개 골라 보세요. 고른 분야는 홈의 MY 이슈에 적용돼요."
        }
        addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ui.label(title, if (compact) 27f else 32f, R.color.app_title).apply {
                typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
                ViewCompat.setAccessibilityHeading(this, true)
                includeFontPadding = false
                setLineSpacing(ui.dp(3).toFloat(), 1f)
                if (activity.resources.configuration.screenWidthDp < 360) textSize = 25f
            }, LinearLayout.LayoutParams(0, -2, 1f))
            val config = activity.resources.configuration
            if (config.screenWidthDp >= 370 && config.fontScale <= 1.18f) {
                addView(ImageView(activity).apply {
                    background = ui.background(R.color.app_accent_soft, 28)
                    scaleType = ImageView.ScaleType.CENTER
                    setImageResource(when (position) {
                        0 -> R.drawable.feed_top_rank
                        1 -> R.drawable.feed_comment
                        else -> R.drawable.ic_list
                    })
                    imageTintList = android.content.res.ColorStateList.valueOf(
                        activity.paletteColor(R.color.app_accent_text)
                    )
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(ui.dp(59), ui.dp(59)).apply { marginStart = ui.dp(7) })
            }
        })
        addView(View(activity).apply { background = ui.background(R.color.brand_tint, 4) },
            LinearLayout.LayoutParams(ui.dp(44), ui.dp(4)).apply { topMargin = ui.dp(11) })
        addView(ui.label(description, 15f, R.color.app_muted).apply {
            setLineSpacing(ui.dp(3).toFloat(), 1f)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(14) })
        val preview = when (position) {
            0 -> previews.news()
            1 -> previews.discussion()
            else -> interests()
        }
        addView(preview, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(if (compact) 14 else 22) })
    }

    private fun interests(): View = column().apply {
        background = ui.background(R.color.app_accent_soft, 22)
        setPadding(ui.dp(13), ui.dp(12), ui.dp(13), ui.dp(13))
        addView(ui.label("분야 선택", 16f, R.color.app_title, true).apply { ViewCompat.setAccessibilityHeading(this, true) })
        addView(ChipGroup(activity).apply {
            chipSpacingHorizontal = ui.dp(7)
            chipSpacingVertical = ui.dp(4)
            for (category in NewsCategoryCatalog.load(activity)) {
                addView(newsCategoryChip(activity, category.name, solidSelection = false).apply {
                    isChecked = category.path in picks
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) picks.add(category.path) else picks.remove(category.path)
                        draft.edit().putStringSet("categories", picks.toSet()).apply()
                    }
                })
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(6) })
        addView(ui.label("관심 분야는 홈의 MY 이슈에서 언제든 바꿀 수 있어요.", 13f, R.color.app_muted),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(6) })
    }

    private fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private class PageScroll(context: Context) : ScrollView(context) {
        private var downX = 0f
        private var downY = 0f
        private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    return super.dispatchTouchEvent(event).also { parent?.requestDisallowInterceptTouchEvent(false) }
                }
                MotionEvent.ACTION_MOVE -> {
                    val x = kotlin.math.abs(event.x - downX)
                    val y = kotlin.math.abs(event.y - downY)
                    if (x > slop && x > y) {
                        parent?.requestDisallowInterceptTouchEvent(false)
                        return true
                    }
                }
            }
            return super.dispatchTouchEvent(event)
        }
    }
    private class Page(val scroll: ScrollView) : RecyclerView.ViewHolder(scroll)
}
